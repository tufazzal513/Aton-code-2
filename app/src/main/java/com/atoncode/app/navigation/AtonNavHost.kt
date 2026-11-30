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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.atoncode.app.AppContainer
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
import com.atoncode.app.feature.sessions.SessionsScreen
import com.atoncode.app.feature.sessions.SessionsViewModel
import com.atoncode.app.feature.settings.SettingsScreen
import com.atoncode.app.feature.settings.SettingsViewModel
import com.atoncode.app.feature.terminal.TerminalScreen
import com.atoncode.app.feature.terminal.TerminalViewModel
import com.atoncode.app.feature.github.GitHubControlCenterScreen
import com.atoncode.app.feature.github.GitHubSection
import com.atoncode.app.feature.github.GitHubViewModel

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

@Composable
fun AtonNavHost(
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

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
                            val selected = when (tab.route) {
                                is SessionsRoute -> currentDest?.hasRoute<SessionsRoute>() ?: true
                                is ProjectsRoute -> currentDest?.hasRoute<ProjectsRoute>() == true
                                is SettingsRoute -> currentDest?.hasRoute<SettingsRoute>() == true
                                else -> false
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(tab.testTag),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                            val selected = when (tab.route) {
                                is SessionsRoute -> currentDest?.hasRoute<SessionsRoute>() ?: true
                                is ProjectsRoute -> currentDest?.hasRoute<ProjectsRoute>() == true
                                is SettingsRoute -> currentDest?.hasRoute<SettingsRoute>() == true
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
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
                            onOpenTerminal = { projectId ->
                                navController.navigate(TerminalRoute(projectId = projectId))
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
                            },
                            onOpenTerminal = { projectId ->
                                navController.navigate(TerminalRoute(projectId = projectId))
                            }
                        )
                    }

                    composable<SettingsRoute> {
                        val vm: SettingsViewModel = viewModel(
                            factory = SettingsViewModel.Factory(container.repository, container.preferencesRepository)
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
                                navController.navigate(TerminalRoute())
                            },
                            onOpenGitHub = {
                                navController.navigate(GitHubRoute())
                            },
                            onBack = {
                                if (!navController.popBackStack()) {
                                    navigateTopLevel(SessionsRoute)
                                }
                            }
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
                            onOpenProviders = { navController.navigate(ProvidersRoute) },
                            onOpenModels = { providerId -> navController.navigate(ModelsRoute(providerId)) },
                            onOpenTerminal = { projectId ->
                                navController.navigate(TerminalRoute(projectId = projectId))
                            }
                        )
                    }

                    composable<ProjectBrowserRoute> { entry ->
                        val route = entry.toRoute<ProjectBrowserRoute>()
                        val vm: ProjectBrowserViewModel = viewModel(
                            factory = ProjectBrowserViewModel.Factory(
                                route.projectId,
                                container.repository,
                                container.projectFileManager
                            )
                        )
                        ProjectBrowserScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenProjectInfo = { projectId ->
                                navController.navigate(ProjectInfoRoute(projectId))
                            },
                            onOpenTerminal = { projectId ->
                                navController.navigate(TerminalRoute(projectId = projectId))
                            }
                        )
                    }

                    composable<TerminalRoute> { entry ->
                        val route = entry.toRoute<TerminalRoute>()
                        val vm: TerminalViewModel = viewModel(
                            factory = TerminalViewModel.Factory(
                                initialProjectId = route.projectId,
                                initialSessionId = route.sessionId,
                                initialWorkingDirectory = route.workingDirectory,
                                repository = container.repository,
                                preferencesRepository = container.preferencesRepository
                            )
                        )
                        TerminalScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() }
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
