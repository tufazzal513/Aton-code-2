package com.atoncode.app.feature.sessions

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.example.R

private fun formatPickedTreePath(uri: Uri): String {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
    if (!docId.isNullOrBlank()) {
        return if (docId.startsWith("primary:")) {
            "/storage/emulated/0/${docId.removePrefix("primary:")}"
        } else {
            docId
        }
    }
    return uri.lastPathSegment?.substringAfterLast(':')?.let { "/storage/emulated/0/$it" } ?: uri.toString()
}

private fun extractFolderName(pathOrUri: String): String {
    return pathOrUri.trimEnd('/')
        .substringAfterLast('/')
        .substringAfterLast(':')
        .trim()
}

@Composable
fun NewSessionDialog(
    projects: List<ProjectEntity>,
    onDismiss: () -> Unit,
    onStart: (
        projectFolderPath: String,
        projectFolderUri: Uri?,
        projectName: String,
        copySourceFolder: String,
        copyWhat: String
    ) -> Unit
) {
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var projectFolder by remember { mutableStateOf("") }
    var projectName by remember { mutableStateOf("") }

    var showCopyDialog by remember { mutableStateOf(false) }
    var copySourceFolder by remember { mutableStateOf("") }
    var copyWhat by remember { mutableStateOf("") }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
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
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.new_session_dialog_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (projects.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "EXISTING PROJECTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            projects.forEach { proj ->
                                val isSelected = projectName == proj.name
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        projectName = proj.name
                                        projectFolder = proj.displayPath
                                        pickedUri = if (proj.treeUri.isNotBlank()) Uri.parse(proj.treeUri) else null
                                    },
                                    label = { Text(proj.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }

                FilledTonalButton(
                    onClick = { folderPicker.launch(null) },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("select_project_directory_button")
                ) {
                    Text(
                        text = if (pickedUri == null && projectFolder.isBlank()) "Choose project folder (SAF)" else "Change project folder",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                }

                OutlinedTextField(
                    value = projectFolder,
                    onValueChange = {
                        projectFolder = it
                        if (pickedUri != null && it != formatPickedTreePath(pickedUri!!)) {
                            pickedUri = null
                        }
                    },
                    label = { Text("Project folder (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_session_folder_input")
                )

                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    label = { Text("Project name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_session_project_name_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Copy from another project (optional)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { showCopyDialog = true }
                            .padding(vertical = 4.dp)
                            .testTag("copy_from_project_link")
                    )

                    if (copySourceFolder.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "From: ${extractFolderName(copySourceFolder).ifBlank { copySourceFolder }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        copySourceFolder = ""
                                        copyWhat = ""
                                    },
                                    modifier = Modifier.size(24.dp)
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

                Spacer(modifier = Modifier.height(2.dp))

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
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            onStart(
                                projectFolder.trim(),
                                pickedUri,
                                projectName.trim(),
                                copySourceFolder.trim(),
                                copyWhat.trim()
                            )
                        },
                        modifier = Modifier.testTag("new_session_start")
                    ) {
                        Text(
                            text = stringResource(R.string.action_start),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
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
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Copy from another project",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                FilledTonalButton(
                    onClick = { sourcePicker.launch(null) },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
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
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = whatToCopy,
                    onValueChange = { whatToCopy = it },
                    label = { Text("What to copy (empty = everything)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "The agent studies this project (read-only), then rebuilds the features, UI and logic inside the current project, following the current project's structure, naming, theme and dependencies.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = { onApply(sourceFolder.trim(), whatToCopy.trim()) },
                        enabled = sourceFolder.isNotBlank()
                    ) {
                        Text("Apply", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
