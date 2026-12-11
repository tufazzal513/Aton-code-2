package com.atoncode.app.feature.projects

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.files.NewFileTemplate
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.core.ui.theme.LocalIdeColors
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSizeMode
import com.atoncode.app.domain.model.ProjectTreeViewMode
import com.atoncode.app.feature.editor.CodeDiagnostic
import com.atoncode.app.feature.editor.CodeDiffDialog
import com.atoncode.app.feature.editor.CodeEditorPane
import com.atoncode.app.feature.editor.CodeOutlineParser
import com.atoncode.app.feature.editor.DiagnosticSeverity
import com.atoncode.app.feature.editor.EditorMenuCommand
import com.atoncode.app.feature.editor.EditorTextTransforms
import com.atoncode.app.feature.editor.OutlineSymbol
import kotlinx.coroutines.launch
import java.net.URLConnection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdeWorkspaceScreen(
    viewModel: ProjectBrowserViewModel,
    onBack: () -> Unit,
    onOpenProjectInfo: (String) -> Unit,
    onOpenSession: (String) -> Unit = {},
    onOpenGitHub: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    initialTerminalDir: String? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val themeTokens = LocalAtonTokens.current
    val systemIsDark = themeTokens.isDark
    // AUTO follows the active app theme; an explicit editor scheme stays an
    // override so users who liked Darcula keep it.
    val resolvedIdePalette = remember(uiState.editorColorScheme, themeTokens) {
        if (uiState.editorColorScheme == com.atoncode.app.domain.model.EditorColorScheme.AUTO) {
            IdeColors.fromTokens(themeTokens)
        } else {
            IdeColors.forScheme(uiState.editorColorScheme, systemIsDark)
        }
    }
    CompositionLocalProvider(LocalIdeColors provides resolvedIdePalette) {
    val ide = resolvedIdePalette
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val treeListState = rememberLazyListState()
    val drawerTreeListState = rememberLazyListState()

    var contextSheetTarget by remember { mutableStateOf<FileNode?>(null) }
    var createFileDialogState by remember { mutableStateOf<Pair<String, NewFileTemplate>?>(null) }
    var createFolderParentDir by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<FileNode?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileNode>>(emptyList()) }
    var moveSourcePaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var exportBatchZipPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var showOutlineSheet by remember { mutableStateOf(false) }
    var showLocalHistorySheet by remember { mutableStateOf(false) }
    var searchEverywhereScope by remember { mutableStateOf<SearchEverywhereScope?>(null) }
    var findInFilesReplaceMode by remember { mutableStateOf<Boolean?>(null) }
    var showTabletTreePane by remember { mutableStateOf(true) }
    var showTabletStructurePane by remember { mutableStateOf(true) }
    var activeBottomTab by remember { mutableStateOf<IdeBottomToolTab?>(null) }
    var bottomPanelHeightDp by remember { mutableFloatStateOf(260f) }
    var restoredBottomPanelState by remember { mutableStateOf(false) }
    var showRunConfigDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.project?.id, uiState.ideBottomPanelTab, uiState.ideBottomPanelHeightDp) {
        if (!restoredBottomPanelState) {
            bottomPanelHeightDp = uiState.ideBottomPanelHeightDp
            activeBottomTab = uiState.ideBottomPanelTab.takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { IdeBottomToolTab.valueOf(raw) }.getOrNull()
            }
            if (uiState.project != null || uiState.ideBottomPanelTab.isNotEmpty() || uiState.ideBottomPanelHeightDp != 260f) {
                restoredBottomPanelState = true
            }
        }
    }

    fun selectBottomTab(tab: IdeBottomToolTab?) {
        activeBottomTab = tab
        viewModel.setIdeBottomPanelState(tab?.name.orEmpty(), bottomPanelHeightDp)
    }

    /**
     * Opens the embedded Terminal bottom panel and moves its working directory
     * to the folder represented by [node] (project root when null).
     */
    fun openTerminalIn(node: FileNode?) {
        selectBottomTab(IdeBottomToolTab.TERMINAL)
        viewModel.openDirectoryInTerminal(node)
    }

    var editorCommandNonce by remember { mutableIntStateOf(0) }
    var pendingEditorCommand by remember { mutableStateOf<Pair<EditorMenuCommand, Int>?>(null) }

    LaunchedEffect(initialTerminalDir) {
        val dir = initialTerminalDir
        if (!dir.isNullOrBlank()) {
            selectBottomTab(IdeBottomToolTab.TERMINAL)
            viewModel.openTerminalInDirectory(dir)
        }
    }

    var statusLineNumber by remember { mutableIntStateOf(1) }
    var statusColumnNumber by remember { mutableIntStateOf(1) }
    var statusSelectionLength by remember { mutableIntStateOf(0) }
    var activeFileDiagnostics by remember { mutableStateOf<List<CodeDiagnostic>>(emptyList()) }

    fun dispatchEditorCommand(cmd: EditorMenuCommand) {
        editorCommandNonce++
        pendingEditorCommand = cmd to editorCommandNonce
    }

    fun copyToClipboard(label: String, text: String) {
        clipboardManager.setText(AnnotatedString(text))
        viewModel.reportStatus("Copied $label")
    }

    fun openNodeExternally(node: FileNode, mimeOverride: String? = null) {
        val uri = viewModel.getViewableUri(node)
        if (uri == null) {
            viewModel.reportStatus("Unable to resolve URI for ${node.name}")
            return
        }
        val mime = mimeOverride
            ?: URLConnection.guessContentTypeFromName(node.name)
            ?: "*/*"
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(viewIntent, "Open ${node.name}"))
        }.onFailure {
            viewModel.reportStatus("No compatible app found for ${node.name}")
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onLifecycleResume()
                Lifecycle.Event.ON_PAUSE -> viewModel.onLifecyclePause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.scrollToTreeTarget) {
        val target = uiState.scrollToTreeTarget ?: return@LaunchedEffect
        val idx = uiState.treeRows.indexOfFirst { it.node?.relativePath == target.first }
        if (idx >= 0) {
            launch { treeListState.animateScrollToItem(idx) }
            launch { drawerTreeListState.animateScrollToItem(idx) }
        }
        viewModel.clearScrollToTreeTarget()
    }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            val out = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
            if (out != null) {
                viewModel.exportProjectZip(out) { res ->
                    res.fold(
                        onSuccess = { count -> viewModel.reportStatus("Exported $count files to ZIP ✓") },
                        onFailure = { err -> viewModel.reportStatus(err.message ?: "ZIP export failed") }
                    )
                }
            }
        }
    }

    val exportBatchZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val paths = exportBatchZipPaths
        exportBatchZipPaths = emptyList()
        if (uri != null && paths.isNotEmpty()) {
            val out = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
            if (out != null) {
                viewModel.exportEntriesZip(paths, out) { res ->
                    res.fold(
                        onSuccess = { count -> viewModel.reportStatus("Exported $count item(s) to ZIP ✓") },
                        onFailure = { err -> viewModel.reportStatus(err.message ?: "ZIP export failed") }
                    )
                }
            }
        }
    }

    val regrantLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) viewModel.regrantPermission(uri)
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(uiState.pendingUndoAction) {
        val action = uiState.pendingUndoAction ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = action.label,
            actionLabel = "Undo",
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoLastFileAction()
        } else {
            viewModel.dismissUndoAction()
        }
    }

    fun toggleBottomTab(tab: IdeBottomToolTab) {
        selectBottomTab(if (activeBottomTab == tab) null else tab)
    }

    fun handleBackPress() {
        when {
            uiState.isMultiSelectMode -> viewModel.exitMultiSelect()
            drawerState.isOpen -> coroutineScope.launch { drawerState.close() }
            activeBottomTab != null -> selectBottomTab(null)
            uiState.activeTab != null -> viewModel.requestCloseTab(uiState.activeTab!!.relativePath)
            !viewModel.navigateUp() -> onBack()
        }
    }

    BackHandler(
        enabled = uiState.isMultiSelectMode ||
            drawerState.isOpen ||
            activeBottomTab != null ||
            uiState.activeTab != null ||
            uiState.currentPath.isNotEmpty()
    ) {
        handleBackPress()
    }

    val openReadResult = uiState.openFileReadResult
    val activeTab = uiState.activeTab

    LaunchedEffect(activeTab?.relativePath) {
        if (activeTab == null) {
            statusLineNumber = 1
            statusColumnNumber = 1
            statusSelectionLength = 0
            activeFileDiagnostics = emptyList()
        } else {
            val (ln, col) = EditorTextTransforms.computeLineAndColumn(activeTab.content, activeTab.cursorIndex)
            statusLineNumber = ln
            statusColumnNumber = col
            statusSelectionLength = 0
        }
    }

    val runConfigLabel = uiState.selectedRunConfig?.name ?: "Run"
    fun launchSelectedRunConfig() {
        selectBottomTab(IdeBottomToolTab.RUN)
        viewModel.runSelectedConfiguration(
            onOpenHtmlPreview = { node -> openNodeExternally(node, "text/html") }
        )
    }

    @Composable
    fun RenderProjectTree(
        listState: LazyListState = treeListState,
        onHidePanel: () -> Unit = {},
        onFileOpened: () -> Unit = {}
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (uiState.isMultiSelectMode) {
                MultiSelectToolbarBar(
                    selectedCount = uiState.selectedPaths.size,
                    hasClipboard = uiState.clipboardPaths.isNotEmpty(),
                    clipboardCount = uiState.clipboardPaths.size,
                    onSelectAll = viewModel::selectAllVisibleNodes,
                    onCut = { viewModel.setClipboard(uiState.selectedPaths.toList(), isCut = true) },
                    onCopy = { viewModel.setClipboard(uiState.selectedPaths.toList(), isCut = false) },
                    onPaste = { viewModel.pasteClipboardInto(uiState.currentPath) },
                    onMove = {
                        moveSourcePaths = uiState.selectedPaths.toList()
                        viewModel.loadFoldersForMove()
                    },
                    onShare = {
                        val nodes = viewModel.selectedFileNodes()
                        viewModel.prepareShareNodes(nodes) { shareIntent ->
                            context.startActivity(Intent.createChooser(shareIntent, "Share ${nodes.size} item(s)"))
                        }
                    },
                    onExportZip = {
                        val paths = uiState.selectedPaths.toList()
                        if (paths.isNotEmpty()) {
                            exportBatchZipPaths = paths
                            exportBatchZipLauncher.launch("${uiState.project?.name ?: "selection"}-items.zip")
                        }
                    },
                    onDelete = {
                        val nodes = viewModel.selectedFileNodes()
                        if (nodes.isNotEmpty()) {
                            viewModel.prepareDeleteCounts(nodes)
                            deleteTargets = nodes
                        }
                    },
                    onExitMultiSelect = viewModel::exitMultiSelect
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                ProjectToolWindowPanel(
                    projectName = uiState.project?.name ?: "Project",
                    treeRows = uiState.treeRows,
                    allFiles = uiState.allProjectFiles,
                    recentFiles = uiState.recentFiles,
                    folderChildCounts = uiState.folderChildCounts,
                    viewMode = uiState.treeViewMode,
                    sortOrder = uiState.sortOrder,
                    showHidden = uiState.showHiddenFiles,
                    showDetails = uiState.showTreeDetails,
                    isLoading = uiState.isLoading,
                    isRefreshing = uiState.isRefreshingTree,
                    isPermissionRevoked = uiState.isPermissionRevoked,
                    errorMessage = uiState.errorMessage,
                    activeFilePath = openReadResult?.node?.relativePath,
                    selectedPaths = uiState.selectedPaths,
                    isMultiSelectMode = uiState.isMultiSelectMode,
                    listState = listState,
                    gitBranch = uiState.gitBranch,
                    gitStatuses = uiState.gitStatuses,
                    changedFiles = uiState.changedFiles,
                    projectDisplayPath = uiState.project?.displayPath,
                    totalFileCount = uiState.totalIndexedCount,
                    totalSizeBytes = uiState.totalSizeBytes,
                    isRootExpanded = uiState.isTreeRootExpanded,
                    onToggleRootExpanded = viewModel::toggleTreeRootExpanded,
                    onHideClick = onHidePanel,
                    onNewFile = {
                        viewModel.preloadSiblingNames(uiState.currentPath)
                        createFileDialogState = uiState.currentPath to NewFileTemplate.EMPTY
                    },
                    onNewFolder = {
                        viewModel.preloadSiblingNames(uiState.currentPath)
                        createFolderParentDir = uiState.currentPath
                    },
                    onExportZip = {
                        uiState.project?.let { exportZipLauncher.launch("${it.name}.zip") }
                    },
                    onOpenProjectInfo = {
                        uiState.project?.let { onOpenProjectInfo(it.id) }
                    },
                    onOpenProjectSessions = {
                        coroutineScope.launch { drawerState.close() }
                        activeBottomTab = IdeBottomToolTab.ATON
                    },
                    onChangeViewMode = viewModel::changeTreeViewMode,
                    onChangeSortOrder = viewModel::changeSortOrder,
                    onToggleShowHidden = viewModel::toggleShowHiddenFiles,
                    onToggleShowDetails = viewModel::toggleShowTreeDetails,
                    onLocateOpenedFile = viewModel::locateOpenedFile,
                    onExpandAll = viewModel::expandAllLoadedFolders,
                    onCollapseAll = viewModel::collapseAllFolders,
                    onRefresh = viewModel::refresh,
                    onRegrantPermission = { regrantLauncher.launch(null) },
                    onToggleFolder = viewModel::toggleFolderExpanded,
                    onOpenFile = { node ->
                        viewModel.openFile(node)
                        onFileOpened()
                    },
                    onNodeLongPress = { node -> viewModel.enterMultiSelect(node) },
                    onNodeMenuClick = { node ->
                        viewModel.preloadSiblingNames(node.relativePath.substringBeforeLast('/', ""))
                        contextSheetTarget = node
                    },
                    nodeMenuActions = TreeNodeMenuActions(
                        hasClipboard = uiState.clipboardPaths.isNotEmpty(),
                        clipboardIsCut = uiState.clipboardIsCut,
                        clipboardCount = uiState.clipboardPaths.size,
                        onPrepareMenuForNode = { node ->
                            val targetDir = if (node.isDirectory) node.relativePath else node.relativePath.substringBeforeLast('/', "")
                            viewModel.preloadSiblingNames(targetDir)
                            viewModel.preloadSiblingNames(node.relativePath.substringBeforeLast('/', ""))
                        },
                        onOpenFile = { node ->
                            viewModel.openFile(node)
                            onFileOpened()
                        },
                        onNewFile = { node ->
                            val dir = if (node.isDirectory) node.relativePath else node.relativePath.substringBeforeLast('/', "")
                            viewModel.preloadSiblingNames(dir)
                            createFileDialogState = dir to NewFileTemplate.EMPTY
                        },
                        onNewFolder = { node ->
                            val dir = if (node.isDirectory) node.relativePath else node.relativePath.substringBeforeLast('/', "")
                            viewModel.preloadSiblingNames(dir)
                            createFolderParentDir = dir
                        },
                        onNewFromTemplate = { node, tmpl ->
                            val dir = if (node.isDirectory) node.relativePath else node.relativePath.substringBeforeLast('/', "")
                            viewModel.preloadSiblingNames(dir)
                            createFileDialogState = dir to tmpl
                        },
                        onCut = { node -> viewModel.setClipboard(listOf(node.relativePath), isCut = true) },
                        onCopy = { node -> viewModel.setClipboard(listOf(node.relativePath), isCut = false) },
                        onPasteHere = { node ->
                            val dir = if (node.isDirectory) node.relativePath else node.relativePath.substringBeforeLast('/', "")
                            viewModel.pasteClipboardInto(dir)
                        },
                        onDuplicate = { node -> viewModel.duplicateNode(node) },
                        onRename = { node ->
                            viewModel.preloadSiblingNames(node.relativePath.substringBeforeLast('/', ""))
                            renameTarget = node
                        },
                        onMoveTo = { node ->
                            moveSourcePaths = listOf(node.relativePath)
                            viewModel.loadFoldersForMove()
                        },
                        onAskAton = { node ->
                            viewModel.askAtonAboutPaths(listOf(node.relativePath), onOpenSession = onOpenSession)
                        },
                        onViewGitDiff = { node -> viewModel.openGitDiff(node.relativePath) },
                        onOpenLocalHistory = { node ->
                            viewModel.openFile(node, asPreview = false)
                            viewModel.loadLocalHistoryForPath(node.relativePath)
                            showLocalHistorySheet = true
                            onFileOpened()
                        },
                        onShare = { node ->
                            viewModel.prepareShareNodes(listOf(node)) { shareIntent ->
                                context.startActivity(Intent.createChooser(shareIntent, "Share ${node.name}"))
                            }
                        },
                        onExportZip = { node ->
                            exportBatchZipPaths = listOf(node.relativePath)
                            exportBatchZipLauncher.launch("${node.name}.zip")
                        },
                        onOpenInTerminal = { node -> openTerminalIn(node) },
                        onRevealInFilesApp = { node -> viewModel.revealInSystemFiles(node) },
                        onCopyAbsolutePath = { node ->
                            copyToClipboard("absolute path", viewModel.resolveAbsolutePath(node.relativePath))
                        },
                        onCopyRelativePath = { node ->
                            copyToClipboard("relative path", node.relativePath)
                        },
                        onShowProperties = { node -> viewModel.inspectNodeProperties(node) },
                        onStartMultiSelect = { node -> viewModel.enterMultiSelect(node) },
                        onDelete = { node ->
                            viewModel.prepareDeleteCounts(listOf(node))
                            deleteTargets = listOf(node)
                        }
                    ),
                    onToggleSelectNode = viewModel::toggleSelectNode,
                    onShowMoreInFolder = viewModel::showMoreInFolder
                )
            }
        }
    }

    var lastShiftReleaseMs by remember { mutableLongStateOf(0L) }
    var otherKeyPressedDuringShift by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                val isShiftKey = keyEvent.key == Key.ShiftLeft || keyEvent.key == Key.ShiftRight
                if (keyEvent.type == KeyEventType.KeyDown) {
                    if (isShiftKey) {
                        otherKeyPressedDuringShift = false
                    } else {
                        otherKeyPressedDuringShift = true
                    }
                    when {
                        keyEvent.isAltPressed && keyEvent.key == Key.One -> {
                            showTabletTreePane = !showTabletTreePane
                            coroutineScope.launch {
                                if (drawerState.isOpen) drawerState.close() else drawerState.open()
                            }
                            true
                        }
                        keyEvent.isShiftPressed && keyEvent.key == Key.F10 -> {
                            launchSelectedRunConfig()
                            true
                        }
                        keyEvent.isCtrlPressed && keyEvent.isShiftPressed && keyEvent.key == Key.N -> {
                            viewModel.refreshSearchEverywhere()
                            searchEverywhereScope = SearchEverywhereScope.FILES
                            true
                        }
                        keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.E -> {
                            viewModel.changeTreeViewMode(ProjectTreeViewMode.RECENT_FILES)
                            showTabletTreePane = true
                            coroutineScope.launch { drawerState.open() }
                            true
                        }
                        else -> false
                    }
                } else if (keyEvent.type == KeyEventType.KeyUp && isShiftKey) {
                    if (!otherKeyPressedDuringShift) {
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - lastShiftReleaseMs in 40L..450L) {
                            lastShiftReleaseMs = 0L
                            viewModel.refreshSearchEverywhere()
                            searchEverywhereScope = SearchEverywhereScope.ALL
                            true
                        } else {
                            lastShiftReleaseMs = now
                            false
                        }
                    } else {
                        lastShiftReleaseMs = 0L
                        false
                    }
                } else {
                    false
                }
            }
    ) {
        val isWideScreen = maxWidth >= 720.dp
        val structurePaneWidth = if (maxWidth >= 900.dp) 220.dp else 176.dp
        val density = LocalDensity.current
        val isImeVisible = WindowInsets.ime.getBottom(density) > 0
        val maxTreeWidthDp = (maxWidth.value * (if (showTabletStructurePane) 0.32f else 0.40f)).coerceAtLeast(180f)
        var treeWidthDp by remember(uiState.treePaneWidthDp, maxTreeWidthDp) {
            mutableFloatStateOf(uiState.treePaneWidthDp.coerceIn(180f, maxTreeWidthDp))
        }
        val maxBottomPanelDp = (maxHeight.value * IdeDimensions.BottomPanelMaxHeightFraction)
            .coerceAtLeast(IdeDimensions.BottomPanelMinHeight.value)

        val ideContent: @Composable () -> Unit = {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ide.panelBg)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
                containerColor = ide.editorBg,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbarHostState) }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    // 1. IDE Top Toolbar (48dp)
                    IdeTopToolbar(
                        project = uiState.project,
                        allProjects = uiState.allProjects,
                        gitBranch = uiState.gitBranch,
                        activeTab = activeTab,
                        showIgnoredFiles = uiState.showHiddenFiles,
                        sortOrder = uiState.sortOrder,
                        wordWrap = uiState.editorWordWrap,
                        showWhitespace = uiState.editorShowWhitespace,
                        showLineNumbers = uiState.editorShowLineNumbers,
                        runConfigLabel = runConfigLabel,
                        isRunActive = uiState.isRunActive,
                        onMenuClick = {
                            if (isWideScreen) {
                                showTabletTreePane = !showTabletTreePane
                            } else {
                                coroutineScope.launch {
                                    if (drawerState.isOpen) drawerState.close() else drawerState.open()
                                }
                            }
                        },
                        onSwitchProject = viewModel::switchProject,
                        onBackToProjects = onBack,
                        onOpenProjectInfo = {
                            uiState.project?.let { onOpenProjectInfo(it.id) }
                        },
                        onOpenProjectSessions = {
                            activeBottomTab = IdeBottomToolTab.ATON
                        },
                        onRunClick = { launchSelectedRunConfig() },
                        onStopRunClick = viewModel::stopActiveRun,
                        onRunConfigChipClick = { showRunConfigDialog = true },
                        onSearchEverywhere = {
                            viewModel.refreshSearchEverywhere()
                            searchEverywhereScope = SearchEverywhereScope.ALL
                        },
                        onSaveActiveTab = { viewModel.saveOpenFile(closeAfterSave = false) },
                        onNewFile = {
                            viewModel.preloadSiblingNames(uiState.currentPath)
                            createFileDialogState = uiState.currentPath to NewFileTemplate.EMPTY
                        },
                        onNewFolder = {
                            viewModel.preloadSiblingNames(uiState.currentPath)
                            createFolderParentDir = uiState.currentPath
                        },
                        onFindInFiles = { findInFilesReplaceMode = false },
                        onReplaceInFiles = { findInFilesReplaceMode = true },
                        onGoToLine = {
                            if (activeTab != null) {
                                dispatchEditorCommand(EditorMenuCommand.GO_TO_LINE)
                            }
                        },
                        onReloadFromDisk = {
                            if (activeTab != null) {
                                viewModel.reloadTabFromDisk(activeTab.relativePath)
                            } else {
                                viewModel.refresh()
                            }
                        },
                        onToggleShowIgnored = viewModel::toggleShowHiddenFiles,
                        onChangeSortOrder = viewModel::changeSortOrder,
                        onExportZip = {
                            uiState.project?.let { exportZipLauncher.launch("${it.name}.zip") }
                        },
                        onOpenGitHub = onOpenGitHub,
                        onOpenSettings = onOpenSettings,
                        onFindInActiveFile = { dispatchEditorCommand(EditorMenuCommand.FIND) },
                        onReplaceInActiveFile = { dispatchEditorCommand(EditorMenuCommand.REPLACE) },
                        onToggleWordWrap = viewModel::toggleWordWrap,
                        onToggleShowWhitespace = viewModel::toggleShowWhitespace,
                        onToggleLineNumbers = viewModel::toggleShowLineNumbers,
                        onFormatJson = { pretty -> viewModel.formatActiveJson(pretty) },
                        onReformatCode = { viewModel.reformatActiveCode(true) },
                        onToggleMarkdownPreview = {
                            activeTab?.let { viewModel.toggleMarkdownPreview(it.relativePath) }
                        },
                        onOpenStructure = {
                            if (isWideScreen) {
                                showTabletStructurePane = true
                            } else {
                                showOutlineSheet = true
                            }
                        },
                        onOpenLocalHistory = {
                            viewModel.loadLocalHistoryForActiveTab()
                            showLocalHistorySheet = true
                        },
                        onToggleReadOnly = {
                            activeTab?.let { viewModel.toggleTabReadOnly(it.relativePath) }
                        },
                        onShareActiveFile = {
                            activeTab?.let { tab ->
                                viewModel.prepareShareFile(tab.fileNode) { shareIntent ->
                                    context.startActivity(Intent.createChooser(shareIntent, "Share ${tab.fileNode.name}"))
                                }
                            }
                        },
                        onCloseActiveTab = {
                            activeTab?.let { viewModel.requestCloseTab(it.relativePath) }
                        }
                    )

                    val combinedProblemsList = remember(activeTab?.relativePath, activeFileDiagnostics, uiState.projectDiagnostics) {
                        val activePath = activeTab?.relativePath
                        if (activePath == null) {
                            uiState.projectDiagnostics.map { it.diagnostic }
                        } else {
                            uiState.projectDiagnostics.filterNot { it.relativePath == activePath }.map { it.diagnostic } +
                                activeFileDiagnostics
                        }
                    }
                    val activeErrorsCount = remember(combinedProblemsList) {
                        combinedProblemsList.count { it.severity == DiagnosticSeverity.ERROR }
                    }
                    val activeProblemsBadgeCount = remember(combinedProblemsList) {
                        combinedProblemsList.count {
                            it.severity == DiagnosticSeverity.ERROR || it.severity == DiagnosticSeverity.WARNING
                        }
                    }

                    // 2. Main Middle Area (Phone: Editor/Start + Optional Bottom Panel; Tablet: Rail + Tree + Center + Structure)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        if (isWideScreen) {
                            IdeTabletToolRail(
                                isProjectOpen = showTabletTreePane,
                                isFindOpen = findInFilesReplaceMode != null,
                                isStructureOpen = showTabletStructurePane,
                                activeBottomTab = activeBottomTab,
                                problemsCount = activeProblemsBadgeCount,
                                gitChangesCount = uiState.gitStatuses.size,
                                isRunActive = uiState.isRunActive,
                                onToggleProject = { showTabletTreePane = !showTabletTreePane },
                                onOpenFind = { findInFilesReplaceMode = false },
                                onToggleStructure = { showTabletStructurePane = !showTabletStructurePane },
                                onToggleBottomTab = { tab -> toggleBottomTab(tab) }
                            )
                            VerticalDivider(color = ide.border)
                            if (showTabletTreePane) {
                                Box(
                                    modifier = Modifier
                                        .width(treeWidthDp.dp)
                                        .fillMaxHeight()
                                ) {
                                    RenderProjectTree(
                                        onHidePanel = { showTabletTreePane = false }
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width(8.dp)
                                        .fillMaxHeight()
                                        .background(ide.panelBg)
                                        .pointerInput(maxTreeWidthDp) {
                                            detectHorizontalDragGestures(
                                                onHorizontalDrag = { _, dragAmount ->
                                                    val deltaDp = with(density) { dragAmount.toDp().value }
                                                    treeWidthDp = (treeWidthDp + deltaDp).coerceIn(180f, maxTreeWidthDp)
                                                },
                                                onDragEnd = {
                                                    viewModel.setTreePaneWidthDp(treeWidthDp)
                                                }
                                            )
                                        }
                                ) {
                                    VerticalDivider(
                                        modifier = Modifier.align(Alignment.Center),
                                        color = ide.border
                                    )
                                }
                            }
                        }

                        // Center Editor / Start Page + Optional Bottom Tool Panel
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            if (activeTab != null) {
                                EditorTabRow(
                                    tabs = uiState.openTabs,
                                    activePath = activeTab.relativePath,
                                    onSelectTab = viewModel::selectEditorTab,
                                    onPinTab = viewModel::pinEditorTab,
                                    onCloseTab = viewModel::requestCloseTab,
                                    onCloseOtherTabs = viewModel::requestCloseOtherTabs,
                                    onCloseAllTabs = viewModel::requestCloseAllTabs,
                                    onCopyTabPath = { path ->
                                        copyToClipboard("path", viewModel.resolveAbsolutePath(path))
                                    },
                                    onRevealTabInTree = { path ->
                                        viewModel.revealPathInTree(path)
                                        if (!isWideScreen) {
                                            coroutineScope.launch { drawerState.open() }
                                        } else {
                                            showTabletTreePane = true
                                        }
                                    }
                                )
                                val outlineSymbols = remember(activeTab.relativePath, activeTab.content) {
                                    CodeOutlineParser.parse(
                                        text = activeTab.content,
                                        extension = activeTab.fileNode.extension
                                    )
                                }
                                val currentSymbol = remember(outlineSymbols, statusLineNumber) {
                                    outlineSymbols.lastOrNull { it.lineNumber <= statusLineNumber }
                                }
                                EditorBreadcrumbBar(
                                    projectName = uiState.project?.name ?: "project",
                                    relativePath = activeTab.relativePath,
                                    currentSymbolName = currentSymbol?.name,
                                    onRevealFolderInTree = { targetFolder ->
                                        viewModel.revealPathInTree(targetFolder)
                                        if (!isWideScreen) {
                                            coroutineScope.launch { drawerState.open() }
                                        } else {
                                            showTabletTreePane = true
                                        }
                                    },
                                    onLocateCurrentFile = {
                                        viewModel.locateOpenedFile()
                                        if (!isWideScreen) {
                                            coroutineScope.launch { drawerState.open() }
                                        } else {
                                            showTabletTreePane = true
                                        }
                                    },
                                    onSymbolClick = {
                                        if (isWideScreen) showTabletStructurePane = true
                                        else showOutlineSheet = true
                                    }
                                )
                                ExternalChangeBanner(
                                    tab = activeTab,
                                    onReloadFromDisk = { viewModel.reloadTabFromDisk(activeTab.relativePath) },
                                    onKeepMine = { viewModel.keepMineExternalConflict(activeTab.relativePath) },
                                    onShowDiff = { viewModel.showDiffForTab(activeTab.relativePath) },
                                    onDismissAtonBanner = { viewModel.dismissAtonBanner(activeTab.relativePath) }
                                )
                                LargeFileChunkBanner(
                                    tab = activeTab,
                                    onLoadChunkStartLine = { startLine ->
                                        viewModel.loadLargeFileChunk(
                                            relativePath = activeTab.relativePath,
                                            startLine = startLine,
                                            allowOver10Mb = activeTab.fileSizeMode == FileSizeMode.TOO_LARGE_READ_ONLY
                                        )
                                    }
                                )

                                val baselineText = activeTab.gitBaseContent ?: activeTab.originalContent
                                val gitStatusForActive = uiState.gitStatuses[activeTab.relativePath]
                                val lineChangeMarkers = remember(
                                    activeTab.relativePath,
                                    baselineText,
                                    activeTab.content,
                                    gitStatusForActive
                                ) {
                                    when {
                                        activeTab.readResult.isBinary || activeTab.fileSizeMode != FileSizeMode.EDITABLE -> emptyMap()
                                        baselineText != activeTab.content -> {
                                            com.atoncode.app.core.files.GitLightInspector.computeLineChangeMarkers(
                                                baseContent = baselineText,
                                                currentContent = activeTab.content
                                            )
                                        }
                                        gitStatusForActive == com.atoncode.app.core.files.GitFileStatus.NEW -> {
                                            val lineCount = activeTab.content.count { it == '\n' } + 1
                                            (0 until lineCount.coerceAtMost(4000)).associateWith {
                                                com.atoncode.app.core.files.GitFileStatus.NEW
                                            }
                                        }
                                        else -> emptyMap()
                                    }
                                }

                                Box(modifier = Modifier.weight(1f)) {
                                    val extLower = activeTab.fileNode.extension.lowercase()
                                    when {
                                        activeTab.isAwaitingLargeChunkDecision -> {
                                            LargeFileDecisionCard(
                                                node = activeTab.fileNode,
                                                mode = activeTab.fileSizeMode,
                                                onLoadFirst500Lines = {
                                                    viewModel.loadLargeFileChunk(
                                                        relativePath = activeTab.relativePath,
                                                        startLine = 1,
                                                        allowOver10Mb = activeTab.fileSizeMode == FileSizeMode.TOO_LARGE_READ_ONLY
                                                    )
                                                },
                                                onOpenWithOtherApp = { openNodeExternally(activeTab.fileNode) }
                                            )
                                        }
                                        extLower in ProjectStorageOperations.IMAGE_EXTENSIONS -> {
                                            ImageViewerPane(
                                                node = activeTab.fileNode,
                                                onOpenWithOtherApp = { openNodeExternally(activeTab.fileNode, "image/*") },
                                                onShare = {
                                                    viewModel.prepareShareFile(activeTab.fileNode) { shareIntent ->
                                                        context.startActivity(Intent.createChooser(shareIntent, "Share ${activeTab.fileNode.name}"))
                                                    }
                                                }
                                            )
                                        }
                                        activeTab.readResult.isBinary -> {
                                            BinaryFileInfoPane(
                                                node = activeTab.fileNode,
                                                onOpenWithOtherApp = { openNodeExternally(activeTab.fileNode) },
                                                onShare = {
                                                    viewModel.prepareShareFile(activeTab.fileNode) { shareIntent ->
                                                        context.startActivity(Intent.createChooser(shareIntent, "Share ${activeTab.fileNode.name}"))
                                                    }
                                                }
                                            )
                                        }
                                        else -> {
                                            CodeEditorPane(
                                                fileKey = "${activeTab.relativePath}_${activeTab.readResult.chunkStartLine}",
                                                fileName = activeTab.fileNode.name,
                                                extension = activeTab.fileNode.extension,
                                                content = activeTab.content,
                                                isModified = activeTab.isModified,
                                                historyManager = viewModel.historyManagerFor(activeTab.relativePath),
                                                onContentChange = viewModel::updateEditorContent,
                                                onSave = { viewModel.saveOpenFile(closeAfterSave = false) },
                                                fontSizeSp = uiState.editorFontSizeSp,
                                                tabSize = uiState.editorTabSize,
                                                insertSpaces = uiState.editorInsertSpaces,
                                                wordWrap = uiState.editorWordWrap,
                                                showLineNumbers = uiState.editorShowLineNumbers,
                                                autoCloseBrackets = uiState.editorAutoCloseBrackets,
                                                showWhitespace = uiState.editorShowWhitespace,
                                                isReadOnly = activeTab.isReadOnlyLocked,
                                                isMarkdownPreview = activeTab.isMarkdownPreview,
                                                initialCursorIndex = activeTab.cursorIndex,
                                                initialScrollOffset = activeTab.scrollOffset,
                                                encodingLabel = if (activeTab.hasBom) "UTF-8 BOM" else "UTF-8",
                                                lineEndingLabel = activeTab.lineEnding.label,
                                                requestedLineJump = uiState.requestedLineJump,
                                                onLineJumpConsumed = viewModel::consumeRequestedLineJump,
                                                onToggleWordWrap = viewModel::toggleWordWrap,
                                                onToggleLineNumbers = viewModel::toggleShowLineNumbers,
                                                onToggleShowWhitespace = viewModel::toggleShowWhitespace,
                                                onToggleReadOnly = { viewModel.toggleTabReadOnly(activeTab.relativePath) },
                                                onFontSizeChange = viewModel::setEditorFontSizeSp,
                                                onToggleMarkdownPreview = { viewModel.toggleMarkdownPreview(activeTab.relativePath) },
                                                onFormatJson = viewModel::formatActiveJson,
                                                onReformatCode = { viewModel.reformatActiveCode(true) },
                                                onOpenHtmlInBrowser = if (extLower == "html" || extLower == "htm") {
                                                    { openNodeExternally(activeTab.fileNode, "text/html") }
                                                } else null,
                                                onOpenOutline = { showOutlineSheet = true },
                                                onOpenLocalHistory = {
                                                    viewModel.loadLocalHistoryForActiveTab()
                                                    showLocalHistorySheet = true
                                                },
                                                onToggleEncodingBom = viewModel::toggleActiveTabBom,
                                                onToggleLineEnding = viewModel::toggleActiveTabLineEnding,
                                                onToggleIndentStyle = viewModel::toggleIndentStyle,
                                                onAskAtonSelection = { actionLabel, selectedCode, startLine, endLine ->
                                                    viewModel.askAtonWithEditorAction(
                                                        actionLabel = actionLabel,
                                                        relativePath = activeTab.relativePath,
                                                        selectedCode = selectedCode,
                                                        startLine = startLine,
                                                        endLine = endLine,
                                                        onOpenSession = onOpenSession
                                                    )
                                                },
                                                onCursorOrScrollChange = viewModel::updateActiveTabCursorAndScroll,
                                                lineChangeMarkers = lineChangeMarkers,
                                                externalCommand = pendingEditorCommand,
                                                onExternalCommandConsumed = { pendingEditorCommand = null },
                                                showInlineTopToolbar = false,
                                                showBottomStatusBar = false,
                                                applyWindowInsets = false,
                                                showFoldArrows = uiState.editorFoldArrows,
                                                editorColorScheme = uiState.editorColorScheme,
                                                extraCompletionSources = remember(uiState.openTabs, activeTab.relativePath) {
                                                    uiState.openTabs
                                                        .filter { it.relativePath != activeTab.relativePath && !it.readResult.isBinary }
                                                        .take(6)
                                                        .map { it.content }
                                                },
                                                onCursorMetricsChange = { line, col, selLen ->
                                                    statusLineNumber = line
                                                    statusColumnNumber = col
                                                    statusSelectionLength = selLen
                                                },
                                                onDiagnosticsChange = { diags ->
                                                    activeFileDiagnostics = diags
                                                },
                                                onOpenProblems = {
                                                    activeBottomTab = IdeBottomToolTab.PROBLEMS
                                                }
                                            )
                                        }
                                    }
                                }
                            } else {
                                IdeStartPage(
                                    project = uiState.project,
                                    gitBranch = uiState.gitBranch,
                                    recentFiles = uiState.recentFiles,
                                    onSearchEverywhere = {
                                        viewModel.refreshSearchEverywhere()
                                        searchEverywhereScope = SearchEverywhereScope.ALL
                                    },
                                    onGoToFile = {
                                        viewModel.refreshSearchEverywhere()
                                        searchEverywhereScope = SearchEverywhereScope.FILES
                                    },
                                    onOpenRecentFiles = {
                                        viewModel.changeTreeViewMode(ProjectTreeViewMode.RECENT_FILES)
                                        if (isWideScreen) {
                                            showTabletTreePane = true
                                        } else {
                                            coroutineScope.launch { drawerState.open() }
                                        }
                                    },
                                    onNewFile = {
                                        viewModel.preloadSiblingNames(uiState.currentPath)
                                        createFileDialogState = uiState.currentPath to NewFileTemplate.EMPTY
                                    },
                                    onOpenProjectTree = {
                                        viewModel.changeTreeViewMode(ProjectTreeViewMode.PROJECT)
                                        if (isWideScreen) {
                                            showTabletTreePane = true
                                        } else {
                                            coroutineScope.launch { drawerState.open() }
                                        }
                                    },
                                    onAskAton = {
                                        activeBottomTab = IdeBottomToolTab.ATON
                                    },
                                    onOpenRecentFile = { node ->
                                        viewModel.openFile(node)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // Optional Bottom Tool Panel (Run / Terminal / Problems / Git / ATON)
                            AnimatedVisibility(visible = activeBottomTab != null) {
                                activeBottomTab?.let { tab ->
                                    IdeBottomToolPanel(
                                        activeTab = tab,
                                        panelHeightDp = bottomPanelHeightDp,
                                        minHeightDp = IdeDimensions.BottomPanelMinHeight.value,
                                        maxHeightDp = maxBottomPanelDp,
                                        onHeightChange = { newHeight ->
                                            bottomPanelHeightDp = newHeight
                                            viewModel.setIdeBottomPanelState(activeBottomTab?.name.orEmpty(), newHeight)
                                        },
                                        onSelectTab = { selectBottomTab(it) },
                                        onClose = { selectBottomTab(null) },
                                        projectName = uiState.project?.name ?: "Project",
                                        projectPath = uiState.project?.displayPath.orEmpty(),
                                        gitBranch = uiState.gitBranch,
                                        isGitRepo = uiState.isGitRepo,
                                        hasPosixGitBinary = uiState.hasPosixGitBinary,
                                        gitStatuses = uiState.gitStatuses,
                                        gitHubSyncStatus = uiState.gitHubSyncStatus,
                                        gitCommitMessageDraft = uiState.gitCommitMessageDraft,
                                        isGitActionBusy = uiState.isGitActionBusy,
                                        sessions = uiState.projectSessions,
                                        activeTabPath = activeTab?.relativePath,
                                        onStartNewSession = { viewModel.startNewSession(onOpenSession) },
                                        onOpenSession = onOpenSession,
                                        onAskAtonAboutProjectOrFile = {
                                            if (activeTab != null) {
                                                viewModel.askAtonAboutPaths(listOf(activeTab.relativePath), onOpenSession = onOpenSession)
                                            } else {
                                                viewModel.startNewSession(onOpenSession)
                                            }
                                        },
                                        onAskAtonAboutPath = { relPath ->
                                            viewModel.askAtonAboutPaths(listOf(relPath), onOpenSession = onOpenSession)
                                        },
                                        onOpenFile = { relPath -> viewModel.openFileAtLine(relPath, 1) },
                                        onOpenInTerminal = { openTerminalIn(null) },
                                        activeDiagnostics = activeFileDiagnostics,
                                        projectDiagnostics = uiState.projectDiagnostics,
                                        projectDiagnosticsScannedFiles = uiState.projectDiagnosticsScannedFiles,
                                        projectDiagnosticsScanning = uiState.projectDiagnosticsScanning,
                                        onRefreshProblems = viewModel::scanProjectProblems,
                                        onOpenProblemLocation = { relPath, ln -> viewModel.openFileAtLine(relPath, ln) },
                                        runConfigs = uiState.runConfigs,
                                        selectedRunConfig = uiState.selectedRunConfig,
                                        runOutputLines = uiState.runOutputLines,
                                        isRunActive = uiState.isRunActive,
                                        runStartedAtMs = uiState.runStartedAtMs,
                                        runExitCode = uiState.runExitCode,
                                        runDurationMs = uiState.runDurationMs,
                                        onOpenRunConfigDialog = { showRunConfigDialog = true },
                                        onRunSelectedConfig = { launchSelectedRunConfig() },
                                        onRerunSelectedConfig = {
                                            if (uiState.isRunActive) viewModel.stopActiveRun()
                                            launchSelectedRunConfig()
                                        },
                                        onStopActiveRun = viewModel::stopActiveRun,
                                        onClearRunOutput = viewModel::clearRunOutput,
                                        onCopyRunOutput = { txt -> copyToClipboard("run log", txt) },
                                        terminalSnapshot = uiState.ideTerminalSnapshot,
                                        terminalCommandInput = uiState.ideTerminalCommandInput,
                                        terminalStdinInput = uiState.ideTerminalStdinInput,
                                        onTerminalCommandInputChange = viewModel::updateIdeTerminalCommandInput,
                                        onTerminalStdinInputChange = viewModel::updateIdeTerminalStdinInput,
                                        onRunTerminalCommand = viewModel::runIdeTerminalCommand,
                                        onSendTerminalStdin = viewModel::sendIdeTerminalStdin,
                                        onStopTerminalCommand = viewModel::stopIdeTerminalCommand,
                                        onSendTerminalCtrlC = viewModel::sendIdeTerminalCtrlC,
                                        onTerminalHistoryUp = { viewModel.navigateIdeTerminalHistory(up = true) },
                                        onTerminalHistoryDown = { viewModel.navigateIdeTerminalHistory(up = false) },
                                        onClearTerminalOutput = viewModel::clearIdeTerminalOutput,
                                        onTerminalSpecialKeys = viewModel::sendIdeTerminalSpecialKeys,
                                        onGitCommitMessageChange = viewModel::updateGitCommitMessageDraft,
                                        onRefreshGit = viewModel::refreshGitAndSyncStatus,
                                        onViewGitDiff = viewModel::openGitDiff,
                                        onLoadInlineGitDiff = { path -> viewModel.loadGitUnifiedDiff(path) },
                                        onStageAndCommitLocalGit = viewModel::stageAndCommitLocalGit,
                                        onStageAndCommitSelectedGit = viewModel::stageAndCommitSelectedGit,
                                        onPushGitHubSync = viewModel::pushGitHubSyncChanges,
                                        onCommitAndPushGit = viewModel::commitAndPushGit,
                                        onOpenGitHub = onOpenGitHub
                                    )
                                }
                            }
                        }

                        if (isWideScreen && showTabletStructurePane) {
                            VerticalDivider(color = ide.border)
                            val outlineSymbols = remember(activeTab?.relativePath, activeTab?.content) {
                                if (activeTab == null) emptyList()
                                else CodeOutlineParser.parse(
                                    text = activeTab.content,
                                    extension = activeTab.fileNode.extension
                                )
                            }
                            IdeTabletStructurePane(
                                fileName = activeTab?.fileNode?.name,
                                symbols = outlineSymbols,
                                onJumpToLine = viewModel::jumpActiveEditorToLine,
                                onClosePane = { showTabletStructurePane = false },
                                modifier = Modifier
                                    .width(structurePaneWidth)
                                    .fillMaxHeight()
                            )
                        }
                    }

                    // 3. Tool-window bar (46dp) on phone — hidden while keyboard is open
                    if (!isWideScreen && !isImeVisible) {
                        IdeToolWindowBar(
                            isProjectOpen = drawerState.isOpen,
                            isFindOpen = findInFilesReplaceMode != null,
                            activeBottomTab = activeBottomTab,
                            problemsCount = activeProblemsBadgeCount,
                            gitChangesCount = uiState.gitStatuses.size,
                            onProjectClick = {
                                coroutineScope.launch {
                                    if (drawerState.isOpen) drawerState.close() else drawerState.open()
                                }
                            },
                            onFindClick = { findInFilesReplaceMode = false },
                            onBottomTabClick = { tab -> toggleBottomTab(tab) }
                        )
                    }

                    // 4. Status Bar (24dp)
                    IdeStatusBar(
                        gitBranch = uiState.gitBranch,
                        hasActiveTab = activeTab != null,
                        lineNumber = statusLineNumber,
                        columnNumber = statusColumnNumber,
                        selectionLength = statusSelectionLength,
                        lineEndingLabel = activeTab?.lineEnding?.label ?: "LF",
                        encodingLabel = if (activeTab?.hasBom == true) "UTF-8 BOM" else "UTF-8",
                        indentLabel = if (uiState.editorInsertSpaces) "${uiState.editorTabSize} spaces" else "Tabs (${uiState.editorTabSize})",
                        isReadOnly = activeTab?.isReadOnlyLocked == true,
                        isModified = activeTab?.isModified == true,
                        errorCount = activeErrorsCount,
                        insertSpaces = uiState.editorInsertSpaces,
                        tabSize = uiState.editorTabSize,
                        onLineColumnClick = {
                            if (activeTab != null) dispatchEditorCommand(EditorMenuCommand.GO_TO_LINE)
                        },
                        onLineEndingClick = viewModel::toggleActiveTabLineEnding,
                        onEncodingClick = viewModel::toggleActiveTabBom,
                        onIndentClick = viewModel::toggleIndentStyle,
                        onSelectLineEnding = viewModel::setActiveTabLineEnding,
                        onSelectEncodingBom = viewModel::setActiveTabBom,
                        onSelectIndent = viewModel::setEditorIndent,
                        onErrorsClick = { toggleBottomTab(IdeBottomToolTab.PROBLEMS) }
                    )
                }
            }
        }

        if (isWideScreen) {
            ideContent()
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = true,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerShape = RoundedCornerShape(
                            topEnd = 18.dp,
                            bottomEnd = 18.dp
                        ),
                        drawerContainerColor = ide.panelBg,
                        modifier = Modifier.width(304.dp)
                    ) {
                        RenderProjectTree(
                            listState = drawerTreeListState,
                            onHidePanel = {
                                coroutineScope.launch { drawerState.close() }
                            },
                            onFileOpened = {
                                coroutineScope.launch { drawerState.close() }
                            }
                        )
                    }
                },
                content = ideContent
            )
        }
    }

    // Reuse all existing dialogs & bottom sheets
    contextSheetTarget?.let { target ->
        val targetParentDir = if (target.isDirectory) target.relativePath else target.relativePath.substringBeforeLast('/', "")
        val parentOfTarget = target.relativePath.substringBeforeLast('/', "")
        EntryContextBottomSheet(
            target = target,
            hasClipboard = uiState.clipboardPaths.isNotEmpty(),
            clipboardIsCut = uiState.clipboardIsCut,
            clipboardCount = uiState.clipboardPaths.size,
            onDismiss = { contextSheetTarget = null },
            onNewFile = {
                viewModel.preloadSiblingNames(targetParentDir)
                createFileDialogState = targetParentDir to NewFileTemplate.EMPTY
            },
            onNewFolder = {
                viewModel.preloadSiblingNames(targetParentDir)
                createFolderParentDir = targetParentDir
            },
            onNewFromTemplate = { tmpl ->
                viewModel.preloadSiblingNames(targetParentDir)
                createFileDialogState = targetParentDir to tmpl
            },
            onCut = { viewModel.setClipboard(listOf(target.relativePath), isCut = true) },
            onCopy = { viewModel.setClipboard(listOf(target.relativePath), isCut = false) },
            onPasteHere = { viewModel.pasteClipboardInto(targetParentDir) },
            onDuplicate = { viewModel.duplicateNode(target) },
            onRename = {
                viewModel.preloadSiblingNames(parentOfTarget)
                renameTarget = target
            },
            onMoveTo = {
                moveSourcePaths = listOf(target.relativePath)
                viewModel.loadFoldersForMove()
            },
            onDelete = {
                viewModel.prepareDeleteCounts(listOf(target))
                deleteTargets = listOf(target)
            },
            onCopyAbsolutePath = {
                copyToClipboard("absolute path", viewModel.resolveAbsolutePath(target.relativePath))
            },
            onCopyRelativePath = {
                copyToClipboard("relative path", target.relativePath)
            },
            onShare = {
                viewModel.prepareShareNodes(listOf(target)) { shareIntent ->
                    context.startActivity(Intent.createChooser(shareIntent, "Share ${target.name}"))
                }
            },
            onOpenInTerminal = {
                openTerminalIn(target)
            },
            onExportZip = {
                exportBatchZipPaths = listOf(target.relativePath)
                exportBatchZipLauncher.launch("${target.name}.zip")
            },
            onRevealInFilesApp = {
                viewModel.revealInSystemFiles(target)
            },
            onShowProperties = {
                viewModel.inspectNodeProperties(target)
            },
            onAskAton = {
                viewModel.askAtonAboutPaths(listOf(target.relativePath), onOpenSession = onOpenSession)
            },
            onStartMultiSelect = {
                viewModel.enterMultiSelect(target)
            }
        )
    }

    createFileDialogState?.let { (parentDir, initialTemplate) ->
        CreateFileWithTemplateDialog(
            initialTemplate = initialTemplate,
            targetDirLabel = parentDir.ifBlank { uiState.project?.name ?: "root" },
            existingSiblingNames = viewModel.getSiblingNames(parentDir),
            onDismiss = { createFileDialogState = null },
            onCreate = { fileName, template ->
                viewModel.createFileInDir(parentDir, fileName, template)
                createFileDialogState = null
            }
        )
    }

    createFolderParentDir?.let { parentDir ->
        ValidatedEntryNameDialog(
            title = "Create Folder",
            label = "Folder name",
            initialValue = "",
            existingSiblingNames = viewModel.getSiblingNames(parentDir),
            targetDirLabel = parentDir.ifBlank { uiState.project?.name ?: "root" },
            onDismiss = { createFolderParentDir = null },
            onConfirm = { folderName ->
                viewModel.createFolderInDir(parentDir, folderName)
                createFolderParentDir = null
            }
        )
    }

    renameTarget?.let { target ->
        val parentDir = target.relativePath.substringBeforeLast('/', "")
        ValidatedEntryNameDialog(
            title = "Rename Entry",
            label = "New name",
            initialValue = target.name,
            existingSiblingNames = viewModel.getSiblingNames(parentDir),
            currentName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                viewModel.renameNode(target, newName)
                renameTarget = null
            }
        )
    }

    if (deleteTargets.isNotEmpty()) {
        DeleteItemsConfirmDialog(
            targets = deleteTargets,
            folderItemCounts = uiState.folderItemCountsForDelete,
            onDismiss = { deleteTargets = emptyList() },
            onConfirm = {
                viewModel.deleteEntriesWithUndo(deleteTargets)
                deleteTargets = emptyList()
            }
        )
    }

    if (moveSourcePaths.isNotEmpty()) {
        MoveToFolderDialog(
            projectName = uiState.project?.name ?: "Project",
            allFolderPaths = uiState.availableMoveFolders,
            disallowedSourcePaths = moveSourcePaths.toSet(),
            onDismiss = { moveSourcePaths = emptyList() },
            onSelectDestination = { dest ->
                viewModel.moveEntriesTo(moveSourcePaths, dest)
                moveSourcePaths = emptyList()
            }
        )
    }

    uiState.pendingConflictDestName?.let { destName ->
        ConflictResolutionDialog(
            destName = destName,
            onResolve = { resolution, applyToAll ->
                viewModel.resolvePasteConflict(resolution, applyToAll)
            }
        )
    }

    uiState.propertiesSummary?.let { summary ->
        EntryPropertiesDialog(
            summary = summary,
            onDismiss = viewModel::dismissProperties
        )
    }

    val batchProgress = uiState.batchProgress
    if (uiState.batchProgressTitle != null && batchProgress != null) {
        BatchFileOpProgressDialog(
            title = uiState.batchProgressTitle.orEmpty(),
            progress = batchProgress,
            onCancel = viewModel::cancelBatchOperation
        )
    }

    if (uiState.pendingCloseTabPaths.isNotEmpty()) {
        val dirtyNames = uiState.openTabs
            .filter { it.relativePath in uiState.pendingCloseTabPaths && it.isModified }
            .map { it.fileNode.name }
        AlertDialog(
            onDismissRequest = viewModel::dismissClosePendingTabs,
            shape = RoundedCornerShape(IdeDimensions.SheetCorner),
            containerColor = ide.popupBg,
            title = { Text("Unsaved changes", color = ide.text, style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = if (dirtyNames.size == 1) "Save your edits to '${dirtyNames.first()}' before closing?"
                    else "Save unsaved changes in ${dirtyNames.size} tabs before closing?",
                    color = ide.text
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.confirmClosePendingTabs(saveBeforeClosing = false) }
                ) { Text("Discard", color = ide.error) }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = viewModel::dismissClosePendingTabs) { Text("Cancel", color = ide.muted) }
                    Button(
                        onClick = { viewModel.confirmClosePendingTabs(saveBeforeClosing = true) },
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Save") }
                }
            }
        )
    }

    uiState.diffDialogData?.let { (filePath, before, after) ->
        CodeDiffDialog(
            title = "Changes in ${filePath.substringAfterLast('/')}",
            filePath = filePath,
            beforeContent = before,
            afterContent = after,
            onDismiss = viewModel::dismissDiffDialog
        )
    }

    searchEverywhereScope?.let { initialScope ->
        val openSymbols = remember(uiState.openTabs) { viewModel.openTabsOutlineSymbols() }
        val quickActions = remember(activeTab, uiState.showHiddenFiles, uiState.editorWordWrap, runConfigLabel, uiState.isRunActive) {
            buildList {
                add(SearchEverywhereAction("run_selected", "Run '$runConfigLabel'", "Execute active run configuration") {
                    launchSelectedRunConfig()
                })
                add(SearchEverywhereAction("run_configs", "Edit Run Configurations", "Select or configure run targets") {
                    showRunConfigDialog = true
                })
                add(SearchEverywhereAction("find_files", "Find in files", "Search text across the project") {
                    findInFilesReplaceMode = false
                })
                add(SearchEverywhereAction("replace_files", "Replace in files", "Bulk find and replace across project") {
                    findInFilesReplaceMode = true
                })
                add(SearchEverywhereAction("open_terminal", "Open Terminal", "Toggle built-in IDE terminal") {
                    toggleBottomTab(IdeBottomToolTab.TERMINAL)
                })
                add(SearchEverywhereAction("open_problems", "Show Problems", "Inspect errors and warnings across project") {
                    toggleBottomTab(IdeBottomToolTab.PROBLEMS)
                })
                add(SearchEverywhereAction("open_git", "Open Git Panel", "Inspect modified files and sync with GitHub") {
                    toggleBottomTab(IdeBottomToolTab.GIT)
                })
                if (activeTab != null) {
                    if (activeTab.isModified && !activeTab.isReadOnlyLocked) {
                        add(SearchEverywhereAction("save_file", "Save ${activeTab.fileNode.name}", "Write unsaved edits to disk") {
                            viewModel.saveOpenFile(closeAfterSave = false)
                        })
                    }
                    add(SearchEverywhereAction("goto_line", "Go to line", "Jump to a line in ${activeTab.fileNode.name}") {
                        dispatchEditorCommand(EditorMenuCommand.GO_TO_LINE)
                    })
                    add(SearchEverywhereAction("structure", "Code structure", "Jump to symbols in ${activeTab.fileNode.name}") {
                        showOutlineSheet = true
                    })
                    add(SearchEverywhereAction("local_history", "Local history", "View or restore snapshots of ${activeTab.fileNode.name}") {
                        viewModel.loadLocalHistoryForActiveTab()
                        showLocalHistorySheet = true
                    })
                    add(SearchEverywhereAction("word_wrap", "Toggle word wrap", if (uiState.editorWordWrap) "Currently on" else "Currently off") {
                        viewModel.toggleWordWrap()
                    })
                }
                add(SearchEverywhereAction("toggle_ignored", if (uiState.showHiddenFiles) "Hide ignored folders" else "Show ignored folders", ".git, build, node_modules, .gradle") {
                    viewModel.toggleShowHiddenFiles()
                })
                add(SearchEverywhereAction("open_terminal", "Open in Terminal", "Launch terminal in project directory") {
                    openTerminalIn(null)
                })
                add(SearchEverywhereAction("project_info", "Project info", "View project metadata and configuration") {
                    onOpenProjectInfo(uiState.activeProjectId)
                })
                add(SearchEverywhereAction("project_sessions", "Project sessions", "Open ATON tool window") {
                    activeBottomTab = IdeBottomToolTab.ATON
                })
                add(SearchEverywhereAction("github", "GitHub", "Open GitHub integration") {
                    onOpenGitHub()
                })
                add(SearchEverywhereAction("settings", "Settings", "Open application settings") {
                    onOpenSettings()
                })
            }
        }
        SearchEverywhereDialog(
            query = uiState.searchEverywhereQuery,
            results = uiState.searchEverywhereResults,
            openSymbols = openSymbols,
            actions = quickActions,
            textResults = uiState.searchEverywhereTextResults,
            isSearchingText = uiState.searchEverywhereSearchingText,
            includeIgnored = uiState.searchEverywhereIncludeIgnored,
            onToggleIncludeIgnored = viewModel::toggleSearchEverywhereIncludeIgnored,
            onQueryChange = viewModel::refreshSearchEverywhere,
            onSearchText = viewModel::runSearchEverywhereText,
            onSelectFile = { node -> viewModel.openFile(node, asPreview = false) },
            onSelectLine = viewModel::openFileAtLine,
            initialScope = initialScope,
            onDismiss = { searchEverywhereScope = null }
        )
    }

    findInFilesReplaceMode?.let { replaceMode ->
        FindReplaceInFilesDialog(
            initialReplaceMode = replaceMode,
            query = uiState.findInFilesQuery,
            replaceText = uiState.findInFilesReplaceText,
            fileFilterGlobs = uiState.findInFilesFilter,
            scope = uiState.findInFilesScope,
            directoryScopePath = uiState.findInFilesDirectory,
            matchCase = uiState.findInFilesMatchCase,
            wholeWord = uiState.findInFilesWholeWord,
            isRegex = uiState.findInFilesRegex,
            isSearching = uiState.findInFilesScanning,
            scannedCount = uiState.findInFilesScannedCount,
            results = uiState.findInFilesResults,
            skippedIgnoredCount = uiState.findInFilesSkippedIgnoredCount,
            errorMessage = uiState.findInFilesError,
            onQueryChange = viewModel::updateFindInFilesQuery,
            onReplaceTextChange = viewModel::updateFindInFilesReplaceText,
            onFileFilterChange = viewModel::updateFindInFilesFilter,
            onScopeChange = viewModel::updateFindInFilesScope,
            onDirectoryScopeChange = viewModel::updateFindInFilesDirectory,
            onToggleMatchCase = viewModel::toggleFindInFilesMatchCase,
            onToggleWholeWord = viewModel::toggleFindInFilesWholeWord,
            onToggleRegex = viewModel::toggleFindInFilesRegex,
            onRunSearch = viewModel::runFindInFiles,
            onReplaceInFiles = viewModel::replaceAllInFoundFiles,
            onLoadContextLines = { relPath, ln -> viewModel.loadFileContextPreview(relPath, ln, radius = 2) },
            onOpenMatch = viewModel::openFileAtLine,
            onDismiss = { findInFilesReplaceMode = null }
        )
    }

    if (showOutlineSheet && activeTab != null) {
        val symbols = remember(activeTab.relativePath, activeTab.content) {
            viewModel.parseActiveTabOutline()
        }
        CodeStructureBottomSheet(
            fileName = activeTab.fileNode.name,
            symbols = symbols,
            onJumpToLine = viewModel::jumpActiveEditorToLine,
            onDismiss = { showOutlineSheet = false }
        )
    }

    if (showLocalHistorySheet && activeTab != null) {
        LocalHistoryBottomSheet(
            fileName = activeTab.fileNode.name,
            currentContent = activeTab.content,
            snapshots = uiState.localHistorySnapshots,
            onLoadSnapshotContent = viewModel::loadLocalHistorySnapshotContent,
            onRestoreContent = viewModel::restoreLocalHistoryContent,
            onDismiss = { showLocalHistorySheet = false }
        )
    }

    if (showRunConfigDialog) {
        RunConfigurationsDialog(
            configs = uiState.runConfigs,
            selectedConfigId = uiState.selectedRunConfig?.id,
            onSelectConfig = viewModel::selectRunConfig,
            onRunSelected = { launchSelectedRunConfig() },
            onAddCustomConfig = { name, cmd, workDir, target ->
                viewModel.addCustomRunConfig(
                    name = name,
                    command = cmd,
                    workingDirRelPath = workDir,
                    targetType = target
                )
            },
            onDeleteCustomConfig = viewModel::deleteCustomRunConfig,
            onDismiss = { showRunConfigDialog = false }
        )
    }

    uiState.pendingTerminalApproval?.let { req ->
        IdeTerminalApprovalDialog(
            request = req,
            onDecision = viewModel::resolveTerminalApproval
        )
    }
    }
}

