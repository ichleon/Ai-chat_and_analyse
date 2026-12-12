package com.example.data.ai

import com.example.data.local.ApiEndpointDao
import com.example.data.local.ApiEndpointEntity
import com.example.data.local.DynamicSqlManager
import com.example.data.local.HttpMethod
import com.example.data.local.SaveMode
import com.example.data.network.ApiExecutionService
import com.example.data.network.ApiHeaderItem
import org.json.JSONArray
import org.json.JSONObject

enum class ChartType(val labelDe: String) {
  BAR("Balkendiagramm"),
  LINE("Liniendiagramm"),
  AREA("Flächendiagramm"),
  PIE("Kreis-/Donutdiagramm"),
}

data class ChartPoint(
  val label: String,
  val value: Double,
)

data class ChartSpec(
  val title: String,
  val chartType: ChartType,
  val xLabel: String = "",
  val yLabel: String = "",
  val points: List<ChartPoint>,
) {
  fun toJson(): String =
    JSONObject()
      .apply {
        put("title", title)
        put("chartType", chartType.name)
        put("xLabel", xLabel)
        put("yLabel", yLabel)
        put(
          "points",
          JSONArray().apply {
            points.forEach { p ->
              put(
                JSONObject().apply {
                  put("label", p.label)
                  put("value", p.value)
                }
              )
            }
          },
        )
      }
      .toString()

  companion object {
    fun fromJson(json: String?): ChartSpec? {
      if (json.isNullOrBlank()) return null
      return runCatching {
          val obj = JSONObject(json)
          val arr = obj.optJSONArray("points") ?: JSONArray()
          val pts =
            (0 until arr.length()).mapNotNull { i ->
              val p = arr.optJSONObject(i) ?: return@mapNotNull null
              ChartPoint(
                label = p.optString("label", ""),
                value = p.optDouble("value", 0.0),
              )
            }
          ChartSpec(
            title = obj.optString("title", "Diagramm"),
            chartType =
              runCatching { ChartType.valueOf(obj.optString("chartType", "BAR")) }
                .getOrDefault(ChartType.BAR),
            xLabel = obj.optString("xLabel", ""),
            yLabel = obj.optString("yLabel", ""),
            points = pts,
          )
        }
        .getOrNull()
    }
  }
}

data class ToolTrace(
  val toolName: String,
  val inputSummary: String,
  val outputSummary: String,
  val success: Boolean,
  val durationMs: Long,
) {
  companion object {
    fun listToJson(traces: List<ToolTrace>): String {
      val arr = JSONArray()
      traces.forEach { t ->
        arr.put(
          JSONObject().apply {
            put("toolName", t.toolName)
            put("inputSummary", t.inputSummary)
            put("outputSummary", t.outputSummary)
            put("success", t.success)
            put("durationMs", t.durationMs)
          }
        )
      }
      return arr.toString()
    }

    fun listFromJson(json: String?): List<ToolTrace> {
      if (json.isNullOrBlank()) return emptyList()
      return runCatching {
          val arr = JSONArray(json)
          (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            ToolTrace(
              toolName = obj.optString("toolName", ""),
              inputSummary = obj.optString("inputSummary", ""),
              outputSummary = obj.optString("outputSummary", ""),
              success = obj.optBoolean("success", true),
              durationMs = obj.optLong("durationMs", 0L),
            )
          }
        }
        .getOrDefault(emptyList())
    }
  }
}

data class ToolExecutionOutput(
  val trace: ToolTrace,
  val observationText: String,
  val chartSpec: ChartSpec? = null,
)

