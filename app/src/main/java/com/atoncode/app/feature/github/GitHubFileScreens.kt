package com.atoncode.app.feature.github

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.ui.components.SectionLabel
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens

@Composable
fun GitHubFileBrowserScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    val themeTokens = LocalAtonTokens.current
    var searchQuery by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search files or code…") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = themeTokens.surface.card,
                    unfocusedContainerColor = themeTokens.surface.surface
                ),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { viewModel.searchRepoCode(searchQuery) }, enabled = searchQuery.isNotBlank()) {
                Icon(Icons.Rounded.Search, contentDescription = "Search code")
            }
            FilledTonalIconButton(
                onClick = { showCreateDialog = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("github_create_file_btn")
            ) {
                Icon(Icons.Rounded.NoteAdd, contentDescription = "Create file")
            }
        }

        if (state.currentPath.isNotBlank()) {
            val parent = state.currentPath.substringBeforeLast('/', "")
            TextButton(onClick = { viewModel.openFilesBrowser(parent) }) {
                Icon(Icons.Rounded.DriveFolderUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Up from /${state.currentPath}", style = AtonMonoTypography.small)
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (state.codeSearchResults.isNotEmpty()) {
                item { SectionLabel(text = "Code search matches") }
                items(state.codeSearchResults) { hit ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = themeTokens.surface.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.openFileViewer(hit.path) }
                    ) {
                        Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Description, contentDescription = null, tint = themeTokens.accent.primary)
                            Text(hit.path, style = AtonMonoTypography.medium)
                        }
                    }
                }
            } else {
                items(state.directoryItems, key = { it.path }) { item ->
                    val isDir = item.type == "dir"
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = themeTokens.surface.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                if (isDir) viewModel.openFilesBrowser(item.path) else viewModel.openFileViewer(item.path)
                            }
                    ) {
                        Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isDir) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                                contentDescription = item.type,
                                tint = if (isDir) themeTokens.accent.primary else themeTokens.text.secondary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.Medium))
                                if (!isDir) {
                                    Text("${item.size} bytes · sha ${item.sha.take(7)}", style = AtonMonoTypography.small, color = themeTokens.text.secondary)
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Create file on ${state.selectedBranch}", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newPath, onValueChange = { newPath = it }, label = { Text("File path") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = commitMsg, onValueChange = { commitMsg = it }, label = { Text("Commit message") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = newContent, onValueChange = { newContent = it }, label = { Text("Content") }, minLines = 5, maxLines = 10, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.small, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDialog = false
                        viewModel.saveRemoteFile(newPath, newContent, commitMsg, expectedSha = null, createOnly = true)
                    },
                    enabled = newPath.isNotBlank() && commitMsg.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Create & commit") }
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
    val themeTokens = LocalAtonTokens.current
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
            shape = RoundedCornerShape(16.dp),
            color = themeTokens.surface.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(file.path, style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold))
                Text("${file.sizeBytes} bytes · SHA ${file.sha.take(10)}", style = AtonMonoTypography.small, color = themeTokens.text.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!file.isBinary && !file.isTooLargeForPreview) {
                        Button(
                            onClick = { isEditing = !isEditing },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.surface.surfaceHigh,
                                contentColor = themeTokens.text.primary
                            )
                        ) {
                            Text(if (isEditing) "View" else "Edit")
                        }
                        if (isEditing) {
                            Button(
                                onClick = { showCommitDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = themeTokens.fill.primary,
                                    contentColor = themeTokens.fill.onPrimary
                                ),
                            ) { Text("Commit") }
                        }
                    }
                    Button(
                        onClick = { showRenameDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = themeTokens.surface.surfaceHigh,
                            contentColor = themeTokens.text.primary
                        )
                    ) { Text("Rename") }
                    Button(
                        onClick = { showDeleteDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = themeTokens.status.dangerContainer,
                            contentColor = themeTokens.status.onDangerContainer
                        )
                    ) { Text("Delete") }
                }
            }
        }

        if (file.isBinary || file.isTooLargeForPreview) {
            Surface(shape = RoundedCornerShape(16.dp), color = themeTokens.surface.surface, modifier = Modifier.fillMaxWidth()) {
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
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                textStyle = AtonMonoTypography.small
            )
        } else {
            val lines = remember(file.content) { file.content.lines() }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = LocalAtonTokens.current.code.background,
                border = BorderStroke(1.dp, LocalAtonTokens.current.line.border),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(lines.size) { idx ->
                        Text(
                            text = "${(idx + 1).toString().padStart(4)}  ${lines[idx]}",
                            style = AtonMonoTypography.small
                        )
                    }
                    if (state.viewedFileHistory.isNotEmpty()) {
                        item {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                            SectionLabel(text = "File commit history")
                        }
                        items(state.viewedFileHistory.take(8)) { c ->
                            Text(
                                text = "${c.shortSha} · ${c.authorName}: ${c.message.lineSequence().firstOrNull().orEmpty()}",
                                style = AtonMonoTypography.small,
                                color = themeTokens.text.secondary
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Commit file update", style = MaterialTheme.typography.titleLarge) },
            text = { OutlinedTextField(value = msg, onValueChange = { msg = it }, label = { Text("Commit message") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    onClick = {
                        showCommitDialog = false
                        isEditing = false
                        viewModel.saveRemoteFile(file.path, editedContent, msg, file.sha, createOnly = false)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Commit") }
            },
            dismissButton = { TextButton(onClick = { showCommitDialog = false }) { Text("Cancel") } }
        )
    }

    if (showRenameDialog) {
        var nextPath by remember { mutableStateOf(file.path) }
        var msg by remember { mutableStateOf("Rename ${file.path}") }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Rename remote file", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = nextPath, onValueChange = { nextPath = it }, label = { Text("New path") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = msg, onValueChange = { msg = it }, label = { Text("Commit message") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRenameDialog = false
                        viewModel.renameRemoteFile(file.path, nextPath, msg)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteDialog) {
        var msg by remember { mutableStateOf("Delete ${file.name}") }
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Delete remote file?", style = MaterialTheme.typography.titleLarge) },
            text = { OutlinedTextField(value = msg, onValueChange = { msg = it }, label = { Text("Commit message") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = themeTokens.fill.destructive, contentColor = themeTokens.fill.onDestructive),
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
