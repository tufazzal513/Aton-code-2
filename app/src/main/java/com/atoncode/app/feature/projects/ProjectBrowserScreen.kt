package com.atoncode.app.feature.projects

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun ProjectBrowserScreen(
    viewModel: ProjectBrowserViewModel,
    onBack: () -> Unit,
    onOpenProjectInfo: (String) -> Unit,
    onOpenSession: (String) -> Unit = {},
    onOpenInTermux: (workDir: String?) -> Unit = {},
    onOpenTermuxCommand: (command: String?, workDir: String?) -> Unit = { _, wd -> onOpenInTermux(wd) },
    onOpenGitHub: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    IdeWorkspaceScreen(
        viewModel = viewModel,
        onBack = onBack,
        onOpenProjectInfo = onOpenProjectInfo,
        onOpenSession = onOpenSession,
        onOpenInTermux = onOpenInTermux,
        onOpenTermuxCommand = onOpenTermuxCommand,
        onOpenGitHub = onOpenGitHub,
        onOpenSettings = onOpenSettings,
        modifier = modifier
    )
}
