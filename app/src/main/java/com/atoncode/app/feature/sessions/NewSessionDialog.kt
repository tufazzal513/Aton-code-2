package com.atoncode.app.feature.sessions

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.agent.R

private fun formatPickedTreePath(uri: Uri): String =
    ProjectPathResolver.formatTreeUriDisplayPath(uri)

private fun extractFolderName(pathOrUri: String): String =
    ProjectPathResolver.extractFolderName(pathOrUri)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewSessionDialog(
    projects: List<ProjectEntity>,
    defaultWorkspaceRootPath: String = ProjectPathResolver.DEFAULT_WORKSPACE_ROOT_PATH,
    onDismiss: () -> Unit,
    onStart: (
        projectFolderPath: String,
        projectFolderUri: Uri?,
        projectName: String,
        copySourceFolder: String,
        copyWhat: String,
        createReadme: Boolean
    ) -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    var selectedExisting by remember { mutableStateOf<ProjectEntity?>(null) }
    var projectDropdownExpanded by remember { mutableStateOf(false) }
    var showCreateInline by remember { mutableStateOf(projects.isEmpty()) }

    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var projectFolder by remember { mutableStateOf("") }
    var projectName by remember { mutableStateOf("") }
    var createReadme by remember { mutableStateOf(true) }

    var showCopyDialog by remember { mutableStateOf(false) }
    var copySourceFolder by remember { mutableStateOf("") }
    var copyWhat by remember { mutableStateOf("") }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            selectedExisting = null
            showCreateInline = true
            pickedUri = uri
            val formatted = formatPickedTreePath(uri)
            projectFolder = formatted
            if (projectName.isBlank()) {
                projectName = extractFolderName(formatted)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            shape = RoundedCornerShape(28.dp),
            color = themeTokens.surface.surfaceHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.new_session_dialog_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = themeTokens.text.primary
                )

                // "Choose existing project" dropdown
                ExposedDropdownMenuBox(
                    expanded = projectDropdownExpanded,
                    onExpandedChange = { projectDropdownExpanded = !projectDropdownExpanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val dropdownLabel = when {
                        selectedExisting != null -> selectedExisting!!.name
                        showCreateInline -> "Create new project"
                        else -> "No project selected"
                    }
                    OutlinedTextField(
                        value = dropdownLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Choose existing project") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Folder, contentDescription = null)
                        },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = projectDropdownExpanded)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                            .testTag("choose_existing_project_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = projectDropdownExpanded,
                        onDismissRequest = { projectDropdownExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("General session (no project)") },
                            onClick = {
                                selectedExisting = null
                                projectName = ""
                                projectFolder = ""
                                pickedUri = null
                                showCreateInline = false
                                projectDropdownExpanded = false
                            }
                        )
                        projects.forEach { proj ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(proj.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            proj.displayPath,
                                            style = AtonMonoTypography.small,
                                            color = themeTokens.text.secondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                },
                                leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                onClick = {
                                    selectedExisting = proj
                                    projectName = proj.name
                                    projectFolder = proj.displayPath
                                    pickedUri = if (proj.treeUri.isNotBlank()) Uri.parse(proj.treeUri) else null
                                    showCreateInline = false
                                    projectDropdownExpanded = false
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "+ Create project",
                                    color = themeTokens.accent.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = themeTokens.accent.primary)
                            },
                            onClick = {
                                selectedExisting = null
                                projectName = ""
                                projectFolder = ""
                                pickedUri = null
                                showCreateInline = true
                                projectDropdownExpanded = false
                            }
                        )
                    }
                }

                // Inline "Create project" toggle & section
                if (!showCreateInline) {
                    FilledTonalButton(
                        onClick = {
                            selectedExisting = null
                            projectName = ""
                            projectFolder = ""
                            pickedUri = null
                            showCreateInline = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = themeTokens.surface.card,
                            contentColor = themeTokens.text.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inline_create_project_toggle")
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Create project")
                    }
                }

                AnimatedVisibility(visible = showCreateInline) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = themeTokens.surface.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Create project",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = themeTokens.accent.primary
                                )
                                if (projects.isNotEmpty()) {
                                    TextButton(
                                        onClick = {
                                            showCreateInline = false
                                            projectName = ""
                                            projectFolder = ""
                                            pickedUri = null
                                        }
                                    ) {
                                        Text("Hide")
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = projectName,
                                onValueChange = {
                                    selectedExisting = null
                                    projectName = it
                                },
                                label = { Text("Project name") },
                                placeholder = { Text("e.g. MyApp") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("new_session_project_name_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (pickedUri == null && projectFolder.isBlank()) {
                                        "Location: ${ProjectPathResolver.projectDirForName(projectName.ifBlank { "MyApp" }, defaultWorkspaceRootPath)}"
                                    } else {
                                        projectFolder.ifBlank { "Custom SAF folder selected" }
                                    },
                                    style = AtonMonoTypography.small,
                                    color = themeTokens.text.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { folderPicker.launch(null) },
                                    modifier = Modifier.testTag("select_project_directory_button")
                                ) {
                                    Text("Choose folder")
                                }
                            }

                            OutlinedTextField(
                                value = projectFolder,
                                onValueChange = {
                                    selectedExisting = null
                                    projectFolder = it
                                    if (pickedUri != null && it != formatPickedTreePath(pickedUri!!)) {
                                        pickedUri = null
                                    }
                                },
                                label = { Text("Project folder (optional)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("new_session_folder_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Create starter README.md", style = MaterialTheme.typography.bodySmall)
                                Switch(checked = createReadme, onCheckedChange = { createReadme = it })
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Copy from another project (optional)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = themeTokens.accent.primary,
                        modifier = Modifier
                            .clickable { showCopyDialog = true }
                            .padding(vertical = 4.dp)
                            .testTag("copy_from_project_link")
                    )

                    if (copySourceFolder.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = themeTokens.surface.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "From: ${extractFolderName(copySourceFolder).ifBlank { copySourceFolder }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = themeTokens.text.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        copySourceFolder = ""
                                        copyWhat = ""
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear copy source",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("new_session_cancel")
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            color = themeTokens.text.secondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onStart(
                                projectFolder.trim(),
                                pickedUri,
                                projectName.trim(),
                                copySourceFolder.trim(),
                                copyWhat.trim(),
                                createReadme
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = themeTokens.fill.primary,
                            contentColor = themeTokens.fill.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("new_session_start")
                    ) {
                        Text(text = stringResource(R.string.action_start))
                    }
                }
            }
        }
    }

    if (showCopyDialog) {
        CopyFromProjectSubDialog(
            existingProjects = projects,
            initialSourceFolder = copySourceFolder,
            initialWhatToCopy = copyWhat,
            onDismiss = { showCopyDialog = false },
            onApply = { source, what ->
                copySourceFolder = source
                copyWhat = what
                showCopyDialog = false
            }
        )
    }
}

