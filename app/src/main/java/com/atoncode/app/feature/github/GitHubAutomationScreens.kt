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
fun GitHubActionsScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("WORKFLOWS (${state.workflows.size})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(state.workflows, key = { it.id }) { wf ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(wf.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        Text("${wf.path} · ${wf.state}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { viewModel.triggerWorkflow(wf.id.toString(), state.selectedBranch.ifBlank { state.selectedRepo?.defaultBranch ?: "main" }) }) {
                        Text("Run")
                    }
                }
            }
        }

        item {
            Text("RECENT WORKFLOW RUNS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(state.workflowRuns, key = { it.id }) { run ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                modifier = Modifier.fillMaxWidth().clickable { viewModel.inspectWorkflowRun(run.id) }
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("#${run.runNumber} ${run.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("${run.status}${run.conclusion?.let { " · $it" }.orEmpty()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Text("Branch: ${run.headBranch} (${run.event})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.inspectWorkflowRun(run.id) }) { Text("Jobs & Logs") }
                        if (run.status == "in_progress" || run.status == "queued") {
                            OutlinedButton(onClick = { viewModel.cancelRun(run.id) }) { Text("Cancel") }
                        } else if (run.conclusion == "failure") {
                            OutlinedButton(onClick = { viewModel.rerunFailedJobs(run.id) }) { Text("Rerun Failed") }
                        }
                    }
                }
            }
        }

        if (state.selectedRunJobs.isNotEmpty() || state.selectedRunLogs != null) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = LocalAtonColors.current.codeSurface,
                    border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Run Jobs & Extracted Logs", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        state.selectedRunJobs.forEach { j ->
                            Text("Job: ${j.name} -> ${j.status} (${j.conclusion ?: "running"})", style = MaterialTheme.typography.labelMedium)
                        }
                        state.selectedRunLogs?.let { bundle ->
                            bundle.expiredOrUnavailableReason?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            bundle.entries.take(5).forEach { e ->
                                Text("=== ${e.fileName} ===\n${e.content.take(1500)}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GitHubReleasesScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    var showCreateRelease by remember { mutableStateOf(false) }
    var showCreateTag by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { showCreateRelease = true }, modifier = Modifier.weight(1f).testTag("github_create_release_btn")) {
                Text("New Release")
            }
            OutlinedButton(onClick = { showCreateTag = true }, modifier = Modifier.weight(1f)) {
                Text("New Tag")
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("RELEASES (${state.releases.size})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(state.releases, key = { it.id }) { rel ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${rel.tagName} · ${rel.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { viewModel.deleteRelease(rel.id, rel.tagName) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete release", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        if (rel.body.isNotBlank()) Text(rel.body.take(240), style = MaterialTheme.typography.bodySmall)
                        Text("Assets: ${rel.assets.size}${if (rel.isPrerelease) " · Pre-release" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            item { Text("GIT TAGS (${state.tags.size})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(state.tags, key = { it.name }) { tag ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(tag.name, style = MaterialTheme.typography.titleSmall)
                            Text("SHA ${tag.commitSha.take(7)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { viewModel.deleteTag(tag.name) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete tag", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    if (showCreateRelease) {
        var tag by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        var prerelease by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showCreateRelease = false },
            title = { Text("Publish Release") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("Tag name (e.g. v1.0.0)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Release title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Release notes") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Pre-release")
                        Switch(checked = prerelease, onCheckedChange = { prerelease = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showCreateRelease = false
                    viewModel.createRelease(tag, name, notes, state.selectedBranch.ifBlank { state.selectedRepo?.defaultBranch ?: "main" }, prerelease)
                }, enabled = tag.isNotBlank()) { Text("Publish") }
            },
            dismissButton = { TextButton(onClick = { showCreateRelease = false }) { Text("Cancel") } }
        )
    }

    if (showCreateTag) {
        var tag by remember { mutableStateOf("") }
        val defaultSha = state.branches.firstOrNull { it.name == state.selectedBranch }?.commitSha.orEmpty()
        var targetSha by remember { mutableStateOf(defaultSha) }
        AlertDialog(
            onDismissRequest = { showCreateTag = false },
            title = { Text("Create Git Tag") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("Tag name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = targetSha, onValueChange = { targetSha = it }, label = { Text("Target Commit SHA") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    showCreateTag = false
                    viewModel.createTag(tag, targetSha)
                }, enabled = tag.isNotBlank() && targetSha.isNotBlank()) { Text("Create Tag") }
            },
            dismissButton = { TextButton(onClick = { showCreateTag = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun GitHubGistsScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    var showCreateGist by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { showCreateGist = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Create Gist")
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.gists, key = { it.id }) { gist ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(gist.files.joinToString(", ") { it.filename }.ifBlank { gist.id }, style = MaterialTheme.typography.titleSmall)
                            Text("${if (gist.isPublic) "Public" else "Secret"} · ${gist.description.ifBlank { "No description" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { viewModel.deleteGist(gist.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete gist", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    if (showCreateGist) {
        var desc by remember { mutableStateOf("") }
        var filename by remember { mutableStateOf("snippet.txt") }
        var content by remember { mutableStateOf("") }
        var isPublic by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showCreateGist = false },
            title = { Text("Create GitHub Gist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = filename, onValueChange = { filename = it }, label = { Text("Filename") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Content") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Public Gist")
                        Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showCreateGist = false
                    viewModel.createGist(desc, filename, content, isPublic)
                }, enabled = filename.isNotBlank() && content.isNotBlank()) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateGist = false }) { Text("Cancel") } }
        )
    }
}
