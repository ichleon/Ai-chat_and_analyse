package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ApiEndpointDao
import com.example.data.local.ApiEndpointEntity
import com.example.data.local.DynamicSqlManager
import com.example.data.local.HttpMethod
import com.example.data.local.SaveMode
import com.example.data.network.ApiCallResult
import com.example.data.network.ApiExecutionService
import com.example.data.network.ApiHeaderItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EndpointExecutionState(
  val isRunning: Boolean = false,
  val endpointId: Long? = null,
  val result: ApiCallResult? = null,
)

class EndpointsViewModel(
  private val endpointDao: ApiEndpointDao,
  private val apiExecutionService: ApiExecutionService,
  private val sqlManager: DynamicSqlManager,
) : ViewModel() {

  val endpoints: StateFlow<List<ApiEndpointEntity>> =
    endpointDao
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _executionState = MutableStateFlow(EndpointExecutionState())
  val executionState: StateFlow<EndpointExecutionState> = _executionState.asStateFlow()

  fun saveEndpoint(
    existingId: Long?,
    name: String,
    method: HttpMethod,
    url: String,
    headers: List<ApiHeaderItem>,
    bodyJson: String,
    saveToSql: Boolean,
    targetTableName: String,
    jsonRootPath: String,
    saveMode: SaveMode,
    onSaved: (Long) -> Unit = {},
  ) {
    viewModelScope.launch {
      val cleanName = name.trim().ifBlank { "Neuer Endpunkt" }
      val derivedTable =
        if (saveToSql) sqlManager.deriveTableName(cleanName, targetTableName)
        else targetTableName.trim()
      val headersJson = ApiHeaderItem.listToJson(headers)

      if (existingId != null && existingId > 0L) {
        val prev = endpointDao.getById(existingId)
        val updated =
          (prev ?: ApiEndpointEntity(id = existingId, name = cleanName, url = url)).copy(
            name = cleanName,
            method = method.name,
            url = url.trim(),
            headersJson = headersJson,
            bodyJson = bodyJson,
            saveToSql = saveToSql,
            targetTableName = derivedTable,
            jsonRootPath = jsonRootPath.trim(),
            saveMode = saveMode.name,
          )
        endpointDao.update(updated)
        onSaved(existingId)
      } else {
        val insertedId =
          endpointDao.insert(
            ApiEndpointEntity(
              name = cleanName,
              method = method.name,
              url = url.trim(),
              headersJson = headersJson,
              bodyJson = bodyJson,
              saveToSql = saveToSql,
              targetTableName = derivedTable,
              jsonRootPath = jsonRootPath.trim(),
              saveMode = saveMode.name,
            )
          )
        onSaved(insertedId)
      }
    }
  }

  fun deleteEndpoint(endpointId: Long) {
    viewModelScope.launch { endpointDao.deleteById(endpointId) }
  }

  fun executeEndpoint(endpoint: ApiEndpointEntity) {
    viewModelScope.launch {
      _executionState.value = EndpointExecutionState(isRunning = true, endpointId = endpoint.id)
      val res = apiExecutionService.executeEndpoint(endpoint, triggerSource = "MANUELL")
      _executionState.value =
        EndpointExecutionState(isRunning = false, endpointId = endpoint.id, result = res)
    }
  }

  fun clearExecutionResult() {
    _executionState.value = EndpointExecutionState()
  }

  fun addQuickRealWorldTemplate(type: String) {
    viewModelScope.launch {
      val ep =
        when (type) {
          "weather" ->
            ApiEndpointEntity(
              name = "Berlin Wetter (Open-Meteo)",
              method = HttpMethod.GET.name,
              url =
                "https://api.open-meteo.com/v1/forecast?latitude=52.52&longitude=13.41&hourly=temperature_2m&forecast_days=1",
              headersJson = ApiHeaderItem.listToJson(listOf(ApiHeaderItem("Accept", "application/json", true))),
              saveToSql = true,
              targetTableName = "ep_berlin_wetter",
              jsonRootPath = "hourly",
              saveMode = SaveMode.REPLACE.name,
            )
          else ->
            ApiEndpointEntity(
              name = "JSONPlaceholder Beiträge",
              method = HttpMethod.GET.name,
              url = "https://jsonplaceholder.typicode.com/posts?_limit=10",
              headersJson = ApiHeaderItem.listToJson(listOf(ApiHeaderItem("Accept", "application/json", true))),
              saveToSql = true,
              targetTableName = "ep_posts",
              jsonRootPath = "",
              saveMode = SaveMode.REPLACE.name,
            )
        }
      endpointDao.insert(ep)
    }
  }
}
