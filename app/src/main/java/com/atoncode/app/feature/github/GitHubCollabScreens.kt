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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.github.IssueStateFilter
import com.atoncode.app.core.github.MergeMethod
import com.atoncode.app.core.github.PullRequestStateFilter
import com.atoncode.app.core.ui.theme.LocalAtonColors

@Composable
fun GitHubPullRequestsScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    var showCreatePr by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PullRequestStateFilter.entries) { filter ->
                    FilterChip(
                        selected = state.prFilter == filter,
                        onClick = { viewModel.loadPullRequestsScreen(filter) },
                        label = { Text(filter.label) }
                    )
                }
            }
            FilledTonalButton(onClick = { showCreatePr = true }, modifier = Modifier.testTag("github_create_pr_btn")) {
                Text("New PR")
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(state.pullRequests, key = { it.number }) { pr ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.inspectPullRequest(pr.number) }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("#${pr.number} · ${pr.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("${pr.headBranch} -> ${pr.baseBranch} · ${pr.state}${if (pr.isDraft) " (Draft)" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text("by @${pr.authorLogin}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    state.selectedPr?.let { pr ->
        var commentText by remember { mutableStateOf("") }
        var reviewerText by remember { mutableStateOf("") }
        var mergeMethod by remember { mutableStateOf(MergeMethod.SQUASH) }
        AlertDialog(
            onDismissRequest = { viewModel.clearSelectedPr() },
            title = { Text("PR #${pr.number}: ${pr.title}") },
            text = {
                LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text("${pr.headBranch} -> ${pr.baseBranch} · ${pr.changedFilesCount} files (+${pr.additions}/-${pr.deletions})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        if (pr.body.isNotBlank()) Text(pr.body, style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.selectedPrFiles.isNotEmpty()) {
                        item { Text("Changed Files (${state.selectedPrFiles.size})", style = MaterialTheme.typography.labelLarge) }
                        items(state.selectedPrFiles.take(15)) { f ->
                            Text("- ${f.filename} (${f.status}, +${f.additions}/-${f.deletions})", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (state.selectedPrComments.isNotEmpty()) {
                        item { Text("Comments (${state.selectedPrComments.size})", style = MaterialTheme.typography.labelLarge) }
                        items(state.selectedPrComments.take(10)) { c ->
                            Text("@${c.authorLogin}: ${c.body}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    item {
                        OutlinedTextField(value = commentText, onValueChange = { commentText = it }, label = { Text("Add comment") }, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { viewModel.addPrComment(pr.number, commentText); commentText = "" }, enabled = commentText.isNotBlank()) { Text("Post Comment") }
                        OutlinedTextField(value = reviewerText, onValueChange = { reviewerText = it }, label = { Text("Request reviewers (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { viewModel.requestPrReviewers(pr.number, reviewerText); reviewerText = "" }, enabled = reviewerText.isNotBlank()) { Text("Request Reviewers") }
                        if (pr.state == "open") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(MergeMethod.entries) { m ->
                                    FilterChip(selected = mergeMethod == m, onClick = { mergeMethod = m }, label = { Text(m.apiValue) })
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (pr.state == "open") {
                        OutlinedButton(onClick = { viewModel.togglePrState(pr.number, "closed") }) { Text("Close") }
                        Button(onClick = { viewModel.mergePullRequest(pr.number, mergeMethod) }) { Text("Merge") }
                    } else {
                        Button(onClick = { viewModel.togglePrState(pr.number, "open") }) { Text("Reopen") }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { viewModel.clearSelectedPr() }) { Text("Done") } }
        )
    }

    if (showCreatePr) {
        var title by remember { mutableStateOf("") }
        var head by remember { mutableStateOf(state.selectedBranch) }
        var base by remember { mutableStateOf(state.selectedRepo?.defaultBranch ?: "main") }
        var body by remember { mutableStateOf("") }
        var draft by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showCreatePr = false },
            title = { Text("Create Pull Request") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = head, onValueChange = { head = it }, label = { Text("Head branch") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = base, onValueChange = { base = it }, label = { Text("Base branch") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Description") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Create as Draft")
                        Switch(checked = draft, onCheckedChange = { draft = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showCreatePr = false
                    viewModel.createPullRequest(title, head, base, body, draft)
                }, enabled = title.isNotBlank() && head.isNotBlank() && base.isNotBlank()) { Text("Create PR") }
            },
            dismissButton = { TextButton(onClick = { showCreatePr = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun GitHubIssuesScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    var search by remember { mutableStateOf("") }
    var showCreateIssue by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search issues…") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { viewModel.loadIssuesScreen(state.issueFilter, search) }) {
                Icon(Icons.Rounded.Search, contentDescription = "Search issues")
            }
            FilledTonalButton(onClick = { showCreateIssue = true }, modifier = Modifier.testTag("github_create_issue_btn")) {
                Text("New")
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            items(IssueStateFilter.entries) { f ->
                FilterChip(
                    selected = state.issueFilter == f,
                    onClick = { viewModel.loadIssuesScreen(f, search) },
                    label = { Text(f.label) }
                )
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(state.issues, key = { it.number }) { issue ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.inspectIssue(issue.number) }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("#${issue.number} · ${issue.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("[${issue.state}] by @${issue.authorLogin} · ${issue.commentsCount} comments", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (issue.labels.isNotEmpty()) {
                            Text(issue.labels.joinToString(", "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    state.selectedIssue?.let { issue ->
        var commentText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.clearSelectedIssue() },
            title = { Text("Issue #${issue.number}: ${issue.title}") },
            text = {
                LazyColumn(modifier = Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text("State: ${issue.state} · Author: @${issue.authorLogin}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        if (issue.body.isNotBlank()) Text(issue.body, style = MaterialTheme.typography.bodySmall)
                    }
                    items(state.selectedIssueComments) { c ->
                        Text("@${c.authorLogin}: ${c.body}", style = MaterialTheme.typography.bodySmall)
                    }
                    item {
                        OutlinedTextField(value = commentText, onValueChange = { commentText = it }, label = { Text("Add comment") }, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { viewModel.addIssueComment(issue.number, commentText); commentText = "" }, enabled = commentText.isNotBlank()) { Text("Comment") }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val next = if (issue.state == "open") "closed" else "open"
                    viewModel.toggleIssueState(issue.number, next)
                }) { Text(if (issue.state == "open") "Close Issue" else "Reopen") }
            },
            dismissButton = { TextButton(onClick = { viewModel.clearSelectedIssue() }) { Text("Done") } }
        )
    }

    if (showCreateIssue) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var labels by remember { mutableStateOf("") }
        var assignees by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateIssue = false },
            title = { Text("Create GitHub Issue") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Body") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = labels, onValueChange = { labels = it }, label = { Text("Labels (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = assignees, onValueChange = { assignees = it }, label = { Text("Assignees (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    showCreateIssue = false
                    viewModel.createIssue(title, body, labels, assignees)
                }, enabled = title.isNotBlank()) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateIssue = false }) { Text("Cancel") } }
        )
    }
}
