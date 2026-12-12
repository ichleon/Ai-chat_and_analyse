package com.example.ui.screens

import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cron.CronSchedulerManager
import com.example.data.local.ApiEndpointEntity
import com.example.data.local.CronExecutionMode
import com.example.data.local.CronJobEntity
import com.example.data.local.ExecutionLogEntity
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.CronViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CronjobsScreen(
  viewModel: CronViewModel,
  modifier: Modifier = Modifier,
) {
  val jobs by viewModel.cronJobs.collectAsStateWithLifecycle()
  val endpoints by viewModel.endpoints.collectAsStateWithLifecycle()
  val logs by viewModel.logs.collectAsStateWithLifecycle()
  val countdowns by viewModel.liveCountdowns.collectAsStateWithLifecycle()
  val runningJobs by viewModel.runningJobs.collectAsStateWithLifecycle()

  var selectedTab by remember { mutableIntStateOf(0) }
  var editingJob by remember { mutableStateOf<CronJobEntity?>(null) }
  var showEditor by remember { mutableStateOf(false) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    floatingActionButton = {
      if (endpoints.isNotEmpty() && selectedTab == 0) {
        FloatingActionButton(
          onClick = {
            editingJob = null
            showEditor = true
          },
          modifier = Modifier.testTag("add_cronjob_fab"),
        ) {
          Icon(Icons.Filled.Add, contentDescription = "Neuer Cronjob")
        }
      }
    },
  ) { innerPadding ->
    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Cronjob-Editor", style = MaterialTheme.typography.headlineMedium)
        Text(
          "WorkManager-Hintergrundjobs & Live-Ticker für automatische API-Abrufe.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      TabRow(selectedTabIndex = selectedTab) {
        Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Jobs (${jobs.size})") })
        Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Protokoll (${logs.size})") })
      }

      if (selectedTab == 0) {
        if (jobs.isEmpty()) {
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
                  Icons.Filled.Schedule,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(44.dp),
                )
                Text("Keine Cronjobs aktiv", style = MaterialTheme.typography.titleLarge)
                Text(
                  if (endpoints.isEmpty()) {
                    "Lege zuerst einen API-Endpunkt im Tab 'APIs' an, um automatische Abrufe zu planen."
                  } else {
                    "Automatisiere API-Abrufe per WorkManager (ab 15 Min) oder Live-Ticker (sekundengenau)."
                  },
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (endpoints.isNotEmpty()) {
                  Button(
                    onClick = {
                      editingJob = null
                      showEditor = true
                    }
                  ) {
                    Text("Cronjob erstellen")
                  }
                }
              }
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            items(jobs, key = { it.id }) { job ->
              val epName = endpoints.firstOrNull { it.id == job.endpointId }?.name ?: "Unbekannter Endpunkt"
              CronJobCard(
                job = job,
                endpointName = epName,
                countdownSec = countdowns[job.id],
                isRunning = job.id in runningJobs,
                onToggle = { viewModel.toggleEnabled(job, it) },
                onRunNow = { viewModel.runNow(job) },
                onEdit = {
                  editingJob = job
                  showEditor = true
                },
                onDelete = { viewModel.deleteJob(job.id) },
              )
            }
          }
        }
      } else {
        Column(modifier = Modifier.fillMaxSize()) {
          if (logs.isNotEmpty()) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
              horizontalArrangement = Arrangement.End,
            ) {
              OutlinedButton(onClick = { viewModel.clearLogs() }) {
                Text("Protokoll leeren")
              }
            }
          }
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(logs, key = { it.id }) { log ->
              ExecutionLogRow(log = log)
            }
          }
        }
      }
    }
  }

  if (showEditor) {
    CronJobEditorDialog(
      initial = editingJob,
      endpoints = endpoints,
      onDismiss = { showEditor = false },
      onSave = { name, endpointId, intervalSec, mode, enabled ->
        viewModel.saveJob(editingJob?.id, name, endpointId, intervalSec, mode, enabled)
        showEditor = false
      },
    )
  }
}