@Composable
private fun IdeTabletToolRail(
    isProjectOpen: Boolean,
    isFindOpen: Boolean,
    isStructureOpen: Boolean,
    activeBottomTab: IdeBottomToolTab?,
    problemsCount: Int,
    gitChangesCount: Int,
    isRunActive: Boolean,
    onToggleProject: () -> Unit,
    onOpenFind: () -> Unit,
    onToggleStructure: () -> Unit,
    onToggleBottomTab: (IdeBottomToolTab) -> Unit
) {
    val ide = IdeColors.current()
    Column(
        modifier = Modifier
            .width(50.dp)
            .fillMaxHeight()
            .background(ide.panelBg)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IdeRailButton(
            icon = Icons.Rounded.Folder,
            label = "Project",
            selected = isProjectOpen,
            onClick = onToggleProject,
            testTag = "rail_project_button"
        )
        IdeRailButton(
            icon = Icons.Rounded.Search,
            label = "Search",
            selected = isFindOpen,
            onClick = onOpenFind,
            testTag = "rail_search_button"
        )
        IdeRailButton(
            icon = Icons.Rounded.ViewList,
            label = "Structure",
            selected = isStructureOpen,
            onClick = onToggleStructure,
            testTag = "rail_structure_button"
        )
        IdeRailButton(
            icon = Icons.Rounded.AccountTree,
            label = if (gitChangesCount > 0) "Git ($gitChangesCount)" else "Git",
            selected = activeBottomTab == IdeBottomToolTab.GIT,
            badgeCount = gitChangesCount,
            badgeColor = ide.gitModified,
            onClick = { onToggleBottomTab(IdeBottomToolTab.GIT) },
            testTag = "rail_git_button"
        )
        IdeRailButton(
            icon = Icons.Rounded.AutoAwesome,
            label = "ATON",
            selected = activeBottomTab == IdeBottomToolTab.ATON,
            onClick = { onToggleBottomTab(IdeBottomToolTab.ATON) },
            testTag = "rail_aton_button"
        )
        Spacer(modifier = Modifier.weight(1f))
        IdeRailButton(
            icon = Icons.Rounded.PlayArrow,
            label = "Run",
            selected = activeBottomTab == IdeBottomToolTab.RUN,
            showActiveDot = isRunActive,
            activeDotColor = ide.ok,
            onClick = { onToggleBottomTab(IdeBottomToolTab.RUN) },
            testTag = "rail_run_button"
        )
        IdeRailButton(
            icon = Icons.Rounded.ErrorOutline,
            label = if (problemsCount > 0) "Problems ($problemsCount)" else "Problems",
            selected = activeBottomTab == IdeBottomToolTab.PROBLEMS,
            badgeCount = problemsCount,
            badgeColor = ide.error,
            onClick = { onToggleBottomTab(IdeBottomToolTab.PROBLEMS) },
            testTag = "rail_problems_button"
        )
        IdeRailButton(
            icon = Icons.Rounded.Terminal,
            label = "Terminal",
            selected = activeBottomTab == IdeBottomToolTab.TERMINAL,
            onClick = { onToggleBottomTab(IdeBottomToolTab.TERMINAL) },
            testTag = "rail_terminal_button"
        )
    }
}

