package com.atoncode.app.feature.chat

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.atoncode.app.core.termux.TermuxAccessLevel
import com.atoncode.app.core.termux.TermuxStatus
import com.atoncode.app.core.ui.components.TermuxAccessChangeApprovalCard
import com.atoncode.app.core.ui.components.TermuxGuidedSetupCard
import com.atoncode.app.core.ui.components.TermuxInteractiveCommandCard
import com.atoncode.app.core.ui.components.TermuxUpdateCard
import com.atoncode.app.data.repository.TermuxChatEvent
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.database.FileChangeEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.ui.components.AtonLogoBadge
import com.atoncode.app.core.ui.components.AtonLogoMark
import com.atoncode.app.core.ui.components.ToolExecutionCard
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionDecision
import kotlinx.coroutines.launch
import java.util.Locale

private val EmptyStateSuggestions = listOf(
    "Explain this project",
    "Find and fix bugs",
    "Write tests for this code",
    "/init"
)

private fun formatTokenCount(tokens: Int): String {
    return if (tokens >= 1000) {
        String.format(Locale.US, "%.1fK", tokens / 1000.0)
    } else {
        tokens.toString()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    viewModel: SessionDetailViewModel,
    onBack: () -> Unit,
    onOpenSession: (String) -> Unit = {},
    onOpenProviders: () -> Unit,
    onOpenModels: (String) -> Unit,
    onOpenSettings: () -> Unit = onOpenProviders,
    onOpenInTermux: (command: String, workingDirectory: String?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val enabledProviders by viewModel.enabledProviders.collectAsStateWithLifecycle()
    val allModels by viewModel.allModels.collectAsStateWithLifecycle()
    val modelSearchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedProviderId by viewModel.selectedProviderId.collectAsStateWithLifecycle()
    val selectedModelId by viewModel.selectedModelId.collectAsStateWithLifecycle()
    val isRefreshingModels by viewModel.isRefreshingModels.collectAsStateWithLifecycle()
    val session = uiState.session
    val context = LocalContext.current
    val atonColors = LocalAtonColors.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var showModelPicker by remember { mutableStateOf(false) }
    var showAdvancedModelDialog by remember { mutableStateOf(false) }
    var showTermuxAccessMenu by remember { mutableStateOf(false) }
    var showContextDialog by remember { mutableStateOf(false) }
    var showTaskHistory by remember { mutableStateOf(false) }
    var showPermissionModePicker by remember { mutableStateOf(false) }
    var showCopyFromProjectDialog by remember { mutableStateOf(false) }
    var showSettingsMenu by remember { mutableStateOf(false) }
    var showAutoApproveMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var promptedNotifPermission by remember { mutableStateOf(false) }
    var taskHeaderExpanded by rememberSaveable(session?.id) { mutableStateOf(true) }
    var hasAutoCollapsedHeader by rememberSaveable(session?.id) { mutableStateOf(false) }

    LaunchedEffect(showModelPicker) {
        if (showModelPicker) {
            viewModel.updateModelSearchQuery("")
            viewModel.refreshModelsForEnabledProviders()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            viewModel.postFeedback("Notification permission denied; agent tasks still run while active in foreground.")
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachImageFromUri(context, uri)
        }
    }

    LaunchedEffect(uiState.snackbarEvent) {
        val msg = uiState.snackbarEvent ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    val currentMode = runCatching {
        AgentMode.valueOf(session?.agentMode ?: AgentMode.BUILD.name)
    }.getOrDefault(AgentMode.BUILD)

    val activeProvider = uiState.providers.firstOrNull { it.id == session?.providerId }
    val providerName = activeProvider?.name ?: (session?.providerId ?: "Provider")

    // Track whether user is near the bottom
    val isNearBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems == 0) true
            else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= totalItems - 2
            }
        }
    }

    val hasCompletedAssistant = remember(uiState.messages) {
        uiState.messages.any {
            it.role == "assistant" &&
                !it.isError &&
                it.status == MessageStatus.COMPLETED &&
                it.content.isNotBlank()
        }
    }
    LaunchedEffect(hasCompletedAssistant) {
        if (hasCompletedAssistant && !hasAutoCollapsedHeader) {
            taskHeaderExpanded = false
            hasAutoCollapsedHeader = true
        }
    }

    val totalRenderableCount = uiState.messages.size + uiState.toolExecutions.size
    LaunchedEffect(
        uiState.messages.size,
        uiState.streamingText.length,
        uiState.agentState.pendingApproval?.approvalId,
        uiState.activeTermuxEvent?.eventId,
        uiState.pendingAccessLevelRequest
    ) {
        if ((totalRenderableCount > 0 || uiState.agentState.pendingApproval != null ||
                uiState.activeTermuxEvent != null || uiState.pendingAccessLevelRequest != null) &&
            (isNearBottom || uiState.agentState.pendingApproval != null ||
                uiState.activeTermuxEvent != null || uiState.pendingAccessLevelRequest != null)
        ) {
            val lastIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            if (uiState.isStreaming) {
                listState.scrollToItem(lastIdx)
            } else {
                listState.animateScrollToItem(lastIdx)
            }
        }
    }

    val lastAssistantId = remember(uiState.messages) {
        uiState.messages.lastOrNull { it.role == "assistant" }?.id
    }

    val enabledAutoApproveOptions = remember(uiState.permissionRules) {
        val globalAllowCategories = uiState.permissionRules
            .filter { it.scope.equals("GLOBAL", ignoreCase = true) && it.decision == PermissionDecision.ALWAYS_ALLOW.name }
            .map { it.category }
            .toSet()
        AutoApproveOption.entries.filter { opt ->
            opt.categories.all { cat -> cat.name in globalAllowCategories }
        }.toSet()
    }

    val modelPillLabel = remember(session?.providerId, session?.modelId) {
        val model = session?.modelId.orEmpty().trim()
        val provider = session?.providerId.orEmpty().trim()
        when {
            model.isBlank() -> "choose model"
            provider.isNotBlank() && !model.contains('/') -> "$provider/$model"
            else -> model
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("session_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(
                            text = session?.title ?: "Session",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            // Model dropdown pill (Screenshots 6, 44, 45, 47, 48, 56)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, atonColors.subtleBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showModelPicker = true }
                                    .testTag("model_selector_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = modelPillLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // Plan | Act 2-segment switch
                            PlanActSegmentedSwitch(
                                currentMode = currentMode,
                                enabled = !uiState.isStreaming,
                                onSelectMode = viewModel::setAgentMode
                            )

                            // Compact Termux access chip
                            Box {
                                val termuxChipLabel = when {
                                    !uiState.termuxAgentEnabled -> "Termux: Off"
                                    uiState.termuxStatus?.status == TermuxStatus.READY || uiState.termuxConnected ->
                                        "Termux: ${uiState.termuxAccessLevel.shortChip}"
                                    else -> "Termux: Setup"
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (!uiState.termuxAgentEnabled) MaterialTheme.colorScheme.surfaceVariant
                                    else if (uiState.termuxStatus?.status == TermuxStatus.READY || uiState.termuxConnected)
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    border = BorderStroke(1.dp, atonColors.subtleBorder),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showTermuxAccessMenu = true }
                                        .testTag("termux_access_pill")
                                ) {
                                    Text(
                                        text = termuxChipLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showTermuxAccessMenu,
                                    onDismissRequest = { showTermuxAccessMenu = false }
                                ) {
                                    TermuxAccessLevel.entries.forEach { level ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (level == uiState.termuxAccessLevel) "${level.label} ✓" else level.label
                                                )
                                            },
                                            onClick = {
                                                showTermuxAccessMenu = false
                                                viewModel.setTermuxAccessLevel(level)
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Connect / Check Termux") },
                                        leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null) },
                                        onClick = {
                                            showTermuxAccessMenu = false
                                            viewModel.recheckTermux(probe = true, showGuidedCard = true)
                                        }
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.startNewTaskSession(onOpenSession) },
                        enabled = !uiState.isStreaming,
                        modifier = Modifier.testTag("new_task_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddComment,
                            contentDescription = "New task",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showAutoApproveMenu = true },
                            modifier = Modifier.testTag("top_auto_approve_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Auto-approve options",
                                tint = if (enabledAutoApproveOptions.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AutoApproveDropdownMenu(
                            expanded = showAutoApproveMenu,
                            enabledOptions = enabledAutoApproveOptions,
                            onToggleOption = viewModel::toggleAutoApprove,
                            onDismiss = { showAutoApproveMenu = false }
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showSettingsMenu = true },
                            modifier = Modifier.testTag("session_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Session settings",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        DropdownMenu(
                            expanded = showSettingsMenu,
                            onDismissRequest = { showSettingsMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("New task") },
                                leadingIcon = { Icon(Icons.Rounded.AddComment, contentDescription = null) },
                                enabled = !uiState.isStreaming,
                                onClick = {
                                    showSettingsMenu = false
                                    viewModel.startNewTaskSession(onOpenSession)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Conversation Context") },
                                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                onClick = {
                                    showSettingsMenu = false
                                    showContextDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Permission Mode") },
                                leadingIcon = { Icon(Icons.Rounded.Security, contentDescription = null) },
                                onClick = {
                                    showSettingsMenu = false
                                    showPermissionModePicker = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Task History") },
                                leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                onClick = {
                                    showSettingsMenu = false
                                    showTaskHistory = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Providers & Models") },
                                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                onClick = {
                                    showSettingsMenu = false
                                    onOpenProviders()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Termux Connection") },
                                leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null) },
                                onClick = {
                                    showSettingsMenu = false
                                    viewModel.recheckTermux(probe = true, showGuidedCard = true)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Copy from another project…") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                onClick = {
                                    showSettingsMenu = false
                                    showCopyFromProjectDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Rename Session") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    showSettingsMenu = false
                                    showRenameDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete Session", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    showSettingsMenu = false
                                    showDeleteDialog = true
                                }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            ChatComposer(
                inputText = inputText,
                onInputChange = { inputText = it },
                isStreaming = uiState.isStreaming,
                pendingAttachments = uiState.pendingAttachments,
                imageSupport = uiState.imageSupport,
                attachmentWarning = uiState.attachmentWarning,
                fallbackNotice = uiState.fallbackNotice,
                commands = uiState.commands,
                projectFiles = uiState.projectFiles,
                onPickImage = {
                    if (uiState.imageSupport.isSupported) {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    } else {
                        viewModel.showUnsupportedImageNotice()
                    }
                },
                onOpenCopyFromProject = { showCopyFromProjectDialog = true },
                onRemoveAttachment = viewModel::removeAttachment,
                onDismissAttachmentWarning = viewModel::dismissAttachmentWarning,
                onDismissFallbackNotice = viewModel::dismissFallbackNotice,
                onSend = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !promptedNotifPermission &&
                        uiState.backgroundWorkEnabled &&
                        uiState.backgroundNotificationsEnabled &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        promptedNotifPermission = true
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    viewModel.sendPrompt(inputText)
                    inputText = ""
                },
                onStop = viewModel::stopStreaming
            )
        }
    ) { innerPadding ->
        val activeChangesCount = remember(uiState.fileChanges) {
            uiState.fileChanges.count { !it.isUndone }
        }
        val latestPlanTask = remember(uiState.agentState.latestPlanTask, uiState.agentTasks) {
            uiState.agentState.latestPlanTask ?: uiState.agentTasks.firstOrNull()
                ?.takeIf { it.status == com.atoncode.app.core.database.AgentTaskStatus.PLAN_READY && currentMode == AgentMode.PLAN }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Collapsible Cline-style Task Header with tokens, context bar, and optional cost
            if (uiState.messages.isNotEmpty()) {
                val firstUserPrompt = remember(uiState.messages) {
                    uiState.messages.firstOrNull { it.role == "user" }?.content.orEmpty()
                }
                TaskHeaderCard(
                    prompt = firstUserPrompt.ifBlank { session?.title ?: "Active task" },
                    inputTokens = uiState.liveUsage?.inputTokens ?: session?.lastInputTokens ?: 0,
                    outputTokens = uiState.liveUsage?.outputTokens ?: session?.lastOutputTokens ?: 0,
                    totalTokens = session?.totalTokensUsed ?: 0,
                    contextWindow = uiState.knownContextWindow,
                    costUsd = uiState.liveUsage?.costUsd,
                    expanded = taskHeaderExpanded,
                    onToggleExpanded = { taskHeaderExpanded = !taskHeaderExpanded },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            // Execution panel for plan approval / diffs
            if (uiState.agentState.isRunning || latestPlanTask != null || activeChangesCount > 0) {
                AgentExecutionPanel(
                    agentState = uiState.agentState,
                    permissionMode = uiState.permissionMode,
                    activeChangesCount = activeChangesCount,
                    tasksCount = uiState.agentTasks.size,
                    latestPlanTask = latestPlanTask,
                    onStopAgent = viewModel::stopStreaming,
                    onUndoLast = viewModel::undoLastFileChange,
                    onOpenTaskHistory = { showTaskHistory = true },
                    onOpenPermissionModePicker = { showPermissionModePicker = true },
                    onApprovePlanAndBuild = viewModel::approvePlanAndExecute,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (uiState.messages.isEmpty() && !uiState.isStreaming) {
                    // Empty State matching Screenshots 6, 44, 45, 47
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        item {
                            Spacer(modifier = Modifier.height(18.dp))
                            AtonLogoBadge(size = 96.dp)
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = "What do you want to build today?",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Type below or pick a suggestion",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                        }

                        items(EmptyStateSuggestions) { suggestion ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (suggestion == "/init") {
                                            inputText = "/init "
                                        } else {
                                            viewModel.sendPrompt(suggestion)
                                        }
                                    }
                                    .testTag("suggested_prompt_${suggestion.lowercase().replace(" ", "_").removePrefix("/")}"),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, atonColors.subtleBorder)
                            ) {
                                Text(
                                    text = suggestion,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                                )
                            }
                        }
                    }
                } else {
                    val messageIds = remember(uiState.messages) { uiState.messages.map { it.id }.toSet() }
                    val toolsByMessageId = remember(uiState.toolExecutions) {
                        uiState.toolExecutions.groupBy { it.messageId }
                    }
                    val orphanedTools = remember(uiState.toolExecutions, messageIds) {
                        uiState.toolExecutions.filter { it.messageId !in messageIds }
                    }
                    val activeChangesAsc = remember(uiState.fileChanges) {
                        uiState.fileChanges.filter { !it.isUndone }.sortedBy { it.createdAt }
                    }
                    val checkpointByAnchorMessageId = remember(activeChangesAsc, uiState.toolExecutions, uiState.messages) {
                        buildCheckpointMap(
                            messages = uiState.messages,
                            toolExecutions = uiState.toolExecutions,
                            activeChangesAsc = activeChangesAsc
                        )
                    }
                    val trailingCheckpoint = remember(checkpointByAnchorMessageId, activeChangesAsc) {
                        val anchoredTaskIds = checkpointByAnchorMessageId.values.map { it.taskId }.toSet()
                        val unanchored = activeChangesAsc.filter { it.taskId !in anchoredTaskIds }
                        if (unanchored.isEmpty()) null else {
                            val firstChangeAt = unanchored.first().createdAt
                            val taskId = unanchored.last().taskId ?: "task_${unanchored.last().id}"
                            val allLaterChangesDesc = activeChangesAsc
                                .filter { it.createdAt >= firstChangeAt }
                                .sortedByDescending { it.createdAt }
                                .map { it.id }
                            CheckpointGroup(
                                taskId = taskId,
                                changedFileNames = unanchored.map { it.filePath }.distinct(),
                                restoreChangeIdsDesc = allLaterChangesDesc,
                                clearAfterTimestamp = firstChangeAt - 1L
                            )
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        uiState.activeContextNotice?.let { ctxNote ->
                            item(key = "context_window_notice") {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = ctxNote,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        items(uiState.messages, key = { it.id }) { msg ->
                            val msgProvider = uiState.providers.firstOrNull { it.id == msg.providerId }
                            val msgProviderName = msgProvider?.name
                            val isLiveRow = uiState.isStreaming && msg.id == uiState.streamingMessageId
                            val canContinueMsg = !uiState.isStreaming &&
                                msg.role == "assistant" &&
                                (msg.status == MessageStatus.ERROR || msg.status == MessageStatus.STOPPED) &&
                                msg.content.isNotBlank() &&
                                !(msg.isError && msg.content == msg.errorMessage) &&
                                !(msg.status == MessageStatus.STOPPED && msg.content == "Generation stopped.")

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ChatMessageItem(
                                    message = msg,
                                    providerDisplayName = msgProviderName ?: providerName,
                                    isLatestAssistant = msg.id == lastAssistantId,
                                    isStreamingActive = uiState.isStreaming,
                                    liveStreamingText = if (isLiveRow) uiState.streamingText else msg.content,
                                    liveReasoningText = if (isLiveRow) uiState.streamingReasoning else "",
                                    streamingStartedAtMs = if (isLiveRow) uiState.streamingStartedAtMs else null,
                                    firstTokenAtMs = if (isLiveRow) uiState.firstTokenAtMs else null,
                                    streamingPrefixChars = if (isLiveRow) uiState.streamingPrefixLength else 0,
                                    providerBaseUrl = msgProvider?.baseUrl ?: activeProvider?.baseUrl,
                                    errorElapsedSeconds = uiState.failedMessageDurationsSec[msg.id],
                                    associatedTools = toolsByMessageId[msg.id].orEmpty(),
                                    associatedFileChanges = uiState.fileChanges,
                                    fallbackNotices = if (msg.id == lastAssistantId) uiState.fallbackNotices else emptyList(),
                                    onAnswerQuestion = { qId, answer -> viewModel.answerQuestion(qId, answer) },
                                    onOpenInTermux = onOpenInTermux,
                                    onRerunTermuxCommand = viewModel::rerunTermuxCommand,
                                    onCopied = { feedback -> viewModel.postFeedback(feedback) },
                                    onRetry = if (msg.isError) {
                                        { viewModel.retryMessage(msg.id) }
                                    } else null,
                                    onContinue = if (canContinueMsg) {
                                        { viewModel.continueMessage(msg.id) }
                                    } else null,
                                    onRegenerate = if (msg.id == lastAssistantId && !uiState.isStreaming) {
                                        { viewModel.regenerateLastResponse() }
                                    } else null,
                                    onDelete = { viewModel.deleteMessage(msg.id) },
                                    onOpenProviders = onOpenProviders
                                )

                                checkpointByAnchorMessageId[msg.id]?.let { checkpoint ->
                                    CheckpointBar(
                                        checkpoint = checkpoint,
                                        enabled = !uiState.isStreaming,
                                        onRestoreFiles = {
                                            viewModel.restoreCheckpoint(
                                                changeIdsDescending = checkpoint.restoreChangeIdsDesc,
                                                clearSessionAfterTimestamp = null
                                            )
                                        },
                                        onRestoreFilesAndTask = {
                                            viewModel.restoreCheckpoint(
                                                changeIdsDescending = checkpoint.restoreChangeIdsDesc,
                                                clearSessionAfterTimestamp = checkpoint.clearAfterTimestamp
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        // Thinking / working indicator with Cancel button
                        if (uiState.isStreaming &&
                            uiState.agentState.pendingApproval == null &&
                            uiState.messages.none { it.id == uiState.streamingMessageId }
                        ) {
                            item(key = "agent_working_indicator") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                        .testTag("agent_working_indicator")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                .border(
                                                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                                                    CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AtonLogoMark(size = 20.dp)
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        val currentStatus = uiState.agentState.statusText.takeIf { it.isNotBlank() } ?: "Thinking…"
                                        Column {
                                            Text(
                                                text = "Thinking…",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (currentStatus != "Thinking…") {
                                                Text(
                                                    text = currentStatus,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    TextButton(
                                        onClick = viewModel::stopStreaming,
                                        modifier = Modifier.testTag("thinking_cancel_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Cancel",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Cancel", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }

                        items(orphanedTools, key = { it.id }) { exec ->
                            val matchingChange = uiState.fileChanges.firstOrNull { ch ->
                                ch.taskId == exec.taskId &&
                                    !exec.targetPath.isNullOrBlank() &&
                                    ch.filePath == exec.targetPath
                            }
                            ToolExecutionCard(
                                execution = exec,
                                associatedFileChange = matchingChange,
                                onAnswerQuestion = { answer -> viewModel.answerQuestion(exec.id, answer) },
                                onOpenInTermux = onOpenInTermux,
                                onRerunTermuxCommand = viewModel::rerunTermuxCommand
                            )
                        }

                        trailingCheckpoint?.let { checkpoint ->
                            item(key = "trailing_checkpoint_${checkpoint.taskId}") {
                                CheckpointBar(
                                    checkpoint = checkpoint,
                                    enabled = !uiState.isStreaming,
                                    onRestoreFiles = {
                                        viewModel.restoreCheckpoint(
                                            changeIdsDescending = checkpoint.restoreChangeIdsDesc,
                                            clearSessionAfterTimestamp = null
                                        )
                                    },
                                    onRestoreFilesAndTask = {
                                        viewModel.restoreCheckpoint(
                                            changeIdsDescending = checkpoint.restoreChangeIdsDesc,
                                            clearSessionAfterTimestamp = checkpoint.clearAfterTimestamp
                                        )
                                    }
                                )
                            }
                        }

                        uiState.agentState.pendingApproval?.let { req ->
                            item(key = "inline_approval_${req.approvalId}") {
                                InlineApprovalCard(
                                    request = req,
                                    enabledAutoApproveOptions = enabledAutoApproveOptions,
                                    onToggleAutoApprove = viewModel::toggleAutoApprove,
                                    onDecision = { decision -> viewModel.resolveApproval(req.approvalId, decision) }
                                )
                            }
                        }

                        uiState.pendingAccessLevelRequest?.let { targetLevel ->
                            item(key = "termux_access_approval_${targetLevel.name}") {
                                TermuxAccessChangeApprovalCard(
                                    currentAccess = uiState.termuxAccessLevel,
                                    targetAccess = targetLevel,
                                    onApprove = { viewModel.confirmPendingAccessLevel(true) },
                                    onDeny = { viewModel.confirmPendingAccessLevel(false) }
                                )
                            }
                        }

                        uiState.activeTermuxEvent?.let { tEvent ->
                            item(key = "termux_chat_event_${tEvent.eventId}") {
                                when (tEvent) {
                                    is TermuxChatEvent.GuidedConnect -> TermuxGuidedSetupCard(
                                        status = uiState.termuxStatus ?: tEvent.status,
                                        accessLevel = uiState.termuxAccessLevel,
                                        appLanguage = uiState.appLanguage,
                                        isChecking = uiState.isCheckingTermux,
                                        isInstallingPackages = uiState.isInstallingTermuxPkgs,
                                        packageInstallMessage = uiState.termuxPackageOutput,
                                        onRecheck = { viewModel.recheckTermux(probe = true, showGuidedCard = true) },
                                        onOpenTermux = { viewModel.openTermuxFromChat() },
                                        onInstallPackages = viewModel::installDefaultTermuxPackages,
                                        onSelectAccessLevel = viewModel::setTermuxAccessLevel,
                                        onDismiss = viewModel::dismissTermuxEvent
                                    )
                                    is TermuxChatEvent.InteractiveCommand -> TermuxInteractiveCommandCard(
                                        command = tEvent.command,
                                        workDir = tEvent.workDir,
                                        appLanguage = uiState.appLanguage,
                                        onOpenInTermux = onOpenInTermux,
                                        onDismiss = viewModel::dismissTermuxEvent
                                    )
                                    is TermuxChatEvent.UpdateCheck -> TermuxUpdateCard(
                                        release = tEvent.release,
                                        termuxBridge = viewModel.termuxBridge,
                                        onDismiss = viewModel::dismissTermuxEvent
                                    )
                                }
                            }
                        }
                    }
                }

                // Scroll to bottom FAB
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isNearBottom && uiState.messages.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            scope.launch {
                                val target = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                                listState.animateScrollToItem(target)
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("scroll_to_bottom_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = "Scroll to bottom"
                        )
                    }
                }
            }
        }
    }

    // Task History Dialog
    if (showTaskHistory) {
        AgentTaskHistoryDialog(
            tasks = uiState.agentTasks,
            fileChanges = uiState.fileChanges,
            onUndoChange = viewModel::undoFileChange,
            onRollbackTask = viewModel::rollbackTask,
            onDismiss = { showTaskHistory = false }
        )
    }

    // Permission Mode Picker Dialog
    if (showPermissionModePicker) {
        PermissionModePickerDialog(
            currentMode = uiState.permissionMode,
            onSelectMode = viewModel::setPermissionMode,
            onDismiss = { showPermissionModePicker = false }
        )
    }

    // Choose Model Modal Bottom Sheet
    if (showModelPicker) {
        ChooseModelBottomSheet(
            enabledProviders = enabledProviders,
            allModels = allModels,
            searchQuery = modelSearchQuery,
            selectedProviderId = selectedProviderId,
            selectedModelId = selectedModelId,
            isRefreshingModels = isRefreshingModels,
            onSearchQueryChange = viewModel::updateModelSearchQuery,
            onSelectProviderChip = { providerId ->
                viewModel.selectProviderFromChip(providerId) {
                    showModelPicker = false
                }
            },
            onSelectModel = { entry ->
                viewModel.selectModelEntry(entry) {
                    showModelPicker = false
                }
            },
            onManageAdvanced = {
                showModelPicker = false
                showAdvancedModelDialog = true
            },
            onOpenSettings = onOpenSettings,
            onDismiss = { showModelPicker = false }
        )
    }

    // Legacy Advanced Provider, Key & Model Dialog (accessible via Manage in Choose model sheet)
    if (showAdvancedModelDialog) {
        ProviderModelPickerDialog(
            providers = enabledProviders,
            apiKeys = uiState.apiKeys,
            models = uiState.models,
            initialProviderId = session?.providerId ?: enabledProviders.firstOrNull()?.id.orEmpty(),
            initialModelId = session?.modelId.orEmpty(),
            initialPreferredKeyId = session?.preferredApiKeyId,
            onOpenModels = onOpenModels,
            onApply = { pid, mid, kid -> viewModel.setProviderAndModel(pid, mid, kid) },
            onDismiss = { showAdvancedModelDialog = false }
        )
    }

    // Context Settings Dialog
    if (showContextDialog) {
        ChatContextDialog(
            currentStrategy = uiState.contextStrategy,
            currentLimit = uiState.contextLimit,
            currentMaxOutputTokens = uiState.maxOutputTokens,
            currentTemperature = uiState.temperature,
            knownContextWindow = uiState.knownContextWindow,
            totalMessages = uiState.messages.size,
            isSummarizing = uiState.isSummarizing,
            onSetStrategy = viewModel::setContextStrategy,
            onSetLimit = viewModel::setContextLimit,
            onSetMaxOutputTokens = viewModel::setMaxOutputTokens,
            onSetTemperature = viewModel::setTemperature,
            onSummarizeOlder = viewModel::summarizeOlderContext,
            onDismiss = { showContextDialog = false }
        )
    }

    // Copy from another project Dialog (Screenshot 46)
    if (showCopyFromProjectDialog) {
        CopyFromProjectChatDialog(
            initialSourceFolder = "",
            onDismiss = { showCopyFromProjectDialog = false },
            onStart = { sourceFolder, whatToCopy ->
                showCopyFromProjectDialog = false
                viewModel.copyFromProject(sourceFolder, whatToCopy)
            }
        )
    }

    // Rename Session Dialog
    if (showRenameDialog && session != null) {
        var renameInput by remember(session.id) { mutableStateOf(session.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Session") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("Session title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameSession(renameInput)
                        showRenameDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Delete Session Dialog
    if (showDeleteDialog && session != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Session?") },
            text = { Text("This permanently deletes '${session.title}' and its message history.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSession(onDeleted = onBack)
                        showDeleteDialog = false
                    }
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PlanActSegmentedSwitch(
    currentMode: AgentMode,
    enabled: Boolean,
    onSelectMode: (AgentMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, atonColors.subtleBorder),
        modifier = modifier.testTag("plan_act_switch")
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isPlan = currentMode == AgentMode.PLAN
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isPlan) atonColors.planAccent else Color.Transparent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = enabled) { onSelectMode(AgentMode.PLAN) }
                    .testTag("mode_plan_segment")
            ) {
                Text(
                    text = "Plan",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isPlan) FontWeight.Bold else FontWeight.Medium,
                    color = if (isPlan) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (!isPlan) MaterialTheme.colorScheme.primary else Color.Transparent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = enabled) { onSelectMode(AgentMode.BUILD) }
                    .testTag("mode_act_segment")
            ) {
                Text(
                    text = "Act",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (!isPlan) FontWeight.Bold else FontWeight.Medium,
                    color = if (!isPlan) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun TaskHeaderCard(
    prompt: String,
    inputTokens: Int,
    outputTokens: Int,
    totalTokens: Int,
    contextWindow: Int?,
    costUsd: Double?,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val effectiveContextTokens = if (inputTokens + outputTokens > 0) inputTokens + outputTokens else totalTokens
    val contextFraction = if (contextWindow != null && contextWindow > 0) {
        (effectiveContextTokens.toFloat() / contextWindow.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, atonColors.subtleBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("task_header_card")
    ) {
        Column(
            modifier = Modifier
                .clickable(onClick = onToggleExpanded)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = prompt,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (expanded) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (totalTokens > 0 || effectiveContextTokens > 0) {
                        Text(
                            text = "${formatTokenCount(effectiveContextTokens.coerceAtLeast(totalTokens))} tok",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (costUsd != null && costUsd > 0.0) {
                        Text(
                            text = String.format(Locale.US, "$%.4f", costUsd),
                            style = MaterialTheme.typography.labelSmall,
                            color = atonColors.success
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse task header" else "Expand task header",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (expanded) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = buildString {
                            append("In: ${formatTokenCount(inputTokens)} · Out: ${formatTokenCount(outputTokens)}")
                            if (totalTokens > 0) append(" · Total: ${formatTokenCount(totalTokens)}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (contextWindow != null && contextWindow > 0) {
                        Text(
                            text = "${formatTokenCount(effectiveContextTokens)} / ${formatTokenCount(contextWindow)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (contextFraction != null) {
                    LinearProgressIndicator(
                        progress = { contextFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }
}

private data class CheckpointGroup(
    val taskId: String,
    val changedFileNames: List<String>,
    val restoreChangeIdsDesc: List<String>,
    val clearAfterTimestamp: Long
)

private fun buildCheckpointMap(
    messages: List<MessageEntity>,
    toolExecutions: List<com.atoncode.app.core.database.ToolExecutionEntity>,
    activeChangesAsc: List<FileChangeEntity>
): Map<String, CheckpointGroup> {
    if (activeChangesAsc.isEmpty() || messages.isEmpty()) return emptyMap()
    val byTask = activeChangesAsc.groupBy { it.taskId }
    val result = linkedMapOf<String, CheckpointGroup>()
    for ((taskId, changes) in byTask) {
        val resolvedTaskId = taskId ?: "task_${changes.last().id}"
        val taskToolMsgIds = if (taskId != null) {
            toolExecutions.filter { it.taskId == taskId }.map { it.messageId }.toSet()
        } else {
            emptySet()
        }
        val firstChangeAt = changes.first().createdAt
        val lastChangeAt = changes.last().createdAt

        val anchorMsg = messages.lastOrNull { it.id in taskToolMsgIds }
            ?: messages.lastOrNull { it.role == "assistant" && it.createdAt >= firstChangeAt && it.createdAt >= lastChangeAt - 5_000L }
            ?: messages.lastOrNull { it.role == "assistant" && it.createdAt >= firstChangeAt }
            ?: continue

        val restoreIds = activeChangesAsc
            .filter { it.createdAt >= firstChangeAt }
            .sortedByDescending { it.createdAt }
            .map { it.id }

        val clearAfter = if (anchorMsg.id == messages.lastOrNull()?.id) {
            firstChangeAt - 1L
        } else {
            anchorMsg.createdAt
        }

        val existing = result[anchorMsg.id]
        if (existing == null) {
            result[anchorMsg.id] = CheckpointGroup(
                taskId = resolvedTaskId,
                changedFileNames = changes.map { it.filePath }.distinct(),
                restoreChangeIdsDesc = restoreIds,
                clearAfterTimestamp = clearAfter
            )
        } else {
            result[anchorMsg.id] = existing.copy(
                changedFileNames = (existing.changedFileNames + changes.map { it.filePath }).distinct(),
                restoreChangeIdsDesc = (existing.restoreChangeIdsDesc + restoreIds).distinct()
            )
        }
    }
    return result
}

@Composable
private fun CheckpointBar(
    checkpoint: CheckpointGroup,
    enabled: Boolean,
    onRestoreFiles: () -> Unit,
    onRestoreFilesAndTask: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    var showMenu by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, atonColors.subtleBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("checkpoint_bar_${checkpoint.taskId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Flag,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Checkpoint · ${checkpoint.changedFileNames.size} file${if (checkpoint.changedFileNames.size == 1) "" else "s"} changed",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                TextButton(
                    onClick = { showMenu = true },
                    enabled = enabled,
                    modifier = Modifier.testTag("checkpoint_restore_${checkpoint.taskId}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = "Restore checkpoint",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Restore", style = MaterialTheme.typography.labelMedium)
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Restore files") },
                        onClick = {
                            showMenu = false
                            onRestoreFiles()
                        },
                        modifier = Modifier.testTag("checkpoint_restore_files_${checkpoint.taskId}")
                    )
                    DropdownMenuItem(
                        text = { Text("Restore files and task") },
                        onClick = {
                            showMenu = false
                            onRestoreFilesAndTask()
                        },
                        modifier = Modifier.testTag("checkpoint_restore_files_and_task_${checkpoint.taskId}")
                    )
                }
            }
        }
    }
}
