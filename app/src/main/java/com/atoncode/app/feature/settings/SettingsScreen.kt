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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.background.VoiceCompletionHelper
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.mcp.McpTransportType
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.SettingsIconDot
import com.atoncode.app.core.ui.components.SettingsItemRow
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ProviderPreset
import com.atoncode.app.feature.providers.ChooseFallbackModelBottomSheet
import com.atoncode.app.feature.providers.ChooseProviderBottomSheet
import com.atoncode.app.feature.providers.ConnectedProviderCard
import com.atoncode.app.feature.providers.CustomProviderDialog
import com.atoncode.app.feature.providers.FallbackModelChoice
import com.atoncode.app.feature.providers.ProviderKeysDialog
import com.atoncode.app.feature.settings.registry.SettingEntry
import com.atoncode.app.feature.settings.registry.SettingsDestination
import com.atoncode.app.feature.settings.registry.SettingsDialogTarget
import com.atoncode.app.feature.settings.registry.SettingsNoResults
import com.atoncode.app.feature.settings.registry.SettingsRegistry
import com.atoncode.app.feature.settings.registry.SettingsResultRow
import com.atoncode.app.feature.settings.registry.SettingsResultsHeader
import com.atoncode.app.feature.settings.registry.SettingsSearchField
import com.atoncode.app.feature.settings.registry.SettingsSubPage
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
    onOpenWorkspace: () -> Unit = {},
    onOpenApp: () -> Unit = {},
    onBack: () -> Unit = {},
    onOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themeTokens = LocalAtonTokens.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var searchQuery by remember { mutableStateOf("") }
    var activeDialog by remember { mutableStateOf<ActiveSettingsDialog?>(null) }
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
    // A search term replaces the groups with a flat list of registry results,
    // so collapsed groups can never hide a match.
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

    // Search is registry-driven (SettingsRegistry): a result is a fixed entry
    // with a real destination — never a provider/skill/MCP/command name. Those
    // dynamic names are user data, so they are deliberately not indexed.
    val searchResults: List<SettingEntry> = remember(trimmedQuery) {
        if (trimmedQuery.isEmpty()) emptyList() else SettingsRegistry.search(trimmedQuery)
    }

    // Resolve a search result to an action. Every branch opens something real:
    // a dialog hosted here, one of the two sub-screens, or this screen's own
    // group scrolled to `focusKey`.
    fun openResult(entry: SettingEntry) {
        when (val destination = entry.destination) {
            is SettingsDestination.Dialog -> {
                activeDialog = when (destination.dialog) {
                    SettingsDialogTarget.AGENT -> ActiveSettingsDialog.AGENT
                    SettingsDialogTarget.WEB_SEARCH -> ActiveSettingsDialog.WEB_SEARCH
                    SettingsDialogTarget.MCP -> ActiveSettingsDialog.MCP
                    SettingsDialogTarget.PERMISSIONS -> ActiveSettingsDialog.PERMISSIONS
                    SettingsDialogTarget.BACKGROUND_TASKS -> ActiveSettingsDialog.BACKGROUND_TASKS
                    SettingsDialogTarget.CLEAR_HISTORY -> ActiveSettingsDialog.CLEAR_HISTORY
                    SettingsDialogTarget.PRIVACY -> ActiveSettingsDialog.PRIVACY
                    SettingsDialogTarget.LICENSES -> ActiveSettingsDialog.LICENSES
                }
                searchQuery = ""
            }
            is SettingsDestination.SubPage -> when (destination.page) {
                SettingsSubPage.APP -> {
                    searchQuery = ""
                    onOpenApp()
                }
                SettingsSubPage.WORKSPACE -> {
                    searchQuery = ""
                    onOpenWorkspace()
                }
                SettingsSubPage.AI -> {
                    searchQuery = ""
                    expandedGroup = "AI"
                    pendingScrollSection = entry.focusKey
                }
                SettingsSubPage.AGENT -> {
                    searchQuery = ""
                    expandedGroup = "Agent"
                    pendingScrollSection = entry.focusKey
                }
            }
            is SettingsDestination.External -> Unit
        }
    }

    // A group's rows are only laid out when it is open; search replaces the
    // group list entirely with flat results, so collapsed groups cannot hide a
    // match.
    fun groupOpen(name: String): Boolean = expandedGroup == name

    // Keyed by the exact strings the registry puts in SettingEntry.focusKey
    // (which are also the LazyColumn item keys), so a search hit scrolls to its
    // own card instead of nowhere. SettingsDestinationRealityTest guards that.
    val sectionIndices = remember(trimmedQuery, expandedGroup) {
        val map = mutableMapOf<String, Int>()
        var idx = 0
        idx++ // search bar
        // The group list is only laid out while browsing; while searching the
        // flat result list replaces it, so its indices stay empty.
        if (trimmedQuery.isEmpty()) {
            idx++ // status strip
            idx++ // AI header
            if (groupOpen("AI")) {
                map["providers_section"] = idx; idx++
                map["auto_switch_section"] = idx; idx++
                map["reasoning_section"] = idx; idx++
                map["skills_section"] = idx; idx++
            }
            idx++ // Agent header
            if (groupOpen("Agent")) {
                map["auto_approve_section"] = idx; idx++
                map["permission_rules_section"] = idx; idx++
                map["mcp_section"] = idx; idx++
                map["custom_commands_section"] = idx; idx++
                map["background_work_section"] = idx; idx++
                map["commands_exec_section"] = idx; idx++
            }
            idx++ // Workspace header
            if (groupOpen("Workspace")) {
                // One link row for the whole Workspace group (S2-10 step 3):
                // all four cards live in SettingsWorkspaceScreen.
                map["workspace_link_section"] = idx
                map["storage_section"] = idx
                map["editor_files_section"] = idx
                map["github_section"] = idx
                map["connection_section"] = idx
                idx++
            }
            idx++ // App header
            if (groupOpen("App")) {
                // One link row for the whole App group (S2-10 step 4).
                map["app_link_section"] = idx
                map["appearance_section"] = idx
                map["about_section"] = idx
                idx++
            }
        }
        map
    }

    // Open the owning group, then scroll to the requested card once it is laid
    // out (used by the status strip tiles and search results).
    LaunchedEffect(pendingScrollSection, expandedGroup, trimmedQuery) {
        if (trimmedQuery.isNotEmpty()) return@LaunchedEffect
        val target = pendingScrollSection ?: return@LaunchedEffect
        sectionIndices[target]?.let { index ->
            listState.animateScrollToItem(index)
            pendingScrollSection = null
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = LocalAtonTokens.current.surface.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = LocalAtonTokens.current.surface.background,
                    scrolledContainerColor = LocalAtonTokens.current.surface.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onOpenDrawer ?: onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = if (onOpenDrawer != null) {
                                Icons.Rounded.Menu
                            } else {
                                Icons.AutoMirrored.Rounded.ArrowBack
                            },
                            contentDescription = if (onOpenDrawer != null) {
                                "Open navigation drawer"
                            } else {
                                "Back"
                            }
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
            item(key = "settings_search") {
                SettingsSearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it }
                )
            }

            // Registry-driven search: flat, ranked results replace the groups.
            if (trimmedQuery.isNotEmpty()) {
                if (searchResults.isEmpty()) {
                    item(key = "settings_empty_search") {
                        SettingsNoResults(query = trimmedQuery)
                    }
                } else {
                    item(key = "settings_results_header") {
                        SettingsResultsHeader(
                            text = if (searchResults.size == 1) {
                                "1 setting"
                            } else {
                                "${searchResults.size} settings"
                            }
                        )
                    }
                    searchResults.forEach { entry ->
                        item(key = "result_${entry.id}") {
                            SettingsResultRow(
                                entry = entry,
                                onClick = { openResult(entry) }
                            )
                        }
                    }
                }
            }

            // 3-tile quick status strip
            if (trimmedQuery.isEmpty()) {
                item(key = "settings_status_strip") {
                    val githubAccount = uiState.gitHubActiveAccount
                    val githubSubtitle = githubAccount?.let { "@${it.login}" } ?: "not connected"

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SettingsStatusStripTile(
                            title = connectedProviders.size.toString(),
                            subtitle = if (connectedProviders.size == 1) "provider" else "providers",
                            subtitleColor = LocalAtonTokens.current.text.secondary,
                            onClick = {
                                expandedGroup = "AI"
                                pendingScrollSection = "providers_section"
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_strip_providers")
                        )
                        SettingsStatusStripTile(
                            title = "GitHub",
                            subtitle = githubSubtitle,
                            subtitleColor = if (githubAccount != null) {
                                LocalAtonTokens.current.accent.accentText
                            } else {
                                LocalAtonTokens.current.text.secondary
                            },
                            onClick = {
                                expandedGroup = "Workspace"
                                pendingScrollSection = "github_section"
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_strip_github")
                        )
                    }
                }
            }

            // The group list is the browsing view; search shows flat results.
            if (trimmedQuery.isEmpty()) {
            // GROUP 1: AI
            item(key = "section_ai") {
                SettingsGroupHeader(
                    title = "AI",
                    expanded = groupOpen("AI"),
                    onToggle = { expandedGroup = if (expandedGroup == "AI") null else "AI" }
                )
            }

            if (groupOpen("AI")) {
                item(key = "providers_section") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = LocalAtonTokens.current.surface.surface
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Design pack: coloured 12 dp dot instead of a big tile.
                                SettingsIconDot(
                                    tint = AtonTileTint.BLUE,
                                    modifier = Modifier.padding(top = 5.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Providers & API keys",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = LocalAtonTokens.current.text.primary
                                    )
                                    Text(
                                        text = "Add several providers at once. Enable the one you want to work with — other keys stay saved.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LocalAtonTokens.current.text.secondary
                                    )
                                }
                            }

                            if (connectedProviders.isEmpty()) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_no_providers_card"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = LocalAtonTokens.current.surface.surface
                                ) {
                                    Text(
                                        text = "No provider connected yet. Add one below.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LocalAtonTokens.current.text.secondary,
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
                                        containerColor = LocalAtonTokens.current.accent.primaryContainer,
                                        contentColor = LocalAtonTokens.current.accent.onPrimaryContainer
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
                                        containerColor = LocalAtonTokens.current.surface.surfaceHigh,
                                        contentColor = LocalAtonTokens.current.text.primary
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

                            HorizontalDivider(color = themeTokens.line.border.copy(alpha = 0.6f))

                            Text(
                                text = "Back up your providers and keys to a file, or share them so others can import them.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalAtonTokens.current.text.secondary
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
                                        containerColor = LocalAtonTokens.current.surface.surfaceHigh,
                                        contentColor = LocalAtonTokens.current.text.primary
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
                                        containerColor = LocalAtonTokens.current.surface.surfaceHigh,
                                        contentColor = LocalAtonTokens.current.text.primary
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
                                        containerColor = LocalAtonTokens.current.surface.surfaceHigh,
                                        contentColor = LocalAtonTokens.current.text.primary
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
                                            tint = LocalAtonTokens.current.text.secondary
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
                                    containerColor = LocalAtonTokens.current.surface.surfaceHigh,
                                    contentColor = LocalAtonTokens.current.text.primary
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
                                        color = LocalAtonTokens.current.text.secondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (groupOpen("AI")) {
                item(key = "auto_switch_section") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = LocalAtonTokens.current.surface.surface
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SettingsIconDot(tint = AtonTileTint.PURPLE)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Auto-switch",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = LocalAtonTokens.current.text.primary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Tries all keys of the active model first, then falls back down the list when a limit is hit.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LocalAtonTokens.current.text.secondary
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = prefs.autoKeyFallback,
                                    onCheckedChange = viewModel::setAutoKeyFallback,
                                    modifier = Modifier.testTag("settings_auto_fallback_switch")
                                )
                            }

                            HorizontalDivider(color = themeTokens.line.border.copy(alpha = 0.6f))

                            Text(
                                text = "Fallback order",
                                style = MaterialTheme.typography.titleSmall,
                                color = LocalAtonTokens.current.text.primary
                            )

                            if (prefs.fallbackOrder.isEmpty()) {
                                Text(
                                    text = "No fallback yet. Add a provider + model below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LocalAtonTokens.current.text.secondary
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    prefs.fallbackOrder.forEachIndexed { index, target ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = LocalAtonTokens.current.surface.surface,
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
                                                        color = LocalAtonTokens.current.text.primary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = target.modelId,
                                                        style = AtonMonoTypography.small,
                                                        color = LocalAtonTokens.current.text.secondary,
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
                                                        tint = if (index > 0) LocalAtonTokens.current.text.secondary else themeTokens.text.muted.copy(alpha = 0.4f)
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
                                                        tint = if (index < prefs.fallbackOrder.lastIndex) LocalAtonTokens.current.text.secondary else themeTokens.text.muted.copy(alpha = 0.4f)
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
                                                        tint = LocalAtonTokens.current.status.danger.copy(alpha = 0.88f),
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
                                        containerColor = LocalAtonTokens.current.accent.primaryContainer,
                                        contentColor = LocalAtonTokens.current.accent.onPrimaryContainer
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
                                color = LocalAtonTokens.current.text.secondary
                            )
                        }
                    }
                }
            }

            if (groupOpen("AI")) {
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

            if (groupOpen("AI")) {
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
            item(key = "section_agent") {
                SettingsGroupHeader(
                    title = "Agent",
                    expanded = groupOpen("Agent"),
                    onToggle = { expandedGroup = if (expandedGroup == "Agent") null else "Agent" }
                )
            }

            if (groupOpen("Agent")) {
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

            if (groupOpen("Agent")) {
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

            if (groupOpen("Agent")) {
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

            if (groupOpen("Agent")) {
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

            if (groupOpen("Agent")) {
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

            if (groupOpen("Agent")) {
                item(key = "commands_exec_section") {
                    CommandsExecutionSectionCard(
                        autoApproveCommands = prefs.autoApproveCommands,
                        commandTimeoutSeconds = prefs.commandTimeoutSeconds,
                        shellToolEnabled = prefs.shellToolEnabled,
                        onToggleAutoApprove = viewModel::setAutoApproveCommands,
                        onToggleShellToolEnabled = viewModel::setShellToolEnabled,
                        onSelectTimeoutSeconds = viewModel::setCommandTimeoutSeconds
                    )
                }
            }

            // GROUP 3: WORKSPACE
            item(key = "section_workspace") {
                SettingsGroupHeader(
                    title = "Workspace",
                    expanded = groupOpen("Workspace"),
                    onToggle = { expandedGroup = if (expandedGroup == "Workspace") null else "Workspace" }
                )
            }

            // GROUP 3: WORKSPACE — four cards moved to SettingsWorkspaceScreen
            // (S2-10 step 3). One row here, like the terminal group.
            if (groupOpen("Workspace")) {
                item(key = "workspace_link_section") {
                    val githubLogin = uiState.gitHubActiveAccount?.login
                    val subtitle = if (githubLogin != null) {
                        "@$githubLogin"
                    } else {
                        uiState.storageStatus.workspaceRootPath.ifBlank { "storage, editor, GitHub" }
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_workspace_row"),
                        shape = RoundedCornerShape(16.dp),
                        color = LocalAtonTokens.current.surface.surface
                    ) {
                        SettingsItemRow(
                            title = "Workspace",
                            subtitle = subtitle,
                            icon = Icons.Rounded.Folder,
                            tileTint = AtonTileTint.BLUE,
                            leadingDot = true,
                            showDivider = false,
                            onClick = onOpenWorkspace,
                            testTag = "settings_open_workspace"
                        )
                    }
                }
            }

            // GROUP 4: APP
            item(key = "section_app") {
                SettingsGroupHeader(
                    title = "App",
                    expanded = groupOpen("App"),
                    onToggle = { expandedGroup = if (expandedGroup == "App") null else "App" }
                )
            }

            if (groupOpen("App")) {
                item(key = "app_link_section") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_app_row"),
                        shape = RoundedCornerShape(16.dp),
                        color = LocalAtonTokens.current.surface.surface
                    ) {
                        SettingsItemRow(
                            title = "App",
                            subtitle = "theme, language, version",
                            icon = Icons.Rounded.Settings,
                            tileTint = AtonTileTint.AMBER,
                            leadingDot = true,
                            showDivider = false,
                            onClick = onOpenApp,
                            testTag = "settings_open_app"
                        )
                    }
                }
            }
            } // end of browse view (trimmedQuery.isEmpty())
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
        ActiveSettingsDialog.CLEAR_HISTORY -> ClearHistoryConfirmDialog(
            onConfirm = {
                viewModel.clearSessionHistory()
                activeDialog = null
            },
            onDismiss = { activeDialog = null }
        )
        ActiveSettingsDialog.PRIVACY -> PrivacyDialog(onDismiss = { activeDialog = null })
        ActiveSettingsDialog.LICENSES -> LicensesDialog(onDismiss = { activeDialog = null })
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
        DeleteProviderConfirmDialog(
            providerName = pendingDelete.name,
            onConfirm = {
                viewModel.deleteOrDisconnectProvider(pendingDelete.id)
                deleteConfirmProvider = null
            },
            onDismiss = { deleteConfirmProvider = null }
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
        ExportWithKeysConfirmDialog(
            onConfirm = {
                showExportWithKeysConfirm = false
                exportProvidersWithKeysLauncher.launch("aton-providers-backup-with-keys.json")
            },
            onDismiss = { showExportWithKeysConfirm = false }
        )
    }

    if (showPasteBackupDialog) {
        PasteBackupJsonDialog(
            onImport = { content ->
                showPasteBackupDialog = false
                if (content.isNotEmpty()) {
                    viewModel.importProvidersBackupJson(content)
                }
            },
            onDismiss = { showPasteBackupDialog = false }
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
            // Design pack: 24 dp section spacing (12 dp list gap + 12 dp here).
            .padding(top = 12.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
            .testTag("settings_group_${title.lowercase()}"),
        shape = RoundedCornerShape(14.dp),
        color = LocalAtonTokens.current.surface.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = LocalAtonTokens.current.text.primary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = LocalAtonTokens.current.text.secondary,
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
        color = LocalAtonTokens.current.surface.surface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = LocalAtonTokens.current.text.primary,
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