@Composable
private fun CopyFromProjectSubDialog(
    existingProjects: List<ProjectEntity>,
    initialSourceFolder: String,
    initialWhatToCopy: String,
    onDismiss: () -> Unit,
    onApply: (sourceFolder: String, whatToCopy: String) -> Unit
) {
    val themeTokens = LocalAtonTokens.current
    var sourceFolder by remember { mutableStateOf(initialSourceFolder) }
    var whatToCopy by remember { mutableStateOf(initialWhatToCopy) }

    val sourcePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            sourceFolder = formatPickedTreePath(uri)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            shape = RoundedCornerShape(28.dp),
            color = themeTokens.surface.surfaceHigh,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Copy from another project",
                    style = MaterialTheme.typography.headlineMedium,
                    color = themeTokens.text.primary
                )

                FilledTonalButton(
                    onClick = { sourcePicker.launch(null) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = themeTokens.accent.primaryContainer,
                        contentColor = themeTokens.accent.onPrimaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Choose source project",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                if (existingProjects.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        existingProjects.take(5).forEach { project ->
                            val pathValue = project.displayPath.ifBlank { project.name }
                            FilterChip(
                                selected = sourceFolder == pathValue,
                                onClick = { sourceFolder = pathValue },
                                label = { Text(project.name) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = sourceFolder,
                    onValueChange = { sourceFolder = it },
                    label = { Text("Source project folder") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = whatToCopy,
                    onValueChange = { whatToCopy = it },
                    label = { Text("What to copy (empty = everything)") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "The agent studies this project (read-only), then rebuilds the features, UI and logic inside the current project, following the current project's structure, naming, theme and dependencies.",
                    style = MaterialTheme.typography.bodySmall,
                    color = themeTokens.text.secondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onApply(sourceFolder.trim(), whatToCopy.trim()) },
                        enabled = sourceFolder.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = themeTokens.fill.primary,
                            contentColor = themeTokens.fill.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Apply")
                    }
                }
            }
        }
    }
}
