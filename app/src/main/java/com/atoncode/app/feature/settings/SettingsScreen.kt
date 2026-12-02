package com.atoncode.app.feature.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.background.VoiceCompletionHelper
import com.atoncode.app.core.database.BackgroundTaskStatus
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.mcp.McpTransportType
import com.atoncode.app.core.ui.components.SettingsCard
import com.atoncode.app.core.ui.components.SettingsItemRow
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ProviderPreset
import com.atoncode.app.feature.providers.ChooseFallbackModelBottomSheet
import com.atoncode.app.feature.providers.ChooseProviderBottomSheet
import com.atoncode.app.feature.providers.ConnectedProviderCard
import com.atoncode.app.feature.providers.CustomProviderDialog
import com.atoncode.app.feature.providers.FallbackModelChoice
import com.atoncode.app.feature.providers.ProviderKeysDialog
import com.atoncode.app.core.ui.components.TermuxSetupModalDialog
import kotlinx.coroutines.launch
import java.nio.charset.StandardCharsets

private enum class ActiveSettingsDialog {
    AGENT, WEB_SEARCH, MCP, PERMISSIONS,
    BACKGROUND_TASKS, CLEAR_HISTORY, PRIVACY, LICENSES
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenProviders: () -> Unit,
    onOpenProviderDetail: (String) -> Unit,
    onOpenAddProvider: (String?) -> Unit,
    onOpenModels: (String?) -> Unit,
    onOpenGitHub: () -> Unit = {},
    onOpenStorage: () -> Unit = {},
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val atonColors = LocalAtonColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var activeDialog by remember { mutableStateOf<ActiveSettingsDialog?>(null) }
    var showTermuxWizard by remember { mutableStateOf(false) }
    var showChooseProviderSheet by remember { mutableStateOf(false) }
    var showCustomProviderDialog by remember { mutableStateOf(false) }
    var customDialogEditingProvider by remember { mutableStateOf<ProviderEntity?>(null) }
    var customDialogPreset by remember { mutableStateOf<ProviderPreset?>(null) }
    var keysDialogProviderId by remember { mutableStateOf<String?>(null) }
    var deleteConfirmProvider by remember { mutableStateOf<ProviderEntity?>(null) }
    var showChooseFallbackSheet by remember { mutableStateOf(false) }
    var showAddMcpDialog by remember { mutableStateOf(false) }
    var showAddPermRuleDialog by remember { mutableStateOf(false) }
    var showCommandDialog by remember { mutableStateOf(false) }
    var editingCommand by remember { mutableStateOf<CustomCommandEntity?>(null) }
    var showSkillDialog by remember { mutableStateOf(false) }
    var editingSkill by remember { mutableStateOf<SkillEntity?>(null) }
    var showBackupMenu by remember { mutableStateOf(false) }
    var showExportWithKeysConfirm by remember { mutableStateOf(false) }
    var showPasteBackupDialog by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* reflected automatically on next composition check */ }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.exportWorkspaceJson().toByteArray(StandardCharsets.UTF_8))
                }
            }
        }
    }

    val exportProvidersLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = viewModel.buildProvidersBackupJson(includeKeys = false)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(StandardCharsets.UTF_8))
                    }
                }.onSuccess {
                    snackbarHostState.showSnackbar("Providers backup exported ✓")
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(err.message ?: "Export failed")
                }
            }
        }
    }

    val exportProvidersWithKeysLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = viewModel.buildProvidersBackupJson(includeKeys = true)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(StandardCharsets.UTF_8))
                    }
                }.onSuccess {
                    snackbarHostState.showSnackbar("Providers backup with keys exported ✓")
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(err.message ?: "Export failed")
                }
            }
        }
    }

    val importProvidersLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(StandardCharsets.UTF_8)?.use {
                    it.readText()
                }
            }.onSuccess { raw ->
                if (raw.isNullOrBlank()) {
                    scope.launch {
                        snackbarHostState.showSnackbar("Selected file is empty.")
                    }
                } else {
                    viewModel.importProvidersBackupJson(raw)
                }
            }.onFailure { err ->
                scope.launch {
                    snackbarHostState.showSnackbar(err.message ?: "Unable to read backup file")
                }
            }
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val keysByProvider = remember(uiState.apiKeys) { uiState.apiKeys.groupBy { it.providerId } }
    val connectedProviders = remember(uiState.providers, keysByProvider) {
        uiState.providers.filter { p ->
            !keysByProvider[p.id].isNullOrEmpty() ||
                p.isCustom ||
                (p.isLocal && p.connectionStatus != ConnectionStatus.UNCONFIGURED.name)
        }
    }
    val defaultProvider = uiState.providers.firstOrNull { it.id == prefs.defaultProviderId }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            MediumTopAppBar(
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.mediumTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. PROVIDERS & API KEYS (Screens 8, 17, 21, 63)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Providers & API keys",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Add several providers at once. Turn ON the toggle of the provider you want to work with - the other keys stay saved. \"Fetch models\" loads new models.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (connectedProviders.isEmpty()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_no_providers_card"),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, atonColors.subtleBorder)
                        ) {
                            Text(
                                text = "No provider connected yet. Add one below.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            connectedProviders.forEach { provider ->
                                val providerKeys = keysByProvider[provider.id].orEmpty()
                                ConnectedProviderCard(
                                    provider = provider,
                                    hasKeys = providerKeys.isNotEmpty(),
                                    isFetchingModels = uiState.fetchingModelsProviderId == provider.id,
                                    onToggleEnabled = { enabled ->
                                        viewModel.toggleProviderEnabled(provider, enabled)
                                    },
                                    onEdit = {
                                        customDialogEditingProvider = provider
                                        customDialogPreset = null
                                        showCustomProviderDialog = true
                                    },
                                    onDelete = { deleteConfirmProvider = provider },
                                    onOpenKeys = { keysDialogProviderId = provider.id },
                                    onFetchModels = { viewModel.fetchModelsForProvider(provider.id) },
                                    onOpenModels = { onOpenModels(provider.id) }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { showChooseProviderSheet = true },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_add_provider_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add provider", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                customDialogEditingProvider = null
                                customDialogPreset = null
                                showCustomProviderDialog = true
                            },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_custom_endpoint_btn")
                        ) {
                            Text(
                                text = "Custom endpoint",
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Text(
                        text = "Backup your providers and keys to a file, or share them with friends so they can import them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { exportProvidersLauncher.launch("aton-providers-backup.json") },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_export_providers_btn")
                        ) {
                            Text("Export", color = MaterialTheme.colorScheme.onSurface)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val json = viewModel.buildProvidersBackupJson(includeKeys = false)
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "ATON CODE Providers Backup")
                                        putExtra(Intent.EXTRA_TEXT, json)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share providers backup"))
                                }
                            },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_share_providers_btn")
                        ) {
                            Text("Share", color = MaterialTheme.colorScheme.onSurface)
                        }
                        OutlinedButton(
                            onClick = { importProvidersLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_import_providers_btn")
                        ) {
                            Text("Import", color = MaterialTheme.colorScheme.onSurface)
                        }
                        Box {
                            IconButton(
                                onClick = { showBackupMenu = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("settings_backup_more_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "More backup options",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            DropdownMenu(
                                expanded = showBackupMenu,
                                onDismissRequest = { showBackupMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Paste JSON") },
                                    onClick = {
                                        showBackupMenu = false
                                        showPasteBackupDialog = true
                                    },
                                    modifier = Modifier.testTag("settings_paste_json_menu_item")
                                )
                                DropdownMenuItem(
                                    text = { Text("Export with keys") },
                                    onClick = {
                                        showBackupMenu = false
                                        showExportWithKeysConfirm = true
                                    },
                                    modifier = Modifier.testTag("settings_export_with_keys_menu_item")
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showPasteBackupDialog = true },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, atonColors.subtleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_paste_json_btn")
                    ) {
                        Text("Paste JSON", color = MaterialTheme.colorScheme.onSurface)
                    }

                    uiState.importProgress?.let { (done, total) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .testTag("settings_import_progress"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            LinearProgressIndicator(
                                progress = { (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Importing providers... ($done / $total)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 2. AUTO-SWITCH (WHEN A LIMIT IS REACHED) (Screens 8, 17, 21, 22, 23)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Auto-switch (when a limit is reached)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, atonColors.subtleBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Auto-switch when a limit is reached",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "All keys of the chosen model are tried first (the next key when one is finished). Then the order below: first provider/model, then second, third...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = prefs.autoKeyFallback,
                                    onCheckedChange = viewModel::setAutoKeyFallback,
                                    modifier = Modifier.testTag("settings_auto_fallback_switch")
                                )
                            }

                            HorizontalDivider(
                                thickness = 1.dp,
                                color = atonColors.subtleBorder.copy(alpha = 0.7f)
                            )

                            Text(
                                text = "Fallback order",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            if (prefs.fallbackOrder.isEmpty()) {
                                Text(
                                    text = "No fallback yet. Add a provider + model below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    prefs.fallbackOrder.forEachIndexed { index, target ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("fallback_order_row_$index"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${index + 1}. ${target.providerName}",
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = target.modelId,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = { viewModel.moveFallbackModel(index, -1) },
                                                enabled = index > 0,
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .testTag("fallback_up_$index")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                                    contentDescription = "Move up",
                                                    tint = if (index > 0) MaterialTheme.colorScheme.onSurfaceVariant else atonColors.mutedText.copy(alpha = 0.4f)
                                                )
                                            }
                                            IconButton(
                                                onClick = { viewModel.moveFallbackModel(index, 1) },
                                                enabled = index < prefs.fallbackOrder.lastIndex,
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .testTag("fallback_down_$index")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                                    contentDescription = "Move down",
                                                    tint = if (index < prefs.fallbackOrder.lastIndex) MaterialTheme.colorScheme.onSurfaceVariant else atonColors.mutedText.copy(alpha = 0.4f)
                                                )
                                            }
                                            IconButton(
                                                onClick = { viewModel.removeFallbackModel(index) },
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .testTag("fallback_delete_$index")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Delete,
                                                    contentDescription = "Remove fallback",
                                                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Button(
                                    onClick = { showChooseFallbackSheet = true },
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("settings_add_fallback_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add fallback")
                                }
                                TextButton(
                                    onClick = viewModel::resetLimitFlags,
                                    modifier = Modifier.testTag("settings_reset_limit_flags_btn")
                                ) {
                                    Text("Limit flags reset")
                                }
                            }

                            Text(
                                text = "If every key / provider has reached its limit, the app will stop and tell you. Flags clear automatically the next day.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // hidden: not in reference UI (Models & Diagnostics card removed; Models moved to provider card)

            // 4. AUTO-APPROVE ALL PERMISSIONS (Screen 24)
            item {
                AutoApprovePermissionsCard(
                    checked = prefs.permissionMode == PermissionMode.FULL_PROJECT_ACCESS,
                    onCheckedChange = { enabled ->
                        viewModel.setPermissionMode(
                            if (enabled) PermissionMode.FULL_PROJECT_ACCESS else PermissionMode.ASK_EVERY_TIME
                        )
                    }
                )
            }

            // 4b. STORAGE & WORKSPACE
            item {
                val activeWorkspacePath = remember(uiState.projects) {
                    uiState.projects.maxByOrNull { it.lastOpenedAt }?.displayPath.orEmpty()
                }
                StorageWorkspaceSectionCard(
                    workspacePath = activeWorkspacePath,
                    customSafUri = prefs.customSafWorkspaceUri,
                    onOpenStorage = onOpenStorage
                )
            }

            // 4c. COMMANDS & EXECUTION
            item {
                CommandsExecutionSectionCard(
                    autoApproveCommands = prefs.autoApproveCommands,
                    commandTimeoutSeconds = prefs.commandTimeoutSeconds,
                    onToggleAutoApprove = viewModel::setAutoApproveCommands,
                    onSelectTimeoutSeconds = viewModel::setCommandTimeoutSeconds
                )
            }

            // 4d. GITHUB (PAT & BROWSER DEVICE FLOW)
            item {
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

            // 5. BACKGROUND WORK & VOICE (Screens 24, 25)
            item {
                BackgroundWorkAndVoiceCard(
                    voiceCompletionEnabled = prefs.voiceCompletionEnabled,
                    onToggleVoiceCompletion = viewModel::setVoiceCompletionEnabled,
                    onTestVoice = {
                        VoiceCompletionHelper.speakCompletionPhrase(context) { ok ->
                            if (!ok) {
                                scope.launch {
                                    snackbarHostState.showSnackbar("Text-to-speech engine unavailable on this device")
                                }
                            }
                        }
                    }
                )
            }

            // 6. REASONING (Screen 25)
            item {
                ReasoningEffortCard(
                    currentEffort = prefs.reasoningEffort,
                    onSelectEffort = viewModel::setReasoningEffort,
                    maxOutputTokens = prefs.maxOutputTokens,
                    onMaxOutputTokensChange = viewModel::setMaxOutputTokens,
                    temperature = prefs.temperature,
                    onTemperatureChange = viewModel::setTemperature,
                    contextLimit = prefs.contextCompactionLimit,
                    onContextLimitChange = viewModel::setContextCompactionLimit,
                    contextStrategy = prefs.contextStrategy,
                    onContextStrategyChange = viewModel::setContextStrategy
                )
            }

            // 7. MCP SERVERS (Screens 26-30)
            item {
                McpServersSectionCard(
                    servers = uiState.mcpServers,
                    snapshots = uiState.mcpSnapshots,
                    onToggleEnabled = { srv, enabled ->
                        viewModel.saveMcpServer(
                            id = srv.id,
                            name = srv.name,
                            endpoint = srv.endpoint,
                            transport = McpTransportType.fromStored(srv.transport),
                            authHeader = "",
                            clearAuthHeader = false,
                            enabled = enabled,
                            allowLocalNetwork = srv.allowLocalNetwork
                        )
                    },
                    onTestServer = viewModel::connectMcpServer,
                    onDeleteServer = viewModel::deleteMcpServer,
                    onAddClick = { showAddMcpDialog = true },
                    onInspectAllClick = { activeDialog = ActiveSettingsDialog.MCP }
                )
            }

            // 7. PERMISSION RULES (Screens 31-36)
            item {
                val mergedRules = remember(uiState.projectPermissionRules, uiState.permissionRules) {
                    uiState.projectPermissionRules + uiState.permissionRules
                }
                PermissionRulesSectionCard(
                    rules = mergedRules,
                    onDeleteRule = viewModel::deletePermissionRule,
                    onAddRuleClick = { showAddPermRuleDialog = true }
                )
            }

            // 8. CUSTOM COMMANDS (Screens 37-39)
            item {
                val mergedCommands = remember(uiState.customCommands, uiState.projectCustomCommands) {
                    uiState.customCommands + uiState.projectCustomCommands
                }
                CustomCommandsSectionCard(
                    commands = mergedCommands,
                    onAddCommandClick = {
                        editingCommand = null
                        showCommandDialog = true
                    },
                    onEditCommandClick = { cmd ->
                        editingCommand = cmd
                        showCommandDialog = true
                    },
                    onDeleteCommand = viewModel::deleteCustomCommand
                )
            }

            // 9. SKILLS (Screens 37, 40-41)
            item {
                val mergedSkills = remember(uiState.skills, uiState.projectSkills) {
                    uiState.skills + uiState.projectSkills
                }
                SkillsSectionCard(
                    skills = mergedSkills,
                    onAddSkillClick = {
                        editingSkill = null
                        showSkillDialog = true
                    },
                    onEditSkillClick = { skill ->
                        editingSkill = skill
                        showSkillDialog = true
                    },
                    onDeleteSkill = viewModel::deleteSkill
                )
            }

            // 11. APPEARANCE (Screens 42-43)
            item {
                AppearanceSectionCard(
                    currentTheme = prefs.themeMode,
                    currentLanguage = prefs.appLanguage,
                    onSelectTheme = viewModel::setThemeMode,
                    onSelectLanguage = viewModel::setAppLanguage
                )
            }

            // 12. CONNECTION (Screens 42-43)
            item {
                val activeProjectPath = remember(uiState.projects, prefs.terminalDefaultWorkingDir) {
                    prefs.terminalDefaultWorkingDir.ifBlank {
                        uiState.projects.maxByOrNull { it.lastOpenedAt }?.displayPath.orEmpty()
                    }
                }
                ConnectionSectionCard(
                    projectFolderPath = activeProjectPath,
                    onDisconnect = viewModel::disconnectWorkspace,
                    termuxConnected = prefs.termuxConnected,
                    termuxLastCheckedAt = prefs.termuxLastCheckedAt,
                    termuxLastError = prefs.termuxLastError,
                    termuxStatus = uiState.termuxStatus,
                    termuxRelease = uiState.termuxRelease,
                    termuxAccessLevel = prefs.termuxAccessLevel,
                    termuxAgentEnabled = prefs.termuxAgentEnabled,
                    appLanguage = prefs.appLanguage,
                    isCheckingTermux = uiState.isCheckingTermux,
                    termuxBridge = viewModel.termuxBridge,
                    onOpenTermuxWizard = {
                        viewModel.recheckTermux(probe = true)
                        showTermuxWizard = true
                    },
                    onOpenTermuxApp = viewModel::openTermuxApp,
                    onDisconnectTermux = viewModel::disconnectTermux,
                    onCheckTermuxUpdate = viewModel::checkForTermuxUpdate,
                    onDismissTermuxRelease = viewModel::dismissTermuxReleaseCheck,
                    onSelectTermuxAccessLevel = viewModel::setTermuxAccessLevel,
                    onToggleTermuxAgentEnabled = viewModel::setTermuxAgentEnabled
                )
            }

            // 13. ABOUT (Screens 42-43)
            item {
                AboutSectionCard()
            }

            // hidden: not in reference UI (Advanced section removed; model params moved to Reasoning card and Clear History moved to Sessions screen)
        }
    }

    when (activeDialog) {
        ActiveSettingsDialog.AGENT -> AgentSettingsDialog(
            prefs = prefs,
            onDismiss = { activeDialog = null },
            onSave = { mode, effort, iters, ctx ->
                viewModel.setDefaultAgentMode(mode)
                viewModel.setReasoningEffort(effort)
                viewModel.setMaxIterations(iters)
                viewModel.setContextCompactionLimit(ctx)
            }
        )
        ActiveSettingsDialog.WEB_SEARCH -> WebSearchConfigDialog(
            prefs = prefs,
            isTesting = uiState.isTestingConnection,
            testStatus = uiState.webSearchTestStatus,
            onTestConnection = viewModel::testWebSearchConnection,
            onSave = viewModel::setWebSearchConfig,
            onDismiss = { activeDialog = null }
        )
        ActiveSettingsDialog.MCP -> McpServersDialog(
            servers = uiState.mcpServers,
            snapshots = uiState.mcpSnapshots,
            mcpToolRegistry = viewModel.mcpToolRegistry,
            inspectOutput = uiState.mcpInspectOutput,
            onClearInspectOutput = viewModel::clearMcpInspectOutput,
            onSave = viewModel::saveMcpServer,
            onConnect = viewModel::connectMcpServer,
            onDisconnect = viewModel::disconnectMcpServer,
            onSetToolPermission = viewModel::setMcpToolPermission,
            onReadResource = viewModel::readMcpResource,
            onPreviewPrompt = viewModel::previewMcpPrompt,
            onDelete = viewModel::deleteMcpServer,
            onDismiss = { activeDialog = null }
        )
        ActiveSettingsDialog.PERMISSIONS -> PermissionsManagerDialog(
            currentPermissionMode = prefs.permissionMode,
            rules = uiState.permissionRules,
            onUpdatePermissionMode = viewModel::setPermissionMode,
            onUpdateRule = viewModel::updatePermissionRule,
            onDismiss = { activeDialog = null }
        )
        ActiveSettingsDialog.BACKGROUND_TASKS -> BackgroundTasksDialog(
            tasks = uiState.backgroundTasks,
            hasNotificationPermission = viewModel.hasNotificationPermission(),
            onRequestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onCancelTask = viewModel::cancelBackgroundTask,
            onClearCompleted = viewModel::clearCompletedBackgroundTasks,
            onDismiss = { activeDialog = null }
        )
        ActiveSettingsDialog.CLEAR_HISTORY -> AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Clear Session History?") },
            text = { Text("Deletes all AI coding sessions and chat messages. Your API keys, providers, and project folders remain intact.") },
            dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearSessionHistory()
                    activeDialog = null
                }) { Text("Clear All", color = MaterialTheme.colorScheme.error) }
            }
        )
        ActiveSettingsDialog.PRIVACY -> AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Privacy & Security Architecture") },
            text = {
                Text("ATON CODE requires no account and routes zero traffic through an application-owned AI proxy. API keys are encrypted locally using Android Keystore AES-256-GCM. When you send a prompt, your device communicates directly with your selected AI provider, which receives the prompt and any project context or files you approve.")
            },
            confirmButton = { TextButton(onClick = { activeDialog = null }) { Text("Close") } }
        )
        ActiveSettingsDialog.LICENSES -> AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Open-Source Licenses") },
            text = {
                Text("Built with Kotlin, Jetpack Compose, Material Design 3, AndroidX Room, DataStore, Navigation Compose, OkHttp, and Kotlinx Serialization under Apache 2.0.")
            },
            confirmButton = { TextButton(onClick = { activeDialog = null }) { Text("Close") } }
        )
        null -> Unit
    }

    if (showTermuxWizard) {
        TermuxSetupModalDialog(
            status = uiState.termuxStatus,
            accessLevel = prefs.termuxAccessLevel,
            appLanguage = prefs.appLanguage,
            isChecking = uiState.isCheckingTermux,
            isInstallingPackages = uiState.isInstallingTermuxPkgs,
            packageInstallMessage = uiState.termuxPackageOutput,
            onRecheck = { viewModel.recheckTermux(probe = true) },
            onOpenTermux = viewModel::openTermuxApp,
            onInstallPackages = viewModel::installDefaultTermuxPackages,
            onSelectAccessLevel = viewModel::setTermuxAccessLevel,
            onDismiss = { showTermuxWizard = false }
        )
    }

    if (showAddMcpDialog) {
        AddMcpServerSimpleDialog(
            onAdd = { name, url, headers ->
                viewModel.saveMcpServer(
                    id = null,
                    name = name,
                    endpoint = url,
                    transport = McpTransportType.STREAMABLE_HTTP,
                    authHeader = headers,
                    clearAuthHeader = false,
                    enabled = true,
                    allowLocalNetwork = url.startsWith("http://", ignoreCase = true)
                )
            },
            onDismiss = { showAddMcpDialog = false }
        )
    }

    if (showAddPermRuleDialog) {
        AddPermissionRuleDialog(
            onAdd = viewModel::addCustomPatternPermissionRule,
            onDismiss = { showAddPermRuleDialog = false }
        )
    }

    if (showCommandDialog) {
        CustomCommandSimpleDialog(
            editingCommand = editingCommand,
            onSave = viewModel::saveCustomCommand,
            onDismiss = {
                showCommandDialog = false
                editingCommand = null
            }
        )
    }

    if (showSkillDialog) {
        SkillSimpleDialog(
            editingSkill = editingSkill,
            onSave = { id, name, desc, instructions, enabled ->
                viewModel.saveSkill(
                    id = id,
                    name = name,
                    description = desc,
                    instructions = instructions,
                    enabled = enabled
                )
            },
            onDismiss = {
                showSkillDialog = false
                editingSkill = null
            }
        )
    }

    if (showChooseProviderSheet) {
        ChooseProviderBottomSheet(
            onSelectPreset = { preset ->
                showChooseProviderSheet = false
                customDialogEditingProvider = null
                customDialogPreset = preset
                showCustomProviderDialog = true
            },
            onDismiss = { showChooseProviderSheet = false }
        )
    }

    if (showCustomProviderDialog) {
        val editing = customDialogEditingProvider
        val existingModelsCsv = remember(editing?.id, uiState.models) {
            if (editing == null) "" else {
                uiState.models
                    .filter { it.providerId == editing.id }
                    .map { it.modelId }
                    .distinct()
                    .joinToString(", ")
            }
        }
        CustomProviderDialog(
            editingProvider = editing,
            initialPreset = customDialogPreset,
            initialModelIdsCsv = existingModelsCsv,
            onDiscoverModels = viewModel::discoverUnsavedEndpointModels,
            onSave = { existingId, presetId, name, baseUrl, protocol, modelIdsCsv, rawApiKey, allowInsecureHttp ->
                viewModel.saveCustomOrEditedProvider(
                    existingId = existingId,
                    presetId = presetId,
                    name = name,
                    baseUrl = baseUrl,
                    protocol = protocol,
                    modelIdsCsv = modelIdsCsv,
                    rawApiKey = rawApiKey,
                    allowInsecureHttp = allowInsecureHttp,
                    onCompleted = {
                        showCustomProviderDialog = false
                        customDialogEditingProvider = null
                        customDialogPreset = null
                    }
                )
            },
            onDismiss = {
                showCustomProviderDialog = false
                customDialogEditingProvider = null
                customDialogPreset = null
            }
        )
    }

    val activeKeysProvider = keysDialogProviderId?.let { pid ->
        uiState.providers.firstOrNull { it.id == pid }
    }
    if (activeKeysProvider != null) {
        val keysForDialog = uiState.apiKeys.filter { it.providerId == activeKeysProvider.id }
        ProviderKeysDialog(
            provider = activeKeysProvider,
            keys = keysForDialog,
            onAddKey = { rawKey -> viewModel.addProviderApiKey(activeKeysProvider.id, rawKey) },
            onDeleteKey = { keyId -> viewModel.deleteProviderApiKey(keyId) },
            onDismiss = { keysDialogProviderId = null }
        )
    }

    val pendingDelete = deleteConfirmProvider
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmProvider = null },
            title = { Text("Remove ${pendingDelete.name}?") },
            text = {
                Text("Removes its saved API keys and disconnects this provider from your active list.")
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmProvider = null }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteOrDisconnectProvider(pendingDelete.id)
                        deleteConfirmProvider = null
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    if (showChooseFallbackSheet) {
        val fallbackChoices = remember(uiState.providers, uiState.models, connectedProviders) {
            val connectedIds = connectedProviders.map { it.id }.toSet()
            val providerMap = uiState.providers.associateBy { it.id }
            val result = linkedMapOf<Pair<String, String>, FallbackModelChoice>()
            val sortedModels = uiState.models.sortedWith(
                compareByDescending<com.atoncode.app.core.database.ModelEntity> { it.providerId in connectedIds }
                    .thenBy { it.modelId.lowercase() }
            )
            sortedModels.forEach { m ->
                val p = providerMap[m.providerId] ?: return@forEach
                result[p.id to m.modelId] = FallbackModelChoice(p.id, p.name, m.modelId)
            }
            connectedProviders.forEach { p ->
                listOf(p.customModelId, p.defaultModelId)
                    .filter { it.isNotBlank() }
                    .forEach { mid ->
                        result.putIfAbsent(p.id to mid, FallbackModelChoice(p.id, p.name, mid))
                    }
            }
            result.values.toList()
        }
        ChooseFallbackModelBottomSheet(
            choices = fallbackChoices,
            onSelect = { choice ->
                viewModel.addFallbackModel(choice.providerId, choice.providerName, choice.modelId)
                showChooseFallbackSheet = false
            },
            onDismiss = { showChooseFallbackSheet = false }
        )
    }

    if (showExportWithKeysConfirm) {
        AlertDialog(
            onDismissRequest = { showExportWithKeysConfirm = false },
            title = { Text("Export with keys?") },
            text = {
                Text("This file will contain your API keys in plain text. Keep it private.")
            },
            dismissButton = {
                TextButton(onClick = { showExportWithKeysConfirm = false }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExportWithKeysConfirm = false
                        exportProvidersWithKeysLauncher.launch("aton-providers-backup-with-keys.json")
                    },
                    modifier = Modifier.testTag("export_with_keys_confirm_btn")
                ) {
                    Text("Export", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    if (showPasteBackupDialog) {
        var pastedJson by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteBackupDialog = false },
            title = { Text("Paste providers JSON") },
            text = {
                OutlinedTextField(
                    value = pastedJson,
                    onValueChange = { pastedJson = it },
                    label = { Text("Backup JSON") },
                    placeholder = { Text("{\"format\":\"clozed-providers\", ...}") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_paste_json_input")
                )
            },
            dismissButton = {
                TextButton(onClick = { showPasteBackupDialog = false }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val content = pastedJson.trim()
                        showPasteBackupDialog = false
                        if (content.isNotEmpty()) {
                            viewModel.importProvidersBackupJson(content)
                        }
                    },
                    enabled = pastedJson.isNotBlank(),
                    modifier = Modifier.testTag("settings_paste_json_confirm_btn")
                ) {
                    Text("Import")
                }
            }
        )
    }
}
