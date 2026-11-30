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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.github.GitHubRepoFilter
import com.atoncode.app.core.ui.components.SettingsCard
import com.atoncode.app.core.ui.components.SettingsItemRow
import com.atoncode.app.core.ui.theme.LocalAtonColors

@Composable
fun GitHubRepositoriesScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = state.repoSearchQuery,
            onValueChange = { viewModel.setRepoSearchQuery(it) },
            placeholder = { Text("Search GitHub repositories…") },
            singleLine = true,
            trailingIcon = {
                IconButton(onClick = { viewModel.loadRepositories(state.repoFilter, page = 1) }) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search repositories")
                }
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("github_repo_search_input")
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            items(GitHubRepoFilter.entries) { filter ->
                FilterChip(
                    selected = state.repoFilter == filter,
                    onClick = { viewModel.loadRepositories(filter, page = 1) },
                    label = { Text(filter.label) },
                    modifier = Modifier.testTag("github_repo_filter_${filter.name.lowercase()}")
                )
            }
        }

        if (state.repositories.isEmpty() && !state.isLoading) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No repositories loaded. Tap Search or choose another filter.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(state.repositories, key = { it.fullName }) { repo ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.openRepository(repo) }
                            .testTag("github_repo_card_${repo.fullName}")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(repo.fullName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = if (repo.isPrivate) "Private" else "Public",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (repo.description.isNotBlank()) {
                                Text(repo.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (repo.language.isNotBlank()) Text(repo.language, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text("★ ${repo.stargazersCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Branch: ${repo.defaultBranch}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (repo.canPush) Text("Push", style = MaterialTheme.typography.labelSmall, color = LocalAtonColors.current.success)
                            }
                        }
                    }
                }

                item {
                    val pag = state.repoPagination
                    if (pag.hasPrev || pag.hasNext) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            OutlinedButton(
                                onClick = { viewModel.loadRepositories(state.repoFilter, (pag.currentPage - 1).coerceAtLeast(1)) },
                                enabled = pag.hasPrev
                            ) { Text("Previous") }
                            Text("Page ${pag.currentPage}", modifier = Modifier.align(Alignment.CenterVertically))
                            OutlinedButton(
                                onClick = { viewModel.loadRepositories(state.repoFilter, pag.nextPage ?: (pag.currentPage + 1)) },
                                enabled = pag.hasNext
                            ) { Text("Next") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GitHubRepositoryDetailScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    val repo = state.selectedRepo
    if (repo == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No repository selected.")
        }
        return
    }

    var showSettingsDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(repo.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (repo.description.isNotBlank()) {
                        Text(repo.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "Visibility: ${if (repo.isPrivate) "Private" else "Public"} · Branch: ${state.selectedBranch} · Admin=${repo.canAdmin} Push=${repo.canPush}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (state.branches.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.branches) { br ->
                                FilterChip(
                                    selected = br.name == state.selectedBranch,
                                    onClick = { viewModel.selectBranch(br.name) },
                                    label = { Text(br.name) }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Repository Workspace") {
                SettingsItemRow("Files & Code Search", "Browse tree, read/edit files, commit changes", Icons.Rounded.FolderOpen, onClick = { viewModel.openFilesBrowser() }, testTag = "github_open_files_row")
                SettingsItemRow("Branches", "${state.branches.size} loaded · Create, delete, merge branches", Icons.Rounded.AltRoute, onClick = { viewModel.loadBranchesScreen() }, testTag = "github_open_branches_row")
                SettingsItemRow("Commits & Project Sync", "Inspect diffs, compare branches, pull/push workspace", Icons.Rounded.Commit, onClick = { viewModel.loadCommitsScreen() }, testTag = "github_open_commits_row")
                SettingsItemRow("Pull Requests", "Review diffs, comments, create & merge PRs", Icons.Rounded.MergeType, onClick = { viewModel.loadPullRequestsScreen() }, testTag = "github_open_prs_row")
                SettingsItemRow("Issues", "Search, create, comment, label, close/reopen", Icons.Rounded.BugReport, onClick = { viewModel.loadIssuesScreen() }, testTag = "github_open_issues_row")
                SettingsItemRow("GitHub Actions", "Workflows, run jobs, logs, dispatch & cancel", Icons.Rounded.PlayCircle, onClick = { viewModel.loadActionsScreen() }, testTag = "github_open_actions_row")
                SettingsItemRow("Releases & Tags", "Manage releases, assets & Git tags", Icons.Rounded.NewReleases, showDivider = false, onClick = { viewModel.loadReleasesScreen() }, testTag = "github_open_releases_row")
            }
        }

        item {
            SettingsCard(title = "Settings & Governance") {
                SettingsItemRow(
                    title = "Edit Repository Settings",
                    subtitle = "Description, homepage, visibility, topics",
                    icon = Icons.Rounded.Settings,
                    onClick = { showSettingsDialog = true }
                )
                SettingsItemRow(
                    title = "Inspect Branch Protection, Webhooks & Collaborators",
                    subtitle = "Protection rule, ${state.collaborators.size} collaborators, ${state.webhooks.size} webhooks",
                    icon = Icons.Rounded.Security,
                    showDivider = false,
                    onClick = { viewModel.loadRepoSecurityAndAdminInfo() }
                )
            }
        }

        state.branchProtection?.let { prot ->
            item {
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Branch Protection (${prot.branch})", style = MaterialTheme.typography.titleSmall)
                        Text(prot.summary, style = MaterialTheme.typography.bodySmall)
                        if (state.collaborators.isNotEmpty()) {
                            Text("Collaborators: ${state.collaborators.joinToString { "${it.login}(${it.roleName})" }}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (state.webhooks.isNotEmpty()) {
                            Text("Webhooks: ${state.webhooks.joinToString { "${it.id}:${it.configUrl}" }}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    if (showSettingsDialog) {
        var desc by remember { mutableStateOf(repo.description) }
        var homepage by remember { mutableStateOf(repo.homepage) }
        var topics by remember { mutableStateOf(repo.topics.joinToString(", ")) }
        var isPrivate by remember { mutableStateOf(repo.isPrivate) }
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Repository Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = homepage, onValueChange = { homepage = it }, label = { Text("Homepage URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = topics, onValueChange = { topics = it }, label = { Text("Topics (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Private Repository")
                        Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showSettingsDialog = false
                    viewModel.updateRepoSettings(desc, homepage, isPrivate, topics)
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSettingsDialog = false }) { Text("Cancel") } }
        )
    }
}
