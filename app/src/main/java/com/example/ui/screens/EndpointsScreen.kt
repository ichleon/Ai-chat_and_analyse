package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ApiEndpointEntity
import com.example.data.local.HttpMethod
import com.example.data.local.SaveMode
import com.example.data.network.ApiCallResult
import com.example.data.network.ApiHeaderItem
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.EndpointsViewModel

@Composable
fun EndpointsScreen(
  viewModel: EndpointsViewModel,
  modifier: Modifier = Modifier,
) {
  val endpoints by viewModel.endpoints.collectAsStateWithLifecycle()
  val execState by viewModel.executionState.collectAsStateWithLifecycle()

  var editingEndpoint by remember { mutableStateOf<ApiEndpointEntity?>(null) }
  var showEditor by remember { mutableStateOf(false) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    floatingActionButton = {
      FloatingActionButton(
        onClick = {
          editingEndpoint = null
          showEditor = true
        },
        modifier = Modifier.testTag("add_endpoint_fab"),
      ) {
        Icon(Icons.Filled.Add, contentDescription = "Neuer API-Endpunkt")
      }
    },
  ) { innerPadding ->
    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("API-Endpunkte", style = MaterialTheme.typography.headlineMedium)
        Text(
          "URL, HTTP-Header & JSON-Body bearbeiten und direkt in SQLite speichern.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      if (endpoints.isEmpty()) {
        Box(
          modifier = Modifier.fillMaxSize().padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(20.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                Icons.Filled.Api,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp),
              )
              Text("Noch keine API-Endpunkte", style = MaterialTheme.typography.titleLarge)
              Text(
                "Lege deinen eigenen Endpunkt an oder teste direkt mit einer öffentlichen Live-API:",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { viewModel.addQuickRealWorldTemplate("weather") }) {
                  Text("Wetter-API")
                }
                OutlinedButton(onClick = { viewModel.addQuickRealWorldTemplate("posts") }) {
                  Text("JSON-Posts")
                }
              }
              Button(
                onClick = {
                  editingEndpoint = null
                  showEditor = true
                }
              ) {
                Text("Eigenen Endpunkt anlegen")
              }
            }
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(endpoints, key = { it.id }) { ep ->
            EndpointCard(
              endpoint = ep,
              isRunning = execState.isRunning && execState.endpointId == ep.id,
              onRun = { viewModel.executeEndpoint(ep) },
              onEdit = {
                editingEndpoint = ep
                showEditor = true
              },
              onDelete = { viewModel.deleteEndpoint(ep.id) },
            )
          }
        }
      }
    }
  }

  if (showEditor) {
    EndpointEditorDialog(
      initial = editingEndpoint,
      onDismiss = { showEditor = false },
      onSave = { name, method, url, headers, body, saveToSql, tableName, jsonRoot, saveMode ->
        viewModel.saveEndpoint(
          existingId = editingEndpoint?.id,
          name = name,
          method = method,
          url = url,
          headers = headers,
          bodyJson = body,
          saveToSql = saveToSql,
          targetTableName = tableName,
          jsonRootPath = jsonRoot,
          saveMode = saveMode,
        )
        showEditor = false
      },
    )
  }

  val result = execState.result
  if (result != null) {
    ApiResultDialog(result = result, onDismiss = { viewModel.clearExecutionResult() })
  }
}

