package com.atoncode.app.feature.github

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
fun GitHubBranchesScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    var showCreateBranch by remember { mutableStateOf(false) }
    var showMergeDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { showCreateBranch = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("New Branch")
            }
            OutlinedButton(onClick = { showMergeDialog = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.MergeType, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Merge")
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.branches, key = { it.name }) { br ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (br.name == state.selectedBranch) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.selectBranch(br.name) }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(br.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("SHA ${br.commitSha.take(7)}${if (br.isDefault) " · default" else ""}${if (br.isProtected) " · protected" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!br.isDefault && !br.isProtected) {
                            IconButton(onClick = { viewModel.deleteBranch(br.name) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete branch", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateBranch) {
        var name by remember { mutableStateOf("") }
        var from by remember { mutableStateOf(state.selectedBranch.ifBlank { state.selectedRepo?.defaultBranch ?: "main" }) }
        AlertDialog(
            onDismissRequest = { showCreateBranch = false },
            title = { Text("Create GitHub Branch") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("New branch name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = from, onValueChange = { from = it }, label = { Text("Source branch or SHA") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    showCreateBranch = false
                    viewModel.createBranch(name, from)
                }, enabled = name.isNotBlank() && from.isNotBlank()) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateBranch = false }) { Text("Cancel") } }
        )
    }

    if (showMergeDialog) {
        var base by remember { mutableStateOf(state.selectedRepo?.defaultBranch ?: "main") }
        var head by remember { mutableStateOf(state.selectedBranch) }
        var msg by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMergeDialog = false },
            title = { Text("Merge Branches") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = head, onValueChange = { head = it }, label = { Text("Head (source branch)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = base, onValueChange = { base = it }, label = { Text("Base (target branch)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = msg, onValueChange = { msg = it }, label = { Text("Commit message (optional)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    showMergeDialog = false
                    viewModel.mergeBranches(base, head, msg)
                }, enabled = base.isNotBlank() && head.isNotBlank()) { Text("Merge") }
            },
            dismissButton = { TextButton(onClick = { showMergeDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun GitHubCommitsScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    var compareBase by remember { mutableStateOf(state.selectedRepo?.defaultBranch ?: "main") }
    var compareHead by remember { mutableStateOf(state.selectedBranch) }
    var pushMessage by remember { mutableStateOf("Sync local workspace changes") }
    var showPushDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Local Project Snapshot Sync (Git Data API)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (state.availableProjects.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.availableProjects) { p ->
                                FilterChip(
                                    selected = p.id == state.selectedProjectId,
                                    onClick = { viewModel.selectProjectForSync(p.id) },
                                    label = { Text(p.name) }
                                )
                            }
                        }
                    }
                    state.workspaceSyncStatus?.let { sync ->
                        Text(sync.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.pullSnapshotToWorkspace() }, modifier = Modifier.weight(1f).testTag("github_pull_snapshot_btn")) {
                            Text("Pull Snapshot")
                        }
                        Button(onClick = { showPushDialog = true }, modifier = Modifier.weight(1f).testTag("github_push_snapshot_btn")) {
                            Text("Push Changes")
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Compare Branches", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = compareBase, onValueChange = { compareBase = it }, label = { Text("Base") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = compareHead, onValueChange = { compareHead = it }, label = { Text("Head") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedButton(onClick = { viewModel.compareBranches(compareBase, compareHead) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Compare")
                    }
                    state.branchCompareResult?.let { cmp ->
                        Text("Status: ${cmp.status} · ahead ${cmp.aheadBy}, behind ${cmp.behindBy} · ${cmp.files.size} files", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        state.selectedCommitDetail?.let { detail ->
            item {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = LocalAtonColors.current.codeSurface,
                    border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Commit ${detail.summary.shortSha} (+${detail.additions}/-${detail.deletions})", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Text(detail.summary.message, style = MaterialTheme.typography.bodySmall)
                        detail.files.take(10).forEach { f ->
                            Text("${f.filename} [${f.status}] (+${f.additions}/-${f.deletions})", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }

        item {
            Text("RECENT COMMITS (${state.selectedBranch})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(state.commits, key = { it.sha }) { commit ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                modifier = Modifier.fillMaxWidth().clickable { viewModel.inspectCommit(commit.sha) }
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(commit.shortSha, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                        Text(commit.authorName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(commit.message.lineSequence().firstOrNull().orEmpty(), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (showPushDialog) {
        AlertDialog(
            onDismissRequest = { showPushDialog = false },
            title = { Text("Push Workspace Changes to GitHub") },
            text = { OutlinedTextField(value = pushMessage, onValueChange = { pushMessage = it }, label = { Text("Commit message") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    showPushDialog = false
                    viewModel.pushWorkspaceToGitHub(pushMessage)
                }, enabled = pushMessage.isNotBlank()) { Text("Push") }
            },
            dismissButton = { TextButton(onClick = { showPushDialog = false }) { Text("Cancel") } }
        )
    }
}
