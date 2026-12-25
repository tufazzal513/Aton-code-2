package com.atoncode.app.feature.storage

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.SectionLabel
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens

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
    val themeTokens = LocalAtonTokens.current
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
        containerColor = themeTokens.surface.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = themeTokens.surface.background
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
                        themeTokens.surface.surface
                    } else {
                        themeTokens.status.warningContainer
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("storage_permission_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                TintedIconTile(
                                    icon = if (storageStatus.hasAllFilesAccess) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                    tint = if (storageStatus.hasAllFilesAccess) AtonTileTint.GREEN else AtonTileTint.AMBER,
                                    size = 34.dp
                                )
                                Text(
                                    text = if (storageStatus.hasAllFilesAccess) "All files access granted" else "Limited storage mode",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = themeTokens.text.primary
                                )
                            }
                            StatusChip(
                                text = if (storageStatus.hasAllFilesAccess) "Active" else "Restricted",
                                tone = if (storageStatus.hasAllFilesAccess) StatusChipTone.SUCCESS else StatusChipTone.WARNING
                            )
                        }
                        Text(
                            text = if (storageStatus.hasAllFilesAccess) {
                                "ATON CODE can read and manage workspaces at /storage/emulated/0/AtonCodeProjects and import existing folders or ZIPs from anywhere on your device."
                            } else {
                                "All-files permission is not granted yet. Workspaces fall back to ${storageStatus.fallbackProjectsPath}. External imports require all-files access."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = themeTokens.text.secondary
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
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("storage_allow_all_files_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = themeTokens.fill.primary,
                                    contentColor = themeTokens.fill.onPrimary
                                ),
                            ) {
                                Text("Allow all files access")
                            }
                        }
                    }
                }
            }

            // Honest Android storage limits (STEP 5d): never fail silently, suggest SAF folder picker.
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = themeTokens.surface.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("storage_honest_limits_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TintedIconTile(
                                icon = Icons.Rounded.WarningAmber,
                                tint = AtonTileTint.AMBER,
                                size = 34.dp
                            )
                            Text(
                                text = "Android storage limits",
                                style = MaterialTheme.typography.titleMedium,
                                color = themeTokens.text.primary
                            )
                        }
                        Text(
                            text = "Android blocks other apps' private folders (Android/data and Android/obb) and some system folders from normal file paths, even when All-files access is granted. AtonCode never fails silently: a blocked path returns a clear message explaining what was blocked and why. To work with files in a restricted folder, choose that folder with Android's system folder picker (Storage Access Framework / SAF); SAF grants access through Android's permitted mechanism.",
                            style = MaterialTheme.typography.bodySmall,
                            color = themeTokens.text.secondary
                        )
                        FilledTonalButton(
                            onClick = { safFolderPicker.launch(null) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("storage_honest_limits_saf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Choose folder with SAF")
                        }
                    }
                }
            }

            // Workspace Error Banner (never fail silently)
            storageStatus.workspaceCreationError?.let { errMsg ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = themeTokens.status.dangerContainer,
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
                                tint = themeTokens.status.onDangerContainer
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Cannot initialize workspace folder",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = themeTokens.status.onDangerContainer
                                )
                                Text(
                                    text = errMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = themeTokens.status.onDangerContainer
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
                    color = themeTokens.surface.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TintedIconTile(
                                icon = Icons.Rounded.Storage,
                                tint = AtonTileTint.BLUE,
                                size = 34.dp
                            )
                            Text(
                                text = "Workspace root",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = themeTokens.code.background,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = storageStatus.workspaceRootPath,
                                style = AtonMonoTypography.small,
                                color = themeTokens.accent.primary,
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
                                shape = RoundedCornerShape(12.dp),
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
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("storage_rescan_projects_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (uiState.isRescanning) "Scanning…" else "Re-scan")
                            }
                        }
                        OutlinedButton(
                            onClick = { showImportDialog = true },
                            shape = RoundedCornerShape(12.dp),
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
                        color = themeTokens.surface.surfaceHigh,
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
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TintedIconTile(
                                    icon = Icons.Rounded.DriveFileMove,
                                    tint = AtonTileTint.CYAN,
                                    size = 34.dp
                                )
                                Text(
                                    text = "Move my existing projects",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text(
                                text = "Detected legacy workspace folder at ${storageStatus.legacyFolderPath}. Copy its projects into ${storageStatus.workspaceRootPath} (name conflicts are preserved with -2). Nothing is deleted without confirmation.",
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.text.secondary
                            )
                            Button(
                                enabled = !uiState.isMigratingLegacy,
                                shape = RoundedCornerShape(12.dp),
                                onClick = { viewModel.migrateLegacyProjects(deleteOriginals = false) },
                                modifier = Modifier.testTag("storage_migrate_legacy_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = themeTokens.fill.primary,
                                    contentColor = themeTokens.fill.onPrimary
                                ),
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
                    color = themeTokens.surface.surface,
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TintedIconTile(
                                icon = Icons.Rounded.FolderOpen,
                                tint = AtonTileTint.PURPLE,
                                size = 34.dp
                            )
                            Text(
                                text = "External SAF folder (optional)",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = if (uiState.customSafWorkspaceUri.isNotBlank()) {
                                "Selected folder: ${uiState.customSafDisplayPath}"
                            } else {
                                "Optionally pick a shared folder using Android's system Storage Access Framework. Note: SAF content:// folders support ATON file tools, whereas direct shell commands require a local workspace."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = themeTokens.text.secondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = { safFolderPicker.launch(null) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("storage_pick_saf_folder_button")
                            ) {
                                Text(if (uiState.customSafWorkspaceUri.isBlank()) "Choose folder" else "Change folder")
                            }
                            if (uiState.customSafWorkspaceUri.isNotBlank()) {
                                OutlinedButton(
                                    onClick = viewModel::clearCustomSafFolder,
                                    shape = RoundedCornerShape(12.dp),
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
                SectionLabel(text = "Workspaces (${uiState.projects.size})")
            }

            if (uiState.projects.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = themeTokens.surface.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No workspaces yet. Create a project in the Projects tab, import an existing project, or ask the assistant in chat to create one.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = themeTokens.text.secondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(uiState.projects, key = { it.id }) { project ->
                    val isSaf = project.treeUri.isNotBlank()
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = themeTokens.surface.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenProject(project.id) }
                            .testTag("storage_project_row_${project.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TintedIconTile(
                                icon = Icons.Rounded.Folder,
                                tint = AtonTileTint.BLUE,
                                size = 34.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = project.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isSaf) "SAF · ${project.displayPath}" else project.displayPath,
                                    style = AtonMonoTypography.small,
                                    color = themeTokens.text.secondary,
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
                                    tint = themeTokens.status.danger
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
            shape = RoundedCornerShape(28.dp),
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Import project", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Copies a folder or .zip from device storage into ${storageStatus.workspaceRootPath} (skips build/, node_modules/, .gradle/).",
                        style = MaterialTheme.typography.bodySmall,
                        color = themeTokens.text.secondary
                    )
                    OutlinedButton(
                        onClick = { folderPathPicker.launch(null) },
                        shape = RoundedCornerShape(12.dp),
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
                        shape = RoundedCornerShape(12.dp),
                        textStyle = AtonMonoTypography.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Project name (optional)") },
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
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.text.secondary,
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
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        viewModel.importProjectFromPath(
                            sourcePath = sourcePath,
                            newName = newName.takeIf { it.isNotBlank() },
                            skipGitObjects = skipGitObjects
                        ) { imported ->
                            showImportDialog = false
                            onOpenProject(imported.id)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Import") }
            }
        )
    }

    uiState.lastMigrationResult?.let { migRes ->
        AlertDialog(
            onDismissRequest = viewModel::keepLegacyOriginals,
            shape = RoundedCornerShape(28.dp),
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Migration copied", style = MaterialTheme.typography.titleLarge) },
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
                Button(
                    onClick = { viewModel.migrateLegacyProjects(deleteOriginals = true) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.destructive,
                        contentColor = themeTokens.fill.onDestructive
                    ),
                    shape = RoundedCornerShape(12.dp)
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
            shape = RoundedCornerShape(28.dp),
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Remove '${proj.name}'?", style = MaterialTheme.typography.titleLarge) },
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            viewModel.removeProject(proj, deleteLocalFiles = false)
                            projectPendingDelete = null
                        }
                    ) {
                        Text("Unlink")
                    }
                    if (isLocal) {
                        Button(
                            onClick = {
                                viewModel.removeProject(proj, deleteLocalFiles = true)
                                projectPendingDelete = null
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.fill.destructive,
                                contentColor = themeTokens.fill.onDestructive
                            ),
                            shape = RoundedCornerShape(12.dp)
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
    val themeTokens = LocalAtonTokens.current
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = themeTokens.text.secondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = themeTokens.text.primary
        )
    }
}
