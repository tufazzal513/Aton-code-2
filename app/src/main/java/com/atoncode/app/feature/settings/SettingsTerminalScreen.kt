package com.atoncode.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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

/**
 * Terminal settings, split out of the settings home (S2-10 step 2).
 *
 * The home page is a list of group rows; a group whose content is this heavy —
 * install buttons, progress, diagnostics, six behaviour controls — belongs on
 * its own page. Nothing here is new behaviour: the same three cards that used
 * to sit inside the "Agent" group are now the body of this screen.
 *
 * Order matches what a new user hits first: what the environment *is*
 * (PRoot/Debian, full builds only), then the PRoot-free native prefix (what slim
 * builds actually use), then how commands behave once one of them works.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsTerminalScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val linuxDiagnostics by viewModel.linuxDiagnosticsState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Terminal") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_terminal_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("settings_terminal_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Hidden in a slim build: there is no PRoot binary and no Debian
            // rootfs in the APK, so this card could only ever read "runtime
            // missing" and offer buttons that cannot work.
            if (uiState.linuxEnvironment.isRuntimeAvailable) {
                item(key = "linux_section") {
                    LinuxEnvironmentSectionCard(
                        state = uiState.linuxEnvironment,
                        diagnostics = linuxDiagnostics,
                        onInstall = viewModel::installLinuxEnvironment,
                        onReset = viewModel::resetLinuxEnvironment,
                        onDiagnose = viewModel::runLinuxDiagnostics,
                        onClearDiagnostics = viewModel::clearLinuxDiagnostics
                    )
                }
            }

            item(key = "native_prefix_section") {
                NativePrefixSectionCard(
                    ptyAvailable = viewModel.nativePtyAvailable(),
                    diagnostics = linuxDiagnostics,
                    onProbe = viewModel::runNativePtyProbe,
                    onInstall = viewModel::installNativePrefix,
                    onClear = viewModel::clearLinuxDiagnostics
                )
            }

            item(key = "terminal_behaviour_section") {
                TerminalBehaviourSectionCard(
                    approvalMode = prefs.terminalApprovalMode,
                    timeoutSeconds = prefs.terminalTimeoutSeconds,
                    outputLineLimit = prefs.terminalOutputLineLimit,
                    historyEnabled = prefs.terminalHistoryEnabled,
                    autoScroll = prefs.terminalAutoScroll,
                    fontSizeSp = prefs.terminalFontSizeSp,
                    onApprovalModeChange = viewModel::setTerminalApprovalMode,
                    onTimeoutChange = viewModel::setTerminalTimeoutSeconds,
                    onLineLimitChange = viewModel::setTerminalOutputLineLimit,
                    onHistoryEnabledChange = viewModel::setTerminalHistoryEnabled,
                    onAutoScrollChange = viewModel::setTerminalAutoScroll,
                    onFontSizeChange = viewModel::setTerminalFontSizeSp
                )
            }
        }
    }
}
