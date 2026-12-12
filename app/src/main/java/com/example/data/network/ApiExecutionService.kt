package com.example.data.network

import com.example.data.local.ApiEndpointDao
import com.example.data.local.ApiEndpointEntity
import com.example.data.local.DynamicSqlManager
import com.example.data.local.ExecutionLogDao
import com.example.data.local.ExecutionLogEntity
import com.example.data.local.HttpMethod
import com.example.data.local.SaveMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.TimeUnit

data class ApiHeaderItem(
  val key: String,
  val value: String,
  val enabled: Boolean = true,
) {
  companion object {
    fun listFromJson(json: String): List<ApiHeaderItem> {
      if (json.isBlank()) return emptyList()
      return runCatching {
          val arr = JSONArray(json)
          (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            ApiHeaderItem(
              key = obj.optString("key", ""),
              value = obj.optString("value", ""),
              enabled = obj.optBoolean("enabled", true),
            )
          }
        }
        .getOrDefault(emptyList())
    }

    fun listToJson(headers: List<ApiHeaderItem>): String {
      val arr = JSONArray()
      headers.forEach { h ->
        arr.put(
          JSONObject().apply {
            put("key", h.key)
            put("value", h.value)
            put("enabled", h.enabled)
          }
        )
      }
      return arr.toString()
    }
  }
}

data class ApiCallResult(
  val success: Boolean,
  val statusCode: Int?,
  val latencyMs: Long,
  val responseHeaders: Map<String, String>,
  val rawBody: String,
  val prettyBody: String,
  val rowsSaved: Int,
  val savedTableName: String?,
  val errorMessage: String? = null,
)

