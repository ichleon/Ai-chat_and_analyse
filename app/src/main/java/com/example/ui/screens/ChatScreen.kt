package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.ai.ChartSpec
import com.example.data.ai.ToolTrace
import com.example.data.local.AiProviderType
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ModelDownloadStatus
import com.example.ui.components.InteractiveChartCard
import com.example.ui.components.MarkdownText
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.ChatContextStatus
import com.example.ui.viewmodel.ChatViewModel

@Composable
fun ChatScreen(
  viewModel: ChatViewModel,
  onOpenAiHub: () -> Unit,
  onOpenEndpoints: () -> Unit,
  onOpenDatabase: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val messages by viewModel.messages.collectAsStateWithLifecycle()
  val streaming by viewModel.streamingState.collectAsStateWithLifecycle()
  val status by viewModel.contextStatus.collectAsStateWithLifecycle()

  var inputField by remember { mutableStateOf(TextFieldValue("")) }
  val listState = rememberLazyListState()
  val density = LocalDensity.current
  val imeBottom = WindowInsets.ime.getBottom(density)

  val slashCommands = remember {
    listOf(
      SlashCommand(
        command = "/sql",
        title = "SQL-Tabellen & Abfrage",
        description = "Tabellen anzeigen oder direkt SQL ausführen",
        template = "Welche SQL-Tabellen und Spalten gibt es aktuell?",
        insertOnlyPrefix = false,
        icon = Icons.Filled.Storage,
      ),
      SlashCommand(
        command = "/api",
        title = "API-Endpunkt abrufen",
        description = "Gespeicherten Endpunkt ausführen und auswerten",
        template = "Rufe meinen API-Endpunkt ab und fasse die neuen Daten zusammen.",
        insertOnlyPrefix = false,
        icon = Icons.Filled.Api,
      ),
      SlashCommand(
        command = "/neu-api",
        title = "Neuen API-Endpunkt per KI anlegen",
        description = "KI erstellt Endpunkt mit URL, Headern & SQL-Tabelle",
        template = "/neu-api Lege einen neuen API-Endpunkt an: ",
        insertOnlyPrefix = true,
        icon = Icons.Filled.AddCircleOutline,
      ),
      SlashCommand(
        command = "/diagramm",
        title = "Diagramm erstellen",
        description = "Balken-, Linien- oder Donut-Chart aus SQLite bauen",
        template = "Erstelle ein Balkendiagramm aus den neuesten Werten in der SQL-Datenbank.",
        insertOnlyPrefix = false,
        icon = Icons.Filled.BarChart,
      ),
      SlashCommand(
        command = "/hilfe",
        title = "Data Tools & Befehle",
        description = "Übersicht über alle verfügbaren KI-Werkzeuge",
        template = "Welche Data Tools und API-Endpunkte stehen mir aktuell zur Verfügung?",
        insertOnlyPrefix = false,
        icon = Icons.Filled.HelpOutline,
      ),
    )
  }

  val trimmedInput = inputField.text.trimStart()
  val showSlashMenu =
    trimmedInput.startsWith("/") &&
      !trimmedInput.contains(" ") &&
      !trimmedInput.contains("\n")

  val matchingCommands =
    remember(trimmedInput, showSlashMenu) {
      if (!showSlashMenu) emptyList()
      else slashCommands.filter { it.command.startsWith(trimmedInput, ignoreCase = true) }
    }

  LaunchedEffect(messages.size, streaming.partialText, imeBottom) {
    val target = (messages.size + if (streaming.isGenerating) 1 else 0) - 1
    if (target >= 0) {
      listState.animateScrollToItem(target)
    }
  }

  Column(modifier = modifier.fillMaxSize()) {
    // Top AI Provider & Data-Tools Status Bar
    ChatTopStatusBar(
      status = status,
      hasMessages = messages.isNotEmpty(),
      onOpenAiHub = onOpenAiHub,
      onOpenEndpoints = onOpenEndpoints,
      onOpenDatabase = onOpenDatabase,
      onClearChat = { viewModel.clearHistory() },
    )

    // Message Feed / Empty Hero + Floating Slash-Command Palette
    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      if (messages.isEmpty() && !streaming.isGenerating) {
        ChatEmptyWelcome(
          status = status,
          onSuggestionClick = { prompt -> viewModel.sendMessage(prompt) },
          onOpenAiHub = onOpenAiHub,
        )
      } else {
        LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(messages, key = { it.id }) { msg ->
            ChatMessageBubble(message = msg)
          }

          if (streaming.isGenerating) {
            item(key = "streaming_bubble") {
              StreamingAssistantCard(
                statusLabel = streaming.statusLabel,
                partialText = streaming.partialText,
                traces = streaming.activeTraces,
                chartSpec = streaming.activeChart,
              )
            }
          }
        }
      }

      if (showSlashMenu && matchingCommands.isNotEmpty()) {
        SlashCommandMenu(
          commands = matchingCommands,
          onSelect = { cmd ->
            val nextText = cmd.template
            inputField = TextFieldValue(nextText, selection = TextRange(nextText.length))
          },
          modifier =
            Modifier
              .align(Alignment.BottomCenter)
              .padding(horizontal = 12.dp, vertical = 6.dp),
        )
      }
    }

    // Clean Prompt Input Bar (no cluttered static chip bar above it)
    Surface(
      tonalElevation = 3.dp,
      color = MaterialTheme.colorScheme.surface,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = inputField,
          onValueChange = { inputField = it },
          modifier = Modifier.weight(1f).testTag("chat_prompt_input"),
          placeholder = { Text("Nachricht oder /command eingeben...") },
          leadingIcon = {
            IconButton(
              onClick = {
                val toggled = if (inputField.text.startsWith("/")) "" else "/"
                inputField = TextFieldValue(toggled, selection = TextRange(toggled.length))
              },
              modifier = Modifier.testTag("slash_command_button"),
            ) {
              Text(
                text = "/",
                style = MonoTextStyle,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          },
          minLines = 1,
          maxLines = 4,
          shape = RoundedCornerShape(18.dp),
        )
        FilledIconButton(
          onClick = {
            val raw = inputField.text.trim()
            if (raw.isNotBlank() && !streaming.isGenerating) {
              val resolved = resolveSlashCommandPrompt(raw, slashCommands)
              inputField = TextFieldValue("")
              viewModel.sendMessage(resolved)
            }
          },
          enabled = inputField.text.isNotBlank() && !streaming.isGenerating,
          modifier = Modifier.size(52.dp).testTag("chat_send_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Send,
            contentDescription = "Nachricht senden",
          )
        }
      }
    }
  }
}

