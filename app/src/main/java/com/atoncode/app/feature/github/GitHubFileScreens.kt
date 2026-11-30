package com.atoncode.app.feature.github

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.ui.theme.LocalAtonColors

@Composable
fun GitHubFileBrowserScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    var searchQuery by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search files or code…") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { viewModel.searchRepoCode(searchQuery) }, enabled = searchQuery.isNotBlank()) {
                Icon(Icons.Rounded.Search, contentDescription = "Search code")
            }
            FilledTonalIconButton(onClick = { showCreateDialog = true }, modifier = Modifier.testTag("github_create_file_btn")) {
                Icon(Icons.Rounded.NoteAdd, contentDescription = "Create file")
            }
        }

        if (state.currentPath.isNotBlank()) {
            val parent = state.currentPath.substringBeforeLast('/', "")
            TextButton(onClick = { viewModel.openFilesBrowser(parent) }) {
                Icon(Icons.Rounded.DriveFolderUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Up from /${state.currentPath}")
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (state.codeSearchResults.isNotEmpty()) {
                item { Text("CODE SEARCH MATCHES", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                items(state.codeSearchResults) { hit ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.openFileViewer(hit.path) }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(hit.path, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            } else {
                items(state.directoryItems, key = { it.path }) { item ->
                    val isDir = item.type == "dir"
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                        modifier = Modifier.fillMaxWidth().clickable {
                            if (isDir) viewModel.openFilesBrowser(item.path) else viewModel.openFileViewer(item.path)
                        }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isDir) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                                contentDescription = item.type,
                                tint = if (isDir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                if (!isDir) {
                                    Text("${item.size} bytes · sha ${item.sha.take(7)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (!isDir) {
                                IconButton(onClick = { viewModel.downloadRemoteFileToProject(item.path) }) {
                                    Icon(Icons.Rounded.Download, contentDescription = "Download to workspace")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var newPath by remember { mutableStateOf(if (state.currentPath.isBlank()) "" else "${state.currentPath}/") }
        var newContent by remember { mutableStateOf("") }
        var commitMsg by remember { mutableStateOf("Create file via ATON CODE") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create File on ${state.selectedBranch}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newPath, onValueChange = { newPath = it }, label = { Text("File path") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = commitMsg, onValueChange = { commitMsg = it }, label = { Text("Commit message") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = newContent, onValueChange = { newContent = it }, label = { Text("Content") }, minLines = 5, maxLines = 10, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDialog = false
                        viewModel.saveRemoteFile(newPath, newContent, commitMsg, expectedSha = null, createOnly = true)
                    },
                    enabled = newPath.isNotBlank() && commitMsg.isNotBlank()
                ) { Text("Create & Commit") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun GitHubFileViewerScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    val file = state.viewedFile
    if (file == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No file loaded.")
        }
        return
    }

    var isEditing by remember(file.sha) { mutableStateOf(false) }
    var editedContent by remember(file.sha) { mutableStateOf(file.content) }
    var showCommitDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(file.path, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("${file.sizeBytes} bytes · SHA ${file.sha.take(10)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!file.isBinary && !file.isTooLargeForPreview) {
                        OutlinedButton(onClick = { isEditing = !isEditing }) {
                            Text(if (isEditing) "View" else "Edit")
                        }
                        if (isEditing) {
                            Button(onClick = { showCommitDialog = true }) { Text("Commit") }
                        }
                    }
                    OutlinedButton(onClick = { showRenameDialog = true }) { Text("Rename") }
                    OutlinedButton(
                        onClick = { showDeleteDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text("Delete") }
                }
            }
        }

        if (file.isBinary || file.isTooLargeForPreview) {
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (file.isBinary) "Binary file (${file.sizeBytes} bytes). Text editing disabled."
                    else "File exceeds 512KB preview limit (${file.sizeBytes} bytes).",
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else if (isEditing) {
            OutlinedTextField(
                value = editedContent,
                onValueChange = { editedContent = it },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            )
        } else {
            val lines = remember(file.content) { file.content.lines() }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = LocalAtonColors.current.codeSurface,
                border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(lines.size) { idx ->
                        Text(
                            text = "${(idx + 1).toString().padStart(4)}  ${lines[idx]}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                        )
                    }
                    if (state.viewedFileHistory.isNotEmpty()) {
                        item {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                            Text("FILE COMMIT HISTORY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        items(state.viewedFileHistory.take(8)) { c ->
                            Text(
                                text = "${c.shortSha} · ${c.authorName}: ${c.message.lineSequence().firstOrNull().orEmpty()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCommitDialog) {
        var msg by remember { mutableStateOf("Update ${file.name}") }
        AlertDialog(
            onDismissRequest = { showCommitDialog = false },
            title = { Text("Commit File Update") },
            text = { OutlinedTextField(value = msg, onValueChange = { msg = it }, label = { Text("Commit message") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    showCommitDialog = false
                    isEditing = false
                    viewModel.saveRemoteFile(file.path, editedContent, msg, file.sha, createOnly = false)
                }) { Text("Commit") }
            },
            dismissButton = { TextButton(onClick = { showCommitDialog = false }) { Text("Cancel") } }
        )
    }

    if (showRenameDialog) {
        var nextPath by remember { mutableStateOf(file.path) }
        var msg by remember { mutableStateOf("Rename ${file.path}") }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Remote File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = nextPath, onValueChange = { nextPath = it }, label = { Text("New path") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = msg, onValueChange = { msg = it }, label = { Text("Commit message") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    showRenameDialog = false
                    viewModel.renameRemoteFile(file.path, nextPath, msg)
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteDialog) {
        var msg by remember { mutableStateOf("Delete ${file.name}") }
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Remote File?") },
            text = { OutlinedTextField(value = msg, onValueChange = { msg = it }, label = { Text("Commit message") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteRemoteFile(file.path, file.sha, msg)
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } }
        )
    }
}
