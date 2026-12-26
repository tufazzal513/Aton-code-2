package com.atoncode.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.ui.theme.LocalAtonTokens

/**
 * Workspace settings, split out of the settings home (S2-10 step 3).
 *
 * Same reason as the terminal page: storage, the editor/file tree defaults,
 * the GitHub account wiring and the disconnect action are four full cards, and
 * between them they made the "Workspace" group the longest thing on the home
 * page. The home keeps one row per group; the group's body lives here.
 *
 * `onOpenStorage` still navigates away — the storage screen is a browser of the
 * on-disk workspace, not a settings page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsWorkspaceScreen(
    viewModel: SettingsViewModel,
    onOpenStorage: () -> Unit = {},
    onOpenGitHub: () -> Unit = {},
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val snackbarHostState = remember { SnackbarHostState() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = LocalAtonTokens.current.surface.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Workspace") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_workspace_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = LocalAtonTokens.current.surface.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("settings_workspace_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "storage_section") {
                StorageWorkspaceSectionCard(
                    workspacePath = uiState.storageStatus.workspaceRootPath,
                    customSafUri = prefs.customSafWorkspaceUri,
                    isLimitedStorageMode = uiState.storageStatus.isLimitedStorageMode,
                    onOpenStorage = onOpenStorage
                )
            }

            item(key = "editor_files_section") {
                EditorAndFilesSectionCard(
                    prefs = prefs,
                    onFontSizeChange = viewModel::setEditorFontSizeSp,
                    onTabSizeChange = viewModel::setEditorTabSize,
                    onInsertSpacesChange = viewModel::setEditorInsertSpaces,
                    onWordWrapChange = viewModel::setEditorWordWrap,
                    onShowLineNumbersChange = viewModel::setEditorShowLineNumbers,
                    onAutoCloseBracketsChange = viewModel::setEditorAutoCloseBrackets,
                    onShowWhitespaceChange = viewModel::setEditorShowWhitespace,
                    onFoldArrowsChange = viewModel::setEditorFoldArrows,
                    onColorSchemeChange = viewModel::setEditorColorScheme,
                    onNewEditorChange = viewModel::setEditorNewEditorEnabled,
                    onAutosaveModeChange = viewModel::setEditorAutosaveMode,
                    onShowHiddenFilesChange = viewModel::setProjectTreeShowHidden,
                    onShowTreeDetailsChange = viewModel::setProjectTreeShowDetails
                )
            }

            item(key = "github_section") {
                GitHubSettingsSectionCard(
                    activeAccount = uiState.gitHubActiveAccount,
                    savedClientId = prefs.githubClientId,
                    isVerifyingPat = uiState.isVerifyingGitHubPat,
                    patError = uiState.gitHubPatError,
                    deviceCode = uiState.gitHubDeviceCode,
                    isPollingDevice = uiState.isPollingGitHubDevice,
                    authError = uiState.gitHubAuthError,
                    onConnectPat = viewModel::connectGitHubWithPat,
                    onClientIdChanged = viewModel::setGitHubClientId,
                    onStartDeviceFlow = viewModel::startGitHubDeviceFlow,
                    onCancelDeviceFlow = viewModel::cancelGitHubDeviceFlow,
                    onOpenGitHub = onOpenGitHub,
                    onDisconnectGitHub = viewModel::disconnectGitHub
                )
            }

            item(key = "connection_section") {
                val activeProjectPath = remember(
                    uiState.projects,
                    prefs.terminalDefaultWorkingDir
                ) {
                    prefs.terminalDefaultWorkingDir.ifBlank {
                        uiState.projects.maxByOrNull { it.lastOpenedAt }?.displayPath.orEmpty()
                    }
                }
                ConnectionSectionCard(
                    projectFolderPath = activeProjectPath,
                    onDisconnect = viewModel::disconnectWorkspace
                )
            }
        }
    }
}
