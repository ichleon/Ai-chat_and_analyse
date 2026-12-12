package com.example.data.ai

import com.llamatik.library.platform.GenStream
import com.llamatik.library.platform.LlamaBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

data class LoadedModelState(
  val modelId: Long? = null,
  val modelName: String = "",
  val modelPath: String = "",
  val isLoaded: Boolean = false,
  val isLoading: Boolean = false,
  val error: String? = null,
)

class LocalLlamaEngine {
  private val _state = MutableStateFlow(LoadedModelState())
  val state: StateFlow<LoadedModelState> = _state.asStateFlow()

  suspend fun loadModel(modelId: Long, modelName: String, modelPath: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      val file = File(modelPath)
      if (!file.exists() || file.length() == 0L) {
        val msg = "GGUF-Datei nicht gefunden: $modelPath"
        _state.value = LoadedModelState(error = msg)
        return@withContext Result.failure(IllegalStateException(msg))
      }

      if (_state.value.isLoaded && _state.value.modelPath == modelPath) {
        return@withContext Result.success(Unit)
      }

      _state.value =
        LoadedModelState(
          modelId = modelId,
          modelName = modelName,
          modelPath = modelPath,
          isLoading = true,
        )

      return@withContext try {
        if (_state.value.isLoaded) {
          runCatching { LlamaBridge.shutdown() }
        }
        val ok = LlamaBridge.initGenerateModel(modelPath)
        if (ok) {
          _state.value =
            LoadedModelState(
              modelId = modelId,
              modelName = modelName,
              modelPath = modelPath,
              isLoaded = true,
              isLoading = false,
            )
          Result.success(Unit)
        } else {
          val msg = "llama.cpp konnte das GGUF-Modell nicht initialisieren."
          _state.value = LoadedModelState(error = msg)
          Result.failure(IllegalStateException(msg))
        }
      } catch (e: Throwable) {
        val msg = e.localizedMessage ?: "Fehler beim Laden des GGUF-Modells"
        _state.value = LoadedModelState(error = msg)
        Result.failure(Exception(msg, e))
      }
    }

  suspend fun generateStreaming(
    systemPrompt: String,
    contextBlock: String,
    userPrompt: String,
    onDelta: (String) -> Unit,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      if (!_state.value.isLoaded) {
        return@withContext Result.failure(
          IllegalStateException("Kein lokales GGUF-Modell geladen.")
        )
      }

      return@withContext suspendCancellableCoroutine { cont ->
        val collected = StringBuilder()
        try {
          LlamaBridge.generateStreamWithContext(
            systemPrompt = systemPrompt,
            contextBlock = contextBlock,
            userPrompt = userPrompt,
            callback =
              object : GenStream {
                override fun onDelta(text: String) {
                  collected.append(text)
                  onDelta(text)
                }

                override fun onComplete() {
                  if (cont.isActive) {
                    cont.resume(Result.success(collected.toString()))
                  }
                }

                override fun onError(message: String) {
                  if (cont.isActive) {
                    cont.resume(Result.failure(IllegalStateException(message)))
                  }
                }
              },
          )
        } catch (t: Throwable) {
          if (cont.isActive) {
            cont.resume(Result.failure(Exception(t.localizedMessage ?: "llama.cpp Fehler", t)))
          }
        }
      }
    }

  fun unload() {
    runCatching { LlamaBridge.shutdown() }
    _state.value = LoadedModelState()
  }
}
