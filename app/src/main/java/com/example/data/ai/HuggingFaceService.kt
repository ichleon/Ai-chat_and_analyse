package com.example.data.ai

import android.content.Context
import android.net.Uri
import com.example.data.local.LocalModelDao
import com.example.data.local.LocalModelEntity
import com.example.data.local.ModelDownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class HfModelSummary(
  val repoId: String,
  val downloads: Long,
  val likes: Long,
  val tags: List<String>,
  val description: String = "",
)

data class HfGgufFile(
  val fileName: String,
  val sizeBytes: Long,
  val downloadUrl: String,
)

class HuggingFaceService(
  private val context: Context,
  private val modelDao: LocalModelDao,
) {
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(25, TimeUnit.SECONDS)
      .readTimeout(120, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val activeDownloadJobs = ConcurrentHashMap<Long, Job>()

  private val _downloadProgress = MutableStateFlow<Map<Long, Float>>(emptyMap())
  val downloadProgress: StateFlow<Map<Long, Float>> = _downloadProgress.asStateFlow()

  val curatedRecommendations =
    listOf(
      HfModelSummary(
        repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
        downloads = 250000,
        likes = 420,
        tags = listOf("gguf", "qwen2", "leichtgewicht"),
        description = "Ultraschnelles 0.5B Modell (~400 MB Q4_K_M) ideal für Smartphones",
      ),
      HfModelSummary(
        repoId = "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
        downloads = 380000,
        likes = 690,
        tags = listOf("gguf", "qwen2", "tool-calling"),
        description = "Starkes 1.5B Instruktionsmodell (~1.0 GB) mit sehr gutem JSON/SQL-Verständnis",
      ),
      HfModelSummary(
        repoId = "bartowski/Llama-3.2-1B-Instruct-GGUF",
        downloads = 410000,
        likes = 580,
        tags = listOf("gguf", "llama3.2", "mobil"),
        description = "Meta Llama 3.2 1B kompakt quantisiert für schnelle On-Device-Antworten",
      ),
      HfModelSummary(
        repoId = "HuggingFaceTB/SmolLM2-360M-Instruct-GGUF",
        downloads = 160000,
        likes = 310,
        tags = listOf("gguf", "smollm2", "ultra-kompakt"),
        description = "Extrem kompaktes 360M Modell (~270 MB) für Geräte mit wenig RAM",
      ),
    )

  fun modelsDirectory(): File {
    val dir = File(context.filesDir, "models")
    if (!dir.exists()) dir.mkdirs()
    return dir
  }

  suspend fun searchGgufModels(query: String): Result<List<HfModelSummary>> =
    withContext(Dispatchers.IO) {
      return@withContext try {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url =
          "https://huggingface.co/api/models?library=gguf&search=$encoded&sort=downloads&direction=-1&limit=25"
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) {
            return@withContext Result.failure(Exception("Hugging Face HTTP ${resp.code}"))
          }
          val body = resp.body?.string().orEmpty()
          val arr = JSONArray(body)
          val list = ArrayList<HfModelSummary>(arr.length())
          for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "")
            if (id.isBlank()) continue
            val tagsArr = obj.optJSONArray("tags")
            val tags =
              if (tagsArr != null) {
                (0 until minOf(tagsArr.length(), 6)).map { tagsArr.optString(it) }
              } else emptyList()
            list.add(
              HfModelSummary(
                repoId = id,
                downloads = obj.optLong("downloads", 0L),
                likes = obj.optLong("likes", 0L),
                tags = tags,
              )
            )
          }
          Result.success(list)
        }
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  suspend fun fetchGgufFiles(repoId: String): Result<List<HfGgufFile>> =
    withContext(Dispatchers.IO) {
      return@withContext try {
        val url = "https://huggingface.co/api/models/$repoId?blobs=true"
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) {
            return@withContext Result.failure(Exception("Repo-Abruf HTTP ${resp.code}"))
          }
          val obj = JSONObject(resp.body?.string().orEmpty())
          val siblings = obj.optJSONArray("siblings") ?: JSONArray()
          val files = mutableListOf<HfGgufFile>()
          for (i in 0 until siblings.length()) {
            val item = siblings.optJSONObject(i) ?: continue
            val rfilename = item.optString("rfilename", "")
            if (rfilename.endsWith(".gguf", ignoreCase = true)) {
              val size =
                item.optLong("size", 0L).takeIf { it > 0L }
                  ?: item.optJSONObject("lfs")?.optLong("size", 0L)
                  ?: 0L
              files.add(
                HfGgufFile(
                  fileName = rfilename,
                  sizeBytes = size,
                  downloadUrl = "https://huggingface.co/$repoId/resolve/main/$rfilename",
                )
              )
            }
          }
          // Sort Q4_K_M / Q4_0 first for mobile convenience
          val sorted =
            files.sortedWith(
              compareByDescending<HfGgufFile> { it.fileName.contains("Q4_K_M", true) }
                .thenByDescending { it.fileName.contains("Q4", true) }
                .thenBy { it.sizeBytes }
            )
          Result.success(sorted)
        }
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  fun startDownload(repoId: String, file: HfGgufFile) {
    scope.launch {
      val existing = modelDao.getByRepoAndFile(repoId, file.fileName)
      val safeFileName = "${repoId.replace("/", "__")}__${file.fileName.substringAfterLast('/')}"
      val destFile = File(modelsDirectory(), safeFileName)

      val entity =
        if (existing != null) {
          existing.copy(
            downloadUrl = file.downloadUrl,
            localFilePath = destFile.absolutePath,
            sizeBytes = file.sizeBytes,
            downloadedBytes = 0L,
            status = ModelDownloadStatus.DOWNLOADING.name,
            errorMessage = "",
          )
        } else {
          LocalModelEntity(
            repoId = repoId,
            fileName = file.fileName,
            displayName = file.fileName.substringAfterLast('/'),
            downloadUrl = file.downloadUrl,
            localFilePath = destFile.absolutePath,
            sizeBytes = file.sizeBytes,
            status = ModelDownloadStatus.DOWNLOADING.name,
          )
        }

      val modelId =
        if (existing != null) {
          modelDao.update(entity)
          existing.id
        } else {
          modelDao.insert(entity)
        }

      activeDownloadJobs[modelId]?.cancel()
      val job =
        scope.launch {
          try {
            val req = Request.Builder().url(file.downloadUrl).get().build()
            client.newCall(req).execute().use { resp ->
              if (!resp.isSuccessful) {
                throw IllegalStateException("Download HTTP ${resp.code}")
              }
              val body = resp.body ?: throw IllegalStateException("Leere Download-Antwort")
              val totalBytes =
                body.contentLength().takeIf { it > 0L } ?: file.sizeBytes
              val tempFile = File(modelsDirectory(), "$safeFileName.part")
              var downloaded = 0L
              var lastUpdateMs = 0L

              body.byteStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                  val buffer = ByteArray(16 * 1024)
                  var read: Int
                  while (input.read(buffer).also { read = it } != -1) {
                    output.write(buffer, 0, read)
                    downloaded += read
                    val now = System.currentTimeMillis()
                    if (now - lastUpdateMs > 300L) {
                      lastUpdateMs = now
                      val ratio =
                        if (totalBytes > 0L) (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        else 0f
                      updateProgress(modelId, ratio)
                      val current = modelDao.getById(modelId)
                      if (current != null) {
                        modelDao.update(
                          current.copy(
                            sizeBytes = totalBytes,
                            downloadedBytes = downloaded,
                          )
                        )
                      }
                    }
                  }
                }
              }

              if (destFile.exists()) destFile.delete()
              if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
              }

              val finalRow = modelDao.getById(modelId)
              if (finalRow != null) {
                modelDao.update(
                  finalRow.copy(
                    localFilePath = destFile.absolutePath,
                    sizeBytes = destFile.length(),
                    downloadedBytes = destFile.length(),
                    status = ModelDownloadStatus.READY.name,
                    errorMessage = "",
                  )
                )
              }
              removeProgress(modelId)
            }
          } catch (e: CancellationException) {
            val current = modelDao.getById(modelId)
            if (current != null) {
              modelDao.update(
                current.copy(
                  status = ModelDownloadStatus.NOT_DOWNLOADED.name,
                  errorMessage = "Download abgebrochen",
                )
              )
            }
            removeProgress(modelId)
          } catch (e: Exception) {
            val current = modelDao.getById(modelId)
            if (current != null) {
              modelDao.update(
                current.copy(
                  status = ModelDownloadStatus.ERROR.name,
                  errorMessage = e.localizedMessage ?: "Download fehlgeschlagen",
                )
              )
            }
            removeProgress(modelId)
          } finally {
            activeDownloadJobs.remove(modelId)
          }
        }
      activeDownloadJobs[modelId] = job
    }
  }

  fun cancelDownload(modelId: Long) {
    activeDownloadJobs.remove(modelId)?.cancel()
    removeProgress(modelId)
  }

  suspend fun importLocalGgufUri(uri: Uri, displayFileName: String): Result<Long> =
    withContext(Dispatchers.IO) {
      return@withContext try {
        val cleanName =
          displayFileName.ifBlank { "local_model_${System.currentTimeMillis()}.gguf" }
        val destFile = File(modelsDirectory(), "imported_${System.currentTimeMillis()}_$cleanName")
        context.contentResolver.openInputStream(uri)?.use { input ->
          FileOutputStream(destFile).use { output -> input.copyTo(output) }
        } ?: return@withContext Result.failure(Exception("Datei konnte nicht geöffnet werden."))

        val id =
          modelDao.insert(
            LocalModelEntity(
              repoId = "lokal/importiert",
              fileName = cleanName,
              displayName = cleanName,
              downloadUrl = "",
              localFilePath = destFile.absolutePath,
              sizeBytes = destFile.length(),
              downloadedBytes = destFile.length(),
              status = ModelDownloadStatus.READY.name,
            )
          )
        Result.success(id)
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  suspend fun deleteModel(model: LocalModelEntity) =
    withContext(Dispatchers.IO) {
      cancelDownload(model.id)
      if (model.localFilePath.isNotBlank()) {
        runCatching { File(model.localFilePath).delete() }
      }
      modelDao.deleteById(model.id)
    }

  private fun updateProgress(id: Long, progress: Float) {
    _downloadProgress.value = _downloadProgress.value.toMutableMap().apply { put(id, progress) }
  }

  private fun removeProgress(id: Long) {
    _downloadProgress.value = _downloadProgress.value.toMutableMap().apply { remove(id) }
  }
}
