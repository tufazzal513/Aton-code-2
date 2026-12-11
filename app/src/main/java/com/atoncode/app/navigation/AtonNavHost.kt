package com.atoncode.app.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.atoncode.app.AppContainer
import com.atoncode.app.feature.browser.BrowserScreen
import com.atoncode.app.feature.browser.BrowserViewModel
import com.atoncode.app.feature.chat.ChatHomeScreen
import com.atoncode.app.feature.chat.SessionDetailScreen
import com.atoncode.app.feature.chat.SessionDetailViewModel
import com.atoncode.app.feature.projects.ImportProjectScreen
import com.atoncode.app.feature.projects.ImportProjectViewModel
import com.atoncode.app.feature.projects.ProjectBrowserScreen
import com.atoncode.app.feature.projects.ProjectBrowserViewModel
import com.atoncode.app.feature.projects.ProjectInfoScreen
import com.atoncode.app.feature.projects.ProjectInfoViewModel
import com.atoncode.app.feature.projects.ProjectsScreen
import com.atoncode.app.feature.projects.ProjectsViewModel
import com.atoncode.app.feature.providers.AddProviderScreen
import com.atoncode.app.feature.providers.AddProviderViewModel
import com.atoncode.app.feature.providers.ModelsScreen
import com.atoncode.app.feature.providers.ModelsViewModel
import com.atoncode.app.feature.providers.ProviderDetailScreen
import com.atoncode.app.feature.providers.ProviderDetailViewModel
import com.atoncode.app.feature.providers.ProvidersListScreen
import com.atoncode.app.feature.providers.ProvidersViewModel
import com.atoncode.app.feature.run.RunScreen
import com.atoncode.app.feature.run.RunViewModel
import com.atoncode.app.feature.sessions.SessionsScreen
import com.atoncode.app.feature.sessions.SessionsViewModel
import com.atoncode.app.feature.settings.SettingsAppScreen
import com.atoncode.app.feature.settings.SettingsScreen
import com.atoncode.app.feature.settings.SettingsTerminalScreen
import com.atoncode.app.feature.settings.SettingsViewModel
import com.atoncode.app.feature.settings.SettingsWorkspaceScreen
import com.atoncode.app.feature.settings.ThemeGalleryScreen
import com.atoncode.app.feature.github.GitHubControlCenterScreen
import com.atoncode.app.feature.github.GitHubSection
import com.atoncode.app.feature.github.GitHubViewModel
import com.atoncode.app.feature.storage.StorageScreen
import com.atoncode.app.feature.storage.StorageViewModel
import com.atoncode.app.feature.terminal.TerminalScreen
import com.atoncode.app.feature.terminal.TerminalViewModel

