package com.atoncode.app.feature.projects

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Refresh
import android.content.Intent
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.LoadingIndicator
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.FileNode
import com.atoncode.app.domain.model.FileSortOrder
import com.atoncode.app.feature.editor.CodeEditorPane
import com.atoncode.app.feature.editor.FilePreviewPane

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectBrowserScreen(
    viewModel: ProjectBrowserViewModel,
    onBack: () -> Unit,
    onOpenProjectInfo: (String) -> Unit,
    onOpenSession: (String) -> Unit = {},
    onOpenTerminal: (projectId: String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    var showCreateFileDialog by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showProjectSwitcher by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showDeleteProjectDialog by remember { mutableStateOf(false) }
    var deleteWithFiles by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileNode?>(null) }
    var deleteTarget by remember { mutableStateOf<FileNode?>(null) }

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

    fun handleBackPress() {
        if (uiState.openFileReadResult != null) {
            if (uiState.isEditingModified) {
                showDiscardDialog = true
            } else {
                viewModel.closeOpenFile()
            }
        } else if (!viewModel.navigateUp()) {
            onBack()
        }
    }

    BackHandler(enabled = uiState.openFileReadResult != null || uiState.currentPath.isNotEmpty()) {
        handleBackPress()
    }

    val openReadResult = uiState.openFileReadResult

    Scaffold(
        modifier = modifier.fillMaxSize(),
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
                    if (openReadResult != null) {
                        Column {
                            Text(
                                text = buildString {
                                    append(openReadResult.node.name)
                                    if (uiState.isEditingModified) append(" ●")
                                },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = openReadResult.node.relativePath,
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
                                        text = if (uiState.currentPath.isEmpty()) "/" else "/${uiState.currentPath}",
                                        style = MaterialTheme.typography.labelSmall,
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
                    if (openReadResult != null) {
                        if (uiState.isEditMode) {
                            IconButton(
                                onClick = {
                                    if (uiState.isEditingModified) showDiscardDialog = true
                                    else viewModel.closeOpenFile()
                                }
                            ) {
                                Icon(Icons.Rounded.Visibility, contentDescription = "Close editor")
                            }
                        }
                    } else {
                        IconButton(onClick = { viewModel.setSearchMode(!uiState.isSearchMode) }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search project files")
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.Rounded.Sort, contentDescription = "Sort files")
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
                        IconButton(onClick = { showCreateFileDialog = true }) {
                            Icon(Icons.Rounded.NoteAdd, contentDescription = "Create file")
                        }
                        IconButton(onClick = { showCreateFolderDialog = true }) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Create folder")
                        }
                        uiState.project?.let { proj ->
                            IconButton(
                                onClick = { onOpenTerminal(proj.id) },
                                modifier = Modifier.testTag("explorer_terminal_button")
                            ) {
                                Icon(Icons.Rounded.Terminal, contentDescription = "Open Terminal")
                            }
                            IconButton(onClick = { onOpenProjectInfo(proj.id) }) {
                                Icon(Icons.Rounded.Info, contentDescription = "Project information")
                            }
                        }
                        IconButton(onClick = viewModel::refresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (openReadResult != null) {
                if (uiState.isEditMode) {
                    CodeEditorPane(
                        fileKey = openReadResult.node.uriString,
                        fileName = openReadResult.node.name,
                        extension = openReadResult.node.extension,
                        content = uiState.editorContent,
                        isModified = uiState.isEditingModified,
                        historyManager = viewModel.historyManager,
                        onContentChange = viewModel::updateEditorContent,
                        onSave = { viewModel.saveOpenFile(closeAfterSave = false) }
                    )
                } else {
                    FilePreviewPane(
                        readResult = openReadResult,
                        onSwitchToEdit = viewModel::enterEditMode
                    )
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
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                            .testTag("explorer_search_input")
                                    )
                                }

                                // Breadcrumbs
                                if (!uiState.isSearchMode) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = MaterialTheme.shapes.extraSmall,
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.clickable { viewModel.navigateToDirectory("") }
                                        ) {
                                            Text(
                                                text = "root",
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        val segments = uiState.currentPath.split('/').filter { it.isNotEmpty() }
                                        segments.forEachIndexed { index, segment ->
                                            Text("/", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            val targetPath = segments.take(index + 1).joinToString("/")
                                            Surface(
                                                shape = MaterialTheme.shapes.extraSmall,
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                modifier = Modifier.clickable { viewModel.navigateToDirectory(targetPath) }
                                            ) {
                                                Text(
                                                    text = segment,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                val displayList = if (uiState.isSearchMode && uiState.searchQuery.trim().length >= 2) {
                                    uiState.searchResults
                                } else {
                                    uiState.entries
                                }

                                when {
                                    uiState.isLoading -> LoadingIndicator("Reading directory…")
                                    uiState.isPermissionRevoked -> {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            EmptyState(
                                                icon = Icons.Rounded.LockReset,
                                                title = "Folder Access Revoked",
                                                subtitle = uiState.errorMessage ?: "Please re-grant folder access via Storage Access Framework.",
                                                actionLabel = "Re-grant Folder Access",
                                                onAction = { regrantLauncher.launch(null) },
                                                testTag = "permission_revoked_state"
                                            )
                                        }
                                    }
                                    uiState.errorMessage != null -> {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            EmptyState(
                                                icon = Icons.Rounded.Folder,
                                                title = "Unable to open folder",
                                                subtitle = uiState.errorMessage ?: "Access failed.",
                                                actionLabel = "Retry",
                                                onAction = viewModel::refresh
                                            )
                                        }
                                    }
                                    displayList.isEmpty() -> {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            EmptyState(
                                                icon = Icons.Rounded.Folder,
                                                title = if (uiState.isSearchMode) "No matching files" else "Folder is empty",
                                                subtitle = if (uiState.isSearchMode) {
                                                    "Try another file or folder name."
                                                } else {
                                                    "Create a new file or subdirectory using the toolbar actions."
                                                }
                                            )
                                        }
                                    }
                                    else -> {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            items(displayList, key = { it.uriString }) { node ->
                                                FileEntryRow(
                                                    node = node,
                                                    showRelativePath = uiState.isSearchMode,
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
                                                    onRename = { renameTarget = node },
                                                    onDelete = { deleteTarget = node }
                                                )
                                            }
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
                                                    .clickable { onOpenSession(session.id) },
                                                shape = MaterialTheme.shapes.small,
                                                color = MaterialTheme.colorScheme.surface,
                                                border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder)
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = session.title,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Text(
                                                            text = session.agentMode,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary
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
                                        com.atoncode.app.core.ui.components.SettingsCard(title = "Workspace Details") {
                                            com.atoncode.app.core.ui.components.SettingsItemRow(
                                                title = "Workspace Location",
                                                subtitle = proj.displayPath
                                            )
                                            com.atoncode.app.core.ui.components.SettingsItemRow(
                                                title = "Total Files",
                                                subtitle = "${uiState.totalIndexedCount} indexed files"
                                            )
                                            com.atoncode.app.core.ui.components.SettingsItemRow(
                                                title = "Total Size",
                                                subtitle = ProjectFileManager.formatFileSize(uiState.totalSizeBytes)
                                            )
                                            com.atoncode.app.core.ui.components.SettingsItemRow(
                                                title = "Git Branch",
                                                subtitle = uiState.gitBranch ?: "Not a git repository"
                                            )
                                            if (proj.templateType.isNotBlank()) {
                                                com.atoncode.app.core.ui.components.SettingsItemRow(
                                                    title = "Template",
                                                    subtitle = proj.templateType
                                                )
                                            }
                                            com.atoncode.app.core.ui.components.SettingsItemRow(
                                                title = "Storage Type",
                                                subtitle = if (proj.treeUri.isNotBlank()) "Storage Access Framework (SAF)" else "Local Workspace Storage",
                                                showDivider = false
                                            )
                                        }
                                    }

                                    item {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            com.atoncode.app.core.ui.components.PrimaryButton(
                                                text = "Open Terminal Here",
                                                onClick = { onOpenTerminal(proj.id) },
                                                modifier = Modifier.fillMaxWidth(),
                                                leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                            )
                                            com.atoncode.app.core.ui.components.SecondaryButton(
                                                text = "Export ZIP Archive",
                                                onClick = {
                                                    exportZipLauncher.launch("${proj.name}.zip")
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                            )
                                            androidx.compose.material3.OutlinedButton(
                                                onClick = { showDeleteProjectDialog = true },
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                                    contentColor = MaterialTheme.colorScheme.error
                                                )
                                            ) {
                                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Delete Project")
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

    if (showCreateFileDialog) {
        NameInputDialog(
            title = "Create File",
            label = "File name (e.g. Main.kt)",
            initial = "",
            onDismiss = { showCreateFileDialog = false },
            onConfirm = {
                viewModel.createFile(it)
                showCreateFileDialog = false
            }
        )
    }

    if (showCreateFolderDialog) {
        NameInputDialog(
            title = "Create Folder",
            label = "Folder name",
            initial = "",
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = {
                viewModel.createFolder(it)
                showCreateFolderDialog = false
            }
        )
    }

    renameTarget?.let { target ->
        NameInputDialog(
            title = "Rename Entry",
            label = "New name",
            initial = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = {
                viewModel.renameNode(target, it)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete '${target.name}'?") },
            text = { Text("This permanently deletes '${target.relativePath}' from device storage.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteNode(target)
                        deleteTarget = null
                    }
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Unsaved Changes") },
            text = { Text("Save your edits to '${openReadResult?.node?.name}' before closing?") },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        viewModel.closeOpenFile()
                    }
                ) { Text("Discard", color = MaterialTheme.colorScheme.error) }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { showDiscardDialog = false }) { Text("Cancel") }
                    TextButton(
                        onClick = {
                            showDiscardDialog = false
                            viewModel.saveOpenFile(closeAfterSave = true)
                        }
                    ) { Text("Save") }
                }
            }
        )
    }

    if (showDeleteProjectDialog) {
        val proj = uiState.project
        AlertDialog(
            onDismissRequest = { showDeleteProjectDialog = false },
            title = { Text("Delete Project '${proj?.name}'?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Removes this project from ATON CODE.")
                    if (proj != null && proj.treeUri.isBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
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
                TextButton(
                    onClick = {
                        showDeleteProjectDialog = false
                        viewModel.deleteProject(deleteWithFiles) {
                            onBack()
                        }
                    }
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteProjectDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun iconForFileNode(node: FileNode): ImageVector {
    if (node.isDirectory) return Icons.Rounded.Folder
    return when (node.extension.lowercase()) {
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "go", "rs", "c", "cpp", "cc", "h", "hpp", "php" -> Icons.Rounded.Code
        "json", "yaml", "yml", "xml", "toml", "sql" -> Icons.Rounded.DataObject
        "sh", "bat" -> Icons.Rounded.Terminal
        "png", "jpg", "jpeg", "webp", "gif", "svg" -> Icons.Rounded.Image
        else -> Icons.Rounded.Description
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
            .clickable(onClick = onClick)
            .testTag("file_entry_${node.relativePath}"),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, atonColors.subtleBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = iconForFileNode(node),
                contentDescription = null,
                tint = when {
                    node.isDirectory -> MaterialTheme.colorScheme.primary
                    node.extension.lowercase() in ProjectStorageOperations.BINARY_EXTENSIONS -> atonColors.mutedText
                    else -> MaterialTheme.colorScheme.secondary
                },
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = buildString {
                    if (showRelativePath) append("${node.relativePath} • ")
                    if (!node.isDirectory) {
                        if (node.extension.isNotBlank()) append("${node.extension.uppercase()} • ")
                        append(ProjectFileManager.formatFileSize(node.sizeBytes))
                    } else {
                        append("Folder")
                    }
                    if (modifiedText.isNotBlank()) append(" • $modifiedText")
                    if (!node.canRead) append(" • Inaccessible")
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (node.canRead) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "File options", modifier = Modifier.size(18.dp))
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

@Composable
private fun NameInputDialog(
    title: String,
    label: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value.trim()) },
                enabled = value.isNotBlank()
            ) { Text("Confirm") }
        }
    )
}
