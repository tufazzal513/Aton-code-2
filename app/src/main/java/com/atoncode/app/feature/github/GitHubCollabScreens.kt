package com.atoncode.app.feature.github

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
import com.atoncode.app.core.github.IssueStateFilter
import com.atoncode.app.core.github.MergeMethod
import com.atoncode.app.core.github.PullRequestStateFilter
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens

@Composable
fun GitHubPullRequestsScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    val themeTokens = LocalAtonTokens.current
    var showCreatePr by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PullRequestStateFilter.entries) { filter ->
                    FilterChip(
                        selected = state.prFilter == filter,
                        onClick = { viewModel.loadPullRequestsScreen(filter) },
                        shape = RoundedCornerShape(8.dp),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = themeTokens.surface.card,
                            selectedContainerColor = themeTokens.accent.primaryContainer,
                            selectedLabelColor = themeTokens.accent.onPrimaryContainer
                        ),
                        label = { Text(filter.label) }
                    )
                }
            }
            Button(
                onClick = { showCreatePr = true },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.accent.primaryContainer,
                    contentColor = themeTokens.accent.onPrimaryContainer
                ),
                modifier = Modifier.testTag("github_create_pr_btn")
            ) {
                Text("New PR")
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(state.pullRequests, key = { it.number }) { pr ->
                val stateTone = when {
                    pr.state == "open" && !pr.isDraft -> StatusChipTone.SUCCESS
                    pr.isDraft -> StatusChipTone.NEUTRAL
                    else -> StatusChipTone.INFO
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = themeTokens.surface.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { viewModel.inspectPullRequest(pr.number) }
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "#${pr.number} · ${pr.title}",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            StatusChip(
                                text = if (pr.isDraft) "Draft" else pr.state,
                                tone = stateTone
                            )
                        }
                        Text(
                            text = "${pr.headBranch} -> ${pr.baseBranch}",
                            style = AtonMonoTypography.small,
                            color = themeTokens.accent.primary
                        )
                        Text(
                            text = "by @${pr.authorLogin}",
                            style = MaterialTheme.typography.bodySmall,
                            color = themeTokens.text.secondary
                        )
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("PR #${pr.number}: ${pr.title}", style = MaterialTheme.typography.titleLarge) },
            text = {
                LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text("${pr.headBranch} -> ${pr.baseBranch} · ${pr.changedFilesCount} files (+${pr.additions}/-${pr.deletions})", style = AtonMonoTypography.small, color = themeTokens.accent.primary)
                        if (pr.body.isNotBlank()) Text(pr.body, style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.selectedPrFiles.isNotEmpty()) {
                        item { Text("Changed files (${state.selectedPrFiles.size})", style = MaterialTheme.typography.labelLarge) }
                        items(state.selectedPrFiles.take(15)) { f ->
                            Text("- ${f.filename} (${f.status}, +${f.additions}/-${f.deletions})", style = AtonMonoTypography.small)
                        }
                    }
                    if (state.selectedPrComments.isNotEmpty()) {
                        item { Text("Comments (${state.selectedPrComments.size})", style = MaterialTheme.typography.labelLarge) }
                        items(state.selectedPrComments.take(10)) { c ->
                            Text("@${c.authorLogin}: ${c.body}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    item {
                        OutlinedTextField(value = commentText, onValueChange = { commentText = it }, label = { Text("Add comment") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { viewModel.addPrComment(pr.number, commentText); commentText = "" }, enabled = commentText.isNotBlank()) { Text("Post comment") }
                        OutlinedTextField(value = reviewerText, onValueChange = { reviewerText = it }, label = { Text("Request reviewers (comma-separated)") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { viewModel.requestPrReviewers(pr.number, reviewerText); reviewerText = "" }, enabled = reviewerText.isNotBlank()) { Text("Request reviewers") }
                        if (pr.state == "open") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(MergeMethod.entries) { m ->
                                    FilterChip(
                                        selected = mergeMethod == m,
                                        onClick = { mergeMethod = m },
                                        shape = RoundedCornerShape(8.dp),
                                        border = null,
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = themeTokens.surface.surface,
                                            selectedContainerColor = themeTokens.accent.primaryContainer,
                                            selectedLabelColor = themeTokens.accent.onPrimaryContainer
                                        ),
                                        label = { Text(m.apiValue) }
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (pr.state == "open") {
                        Button(
                            onClick = { viewModel.togglePrState(pr.number, "closed") },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.surface.card,
                                contentColor = themeTokens.text.primary
                            )
                        ) { Text("Close") }
                        Button(
                            onClick = { viewModel.mergePullRequest(pr.number, mergeMethod) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.fill.primary,
                                contentColor = themeTokens.fill.onPrimary
                            ),
                        ) { Text("Merge") }
                    } else {
                        Button(
                            onClick = { viewModel.togglePrState(pr.number, "open") },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeTokens.fill.primary,
                                contentColor = themeTokens.fill.onPrimary
                            ),
                        ) { Text("Reopen") }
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Create pull request", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = head, onValueChange = { head = it }, label = { Text("Head branch") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = base, onValueChange = { base = it }, label = { Text("Base branch") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Description") }, minLines = 3, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Create as draft")
                        Switch(checked = draft, onCheckedChange = { draft = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreatePr = false
                        viewModel.createPullRequest(title, head, base, body, draft)
                    },
                    enabled = title.isNotBlank() && head.isNotBlank() && base.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Create PR") }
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
    val themeTokens = LocalAtonTokens.current
    var search by remember { mutableStateOf("") }
    var showCreateIssue by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search issues…") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = themeTokens.surface.card,
                    unfocusedContainerColor = themeTokens.surface.surface
                ),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { viewModel.loadIssuesScreen(state.issueFilter, search) }) {
                Icon(Icons.Rounded.Search, contentDescription = "Search issues")
            }
            Button(
                onClick = { showCreateIssue = true },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeTokens.accent.primaryContainer,
                    contentColor = themeTokens.accent.onPrimaryContainer
                ),
                modifier = Modifier.testTag("github_create_issue_btn")
            ) {
                Text("New")
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            items(IssueStateFilter.entries) { f ->
                FilterChip(
                    selected = state.issueFilter == f,
                    onClick = { viewModel.loadIssuesScreen(f, search) },
                    shape = RoundedCornerShape(8.dp),
                    border = null,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = themeTokens.surface.card,
                        selectedContainerColor = themeTokens.accent.primaryContainer,
                        selectedLabelColor = themeTokens.accent.onPrimaryContainer
                    ),
                    label = { Text(f.label) }
                )
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(state.issues, key = { it.number }) { issue ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = themeTokens.surface.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { viewModel.inspectIssue(issue.number) }
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "#${issue.number} · ${issue.title}",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            StatusChip(
                                text = issue.state,
                                tone = if (issue.state == "open") StatusChipTone.SUCCESS else StatusChipTone.NEUTRAL
                            )
                        }
                        Text("by @${issue.authorLogin} · ${issue.commentsCount} comments", style = MaterialTheme.typography.bodySmall, color = themeTokens.text.secondary)
                        if (issue.labels.isNotEmpty()) {
                            Text(issue.labels.joinToString(", "), style = MaterialTheme.typography.labelSmall, color = themeTokens.accent.primary)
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Issue #${issue.number}: ${issue.title}", style = MaterialTheme.typography.titleLarge) },
            text = {
                LazyColumn(modifier = Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text("State: ${issue.state} · Author: @${issue.authorLogin}", style = MaterialTheme.typography.labelMedium, color = themeTokens.accent.primary)
                        if (issue.body.isNotBlank()) Text(issue.body, style = MaterialTheme.typography.bodySmall)
                    }
                    items(state.selectedIssueComments) { c ->
                        Text("@${c.authorLogin}: ${c.body}", style = MaterialTheme.typography.bodySmall)
                    }
                    item {
                        OutlinedTextField(value = commentText, onValueChange = { commentText = it }, label = { Text("Add comment") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { viewModel.addIssueComment(issue.number, commentText); commentText = "" }, enabled = commentText.isNotBlank()) { Text("Comment") }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val next = if (issue.state == "open") "closed" else "open"
                        viewModel.toggleIssueState(issue.number, next)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text(if (issue.state == "open") "Close issue" else "Reopen") }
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Create GitHub issue", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Body") }, minLines = 3, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = labels, onValueChange = { labels = it }, label = { Text("Labels (comma-separated)") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = assignees, onValueChange = { assignees = it }, label = { Text("Assignees (comma-separated)") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateIssue = false
                        viewModel.createIssue(title, body, labels, assignees)
                    },
                    enabled = title.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateIssue = false }) { Text("Cancel") } }
        )
    }
}
