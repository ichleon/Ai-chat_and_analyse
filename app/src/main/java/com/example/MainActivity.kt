package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Api
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.local.AppSettings
import com.example.di.AppContainer
import com.example.ui.screens.AiHubScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CronjobsScreen
import com.example.ui.screens.DatabaseScreen
import com.example.ui.screens.EndpointsScreen
import com.example.ui.theme.DataMindTheme
import com.example.ui.viewmodel.AiHubViewModel
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.CronViewModel
import com.example.ui.viewmodel.DatabaseViewModel
import com.example.ui.viewmodel.EndpointsViewModel

sealed class AppDestination(
  val route: String,
  val labelDe: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
) {
  data object Chat : AppDestination("chat", "KI-Chat", Icons.Filled.Chat, Icons.Outlined.Chat)
  data object Apis : AppDestination("apis", "APIs", Icons.Filled.Api, Icons.Outlined.Api)
  data object Cronjobs :
    AppDestination("cronjobs", "Cronjobs", Icons.Filled.Schedule, Icons.Outlined.Schedule)
  data object Database :
    AppDestination("database", "SQL-DB", Icons.Filled.Storage, Icons.Outlined.Storage)
  data object AiHub : AppDestination("ai_hub", "KI & Look", Icons.Filled.Tune, Icons.Outlined.Tune)
}

private val TopDestinations =
  listOf(
    AppDestination.Chat,
    AppDestination.Apis,
    AppDestination.Cronjobs,
    AppDestination.Database,
    AppDestination.AiHub,
  )

class MainActivity : ComponentActivity() {
  private val appContainer by lazy { AppContainer(applicationContext) }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val settings by
        appContainer.preferencesRepository.settingsFlow.collectAsStateWithLifecycle(
          initialValue = AppSettings()
        )

      DataMindTheme(
        themeMode = settings.themeMode,
        accentColor = Color(settings.accentColorArgb),
      ) {
        DataMindAppShell(appContainer = appContainer)
      }
    }
  }
}

@Composable
private fun DataMindAppShell(appContainer: AppContainer) {
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDest = navBackStackEntry?.destination

  val chatVm = remember {
    ChatViewModel(
      chatMessageDao = appContainer.database.chatMessageDao(),
      aiOrchestrator = appContainer.aiOrchestrator,
      preferencesRepo = appContainer.preferencesRepository,
      localLlamaEngine = appContainer.localLlamaEngine,
      localModelDao = appContainer.database.localModelDao(),
      ollamaServerDao = appContainer.database.ollamaServerDao(),
      endpointDao = appContainer.database.apiEndpointDao(),
      sqlManager = appContainer.dynamicSqlManager,
    )
  }
  val endpointsVm = remember {
    EndpointsViewModel(
      endpointDao = appContainer.database.apiEndpointDao(),
      apiExecutionService = appContainer.apiExecutionService,
      sqlManager = appContainer.dynamicSqlManager,
    )
  }
  val cronVm = remember {
    CronViewModel(
      cronJobDao = appContainer.database.cronJobDao(),
      endpointDao = appContainer.database.apiEndpointDao(),
      executionLogDao = appContainer.database.executionLogDao(),
      scheduler = appContainer.cronSchedulerManager,
    )
  }
  val dbVm = remember { DatabaseViewModel(sqlManager = appContainer.dynamicSqlManager) }
  val aiHubVm = remember {
    AiHubViewModel(
      preferencesRepo = appContainer.preferencesRepository,
      localModelDao = appContainer.database.localModelDao(),
      ollamaServerDao = appContainer.database.ollamaServerDao(),
      huggingFaceService = appContainer.huggingFaceService,
      localLlamaEngine = appContainer.localLlamaEngine,
      ollamaClient = appContainer.ollamaClient,
    )
  }

  val navigateToTab: (String) -> Unit = { route ->
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  val density = LocalDensity.current
  val imeVisible = WindowInsets.ime.getBottom(density) > 0

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavRail = maxWidth >= 700.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      bottomBar = {
        if (!useNavRail && !imeVisible) {
          NavigationBar {
            TopDestinations.forEach { dest ->
              val selected = currentDest?.hierarchy?.any { it.route == dest.route } == true
              NavigationBarItem(
                selected = selected,
                onClick = { navigateToTab(dest.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = dest.labelDe,
                  )
                },
                alwaysShowLabel = false,
                modifier = Modifier.testTag("nav_${dest.route}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useNavRail) {
          NavigationRail {
            TopDestinations.forEach { dest ->
              val selected = currentDest?.hierarchy?.any { it.route == dest.route } == true
              NavigationRailItem(
                selected = selected,
                onClick = { navigateToTab(dest.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = dest.labelDe,
                  )
                },
                alwaysShowLabel = false,
                modifier = Modifier.testTag("nav_${dest.route}"),
              )
            }
          }
        }

        NavHost(
          navController = navController,
          startDestination = AppDestination.Chat.route,
          modifier = Modifier.weight(1f).fillMaxSize(),
        ) {
          composable(AppDestination.Chat.route) {
            ChatScreen(
              viewModel = chatVm,
              onOpenAiHub = { navigateToTab(AppDestination.AiHub.route) },
              onOpenEndpoints = { navigateToTab(AppDestination.Apis.route) },
              onOpenDatabase = { navigateToTab(AppDestination.Database.route) },
            )
          }
          composable(AppDestination.Apis.route) { EndpointsScreen(viewModel = endpointsVm) }
          composable(AppDestination.Cronjobs.route) { CronjobsScreen(viewModel = cronVm) }
          composable(AppDestination.Database.route) { DatabaseScreen(viewModel = dbVm) }
          composable(AppDestination.AiHub.route) { AiHubScreen(viewModel = aiHubVm) }
        }
      }
    }
  }
}
