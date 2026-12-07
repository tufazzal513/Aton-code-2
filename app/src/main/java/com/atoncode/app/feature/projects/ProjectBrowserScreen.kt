package com.atoncode.app.feature.projects

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun ProjectBrowserScreen(
    viewModel: ProjectBrowserViewModel,
    onBack: () -> Unit,
    onOpenProjectInfo: (String) -> Unit,
    onOpenSession: (String) -> Unit = {},
    onOpenGitHub: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    initialTerminalDir: String? = null,
    modifier: Modifier = Modifier
) {
    IdeWorkspaceScreen(
        viewModel = viewModel,
        onBack = onBack,
        onOpenProjectInfo = onOpenProjectInfo,
        onOpenSession = onOpenSession,
        onOpenGitHub = onOpenGitHub,
        onOpenSettings = onOpenSettings,
        initialTerminalDir = initialTerminalDir,
        modifier = modifier
    )
}
