package com.example.di

import android.content.Context
import com.example.data.ai.AiOrchestrator
import com.example.data.ai.AiToolExecutor
import com.example.data.ai.HuggingFaceService
import com.example.data.ai.LocalLlamaEngine
import com.example.data.ai.OllamaClient
import com.example.data.cron.CronSchedulerManager
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferencesRepository
import com.example.data.local.DynamicSqlManager
import com.example.data.network.ApiExecutionService

class AppContainer(context: Context) {
  private val appContext = context.applicationContext

  val database: AppDatabase = AppDatabase.getInstance(appContext)
  val preferencesRepository = AppPreferencesRepository(appContext)
  val dynamicSqlManager = DynamicSqlManager(database)

  val apiExecutionService =
    ApiExecutionService(
      client = ApiExecutionService.createDefaultClient(),
      endpointDao = database.apiEndpointDao(),
      logDao = database.executionLogDao(),
      dynamicSqlManager = dynamicSqlManager,
    )

  val cronSchedulerManager =
    CronSchedulerManager(
        context = appContext,
        database = database,
        apiExecutionService = apiExecutionService,
      )
      .also { it.restoreEnabledJobs() }

  val huggingFaceService =
    HuggingFaceService(context = appContext, modelDao = database.localModelDao())

  val localLlamaEngine = LocalLlamaEngine()
  val ollamaClient = OllamaClient()

  val aiToolExecutor =
    AiToolExecutor(
      sqlManager = dynamicSqlManager,
      endpointDao = database.apiEndpointDao(),
      apiExecutionService = apiExecutionService,
    )

  val aiOrchestrator =
    AiOrchestrator(
      preferencesRepo = preferencesRepository,
      localModelDao = database.localModelDao(),
      ollamaServerDao = database.ollamaServerDao(),
      chatMessageDao = database.chatMessageDao(),
      localLlamaEngine = localLlamaEngine,
      ollamaClient = ollamaClient,
      toolExecutor = aiToolExecutor,
    )
}
