package com.example.data.cron

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.local.CronExecutionMode
import com.example.data.local.CronJobEntity
import com.example.data.local.DynamicSqlManager
import com.example.data.network.ApiExecutionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.max

class CronPollWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val jobId = inputData.getLong(KEY_CRON_JOB_ID, -1L)
    if (jobId <= 0L) return Result.failure()

    val db = AppDatabase.getInstance(applicationContext)
    val cronDao = db.cronJobDao()
    val endpointDao = db.apiEndpointDao()
    val logDao = db.executionLogDao()
    val sqlManager = DynamicSqlManager(db)
    val apiService =
      ApiExecutionService(
        client = ApiExecutionService.createDefaultClient(),
        endpointDao = endpointDao,
        logDao = logDao,
        dynamicSqlManager = sqlManager,
      )

    val job = cronDao.getById(jobId) ?: return Result.failure()
    if (!job.isEnabled) return Result.success()
    val endpoint = endpointDao.getById(job.endpointId) ?: return Result.failure()

    val result =
      apiService.executeEndpoint(
        endpoint = endpoint,
        triggerSource = "CRON_WORKMANAGER",
        cronJobId = job.id,
      )
    val now = System.currentTimeMillis()
    cronDao.update(
      job.copy(
        lastRunAt = now,
        nextRunAt = now + job.intervalSeconds * 1000L,
        lastRunSuccess = result.success,
        lastRunMessage =
          if (result.success) {
            "HTTP ${result.statusCode} • ${result.rowsSaved} Zeilen gespeichert"
          } else {
            result.errorMessage ?: "Fehler beim Abruf"
          },
      )
    )
    return if (result.success) Result.success() else Result.retry()
  }

  companion object {
    const val KEY_CRON_JOB_ID = "cron_job_id"
  }
}

class CronSchedulerManager(
  private val context: Context,
  private val database: AppDatabase,
  private val apiExecutionService: ApiExecutionService,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val workManager = WorkManager.getInstance(context)
  private val tickerJobs = ConcurrentHashMap<Long, Job>()

  private val _liveCountdowns = MutableStateFlow<Map<Long, Long>>(emptyMap())
  val liveCountdowns: StateFlow<Map<Long, Long>> = _liveCountdowns.asStateFlow()

  private val _runningJobs = MutableStateFlow<Set<Long>>(emptySet())
  val runningJobs: StateFlow<Set<Long>> = _runningJobs.asStateFlow()

  fun restoreEnabledJobs() {
    scope.launch {
      val enabled = database.cronJobDao().getEnabledJobs()
      enabled.forEach { syncJob(it) }
    }
  }

  fun syncJob(job: CronJobEntity) {
    val uniqueWorkName = "cron_job_${job.id}"
    // Always stop previous live ticker for this job first
    tickerJobs.remove(job.id)?.cancel()
    removeCountdown(job.id)

    if (!job.isEnabled) {
      workManager.cancelUniqueWork(uniqueWorkName)
      return
    }

    val mode =
      runCatching { CronExecutionMode.valueOf(job.executionMode) }
        .getOrDefault(CronExecutionMode.WORK_MANAGER)

    if (mode == CronExecutionMode.WORK_MANAGER) {
      val minutes = max(15L, job.intervalSeconds / 60L)
      val constraints =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
      val request =
        PeriodicWorkRequestBuilder<CronPollWorker>(minutes, TimeUnit.MINUTES)
          .setConstraints(constraints)
          .setInputData(
            Data.Builder().putLong(CronPollWorker.KEY_CRON_JOB_ID, job.id).build()
          )
          .build()
      workManager.enqueueUniquePeriodicWork(
        uniqueWorkName,
        ExistingPeriodicWorkPolicy.UPDATE,
        request,
      )
    } else {
      workManager.cancelUniqueWork(uniqueWorkName)
      startForegroundTicker(job)
    }
  }

  fun cancelJob(jobId: Long) {
    tickerJobs.remove(jobId)?.cancel()
    removeCountdown(jobId)
    workManager.cancelUniqueWork("cron_job_$jobId")
  }

  fun runJobNow(job: CronJobEntity) {
    scope.launch { executeJobInternal(job, triggerSource = "CRON_MANUELL") }
  }

  fun enqueueOneTimeBackground(jobId: Long) {
    val request =
      OneTimeWorkRequestBuilder<CronPollWorker>()
        .setInputData(Data.Builder().putLong(CronPollWorker.KEY_CRON_JOB_ID, jobId).build())
        .build()
    workManager.enqueue(request)
  }

  private fun startForegroundTicker(initialJob: CronJobEntity) {
    val intervalSec = max(5L, initialJob.intervalSeconds)
    val ticker =
      scope.launch {
        var remaining = intervalSec
        while (isActive) {
          val latest = database.cronJobDao().getById(initialJob.id)
          if (latest == null || !latest.isEnabled) break
          updateCountdown(initialJob.id, remaining)
          delay(1000L)
          remaining--
          if (remaining <= 0L) {
            executeJobInternal(latest, triggerSource = "CRON_TICKER")
            remaining = max(5L, latest.intervalSeconds)
          }
        }
        removeCountdown(initialJob.id)
      }
    tickerJobs[initialJob.id] = ticker
  }

  private suspend fun executeJobInternal(job: CronJobEntity, triggerSource: String) {
    _runningJobs.value = _runningJobs.value + job.id
    try {
      val endpoint = database.apiEndpointDao().getById(job.endpointId)
      if (endpoint == null) {
        database
          .cronJobDao()
          .update(
            job.copy(
              lastRunAt = System.currentTimeMillis(),
              lastRunSuccess = false,
              lastRunMessage = "Zugehöriger Endpunkt wurde gelöscht.",
            )
          )
        return
      }
      val res =
        apiExecutionService.executeEndpoint(
          endpoint = endpoint,
          triggerSource = triggerSource,
          cronJobId = job.id,
        )
      val now = System.currentTimeMillis()
      database
        .cronJobDao()
        .update(
          job.copy(
            lastRunAt = now,
            nextRunAt = now + job.intervalSeconds * 1000L,
            lastRunSuccess = res.success,
            lastRunMessage =
              if (res.success) {
                "HTTP ${res.statusCode} • ${res.rowsSaved} Zeilen"
              } else {
                res.errorMessage ?: "Abruffehler"
              },
          )
        )
    } finally {
      _runningJobs.value = _runningJobs.value - job.id
    }
  }

  private fun updateCountdown(jobId: Long, sec: Long) {
    _liveCountdowns.value = _liveCountdowns.value.toMutableMap().apply { put(jobId, sec) }
  }

  private fun removeCountdown(jobId: Long) {
    _liveCountdowns.value = _liveCountdowns.value.toMutableMap().apply { remove(jobId) }
  }

  companion object {
    fun buildCronExpression(intervalSeconds: Long): String {
      return when {
        intervalSeconds < 60 -> "*/${max(5L, intervalSeconds)} * * * * *"
        intervalSeconds < 3600 -> "*/${max(1L, intervalSeconds / 60)} * * * *"
        intervalSeconds < 86400 -> "0 */${max(1L, intervalSeconds / 3600)} * * *"
        else -> "0 0 */${max(1L, intervalSeconds / 86400)} * *"
      }
    }

    fun formatIntervalDe(seconds: Long): String {
      return when {
        seconds < 60 -> "Alle $seconds Sek."
        seconds < 3600 -> "Alle ${seconds / 60} Min."
        seconds < 86400 -> "Alle ${seconds / 3600} Std."
        else -> "Alle ${seconds / 86400} Tage"
      }
    }
  }
}
