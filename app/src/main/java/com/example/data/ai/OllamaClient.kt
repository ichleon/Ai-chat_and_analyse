package com.example.data.ai

import com.example.data.local.OllamaServerEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class OllamaModelInfo(
  val name: String,
  val sizeBytes: Long,
  val parameterSize: String,
  val quantization: String,
)

data class ChatTurnInput(
  val role: String,
  val content: String,
)

class OllamaClient {
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(120, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .build()

  fun normalizeBaseUrl(raw: String): String {
    var trimmed = raw.trim().trimEnd('/')
    if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
      trimmed = "http://$trimmed"
    }
    return trimmed
  }

  suspend fun fetchModels(server: OllamaServerEntity): Result<List<OllamaModelInfo>> =
    withContext(Dispatchers.IO) {
      return@withContext try {
        val base = normalizeBaseUrl(server.baseUrl)
        val reqBuilder = Request.Builder().url("$base/api/tags").get()
        if (server.apiKey.isNotBlank()) {
          reqBuilder.addHeader("Authorization", "Bearer ${server.apiKey.trim()}")
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
          if (!resp.isSuccessful) {
            return@withContext Result.failure(
              Exception("Ollama HTTP ${resp.code}: ${resp.message}")
            )
          }
          val root = JSONObject(resp.body?.string().orEmpty())
          val arr = root.optJSONArray("models") ?: JSONArray()
          val list = ArrayList<OllamaModelInfo>(arr.length())
          for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val details = item.optJSONObject("details")
            list.add(
              OllamaModelInfo(
                name = item.optString("name", ""),
                sizeBytes = item.optLong("size", 0L),
                parameterSize = details?.optString("parameter_size", "") ?: "",
                quantization = details?.optString("quantization_level", "") ?: "",
              )
            )
          }
          Result.success(list)
        }
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  suspend fun streamChat(
    server: OllamaServerEntity,
    modelName: String,
    messages: List<ChatTurnInput>,
    temperature: Float,
    onDelta: (String) -> Unit,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      return@withContext try {
        val base = normalizeBaseUrl(server.baseUrl)
        val payload =
          JSONObject().apply {
            put("model", modelName)
            put("stream", true)
            put("options", JSONObject().apply { put("temperature", temperature.toDouble()) })
            put(
              "messages",
              JSONArray().apply {
                messages.forEach { m ->
                  put(
                    JSONObject().apply {
                      put("role", m.role)
                      put("content", m.content)
                    }
                  )
                }
              },
            )
          }

        val reqBuilder =
          Request.Builder()
            .url("$base/api/chat")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        if (server.apiKey.isNotBlank()) {
          reqBuilder.addHeader("Authorization", "Bearer ${server.apiKey.trim()}")
        }

        val full = StringBuilder()
        client.newCall(reqBuilder.build()).execute().use { resp ->
          if (!resp.isSuccessful) {
            val errBody = resp.body?.string().orEmpty()
            return@withContext Result.failure(
              Exception("Ollama Chat HTTP ${resp.code}: ${errBody.take(240)}")
            )
          }
          val stream = resp.body?.byteStream()
            ?: return@withContext Result.failure(Exception("Leerer Ollama-Stream"))
          BufferedReader(InputStreamReader(stream)).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
              val trimmed = line?.trim().orEmpty()
              if (trimmed.isEmpty()) continue
              val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: continue
              val err = obj.optString("error", "")
              if (err.isNotBlank()) {
                return@withContext Result.failure(Exception("Ollama Fehler: $err"))
              }
              val chunk = obj.optJSONObject("message")?.optString("content", "") ?: ""
              if (chunk.isNotEmpty()) {
                full.append(chunk)
                onDelta(chunk)
              }
              if (obj.optBoolean("done", false)) break
            }
          }
        }
        Result.success(full.toString())
      } catch (e: Exception) {
        Result.failure(e)
      }
    }
}
