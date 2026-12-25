package com.atoncode.app.feature.github

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens

@Composable
fun GitHubBranchesScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    val themeTokens = LocalAtonTokens.current
    var showCreateBranch by remember { mutableStateOf(false) }
    var showMergeDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { showCreateBranch = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.primary,
                    contentColor = themeTokens.fill.onPrimary
                ),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("New branch")
            }
            Button(
                onClick = { showMergeDialog = true },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.surface.surfaceHigh,
                    contentColor = themeTokens.text.primary
                ),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.MergeType, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Merge")
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.branches, key = { it.name }) { br ->
                val isSelected = br.name == state.selectedBranch
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) themeTokens.accent.primaryContainer.copy(alpha = 0.45f) else themeTokens.surface.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { viewModel.selectBranch(br.name) }
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(br.name, style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold))
                                if (br.isDefault) {
                                    StatusChip(text = "Default", tone = StatusChipTone.INFO)
                                }
                                if (br.isProtected) {
                                    StatusChip(text = "Protected", tone = StatusChipTone.WARNING)
                                }
                            }
                            Text("SHA ${br.commitSha.take(7)}", style = AtonMonoTypography.small, color = themeTokens.text.secondary)
                        }
                        if (!br.isDefault && !br.isProtected) {
                            IconButton(onClick = { viewModel.deleteBranch(br.name) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete branch", tint = themeTokens.status.danger)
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Create GitHub branch", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("New branch name") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = from, onValueChange = { from = it }, label = { Text("Source branch or SHA") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateBranch = false
                        viewModel.createBranch(name, from)
                    },
                    enabled = name.isNotBlank() && from.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Create") }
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Merge branches", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = head, onValueChange = { head = it }, label = { Text("Head (source branch)") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = base, onValueChange = { base = it }, label = { Text("Base (target branch)") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = msg, onValueChange = { msg = it }, label = { Text("Commit message (optional)") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMergeDialog = false
                        viewModel.mergeBranches(base, head, msg)
                    },
                    enabled = base.isNotBlank() && head.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Merge") }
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
    val themeTokens = LocalAtonTokens.current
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
                shape = RoundedCornerShape(16.dp),
                color = themeTokens.surface.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Local project snapshot sync (Git Data API)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (state.availableProjects.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.availableProjects) { p ->
                                FilterChip(
                                    selected = p.id == state.selectedProjectId,
                                    onClick = { viewModel.selectProjectForSync(p.id) },
                                    shape = RoundedCornerShape(8.dp),
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = themeTokens.surface.surface,
                                        selectedContainerColor = themeTokens.accent.primaryContainer,
                                        selectedLabelColor = themeTokens.accent.onPrimaryContainer
                                    ),
                                    label = { Text(p.name) }
                                )
                            }
                        }
                    }
                    state.workspaceSyncStatus?.let { sync ->
                        Text(sync.summary, style = MaterialTheme.typography.bodySmall, color = themeTokens.text.secondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.pullSnapshotToWorkspace() },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.surface.surfaceHigh,
                                contentColor = themeTokens.text.primary
                            ),
                            modifier = Modifier.weight(1f).testTag("github_pull_snapshot_btn")
                        ) {
                            Text("Pull snapshot")
                        }
                        Button(
                            onClick = { showPushDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("github_push_snapshot_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.fill.primary,
                                contentColor = themeTokens.fill.onPrimary
                            ),
                        ) {
                            Text("Push changes")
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Compare branches", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = compareBase, onValueChange = { compareBase = it }, label = { Text("Base") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = compareHead, onValueChange = { compareHead = it }, label = { Text("Head") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.weight(1f))
                    }
                    Button(
                        onClick = { viewModel.compareBranches(compareBase, compareHead) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = themeTokens.surface.surfaceHigh,
                            contentColor = themeTokens.text.primary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Compare")
                    }
                    state.branchCompareResult?.let { cmp ->
                        Text("Status: ${cmp.status} · ahead ${cmp.aheadBy}, behind ${cmp.behindBy} · ${cmp.files.size} files", style = MaterialTheme.typography.bodySmall, color = themeTokens.accent.primary)
                    }
                }
            }
        }

        state.selectedCommitDetail?.let { detail ->
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LocalAtonTokens.current.code.background,
                    border = BorderStroke(1.dp, LocalAtonTokens.current.line.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Commit ${detail.summary.shortSha} (+${detail.additions}/-${detail.deletions})", style = MaterialTheme.typography.titleSmall, color = themeTokens.accent.primary)
                        Text(detail.summary.message, style = MaterialTheme.typography.bodySmall)
                        detail.files.take(10).forEach { f ->
                            Text("${f.filename} [${f.status}] (+${f.additions}/-${f.deletions})", style = AtonMonoTypography.small)
                        }
                    }
                }
            }
        }

        item {
            SectionLabel(text = "Recent commits (${state.selectedBranch})")
        }
        items(state.commits, key = { it.sha }) { commit ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = themeTokens.surface.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { viewModel.inspectCommit(commit.sha) }
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(commit.shortSha, style = AtonMonoTypography.medium, color = themeTokens.accent.primary)
                        Text(commit.authorName, style = MaterialTheme.typography.labelSmall, color = themeTokens.text.secondary)
                    }
                    Text(commit.message.lineSequence().firstOrNull().orEmpty(), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (showPushDialog) {
        AlertDialog(
            onDismissRequest = { showPushDialog = false },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Push workspace changes", style = MaterialTheme.typography.titleLarge) },
            text = { OutlinedTextField(value = pushMessage, onValueChange = { pushMessage = it }, label = { Text("Commit message") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    onClick = {
                        showPushDialog = false
                        viewModel.pushWorkspaceToGitHub(pushMessage)
                    },
                    enabled = pushMessage.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Push") }
            },
            dismissButton = { TextButton(onClick = { showPushDialog = false }) { Text("Cancel") } }
        )
    }
}
