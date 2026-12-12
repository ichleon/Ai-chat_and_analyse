package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.cron.CronSchedulerManager
import com.example.data.local.ApiEndpointDao
import com.example.data.local.ApiEndpointEntity
import com.example.data.local.CronExecutionMode
import com.example.data.local.CronJobDao
import com.example.data.local.CronJobEntity
import com.example.data.local.ExecutionLogDao
import com.example.data.local.ExecutionLogEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CronViewModel(
  private val cronJobDao: CronJobDao,
  private val endpointDao: ApiEndpointDao,
  private val executionLogDao: ExecutionLogDao,
  private val scheduler: CronSchedulerManager,
) : ViewModel() {

  val cronJobs: StateFlow<List<CronJobEntity>> =
    cronJobDao
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val endpoints: StateFlow<List<ApiEndpointEntity>> =
    endpointDao
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val logs: StateFlow<List<ExecutionLogEntity>> =
    executionLogDao
      .observeRecent()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val liveCountdowns: StateFlow<Map<Long, Long>> = scheduler.liveCountdowns
  val runningJobs: StateFlow<Set<Long>> = scheduler.runningJobs

  fun saveJob(
    existingId: Long?,
    name: String,
    endpointId: Long,
    intervalSeconds: Long,
    mode: CronExecutionMode,
    isEnabled: Boolean,
  ) {
    viewModelScope.launch {
      val safeSeconds =
        if (mode == CronExecutionMode.WORK_MANAGER) intervalSeconds.coerceAtLeast(900L)
        else intervalSeconds.coerceAtLeast(5L)
      val cronExpr = CronSchedulerManager.buildCronExpression(safeSeconds)
      val cleanName = name.trim().ifBlank { "Auto-Abruf" }

      val job =
        if (existingId != null && existingId > 0L) {
          val prev = cronJobDao.getById(existingId)
          (prev ?: CronJobEntity(id = existingId, name = cleanName, endpointId = endpointId)).copy(
            name = cleanName,
            endpointId = endpointId,
            intervalSeconds = safeSeconds,
            cronExpression = cronExpr,
            executionMode = mode.name,
            isEnabled = isEnabled,
          )
        } else {
          CronJobEntity(
            name = cleanName,
            endpointId = endpointId,
            intervalSeconds = safeSeconds,
            cronExpression = cronExpr,
            executionMode = mode.name,
            isEnabled = isEnabled,
          )
        }

      val id =
        if (existingId != null && existingId > 0L) {
          cronJobDao.update(job)
          existingId
        } else {
          cronJobDao.insert(job)
        }
      scheduler.syncJob(job.copy(id = id))
    }
  }

  fun toggleEnabled(job: CronJobEntity, enabled: Boolean) {
    viewModelScope.launch {
      val updated = job.copy(isEnabled = enabled)
      cronJobDao.update(updated)
      scheduler.syncJob(updated)
    }
  }

  fun runNow(job: CronJobEntity) {
    scheduler.runJobNow(job)
  }

  fun deleteJob(jobId: Long) {
    viewModelScope.launch {
      scheduler.cancelJob(jobId)
      cronJobDao.deleteById(jobId)
    }
  }

  fun clearLogs() {
    viewModelScope.launch { executionLogDao.clearAll() }
  }
}
