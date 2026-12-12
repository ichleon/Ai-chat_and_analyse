package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.ChartPoint
import com.example.data.ai.ChartSpec
import com.example.data.ai.ChartType
import com.example.data.local.DynamicSqlManager
import com.example.data.local.DynamicTableSummary
import com.example.data.local.SqlQueryResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DatabaseUiState(
  val tables: List<DynamicTableSummary> = emptyList(),
  val selectedTableName: String? = null,
  val tableData: SqlQueryResult = SqlQueryResult(emptyList(), emptyList()),
  val searchQuery: String = "",
  val sortColumn: String? = null,
  val sortAsc: Boolean = false,
  val sqlConsoleInput: String = "SELECT * FROM ",
  val sqlConsoleResult: SqlQueryResult? = null,
  val quickChart: ChartSpec? = null,
  val statusMessage: String? = null,
)

class DatabaseViewModel(
  private val sqlManager: DynamicSqlManager,
) : ViewModel() {

  private val _uiState = MutableStateFlow(DatabaseUiState())
  val uiState: StateFlow<DatabaseUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      sqlManager.changeVersion.collect {
        refreshTablesAndCurrentData()
      }
    }
  }

  fun refreshTablesAndCurrentData() {
    viewModelScope.launch {
      val tables = sqlManager.listDynamicTables()
      val currentSel = _uiState.value.selectedTableName
      val nextSel =
        when {
          currentSel != null && tables.any { it.tableName == currentSel } -> currentSel
          else -> tables.firstOrNull()?.tableName
        }
      val nextConsole =
        if (_uiState.value.sqlConsoleInput == "SELECT * FROM " && nextSel != null) {
          "SELECT * FROM \"$nextSel\" LIMIT 50;"
        } else _uiState.value.sqlConsoleInput

      _uiState.value =
        _uiState.value.copy(
          tables = tables,
          selectedTableName = nextSel,
          sqlConsoleInput = nextConsole,
        )
      if (nextSel != null) {
        loadTableData(nextSel)
      } else {
        _uiState.value = _uiState.value.copy(tableData = SqlQueryResult(emptyList(), emptyList()))
      }
    }
  }

  fun selectTable(tableName: String) {
    _uiState.value =
      _uiState.value.copy(
        selectedTableName = tableName,
        sortColumn = null,
        searchQuery = "",
        quickChart = null,
        sqlConsoleInput = "SELECT * FROM \"$tableName\" LIMIT 50;",
      )
    viewModelScope.launch { loadTableData(tableName) }
  }

  fun updateSearch(query: String) {
    _uiState.value = _uiState.value.copy(searchQuery = query)
    val table = _uiState.value.selectedTableName ?: return
    viewModelScope.launch { loadTableData(table) }
  }

  fun toggleSort(column: String) {
    val sameCol = _uiState.value.sortColumn == column
    val nextAsc = if (sameCol) !_uiState.value.sortAsc else true
    _uiState.value = _uiState.value.copy(sortColumn = column, sortAsc = nextAsc)
    val table = _uiState.value.selectedTableName ?: return
    viewModelScope.launch { loadTableData(table) }
  }

  private suspend fun loadTableData(tableName: String) {
    val s = _uiState.value
    val res =
      sqlManager.getTableData(
        tableName = tableName,
        searchQuery = s.searchQuery,
        sortColumn = s.sortColumn,
        sortAsc = s.sortAsc,
      )
    _uiState.value = _uiState.value.copy(tableData = res)
  }

  fun updateCell(pkCol: String, pkVal: String, col: String, newValue: String) {
    val table = _uiState.value.selectedTableName ?: return
    viewModelScope.launch {
      val ok = sqlManager.updateCell(table, pkCol, pkVal, col, newValue)
      _uiState.value =
        _uiState.value.copy(
          statusMessage = if (ok) "Zelle aktualisiert." else "Zelle konnte nicht gespeichert werden."
        )
    }
  }

  fun insertRow(values: Map<String, String>) {
    val table = _uiState.value.selectedTableName ?: return
    viewModelScope.launch {
      val ok = sqlManager.insertManualRow(table, values)
      _uiState.value =
        _uiState.value.copy(
          statusMessage = if (ok) "Neue Zeile eingefügt." else "Zeile konnte nicht eingefügt werden."
        )
    }
  }

  fun deleteRow(pkCol: String, pkVal: String) {
    val table = _uiState.value.selectedTableName ?: return
    viewModelScope.launch {
      sqlManager.deleteRow(table, pkCol, pkVal)
    }
  }

  fun dropSelectedTable() {
    val table = _uiState.value.selectedTableName ?: return
    viewModelScope.launch {
      sqlManager.dropTable(table)
      _uiState.value = _uiState.value.copy(quickChart = null, statusMessage = "Tabelle '$table' gelöscht.")
    }
  }

  fun updateSqlConsoleInput(sql: String) {
    _uiState.value = _uiState.value.copy(sqlConsoleInput = sql)
  }

  fun runSqlConsole() {
    val sql = _uiState.value.sqlConsoleInput
    viewModelScope.launch {
      val res = sqlManager.executeSql(sql, readOnly = false)
      _uiState.value = _uiState.value.copy(sqlConsoleResult = res)
    }
  }

  fun generateQuickChartFromCurrentTable(labelCol: String, valueCol: String, type: ChartType) {
    val table = _uiState.value.selectedTableName ?: return
    val data = _uiState.value.tableData
    val lIdx = data.columns.indexOf(labelCol).coerceAtLeast(0)
    val vIdx = data.columns.indexOf(valueCol).coerceAtLeast(0)
    val points =
      data.rows.take(24).mapNotNull { row ->
        val num = row.getOrNull(vIdx)?.replace(",", ".")?.toDoubleOrNull() ?: return@mapNotNull null
        val lbl = row.getOrNull(lIdx)?.take(16) ?: ""
        ChartPoint(lbl, num)
      }
    _uiState.value =
      _uiState.value.copy(
        quickChart =
          ChartSpec(
            title = "$table ($valueCol)",
            chartType = type,
            xLabel = labelCol,
            yLabel = valueCol,
            points = points,
          )
      )
  }

  fun clearQuickChart() {
    _uiState.value = _uiState.value.copy(quickChart = null)
  }

  fun clearStatusMessage() {
    _uiState.value = _uiState.value.copy(statusMessage = null)
  }
}