private data class SlashCommand(
  val command: String,
  val title: String,
  val description: String,
  val template: String,
  val insertOnlyPrefix: Boolean,
  val icon: ImageVector,
)

private fun resolveSlashCommandPrompt(raw: String, commands: List<SlashCommand>): String {
  if (!raw.startsWith("/")) return raw
  val parts = raw.split(Regex("\\s+"), limit = 2)
  val cmdToken = parts[0].lowercase()
  val rest = parts.getOrNull(1)?.trim().orEmpty()

  return when (cmdToken) {
    "/sql" ->
      if (rest.isBlank()) "Welche SQL-Tabellen und Spalten gibt es aktuell?"
      else "Führe folgende SQL-Abfrage auf der lokalen Datenbank aus und erkläre das Ergebnis: $rest"
    "/api" ->
      if (rest.isBlank()) "Rufe meinen API-Endpunkt ab und fasse die neuen Daten zusammen."
      else "Rufe den API-Endpunkt '$rest' ab, speichere die Daten falls konfiguriert und fasse das Ergebnis zusammen."
    "/neu-api" ->
      if (rest.isBlank()) "Ich möchte einen neuen API-Endpunkt anlegen. Welche URL, Methode und Bezeichnung soll ich verwenden?"
      else "Erstelle mithilfe des Tools create_api_endpoint einen neuen API-Endpunkt basierend auf diesen Angaben und rufe ihn direkt ab: $rest"
    "/diagramm" ->
      if (rest.isBlank()) "Erstelle ein Balkendiagramm aus den neuesten Werten in der SQL-Datenbank."
      else "Erstelle mithilfe des Tools create_chart ein Diagramm aus der SQL-Datenbank: $rest"
    "/hilfe" -> "Welche Data Tools und API-Endpunkte stehen mir aktuell zur Verfügung?"
    else -> commands.firstOrNull { it.command.equals(cmdToken, true) }?.template ?: raw
  }
}

