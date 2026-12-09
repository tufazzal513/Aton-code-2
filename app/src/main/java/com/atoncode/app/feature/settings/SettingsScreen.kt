package com.atoncode.app.feature.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.background.VoiceCompletionHelper
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.mcp.McpTransportType
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.AtonMonoTypography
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
    val linuxDiagnostics by viewModel.linuxDiagnosticsState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val atonColors = LocalAtonColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var searchQuery by remember { mutableStateOf("") }
    var activeDialog by remember { mutableStateOf<ActiveSettingsDialog?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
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

    // S2-10: the settings home used to be one long scroll of 17 cards. Now the
    // cards live under four collapsible group headers (AI / Agent / Workspace /
    // App), AntiGem style: open one group at a time so the page reads clean.
    // A search term force-opens every group so matches are never hidden.
    var expandedGroup by remember { mutableStateOf<String?>(null) }
    var pendingScrollSection by remember { mutableStateOf<String?>(null) }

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
                    snackbarHostState.showSnackbar("Providers backup exported")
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
                    snackbarHostState.showSnackbar("Providers backup with keys exported")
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

    LaunchedEffect(Unit) {
        viewModel.refreshLinuxEnvironment()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshLinuxEnvironment()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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

    val trimmedQuery = searchQuery.trim()
    fun matches(vararg terms: String): Boolean {
        if (trimmedQuery.isEmpty()) return true
        return terms.any { it.contains(trimmedQuery, ignoreCase = true) }
    }

    val showProviders = matches(
        "providers", "api keys", "models", "fetch models", "custom endpoint",
        "export", "import", "share", "backup",
        *connectedProviders.map { it.name }.toTypedArray()
    )
    val showAutoSwitch = matches("auto-switch", "auto switch", "fallback", "limit", "quota")
    val showReasoning = matches(
        "reasoning", "effort", "max output tokens", "temperature",
        "context", "sliding", "token budget", "ai response language",
        "language", "bengali", "english", "auto"
    )
    val showSkills = matches(
        "skills", "reusable instructions", "markdown skill",
        *uiState.skills.map { it.name }.toTypedArray(),
        *uiState.projectSkills.map { it.name }.toTypedArray()
    )
    val showAutoApprove = matches("auto-approve", "permissions", "full project access", "risky")
    val showPermissionRules = matches("permission rules", "wildcard", "allow", "ask", "deny")
    val showLinux = matches(
        "linux", "debian", "proot", "rootfs", "environment", "apt", "python", "node", "gcc"
    )
    val showTerminalBehaviour = matches(
        "terminal", "approval mode", "timeout", "font size", "auto-scroll",
        "auto scroll", "history", "output lines"
    )
    val showMcp = matches(
        "mcp", "servers", "tools", "http",
        *uiState.mcpServers.map { it.name }.toTypedArray()
    )
    val showCustomCommands = matches(
        "custom commands", "slash commands", "command",
        *uiState.customCommands.map { it.name }.toTypedArray(),
        *uiState.projectCustomCommands.map { it.name }.toTypedArray()
    )
    val showBackgroundWork = matches("background work", "voice", "notifications", "battery", "tts")
    val showCommandsExec = matches("commands", "execution", "timeout", "auto-approve commands")
    val showStorage = matches("storage", "workspace", "folder", "files", "saf")
    val showEditorFiles = matches(
        "editor", "files", "code", "font size", "tab size", "spaces",
        "word wrap", "line numbers", "autosave", "brackets", "whitespace",
        "hidden files", "ignored", "tree"
    )
    val showGitHub = matches("github", "pat", "token", "device flow", "repositories", "git")
    val showConnection = matches("connection", "project folder", "disconnect")
    val showAppearance = matches("appearance", "theme", "dark", "light", "system", "app language")
    val showAbout = matches("about", "version", "privacy", "keystore", "open-source")

    val showAiHeader = showProviders || showAutoSwitch || showReasoning || showSkills
    val showAgentHeader = showAutoApprove || showPermissionRules || showLinux ||
        showTerminalBehaviour || showMcp ||
        showCustomCommands || showBackgroundWork || showCommandsExec
    val showWorkspaceHeader = showStorage || showEditorFiles || showGitHub || showConnection
    val showAppHeader = showAppearance || showAbout
    val hasAnyMatches = showAiHeader || showAgentHeader || showWorkspaceHeader || showAppHeader

    // A group's rows are only laid out when it is open (or while searching, so a
    // match can never be hidden behind a collapsed header).
    fun groupOpen(name: String): Boolean = trimmedQuery.isNotEmpty() || expandedGroup == name

    val sectionIndices = remember(
        trimmedQuery, expandedGroup,
        showProviders, showAutoSwitch, showReasoning, showSkills,
        showAutoApprove, showPermissionRules, showMcp,
        showCustomCommands, showBackgroundWork, showCommandsExec,
        showStorage, showEditorFiles, showGitHub, showConnection, showAppearance, showAbout
    ) {
        val map = mutableMapOf<String, Int>()
        var idx = 0
        idx++ // search bar
        if (trimmedQuery.isEmpty()) idx++ // 3-tile status strip
        if (showAiHeader) {
            idx++ // AI header
            if (groupOpen("AI")) {
                if (showProviders) { map["providers"] = idx; idx++ }
                if (showAutoSwitch) { map["auto_switch"] = idx; idx++ }
                if (showReasoning) { map["reasoning"] = idx; idx++ }
                if (showSkills) { map["skills"] = idx; idx++ }
            }
        }
        if (showAgentHeader) {
            idx++ // Agent header
            if (groupOpen("Agent")) {
                if (showAutoApprove) { map["auto_approve"] = idx; idx++ }
                if (showPermissionRules) { map["permission_rules"] = idx; idx++ }
                if (showLinux) { map["linux"] = idx; idx++ }
                if (showMcp) { map["mcp"] = idx; idx++ }
                if (showCustomCommands) { map["custom_commands"] = idx; idx++ }
                if (showBackgroundWork) { map["background_work"] = idx; idx++ }
                if (showCommandsExec) { map["commands_exec"] = idx; idx++ }
            }
        }
        if (showWorkspaceHeader) {
            idx++ // Workspace header
            if (groupOpen("Workspace")) {
                if (showStorage) { map["storage"] = idx; idx++ }
                if (showEditorFiles) { map["editor_files"] = idx; idx++ }
                if (showGitHub) { map["github"] = idx; idx++ }
                if (showConnection) { map["connection"] = idx; idx++ }
            }
        }
        if (showAppHeader) {
            idx++ // App header
            if (groupOpen("App")) {
                if (showAppearance) { map["appearance"] = idx; idx++ }
                if (showAbout) { map["about"] = idx }
            }
        }
        map
    }

    // Open the owning group, then scroll to the requested card once it is laid
    // out (used by the status strip tiles).
    LaunchedEffect(pendingScrollSection, expandedGroup) {
        val target = pendingScrollSection ?: return@LaunchedEffect
        sectionIndices[target]?.let { index ->
            listState.animateScrollToItem(index)
            pendingScrollSection = null
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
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
                        style = MaterialTheme.typography.headlineLarge
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Inline search bar
            item(key = "settings_search") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search settings") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.testTag("settings_search_clear")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_search_input")
                )
            }

            // 3-tile quick status strip
            if (trimmedQuery.isEmpty()) {
                item(key = "settings_status_strip") {
                    // Either environment counts as a working Linux side: the
                    // native Termux prefix (slim builds) or the PRoot + Debian
                    // rootfs (full builds). Checking only the latter made the
                    // strip read "not installed" right after installing the
                    // prefix.
                    val linuxInstalled = uiState.linuxEnvironment.isReady ||
                        viewModel.nativePrefixInstalled()
                    val linuxLabel = if (linuxInstalled) "installed" else "not installed"
                    val linuxColor = if (linuxInstalled) {
                        atonColors.success
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val githubAccount = uiState.gitHubActiveAccount
                    val githubSubtitle = githubAccount?.let { "@${it.login}" } ?: "not connected"

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SettingsStatusStripTile(
                            title = connectedProviders.size.toString(),
                            subtitle = if (connectedProviders.size == 1) "provider" else "providers",
                            subtitleColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = {
                                expandedGroup = "AI"
                                pendingScrollSection = "providers"
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_strip_providers")
                        )
                        SettingsStatusStripTile(
                            title = "Linux",
                            subtitle = linuxLabel,
                            subtitleColor = linuxColor,
                            onClick = {
                                expandedGroup = "Agent"
                                pendingScrollSection = "linux"
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_strip_linux")
                        )
                        SettingsStatusStripTile(
                            title = "GitHub",
                            subtitle = githubSubtitle,
                            subtitleColor = if (githubAccount != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            onClick = {
                                expandedGroup = "Workspace"
                                pendingScrollSection = "github"
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_strip_github")
                        )
                    }
                }
            }

            if (!hasAnyMatches) {
                item(key = "settings_empty_search") {
                    EmptyState(
                        icon = Icons.Rounded.SearchOff,
                        title = "No matching settings",
                        subtitle = "Try another keyword like providers, Linux, GitHub, or language.",
                        actionLabel = "Clear search",
                        onAction = { searchQuery = "" },
                        testTag = "settings_search_empty"
                    )
                }
            }

            // GROUP 1: AI
            if (showAiHeader) {
                item(key = "section_ai") {
                    SettingsGroupHeader(
                        title = "AI",
                        expanded = groupOpen("AI"),
                        onToggle = { expandedGroup = if (expandedGroup == "AI") null else "AI" }
                    )
                }
            }

            if (showProviders && groupOpen("AI")) {
                item(key = "providers_section") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TintedIconTile(
                                    icon = Icons.Rounded.Key,
                                    tint = AtonTileTint.BLUE
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Providers & API keys",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Add several providers at once. Enable the one you want to work with — other keys stay saved.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (connectedProviders.isEmpty()) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_no_providers_card"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Text(
                                        text = "No provider connected yet. Add one below.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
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
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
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
                                Button(
                                    onClick = {
                                        customDialogEditingProvider = null
                                        customDialogPreset = null
                                        showCustomProviderDialog = true
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .testTag("settings_custom_endpoint_btn")
                                ) {
                                    Text(
                                        text = "Custom endpoint",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

                            Text(
                                text = "Back up your providers and keys to a file, or share them so others can import them.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { exportProvidersLauncher.launch("aton-providers-backup.json") },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 42.dp)
                                        .testTag("settings_export_providers_btn")
                                ) {
                                    Text("Export", maxLines = 1)
                                }
                                Button(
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
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 42.dp)
                                        .testTag("settings_share_providers_btn")
                                ) {
                                    Text("Share", maxLines = 1)
                                }
                                Button(
                                    onClick = { importProvidersLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 42.dp)
                                        .testTag("settings_import_providers_btn")
                                ) {
                                    Text("Import", maxLines = 1)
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

                            Button(
                                onClick = { showPasteBackupDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 42.dp)
                                    .testTag("settings_paste_json_btn")
                            ) {
                                Text("Paste JSON")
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
                }
            }

            if (showAutoSwitch && groupOpen("AI")) {
                item(key = "auto_switch_section") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TintedIconTile(
                                    icon = Icons.Rounded.SwapHoriz,
                                    tint = AtonTileTint.PURPLE
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Auto-switch",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Tries all keys of the active model first, then falls back down the list when a limit is hit.",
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

                            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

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
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("fallback_order_row_$index")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${index + 1}. ${target.providerName}",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = target.modelId,
                                                        style = AtonMonoTypography.small,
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
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Button(
                                    onClick = { showChooseFallbackSheet = true },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 42.dp)
                                        .testTag("settings_add_fallback_btn")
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

            if (showReasoning && groupOpen("AI")) {
                item(key = "reasoning_section") {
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
                        onContextStrategyChange = viewModel::setContextStrategy,
                        aiResponseLanguage = prefs.aiResponseLanguage,
                        onAiResponseLanguageChange = viewModel::setAiResponseLanguage
                    )
                }
            }

            if (showSkills && groupOpen("AI")) {
                item(key = "skills_section") {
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
            }

            // GROUP 2: AGENT
            if (showAgentHeader) {
                item(key = "section_agent") {
                    SettingsGroupHeader(
                        title = "Agent",
                        expanded = groupOpen("Agent"),
                        onToggle = { expandedGroup = if (expandedGroup == "Agent") null else "Agent" }
                    )
                }
            }

            if (showAutoApprove && groupOpen("Agent")) {
                item(key = "auto_approve_section") {
                    AutoApprovePermissionsCard(
                        checked = prefs.permissionMode == PermissionMode.FULL_PROJECT_ACCESS,
                        onCheckedChange = { enabled ->
                            viewModel.setPermissionMode(
                                if (enabled) PermissionMode.FULL_PROJECT_ACCESS else PermissionMode.ASK_EVERY_TIME
                            )
                        }
                    )
                }
            }

            if (showPermissionRules && groupOpen("Agent")) {
                item(key = "permission_rules_section") {
                    val mergedRules = remember(uiState.projectPermissionRules, uiState.permissionRules) {
                        uiState.projectPermissionRules + uiState.permissionRules
                    }
                    PermissionRulesSectionCard(
                        rules = mergedRules,
                        onDeleteRule = viewModel::deletePermissionRule,
                        onAddRuleClick = { showAddPermRuleDialog = true }
                    )
                }
            }

            if (showLinux && groupOpen("Agent")) {
                // In a slim build (`arm32-slim`) the PRoot binaries and the
                // Debian rootfs are deliberately not packaged, so this card
                // would only ever read "runtime missing / not installed" and
                // offer buttons that cannot work. Hide it rather than show a
                // dead end; the native prefix card below is the real path there.
                val prootRuntimePresent = uiState.linuxEnvironment.isRuntimeAvailable
                if (prootRuntimePresent) {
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
            }

            if (showTerminalBehaviour && groupOpen("Agent")) {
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

            if (showMcp && groupOpen("Agent")) {
                item(key = "mcp_section") {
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
            }

            if (showCustomCommands && groupOpen("Agent")) {
                item(key = "custom_commands_section") {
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
            }

            if (showBackgroundWork && groupOpen("Agent")) {
                item(key = "background_work_section") {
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
            }

            if (showCommandsExec && groupOpen("Agent")) {
                item(key = "commands_exec_section") {
                    CommandsExecutionSectionCard(
                        autoApproveCommands = prefs.autoApproveCommands,
                        commandTimeoutSeconds = prefs.commandTimeoutSeconds,
                        onToggleAutoApprove = viewModel::setAutoApproveCommands,
                        onSelectTimeoutSeconds = viewModel::setCommandTimeoutSeconds
                    )
                }
            }

            // GROUP 3: WORKSPACE
            if (showWorkspaceHeader) {
                item(key = "section_workspace") {
                    SettingsGroupHeader(
                        title = "Workspace",
                        expanded = groupOpen("Workspace"),
                        onToggle = { expandedGroup = if (expandedGroup == "Workspace") null else "Workspace" }
                    )
                }
            }

            if (showStorage && groupOpen("Workspace")) {
                item(key = "storage_section") {
                    StorageWorkspaceSectionCard(
                        workspacePath = uiState.storageStatus.workspaceRootPath,
                        customSafUri = prefs.customSafWorkspaceUri,
                        isLimitedStorageMode = uiState.storageStatus.isLimitedStorageMode,
                        onOpenStorage = onOpenStorage
                    )
                }
            }

            if (showEditorFiles && groupOpen("Workspace")) {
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
                        onAutosaveModeChange = viewModel::setEditorAutosaveMode,
                        onShowHiddenFilesChange = viewModel::setProjectTreeShowHidden,
                        onShowTreeDetailsChange = viewModel::setProjectTreeShowDetails
                    )
                }
            }

            if (showGitHub && groupOpen("Workspace")) {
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
            }

            if (showConnection && groupOpen("Workspace")) {
                item(key = "connection_section") {
                    val activeProjectPath = remember(uiState.projects, prefs.terminalDefaultWorkingDir) {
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

            // GROUP 4: APP
            if (showAppHeader) {
                item(key = "section_app") {
                    SettingsGroupHeader(
                        title = "App",
                        expanded = groupOpen("App"),
                        onToggle = { expandedGroup = if (expandedGroup == "App") null else "App" }
                    )
                }
            }

            if (showAppearance && groupOpen("App")) {
                item(key = "appearance_section") {
                    AppearanceSectionCard(
                        currentTheme = prefs.themeMode,
                        currentLanguage = prefs.appLanguage,
                        onSelectTheme = viewModel::setThemeMode,
                        onSelectLanguage = viewModel::setAppLanguage
                    )
                }
            }

            if (showAbout && groupOpen("App")) {
                item(key = "about_section") {
                    AboutSectionCard()
                }
            }
        }
    }

    when (activeDialog) {
        ActiveSettingsDialog.AGENT -> AgentSettingsDialog(
            prefs = prefs,
            onDismiss = { activeDialog = null },
            onSave = { mode, effort, ctx ->
                viewModel.setDefaultAgentMode(mode)
                viewModel.setReasoningEffort(effort)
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Clear session history?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("Deletes all AI coding sessions and chat messages. Your API keys, providers, and project folders remain intact.") },
            dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearSessionHistory()
                        activeDialog = null
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Clear all") }
            }
        )
        ActiveSettingsDialog.PRIVACY -> AlertDialog(
            onDismissRequest = { activeDialog = null },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Privacy & security", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text("ATON CODE requires no account and routes zero traffic through an application-owned AI proxy. API keys are encrypted locally using Android Keystore AES-256-GCM. When you send a prompt, your device communicates directly with your selected AI provider, which receives the prompt and any project context or files you approve.")
            },
            confirmButton = {
                Button(
                    onClick = { activeDialog = null },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Close") }
            }
        )
        ActiveSettingsDialog.LICENSES -> AlertDialog(
            onDismissRequest = { activeDialog = null },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Open-source licenses", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text("Built with Kotlin, Jetpack Compose, Material Design 3, AndroidX Room, DataStore, Navigation Compose, OkHttp, and Kotlinx Serialization under Apache 2.0.")
            },
            confirmButton = {
                Button(
                    onClick = { activeDialog = null },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Close") }
            }
        )
        null -> Unit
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Remove ${pendingDelete.name}?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text("Removes its saved API keys and disconnects this provider from your active list.")
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmProvider = null }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteOrDisconnectProvider(pendingDelete.id)
                        deleteConfirmProvider = null
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Remove")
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Export with keys?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text("This file will contain your API keys in plain text. Keep it private.")
            },
            dismissButton = {
                TextButton(onClick = { showExportWithKeysConfirm = false }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExportWithKeysConfirm = false
                        exportProvidersWithKeysLauncher.launch("aton-providers-backup-with-keys.json")
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("export_with_keys_confirm_btn")
                ) {
                    Text("Export")
                }
            }
        )
    }

    if (showPasteBackupDialog) {
        var pastedJson by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteBackupDialog = false },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Paste providers JSON", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = pastedJson,
                    onValueChange = { pastedJson = it },
                    label = { Text("Backup JSON") },
                    placeholder = { Text("{\"format\":\"clozed-providers\", ...}") },
                    minLines = 5,
                    maxLines = 10,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.small,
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
                Button(
                    onClick = {
                        val content = pastedJson.trim()
                        showPasteBackupDialog = false
                        if (content.isNotEmpty()) {
                            viewModel.importProvidersBackupJson(content)
                        }
                    },
                    enabled = pastedJson.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("settings_paste_json_confirm_btn")
                ) {
                    Text("Import")
                }
            }
        )
    }
}

@Composable
private fun SettingsGroupHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
            .testTag("settings_group_${title.lowercase()}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = if (expanded) 180f else 0f }
            )
        }
    }
}

@Composable
private fun SettingsStatusStripTile(
    title: String,
    subtitle: String,
    subtitleColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .heightIn(min = 62.dp),
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