@Composable
private fun IdeRailButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    badgeCount: Int = 0,
    badgeColor: Color = Color.Unspecified,
    showActiveDot: Boolean = false,
    activeDotColor: Color = Color.Unspecified,
    onClick: () -> Unit,
    testTag: String
) {
    val ide = IdeColors.current()
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) ide.selection else Color.Transparent,
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) ide.accentTextLight else ide.muted,
                modifier = Modifier.size(19.dp)
            )
            if (badgeCount > 0) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-5).dp, y = 5.dp)
                        .clip(CircleShape)
                        .background(badgeColor)
                        .padding(horizontal = 4.dp, vertical = 0.5.dp)
                ) {
                    Text(
                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                        fontSize = 8.sp,
                        lineHeight = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            } else if (showActiveDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-7).dp, y = 7.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(activeDotColor)
                )
            }
        }
    }
}

@Composable
private fun IdeTabletStructurePane(
    fileName: String?,
    symbols: List<OutlineSymbol>,
    onJumpToLine: (Int) -> Unit,
    onClosePane: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    Column(
        modifier = modifier.background(ide.panelBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (fileName != null) {
                    FileTypeIcon(name = fileName, size = 15.dp)
                }
                Text(
                    text = "Structure",
                    style = IdeTypography.toolbarTitle.copy(fontSize = 13.sp),
                    color = ide.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onClosePane,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Hide Structure pane",
                    tint = ide.muted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        HorizontalDivider(color = ide.border)
        if (fileName == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Open a file to inspect its symbols.",
                    style = IdeTypography.tabs.copy(fontSize = 12.sp),
                    color = ide.muted
                )
            }
        } else if (symbols.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No outline symbols found in $fileName.",
                    style = IdeTypography.tabs.copy(fontSize = 12.sp),
                    color = ide.muted
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 6.dp, horizontal = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(symbols, key = { "${it.lineNumber}_${it.name}_${it.kind}" }) { sym ->
                    val kindBadgeColor = when (sym.kind.lowercase()) {
                        "class", "interface", "object", "type", "tag" -> ide.warning
                        "fun", "fn", "function", "def", "method", "call" -> ide.accentTextLight
                        "val", "var", "const", "let", "key", "prop", "field" -> ide.symbolBadge
                        else -> ide.ok
                    }
                    val badgeChar = sym.kind.trim().firstOrNull()?.uppercase() ?: "S"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onJumpToLine(sym.lineNumber) }
                            .padding(start = (8 + sym.depth * 10).dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(kindBadgeColor.copy(alpha = 0.22f))
                            ) {
                                Text(
                                    text = badgeChar,
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = kindBadgeColor
                                )
                            }
                            Text(
                                text = sym.name,
                                style = AtonMonoTypography.small,
                                color = ide.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = sym.kind,
                            style = IdeTypography.statusBar,
                            color = ide.muted
                        )
                    }
                }
            }
        }
    }
}