class AiToolExecutor(
  private val sqlManager: DynamicSqlManager,
  private val endpointDao: ApiEndpointDao,
  private val apiExecutionService: ApiExecutionService,
) {
  suspend fun buildEnvironmentContext(): String {
    val tables = sqlManager.listDynamicTables()
    val endpoints = endpointDao.getAllOnce()
    val sb = StringBuilder()
    sb.appendLine("### Aktuelle SQLite-Tabellen:")
    if (tables.isEmpty()) {
      sb.appendLine("- Keine dynamischen Tabellen vorhanden.")
    } else {
      tables.forEach { t ->
        val cols = t.columns.joinToString(", ") { "${it.name}:${it.type}" }
        sb.appendLine("- ${t.tableName} (${t.rowCount} Zeilen) -> Spalten: [$cols]")
      }
    }
    sb.appendLine("\n### Konfigurierte API-Endpunkte:")
    if (endpoints.isEmpty()) {
      sb.appendLine("- Keine API-Endpunkte konfiguriert.")
    } else {
      endpoints.forEach { ep ->
        sb.appendLine(
          "- ID=${ep.id}, Name='${ep.name}', ${ep.method} ${ep.url}, SQL-Speicherung=${ep.saveToSql} (Tabelle='${ep.targetTableName}')"
        )
      }
    }
    return sb.toString()
  }

  suspend fun executeTool(name: String, args: JSONObject): ToolExecutionOutput {
    val start = System.currentTimeMillis()
    return when (name.trim()) {
      "list_sql_tables" -> {
        val ctx = buildEnvironmentContext()
        val elapsed = System.currentTimeMillis() - start
        ToolExecutionOutput(
          trace =
            ToolTrace(
              toolName = "list_sql_tables",
              inputSummary = "Tabellen & Endpunkte auflisten",
              outputSummary = "Kontext geladen (${ctx.lines().size} Zeilen)",
              success = true,
              durationMs = elapsed,
            ),
          observationText = ctx,
        )
      }

      "query_sql_database" -> {
        val sql = args.optString("sql", "").trim()
        val res = sqlManager.executeSql(sql, readOnly = true)
        val elapsed = System.currentTimeMillis() - start
        if (res.error != null) {
          ToolExecutionOutput(
            trace =
              ToolTrace(
                toolName = "query_sql_database",
                inputSummary = sql,
                outputSummary = "Fehler: ${res.error}",
                success = false,
                durationMs = elapsed,
              ),
            observationText = "SQL-Fehler: ${res.error}",
          )
        } else {
          val previewRows = res.rows.take(40)
          val tableText =
            buildString {
              appendLine("Spalten: ${res.columns.joinToString(" | ")}")
              previewRows.forEach { r -> appendLine(r.joinToString(" | ")) }
              if (res.rows.size > 40) {
                appendLine("... (${res.rows.size - 40} weitere Zeilen)")
              }
            }
          ToolExecutionOutput(
            trace =
              ToolTrace(
                toolName = "query_sql_database",
                inputSummary = sql,
                outputSummary = "${res.rows.size} Zeilen abgerufen",
                success = true,
                durationMs = elapsed,
              ),
            observationText = tableText,
          )
        }
      }

      "call_api_endpoint" -> {
        val id = args.optLong("endpoint_id", -1L)
        val epName = args.optString("endpoint_name", "").trim()
        val endpoint =
          when {
            id > 0L -> endpointDao.getById(id)
            epName.isNotBlank() -> endpointDao.findByName(epName)
            else -> endpointDao.getAllOnce().firstOrNull()
          }
        val elapsedStart = System.currentTimeMillis()
        if (endpoint == null) {
          ToolExecutionOutput(
            trace =
              ToolTrace(
                toolName = "call_api_endpoint",
                inputSummary = epName.ifBlank { "ID=$id" },
                outputSummary = "Endpunkt nicht gefunden",
                success = false,
                durationMs = System.currentTimeMillis() - elapsedStart,
              ),
            observationText = "Kein passender API-Endpunkt gefunden.",
          )
        } else {
          val res = apiExecutionService.executeEndpoint(endpoint, triggerSource = "AI_TOOL")
          val elapsed = System.currentTimeMillis() - start
          val summary =
            if (res.success) {
              "HTTP ${res.statusCode} (${res.latencyMs} ms), ${res.rowsSaved} SQL-Zeilen"
            } else {
              res.errorMessage ?: "API-Fehler"
            }
          val obs =
            buildString {
              appendLine("Endpunkt '${endpoint.name}' (${endpoint.method} ${endpoint.url}): $summary")
              if (res.savedTableName != null) {
                appendLine("Gespeichert in SQL-Tabelle: ${res.savedTableName}")
              }
              appendLine("Antwort-Auszug:\n${res.prettyBody.take(1800)}")
            }
          ToolExecutionOutput(
            trace =
              ToolTrace(
                toolName = "call_api_endpoint",
                inputSummary = "${endpoint.method} ${endpoint.name}",
                outputSummary = summary,
                success = res.success,
                durationMs = elapsed,
              ),
            observationText = obs,
          )
        }
      }

      "create_api_endpoint" -> {
        val name = args.optString("name", "").trim().ifBlank { "KI-Endpunkt" }
        val url = args.optString("url", "").trim()
        val methodStr = args.optString("method", "GET").trim().uppercase()
        val method = runCatching { HttpMethod.valueOf(methodStr) }.getOrDefault(HttpMethod.GET)
        val saveToSql = args.optBoolean("save_to_sql", true)
        val rawTableName = args.optString("target_table_name", "").trim()
        val jsonRootPath = args.optString("json_root_path", "").trim()
        val saveModeStr = args.optString("save_mode", "APPEND").trim().uppercase()
        val saveMode = runCatching { SaveMode.valueOf(saveModeStr) }.getOrDefault(SaveMode.APPEND)
        val runImmediately = args.optBoolean("run_immediately", true)

        val headersList = mutableListOf<ApiHeaderItem>()
        when (val rawHeaders = args.opt("headers")) {
          is JSONArray -> {
            for (i in 0 until rawHeaders.length()) {
              val hObj = rawHeaders.optJSONObject(i) ?: continue
              val k = hObj.optString("key", "").trim()
              val v = hObj.optString("value", "")
              if (k.isNotBlank()) headersList.add(ApiHeaderItem(k, v, true))
            }
          }
          is JSONObject -> {
            val keys = rawHeaders.keys()
            while (keys.hasNext()) {
              val k = keys.next()
              headersList.add(ApiHeaderItem(k, rawHeaders.optString(k, ""), true))
            }
          }
        }
        if (headersList.none { it.key.equals("Accept", ignoreCase = true) }) {
          headersList.add(ApiHeaderItem("Accept", "application/json", true))
        }

        val bodyJson =
          when (val rawBody = args.opt("body")) {
            is JSONObject -> rawBody.toString(2)
            is JSONArray -> rawBody.toString(2)
            is String -> rawBody
            else -> ""
          }

        if (!url.startsWith("http://") && !url.startsWith("https://")) {
          val elapsed = System.currentTimeMillis() - start
          ToolExecutionOutput(
            trace =
              ToolTrace(
                toolName = "create_api_endpoint",
                inputSummary = "$method $name",
                outputSummary = "Ungültige URL",
                success = false,
                durationMs = elapsed,
              ),
            observationText =
              "Endpunkt konnte nicht angelegt werden: URL '$url' muss mit http:// oder https:// beginnen.",
          )
        } else {
          val derivedTable =
            if (saveToSql) sqlManager.deriveTableName(name, rawTableName) else rawTableName
          val newEndpoint =
            ApiEndpointEntity(
              name = name,
              method = method.name,
              url = url,
              headersJson = ApiHeaderItem.listToJson(headersList),
              bodyJson = bodyJson,
              saveToSql = saveToSql,
              targetTableName = derivedTable,
              jsonRootPath = jsonRootPath,
              saveMode = saveMode.name,
            )
          val insertedId = endpointDao.insert(newEndpoint)
          val savedEndpoint = newEndpoint.copy(id = insertedId)

          val runResult =
            if (runImmediately) {
              apiExecutionService.executeEndpoint(savedEndpoint, triggerSource = "AI_TOOL")
            } else null

          val elapsed = System.currentTimeMillis() - start
          val summary =
            if (runResult != null) {
              if (runResult.success) {
                "Angelegt (ID=$insertedId) & HTTP ${runResult.statusCode} • ${runResult.rowsSaved} SQL-Zeilen"
              } else {
                "Angelegt (ID=$insertedId), Abruf-Fehler: ${runResult.errorMessage}"
              }
            } else {
              "Angelegt (ID=$insertedId) → $derivedTable"
            }

          val obs =
            buildString {
              appendLine(
                "API-Endpunkt '$name' (ID=$insertedId, ${method.name} $url) wurde gespeichert."
              )
              if (saveToSql) {
                appendLine("SQL-Zieltabelle: $derivedTable (Modus: ${saveMode.labelDe})")
              }
              if (runResult != null) {
                appendLine(
                  "Direktabruf: HTTP ${runResult.statusCode ?: "-"} (${runResult.latencyMs} ms), ${runResult.rowsSaved} Zeilen gespeichert."
                )
                if (runResult.errorMessage != null) {
                  appendLine("Abruffehler: ${runResult.errorMessage}")
                } else {
                  appendLine("Antwort-Auszug:\n${runResult.prettyBody.take(1500)}")
                }
              }
            }

          ToolExecutionOutput(
            trace =
              ToolTrace(
                toolName = "create_api_endpoint",
                inputSummary = "${method.name} $name ($url)",
                outputSummary = summary,
                success = runResult?.success ?: true,
                durationMs = elapsed,
              ),
            observationText = obs,
          )
        }
      }

      "create_chart" -> {
        val title = args.optString("title", "Daten-Diagramm")
        val typeStr = args.optString("chart_type", "BAR").uppercase()
        val chartType = runCatching { ChartType.valueOf(typeStr) }.getOrDefault(ChartType.BAR)
        val sql = args.optString("sql_query", "").trim()
        val labelCol = args.optString("label_column", "").trim()
        val valueCol = args.optString("value_column", "").trim()
        val inlineData = args.optJSONArray("data")

        val points = mutableListOf<ChartPoint>()
        var err: String? = null

        if (sql.isNotBlank()) {
          val res = sqlManager.executeSql(sql, readOnly = true)
          if (res.error != null) {
            err = res.error
          } else if (res.columns.isNotEmpty() && res.rows.isNotEmpty()) {
            val lblIdx =
              if (labelCol.isNotBlank()) res.columns.indexOfFirst { it.equals(labelCol, true) }.coerceAtLeast(0)
              else 0
            val valIdx =
              if (valueCol.isNotBlank()) res.columns.indexOfFirst { it.equals(valueCol, true) }.coerceAtLeast(if (res.columns.size > 1) 1 else 0)
              else findFirstNumericColumn(res.columns, res.rows)
            for (row in res.rows.take(24)) {
              val lbl = row.getOrElse(lblIdx) { "" }.take(18)
              val num = row.getOrElse(valIdx) { "0" }.replace(",", ".").toDoubleOrNull()
              if (num != null) {
                points.add(ChartPoint(lbl, num))
              }
            }
          }
        } else if (inlineData != null) {
          for (i in 0 until inlineData.length()) {
            val item = inlineData.optJSONObject(i) ?: continue
            val lbl = item.optString("label", "#${i + 1}")
            val v = item.optDouble("value", Double.NaN)
            if (!v.isNaN()) points.add(ChartPoint(lbl, v))
          }
        }

        val elapsed = System.currentTimeMillis() - start
        if (err != null || points.isEmpty()) {
          val msg = err ?: "Keine numerischen Datenpunkte für das Diagramm gefunden."
          ToolExecutionOutput(
            trace =
              ToolTrace(
                toolName = "create_chart",
                inputSummary = title,
                outputSummary = msg,
                success = false,
                durationMs = elapsed,
              ),
            observationText = "Diagramm konnte nicht erstellt werden: $msg",
          )
        } else {
          val spec =
            ChartSpec(
              title = title,
              chartType = chartType,
              xLabel = labelCol,
              yLabel = valueCol,
              points = points,
            )
          ToolExecutionOutput(
            trace =
              ToolTrace(
                toolName = "create_chart",
                inputSummary = "${chartType.labelDe}: $title",
                outputSummary = "${points.size} Datenpunkte visualisiert",
                success = true,
                durationMs = elapsed,
              ),
            observationText =
              "Diagramm '$title' (${chartType.labelDe}) mit ${points.size} Punkten erfolgreich erstellt und im Chat eingebettet.",
            chartSpec = spec,
          )
        }
      }

      else -> {
        ToolExecutionOutput(
          trace =
            ToolTrace(
              toolName = name,
              inputSummary = args.toString(),
              outputSummary = "Unbekanntes Tool",
              success = false,
              durationMs = System.currentTimeMillis() - start,
            ),
          observationText = "Unbekanntes Tool '$name'. Verfügbar: list_sql_tables, query_sql_database, call_api_endpoint, create_api_endpoint, create_chart.",
        )
      }
    }
  }

  private fun findFirstNumericColumn(columns: List<String>, rows: List<List<String>>): Int {
    for (c in columns.indices) {
      if (columns[c] == "_id" || columns[c] == "_endpoint_id") continue
      val hasNum = rows.any { it.getOrNull(c)?.replace(",", ".")?.toDoubleOrNull() != null }
      if (hasNum) return c
    }
    return if (columns.size > 1) 1 else 0
  }
}
