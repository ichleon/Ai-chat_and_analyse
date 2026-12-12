package com.example.data.ai

import com.example.data.local.AiProviderType
import com.example.data.local.AppPreferencesRepository
import com.example.data.local.AppSettings
import com.example.data.local.ChatMessageDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.LocalModelDao
import com.example.data.local.ModelDownloadStatus
import com.example.data.local.OllamaServerDao
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

data class ActiveStreamingState(
  val isGenerating: Boolean = false,
  val partialText: String = "",
  val activeTraces: List<ToolTrace> = emptyList(),
  val activeChart: ChartSpec? = null,
  val statusLabel: String = "",
)

class AiOrchestrator(
  private val preferencesRepo: AppPreferencesRepository,
  private val localModelDao: LocalModelDao,
  private val ollamaServerDao: OllamaServerDao,
  private val chatMessageDao: ChatMessageDao,
  private val localLlamaEngine: LocalLlamaEngine,
  private val ollamaClient: OllamaClient,
  private val toolExecutor: AiToolExecutor,
) {
  private val _streamingState = MutableStateFlow(ActiveStreamingState())
  val streamingState: StateFlow<ActiveStreamingState> = _streamingState.asStateFlow()

  suspend fun sendUserMessage(userText: String) {
    val trimmed = userText.trim()
    if (trimmed.isEmpty() || _streamingState.value.isGenerating) return

    chatMessageDao.insert(ChatMessageEntity(role = "user", content = trimmed))

    val settings = preferencesRepo.settingsFlow.first()
    val envContext = toolExecutor.buildEnvironmentContext()
    val fullSystemPrompt = buildToolSystemPrompt(settings.systemPrompt, envContext)

    val resolvedProvider = resolveProvider(settings)
    if (resolvedProvider == null) {
      chatMessageDao.insert(
        ChatMessageEntity(
          role = "assistant",
          content =
            "Kein aktives KI-Modell bereit.\n\n• Lade im Tab **KI & Look** ein GGUF-Modell von Hugging Face herunter und aktiviere es für `llama.cpp`, oder\n• verbinde einen lokalen/externen **Ollama-Server** als Fallback.",
          providerLabel = "Systemhinweis",
        )
      )
      return
    }

    val traces = mutableListOf<ToolTrace>()
    var generatedChart: ChartSpec? = null
    val recentHistory = chatMessageDao.getRecentMessages(8).reversed()
    val workingTurns =
      mutableListOf<ChatTurnInput>().apply {
        add(ChatTurnInput("system", fullSystemPrompt))
        recentHistory.forEach { msg ->
          add(ChatTurnInput(msg.role, msg.content))
        }
      }

    _streamingState.value =
      ActiveStreamingState(
        isGenerating = true,
        statusLabel = "Analysiere Anfrage (${resolvedProvider.label})...",
      )

    var finalAnswer = ""
    var jsonRetries = 0
    val maxJsonRetries = 2
    val maxSteps = 6

    try {
      for (step in 0 until maxSteps) {
        val stepBuffer = StringBuilder()
        val result =
          when (resolvedProvider) {
            is ResolvedProvider.LocalGguf -> {
              if (!localLlamaEngine.state.value.isLoaded ||
                localLlamaEngine.state.value.modelPath != resolvedProvider.modelPath
              ) {
                _streamingState.value =
                  _streamingState.value.copy(statusLabel = "Lade GGUF-Modell in llama.cpp...")
                val loadRes =
                  localLlamaEngine.loadModel(
                    resolvedProvider.modelId,
                    resolvedProvider.modelName,
                    resolvedProvider.modelPath,
                  )
                if (loadRes.isFailure) {
                  throw loadRes.exceptionOrNull() ?: IllegalStateException("Ladefehler")
                }
              }
              _streamingState.value =
                _streamingState.value.copy(
                  statusLabel =
                    if (jsonRetries == 0) "Generiere lokal (${resolvedProvider.modelName})..."
                    else "Wiederhole Anfrage ohne JSON (${jsonRetries}/$maxJsonRetries)...",
                  partialText = "",
                )

              val contextTurns =
                if (workingTurns.lastOrNull()?.role == "user") {
                  workingTurns.drop(1).dropLast(1)
                } else {
                  workingTurns.drop(1)
                }
              val flattenedHistory =
                contextTurns.joinToString("\n\n") { t ->
                  "${t.role.uppercase()}: ${t.content}"
                }
              val baseTurnPrompt =
                workingTurns.lastOrNull { it.role == "user" }?.content ?: trimmed
              val effectiveUserPrompt =
                if (jsonRetries == 0) {
                  baseTurnPrompt
                } else {
                  "$baseTurnPrompt\n\n[WICHTIG - Versuch ${jsonRetries + 1}: Antworte jetzt ausschließlich in normalem, freundlichem Deutsch. Gib KEINEN JSON-Code aus.]"
                }

              localLlamaEngine.generateStreaming(
                systemPrompt = fullSystemPrompt,
                contextBlock = flattenedHistory,
                userPrompt = effectiveUserPrompt,
                onDelta = { delta ->
                  stepBuffer.append(delta)
                  _streamingState.value =
                    _streamingState.value.copy(
                      partialText = sanitizeStreamingPreview(stepBuffer.toString())
                    )
                },
              )
            }

            is ResolvedProvider.Ollama -> {
              _streamingState.value =
                _streamingState.value.copy(
                  statusLabel =
                    if (jsonRetries == 0) "Frage Ollama (${resolvedProvider.modelName})..."
                    else "Wiederhole Anfrage ohne JSON (${jsonRetries}/$maxJsonRetries)...",
                  partialText = "",
                )
              val messagesForCall =
                if (jsonRetries == 0) {
                  workingTurns
                } else {
                  workingTurns +
                    ChatTurnInput(
                      role = "system",
                      content =
                        "WICHTIG: Deine vorherige Antwort bestand nur aus JSON-Code und wurde verworfen. Wiederhole die Beantwortung der letzten Nutzeranfrage jetzt ausschließlich in normalem, verständlichem Deutsch ohne JSON-Code oder Codeblöcke.",
                    )
                }
              val retryTemp =
                if (jsonRetries == 0) settings.temperature
                else (settings.temperature.coerceAtLeast(0.35f) + 0.2f * jsonRetries).coerceAtMost(0.95f)

              ollamaClient.streamChat(
                server = resolvedProvider.server,
                modelName = resolvedProvider.modelName,
                messages = messagesForCall,
                temperature = retryTemp,
                onDelta = { delta ->
                  stepBuffer.append(delta)
                  _streamingState.value =
                    _streamingState.value.copy(
                      partialText = sanitizeStreamingPreview(stepBuffer.toString())
                    )
                },
              )
            }
          }

        val modelOutput = result.getOrElse { err -> throw err }
        val toolCalls = parseToolCalls(modelOutput)

        if (toolCalls.isEmpty()) {
          // Never display pure JSON responses; retry the last prompt automatically.
          if (isPureJsonResponse(modelOutput)) {
            if (jsonRetries < maxJsonRetries) {
              jsonRetries++
              _streamingState.value =
                _streamingState.value.copy(
                  partialText = "",
                  statusLabel = "JSON-Antwort verworfen – wiederhole Prompt ($jsonRetries/$maxJsonRetries)...",
                )
              continue
            } else {
              finalAnswer = ""
              break
            }
          }

          val cleaned = stripToolTags(modelOutput)
          if (cleaned.isBlank() || isPureJsonResponse(cleaned)) {
            if (jsonRetries < maxJsonRetries) {
              jsonRetries++
              _streamingState.value =
                _streamingState.value.copy(
                  partialText = "",
                  statusLabel = "Antwort verworfen – wiederhole Prompt ($jsonRetries/$maxJsonRetries)...",
                )
              continue
            }
            finalAnswer = ""
            break
          }

          finalAnswer = cleaned
          break
        }

        // Valid <tool_call> blocks were emitted: reset JSON retry counter for the follow-up answer
        jsonRetries = 0
        workingTurns.add(ChatTurnInput("assistant", modelOutput))
        val observations = StringBuilder()
        for ((toolName, args) in toolCalls) {
          _streamingState.value =
            _streamingState.value.copy(statusLabel = "Führe Data Tool aus: $toolName...")
          val exec = toolExecutor.executeTool(toolName, args)
          traces.add(exec.trace)
          if (exec.chartSpec != null) {
            generatedChart = exec.chartSpec
          }
          _streamingState.value =
            _streamingState.value.copy(
              activeTraces = traces.toList(),
              activeChart = generatedChart,
            )
          observations.appendLine("[TOOL_RESULT $toolName]:\n${exec.observationText}\n")
        }
        workingTurns.add(
          ChatTurnInput(
            "user",
            "Hier sind die Ergebnisse der Data Tools:\n$observations\nFormuliere nun eine klare, präzise Antwort in normalem Deutsch ohne reinen JSON-Code. Rufe keine weiteren Tools auf, außer es fehlen noch Daten.",
          )
        )
        finalAnswer = ""
      }

      if (finalAnswer.isBlank() || isPureJsonResponse(finalAnswer)) {
        finalAnswer =
          if (traces.isNotEmpty()) {
            traces.joinToString("\n") { "• **${it.toolName}**: ${it.outputSummary}" }
          } else {
            "Es konnte leider keine reguläre Textantwort erzeugt werden (das Modell hat nur JSON-Code geliefert). Bitte formuliere deine Frage kurz anders oder wähle unter KI & Look ein anderes Modell."
          }
      }

      chatMessageDao.insert(
        ChatMessageEntity(
          role = "assistant",
          content = finalAnswer,
          toolTracesJson = ToolTrace.listToJson(traces),
          chartSpecJson = generatedChart?.toJson(),
          providerLabel = resolvedProvider.label,
        )
      )
    } catch (e: Exception) {
      chatMessageDao.insert(
        ChatMessageEntity(
          role = "assistant",
          content =
            "Fehler bei der KI-Ausführung (${resolvedProvider.label}): ${e.localizedMessage ?: "Unbekannter Fehler"}",
          toolTracesJson = ToolTrace.listToJson(traces),
          chartSpecJson = generatedChart?.toJson(),
          providerLabel = resolvedProvider.label,
        )
      )
    } finally {
      _streamingState.value = ActiveStreamingState()
    }
  }

  private sealed class ResolvedProvider(val label: String) {
    class LocalGguf(
      val modelId: Long,
      val modelName: String,
      val modelPath: String,
    ) : ResolvedProvider("Lokal: $modelName")

    class Ollama(
      val server: com.example.data.local.OllamaServerEntity,
      val modelName: String,
    ) : ResolvedProvider("Ollama: $modelName")
  }

  private suspend fun resolveProvider(settings: AppSettings): ResolvedProvider? {
    val localReady =
      if (settings.activeLocalModelId > 0L) {
        localModelDao.getById(settings.activeLocalModelId)?.takeIf {
          it.status == ModelDownloadStatus.READY.name
        }
      } else null

    val allServers = ollamaServerDao.getAllOnce()
    val ollamaSelected =
      (allServers.firstOrNull { it.id == settings.activeOllamaServerId } ?: allServers.firstOrNull())
        ?.takeIf { it.baseUrl.isNotBlank() && it.selectedModel.isNotBlank() }

    return when (settings.activeProvider) {
      AiProviderType.LOCAL_GGUF -> {
        if (localReady != null) {
          ResolvedProvider.LocalGguf(localReady.id, localReady.displayName, localReady.localFilePath)
        } else if (ollamaSelected != null) {
          ResolvedProvider.Ollama(ollamaSelected, ollamaSelected.selectedModel)
        } else null
      }

      AiProviderType.OLLAMA_SERVER -> {
        if (ollamaSelected != null) {
          ResolvedProvider.Ollama(ollamaSelected, ollamaSelected.selectedModel)
        } else if (localReady != null) {
          ResolvedProvider.LocalGguf(localReady.id, localReady.displayName, localReady.localFilePath)
        } else null
      }
    }
  }

  private fun buildToolSystemPrompt(userSystemPrompt: String, envContext: String): String =
    """
    $userSystemPrompt

    WICHTIGE ANTWORTREGELN:
    - Antworte dem Nutzer immer in natürlichem, gut verständlichem Deutsch (Fließtext oder klare Stichpunkte).
    - Gib NIEMALS reinen JSON-Code oder rohe Tool-Objekte als Antwort an den Nutzer aus.
    - Nutze Tools NUR dann, wenn der Nutzer ausdrücklich SQL-Daten abfragen, einen API-Endpunkt ausführen/anlegen oder ein Diagramm erstellen möchte. Bei Begrüßungen oder allgemeinen Fragen antworte direkt ohne Tools.
    - Erfinde NIEMALS Beispiel-URLs (wie example.com) oder nicht vorhandene Endpunkte.

    Nur wenn ein Tool wirklich nötig ist, gib einen Block exakt in diesem Format aus:
    <tool_call>{"name":"TOOL_NAME","arguments":{...}}</tool_call>

    Verfügbare Tools:
    1. list_sql_tables -> {"name":"list_sql_tables","arguments":{}}
    2. query_sql_database -> {"name":"query_sql_database","arguments":{"sql":"SELECT ..."}}
    3. call_api_endpoint -> {"name":"call_api_endpoint","arguments":{"endpoint_name":"..."}}
    4. create_api_endpoint -> {"name":"create_api_endpoint","arguments":{"name":"...","url":"https://...","method":"GET","headers":[{"key":"Accept","value":"application/json"}],"save_to_sql":true,"target_table_name":"ep_...","json_root_path":"","save_mode":"APPEND","run_immediately":true}}
    5. create_chart -> {"name":"create_chart","arguments":{"title":"...","chart_type":"BAR|LINE|AREA|PIE","sql_query":"SELECT label, value FROM ...","label_column":"...","value_column":"..."}}

    $envContext
    """.trimIndent()

  private fun parseToolCalls(output: String): List<Pair<String, JSONObject>> {
    val calls = mutableListOf<Pair<String, JSONObject>>()
    val regex = Regex("<tool_call>\\s*(\\{.*?\\})\\s*</tool_call>", setOf(RegexOption.DOT_MATCHES_ALL))
    regex.findAll(output).forEach { match ->
      runCatching {
        val obj = JSONObject(match.groupValues[1])
        val name = obj.optString("name", "")
        val args = obj.optJSONObject("arguments") ?: JSONObject()
        if (name.isNotBlank()) calls.add(name to args)
      }
    }
    return calls
  }

  companion object {
    internal fun stripToolTags(text: String): String {
      return text
        .replace(Regex("<tool_call>.*?</tool_call>", setOf(RegexOption.DOT_MATCHES_ALL)), "")
        .trim()
    }

    internal fun sanitizeStreamingPreview(raw: String): String {
      val withoutTools =
        raw
          .replace(Regex("<tool_call>.*?</tool_call>", setOf(RegexOption.DOT_MATCHES_ALL)), "")
          .replace(Regex("<tool_call>.*$", setOf(RegexOption.DOT_MATCHES_ALL)), "")
          .trim()
      if (withoutTools.isEmpty()) return ""
      val t = withoutTools.trimStart()
      if (t.startsWith("{") || t.startsWith("[") || t.startsWith("```") || t.startsWith("<")) {
        return ""
      }
      return withoutTools
    }

    private fun unwrapCodeFences(text: String): String {
      val trimmed = text.trim()
      val fullFence =
        Regex("^```(?:json)?\\s*(.*?)\\s*```$", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
      return fullFence.find(trimmed)?.groupValues?.getOrNull(1)?.trim() ?: trimmed
    }

    internal fun isPureJsonResponse(raw: String): Boolean {
      val strippedTags = stripToolTags(raw)
      if (strippedTags.isBlank()) return false
      val unwrapped = unwrapCodeFences(strippedTags).trim()
      if (unwrapped.isEmpty()) return false

      if ((unwrapped.startsWith("{") && unwrapped.endsWith("}")) ||
        (unwrapped.startsWith("[") && unwrapped.endsWith("]"))
      ) {
        val parsedObj = runCatching { JSONObject(unwrapped) }.isSuccess
        val parsedArr = runCatching { JSONArray(unwrapped) }.isSuccess
        if (parsedObj || parsedArr) return true
        if (unwrapped.contains("\":") || unwrapped.contains("\" :")) return true
      }

      if ((unwrapped.startsWith("{\"") || unwrapped.startsWith("[{")) &&
        (unwrapped.contains("\":") || unwrapped.contains("\" :"))
      ) {
        return true
      }

      val fenceRegex =
        Regex("```(?:json)?\\s*([\\[{].*?[\\]}])\\s*```", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
      if (fenceRegex.containsMatchIn(strippedTags)) {
        val outsideFence = strippedTags.replace(fenceRegex, "").trim()
        if (outsideFence.length < 25) return true
      }

      return false
    }
  }
}
