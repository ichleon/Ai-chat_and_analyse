package com.example.data.local

import android.content.ContentValues
import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

data class SqlColumnInfo(
  val name: String,
  val type: String,
  val isPrimaryKey: Boolean = false,
)

data class DynamicTableSummary(
  val tableName: String,
  val rowCount: Long,
  val columns: List<SqlColumnInfo>,
)

data class SqlQueryResult(
  val columns: List<String>,
  val rows: List<List<String>>,
  val affectedRows: Int = 0,
  val isSelect: Boolean = true,
  val error: String? = null,
)

class DynamicSqlManager(private val database: AppDatabase) {

  private val _changeVersion = MutableStateFlow(0L)
  val changeVersion: StateFlow<Long> = _changeVersion.asStateFlow()

  private val systemTables =
    setOf(
      "android_metadata",
      "room_master_table",
      "sqlite_sequence",
      "api_endpoints",
      "cron_jobs",
      "execution_logs",
      "local_models",
      "ollama_servers",
      "chat_messages",
    )

  private fun notifyChanged() {
    _changeVersion.value = _changeVersion.value + 1
  }

  private fun writableDb(): SupportSQLiteDatabase = database.openHelper.writableDatabase

  private fun readableDb(): SupportSQLiteDatabase = database.openHelper.readableDatabase

  fun sanitizeIdentifier(raw: String, prefix: String = "col"): String {
    val cleaned =
      raw
        .trim()
        .lowercase()
        .replace(Regex("[^a-z0-9_]"), "_")
        .replace(Regex("_+"), "_")
        .trim('_')
    val base =
      when {
        cleaned.isEmpty() -> "${prefix}_field"
        cleaned.first().isDigit() -> "${prefix}_$cleaned"
        else -> cleaned
      }
    return if (base in reservedSqlKeywords) "${prefix}_$base" else base
  }

  fun deriveTableName(endpointName: String, explicitTableName: String): String {
    val candidate = explicitTableName.ifBlank { endpointName }
    val sanitized = sanitizeIdentifier(candidate, prefix = "ep")
    return if (sanitized in systemTables) "ep_$sanitized" else sanitized
  }

  suspend fun saveJsonPayload(
    endpointId: Long,
    tableName: String,
    jsonString: String,
    jsonRootPath: String,
    saveMode: SaveMode,
  ): Int =
    withContext(Dispatchers.IO) {
      val safeTable = sanitizeIdentifier(tableName, prefix = "ep")
      if (safeTable in systemTables) {
        throw IllegalArgumentException("Systemtabelle '$safeTable' darf nicht überschrieben werden.")
      }

      val parsedRoot = extractRootValue(jsonString, jsonRootPath)
      val objects = normalizeToObjects(parsedRoot)
      if (objects.isEmpty()) return@withContext 0

      val flattenedRows = objects.map { flattenJsonObject(it) }
      val columnTypes = inferColumnTypes(flattenedRows)
      val db = writableDb()
      val now = System.currentTimeMillis()

      db.beginTransaction()
      try {
        ensureTableAndColumns(db, safeTable, columnTypes)
        if (saveMode == SaveMode.REPLACE) {
          db.execSQL("DELETE FROM \"$safeTable\"")
        }

        var inserted = 0
        for (rowMap in flattenedRows) {
          val values = ContentValues()
          values.put("_fetched_at", now)
          values.put("_endpoint_id", endpointId)
          for ((col, rawVal) in rowMap) {
            putTypedValue(values, col, rawVal)
          }
          val rowId = db.insert("\"$safeTable\"", android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, values)
          if (rowId != -1L) inserted++
        }
        db.setTransactionSuccessful()
        notifyChanged()
        inserted
      } finally {
        db.endTransaction()
      }
    }

  suspend fun listDynamicTables(): List<DynamicTableSummary> =
    withContext(Dispatchers.IO) {
      val db = readableDb()
      val tableNames = mutableListOf<String>()
      db.query(
          "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name ASC"
        )
        .use { cursor ->
          while (cursor.moveToNext()) {
            val name = cursor.getString(0)
            if (name !in systemTables) {
              tableNames.add(name)
            }
          }
        }
      tableNames.map { name ->
        val cols = getTableColumns(db, name)
        val count = getRowCount(db, name)
        DynamicTableSummary(tableName = name, rowCount = count, columns = cols)
      }
    }

