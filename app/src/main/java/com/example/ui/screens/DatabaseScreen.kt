package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.data.ai.ChartType
import com.example.data.local.SqlQueryResult
import com.example.ui.components.InteractiveChartCard
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.StatusError
import com.example.ui.viewmodel.DatabaseViewModel

@Composable
fun DatabaseScreen(
  viewModel: DatabaseViewModel,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var selectedTab by remember { mutableIntStateOf(0) }
  var editingCell by remember { mutableStateOf<CellEditTarget?>(null) }
  var showAddRowDialog by remember { mutableStateOf(false) }
  var showChartDialog by remember { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxSize()) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
      Text("SQL-Datenbank", style = MaterialTheme.typography.headlineMedium)
      Text(
        "Automatisch extrahierte Tabellen ansehen, Zellen bearbeiten & SQL ausführen.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    TabRow(selectedTabIndex = selectedTab) {
      Tab(
        selected = selectedTab == 0,
        onClick = { selectedTab = 0 },
        text = { Text("Tabellen (${state.tables.size})") },
      )
      Tab(
        selected = selectedTab == 1,
        onClick = { selectedTab = 1 },
        text = { Text("SQL-Konsole") },
      )
    }

    if (selectedTab == 0) {
      if (state.tables.isEmpty()) {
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
                Icons.Filled.Storage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp),
              )
              Text("Noch keine SQL-Tabellen", style = MaterialTheme.typography.titleLarge)
              Text(
                "Sobald ein API-Endpunkt mit aktivierter SQL-Speicherung ausgeführt wird, entstehen hier automatisch Spalten und Zeilen.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        // Table Selector Chips
        LazyRow(
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(state.tables, key = { it.tableName }) { t ->
            FilterChip(
              selected = state.selectedTableName == t.tableName,
              onClick = { viewModel.selectTable(t.tableName) },
              label = { Text("${t.tableName} (${t.rowCount})") },
            )
          }
        }

        // Toolbar: Search + Add Row + Chart + Drop Table
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedTextField(
            value = state.searchQuery,
            onValueChange = { viewModel.updateSearch(it) },
            placeholder = { Text("Suchen...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("db_search_input"),
          )
          IconButton(
            onClick = { showAddRowDialog = true },
            modifier = Modifier.testTag("db_add_row_button"),
          ) {
            Icon(Icons.Filled.Add, contentDescription = "Zeile hinzufügen")
          }
          IconButton(
            onClick = { showChartDialog = true },
            modifier = Modifier.testTag("db_chart_button"),
          ) {
            Icon(Icons.Filled.BarChart, contentDescription = "Diagramm erstellen")
          }
          IconButton(onClick = { viewModel.dropSelectedTable() }) {
            Icon(Icons.Filled.DeleteForever, contentDescription = "Tabelle löschen", tint = StatusError)
          }
        }

        if (state.quickChart != null) {
          Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              InteractiveChartCard(spec = state.quickChart!!)
              TextButton(
                onClick = { viewModel.clearQuickChart() },
                modifier = Modifier.align(Alignment.End),
              ) {
                Text("Diagramm ausblenden")
              }
            }
          }
        }

        // Scrollable Interactive Data Grid
        val tableData = state.tableData
        if (tableData.columns.isNotEmpty()) {
          val horizScroll = rememberScrollState()
          Column(modifier = Modifier.weight(1f).padding(top = 8.dp)) {
            Text(
              text = "Tippe auf eine Zelle zum Bearbeiten • Spaltenkopf zum Sortieren",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyColumn(modifier = Modifier.fillMaxSize()) {
              item(key = "header_row") {
                Row(
                  modifier =
                    Modifier
                      .horizontalScroll(horizScroll)
                      .background(MaterialTheme.colorScheme.surfaceContainer)
                      .padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  tableData.columns.forEach { col ->
                    val marker =
                      if (state.sortColumn == col) {
                        if (state.sortAsc) " ▲" else " ▼"
                      } else ""
                    Text(
                      text = "$col$marker",
                      style = MonoTextStyle,
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.primary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier =
                        Modifier
                          .width(136.dp)
                          .clickable { viewModel.toggleSort(col) }
                          .padding(end = 8.dp),
                    )
                  }
                  Text(
                    text = "Aktion",
                    style = MonoTextStyle,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(64.dp),
                  )
                }
              }

              itemsIndexed(tableData.rows) { rowIdx, row ->
                val pkCol = tableData.columns.first()
                val pkVal = row.firstOrNull() ?: ""
                Row(
                  modifier =
                    Modifier
                      .horizontalScroll(horizScroll)
                      .background(
                        if (rowIdx % 2 == 0) MaterialTheme.colorScheme.surface
                        else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.45f)
                      )
                      .padding(horizontal = 12.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  tableData.columns.forEachIndexed { colIdx, colName ->
                    val cellVal = row.getOrElse(colIdx) { "" }
                    val editable = colName != "_id" && colName != "_fetched_at" && colName != "_endpoint_id"
                    Text(
                      text = cellVal,
                      style = MonoTextStyle,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                      modifier =
                        Modifier
                          .width(136.dp)
                          .then(
                            if (editable) {
                              Modifier.clickable {
                                editingCell = CellEditTarget(pkCol, pkVal, colName, cellVal)
                              }
                            } else Modifier
                          )
                          .padding(top = 6.dp, bottom = 6.dp, end = 8.dp),
                    )
                  }
                  IconButton(
                    onClick = { viewModel.deleteRow(pkCol, pkVal) },
                    modifier = Modifier.width(64.dp),
                  ) {
                    Icon(
                      Icons.Filled.Delete,
                      contentDescription = "Zeile löschen",
                      tint = StatusError,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    } else {
      // SQL Console Sub-Tab
      SqlConsolePane(
        sqlInput = state.sqlConsoleInput,
        result = state.sqlConsoleResult,
        tables = state.tables.map { it.tableName },
        onInputChange = { viewModel.updateSqlConsoleInput(it) },
        onRun = { viewModel.runSqlConsole() },
      )
    }
  }

  val cell = editingCell
  if (cell != null) {
    var editedText by remember(cell) { mutableStateOf(cell.currentValue) }
    AlertDialog(
      onDismissRequest = { editingCell = null },
      title = { Text("Zelle bearbeiten: ${cell.columnName}") },
      text = {
        OutlinedTextField(
          value = editedText,
          onValueChange = { editedText = it },
          label = { Text("Neuer Wert (oder NULL)") },
          textStyle = MonoTextStyle,
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateCell(cell.pkCol, cell.pkVal, cell.columnName, editedText)
            editingCell = null
          }
        ) {
          Text("Speichern")
        }
      },
      dismissButton = {
        TextButton(onClick = { editingCell = null }) { Text("Abbrechen") }
      },
    )
  }

  if (showAddRowDialog) {
    val editableCols =
      state.tableData.columns.filter { it !in setOf("_id", "_fetched_at", "_endpoint_id") }
    val fieldValues = remember(editableCols) { mutableStateMapOf<String, String>() }
    AlertDialog(
      onDismissRequest = { showAddRowDialog = false },
      title = { Text("Neue Zeile in ${state.selectedTableName}") },
      text = {
        Column(
          modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          editableCols.forEach { col ->
            OutlinedTextField(
              value = fieldValues[col] ?: "",
              onValueChange = { fieldValues[col] = it },
              label = { Text(col) },
              textStyle = MonoTextStyle,
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.insertRow(fieldValues.toMap())
            showAddRowDialog = false
          }
        ) {
          Text("Einfügen")
        }
      },
      dismissButton = {
        TextButton(onClick = { showAddRowDialog = false }) { Text("Abbrechen") }
      },
    )
  }

  if (showChartDialog) {
    QuickTableChartDialog(
      columns = state.tableData.columns,
      onDismiss = { showChartDialog = false },
      onCreate = { labelCol, valCol, type ->
        viewModel.generateQuickChartFromCurrentTable(labelCol, valCol, type)
        showChartDialog = false
      },
    )
  }
}

private data class CellEditTarget(
  val pkCol: String,
  val pkVal: String,
  val columnName: String,
  val currentValue: String,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickTableChartDialog(
  columns: List<String>,
  onDismiss: () -> Unit,
  onCreate: (String, String, ChartType) -> Unit,
) {
  val usableCols = columns.filter { it != "_fetched_at" && it != "_endpoint_id" }
  var labelCol by remember { mutableStateOf(usableCols.firstOrNull() ?: "") }
  var valueCol by remember { mutableStateOf(usableCols.getOrElse(1) { usableCols.firstOrNull() ?: "" }) }
  var chartType by remember { mutableStateOf(ChartType.BAR) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Diagramm aus Tabelle erstellen") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text("Diagrammtyp", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          ChartType.entries.forEach { t ->
            FilterChip(
              selected = chartType == t,
              onClick = { chartType = t },
              label = { Text(t.labelDe) },
            )
          }
        }
        Text("Beschriftungs-Spalte (X)", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          usableCols.forEach { c ->
            FilterChip(selected = labelCol == c, onClick = { labelCol = c }, label = { Text(c) })
          }
        }
        Text("Werte-Spalte (Y, numerisch)", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          usableCols.forEach { c ->
            FilterChip(selected = valueCol == c, onClick = { valueCol = c }, label = { Text(c) })
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = { onCreate(labelCol, valueCol, chartType) }) { Text("Zeichnen") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Abbrechen") }
    },
  )
}

@Composable
private fun SqlConsolePane(
  sqlInput: String,
  result: SqlQueryResult?,
  tables: List<String>,
  onInputChange: (String) -> Unit,
  onRun: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (tables.isNotEmpty()) {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(tables) { t ->
          OutlinedButton(onClick = { onInputChange("SELECT * FROM \"$t\" LIMIT 50;") }) {
            Text(t, style = MonoTextStyle)
          }
        }
      }
    }

    OutlinedTextField(
      value = sqlInput,
      onValueChange = onInputChange,
      label = { Text("SQL-Abfrage (SELECT, UPDATE, DELETE, ...)") },
      textStyle = MonoTextStyle,
      minLines = 4,
      maxLines = 7,
      modifier = Modifier.fillMaxWidth().testTag("sql_console_input"),
    )

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
      Button(onClick = onRun, modifier = Modifier.testTag("run_sql_button")) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("SQL ausführen")
      }
    }

    if (result != null) {
      if (result.error != null) {
        Surface(
          shape = MaterialTheme.shapes.small,
          color = StatusError.copy(alpha = 0.14f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = result.error,
            style = MonoTextStyle,
            color = StatusError,
            modifier = Modifier.padding(12.dp),
          )
        }
      } else {
        val hScroll = rememberScrollState()
        Surface(
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier =
            Modifier
              .weight(1f)
              .fillMaxWidth()
              .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), MaterialTheme.shapes.small),
        ) {
          LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
              Row(
                modifier =
                  Modifier
                    .horizontalScroll(hScroll)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(10.dp)
              ) {
                result.columns.forEach { c ->
                  Text(
                    text = c,
                    style = MonoTextStyle,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(130.dp).padding(end = 8.dp),
                  )
                }
              }
            }
            items(result.rows) { row ->
              Row(modifier = Modifier.horizontalScroll(hScroll).padding(horizontal = 10.dp, vertical = 6.dp)) {
                row.forEach { cell ->
                  Text(
                    text = cell,
                    style = MonoTextStyle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(130.dp).padding(end = 8.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}