class ApiExecutionService(
  private val client: OkHttpClient,
  private val endpointDao: ApiEndpointDao,
  private val logDao: ExecutionLogDao,
  private val dynamicSqlManager: DynamicSqlManager,
) {
  companion object {
    fun createDefaultClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
  }

  suspend fun executeEndpoint(
    endpoint: ApiEndpointEntity,
    triggerSource: String = "MANUELL",
    cronJobId: Long? = null,
    overrideUrl: String? = null,
    overrideBody: String? = null,
  ): ApiCallResult =
    withContext(Dispatchers.IO) {
      val startMs = System.currentTimeMillis()
      val effectiveUrl = (overrideUrl ?: endpoint.url).trim()
      val effectiveBody = overrideBody ?: endpoint.bodyJson
      val method =
        runCatching { HttpMethod.valueOf(endpoint.method) }.getOrDefault(HttpMethod.GET)

      if (!effectiveUrl.startsWith("http://") && !effectiveUrl.startsWith("https://")) {
        val msg = "Ungültige URL: Muss mit http:// oder https:// beginnen."
        logExecution(endpoint, cronJobId, triggerSource, null, 0, 0, false, msg)
        return@withContext ApiCallResult(
          success = false,
          statusCode = null,
          latencyMs = 0,
          responseHeaders = emptyMap(),
          rawBody = "",
          prettyBody = "",
          rowsSaved = 0,
          savedTableName = null,
          errorMessage = msg,
        )
      }

      return@withContext try {
        val builder = Request.Builder().url(effectiveUrl)
        val headers = ApiHeaderItem.listFromJson(endpoint.headersJson).filter {
          it.enabled && it.key.isNotBlank()
        }
        var hasContentType = false
        for (header in headers) {
          if (header.key.equals("Content-Type", ignoreCase = true)) {
            hasContentType = true
          }
          builder.addHeader(header.key.trim(), header.value)
        }

        val requestBody =
          if (method.supportsBody && (effectiveBody.isNotBlank() || method == HttpMethod.POST || method == HttpMethod.PUT)) {
            val mediaType =
              (if (hasContentType) null else "application/json; charset=utf-8")?.toMediaTypeOrNull()
            effectiveBody.toRequestBody(mediaType)
          } else {
            null
          }

        builder.method(method.name, requestBody)
        val response = client.newCall(builder.build()).execute()
        val latency = System.currentTimeMillis() - startMs
        val statusCode = response.code
        val respHeaders = LinkedHashMap<String, String>()
        for (name in response.headers.names()) {
          respHeaders[name] = response.headers.values(name).joinToString(", ")
        }
        val rawBody = response.body?.string().orEmpty()
        val prettyBody = formatJsonIfPossible(rawBody)

        var rowsSaved = 0
        var savedTable: String? = null
        var sqlError: String? = null

        if (response.isSuccessful && endpoint.saveToSql && rawBody.isNotBlank()) {
          val targetTable =
            dynamicSqlManager.deriveTableName(endpoint.name, endpoint.targetTableName)
          val mode =
            runCatching { SaveMode.valueOf(endpoint.saveMode) }.getOrDefault(SaveMode.APPEND)
          runCatching {
              rowsSaved =
                dynamicSqlManager.saveJsonPayload(
                  endpointId = endpoint.id,
                  tableName = targetTable,
                  jsonString = rawBody,
                  jsonRootPath = endpoint.jsonRootPath,
                  saveMode = mode,
                )
              savedTable = targetTable
            }
            .onFailure { e -> sqlError = "SQL-Speicherfehler: ${e.localizedMessage}" }
        }

        val preview = prettyBody.take(4000)
        val updatedEndpoint =
          endpoint.copy(
            lastStatusCode = statusCode,
            lastLatencyMs = latency,
            lastResponsePreview = preview,
            lastFetchedAt = System.currentTimeMillis(),
            targetTableName =
              if (endpoint.saveToSql) {
                dynamicSqlManager.deriveTableName(endpoint.name, endpoint.targetTableName)
              } else endpoint.targetTableName,
          )
        if (endpoint.id > 0) {
          endpointDao.update(updatedEndpoint)
        }

        val success = response.isSuccessful && sqlError == null
        val logMsg =
          when {
            sqlError != null -> "HTTP $statusCode ($latency ms), $sqlError"
            !response.isSuccessful -> "HTTP $statusCode ${response.message} ($latency ms)"
            savedTable != null -> "HTTP $statusCode ($latency ms) • $rowsSaved Zeilen → $savedTable"
            else -> "HTTP $statusCode ($latency ms) • ${rawBody.length} Zeichen"
          }
        logExecution(
          endpoint = endpoint,
          cronJobId = cronJobId,
          triggerSource = triggerSource,
          statusCode = statusCode,
          durationMs = latency,
          rowsInserted = rowsSaved,
          success = success,
          message = logMsg,
        )

        ApiCallResult(
          success = success,
          statusCode = statusCode,
          latencyMs = latency,
          responseHeaders = respHeaders,
          rawBody = rawBody,
          prettyBody = prettyBody,
          rowsSaved = rowsSaved,
          savedTableName = savedTable,
          errorMessage = if (!success) logMsg else null,
        )
      } catch (e: Exception) {
        val latency = System.currentTimeMillis() - startMs
        val msg = e.localizedMessage ?: "Netzwerkfehler beim API-Aufruf"
        logExecution(endpoint, cronJobId, triggerSource, null, latency, 0, false, msg)
        ApiCallResult(
          success = false,
          statusCode = null,
          latencyMs = latency,
          responseHeaders = emptyMap(),
          rawBody = "",
          prettyBody = "",
          rowsSaved = 0,
          savedTableName = null,
          errorMessage = msg,
        )
      }
    }

  private suspend fun logExecution(
    endpoint: ApiEndpointEntity,
    cronJobId: Long?,
    triggerSource: String,
    statusCode: Int?,
    durationMs: Long,
    rowsInserted: Int,
    success: Boolean,
    message: String,
  ) {
    logDao.insert(
      ExecutionLogEntity(
        endpointId = endpoint.id,
        endpointName = endpoint.name,
        cronJobId = cronJobId,
        triggerSource = triggerSource,
        statusCode = statusCode,
        durationMs = durationMs,
        rowsInserted = rowsInserted,
        success = success,
        message = message,
      )
    )
  }

  private fun formatJsonIfPossible(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    return runCatching {
        when (val tok = JSONTokener(trimmed).nextValue()) {
          is JSONObject -> tok.toString(2)
          is JSONArray -> tok.toString(2)
          else -> trimmed
        }
      }
      .getOrDefault(trimmed)
  }
}
