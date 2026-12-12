package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class HttpMethod(val label: String, val supportsBody: Boolean) {
  GET("GET", false),
  POST("POST", true),
  PUT("PUT", true),
  PATCH("PATCH", true),
  DELETE("DELETE", true),
}

enum class SaveMode(val labelDe: String) {
  APPEND("Anfügen"),
  REPLACE("Tabelle ersetzen"),
}

enum class CronExecutionMode(val labelDe: String) {
  WORK_MANAGER("WorkManager (Hintergrund, ≥15 Min)"),
  LIVE_TICKER("Live-Ticker (Vordergrund, sekundengenau)"),
}

enum class ModelDownloadStatus {
  NOT_DOWNLOADED,
  DOWNLOADING,
  READY,
  ERROR,
}

enum class AiProviderType(val labelDe: String) {
  LOCAL_GGUF("Lokal (llama.cpp GGUF)"),
  OLLAMA_SERVER("Ollama Server (Lokal/Extern)"),
}

@Entity(tableName = "api_endpoints")
data class ApiEndpointEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val name: String,
  val method: String = HttpMethod.GET.name,
  val url: String,
  // JSON array of {"key": "...", "value": "...", "enabled": true}
  val headersJson: String = "[]",
  val bodyJson: String = "",
  val saveToSql: Boolean = true,
  val targetTableName: String = "",
  val jsonRootPath: String = "",
  val saveMode: String = SaveMode.APPEND.name,
  val lastStatusCode: Int? = null,
  val lastLatencyMs: Long? = null,
  val lastResponsePreview: String = "",
  val lastFetchedAt: Long? = null,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "cron_jobs")
data class CronJobEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val name: String,
  val endpointId: Long,
  val intervalSeconds: Long = 900, // 15 min default
  val cronExpression: String = "*/15 * * * *",
  val executionMode: String = CronExecutionMode.WORK_MANAGER.name,
  val isEnabled: Boolean = false,
  val lastRunAt: Long? = null,
  val nextRunAt: Long? = null,
  val lastRunSuccess: Boolean? = null,
  val lastRunMessage: String = "",
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "execution_logs")
data class ExecutionLogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val endpointId: Long,
  val endpointName: String,
  val cronJobId: Long? = null,
  val triggerSource: String, // MANUELL, CRON_WORKMANAGER, CRON_TICKER, AI_TOOL
  val statusCode: Int? = null,
  val durationMs: Long = 0,
  val rowsInserted: Int = 0,
  val success: Boolean,
  val message: String,
  val executedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "local_models")
data class LocalModelEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val repoId: String,
  val fileName: String,
  val displayName: String,
  val downloadUrl: String,
  val localFilePath: String = "",
  val sizeBytes: Long = 0L,
  val downloadedBytes: Long = 0L,
  val status: String = ModelDownloadStatus.NOT_DOWNLOADED.name,
  val errorMessage: String = "",
  val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "ollama_servers")
data class OllamaServerEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val name: String,
  val baseUrl: String,
  val apiKey: String = "",
  val selectedModel: String = "",
  val isSelfHostedLocal: Boolean = true,
  val lastCheckedAt: Long? = null,
  val isReachable: Boolean = false,
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val role: String, // "user", "assistant"
  val content: String,
  // JSON array of ToolTrace objects
  val toolTracesJson: String = "[]",
  // JSON object of ChartSpec if generated
  val chartSpecJson: String? = null,
  val providerLabel: String = "",
  val createdAt: Long = System.currentTimeMillis(),
)
