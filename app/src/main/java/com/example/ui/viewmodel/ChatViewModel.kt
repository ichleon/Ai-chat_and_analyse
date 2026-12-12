package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.ActiveStreamingState
import com.example.data.ai.AiOrchestrator
import com.example.data.ai.ChartSpec
import com.example.data.ai.LocalLlamaEngine
import com.example.data.ai.LoadedModelState
import com.example.data.local.AppPreferencesRepository
import com.example.data.local.AppSettings
import com.example.data.local.ChatMessageDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.DynamicSqlManager
import com.example.data.local.LocalModelDao
import com.example.data.local.LocalModelEntity
import com.example.data.local.OllamaServerDao
import com.example.data.local.OllamaServerEntity
import com.example.data.local.ApiEndpointDao
import com.example.data.local.ApiEndpointEntity
import com.example.data.local.DynamicTableSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChatContextStatus(
  val settings: AppSettings = AppSettings(),
  val loadedLlama: LoadedModelState = LoadedModelState(),
  val models: List<LocalModelEntity> = emptyList(),
  val ollamaServers: List<OllamaServerEntity> = emptyList(),
  val tablesCount: Int = 0,
  val endpointsCount: Int = 0,
)

class ChatViewModel(
  private val chatMessageDao: ChatMessageDao,
  private val aiOrchestrator: AiOrchestrator,
  private val preferencesRepo: AppPreferencesRepository,
  private val localLlamaEngine: LocalLlamaEngine,
  private val localModelDao: LocalModelDao,
  private val ollamaServerDao: OllamaServerDao,
  private val endpointDao: ApiEndpointDao,
  private val sqlManager: DynamicSqlManager,
) : ViewModel() {

  val messages: StateFlow<List<ChatMessageEntity>> =
    chatMessageDao
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val streamingState: StateFlow<ActiveStreamingState> = aiOrchestrator.streamingState

  private val _tables = MutableStateFlow<List<DynamicTableSummary>>(emptyList())
  private val _endpoints = MutableStateFlow<List<ApiEndpointEntity>>(emptyList())

  init {
    viewModelScope.launch {
      sqlManager.changeVersion.collect {
        _tables.value = sqlManager.listDynamicTables()
      }
    }
    viewModelScope.launch {
      endpointDao.observeAll().collect { list ->
        _endpoints.value = list
      }
    }
  }

  val contextStatus: StateFlow<ChatContextStatus> =
    combine(
        preferencesRepo.settingsFlow,
        localLlamaEngine.state,
        localModelDao.observeAll(),
        ollamaServerDao.observeAll(),
        combine(_tables, _endpoints) { t, e -> t.size to e.size },
      ) { settings, llama, models, servers, counts ->
        ChatContextStatus(
          settings = settings,
          loadedLlama = llama,
          models = models,
          ollamaServers = servers,
          tablesCount = counts.first,
          endpointsCount = counts.second,
        )
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ChatContextStatus())

  fun sendMessage(text: String) {
    viewModelScope.launch { aiOrchestrator.sendUserMessage(text) }
  }

  fun clearHistory() {
    viewModelScope.launch { chatMessageDao.clearAll() }
  }
}