@Composable
private fun EndpointCard(
  endpoint: ApiEndpointEntity,
  isRunning: Boolean,
  onRun: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val headersCount = remember(endpoint.headersJson) { ApiHeaderItem.listFromJson(endpoint.headersJson).size }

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
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.primaryContainer,
        ) {
          Text(
            text = endpoint.method,
            style = MonoTextStyle,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
        Text(
          text = endpoint.name,
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_endpoint_${endpoint.id}")) {
          Icon(Icons.Filled.Edit, contentDescription = "Endpunkt bearbeiten")
        }
        IconButton(onClick = onDelete) {
          Icon(Icons.Filled.Delete, contentDescription = "Endpunkt löschen", tint = StatusError)
        }
      }

      Text(
        text = endpoint.url,
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text(
            text = "$headersCount Header • ${if (endpoint.saveToSql) "SQL → ${endpoint.targetTableName}" else "Nur Vorschau"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (endpoint.lastStatusCode != null) {
            val ok = endpoint.lastStatusCode in 200..299
            Text(
              text = "Letzter Lauf: HTTP ${endpoint.lastStatusCode} (${endpoint.lastLatencyMs ?: 0} ms)",
              style = MaterialTheme.typography.labelSmall,
              color = if (ok) StatusSuccess else StatusError,
            )
          }
        }

        Button(
          onClick = onRun,
          enabled = !isRunning,
          modifier = Modifier.testTag("run_endpoint_${endpoint.id}"),
        ) {
          if (isRunning) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          } else {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Senden")
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun EndpointEditorDialog(
  initial: ApiEndpointEntity?,
  onDismiss: () -> Unit,
  onSave: (
    name: String,
    method: HttpMethod,
    url: String,
    headers: List<ApiHeaderItem>,
    body: String,
    saveToSql: Boolean,
    tableName: String,
    jsonRoot: String,
    saveMode: SaveMode,
  ) -> Unit,
) {
  var name by remember { mutableStateOf(initial?.name ?: "") }
  var method by remember {
    mutableStateOf(
      runCatching { HttpMethod.valueOf(initial?.method ?: "GET") }.getOrDefault(HttpMethod.GET)
    )
  }
  var url by remember { mutableStateOf(initial?.url ?: "https://") }
  val headers = remember {
    mutableStateListOf<ApiHeaderItem>().apply {
      addAll(
        if (initial != null) ApiHeaderItem.listFromJson(initial.headersJson)
        else listOf(ApiHeaderItem("Accept", "application/json", true))
      )
    }
  }
  var body by remember { mutableStateOf(initial?.bodyJson ?: "") }
  var saveToSql by remember { mutableStateOf(initial?.saveToSql ?: true) }
  var tableName by remember { mutableStateOf(initial?.targetTableName ?: "") }
  var jsonRoot by remember { mutableStateOf(initial?.jsonRootPath ?: "") }
  var saveMode by remember {
    mutableStateOf(
      runCatching { SaveMode.valueOf(initial?.saveMode ?: SaveMode.APPEND.name) }
        .getOrDefault(SaveMode.APPEND)
    )
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Scaffold(
      modifier = Modifier.fillMaxSize().imePadding(),
      contentWindowInsets = WindowInsets.safeDrawing,
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = if (initial == null) "Neuer API-Endpunkt" else "Endpunkt bearbeiten",
              style = MaterialTheme.typography.titleLarge,
            )
          },
          navigationIcon = {
            IconButton(onClick = onDismiss) {
              Icon(Icons.Filled.Close, contentDescription = "Schließen")
            }
          },
          actions = {
            Button(
              onClick = {
                onSave(name, method, url, headers.toList(), body, saveToSql, tableName, jsonRoot, saveMode)
              },
              modifier = Modifier.padding(end = 8.dp).testTag("save_endpoint_button"),
            ) {
              Text("Speichern")
            }
          },
        )
      },
    ) { innerPadding ->
      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Bezeichnung") },
          placeholder = { Text("z. B. Wetterdaten Berlin") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("endpoint_name_input"),
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("HTTP-Methode", style = MaterialTheme.typography.labelLarge)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HttpMethod.entries.forEach { m ->
              FilterChip(
                selected = method == m,
                onClick = { method = m },
                label = { Text(m.label) },
              )
            }
          }
        }

        OutlinedTextField(
          value = url,
          onValueChange = { url = it },
          label = { Text("Endpunkt-URL") },
          placeholder = { Text("https://api.example.com/v1/data") },
          textStyle = MonoTextStyle,
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth().testTag("endpoint_url_input"),
        )

        HorizontalDivider()

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column {
            Text("HTTP-Header (${headers.size})", style = MaterialTheme.typography.titleMedium)
            Text(
              "Authorization, Content-Type oder eigene Header",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          OutlinedButton(onClick = { headers.add(ApiHeaderItem("", "", true)) }) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Header")
          }
        }

        if (headers.isEmpty()) {
          Text(
            text = "Keine benutzerdefinierten Header hinzugefügt.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          headers.forEachIndexed { idx, h ->
            Surface(
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.surfaceContainer,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    MaterialTheme.shapes.medium,
                  ),
            ) {
              Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Switch(
                      checked = h.enabled,
                      onCheckedChange = { headers[idx] = h.copy(enabled = it) },
                    )
                    Text(
                      text = if (h.enabled) "Header #${idx + 1} aktiv" else "Header #${idx + 1} deaktiviert",
                      style = MaterialTheme.typography.labelLarge,
                    )
                  }
                  IconButton(onClick = { headers.removeAt(idx) }) {
                    Icon(
                      Icons.Filled.Delete,
                      contentDescription = "Header entfernen",
                      tint = StatusError,
                    )
                  }
                }

                OutlinedTextField(
                  value = h.key,
                  onValueChange = { headers[idx] = h.copy(key = it) },
                  label = { Text("Header-Name (Key)") },
                  placeholder = { Text("z. B. Authorization") },
                  singleLine = true,
                  textStyle = MonoTextStyle,
                  modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                  value = h.value,
                  onValueChange = { headers[idx] = h.copy(value = it) },
                  label = { Text("Header-Wert (Value)") },
                  placeholder = { Text("z. B. Bearer <token>") },
                  textStyle = MonoTextStyle,
                  minLines = 1,
                  maxLines = 3,
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }
        }

        if (method.supportsBody) {
          HorizontalDivider()
          OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            label = { Text("Request Body (JSON)") },
            placeholder = { Text("{\n  \"key\": \"wert\"\n}") },
            textStyle = MonoTextStyle,
            minLines = 5,
            maxLines = 12,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        HorizontalDivider()
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier =
            Modifier
              .fillMaxWidth()
              .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                MaterialTheme.shapes.medium,
              ),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                  Icons.Filled.Storage,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Antwort in SQL-Datenbank speichern", style = MaterialTheme.typography.titleSmall)
              }
              Switch(checked = saveToSql, onCheckedChange = { saveToSql = it })
            }

            if (saveToSql) {
              OutlinedTextField(
                value = tableName,
                onValueChange = { tableName = it },
                label = { Text("SQL-Tabellenname (optional)") },
                placeholder = { Text("z. B. ep_sensordaten") },
                singleLine = true,
                textStyle = MonoTextStyle,
                modifier = Modifier.fillMaxWidth(),
              )
              OutlinedTextField(
                value = jsonRoot,
                onValueChange = { jsonRoot = it },
                label = { Text("JSON-Wurzelpfad (optional)") },
                placeholder = { Text("z. B. data.items oder leer für Root") },
                singleLine = true,
                textStyle = MonoTextStyle,
                modifier = Modifier.fillMaxWidth(),
              )
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SaveMode.entries.forEach { sm ->
                  FilterChip(
                    selected = saveMode == sm,
                    onClick = { saveMode = sm },
                    label = { Text(sm.labelDe) },
                  )
                }
              }
            }
          }
        }

        Spacer(Modifier.height(24.dp))
      }
    }
  }
}