@Composable
private fun SlashCommandMenu(
  commands: List<SlashCommand>,
  onSelect: (SlashCommand) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation = 6.dp,
    shadowElevation = 6.dp,
    modifier =
      modifier
        .fillMaxWidth()
        .widthIn(max = 560.dp)
        .border(
          1.dp,
          MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
          MaterialTheme.shapes.medium,
        )
        .testTag("slash_command_menu"),
  ) {
    Column {
      commands.forEachIndexed { idx, cmd ->
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clickable { onSelect(cmd) }
              .padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = cmd.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = cmd.command,
                style = MonoTextStyle,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = cmd.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Text(
              text = cmd.description,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        if (idx < commands.lastIndex) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        }
      }
    }
  }
}

@Composable
private fun ChatTopStatusBar(
  status: ChatContextStatus,
  hasMessages: Boolean,
  onOpenAiHub: () -> Unit,
  onOpenEndpoints: () -> Unit,
  onOpenDatabase: () -> Unit,
  onClearChat: () -> Unit,
) {
  val activeModelLabel =
    remember(status) {
      val readyLocal =
        status.models.firstOrNull {
          it.id == status.settings.activeLocalModelId && it.status == ModelDownloadStatus.READY.name
        }
      val ollama =
        status.ollamaServers.firstOrNull { it.id == status.settings.activeOllamaServerId }
          ?: status.ollamaServers.firstOrNull()

      when (status.settings.activeProvider) {
        AiProviderType.LOCAL_GGUF ->
          readyLocal?.displayName
            ?: ollama?.takeIf { it.selectedModel.isNotBlank() }?.let { "Ollama Fallback: ${it.selectedModel}" }
            ?: "Kein GGUF geladen"
        AiProviderType.OLLAMA_SERVER ->
          ollama?.takeIf { it.selectedModel.isNotBlank() }?.let { "Ollama: ${it.selectedModel}" }
            ?: readyLocal?.displayName
            ?: "Ollama nicht konfiguriert"
      }
    }

  val isReady =
    activeModelLabel != "Kein GGUF geladen" && activeModelLabel != "Ollama nicht konfiguriert"

  Surface(
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier =
          Modifier
            .weight(1f)
            .clickable(onClick = onOpenAiHub)
            .testTag("chat_provider_pill"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(
            modifier =
              Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(if (isReady) StatusSuccess else MaterialTheme.colorScheme.tertiary)
          )
          Icon(
            imageVector = Icons.Filled.Memory,
            contentDescription = "KI-Provider",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = activeModelLabel,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.clickable(onClick = onOpenEndpoints),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Filled.Api, contentDescription = "APIs", modifier = Modifier.size(15.dp))
          Spacer(Modifier.width(4.dp))
          Text("${status.endpointsCount}", style = MaterialTheme.typography.labelMedium)
        }
      }

      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.clickable(onClick = onOpenDatabase),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Filled.Storage, contentDescription = "SQL-Tabellen", modifier = Modifier.size(15.dp))
          Spacer(Modifier.width(4.dp))
          Text("${status.tablesCount}", style = MaterialTheme.typography.labelMedium)
        }
      }

      if (hasMessages) {
        IconButton(onClick = onClearChat, modifier = Modifier.testTag("clear_chat_button")) {
          Icon(Icons.Filled.DeleteSweep, contentDescription = "Chat leeren")
        }
      }
    }
  }
}

