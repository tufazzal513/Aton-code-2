package com.atoncode.app.feature.storage

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DriveFolderUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.ui.theme.LocalAtonColors

private fun openSettingsIntent(context: Context, primary: Intent, fallback: Intent) {
    runCatching { context.startActivity(primary) }
        .onFailure { runCatching { context.startActivity(fallback) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(
    viewModel: StorageViewModel,
    onBack: () -> Unit,
    onOpenProject: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val atonColors = LocalAtonColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    var projectPendingDelete by remember { mutableStateOf<ProjectEntity?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshStorageStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val safFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            viewModel.setCustomSafFolder(uri)
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val storageStatus = uiState.storageStatus
    val freeSpaceText = remember(storageStatus.availableSpaceBytes) {
        Formatter.formatShortFileSize(context, storageStatus.availableSpaceBytes)
    }
    val usedSpaceText = remember(storageStatus.usedSpaceBytes) {
        Formatter.formatShortFileSize(context, storageStatus.usedSpaceBytes)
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
                        modifier = Modifier.testTag("storage_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = { Text("Storage & Workspace") }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Permission Status & Onboarding Card
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (storageStatus.hasAllFilesAccess) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    },
                    border = BorderStroke(
                        1.dp,
                        if (storageStatus.hasAllFilesAccess) atonColors.subtleBorder else MaterialTheme.colorScheme.tertiary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("storage_permission_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (storageStatus.hasAllFilesAccess) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (storageStatus.hasAllFilesAccess) atonColors.success else MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = if (storageStatus.hasAllFilesAccess) "All files access granted" else "Limited storage mode",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (storageStatus.hasAllFilesAccess) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Text(
                            text = if (storageStatus.hasAllFilesAccess) {
                                "ATON CODE can read and manage workspaces at /storage/emulated/0/AtonCodeProjects and import existing folders or ZIPs from anywhere on your device."
                            } else {
                                "All-files permission is not granted yet. Workspaces fall back to ${storageStatus.fallbackProjectsPath}. External imports require all-files access."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (storageStatus.hasAllFilesAccess) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.9f)
                            }
                        )
                        if (!storageStatus.hasAllFilesAccess) {
                            Button(
                                onClick = {
                                    openSettingsIntent(
                                        context,
                                        viewModel.allFilesAccessIntent(),
                                        viewModel.allFilesAccessFallbackIntent()
                                    )
                                },
                                modifier = Modifier.testTag("storage_allow_all_files_button")
                            ) {
                                Text("Allow all files access")
                            }
                        }
                    }
                }
            }

            // Workspace Error Banner (never fail silently)
            storageStatus.workspaceCreationError?.let { errMsg ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("storage_workspace_error_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Cannot initialize workspace folder",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = errMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // Canonical Workspace Root + Metrics + Actions
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, atonColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Workspace Root",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = atonColors.codeSurface,
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = storageStatus.workspaceRootPath,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StorageStatMetric(label = "Free space", value = freeSpaceText)
                            StorageStatMetric(label = "Workspace size", value = usedSpaceText)
                            StorageStatMetric(
                                label = "Projects",
                                value = "${storageStatus.projectFolderCount} folder(s) · ${uiState.projects.size} saved"
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = viewModel::openWorkspaceFolder,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("storage_open_folder_button")
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open folder")
                            }
                            OutlinedButton(
                                onClick = viewModel::rescanProjects,
                                enabled = !uiState.isRescanning,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("storage_rescan_projects_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (uiState.isRescanning) "Scanning…" else "Re-scan projects")
                            }
                        }
                        OutlinedButton(
                            onClick = { showImportDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("storage_import_project_button")
                        ) {
                            Icon(Icons.Rounded.DriveFolderUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import project from device path or ZIP")
                        }
                    }
                }
            }

            // Legacy /storage/emulated/0/AtonCode migration card
            if (storageStatus.legacyFolderExists) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, atonColors.subtleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("storage_legacy_migration_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DriveFileMove,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Move my existing projects",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "Detected legacy workspace folder at ${storageStatus.legacyFolderPath}. Copy its projects into ${storageStatus.workspaceRootPath} (name conflicts are preserved with -2). Nothing is deleted without confirmation.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                enabled = !uiState.isMigratingLegacy,
                                onClick = { viewModel.migrateLegacyProjects(deleteOriginals = false) },
                                modifier = Modifier.testTag("storage_migrate_legacy_button")
                            ) {
                                Text(if (uiState.isMigratingLegacy) "Copying projects…" else "Move my existing projects")
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, atonColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "External SAF Folder (Optional)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = if (uiState.customSafWorkspaceUri.isNotBlank()) {
                                "Selected folder: ${uiState.customSafDisplayPath}"
                            } else {
                                "Optionally pick a shared folder using Android's system Storage Access Framework. Note: SAF content:// folders support ATON file tools, whereas direct shell commands require a local workspace."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = { safFolderPicker.launch(null) },
                                modifier = Modifier.testTag("storage_pick_saf_folder_button")
                            ) {
                                Text(if (uiState.customSafWorkspaceUri.isBlank()) "Choose Folder" else "Change Folder")
                            }
                            if (uiState.customSafWorkspaceUri.isNotBlank()) {
                                OutlinedButton(
                                    onClick = viewModel::clearCustomSafFolder,
                                    modifier = Modifier.testTag("storage_clear_saf_folder_button")
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Workspaces (${uiState.projects.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (uiState.projects.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, atonColors.subtleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No workspaces yet. Create a project in the Projects tab, import an existing project, or ask the assistant in chat to create one.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(uiState.projects, key = { it.id }) { project ->
                    val isSaf = project.treeUri.isNotBlank()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, atonColors.subtleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenProject(project.id) }
                            .testTag("storage_project_row_${project.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = project.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isSaf) "SAF · ${project.displayPath}" else project.displayPath,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { projectPendingDelete = project },
                                modifier = Modifier.testTag("storage_delete_project_${project.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove project",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var sourcePath by remember { mutableStateOf("") }
        var newName by remember { mutableStateOf("") }
        var skipGitObjects by remember { mutableStateOf(false) }

        val folderPathPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree()
        ) { uri ->
            if (uri != null) {
                sourcePath = ProjectPathResolver.formatTreeUriDisplayPath(uri)
                if (newName.isBlank()) {
                    newName = ProjectPathResolver.extractFolderName(sourcePath)
                }
            }
        }

        AlertDialog(
            onDismissRequest = { if (uiState.importProgress == null) showImportDialog = false },
            title = { Text("Import project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Copies a folder or .zip from device storage into ${storageStatus.workspaceRootPath} (skips build/, node_modules/, .gradle/).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { folderPathPicker.launch(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick folder")
                    }
                    OutlinedTextField(
                        value = sourcePath,
                        onValueChange = { sourcePath = it },
                        label = { Text("Source path or .zip file") },
                        placeholder = { Text("/storage/emulated/0/Download/my-app") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Project name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { skipGitObjects = !skipGitObjects },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = skipGitObjects, onCheckedChange = { skipGitObjects = it })
                        Text("Skip .git/objects history", style = MaterialTheme.typography.bodySmall)
                    }
                    uiState.importProgress?.let { prog ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (prog.totalFilesEstimate > 0) {
                                LinearProgressIndicator(
                                    progress = { (prog.filesProcessed.toFloat() / prog.totalFilesEstimate.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Text(
                                text = "Copied ${prog.filesProcessed} file(s)… ${prog.currentFile}",
                                style = MaterialTheme.typography.labelSmall,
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
                    enabled = uiState.importProgress == null,
                    onClick = { showImportDialog = false }
                ) { Text("Cancel") }
            },
            confirmButton = {
                Button(
                    enabled = sourcePath.isNotBlank() && uiState.importProgress == null,
                    onClick = {
                        viewModel.importProjectFromPath(
                            sourcePath = sourcePath,
                            newName = newName.takeIf { it.isNotBlank() },
                            skipGitObjects = skipGitObjects
                        ) { imported ->
                            showImportDialog = false
                            onOpenProject(imported.id)
                        }
                    }
                ) { Text("Import") }
            }
        )
    }

    uiState.lastMigrationResult?.let { migRes ->
        AlertDialog(
            onDismissRequest = viewModel::keepLegacyOriginals,
            title = { Text("Migration Copied") },
            text = {
                Text(
                    "Copied ${migRes.migrated.size} project(s) into ${storageStatus.workspaceRootPath}. Do you want to delete the original folder '${storageStatus.legacyFolderPath}'?"
                )
            },
            dismissButton = {
                TextButton(onClick = viewModel::keepLegacyOriginals) {
                    Text("Keep originals")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.migrateLegacyProjects(deleteOriginals = true) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete originals")
                }
            }
        )
    }

    projectPendingDelete?.let { proj ->
        val isLocal = proj.treeUri.isBlank() && proj.displayPath.isNotBlank()
        AlertDialog(
            onDismissRequest = { projectPendingDelete = null },
            title = { Text("Remove '${proj.name}'?") },
            text = {
                Text(
                    if (isLocal) {
                        "Choose whether to remove only the project entry or also delete its local workspace files."
                    } else {
                        "Remove this linked folder from ATON CODE? Original files in shared storage will stay untouched."
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { projectPendingDelete = null }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            viewModel.removeProject(proj, deleteLocalFiles = false)
                            projectPendingDelete = null
                        }
                    ) {
                        Text("Unlink")
                    }
                    if (isLocal) {
                        TextButton(
                            onClick = {
                                viewModel.removeProject(proj, deleteLocalFiles = true)
                                projectPendingDelete = null
                            },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text("Delete files")
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun StorageStatMetric(
    label: String,
    value: String
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
