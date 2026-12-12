package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.HfGgufFile
import com.example.data.ai.HfModelSummary
import com.example.data.ai.HuggingFaceService
import com.example.data.ai.LoadedModelState
import com.example.data.ai.LocalLlamaEngine
import com.example.data.ai.OllamaClient
import com.example.data.ai.OllamaModelInfo
import com.example.data.local.AiProviderType
import com.example.data.local.AppPreferencesRepository
import com.example.data.local.AppSettings
import com.example.data.local.LocalModelDao
import com.example.data.local.LocalModelEntity
import com.example.data.local.OllamaServerDao
import com.example.data.local.OllamaServerEntity
import com.example.data.local.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HfBrowserState(
  val query: String = "",
  val isSearching: Boolean = false,
  val results: List<HfModelSummary> = emptyList(),
  val selectedRepo: String? = null,
  val isLoadingFiles: Boolean = false,
  val repoFiles: List<HfGgufFile> = emptyList(),
  val error: String? = null,
)

data class OllamaCheckState(
  val isChecking: Boolean = false,
  val modelsByServerId: Map<Long, List<OllamaModelInfo>> = emptyMap(),
  val message: String? = null,
)

class AiHubViewModel(
  private val preferencesRepo: AppPreferencesRepository,
  private val localModelDao: LocalModelDao,
  private val ollamaServerDao: OllamaServerDao,
  private val huggingFaceService: HuggingFaceService,
  private val localLlamaEngine: LocalLlamaEngine,
  private val ollamaClient: OllamaClient,
) : ViewModel() {

  val settings: StateFlow<AppSettings> =
    preferencesRepo.settingsFlow.stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5000),
      AppSettings(),
    )

  val localModels: StateFlow<List<LocalModelEntity>> =
    localModelDao
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val ollamaServers: StateFlow<List<OllamaServerEntity>> =
    ollamaServerDao
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val downloadProgress: StateFlow<Map<Long, Float>> = huggingFaceService.downloadProgress
  val loadedLlamaState: StateFlow<LoadedModelState> = localLlamaEngine.state

  private val _hfState =
    MutableStateFlow(HfBrowserState(results = huggingFaceService.curatedRecommendations))
  val hfState: StateFlow<HfBrowserState> = _hfState.asStateFlow()

  private val _ollamaCheckState = MutableStateFlow(OllamaCheckState())
  val ollamaCheckState: StateFlow<OllamaCheckState> = _ollamaCheckState.asStateFlow()

  private val _toastMessage = MutableStateFlow<String?>(null)
  val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

  fun updateHfQuery(q: String) {
    _hfState.value = _hfState.value.copy(query = q)
    if (q.isBlank()) {
      _hfState.value =
        _hfState.value.copy(results = huggingFaceService.curatedRecommendations, error = null)
    }
  }

  fun searchHuggingFace() {
    val q = _hfState.value.query.trim()
    if (q.isBlank()) {
      _hfState.value =
        _hfState.value.copy(results = huggingFaceService.curatedRecommendations, error = null)
      return
    }
    viewModelScope.launch {
      _hfState.value = _hfState.value.copy(isSearching = true, error = null)
      val res = huggingFaceService.searchGgufModels(q)
      _hfState.value =
        res.fold(
          onSuccess = { list ->
            _hfState.value.copy(isSearching = false, results = list)
          },
          onFailure = { e ->
            _hfState.value.copy(
              isSearching = false,
              error = e.localizedMessage ?: "Hugging-Face-Suche fehlgeschlagen",
            )
          },
        )
    }
  }

  fun openRepoFiles(repoId: String) {
    viewModelScope.launch {
      _hfState.value =
        _hfState.value.copy(
          selectedRepo = repoId,
          isLoadingFiles = true,
          repoFiles = emptyList(),
          error = null,
        )
      val res = huggingFaceService.fetchGgufFiles(repoId)
      _hfState.value =
        res.fold(
          onSuccess = { files ->
            _hfState.value.copy(isLoadingFiles = false, repoFiles = files)
          },
          onFailure = { e ->
            _hfState.value.copy(
              isLoadingFiles = false,
              error = e.localizedMessage ?: "Dateien konnten nicht geladen werden",
            )
          },
        )
    }
  }

  fun closeRepoFiles() {
    _hfState.value = _hfState.value.copy(selectedRepo = null, repoFiles = emptyList())
  }

  fun downloadGgufFile(repoId: String, file: HfGgufFile) {
    huggingFaceService.startDownload(repoId, file)
    _toastMessage.value = "Download gestartet: ${file.fileName}"
  }

  fun cancelDownload(modelId: Long) {
    huggingFaceService.cancelDownload(modelId)
  }

  fun importLocalGguf(uri: Uri, fileName: String) {
    viewModelScope.launch {
      val res = huggingFaceService.importLocalGgufUri(uri, fileName)
      res.fold(
        onSuccess = { id ->
          preferencesRepo.setActiveLocalModelId(id)
          preferencesRepo.setActiveProvider(AiProviderType.LOCAL_GGUF)
          _toastMessage.value = "GGUF-Modell lokal importiert und ausgewählt."
        },
        onFailure = { e ->
          _toastMessage.value = "Import fehlgeschlagen: ${e.localizedMessage}"
        },
      )
    }
  }

  fun activateLocalModel(model: LocalModelEntity) {
    viewModelScope.launch {
      preferencesRepo.setActiveLocalModelId(model.id)
      preferencesRepo.setActiveProvider(AiProviderType.LOCAL_GGUF)
      val res = localLlamaEngine.loadModel(model.id, model.displayName, model.localFilePath)
      _toastMessage.value =
        if (res.isSuccess) "Modell '${model.displayName}' in llama.cpp geladen."
        else res.exceptionOrNull()?.localizedMessage ?: "Modell konnte nicht geladen werden."
    }
  }

  fun unloadLocalModel() {
    localLlamaEngine.unload()
  }

  fun deleteLocalModel(model: LocalModelEntity) {
    viewModelScope.launch {
      if (loadedLlamaState.value.modelId == model.id) {
        localLlamaEngine.unload()
      }
      huggingFaceService.deleteModel(model)
    }
  }

  fun saveOllamaServer(
    existingId: Long?,
    name: String,
    baseUrl: String,
    apiKey: String,
    isSelfHostedLocal: Boolean,
    selectedModel: String,
  ) {
    viewModelScope.launch {
      val cleanName = name.trim().ifBlank { "Ollama Server" }
      val cleanUrl = ollamaClient.normalizeBaseUrl(baseUrl)
      val entity =
        OllamaServerEntity(
          id = existingId ?: 0L,
          name = cleanName,
          baseUrl = cleanUrl,
          apiKey = apiKey.trim(),
          selectedModel = selectedModel.trim(),
          isSelfHostedLocal = isSelfHostedLocal,
        )
      val id =
        if (existingId != null && existingId > 0L) {
          ollamaServerDao.update(entity)
          existingId
        } else {
          ollamaServerDao.insert(entity)
        }
      testAndFetchOllamaModels(entity.copy(id = id))
    }
  }

  fun testAndFetchOllamaModels(server: OllamaServerEntity) {
    viewModelScope.launch {
      _ollamaCheckState.value = _ollamaCheckState.value.copy(isChecking = true, message = null)
      val res = ollamaClient.fetchModels(server)
      res.fold(
        onSuccess = { models ->
          val firstModel = server.selectedModel.ifBlank { models.firstOrNull()?.name ?: "" }
          ollamaServerDao.update(
            server.copy(
              selectedModel = firstModel,
              lastCheckedAt = System.currentTimeMillis(),
              isReachable = true,
            )
          )
          val updatedMap =
            _ollamaCheckState.value.modelsByServerId.toMutableMap().apply { put(server.id, models) }
          _ollamaCheckState.value =
            OllamaCheckState(
              isChecking = false,
              modelsByServerId = updatedMap,
              message = "${server.name}: Verbunden (${models.size} Modelle gefunden)",
            )
        },
        onFailure = { e ->
          ollamaServerDao.update(
            server.copy(lastCheckedAt = System.currentTimeMillis(), isReachable = false)
          )
          _ollamaCheckState.value =
            _ollamaCheckState.value.copy(
              isChecking = false,
              message = "Verbindung zu ${server.name} fehlgeschlagen: ${e.localizedMessage}",
            )
        },
      )
    }
  }

  fun selectOllamaModelAndActivate(server: OllamaServerEntity, modelName: String) {
    viewModelScope.launch {
      ollamaServerDao.update(server.copy(selectedModel = modelName))
      preferencesRepo.setActiveOllamaServerId(server.id)
      preferencesRepo.setActiveProvider(AiProviderType.OLLAMA_SERVER)
      _toastMessage.value = "Ollama aktiviert: ${server.name} ($modelName)"
    }
  }

  fun deleteOllamaServer(serverId: Long) {
    viewModelScope.launch { ollamaServerDao.deleteById(serverId) }
  }

  fun setProvider(provider: AiProviderType) {
    viewModelScope.launch { preferencesRepo.setActiveProvider(provider) }
  }

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch { preferencesRepo.setThemeMode(mode) }
  }

  fun setAccentColor(argb: Long) {
    viewModelScope.launch { preferencesRepo.setAccentColor(argb) }
  }

  fun updateInferenceConfig(systemPrompt: String, temperature: Float, contextSize: Int) {
    viewModelScope.launch {
      preferencesRepo.updateInferenceConfig(systemPrompt, temperature, contextSize)
      _toastMessage.value = "KI-Einstellungen gespeichert."
    }
  }

  fun clearToast() {
    _toastMessage.value = null
  }
}