  suspend fun getTableData(
    tableName: String,
    limit: Int = 200,
    searchQuery: String = "",
    sortColumn: String? = null,
    sortAsc: Boolean = false,
  ): SqlQueryResult =
    withContext(Dispatchers.IO) {
      val safeTable = sanitizeIdentifier(tableName, prefix = "ep")
      val db = readableDb()
      val cols = getTableColumns(db, safeTable)
      if (cols.isEmpty()) {
        return@withContext SqlQueryResult(
          columns = emptyList(),
          rows = emptyList(),
          error = "Tabelle '$safeTable' nicht gefunden.",
        )
      }

      val colNames = cols.map { it.name }
      val orderCol = if (sortColumn != null && sortColumn in colNames) sortColumn else cols.first().name
      val orderDir = if (sortAsc) "ASC" else "DESC"

      val sql = StringBuilder("SELECT * FROM \"$safeTable\"")
      val args = mutableListOf<String>()
      if (searchQuery.isNotBlank()) {
        val likes = colNames.joinToString(" OR ") { "CAST(\"$it\" AS TEXT) LIKE ?" }
        sql.append(" WHERE ($likes)")
        repeat(colNames.size) { args.add("%${searchQuery.trim()}%") }
      }
      sql.append(" ORDER BY \"$orderCol\" $orderDir LIMIT $limit")

      runSelectCursor(db, sql.toString(), args.toTypedArray())
    }

  suspend fun updateCell(
    tableName: String,
    primaryKeyColumn: String,
    primaryKeyValue: String,
    columnToUpdate: String,
    newValue: String,
  ): Boolean =
    withContext(Dispatchers.IO) {
      val safeTable = sanitizeIdentifier(tableName, prefix = "ep")
      if (safeTable in systemTables) return@withContext false
      val db = writableDb()
      val cols = getTableColumns(db, safeTable).map { it.name }
      if (primaryKeyColumn !in cols || columnToUpdate !in cols) return@withContext false

      val values = ContentValues()
      if (newValue.equals("NULL", ignoreCase = true)) {
        values.putNull(columnToUpdate)
      } else {
        val asLong = newValue.toLongOrNull()
        val asDouble = newValue.toDoubleOrNull()
        when {
          asLong != null -> values.put(columnToUpdate, asLong)
          asDouble != null -> values.put(columnToUpdate, asDouble)
          else -> values.put(columnToUpdate, newValue)
        }
      }
      val count = db.update("\"$safeTable\"", 0, values, "\"$primaryKeyColumn\" = ?", arrayOf(primaryKeyValue))
      if (count > 0) notifyChanged()
      count > 0
    }

  suspend fun insertManualRow(tableName: String, fieldValues: Map<String, String>): Boolean =
    withContext(Dispatchers.IO) {
      val safeTable = sanitizeIdentifier(tableName, prefix = "ep")
      if (safeTable in systemTables) return@withContext false
      val db = writableDb()
      val validCols = getTableColumns(db, safeTable).map { it.name }.toSet()
      val cv = ContentValues()
      if ("_fetched_at" in validCols) cv.put("_fetched_at", System.currentTimeMillis())
      if ("_endpoint_id" in validCols) cv.put("_endpoint_id", 0L)
      for ((k, v) in fieldValues) {
        if (k in validCols && k != "_id") {
          if (v.isBlank()) continue
          val l = v.toLongOrNull()
          val d = v.toDoubleOrNull()
          when {
            l != null -> cv.put(k, l)
            d != null -> cv.put(k, d)
            else -> cv.put(k, v)
          }
        }
      }
      val id = db.insert("\"$safeTable\"", android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, cv)
      if (id != -1L) notifyChanged()
      id != -1L
    }

  suspend fun deleteRow(tableName: String, primaryKeyColumn: String, primaryKeyValue: String): Boolean =
    withContext(Dispatchers.IO) {
      val safeTable = sanitizeIdentifier(tableName, prefix = "ep")
      if (safeTable in systemTables) return@withContext false
      val db = writableDb()
      val cols = getTableColumns(db, safeTable).map { it.name }
      if (primaryKeyColumn !in cols) return@withContext false
      val count = db.delete("\"$safeTable\"", "\"$primaryKeyColumn\" = ?", arrayOf(primaryKeyValue))
      if (count > 0) notifyChanged()
      count > 0
    }

  suspend fun dropTable(tableName: String): Boolean =
    withContext(Dispatchers.IO) {
      val safeTable = sanitizeIdentifier(tableName, prefix = "ep")
      if (safeTable in systemTables) return@withContext false
      writableDb().execSQL("DROP TABLE IF EXISTS \"$safeTable\"")
      notifyChanged()
      true
    }

