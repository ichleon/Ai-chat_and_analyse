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
    try {
      for (step in 0 until 4) {
        val stepBuffer = StringBuilder()
        val result =
          when (resolvedProvider) {
            is ResolvedProvider.LocalGguf -> {
              // Ensure model is loaded into llama.cpp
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
                  statusLabel = "Generiere lokal (${resolvedProvider.modelName})..."
                )
              val flattenedHistory =
                workingTurns.drop(1).joinToString("\n\n") { t ->
                  "${t.role.uppercase()}: ${t.content}"
                }
              localLlamaEngine.generateStreaming(
                systemPrompt = fullSystemPrompt,
                contextBlock = flattenedHistory,
                userPrompt =
                  if (step == 0) trimmed else "Fahre basierend auf den Tool-Ergebnissen mit der deutschen Antwort fort.",
                onDelta = { delta ->
                  stepBuffer.append(delta)
                  _streamingState.value =
                    _streamingState.value.copy(partialText = stripToolTags(stepBuffer.toString()))
                },
              )
            }

            is ResolvedProvider.Ollama -> {
              _streamingState.value =
                _streamingState.value.copy(
                  statusLabel = "Frage Ollama (${resolvedProvider.modelName})..."
                )
              ollamaClient.streamChat(
                server = resolvedProvider.server,
                modelName = resolvedProvider.modelName,
                messages = workingTurns,
                temperature = settings.temperature,
                onDelta = { delta ->
                  stepBuffer.append(delta)
                  _streamingState.value =
                    _streamingState.value.copy(partialText = stripToolTags(stepBuffer.toString()))
                },
              )
            }
          }

        val modelOutput = result.getOrElse { err -> throw err }
        val toolCalls = parseToolCalls(modelOutput)
        if (toolCalls.isEmpty()) {
          finalAnswer = stripToolTags(modelOutput).ifBlank { modelOutput.trim() }
          break
        }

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
            "Hier sind die Ergebnisse der Data Tools:\n$observations\nFormuliere nun eine klare, präzise Antwort auf Deutsch. Rufe keine weiteren Tools auf, außer es fehlen noch Daten.",
          )
        )
        finalAnswer = stripToolTags(modelOutput)
      }

      if (finalAnswer.isBlank() && traces.isNotEmpty()) {
        finalAnswer =
          traces.joinToString("\n") { "• **${it.toolName}**: ${it.outputSummary}" }
      }

      chatMessageDao.insert(
        ChatMessageEntity(
          role = "assistant",
          content = finalAnswer.ifBlank { "Keine Antwort erhalten." },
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
          // Automatic fallback to Ollama server when no local GGUF model is ready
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

    Dir stehen folgende Data Tools zur Verfügung, um lokale SQLite-Daten abzurufen, konfigurierte API-Endpunkte auszuführen und Diagramme zu erstellen.
    Wenn du ein Tool nutzen möchtest, gib einen Block exakt in diesem Format aus:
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

  private fun stripToolTags(text: String): String {
    return text
      .replace(Regex("<tool_call>.*?</tool_call>", setOf(RegexOption.DOT_MATCHES_ALL)), "")
      .trim()
  }
}
