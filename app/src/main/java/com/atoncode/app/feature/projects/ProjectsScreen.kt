package com.atoncode.app.feature.projects

import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFolderUpload
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.components.ProjectCard
import com.atoncode.app.core.ui.components.SecondaryButton
import com.atoncode.app.core.ui.components.SectionLabel
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    viewModel: ProjectsViewModel,
    onOpenProjectBrowser: (String) -> Unit,
    onOpenProjectInfo: (String) -> Unit,
    onOpenImportProject: () -> Unit,
    onOpenSession: (String) -> Unit,
    onOpenTerminal: (projectId: String, workDir: String?) -> Unit = { _, _ -> },
    onOpenGitHub: () -> Unit = {},
    onOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showSearch by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showImportMenu by remember { mutableStateOf(false) }
    var showCopyImportDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<com.atoncode.app.core.database.ProjectEntity?>(null) }
    var removeTarget by remember { mutableStateOf<com.atoncode.app.core.database.ProjectEntity?>(null) }
    var zipExtractionProgress by remember { mutableStateOf<Int?>(null) }
    var localImportProgress by remember { mutableStateOf<com.atoncode.app.core.files.CopyProjectProgress?>(null) }
    var deleteWithFiles by remember { mutableStateOf(false) }
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            zipExtractionProgress = 0
            viewModel.importZipArchive(
                zipUri = uri,
                customName = "",
                onProgress = { count -> zipExtractionProgress = count },
                onImported = { imported ->
                    zipExtractionProgress = null
                    onOpenProjectBrowser(imported.id)
                },
                onError = { err ->
                    zipExtractionProgress = null
                    scope.launch {
                        snackbarHostState.showSnackbar(err)
                    }
                }
            )
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    if (onOpenDrawer != null) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("projects_drawer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Menu,
                                contentDescription = "Open navigation drawer"
                            )
                        }
                    }
                },
                title = {
                    Text(
                        text = "Projects",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                },
                actions = {
                    IconButton(
                        onClick = onOpenGitHub,
                        modifier = Modifier.testTag("projects_github_action")
                    ) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.Rounded.Code,
                            contentDescription = "Open GitHub Control Center"
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showImportMenu = true },
                            modifier = Modifier.testTag("import_project_action")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DriveFolderUpload,
                                contentDescription = "Import project"
                            )
                        }
                        DropdownMenu(
                            expanded = showImportMenu,
                            onDismissRequest = { showImportMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Import project (Copy folder / .zip)") },
                                leadingIcon = { Icon(Icons.Rounded.DriveFolderUpload, contentDescription = null) },
                                onClick = {
                                    showImportMenu = false
                                    showCopyImportDialog = true
                                },
                                modifier = Modifier.testTag("projects_import_copy_menu_item")
                            )
                            DropdownMenuItem(
                                text = { Text("Link External Folder (SAF)") },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                onClick = {
                                    showImportMenu = false
                                    onOpenImportProject()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Import ZIP Archive (.zip)") },
                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                                onClick = {
                                    showImportMenu = false
                                    zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
                                }
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            showSearch = !showSearch
                            if (!showSearch) viewModel.updateSearchQuery("")
                        },
                        modifier = Modifier.testTag("projects_search_toggle")
                    ) {
                        Icon(
                            imageVector = if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Search projects"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("create_project_fab"),
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("New project", style = MaterialTheme.typography.labelLarge) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedVisibility(visible = showSearch) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = viewModel::updateSearchQuery,
                    placeholder = { Text("Search projects by name, path, description…") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("projects_search_input")
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "workspace_summary_card") {
                    WorkspaceSummaryCard(
                        workspaceRootPath = uiState.workspaceRootPath,
                        isLimitedStorageMode = uiState.isLimitedStorageMode,
                        projectCount = uiState.allProjects.size,
                        totalFilesCount = uiState.allProjects.sumOf { it.fileCount }
                    )
                }

                if (uiState.filteredProjects.isEmpty()) {
                    item(key = "projects_empty_state") {
                        EmptyState(
                            icon = Icons.Rounded.FolderOpen,
                            title = if (uiState.searchQuery.isBlank()) "No project workspaces yet" else "No matching projects",
                            subtitle = if (uiState.searchQuery.isBlank()) {
                                "Create a new workspace or import an existing folder or ZIP archive."
                            } else {
                                "Try another search term."
                            },
                            actionLabel = if (uiState.searchQuery.isBlank()) "New project" else null,
                            onAction = { showCreateDialog = true },
                            testTag = "projects_empty_state",
                            modifier = Modifier.padding(top = 24.dp)
                        )
                    }
                } else {
                    if (uiState.searchQuery.isBlank() && uiState.recentProjects.isNotEmpty()) {
                        item(key = "recent_projects_strip") {
                            Column {
                                SectionLabel(text = "Recent")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(uiState.recentProjects, key = { "recent_${it.id}" }) { project ->
                                        RecentProjectChipCard(
                                            project = project,
                                            onClick = { onOpenProjectBrowser(project.id) }
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                SectionLabel(text = "All projects (${uiState.filteredProjects.size})")
                            }
                        }
                    }

                    items(uiState.filteredProjects, key = { it.id }) { project ->
                        var menuOpen by remember { mutableStateOf(false) }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            ProjectCard(
                                project = project,
                                sessionCount = uiState.sessionCountsByProjectId[project.id] ?: 0,
                                onClick = { onOpenProjectBrowser(project.id) },
                                onMoreClick = { menuOpen = true },
                                onStartSession = {
                                    viewModel.startSessionForProject(project, onOpenSession)
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 12.dp, end = 12.dp)
                            ) {
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Open in Terminal") },
                                        leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            onOpenTerminal(project.id, project.displayPath)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Project info") },
                                        leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            onOpenProjectInfo(project.id)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Rename / Edit") },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            renameTarget = project
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Remove", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            removeTarget = project
                                            deleteWithFiles = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateProjectDialog(
            viewModel = viewModel,
            onDismiss = { showCreateDialog = false },
            onCreate = { name, desc, template, createReadme, customUri ->
                showCreateDialog = false
                viewModel.createProject(name, desc, template, createReadme, customUri) { created ->
                    onOpenProjectBrowser(created.id)
                }
            }
        )
    }

    if (showCopyImportDialog) {
        var sourcePath by remember { mutableStateOf("") }
        var customName by remember { mutableStateOf("") }
        var skipGitObjects by remember { mutableStateOf(false) }

        val folderPathPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree()
        ) { uri ->
            if (uri != null) {
                sourcePath = com.atoncode.app.core.files.ProjectPathResolver.formatTreeUriDisplayPath(uri)
                if (customName.isBlank()) {
                    customName = com.atoncode.app.core.files.ProjectPathResolver.extractFolderName(sourcePath)
                }
            }
        }

        AlertDialog(
            onDismissRequest = { if (localImportProgress == null) showCopyImportDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Import project into workspace", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Copies a folder or .zip into ${uiState.workspaceRootPath} (skips build/, node_modules/, .gradle/).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SecondaryButton(
                        text = "Pick folder from device",
                        onClick = { folderPathPicker.launch(null) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sourcePath,
                        onValueChange = { sourcePath = it },
                        label = { Text("Source path or .zip file") },
                        placeholder = { Text("/storage/emulated/0/Download/my-app") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        textStyle = AtonMonoTypography.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("projects_import_source_path_input")
                    )
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("New project name (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { skipGitObjects = !skipGitObjects },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.Checkbox(
                            checked = skipGitObjects,
                            onCheckedChange = { skipGitObjects = it }
                        )
                        Text("Skip .git/objects history", style = MaterialTheme.typography.bodySmall)
                    }
                    localImportProgress?.let { prog ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (prog.totalFilesEstimate > 0) {
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { (prog.filesProcessed.toFloat() / prog.totalFilesEstimate.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Text(
                                text = "Copied ${prog.filesProcessed} file(s)… ${prog.currentFile}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = localImportProgress == null,
                    onClick = { showCopyImportDialog = false }
                ) { Text("Cancel") }
            },
            confirmButton = {
                PrimaryButton(
                    text = "Import project",
                    enabled = sourcePath.isNotBlank() && localImportProgress == null,
                    testTag = "projects_confirm_local_import_btn",
                    onClick = {
                        localImportProgress = com.atoncode.app.core.files.CopyProjectProgress(0, 0, sourcePath)
                        viewModel.importProjectFromPath(
                            sourcePath = sourcePath,
                            newName = customName.takeIf { it.isNotBlank() },
                            skipGitObjects = skipGitObjects,
                            onProgress = { prog -> localImportProgress = prog },
                            onImported = { imported, alreadyInWorkspace ->
                                localImportProgress = null
                                showCopyImportDialog = false
                                if (alreadyInWorkspace) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("It is already in the workspace (${imported.displayPath})")
                                    }
                                }
                                onOpenProjectBrowser(imported.id)
                            },
                            onError = { err ->
                                localImportProgress = null
                                scope.launch { snackbarHostState.showSnackbar(err) }
                            }
                        )
                    }
                )
            }
        )
    }

    zipExtractionProgress?.let { count ->
        AlertDialog(
            onDismissRequest = {},
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Importing project archive", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = if (count > 0) "Extracted $count files…" else "Preparing archive extraction…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {}
        )
    }

    renameTarget?.let { target ->
        var nameInput by remember(target.id) { mutableStateOf(target.name) }
        var descInput by remember(target.id) { mutableStateOf(target.description) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Edit project", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Project name") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = descInput,
                        onValueChange = { descInput = it },
                        label = { Text("Description") },
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    enabled = nameInput.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        viewModel.renameProject(target.id, nameInput, descInput)
                        renameTarget = null
                    }
                ) { Text("Save") }
            }
        )
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Remove '${target.name}'?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Removes this project from ATON CODE.")
                    if (target.treeUri.isBlank()) {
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
                        viewModel.removeProject(target.id, deleteWithFiles)
                        removeTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun WorkspaceSummaryCard(
    workspaceRootPath: String,
    isLimitedStorageMode: Boolean,
    projectCount: Int,
    totalFilesCount: Int
) {
    val atonColors = LocalAtonColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("projects_workspace_summary_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Workspace",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                StatusChip(
                    text = if (isLimitedStorageMode) "Limited storage" else "All files access on",
                    tone = if (isLimitedStorageMode) StatusChipTone.WARNING else StatusChipTone.SUCCESS
                )
            }
            Text(
                text = workspaceRootPath,
                style = AtonMonoTypography.small,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$projectCount ${if (projectCount == 1) "project" else "projects"} · $totalFilesCount indexed ${if (totalFilesCount == 1) "file" else "files"}",
                style = MaterialTheme.typography.bodySmall,
                color = atonColors.mutedText
            )
        }
    }
}

@Composable
private fun RecentProjectChipCard(
    project: ProjectEntity,
    onClick: () -> Unit
) {
    val atonColors = LocalAtonColors.current
    val lastOpened = remember(project.lastOpenedAt) {
        DateUtils.getRelativeTimeSpanString(
            project.lastOpenedAt,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }
    Surface(
        modifier = Modifier
            .width(184.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TintedIconTile(
                icon = Icons.Rounded.Folder,
                tint = AtonTileTint.BLUE,
                size = 34.dp,
                iconSize = 18.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = lastOpened,
                    style = MaterialTheme.typography.bodySmall,
                    color = atonColors.mutedText,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CreateProjectDialog(
    viewModel: ProjectsViewModel,
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        description: String,
        template: com.atoncode.app.core.files.ProjectTemplate,
        createReadme: Boolean,
        customUri: Uri?
    ) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedTemplate by remember { mutableStateOf(com.atoncode.app.core.files.ProjectTemplate.EMPTY) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var createReadme by remember { mutableStateOf(true) }

    val nameError = remember(name) {
        if (name.isBlank()) null else viewModel.validateProjectName(name)
    }
    val defaultPath = remember(name) { viewModel.getDefaultWorkspacePath(name) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
            if (name.isBlank()) {
                name = uri.lastPathSegment
                    ?.substringAfterLast(':')
                    ?.substringAfterLast('/')
                    ?: "New Project"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("New project", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project name") },
                    placeholder = { Text("e.g. my-app") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    isError = nameError != null,
                    supportingText = nameError?.let { err ->
                        { Text(err, color = MaterialTheme.colorScheme.error) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_project_name_input")
                )

                Text(
                    text = "Template",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    com.atoncode.app.core.files.ProjectTemplate.entries.forEach { tmpl ->
                        FilterChip(
                            selected = selectedTemplate == tmpl,
                            onClick = { selectedTemplate = tmpl },
                            label = { Text(tmpl.label, style = MaterialTheme.typography.labelMedium) },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (pickedUri != null) "External SAF folder selected" else "App workspace",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = if (pickedUri != null) "Files saved to chosen folder" else defaultPath,
                            style = AtonMonoTypography.small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = { folderPicker.launch(null) },
                        modifier = Modifier.testTag("create_project_pick_folder")
                    ) {
                        Text(if (pickedUri == null) "Pick folder" else "Change")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Include README.md", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = createReadme, onCheckedChange = { createReadme = it })
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            PrimaryButton(
                text = "Create",
                enabled = name.isNotBlank() && nameError == null,
                testTag = "confirm_create_project",
                onClick = {
                    onCreate(name.trim(), description.trim(), selectedTemplate, createReadme, pickedUri)
                }
            )
        }
    )
}