@Composable
private fun ChatEmptyWelcome(
  status: ChatContextStatus,
  onSuggestionClick: (String) -> Unit,
  onOpenAiHub: () -> Unit,
) {
  Column(
    modifier =
      Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(16.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainer,
      modifier =
        Modifier
          .widthIn(max = 560.dp)
          .fillMaxWidth()
          .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), MaterialTheme.shapes.large),
    ) {
      Column {
        Box(modifier = Modifier.fillMaxWidth().height(150.dp)) {
          Image(
            painter = painterResource(id = R.drawable.img_ai_hub_banner),
            contentDescription = "Lokaler KI-Arbeitsbereich",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainer)
                  )
                )
          )
          Row(
            modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              Icons.Filled.AutoAwesome,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = "DataMind KI-Arbeitsbereich",
              style = MaterialTheme.typography.headlineSmall,
            )
          }
        }

        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text =
              "Dein lokaler Assistent steuert direkt deine SQLite-Tabellen, ruft API-Endpunkte ab und erzeugt interaktive Diagramme auf dem Gerät.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          if (status.models.none { it.status == ModelDownloadStatus.READY.name } &&
            status.ollamaServers.none { it.selectedModel.isNotBlank() }
          ) {
            Surface(
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.primaryContainer,
              modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAiHub),
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Filled.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text("Noch kein Modell aktiv", style = MaterialTheme.typography.titleSmall)
                  Text(
                    "Tippe hier, um ein GGUF-Modell von Hugging Face zu laden oder Ollama zu verbinden.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }

          val suggestions =
            listOf(
              "Welche Tabellen und Daten liegen aktuell in meiner SQL-Datenbank?",
              "Rufe meinen gespeicherten API-Endpunkt ab und speichere die Daten.",
              "Analysiere meine Tabellenwerte und erstelle ein passendes Diagramm.",
            )
          suggestions.forEach { s ->
            Surface(
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.surface,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), MaterialTheme.shapes.small)
                  .clickable { onSuggestionClick(s) },
            ) {
              Text(
                text = s,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ChatMessageBubble(message: ChatMessageEntity) {
  val isUser = message.role == "user"
  val traces = remember(message.toolTracesJson) { ToolTrace.listFromJson(message.toolTracesJson) }
  val chartSpec = remember(message.chartSpecJson) { ChartSpec.fromJson(message.chartSpecJson) }

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
  ) {
    if (!isUser && message.providerLabel.isNotBlank()) {
      Text(
        text = message.providerLabel,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, bottom = 3.dp),
      )
    }

    Surface(
      shape =
        RoundedCornerShape(
          topStart = 18.dp,
          topEnd = 18.dp,
          bottomStart = if (isUser) 18.dp else 4.dp,
          bottomEnd = if (isUser) 4.dp else 18.dp,
        ),
      color =
        if (isUser) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceContainer,
      contentColor =
        if (isUser) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.widthIn(max = 560.dp),
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (traces.isNotEmpty()) {
          ToolTracesSection(traces = traces)
        }

        if (message.content.isNotBlank()) {
          if (isUser) {
            Text(
              text = message.content,
              style = MaterialTheme.typography.bodyLarge,
            )
          } else {
            MarkdownText(
              markdown = message.content,
              baseStyle = MaterialTheme.typography.bodyLarge,
            )
          }
        }

        if (chartSpec != null) {
          InteractiveChartCard(spec = chartSpec)
        }
      }
    }
  }
}

@Composable
private fun StreamingAssistantCard(
  statusLabel: String,
  partialText: String,
  traces: List<ToolTrace>,
  chartSpec: ChartSpec?,
) {
  val pulse by
    rememberInfiniteTransition(label = "pulse")
      .animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "alpha",
      )

  Surface(
    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 4.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier =
            Modifier
              .size(8.dp)
              .alpha(pulse)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = statusLabel.ifBlank { "Denke nach..." },
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
      }
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))

      if (traces.isNotEmpty()) {
        ToolTracesSection(traces = traces)
      }
      if (partialText.isNotBlank()) {
        MarkdownText(
          markdown = partialText,
          baseStyle = MaterialTheme.typography.bodyLarge,
        )
      }
      if (chartSpec != null) {
        InteractiveChartCard(spec = chartSpec, allowTypeSwitch = false)
      }
    }
  }
}

@Composable
private fun ToolTracesSection(traces: List<ToolTrace>) {
  var expanded by remember { mutableStateOf(false) }

  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
    modifier =
      Modifier
        .fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), MaterialTheme.shapes.small)
        .clickable { expanded = !expanded },
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            Icons.Filled.Build,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(15.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(
            text = "${traces.size} Data Tool${if (traces.size > 1) "s" else ""} ausgeführt",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
          )
        }
        Icon(
          imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = "Details umschalten",
          modifier = Modifier.size(18.dp),
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          traces.forEach { t ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.Top,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = if (t.success) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = if (t.success) StatusSuccess else StatusError,
                modifier = Modifier.size(14.dp).padding(top = 2.dp),
              )
              Column {
                Text(
                  text = "${t.toolName} (${t.durationMs} ms)",
                  style = MonoTextStyle,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "${t.inputSummary} → ${t.outputSummary}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}
