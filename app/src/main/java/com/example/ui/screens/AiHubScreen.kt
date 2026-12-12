package com.example.ui.screens

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AccentPresets
import com.example.data.local.AiProviderType
import com.example.data.local.LocalModelEntity
import com.example.data.local.ModelDownloadStatus
import com.example.data.local.OllamaServerEntity
import com.example.data.local.ThemeMode
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.AiHubViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiHubScreen(
  viewModel: AiHubViewModel,
  modifier: Modifier = Modifier,
) {
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val localModels by viewModel.localModels.collectAsStateWithLifecycle()
  val ollamaServers by viewModel.ollamaServers.collectAsStateWithLifecycle()
  val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()
  val loadedLlama by viewModel.loadedLlamaState.collectAsStateWithLifecycle()
  val hfState by viewModel.hfState.collectAsStateWithLifecycle()
  val ollamaCheck by viewModel.ollamaCheckState.collectAsStateWithLifecycle()
  val toastMsg by viewModel.toastMessage.collectAsStateWithLifecycle()

  var selectedTab by remember { mutableIntStateOf(0) }
  var showOllamaDialog by remember { mutableStateOf(false) }
  var editingServer by remember { mutableStateOf<OllamaServerEntity?>(null) }

  val context = LocalContext.current
  val ggufPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        var displayName = "model.gguf"
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
          val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0 && c.moveToFirst()) {
            displayName = c.getString(idx) ?: displayName
          }
        }
        viewModel.importLocalGguf(uri, displayName)
      }
    }

  Column(modifier = modifier.fillMaxSize()) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
      Text("KI-Provider & Look", style = MaterialTheme.typography.headlineMedium)
      Text(
        "Hugging Face GGUF (llama.cpp), Ollama-Fallback sowie Dunkel-/Hell-Design.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Spacer(Modifier.height(8.dp))
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AiProviderType.entries.forEach { provider ->
          FilterChip(
            selected = settings.activeProvider == provider,
            onClick = { viewModel.setProvider(provider) },
            leadingIcon = {
              Icon(
                imageVector =
                  if (provider == AiProviderType.LOCAL_GGUF) Icons.Filled.Memory
                  else Icons.Filled.Cloud,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            },
            label = { Text(provider.labelDe) },
          )
        }
      }
    }

    if (toastMsg != null) {
      Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth().clickable { viewModel.clearToast() },
      ) {
        Text(
          text = toastMsg!!,
          style = MaterialTheme.typography.labelMedium,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
      }
    }

    TabRow(selectedTabIndex = selectedTab) {
      Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("GGUF / HF") })
      Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Ollama") })
      Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Aussehen") })
    }

    when (selectedTab) {
      0 -> {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedTextField(
                value = hfState.query,
                onValueChange = { viewModel.updateHfQuery(it) },
                placeholder = { Text("Hugging Face GGUF suchen (z.B. qwen, gemma)...") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("hf_search_input"),
              )
              Button(onClick = { viewModel.searchHuggingFace() }, modifier = Modifier.testTag("hf_search_btn")) {
                Icon(Icons.Filled.Search, contentDescription = "Suchen")
              }
            }
          }

          item {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Installierte Modelle (${localModels.size})", style = MaterialTheme.typography.titleMedium)
              OutlinedButton(onClick = { ggufPicker.launch(arrayOf("*/*")) }) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(".gguf importieren")
              }
            }
          }

          items(localModels, key = { it.id }) { model ->
            LocalModelCard(
              model = model,
              progress = downloadProgress[model.id],
              isActive = settings.activeLocalModelId == model.id,
              isLoadedInEngine = loadedLlama.isLoaded && loadedLlama.modelId == model.id,
              isLoadingEngine = loadedLlama.isLoading && loadedLlama.modelId == model.id,
              onActivate = { viewModel.activateLocalModel(model) },
              onUnload = { viewModel.unloadLocalModel() },
              onCancelDownload = { viewModel.cancelDownload(model.id) },
              onDelete = { viewModel.deleteLocalModel(model) },
            )
          }

          item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
              text =
                if (hfState.query.isBlank()) "Empfohlene GGUF-Modelle (Hugging Face)"
                else "Hugging-Face-Ergebnisse",
              style = MaterialTheme.typography.titleMedium,
            )
            if (hfState.isSearching) {
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            }
            if (hfState.error != null) {
              Text(hfState.error!!, color = StatusError, style = MaterialTheme.typography.bodySmall)
            }
          }

          items(hfState.results, key = { it.repoId }) { repo ->
            Surface(
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.surfaceContainer,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), MaterialTheme.shapes.medium)
                  .clickable { viewModel.openRepoFiles(repo.repoId) },
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(repo.repoId, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (repo.description.isNotBlank()) {
                  Text(
                    repo.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Text(
                  text = "Downloads: ${repo.downloads} • Likes: ${repo.likes}",
                  style = MonoTextStyle,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }
        }
      }

      1 -> {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Ollama Server Connector", style = MaterialTheme.typography.titleMedium)
                Text(
                  "Fallback & Remote-Inferenz für Self-Hosted (LAN/Termux) und externe Server.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Button(
                onClick = {
                  editingServer = null
                  showOllamaDialog = true
                },
                modifier = Modifier.testTag("add_ollama_server_button"),
              ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Server")
              }
            }
          }

          if (ollamaCheck.message != null) {
            item {
              Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = ollamaCheck.message!!,
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.padding(10.dp),
                )
              }
            }
          }

          items(ollamaServers, key = { it.id }) { srv ->
            val discoveredModels = ollamaCheck.modelsByServerId[srv.id].orEmpty()
            Surface(
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.surfaceContainer,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), MaterialTheme.shapes.medium),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(srv.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                      srv.baseUrl,
                      style = MonoTextStyle,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(onClick = { viewModel.testAndFetchOllamaModels(srv) }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Modelle laden")
                  }
                  IconButton(onClick = { viewModel.deleteOllamaServer(srv.id) }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Server löschen", tint = StatusError)
                  }
                }

                Text(
                  text =
                    (if (srv.isSelfHostedLocal) "Self-Hosted / Lokal" else "Externer Server") +
                      if (srv.selectedModel.isNotBlank()) " • Modell: ${srv.selectedModel}" else "",
                  style = MaterialTheme.typography.bodySmall,
                  color = if (srv.isReachable) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (discoveredModels.isNotEmpty()) {
                  FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    discoveredModels.forEach { m ->
                      FilterChip(
                        selected = srv.selectedModel == m.name && settings.activeOllamaServerId == srv.id,
                        onClick = { viewModel.selectOllamaModelAndActivate(srv, m.name) },
                        label = { Text(m.name) },
                      )
                    }
                  }
                } else if (srv.selectedModel.isNotBlank()) {
                  OutlinedButton(
                    onClick = { viewModel.selectOllamaModelAndActivate(srv, srv.selectedModel) }
                  ) {
                    Text("Mit '${srv.selectedModel}' aktivieren")
                  }
                }
              }
            }
          }
        }
      }

      else -> {
        LookAndFeelPane(
          themeMode = settings.themeMode,
          accentColorArgb = settings.accentColorArgb,
          systemPrompt = settings.systemPrompt,
          temperature = settings.temperature,
          contextSize = settings.contextSize,
          onThemeModeChange = { viewModel.setThemeMode(it) },
          onAccentColorChange = { viewModel.setAccentColor(it) },
          onSaveInference = { p, t, c -> viewModel.updateInferenceConfig(p, t, c) },
        )
      }
    }
  }

  // HF Repo File Picker Dialog
  if (hfState.selectedRepo != null) {
    AlertDialog(
      onDismissRequest = { viewModel.closeRepoFiles() },
      title = { Text("GGUF-Dateien: ${hfState.selectedRepo}") },
      text = {
        Column(
          modifier = Modifier.fillMaxWidth().height(300.dp).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (hfState.isLoadingFiles) {
            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
              CircularProgressIndicator()
            }
          } else if (hfState.repoFiles.isEmpty()) {
            Text("Keine .gguf-Dateien in diesem Repository gefunden.")
          } else {
            hfState.repoFiles.forEach { file ->
              Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      file.fileName,
                      style = MonoTextStyle,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (file.sizeBytes > 0L) {
                      Text(
                        formatBytes(file.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                      )
                    }
                  }
                  IconButton(
                    onClick = {
                      viewModel.downloadGgufFile(hfState.selectedRepo!!, file)
                      viewModel.closeRepoFiles()
                    }
                  ) {
                    Icon(Icons.Filled.Download, contentDescription = "Herunterladen")
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { viewModel.closeRepoFiles() }) { Text("Schließen") }
      },
    )
  }

  if (showOllamaDialog) {
    OllamaServerDialog(
      initial = editingServer,
      onDismiss = { showOllamaDialog = false },
      onSave = { name, url, key, isLocal, model ->
        viewModel.saveOllamaServer(editingServer?.id, name, url, key, isLocal, model)
        showOllamaDialog = false
      },
    )
  }
}

@Composable
private fun LocalModelCard(
  model: LocalModelEntity,
  progress: Float?,
  isActive: Boolean,
  isLoadedInEngine: Boolean,
  isLoadingEngine: Boolean,
  onActivate: () -> Unit,
  onUnload: () -> Unit,
  onCancelDownload: () -> Unit,
  onDelete: () -> Unit,
) {
  val status = runCatching { ModelDownloadStatus.valueOf(model.status) }.getOrDefault(ModelDownloadStatus.ERROR)

  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainer,
    modifier =
      Modifier
        .fillMaxWidth()
        .border(
          width = if (isActive) 1.5.dp else 1.dp,
          color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
          shape = MaterialTheme.shapes.medium,
        ),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(model.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
          Text(
            text = "${model.repoId} • ${formatBytes(model.sizeBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onDelete) {
          Icon(Icons.Filled.Delete, contentDescription = "Modell löschen", tint = StatusError)
        }
      }

      if (status == ModelDownloadStatus.DOWNLOADING) {
        val ratio = progress ?: if (model.sizeBytes > 0) model.downloadedBytes.toFloat() / model.sizeBytes else 0f
        LinearProgressIndicator(progress = { ratio.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Download ${(ratio * 100).roundToInt()}% (${formatBytes(model.downloadedBytes)})",
            style = MonoTextStyle,
          )
          TextButton(onClick = onCancelDownload) { Text("Abbrechen") }
        }
      } else if (status == ModelDownloadStatus.READY) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          if (isLoadedInEngine) {
            OutlinedButton(onClick = onUnload) {
              Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Entladen (Aktiv)")
            }
          } else {
            Button(onClick = onActivate, enabled = !isLoadingEngine) {
              if (isLoadingEngine) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              } else {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (isActive) "In llama.cpp laden" else "Aktivieren")
              }
            }
          }
        }
      } else if (model.errorMessage.isNotBlank()) {
        Text(model.errorMessage, style = MaterialTheme.typography.bodySmall, color = StatusError)
      }
    }
  }
}