  suspend fun executeSql(sql: String, readOnly: Boolean = false): SqlQueryResult =
    withContext(Dispatchers.IO) {
      val trimmed = sql.trim()
      if (trimmed.isEmpty()) {
        return@withContext SqlQueryResult(emptyList(), emptyList(), error = "SQL-Abfrage ist leer.")
      }
      val upper = trimmed.uppercase()
      val isReadQuery =
        upper.startsWith("SELECT") || upper.startsWith("PRAGMA") || upper.startsWith("WITH")

      if (readOnly && !isReadQuery) {
        return@withContext SqlQueryResult(
          emptyList(),
          emptyList(),
          isSelect = false,
          error = "Nur lesende SELECT-/PRAGMA-Abfragen sind im KI-Tool erlaubt.",
        )
      }

      return@withContext try {
        if (isReadQuery) {
          runSelectCursor(readableDb(), trimmed, emptyArray())
        } else {
          // Guard system tables from accidental DDL/DML in SQL console
          for (sys in systemTables) {
            if (Regex("\\b$sys\\b", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) {
              return@withContext SqlQueryResult(
                emptyList(),
                emptyList(),
                isSelect = false,
                error = "Schreibzugriff auf Systemtabelle '$sys' ist geschützt.",
              )
            }
          }
          writableDb().execSQL(trimmed)
          notifyChanged()
          SqlQueryResult(
            columns = listOf("Ergebnis"),
            rows = listOf(listOf("SQL-Befehl erfolgreich ausgeführt.")),
            affectedRows = 1,
            isSelect = false,
          )
        }
      } catch (e: Exception) {
        SqlQueryResult(
          columns = emptyList(),
          rows = emptyList(),
          isSelect = isReadQuery,
          error = e.localizedMessage ?: "Unbekannter SQL-Fehler",
        )
      }
    }

  private fun runSelectCursor(
    db: SupportSQLiteDatabase,
    sql: String,
    args: Array<String>,
  ): SqlQueryResult {
    return try {
      db.query(sql, args).use { cursor ->
        val cols = cursor.columnNames.toList()
        val rows = mutableListOf<List<String>>()
        while (cursor.moveToNext() && rows.size < 500) {
          val row = ArrayList<String>(cols.size)
          for (i in cols.indices) {
            row.add(readCursorCell(cursor, i))
          }
          rows.add(row)
        }
        SqlQueryResult(columns = cols, rows = rows, isSelect = true)
      }
    } catch (e: Exception) {
      SqlQueryResult(
        columns = emptyList(),
        rows = emptyList(),
        isSelect = true,
        error = e.localizedMessage ?: "SQL-Abfragefehler",
      )
    }
  }

  private fun readCursorCell(cursor: Cursor, index: Int): String {
    return when (cursor.getType(index)) {
      Cursor.FIELD_TYPE_NULL -> "NULL"
      Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index).toString()
      Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index).toString()
      Cursor.FIELD_TYPE_BLOB -> "<BLOB ${cursor.getBlob(index).size} B>"
      else -> cursor.getString(index) ?: ""
    }
  }

  private fun getTableColumns(db: SupportSQLiteDatabase, tableName: String): List<SqlColumnInfo> {
    val cols = mutableListOf<SqlColumnInfo>()
    db.query("PRAGMA table_info(\"$tableName\")").use { cursor ->
      val nameIdx = cursor.getColumnIndex("name")
      val typeIdx = cursor.getColumnIndex("type")
      val pkIdx = cursor.getColumnIndex("pk")
      while (cursor.moveToNext()) {
        cols.add(
          SqlColumnInfo(
            name = cursor.getString(nameIdx),
            type = cursor.getString(typeIdx).ifBlank { "TEXT" },
            isPrimaryKey = cursor.getInt(pkIdx) > 0,
          )
        )
      }
    }
    return cols
  }

  private fun getRowCount(db: SupportSQLiteDatabase, tableName: String): Long {
    return try {
      db.query("SELECT COUNT(*) FROM \"$tableName\"").use { cursor ->
        if (cursor.moveToFirst()) cursor.getLong(0) else 0L
      }
    } catch (_: Exception) {
      0L
    }
  }

  private fun ensureTableAndColumns(
    db: SupportSQLiteDatabase,
    tableName: String,
    columnTypes: Map<String, String>,
  ) {
    val existing = getTableColumns(db, tableName).associateBy { it.name }
    if (existing.isEmpty()) {
      val colDefs = mutableListOf(
        "\"_id\" INTEGER PRIMARY KEY AUTOINCREMENT",
        "\"_fetched_at\" INTEGER NOT NULL",
        "\"_endpoint_id\" INTEGER NOT NULL",
      )
      for ((col, type) in columnTypes) {
        if (col !in setOf("_id", "_fetched_at", "_endpoint_id")) {
          colDefs.add("\"$col\" $type")
        }
      }
      db.execSQL("CREATE TABLE IF NOT EXISTS \"$tableName\" (${colDefs.joinToString(", ")})")
    } else {
      for ((col, type) in columnTypes) {
        if (col !in existing && col !in setOf("_id", "_fetched_at", "_endpoint_id")) {
          db.execSQL("ALTER TABLE \"$tableName\" ADD COLUMN \"$col\" $type")
        }
      }
    }
  }

  private fun extractRootValue(jsonString: String, rootPath: String): Any? {
    val parsed = JSONTokener(jsonString.trim()).nextValue()
    if (rootPath.isBlank()) return parsed
    var current: Any? = parsed
    val segments = rootPath.split('.').map { it.trim() }.filter { it.isNotEmpty() }
    for (seg in segments) {
      current =
        when (current) {
          is JSONObject -> current.opt(seg)
          is JSONArray -> {
            val idx = seg.toIntOrNull()
            if (idx != null && idx in 0 until current.length()) current.opt(idx) else null
          }
          else -> null
        }
      if (current == null) break
    }
    return current
  }

  private fun normalizeToObjects(value: Any?): List<JSONObject> {
    return when (value) {
      is JSONObject -> listOf(value)
      is JSONArray -> {
        val list = mutableListOf<JSONObject>()
        for (i in 0 until value.length()) {
          when (val item = value.opt(i)) {
            is JSONObject -> list.add(item)
            else -> list.add(JSONObject().apply { put("value", item ?: JSONObject.NULL) })
          }
        }
        list
      }
      null -> emptyList()
      else -> listOf(JSONObject().apply { put("value", value) })
    }
  }

  private fun flattenJsonObject(
    obj: JSONObject,
    prefix: String = "",
    depth: Int = 0,
  ): LinkedHashMap<String, Any?> {
    val result = LinkedHashMap<String, Any?>()
    val keys = obj.keys()
    while (keys.hasNext()) {
      val key = keys.next()
      val rawKey = if (prefix.isEmpty()) key else "${prefix}_$key"
      val colName = sanitizeIdentifier(rawKey)
      val value = obj.opt(key)
      when {
        value == null || value == JSONObject.NULL -> result[colName] = null
        value is JSONObject && depth < 2 -> result.putAll(flattenJsonObject(value, rawKey, depth + 1))
        value is JSONObject -> result[colName] = value.toString()
        value is JSONArray -> result[colName] = value.toString()
        else -> result[colName] = value
      }
    }
    return result
  }

  private fun inferColumnTypes(rows: List<Map<String, Any?>>): LinkedHashMap<String, String> {
    val types = LinkedHashMap<String, String>()
    for (row in rows) {
      for ((col, value) in row) {
        val inferred =
          when (value) {
            null -> continue
            is Boolean -> "INTEGER"
            is Int, is Long -> "INTEGER"
            is Float, is Double -> "REAL"
            is Number -> if (value.toString().contains('.')) "REAL" else "INTEGER"
            else -> "TEXT"
          }
        val prev = types[col]
        types[col] =
          when {
            prev == null -> inferred
            prev == inferred -> prev
            (prev == "INTEGER" && inferred == "REAL") || (prev == "REAL" && inferred == "INTEGER") ->
              "REAL"
            else -> "TEXT"
          }
      }
    }
    // Ensure columns that only had null values still exist as TEXT
    for (row in rows) {
      for (col in row.keys) {
        if (col !in types) types[col] = "TEXT"
      }
    }
    return types
  }

  private fun putTypedValue(cv: ContentValues, col: String, value: Any?) {
    when (value) {
      null, JSONObject.NULL -> cv.putNull(col)
      is Boolean -> cv.put(col, if (value) 1 else 0)
      is Int -> cv.put(col, value)
      is Long -> cv.put(col, value)
      is Float -> cv.put(col, value.toDouble())
      is Double -> cv.put(col, value)
      is Number -> cv.put(col, value.toDouble())
      else -> cv.put(col, value.toString())
    }
  }

  private val reservedSqlKeywords =
    setOf(
      "select", "from", "where", "table", "insert", "update", "delete", "create",
      "drop", "alter", "index", "group", "order", "by", "limit", "join", "values",
      "into", "set", "and", "or", "not", "null", "primary", "key", "as",
    )
}
