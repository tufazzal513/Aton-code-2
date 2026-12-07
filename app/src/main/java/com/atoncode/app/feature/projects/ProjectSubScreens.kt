package com.atoncode.app.feature.projects

import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.ui.components.LoadingIndicator
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.components.SecondaryButton
import com.atoncode.app.core.ui.components.SettingsCard
import com.atoncode.app.core.ui.components.SettingsItemRow
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImportProjectScreen(
    viewModel: ImportProjectViewModel,
    onBack: () -> Unit,
    onImported: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) viewModel.onFolderSelected(uri)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Import Existing Project", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SettingsCard(title = "1. Select Device Folder (SAF)") {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Choose any source directory on your phone using Android's Storage Access Framework. ATON CODE requests persisted read/write access only to that folder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SecondaryButton(
                            text = if (uiState.selectedUri == null) "Choose Project Folder" else "Change Folder",
                            onClick = { folderPicker.launch(null) },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "import_pick_folder_button",
                            leadingIcon = {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        )
                        uiState.errorMessage?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            if (uiState.isInspecting) {
                item { LoadingIndicator("Inspecting folder contents…") }
            }

            uiState.inspection?.let { summary ->
                item {
                    SettingsCard(title = "2. Folder Inspection") {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${summary.displayPath} · ${summary.topLevelCount} top-level item(s)",
                                style = AtonMonoTypography.small,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (summary.detectedMarkers.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    summary.detectedMarkers.forEach { marker ->
                                        StatusChip(text = marker, tone = StatusChipTone.NEUTRAL)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    SettingsCard(title = "3. Project Metadata") {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = uiState.name,
                                onValueChange = viewModel::updateName,
                                label = { Text("Project name") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = uiState.description,
                                onValueChange = viewModel::updateDescription,
                                label = { Text("Project description (optional)") },
                                maxLines = 3,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            PrimaryButton(
                                text = "Import project",
                                enabled = uiState.name.isNotBlank(),
                                onClick = { viewModel.confirmImport(onImported) },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "confirm_import_project_button"
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectInfoScreen(
    viewModel: ProjectInfoViewModel,
    onBack: () -> Unit,
    onOpenExplorer: (String) -> Unit,
    onStartSession: (String) -> Unit,
    onOpenInTerminal: (workDir: String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val project = uiState.project
    var name by remember(project?.id) { mutableStateOf(project?.name.orEmpty()) }
    var description by remember(project?.id) { mutableStateOf(project?.description.orEmpty()) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(project?.id, project?.name, project?.description) {
        if (project != null) {
            name = project.name
            description = project.description
        }
    }

    val regrantPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) viewModel.regrantAccess(uri)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Project Information", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (project != null) {
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete project",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (project == null) {
            LoadingIndicator("Loading project metadata…", modifier = Modifier.padding(innerPadding))
        } else {
            val atonColors = LocalAtonColors.current
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    SettingsCard(title = "Metadata") {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text("Project name") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = description,
                                onValueChange = { description = it },
                                label = { Text("Description") },
                                maxLines = 4,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            PrimaryButton(
                                text = "Save changes",
                                enabled = name.isNotBlank(),
                                onClick = { viewModel.updateMetadata(name, description) },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "save_project_metadata_button"
                            )
                        }
                    }
                }

                item {
                    SettingsCard(title = "Storage & Details") {
                        SettingsItemRow(
                            title = "SAF Permission Status",
                            subtitle = if (uiState.hasPermission) "Persisted read/write access active" else "Access revoked or unavailable",
                            icon = if (uiState.hasPermission) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            iconTint = if (uiState.hasPermission) atonColors.success else MaterialTheme.colorScheme.error,
                            trailingContent = if (!uiState.hasPermission) {
                                {
                                    TextButton(onClick = { regrantPicker.launch(null) }) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Re-grant")
                                    }
                                }
                            } else null
                        )
                        SettingsItemRow(
                            title = "Display Path",
                            subtitle = project.displayPath
                        )
                        SettingsItemRow(
                            title = "Folder URI",
                            subtitle = project.treeUri
                        )
                        SettingsItemRow(
                            title = "Project ID",
                            subtitle = project.id
                        )
                        SettingsItemRow(
                            title = "Created",
                            subtitle = DateFormat.format("MMM d, yyyy · HH:mm", Date(project.createdAt)).toString()
                        )
                        SettingsItemRow(
                            title = "Last Opened",
                            subtitle = DateFormat.format("MMM d, yyyy · HH:mm", Date(project.lastOpenedAt)).toString(),
                            showDivider = false
                        )
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SecondaryButton(
                                text = "Browse Files",
                                onClick = { onOpenExplorer(project.id) },
                                modifier = Modifier.weight(1f),
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                            PrimaryButton(
                                text = "Start AI Session",
                                onClick = { viewModel.startSession(onStartSession) },
                                modifier = Modifier.weight(1f),
                                leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                        }
                        SecondaryButton(
                            text = "Open in terminal here",
                            onClick = { onOpenInTerminal(project.displayPath) },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "project_info_open_terminal",
                            leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        )
                    }
                }
            }
        }
    }

    if (showDeleteDialog && project != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Remove project?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text("This unlinks '${project.name}' from ATON CODE. Files stored in '${project.displayPath}' will not be deleted from your device.")
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteProject(onBack)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Remove") }
            }
        )
    }
}