@Composable
private fun OllamaServerDialog(
  initial: OllamaServerEntity?,
  onDismiss: () -> Unit,
  onSave: (String, String, String, Boolean, String) -> Unit,
) {
  var name by remember { mutableStateOf(initial?.name ?: "Lokaler Ollama Server") }
  var url by remember { mutableStateOf(initial?.baseUrl ?: "http://127.0.0.1:11434") }
  var apiKey by remember { mutableStateOf(initial?.apiKey ?: "") }
  var isLocal by remember { mutableStateOf(initial?.isSelfHostedLocal ?: true) }
  var model by remember { mutableStateOf(initial?.selectedModel ?: "") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Ollama Server verbinden") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Server-Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = url,
          onValueChange = { url = it },
          label = { Text("Basis-URL") },
          placeholder = { Text("http://192.168.1.50:11434") },
          textStyle = MonoTextStyle,
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = apiKey,
          onValueChange = { apiKey = it },
          label = { Text("API-Key / Bearer Token (optional)") },
          textStyle = MonoTextStyle,
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = model,
          onValueChange = { model = it },
          label = { Text("Modellname (optional, wird auch geladen)") },
          placeholder = { Text("z. B. llama3.2:3b oder qwen2.5:7b") },
          textStyle = MonoTextStyle,
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Self-Hosted / LAN-Server", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = isLocal, onCheckedChange = { isLocal = it })
        }
      }
    },
    confirmButton = {
      Button(onClick = { onSave(name, url, apiKey, isLocal, model) }) {
        Text("Speichern & Testen")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Abbrechen") }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookAndFeelPane(
  themeMode: ThemeMode,
  accentColorArgb: Long,
  systemPrompt: String,
  temperature: Float,
  contextSize: Int,
  onThemeModeChange: (ThemeMode) -> Unit,
  onAccentColorChange: (Long) -> Unit,
  onSaveInference: (String, Float, Int) -> Unit,
) {
  var promptText by remember(systemPrompt) { mutableStateOf(systemPrompt) }
  var tempVal by remember(temperature) { mutableFloatStateOf(temperature) }
  var ctxSize by remember(contextSize) { mutableIntStateOf(contextSize) }

  val currentHue = remember(accentColorArgb) {
    val hsl = FloatArray(3)
    androidx.core.graphics.ColorUtils.colorToHSL(accentColorArgb.toInt(), hsl)
    hsl[0]
  }
  var sliderHue by remember(accentColorArgb) { mutableFloatStateOf(currentHue) }

  Column(
    modifier =
      Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
      Text("Erscheinungsbild & Akzentfarbe", style = MaterialTheme.typography.titleMedium)
    }

    Text("Hell-/Dunkel-Modus", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      ThemeMode.entries.forEach { mode ->
        FilterChip(
          selected = themeMode == mode,
          onClick = { onThemeModeChange(mode) },
          label = { Text(mode.labelDe) },
        )
      }
    }

    Text("Akzentfarbe wählen", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      AccentPresets.forEach { preset ->
        val selected = accentColorArgb == preset.argb
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.clickable { onAccentColorChange(preset.argb) },
        ) {
          Box(
            modifier =
              Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color(preset.argb))
                .border(
                  width = if (selected) 3.dp else 1.dp,
                  color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                  shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
          ) {
            if (selected) {
              Icon(Icons.Filled.Check, contentDescription = preset.nameDe, tint = Color.White)
            }
          }
          Spacer(Modifier.height(4.dp))
          Text(preset.nameDe, style = MaterialTheme.typography.labelSmall)
        }
      }
    }

    Text("Freier Farbton-Regler", style = MaterialTheme.typography.labelLarge)
    Slider(
      value = sliderHue,
      onValueChange = { newHue ->
        sliderHue = newHue
        val rgb = androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(newHue, 0.85f, 0.52f))
        onAccentColorChange(Color(rgb).toArgb().toLong() and 0xFFFFFFFFL)
      },
      valueRange = 0f..360f,
      modifier = Modifier.fillMaxWidth().testTag("accent_hue_slider"),
    )

    HorizontalDivider()
    Text("KI-Inferenz-Parameter", style = MaterialTheme.typography.titleMedium)

    OutlinedTextField(
      value = promptText,
      onValueChange = { promptText = it },
      label = { Text("System-Prompt") },
      minLines = 3,
      maxLines = 6,
      modifier = Modifier.fillMaxWidth(),
    )

    Text("Temperatur: ${String.format(java.util.Locale.GERMANY, "%.2f", tempVal)}", style = MaterialTheme.typography.labelLarge)
    Slider(
      value = tempVal,
      onValueChange = { tempVal = it },
      valueRange = 0f..1.2f,
    )

    Text("Kontextgröße (Tokens)", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(1024, 2048, 4096).forEach { sz ->
        FilterChip(
          selected = ctxSize == sz,
          onClick = { ctxSize = sz },
          label = { Text("$sz") },
        )
      }
    }

    Button(
      onClick = { onSaveInference(promptText, tempVal, ctxSize) },
      modifier = Modifier.align(Alignment.End),
    ) {
      Text("KI-Parameter speichern")
    }
  }
}

private fun formatBytes(bytes: Long): String {
  if (bytes <= 0L) return "0 MB"
  val mb = bytes / (1024.0 * 1024.0)
  return if (mb >= 1024.0) {
    String.format(java.util.Locale.GERMANY, "%.2f GB", mb / 1024.0)
  } else {
    String.format(java.util.Locale.GERMANY, "%.1f MB", mb)
  }
}
