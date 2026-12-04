package com.atoncode.app.feature.chat

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.termux.TermuxStatus
import com.atoncode.app.core.ui.components.AtonLogoBadge
import com.atoncode.app.core.ui.components.GroupedToolExecutionsBlock
import com.atoncode.app.core.ui.components.TermuxAccessChangeApprovalCard
import com.atoncode.app.core.ui.components.TermuxGuidedSetupCard
import com.atoncode.app.core.ui.components.TermuxInteractiveCommandCard
import com.atoncode.app.core.ui.components.TermuxUpdateCard
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.data.repository.TermuxChatEvent
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionDecision
import kotlinx.coroutines.launch
import java.util.Locale

private val LinkedProjectSuggestions = listOf(
    "Explain this project",
    "Find and fix bugs",
    "Write tests for this code",
    "/init"
)

private val UnlinkedChatSuggestions = listOf(
    "Create a Python project and say hello",
    "Explain how ATON CODE works",
    "Connect Termux"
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
    onOpenProjectFiles: (String) -> Unit = {},
    onOpenProjectFileInEditor: (projectId: String, relativePath: String, lineNumber: Int?) -> Unit = { pid, _, _ ->
        onOpenProjectFiles(pid)
    },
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
    val openFileInEditorForSession: ((String, Int?) -> Unit)? = session?.projectId
        ?.takeIf { it.isNotBlank() }
        ?.let { pid -> { relPath, line -> onOpenProjectFileInEditor(pid, relPath, line) } }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val atonColors = LocalAtonColors.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    val pendingDrafts by viewModel.pendingComposerDrafts.collectAsStateWithLifecycle()
    val pendingDraft = session?.id?.let { pendingDrafts[it] }
    LaunchedEffect(pendingDraft) {
        if (!pendingDraft.isNullOrBlank()) {
            viewModel.consumePendingComposerDraft()?.let { draft ->
                inputText = if (inputText.isBlank()) draft else "$inputText\n\n$draft"
            }
        }
    }
    var showModelPicker by remember { mutableStateOf(false) }
    var showAdvancedModelDialog by remember { mutableStateOf(false) }
    var showContextDialog by remember { mutableStateOf(false) }
    var showAgentModePicker by remember { mutableStateOf(false) }
    var showPermissionModePicker by remember { mutableStateOf(false) }
    var showCopyFromProjectDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showAutoApproveDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var selectTextContent by remember { mutableStateOf<String?>(null) }
    var editingMessage by remember { mutableStateOf<Pair<String, String>?>(null) }
    var promptedNotifPermission by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshTermuxOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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

    val totalRenderableCount = uiState.messages.size + uiState.toolExecutions.size
    LaunchedEffect(
        uiState.messages.size,
        uiState.toolExecutions.size,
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
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems > 0) {
                val lastIdx = totalItems - 1
                if (uiState.isStreaming) {
                    listState.scrollToItem(lastIdx)
                } else {
                    listState.animateScrollToItem(lastIdx)
                }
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
                    val totalTokens = session?.totalTokensUsed ?: 0
                    val headerTermuxStatus = uiState.termuxStatus?.status
                    val headerTermuxDotColor = when (headerTermuxStatus) {
                        TermuxStatus.READY -> atonColors.success
                        TermuxStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.error
                        TermuxStatus.INSTALLED_NO_PERMISSION,
                        TermuxStatus.INSTALLED_NOT_ALLOWED,
                        null -> atonColors.warning
                    }
                    Column(modifier = Modifier.padding(vertical = 2.dp)) {
                        Text(
                            text = session?.projectName?.takeIf { it.isNotBlank() }
                                ?: session?.title?.takeIf { it.isNotBlank() }
                                ?: "Chat",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                                        style = AtonMonoTypography.small,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Choose model",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (totalTokens > 0) {
                                Text(
                                    text = "${formatTokenCount(totalTokens)} tok",
                                    style = AtonMonoTypography.small,
                                    color = atonColors.mutedText,
                                    maxLines = 1
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) {
                                        viewModel.recheckTermux(probe = true, showGuidedCard = true)
                                    }
                                    .semantics {
                                        contentDescription = "Termux status"
                                    }
                                    .testTag("topbar_termux_status_dot")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(headerTermuxDotColor)
                                )
                            }
                        }
                    }
                },
                actions = {
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("session_overflow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("New chat") },
                                leadingIcon = { Icon(Icons.Rounded.AddComment, contentDescription = null) },
                                enabled = !uiState.isStreaming,
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.startNewTaskSession(onOpenSession)
                                }
                            )
                            val linkedProjectId = session?.projectId?.takeIf { it.isNotBlank() }
                            DropdownMenuItem(
                                text = { Text("Project files") },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                enabled = linkedProjectId != null,
                                onClick = {
                                    showOverflowMenu = false
                                    linkedProjectId?.let(onOpenProjectFiles)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenSettings()
                                }
                            )
                            HorizontalDivider()
                            val nextMode = if (currentMode == AgentMode.PLAN) AgentMode.BUILD else AgentMode.PLAN
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (currentMode == AgentMode.PLAN) "Switch to Act Mode"
                                        else "Switch to Plan Mode"
                                    )
                                },
                                leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
                                enabled = !uiState.isStreaming,
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.setAgentMode(nextMode)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Auto-approve…") },
                                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showAutoApproveDialog = true
                                }
                            )
                            val termuxEnvStatus = uiState.termuxStatus?.status
                            val termuxDotColor = when (termuxEnvStatus) {
                                TermuxStatus.READY -> atonColors.success
                                TermuxStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.error
                                TermuxStatus.INSTALLED_NO_PERMISSION,
                                TermuxStatus.INSTALLED_NOT_ALLOWED,
                                null -> atonColors.warning
                            }
                            val termuxBadgeBg = when (termuxEnvStatus) {
                                TermuxStatus.READY -> atonColors.successContainer
                                TermuxStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.errorContainer
                                TermuxStatus.INSTALLED_NO_PERMISSION,
                                TermuxStatus.INSTALLED_NOT_ALLOWED,
                                null -> atonColors.warningContainer
                            }
                            val termuxBadgeFg = when (termuxEnvStatus) {
                                TermuxStatus.READY -> atonColors.success
                                TermuxStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.onErrorContainer
                                TermuxStatus.INSTALLED_NO_PERMISSION,
                                TermuxStatus.INSTALLED_NOT_ALLOWED,
                                null -> atonColors.warning
                            }
                            val termuxBadgeText = when (termuxEnvStatus) {
                                TermuxStatus.READY -> "Connected"
                                TermuxStatus.NOT_INSTALLED -> "Not installed"
                                TermuxStatus.INSTALLED_NO_PERMISSION -> "Permission"
                                TermuxStatus.INSTALLED_NOT_ALLOWED, null -> "Setup needed"
                            }
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Termux Connection",
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = termuxBadgeBg,
                                            modifier = Modifier.testTag("overflow_termux_status_pill")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(termuxDotColor)
                                                )
                                                Text(
                                                    text = termuxBadgeText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = termuxBadgeFg
                                                )
                                            }
                                        }
                                    }
                                },
                                leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.recheckTermux(probe = true, showGuidedCard = true)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Conversation Context") },
                                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showContextDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Permission Mode · ${uiState.permissionMode.label}") },
                                leadingIcon = { Icon(Icons.Rounded.Security, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showPermissionModePicker = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Copy from another project…") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showCopyFromProjectDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Rename Session") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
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
                                    showOverflowMenu = false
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
                agentMode = currentMode,
                permissionMode = uiState.permissionMode,
                onOpenAgentModePicker = { showAgentModePicker = true },
                onOpenPermissionModePicker = { showPermissionModePicker = true },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (uiState.sessionLoadError != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                            .fillMaxWidth()
                            .testTag("session_load_error_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = uiState.sessionLoadError ?: "Could not load this session",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = viewModel::retryLoadSession,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("session_retry_button")
                                ) {
                                    Text("Retry")
                                }
                                TextButton(
                                    onClick = { showDeleteDialog = true },
                                    modifier = Modifier.testTag("session_delete_error_button")
                                ) {
                                    Text("Delete session", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                } else if (uiState.messages.isEmpty() &&
                    !uiState.isStreaming &&
                    uiState.toolExecutions.isEmpty() &&
                    uiState.agentState.pendingApproval == null &&
                    uiState.activeTermuxEvent == null &&
                    uiState.pendingAccessLevelRequest == null
                ) {
                    val hasLinkedProject = !session?.projectId.isNullOrBlank()
                    val suggestions = if (hasLinkedProject) LinkedProjectSuggestions else UnlinkedChatSuggestions
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        item(key = "welcome_header") {
                            Spacer(modifier = Modifier.height(18.dp))
                            AtonLogoBadge(size = 88.dp)
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = if (hasLinkedProject) {
                                    "Working in ${session?.projectName ?: "Project"}"
                                } else {
                                    "What do you want to build today?"
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (hasLinkedProject) {
                                    "Ask a question, edit files, or run commands in this project."
                                } else {
                                    "Start chatting or ask me to create a new project workspace for you."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                        }

                        itemsIndexed(
                            items = suggestions,
                            key = { idx, suggestion -> "suggestion_${idx}_$suggestion" }
                        ) { _, suggestion ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        if (suggestion == "/init") {
                                            inputText = "/init "
                                        } else {
                                            viewModel.sendPrompt(suggestion)
                                        }
                                    }
                                    .testTag("suggested_prompt_${suggestion.lowercase().replace(" ", "_").removePrefix("/")}"),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface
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
                    val distinctMessages = remember(uiState.messages) {
                        val seenIds = HashSet<String>(uiState.messages.size)
                        uiState.messages.filter { msg ->
                            if (msg.id.isBlank()) true else seenIds.add(msg.id)
                        }
                    }
                    var visibleMessageLimit by remember(session?.id) { mutableIntStateOf(60) }
                    val displayedMessages = remember(distinctMessages, visibleMessageLimit) {
                        if (distinctMessages.size <= visibleMessageLimit) distinctMessages
                        else distinctMessages.takeLast(visibleMessageLimit)
                    }
                    val hiddenMessageCount = (distinctMessages.size - displayedMessages.size).coerceAtLeast(0)
                    val distinctTools = remember(uiState.toolExecutions) {
                        val seenIds = HashSet<String>(uiState.toolExecutions.size)
                        uiState.toolExecutions.filter { exec ->
                            if (exec.id.isBlank()) true else seenIds.add(exec.id)
                        }
                    }
                    val messageIds = remember(distinctMessages) {
                        distinctMessages.map { it.id }.filter { it.isNotBlank() }.toSet()
                    }
                    val toolsByMessageId = remember(distinctTools) {
                        distinctTools.groupBy { it.messageId }
                    }
                    val orphanedTools = remember(distinctTools, messageIds) {
                        distinctTools.filter { it.messageId.isBlank() || it.messageId !in messageIds }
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
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = ctxNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        if (hiddenMessageCount > 0) {
                            item(key = "load_earlier_messages") {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    OutlinedButton(
                                        onClick = { visibleMessageLimit += 60 },
                                        modifier = Modifier.testTag("load_earlier_messages_button")
                                    ) {
                                        Text("Load earlier ($hiddenMessageCount more)")
                                    }
                                }
                            }
                        }

                        itemsIndexed(
                            items = displayedMessages,
                            key = { index, msg -> msg.id.ifBlank { "msg_blank_$index" } }
                        ) { _, msg ->
                            val msgProvider = uiState.providers.firstOrNull { it.id == msg.providerId }
                            val msgProviderName = msgProvider?.name
                            val isLiveRow = uiState.isStreaming && msg.id == uiState.streamingMessageId
                            val canContinueMsg = !uiState.isStreaming &&
                                msg.role == "assistant" &&
                                (msg.status == MessageStatus.ERROR || msg.status == MessageStatus.STOPPED) &&
                                msg.content.isNotBlank() &&
                                !(msg.isError && msg.content == msg.errorMessage) &&
                                !(msg.status == MessageStatus.STOPPED && msg.content == "Generation stopped.")

                            ChatMessageItem(
                                message = msg,
                                providerDisplayName = msgProviderName ?: providerName,
                                isLatestAssistant = msg.id == lastAssistantId,
                                isStreamingActive = uiState.isStreaming,
                                liveStreamingText = if (isLiveRow) uiState.streamingText else msg.content,
                                liveReasoningText = if (isLiveRow) uiState.streamingReasoning else "",
                                liveThinkingElapsedSeconds = if (isLiveRow) uiState.streamingThinkingSeconds else 0,
                                streamingStartedAtMs = if (isLiveRow) uiState.streamingStartedAtMs else null,
                                firstTokenAtMs = if (isLiveRow) uiState.firstTokenAtMs else null,
                                streamingPrefixChars = if (isLiveRow) uiState.streamingPrefixLength else 0,
                                providerBaseUrl = msgProvider?.baseUrl ?: activeProvider?.baseUrl,
                                errorElapsedSeconds = uiState.failedMessageDurationsSec[msg.id],
                                associatedTools = toolsByMessageId[msg.id].orEmpty(),
                                fallbackNotices = if (msg.id == lastAssistantId) uiState.fallbackNotices else emptyList(),
                                onAnswerQuestion = { qId, answer -> viewModel.answerQuestion(qId, answer) },
                                onOpenInTermux = onOpenInTermux,
                                onRerunTermuxCommand = viewModel::rerunTermuxCommand,
                                onOpenFileInEditor = openFileInEditorForSession,
                                onCopied = { feedback -> viewModel.postFeedback(feedback) },
                                onRetry = if (!uiState.isStreaming && msg.role == "assistant") {
                                    { viewModel.retryMessage(msg.id) }
                                } else null,
                                onContinue = if (canContinueMsg) {
                                    { viewModel.continueMessage(msg.id) }
                                } else null,
                                onRegenerate = if (msg.id == lastAssistantId && !uiState.isStreaming) {
                                    { viewModel.regenerateLastResponse() }
                                } else null,
                                onEdit = if (!uiState.isStreaming && msg.role == "user") {
                                    { initialText -> editingMessage = msg.id to initialText }
                                } else null,
                                onSelectText = { txt -> selectTextContent = txt },
                                onDelete = { viewModel.deleteMessage(msg.id) },
                                onOpenProviders = onOpenProviders
                            )
                        }

                        // Compact Thinking indicator (Stop lives exclusively in ChatComposer)
                        if (uiState.isStreaming &&
                            uiState.agentState.pendingApproval == null &&
                            uiState.messages.none { it.id == uiState.streamingMessageId }
                        ) {
                            item(key = "agent_working_indicator") {
                                val currentStatus = uiState.agentState.statusText
                                    .takeIf { it.isNotBlank() && it != "Thinking…" }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                        .testTag("agent_working_indicator")
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = currentStatus ?: "Thinking…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (orphanedTools.isNotEmpty()) {
                            item(key = "orphaned_tools_group") {
                                GroupedToolExecutionsBlock(
                                    executions = orphanedTools,
                                    isRunningGroup = uiState.isStreaming,
                                    onAnswerQuestion = { qId, answer -> viewModel.answerQuestion(qId, answer) },
                                    onOpenInTermux = onOpenInTermux,
                                    onRerunTermuxCommand = viewModel::rerunTermuxCommand,
                                    onOpenFileInEditor = openFileInEditorForSession,
                                    onCopied = { feedback -> viewModel.postFeedback(feedback) }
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
                    visible = uiState.sessionLoadError == null &&
                        !isNearBottom &&
                        (uiState.messages.isNotEmpty() || uiState.toolExecutions.isNotEmpty()),
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            scope.launch {
                                val total = listState.layoutInfo.totalItemsCount
                                if (total > 0) {
                                    listState.animateScrollToItem(total - 1)
                                }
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

    // Select Text Dialog
    selectTextContent?.let { textToSelect ->
        SelectTextDialog(
            text = textToSelect,
            onDismiss = { selectTextContent = null }
        )
    }

    // Edit Message Dialog
    editingMessage?.let { (messageId, initialText) ->
        EditMessageDialog(
            initialText = initialText,
            onDismiss = { editingMessage = null },
            onSave = { updated -> viewModel.editUserMessageAndResend(messageId, updated) }
        )
    }

    // Agent Mode Picker Bottom Sheet
    if (showAgentModePicker) {
        AgentModePickerDialog(
            currentMode = currentMode,
            onSelectMode = viewModel::setAgentMode,
            onDismiss = { showAgentModePicker = false }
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

    // Auto-approve options Dialog
    if (showAutoApproveDialog) {
        AlertDialog(
            onDismissRequest = { showAutoApproveDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Auto-approve actions", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AutoApproveOption.entries.forEach { option ->
                        val enabled = option in enabledAutoApproveOptions
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { viewModel.toggleAutoApprove(option, !enabled) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = enabled,
                                onCheckedChange = { checked -> viewModel.toggleAutoApprove(option, checked) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(option.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showAutoApproveDialog = false },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Done") }
            }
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
            selectedToolCallingMode = uiState.activeToolCallingMode,
            modelsMetadata = uiState.models,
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
            onSelectToolCallingMode = viewModel::setToolCallingMode,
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
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Rename session", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("Session title") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameSession(renameInput)
                        showRenameDialog = false
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Delete Session Dialog
    if (showDeleteDialog) {
        val sessionTitle = session?.title?.takeIf { it.isNotBlank() } ?: "this session"
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Delete session?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("This permanently deletes '$sessionTitle' and its message history.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteSession(onDeleted = onBack)
                        showDeleteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }
}