@Composable
private fun ApiResultDialog(
  result: ApiCallResult,
  onDismiss: () -> Unit,
) {
  var tab by remember { mutableIntStateOf(0) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = if (result.statusCode != null) "HTTP ${result.statusCode}" else "Fehler",
          color = if (result.success) StatusSuccess else StatusError,
          fontWeight = FontWeight.Bold,
        )
        Text("• ${result.latencyMs} ms", style = MaterialTheme.typography.bodyMedium)
      }
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (result.savedTableName != null) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = StatusSuccess.copy(alpha = 0.16f),
          ) {
            Text(
              text = "${result.rowsSaved} Zeilen in SQL-Tabelle '${result.savedTableName}' gespeichert.",
              style = MaterialTheme.typography.labelMedium,
              color = StatusSuccess,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
        if (result.errorMessage != null) {
          Text(result.errorMessage, color = StatusError, style = MaterialTheme.typography.bodySmall)
        }

        TabRow(selectedTabIndex = tab) {
          Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Body") })
          Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Header (${result.responseHeaders.size})") })
        }

        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .height(240.dp)
              .verticalScroll(rememberScrollState())
              .horizontalScroll(rememberScrollState()),
        ) {
          if (tab == 0) {
            Text(
              text = result.prettyBody.ifBlank { "<Leere Antwort>" },
              style = MonoTextStyle,
            )
          } else {
            Text(
              text =
                result.responseHeaders.entries.joinToString("\n") { "${it.key}: ${it.value}" }
                  .ifBlank { "<Keine Header>" },
              style = MonoTextStyle,
            )
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss) { Text("Schließen") }
    },
  )
}