private data class TopLevelTab(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TopLevelTabs = listOf(
    TopLevelTab(SessionsRoute, "Sessions", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_sessions"),
    TopLevelTab(ProjectsRoute, "Projects", Icons.Rounded.Folder, Icons.Outlined.Folder, "nav_projects"),
    TopLevelTab(SettingsRoute, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
)

private fun isTabSelected(destination: NavDestination?, route: Any): Boolean {
    if (destination == null) return route == SessionsRoute
    return when (route) {
        SessionsRoute -> destination.hasRoute<SessionsRoute>()
        ProjectsRoute -> destination.hasRoute<ProjectsRoute>()
        SettingsRoute -> destination.hasRoute<SettingsRoute>()
        else -> false
    }
}

@Composable
fun AtonNavHost(
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val agentStates by container.repository.agentRunManager.agentStates.collectAsStateWithLifecycle()
    val activeBackgroundTasks by container.repository.activeBackgroundTasks
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val runningAgentCount = remember(agentStates, activeBackgroundTasks) {
        val activeSessions = agentStates.filterValues { it.isRunning }.keys +
            activeBackgroundTasks
                .filter { it.status == com.atoncode.app.core.database.BackgroundTaskStatus.RUNNING && it.sessionId.isNotBlank() }
                .map { it.sessionId }
        activeSessions.size
    }

    val isTopLevel = currentDest == null ||
        currentDest.hasRoute<SessionsRoute>() ||
        currentDest.hasRoute<ProjectsRoute>() ||
        currentDest.hasRoute<SettingsRoute>()

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (isTopLevel && !useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        TopLevelTabs.forEach { tab ->
                            val selected = isTabSelected(currentDest, tab.route)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(tab.route) },
                                icon = {
                                    val iconVector = if (selected) tab.selectedIcon else tab.unselectedIcon
                                    if (tab.route == SessionsRoute && runningAgentCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge(modifier = Modifier.testTag("nav_sessions_running_badge")) {
                                                    Text(
                                                        text = runningAgentCount.toString(),
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            }
                                        ) {
                                            Icon(iconVector, contentDescription = tab.label)
                                        }
                                    } else {
                                        Icon(iconVector, contentDescription = tab.label)
                                    }
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTopLevel && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TopLevelTabs.forEach { tab ->
                            val selected = isTabSelected(currentDest, tab.route)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(tab.route) },
                                icon = {
                                    val iconVector = if (selected) tab.selectedIcon else tab.unselectedIcon
                                    if (tab.route == SessionsRoute && runningAgentCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge(modifier = Modifier.testTag("nav_sessions_running_badge")) {
                                                    Text(
                                                        text = runningAgentCount.toString(),
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            }
                                        ) {
                                            Icon(iconVector, contentDescription = tab.label)
                                        }
                                    } else {
                                        Icon(iconVector, contentDescription = tab.label)
                                    }
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = SessionsRoute,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<SessionsRoute> {
                        val vm: SessionsViewModel = viewModel(
                            factory = SessionsViewModel.Factory(container.repository, container.preferencesRepository)
                        )
                        SessionsScreen(
                            viewModel = vm,
                            onOpenSession = { sessionId ->
                                navController.navigate(SessionDetailRoute(sessionId))
                            },
                            onOpenProviders = {
                                navigateTopLevel(SettingsRoute)
                            },
                            onOpenSettings = {
                                navigateTopLevel(SettingsRoute)
                            }
                        )
                    }

                    composable<ProjectsRoute> {
                        val vm: ProjectsViewModel = viewModel(
                            factory = ProjectsViewModel.Factory(
                                container.repository,
                                container.preferencesRepository,
                                container.projectFileManager
                            )
                        )
                        ProjectsScreen(
                            viewModel = vm,
                            onOpenProjectBrowser = { projectId ->
                                navController.navigate(ProjectBrowserRoute(projectId))
                            },
                            onOpenProjectInfo = { projectId ->
                                navController.navigate(ProjectInfoRoute(projectId))
                            },
                            onOpenImportProject = {
                                navController.navigate(ImportProjectRoute)
                            },
                            onOpenSession = { sessionId ->
                                navController.navigate(SessionDetailRoute(sessionId))
                            },
                            onOpenTerminal = { projectId, workDir ->
                                navController.navigate(
                                    ProjectBrowserRoute(projectId = projectId, initialTerminalDir = workDir)
                                )
                            },
                            onOpenGitHub = {
                                navController.navigate(GitHubRoute())
                            }
                        )
                    }

                    composable<ImportProjectRoute> {
                        val vm: ImportProjectViewModel = viewModel(
                            factory = ImportProjectViewModel.Factory(container.repository)
                        )
                        ImportProjectScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onImported = { projectId ->
                                navController.popBackStack()
                                navController.navigate(ProjectBrowserRoute(projectId))
                            }
                        )
                    }

                    composable<ProjectInfoRoute> { entry ->
                        val route = entry.toRoute<ProjectInfoRoute>()
                        val vm: ProjectInfoViewModel = viewModel(
                            factory = ProjectInfoViewModel.Factory(
                                route.projectId,
                                container.repository,
                                container.preferencesRepository
                            )
                        )
                        ProjectInfoScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenExplorer = { projectId ->
                                navController.navigate(ProjectBrowserRoute(projectId))
                            },
                            onStartSession = { sessionId ->
                                navController.navigate(SessionDetailRoute(sessionId))
                            }
                        )
                    }

                    composable<SettingsRoute> {
                        val vm: SettingsViewModel = viewModel(
                            factory = SettingsViewModel.Factory(
                                container.repository,
                                container.preferencesRepository,
                                container.linuxEnvironment,
                                container.prefixManager,
                                container.nativeLibDirPath
                            )
                        )
                        SettingsScreen(
                            viewModel = vm,
                            onOpenProviders = { navController.navigate(ProvidersRoute) },
                            onOpenProviderDetail = { providerId ->
                                navController.navigate(ProviderDetailRoute(providerId))
                            },
                            onOpenAddProvider = { presetId ->
                                navController.navigate(AddProviderRoute(presetId))
                            },
                            onOpenModels = { providerId ->
                                navController.navigate(ModelsRoute(providerId))
                            },
                            onOpenTerminal = {
                                navController.navigate(SettingsTerminalRoute)
                            },
                            onOpenWorkspace = {
                                navController.navigate(SettingsWorkspaceRoute)
                            },
                            onOpenApp = {
                                navController.navigate(SettingsAppRoute)
                            },
                            onBack = {
                                if (!navController.popBackStack()) {
                                    navigateTopLevel(SessionsRoute)
                                }
                            }
                        )
                    }

                    composable<StorageRoute> {
                        val vm: StorageViewModel = viewModel(
                            factory = StorageViewModel.Factory(
                                container.repository,
                                container.preferencesRepository,
                                container.projectFileManager
                            )
                        )
                        StorageScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenProject = { projectId ->
                                navController.navigate(ProjectBrowserRoute(projectId))
                            }
                        )
                    }

                    composable<SettingsTerminalRoute> {
                        val vm: SettingsViewModel = viewModel(
                            factory = SettingsViewModel.Factory(
                                container.repository,
                                container.preferencesRepository,
                                container.linuxEnvironment,
                                container.prefixManager,
                                container.nativeLibDirPath
                            )
                        )
                        SettingsTerminalScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<SettingsWorkspaceRoute> {
                        val vm: SettingsViewModel = viewModel(
                            factory = SettingsViewModel.Factory(
                                container.repository,
                                container.preferencesRepository,
                                container.linuxEnvironment,
                                container.prefixManager,
                                container.nativeLibDirPath
                            )
                        )
                        SettingsWorkspaceScreen(
                            viewModel = vm,
                            onOpenStorage = { navController.navigate(StorageRoute) },
                            onOpenGitHub = { navController.navigate(GitHubRoute()) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<SettingsAppRoute> {
                        val vm: SettingsViewModel = viewModel(
                            factory = SettingsViewModel.Factory(
                                container.repository,
                                container.preferencesRepository,
                                container.linuxEnvironment,
                                container.prefixManager,
                                container.nativeLibDirPath
                            )
                        )
                        SettingsAppScreen(
                            viewModel = vm,
                            onOpenThemeGallery = { navController.navigate(ThemeGalleryRoute) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<ThemeGalleryRoute> {
                        val vm: SettingsViewModel = viewModel(
                            factory = SettingsViewModel.Factory(
                                container.repository,
                                container.preferencesRepository,
                                container.linuxEnvironment,
                                container.prefixManager,
                                container.nativeLibDirPath
                            )
                        )
                        ThemeGalleryScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<ChatHomeRoute> {
                        ChatHomeScreen(
                            container = container,
                            onOpenDrawer = { },
                            onOpenSettings = { navigateTopLevel(SettingsRoute) },
                            onOpenModels = { providerId -> navController.navigate(ModelsRoute(providerId)) },
                            onOpenProjectFiles = { projectId ->
                                navController.navigate(ProjectBrowserRoute(projectId))
                            },
                            onOpenProjectFileInEditor = { projectId, relPath, lineNumber ->
                                navController.navigate(
                                    ProjectBrowserRoute(
                                        projectId = projectId,
                                        initialFilePath = relPath,
                                        initialLine = lineNumber
                                    )
                                )
                            }
                        )
                    }

                    composable<TerminalRoute> {
                        val vm: TerminalViewModel = viewModel(
                            factory = TerminalViewModel.Factory(
                                initialProjectId = null,
                                initialSessionId = null,
                                initialWorkingDirectory = null,
                                repository = container.repository,
                                preferencesRepository = container.preferencesRepository
                            )
                        )
                        TerminalScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            showBackButton = true
                        )
                    }

                    composable<BrowserRoute> { entry ->
                        val route = entry.toRoute<BrowserRoute>()
                        val vm: BrowserViewModel = viewModel(
                            factory = BrowserViewModel.Factory(route.url)
                        )
                        BrowserScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<RunRoute> {
                        val vm: RunViewModel = viewModel(
                            factory = RunViewModel.Factory(container.repository, null)
                        )
                        RunScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<SessionDetailRoute> { entry ->
                        val route = entry.toRoute<SessionDetailRoute>()
                        val vm: SessionDetailViewModel = viewModel(
                            factory = SessionDetailViewModel.Factory(
                                route.sessionId,
                                container.repository,
                                container.preferencesRepository
                            )
                        )
                        SessionDetailScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenSession = { newSessionId ->
                                navController.navigate(SessionDetailRoute(newSessionId)) {
                                    popUpTo(SessionDetailRoute(route.sessionId)) { inclusive = true }
                                }
                            },
                            onOpenProviders = { navigateTopLevel(SettingsRoute) },
                            onOpenModels = { providerId -> navController.navigate(ModelsRoute(providerId)) },
                            onOpenSettings = { navigateTopLevel(SettingsRoute) },
                            onOpenProjectFiles = { projectId ->
                                navController.navigate(ProjectBrowserRoute(projectId))
                            },
                            onOpenProjectFileInEditor = { projectId, relPath, lineNumber ->
                                navController.navigate(
                                    ProjectBrowserRoute(
                                        projectId = projectId,
                                        initialFilePath = relPath,
                                        initialLine = lineNumber
                                    )
                                )
                            }
                        )
                    }

                    composable<ProjectBrowserRoute> { entry ->
                        val route = entry.toRoute<ProjectBrowserRoute>()
                        val vm: ProjectBrowserViewModel = viewModel(
                            factory = ProjectBrowserViewModel.Factory(
                                route.projectId,
                                container.repository,
                                container.projectFileManager,
                                container.preferencesRepository
                            )
                        )
                        androidx.compose.runtime.LaunchedEffect(
                            route.projectId,
                            route.initialFilePath,
                            route.initialLine
                        ) {
                            route.initialFilePath?.let { relPath ->
                                vm.requestOpenFromNavigation(relPath, route.initialLine)
                            }
                        }
                        ProjectBrowserScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenProjectInfo = { projectId ->
                                navController.navigate(ProjectInfoRoute(projectId))
                            },
                            onOpenSession = { sessionId ->
                                navController.navigate(SessionDetailRoute(sessionId))
                            },
                            onOpenGitHub = {
                                navController.navigate(GitHubRoute())
                            },
                            onOpenSettings = {
                                navigateTopLevel(SettingsRoute)
                            },
                            initialTerminalDir = route.initialTerminalDir
                        )
                    }

                    composable<ProvidersRoute> {
                        val vm: ProvidersViewModel = viewModel(
                            factory = ProvidersViewModel.Factory(container.repository)
                        )
                        ProvidersListScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenProvider = { providerId ->
                                navController.navigate(ProviderDetailRoute(providerId))
                            },
                            onOpenAddProvider = { presetId ->
                                navController.navigate(AddProviderRoute(presetId))
                            }
                        )
                    }

                    composable<ProviderDetailRoute> { entry ->
                        val route = entry.toRoute<ProviderDetailRoute>()
                        val vm: ProviderDetailViewModel = viewModel(
                            factory = ProviderDetailViewModel.Factory(route.providerId, container.repository)
                        )
                        ProviderDetailScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenModels = { providerId ->
                                navController.navigate(ModelsRoute(providerId))
                            }
                        )
                    }

                    composable<AddProviderRoute> { entry ->
                        val route = entry.toRoute<AddProviderRoute>()
                        val vm: AddProviderViewModel = viewModel(
                            factory = AddProviderViewModel.Factory(route.presetId, container.repository)
                        )
                        AddProviderScreen(
                            viewModel = vm,
                            onCancel = { navController.popBackStack() },
                            onSaved = { providerId ->
                                navController.popBackStack()
                                navController.navigate(ProviderDetailRoute(providerId))
                            }
                        )
                    }

                    composable<ModelsRoute> { entry ->
                        val route = entry.toRoute<ModelsRoute>()
                        val vm: ModelsViewModel = viewModel(
                            factory = ModelsViewModel.Factory(
                                route.providerId,
                                container.repository,
                                container.preferencesRepository
                            )
                        )
                        ModelsScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<GitHubRoute> { entry ->
                        val route = entry.toRoute<GitHubRoute>()
                        val vm: GitHubViewModel = viewModel(
                            factory = GitHubViewModel.Factory(
                                repository = container.repository,
                                preferencesRepository = container.preferencesRepository
                            )
                        )
                        androidx.compose.runtime.LaunchedEffect(route.initialSection) {
                            route.initialSection?.let { secName ->
                                runCatching { GitHubSection.valueOf(secName) }.getOrNull()?.let { sec ->
                                    vm.navigateTo(sec, clearStack = true)
                                }
                            }
                        }
                        GitHubControlCenterScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