@Composable
private fun CronJobCard(
  job: CronJobEntity,
  endpointName: String,
  countdownSec: Long?,
  isRunning: Boolean,
  onToggle: (Boolean) -> Unit,
  onRunNow: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val mode =
    runCatching { CronExecutionMode.valueOf(job.executionMode) }
      .getOrDefault(CronExecutionMode.WORK_MANAGER)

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
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = job.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "Ziel: $endpointName",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(checked = job.isEnabled, onCheckedChange = onToggle)
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
          Text(
            text = job.cronExpression,
            style = MonoTextStyle,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
        Text(
          text = CronSchedulerManager.formatIntervalDe(job.intervalSeconds),
          style = MaterialTheme.typography.labelMedium,
        )
        if (countdownSec != null) {
          Text(
            text = "• Nächster Tick: ${countdownSec}s",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      Text(
        text = mode.labelDe,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (job.lastRunMessage.isNotBlank()) {
        Text(
          text = "Letzter Lauf: ${job.lastRunMessage}",
          style = MaterialTheme.typography.bodySmall,
          color = if (job.lastRunSuccess == true) StatusSuccess else StatusError,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onEdit) {
          Icon(Icons.Filled.Edit, contentDescription = "Cronjob bearbeiten")
        }
        IconButton(onClick = onDelete) {
          Icon(Icons.Filled.Delete, contentDescription = "Cronjob löschen", tint = StatusError)
        }
        Spacer(Modifier.width(4.dp))
        OutlinedButton(onClick = onRunNow, enabled = !isRunning) {
          if (isRunning) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          } else {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Jetzt")
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CronJobEditorDialog(
  initial: CronJobEntity?,
  endpoints: List<ApiEndpointEntity>,
  onDismiss: () -> Unit,
  onSave: (String, Long, Long, CronExecutionMode, Boolean) -> Unit,
) {
  var name by remember { mutableStateOf(initial?.name ?: "API-Auto-Sync") }
  var selectedEndpointId by remember {
    mutableLongStateOf(initial?.endpointId ?: endpoints.firstOrNull()?.id ?: 0L)
  }
  var intervalSeconds by remember { mutableLongStateOf(initial?.intervalSeconds ?: 900L) }
  var customIntervalInput by remember { mutableStateOf((initial?.intervalSeconds ?: 900L).toString()) }
  var mode by remember {
    mutableStateOf(
      runCatching { CronExecutionMode.valueOf(initial?.executionMode ?: CronExecutionMode.WORK_MANAGER.name) }
        .getOrDefault(CronExecutionMode.WORK_MANAGER)
    )
  }
  var enabled by remember { mutableStateOf(initial?.isEnabled ?: true) }

  val presets =
    listOf(
      15L to "15 Sek (Live)",
      60L to "1 Min (Live)",
      300L to "5 Min (Live)",
      900L to "15 Min (Work)",
      3600L to "1 Std (Work)",
      86400L to "24 Std (Work)",
    )

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (initial == null) "Neuer Cronjob" else "Cronjob bearbeiten") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Job-Bezeichnung") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Text("Ziel-Endpunkt", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          endpoints.forEach { ep ->
            FilterChip(
              selected = selectedEndpointId == ep.id,
              onClick = { selectedEndpointId = ep.id },
              label = { Text(ep.name) },
            )
          }
        }

        HorizontalDivider()
        Text("Ausführungsmodus", style = MaterialTheme.typography.labelLarge)
        CronExecutionMode.entries.forEach { m ->
          FilterChip(
            selected = mode == m,
            onClick = {
              mode = m
              if (m == CronExecutionMode.WORK_MANAGER && intervalSeconds < 900L) {
                intervalSeconds = 900L
                customIntervalInput = "900"
              }
            },
            label = { Text(m.labelDe) },
          )
        }

        Text("Schnellwahl Intervall", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          presets.forEach { (sec, label) ->
            FilterChip(
              selected = intervalSeconds == sec,
              onClick = {
                intervalSeconds = sec
                customIntervalInput = sec.toString()
                mode =
                  if (sec < 900L) CronExecutionMode.LIVE_TICKER
                  else CronExecutionMode.WORK_MANAGER
              },
              label = { Text(label) },
            )
          }
        }

        OutlinedTextField(
          value = customIntervalInput,
          onValueChange = { raw ->
            customIntervalInput = raw.filter { it.isDigit() }
            val parsed = customIntervalInput.toLongOrNull()
            if (parsed != null && parsed > 0L) {
              intervalSeconds = parsed
            }
          },
          label = { Text("Intervall in Sekunden") },
          supportingText = {
            Text(
              "Cron-Vorschau: ${CronSchedulerManager.buildCronExpression(intervalSeconds)}" +
                if (mode == CronExecutionMode.WORK_MANAGER && intervalSeconds < 900L)
                  " (WorkManager nutzt mind. 900s)"
                else ""
            )
          },
          textStyle = MonoTextStyle,
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Sofort aktivieren", style = MaterialTheme.typography.titleSmall)
          Switch(checked = enabled, onCheckedChange = { enabled = it })
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(name, selectedEndpointId, intervalSeconds, mode, enabled) },
        enabled = selectedEndpointId > 0L,
        modifier = Modifier.testTag("save_cronjob_button"),
      ) {
        Text("Speichern")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Abbrechen") }
    },
  )
}

@Composable
private fun ExecutionLogRow(log: ExecutionLogEntity) {
  val fmt = remember { SimpleDateFormat("dd.MM HH:mm:ss", Locale.GERMANY) }
  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceContainer,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = if (log.success) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
        contentDescription = null,
        tint = if (log.success) StatusSuccess else StatusError,
        modifier = Modifier.size(20.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "${log.endpointName} • ${log.triggerSource}",
          style = MaterialTheme.typography.titleSmall,
        )
        Text(
          text = log.message,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text(
        text = fmt.format(Date(log.executedAt)),
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
