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
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens

@Composable
fun GitHubActionsScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    val themeTokens = LocalAtonTokens.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionLabel(text = "Workflows (${state.workflows.size})")
        }
        items(state.workflows, key = { it.id }) { wf ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = themeTokens.surface.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(wf.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        Text("${wf.path} · ${wf.state}", style = AtonMonoTypography.small, color = themeTokens.text.secondary)
                    }
                    Button(
                        onClick = { viewModel.triggerWorkflow(wf.id.toString(), state.selectedBranch.ifBlank { state.selectedRepo?.defaultBranch ?: "main" }) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = themeTokens.accent.primaryContainer,
                            contentColor = themeTokens.accent.onPrimaryContainer
                        )
                    ) {
                        Text("Run")
                    }
                }
            }
        }

        item {
            SectionLabel(text = "Recent workflow runs")
        }
        items(state.workflowRuns, key = { it.id }) { run ->
            val runTone = when {
                run.conclusion == "success" -> StatusChipTone.SUCCESS
                run.conclusion == "failure" -> StatusChipTone.ERROR
                run.status == "in_progress" || run.status == "queued" -> StatusChipTone.INFO
                else -> StatusChipTone.NEUTRAL
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = themeTokens.surface.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { viewModel.inspectWorkflowRun(run.id) }
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "#${run.runNumber} ${run.name}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        StatusChip(
                            text = "${run.status}${run.conclusion?.let { " · $it" }.orEmpty()}",
                            tone = runTone
                        )
                    }
                    Text("Branch: ${run.headBranch} (${run.event})", style = AtonMonoTypography.small, color = themeTokens.text.secondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.inspectWorkflowRun(run.id) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.surface.surfaceHigh,
                                contentColor = themeTokens.text.primary
                            )
                        ) { Text("Jobs & logs") }
                        if (run.status == "in_progress" || run.status == "queued") {
                            Button(
                                onClick = { viewModel.cancelRun(run.id) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = themeTokens.status.dangerContainer,
                                    contentColor = themeTokens.status.onDangerContainer
                                )
                            ) { Text("Cancel") }
                        } else if (run.conclusion == "failure") {
                            Button(
                                onClick = { viewModel.rerunFailedJobs(run.id) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = themeTokens.accent.primaryContainer,
                                    contentColor = themeTokens.accent.onPrimaryContainer
                                )
                            ) { Text("Rerun failed") }
                        }
                    }
                }
            }
        }

        if (state.selectedRunJobs.isNotEmpty() || state.selectedRunLogs != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LocalAtonTokens.current.code.background,
                    border = BorderStroke(1.dp, LocalAtonTokens.current.line.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Run jobs & extracted logs", style = MaterialTheme.typography.titleSmall, color = themeTokens.accent.primary)
                        state.selectedRunJobs.forEach { j ->
                            Text("Job: ${j.name} -> ${j.status} (${j.conclusion ?: "running"})", style = AtonMonoTypography.small)
                        }
                        state.selectedRunLogs?.let { bundle ->
                            bundle.expiredOrUnavailableReason?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            bundle.entries.take(5).forEach { e ->
                                Text("=== ${e.fileName} ===\n${e.content.take(1500)}", style = AtonMonoTypography.small)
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
    val themeTokens = LocalAtonTokens.current
    var showCreateRelease by remember { mutableStateOf(false) }
    var showCreateTag by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { showCreateRelease = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("github_create_release_btn"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.fill.primary,
                    contentColor = themeTokens.fill.onPrimary
                ),
            ) {
                Text("New release")
            }
            Button(
                onClick = { showCreateTag = true },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.surface.surfaceHigh,
                    contentColor = themeTokens.text.primary
                ),
                modifier = Modifier.weight(1f)
            ) {
                Text("New tag")
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionLabel(text = "Releases (${state.releases.size})") }
            items(state.releases, key = { it.id }) { rel ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = themeTokens.surface.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${rel.tagName} · ${rel.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            IconButton(onClick = { viewModel.deleteRelease(rel.id, rel.tagName) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete release", tint = themeTokens.status.danger)
                            }
                        }
                        if (rel.body.isNotBlank()) Text(rel.body.take(240), style = MaterialTheme.typography.bodySmall)
                        Text("Assets: ${rel.assets.size}${if (rel.isPrerelease) " · Pre-release" else ""}", style = MaterialTheme.typography.labelSmall, color = themeTokens.accent.primary)
                    }
                }
            }

            item { SectionLabel(text = "Git tags (${state.tags.size})") }
            items(state.tags, key = { it.name }) { tag ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = themeTokens.surface.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(tag.name, style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold))
                            Text("SHA ${tag.commitSha.take(7)}", style = AtonMonoTypography.small, color = themeTokens.text.secondary)
                        }
                        IconButton(onClick = { viewModel.deleteTag(tag.name) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete tag", tint = themeTokens.status.danger)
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Publish release", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("Tag name (e.g. v1.0.0)") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Release title") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Release notes") }, minLines = 3, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Pre-release")
                        Switch(checked = prerelease, onCheckedChange = { prerelease = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateRelease = false
                        viewModel.createRelease(tag, name, notes, state.selectedBranch.ifBlank { state.selectedRepo?.defaultBranch ?: "main" }, prerelease)
                    },
                    enabled = tag.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Publish") }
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Create Git tag", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("Tag name") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = targetSha, onValueChange = { targetSha = it }, label = { Text("Target commit SHA") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.small, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateTag = false
                        viewModel.createTag(tag, targetSha)
                    },
                    enabled = tag.isNotBlank() && targetSha.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Create tag") }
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
    val themeTokens = LocalAtonTokens.current
    var showCreateGist by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = { showCreateGist = true },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = themeTokens.fill.primary,
                contentColor = themeTokens.fill.onPrimary
            ),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Create gist")
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.gists, key = { it.id }) { gist ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = themeTokens.surface.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = gist.files.joinToString(", ") { it.filename }.ifBlank { gist.id },
                                style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                "${if (gist.isPublic) "Public" else "Secret"} · ${gist.description.ifBlank { "No description" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.text.secondary
                            )
                        }
                        IconButton(onClick = { viewModel.deleteGist(gist.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete gist", tint = themeTokens.status.danger)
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Create GitHub gist", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = filename, onValueChange = { filename = it }, label = { Text("Filename") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Content") }, minLines = 4, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.small, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Public gist")
                        Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateGist = false
                        viewModel.createGist(desc, filename, content, isPublic)
                    },
                    enabled = filename.isNotBlank() && content.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateGist = false }) { Text("Cancel") } }
        )
    }
}
