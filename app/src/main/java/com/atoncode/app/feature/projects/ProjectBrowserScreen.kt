package com.atoncode.app.feature.projects

import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.files.NewFileTemplate
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.LoadingIndicator
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.components.SecondaryButton
import com.atoncode.app.core.ui.components.SettingsCard
import com.atoncode.app.core.ui.components.SettingsItemRow
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSizeMode
import com.atoncode.app.domain.model.FileSortOrder
import com.atoncode.app.feature.editor.CodeDiffDialog
import com.atoncode.app.feature.editor.CodeEditorPane
import com.atoncode.app.feature.editor.FilePreviewPane
import kotlinx.coroutines.launch
import java.net.URLConnection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectBrowserScreen(
    viewModel: ProjectBrowserViewModel,
    onBack: () -> Unit,
    onOpenProjectInfo: (String) -> Unit,
    onOpenSession: (String) -> Unit = {},
    onOpenInTermux: (workDir: String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val treeListState = rememberLazyListState()
    val drawerTreeListState = rememberLazyListState()
    var contextSheetTarget by remember { mutableStateOf<FileNode?>(null) }
    var createFileDialogState by remember { mutableStateOf<Pair<String, NewFileTemplate>?>(null) }
    var createFolderParentDir by remember { mutableStateOf<String?>(null) }
    var showProjectSwitcher by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showDeleteProjectDialog by remember { mutableStateOf(false) }
    var deleteWithFiles by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileNode?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileNode>>(emptyList()) }
    var moveSourcePaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var exportBatchZipPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var showOutlineSheet by remember { mutableStateOf(false) }
    var showLocalHistorySheet by remember { mutableStateOf(false) }
    var showSearchEverywhereDialog by remember { mutableStateOf(false) }
    var findInFilesReplaceMode by remember { mutableStateOf<Boolean?>(null) }
    var treeWidthDp by remember { mutableFloatStateOf(290f) }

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

    fun handleBackPress() {
        if (uiState.isMultiSelectMode) {
            viewModel.exitMultiSelect()
            return
        }
        if (drawerState.isOpen) {
            coroutineScope.launch { drawerState.close() }
            return
        }
        val currentTab = uiState.activeTab
        if (currentTab != null) {
            viewModel.requestCloseTab(currentTab.relativePath)
        } else if (!viewModel.navigateUp()) {
            onBack()
        }
    }

    BackHandler(
        enabled = uiState.isMultiSelectMode ||
            drawerState.isOpen ||
            uiState.activeTab != null ||
            uiState.currentPath.isNotEmpty()
    ) {
        handleBackPress()
    }

    val openReadResult = uiState.openFileReadResult
    val activeTab = uiState.activeTab

    @Composable
    fun RenderProjectTree(
        listState: LazyListState = treeListState,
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
                    recentFiles = uiState.recentFiles,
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
                    onToggleSelectNode = viewModel::toggleSelectNode,
                    onShowMoreInFolder = viewModel::showMoreInFolder
                )
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 720.dp
        val density = LocalDensity.current

        val mainScaffold: @Composable () -> Unit = {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = { handleBackPress() },
                        modifier = Modifier.testTag("explorer_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    if (activeTab != null) {
                        Column {
                            Text(
                                text = buildString {
                                    append(activeTab.fileNode.name)
                                    if (activeTab.isModified) append(" ●")
                                },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeTab.relativePath,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Box {
                            Row(
                                modifier = Modifier.clickable {
                                    if (uiState.allProjects.size > 1) showProjectSwitcher = true
                                },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = uiState.project?.name ?: "Project Explorer",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (uiState.allProjects.size > 1) {
                                            Icon(
                                                Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = "Switch project",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = buildString {
                                            uiState.gitBranch?.takeIf { it.isNotBlank() }?.let {
                                                append(it)
                                                append(" · ")
                                            }
                                            append("${uiState.totalIndexedCount} files · ${uiState.projectSessions.size} sessions")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showProjectSwitcher,
                                onDismissRequest = { showProjectSwitcher = false }
                            ) {
                                uiState.allProjects.forEach { proj ->
                                    DropdownMenuItem(
                                        text = { Text(proj.name) },
                                        leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                        onClick = {
                                            showProjectSwitcher = false
                                            viewModel.switchProject(proj.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    if (!isWideScreen) {
                        IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    if (drawerState.isOpen) drawerState.close() else drawerState.open()
                                }
                            },
                            modifier = Modifier.testTag("explorer_project_drawer_button")
                        ) {
                            Icon(Icons.Rounded.AccountTree, contentDescription = "Project tool window")
                        }
                    }
                    if (activeTab != null) {
                        IconButton(
                            onClick = { viewModel.requestCloseTab(activeTab.relativePath) },
                            modifier = Modifier.testTag("editor_close_tab_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close tab")
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("explorer_overflow_button")
                        ) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More project actions")
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Go to file / Search everywhere") },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.refreshSearchEverywhere()
                                    showSearchEverywhereDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Find in files") },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    findInFilesReplaceMode = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Replace in files") },
                                leadingIcon = { Icon(Icons.Rounded.FindReplace, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    findInFilesReplaceMode = true
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("New file") },
                                leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.preloadSiblingNames(uiState.currentPath)
                                    createFileDialogState = uiState.currentPath to NewFileTemplate.EMPTY
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("New folder") },
                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.preloadSiblingNames(uiState.currentPath)
                                    createFolderParentDir = uiState.currentPath
                                }
                            )
                            if (activeTab == null) {
                                DropdownMenuItem(
                                    text = { Text(if (uiState.isSearchMode) "Close tree filter" else "Filter tree by name") },
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.setSearchMode(!uiState.isSearchMode)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (uiState.showHiddenFiles) "Hide ignored files" else "Show ignored files") },
                                leadingIcon = {
                                    Icon(
                                        if (uiState.showHiddenFiles) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.toggleShowHiddenFiles()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Sort (${uiState.sortOrder.label})") },
                                leadingIcon = { Icon(Icons.Rounded.Sort, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showSortMenu = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Reload from disk") },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.refresh()
                                }
                            )
                            uiState.project?.let { proj ->
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Project information") },
                                    leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenProjectInfo(proj.id)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export ZIP archive") },
                                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        exportZipLauncher.launch("${proj.name}.zip")
                                    }
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            FileSortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (uiState.sortOrder == order) "✓ ${order.label}" else order.label
                                        )
                                    },
                                    onClick = {
                                        showSortMenu = false
                                        viewModel.changeSortOrder(order)
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (openReadResult == null) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { viewModel.startNewSession(onOpenSession) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("explorer_new_session_button")
                        ) {
                            Icon(Icons.Rounded.AddComment, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("New session here")
                        }
                        FilledTonalButton(
                            onClick = { onOpenInTermux(uiState.project?.displayPath) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("explorer_termux_button")
                        ) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Termux")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isWideScreen) {
                Box(
                    modifier = Modifier
                        .width(treeWidthDp.dp)
                        .fillMaxHeight()
                ) {
                    RenderProjectTree()
                }
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { _, dragAmount ->
                                val deltaDp = with(density) { dragAmount.toDp().value }
                                treeWidthDp = (treeWidthDp + deltaDp).coerceIn(220f, 440f)
                            }
                        }
                ) {
                    VerticalDivider(
                        modifier = Modifier.align(Alignment.Center),
                        color = LocalAtonColors.current.subtleBorder
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                if (activeTab != null) {
                    Column(modifier = Modifier.fillMaxSize()) {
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
                                }
                            }
                        )
                        EditorBreadcrumbBar(
                            projectName = uiState.project?.name ?: "project",
                            relativePath = activeTab.relativePath,
                            onRevealFolderInTree = { targetFolder ->
                                viewModel.revealPathInTree(targetFolder)
                                if (!isWideScreen) {
                                    coroutineScope.launch { drawerState.open() }
                                }
                            },
                            onLocateCurrentFile = {
                                viewModel.locateOpenedFile()
                                if (!isWideScreen) {
                                    coroutineScope.launch { drawerState.open() }
                                }
                            }
                        )
                        HorizontalDivider(color = LocalAtonColors.current.subtleBorder.copy(alpha = 0.6f))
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
                                        onCursorOrScrollChange = viewModel::updateActiveTabCursorAndScroll
                                    )
                                }
                            }
                        }
                    }
                } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    androidx.compose.material3.PrimaryTabRow(
                        selectedTabIndex = uiState.selectedTab,
                        containerColor = MaterialTheme.colorScheme.background
                    ) {
                        androidx.compose.material3.Tab(
                            selected = uiState.selectedTab == 0,
                            onClick = { viewModel.selectTab(0) },
                            text = { Text("Files") }
                        )
                        androidx.compose.material3.Tab(
                            selected = uiState.selectedTab == 1,
                            onClick = { viewModel.selectTab(1) },
                            text = {
                                Text("Sessions${if (uiState.projectSessions.isNotEmpty()) " (${uiState.projectSessions.size})" else ""}")
                            }
                        )
                        androidx.compose.material3.Tab(
                            selected = uiState.selectedTab == 2,
                            onClick = { viewModel.selectTab(2) },
                            text = { Text("Info") }
                        )
                    }

                    when (uiState.selectedTab) {
                        0 -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (uiState.hasMoreFiles) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Showing first ${uiState.indexLimit} files · Large workspace",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            TextButton(
                                                onClick = viewModel::loadMoreFiles,
                                                modifier = Modifier.testTag("explorer_show_more_files")
                                            ) {
                                                Text("Show more")
                                            }
                                        }
                                    }
                                }

                                AnimatedVisibility(visible = uiState.isSearchMode) {
                                    OutlinedTextField(
                                        value = uiState.searchQuery,
                                        onValueChange = viewModel::updateSearchQuery,
                                        placeholder = { Text("Search files across project (min 2 chars)…") },
                                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                            .testTag("explorer_search_input")
                                    )
                                }

                                if (uiState.isSearchMode && uiState.searchQuery.trim().length >= 2) {
                                    val displayList = uiState.searchResults
                                    if (displayList.isEmpty()) {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            EmptyState(
                                                icon = Icons.Rounded.Folder,
                                                title = "No matching files",
                                                subtitle = "Try another file or folder name."
                                            )
                                        }
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            items(displayList, key = { it.uriString }) { node ->
                                                FileEntryRow(
                                                    node = node,
                                                    showRelativePath = true,
                                                    onClick = {
                                                        if (node.isDirectory) viewModel.navigateToDirectory(node.relativePath)
                                                        else viewModel.openFile(node)
                                                    },
                                                    onShare = if (!node.isDirectory) {
                                                        {
                                                            viewModel.prepareShareFile(node) { shareIntent ->
                                                                context.startActivity(Intent.createChooser(shareIntent, "Share ${node.name}"))
                                                            }
                                                        }
                                                    } else null,
                                                    onRename = {
                                                        viewModel.preloadSiblingNames(node.relativePath.substringBeforeLast('/', ""))
                                                        renameTarget = node
                                                    },
                                                    onDelete = {
                                                        viewModel.prepareDeleteCounts(listOf(node))
                                                        deleteTargets = listOf(node)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        EditorBreadcrumbBar(
                                            projectName = uiState.project?.name ?: "project",
                                            relativePath = uiState.currentPath,
                                            onRevealFolderInTree = { targetFolder ->
                                                viewModel.navigateToDirectory(targetFolder)
                                            }
                                        )
                                        HorizontalDivider(color = LocalAtonColors.current.subtleBorder.copy(alpha = 0.6f))
                                        Box(modifier = Modifier.weight(1f)) {
                                            RenderProjectTree()
                                        }
                                    }
                                }
                            }
                        }
                        1 -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Project Sessions (${uiState.projectSessions.size})",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    androidx.compose.material3.Button(
                                        onClick = { viewModel.startNewSession(onOpenSession) }
                                    ) {
                                        Icon(Icons.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("New Session")
                                    }
                                }

                                if (uiState.projectSessions.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        EmptyState(
                                            icon = Icons.Rounded.Code,
                                            title = "No active sessions",
                                            subtitle = "Start a session to let the AI coding agent work directly inside this project.",
                                            actionLabel = "Start AI Session",
                                            onAction = { viewModel.startNewSession(onOpenSession) }
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(uiState.projectSessions, key = { it.id }) { session ->
                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .clickable { onOpenSession(session.id) },
                                                shape = RoundedCornerShape(16.dp),
                                                color = MaterialTheme.colorScheme.surface
                                            ) {
                                                Column(modifier = Modifier.padding(14.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = session.title,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        StatusChip(
                                                            text = session.agentMode,
                                                            tone = StatusChipTone.INFO
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        text = session.lastActivitySummary,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        2 -> {
                            val proj = uiState.project
                            if (proj == null) {
                                LoadingIndicator("Loading project info…")
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    item {
                                        SettingsCard(title = "Workspace details") {
                                            SettingsItemRow(
                                                title = "Workspace location",
                                                subtitle = proj.displayPath
                                            )
                                            SettingsItemRow(
                                                title = "Total files",
                                                subtitle = "${uiState.totalIndexedCount} indexed files"
                                            )
                                            SettingsItemRow(
                                                title = "Total size",
                                                subtitle = ProjectFileManager.formatFileSize(uiState.totalSizeBytes)
                                            )
                                            SettingsItemRow(
                                                title = "Git branch",
                                                subtitle = uiState.gitBranch ?: "Not a git repository"
                                            )
                                            if (proj.templateType.isNotBlank()) {
                                                SettingsItemRow(
                                                    title = "Template",
                                                    subtitle = proj.templateType
                                                )
                                            }
                                            SettingsItemRow(
                                                title = "Storage type",
                                                subtitle = if (proj.treeUri.isNotBlank()) "Storage Access Framework (SAF)" else "Local Workspace Storage",
                                                showDivider = false
                                            )
                                        }
                                    }

                                    item {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            PrimaryButton(
                                                text = "Open in Termux here",
                                                onClick = { onOpenInTermux(proj.displayPath) },
                                                modifier = Modifier.fillMaxWidth(),
                                                testTag = "project_browser_open_termux",
                                                leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                            )
                                            SecondaryButton(
                                                text = "Export ZIP archive",
                                                onClick = {
                                                    exportZipLauncher.launch("${proj.name}.zip")
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                            )
                                            OutlinedButton(
                                                onClick = { showDeleteProjectDialog = true },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    contentColor = MaterialTheme.colorScheme.error
                                                )
                                            ) {
                                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Delete project")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        }
        }

        if (isWideScreen) {
            mainScaffold()
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = openReadResult != null || drawerState.isOpen,
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.width(308.dp)
                    ) {
                        RenderProjectTree(
                            listState = drawerTreeListState,
                            onFileOpened = {
                                coroutineScope.launch { drawerState.close() }
                            }
                        )
                    }
                },
                content = mainScaffold
            )
        }
    }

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
            onOpenInTermux = {
                viewModel.openDirectoryInTermux(target, onOpenInTermux)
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
            onResolve = viewModel::resolvePasteConflict
        )
    }

    uiState.propertiesSummary?.let { summary ->
        EntryPropertiesDialog(
            summary = summary,
            onDismiss = viewModel::dismissProperties
        )
    }

    if (uiState.batchProgressTitle != null && uiState.batchProgress != null) {
        BatchFileOpProgressDialog(
            title = uiState.batchProgressTitle.orEmpty(),
            progress = uiState.batchProgress!!,
            onCancel = viewModel::cancelBatchOperation
        )
    }

    if (uiState.pendingCloseTabPaths.isNotEmpty()) {
        val dirtyNames = uiState.openTabs
            .filter { it.relativePath in uiState.pendingCloseTabPaths && it.isModified }
            .map { it.fileNode.name }
        AlertDialog(
            onDismissRequest = viewModel::dismissClosePendingTabs,
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Unsaved changes", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    if (dirtyNames.size == 1) "Save your edits to '${dirtyNames.first()}' before closing?"
                    else "Save unsaved changes in ${dirtyNames.size} tabs before closing?"
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.confirmClosePendingTabs(saveBeforeClosing = false) }
                ) { Text("Discard", color = MaterialTheme.colorScheme.error) }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = viewModel::dismissClosePendingTabs) { Text("Cancel") }
                    Button(
                        onClick = { viewModel.confirmClosePendingTabs(saveBeforeClosing = true) },
                        shape = RoundedCornerShape(12.dp)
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

    if (showSearchEverywhereDialog) {
        SearchEverywhereDialog(
            query = uiState.searchEverywhereQuery,
            results = uiState.searchEverywhereResults,
            onQueryChange = viewModel::refreshSearchEverywhere,
            onSelectFile = { node -> viewModel.openFile(node, asPreview = false) },
            onDismiss = { showSearchEverywhereDialog = false }
        )
    }

    findInFilesReplaceMode?.let { replaceMode ->
        FindReplaceInFilesDialog(
            initialReplaceMode = replaceMode,
            query = uiState.findInFilesQuery,
            replaceText = uiState.findInFilesReplaceText,
            fileFilterGlobs = uiState.findInFilesFilter,
            matchCase = uiState.findInFilesMatchCase,
            wholeWord = uiState.findInFilesWholeWord,
            isRegex = uiState.findInFilesRegex,
            isSearching = uiState.findInFilesScanning,
            scannedCount = uiState.findInFilesScannedCount,
            results = uiState.findInFilesResults,
            errorMessage = uiState.findInFilesError,
            onQueryChange = viewModel::updateFindInFilesQuery,
            onReplaceTextChange = viewModel::updateFindInFilesReplaceText,
            onFileFilterChange = viewModel::updateFindInFilesFilter,
            onToggleMatchCase = viewModel::toggleFindInFilesMatchCase,
            onToggleWholeWord = viewModel::toggleFindInFilesWholeWord,
            onToggleRegex = viewModel::toggleFindInFilesRegex,
            onRunSearch = viewModel::runFindInFiles,
            onReplaceInFiles = viewModel::replaceAllInFoundFiles,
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

    if (showDeleteProjectDialog) {
        val proj = uiState.project
        AlertDialog(
            onDismissRequest = { showDeleteProjectDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Delete project '${proj?.name}'?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Removes this project from ATON CODE.")
                    if (proj != null && proj.treeUri.isBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { deleteWithFiles = !deleteWithFiles },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.Checkbox(
                                checked = deleteWithFiles,
                                onCheckedChange = { deleteWithFiles = it }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Also delete files from device storage",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteProjectDialog = false
                        viewModel.deleteProject(deleteWithFiles) {
                            onBack()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteProjectDialog = false }) { Text("Cancel") }
            }
        )
    }
}


@Composable
private fun FileEntryRow(
    node: FileNode,
    showRelativePath: Boolean,
    onClick: () -> Unit,
    onShare: (() -> Unit)?,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val atonColors = LocalAtonColors.current
    val modifiedText = remember(node.lastModified) {
        if (node.lastModified <= 0L) "" else DateUtils.getRelativeTimeSpanString(
            node.lastModified,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("file_entry_${node.relativePath}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TintedIconTile(
                icon = iconForFileNode(node),
                tint = tileTintForFileNode(node),
                size = 34.dp,
                iconSize = 18.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = buildString {
                    if (showRelativePath) append("${node.relativePath} · ")
                    if (!node.isDirectory) {
                        append(ProjectFileManager.formatFileSize(node.sizeBytes))
                    } else {
                        append("Folder")
                    }
                    if (modifiedText.isNotBlank()) append(" · $modifiedText")
                    if (!node.canRead) append(" · Inaccessible")
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (node.canRead) atonColors.mutedText else MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "File options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (onShare != null) {
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onShare()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}
