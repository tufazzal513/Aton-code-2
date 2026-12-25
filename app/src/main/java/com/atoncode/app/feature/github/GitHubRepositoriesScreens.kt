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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.github.GitHubRepoFilter
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.SettingsCard
import com.atoncode.app.core.ui.components.SettingsItemRow
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens

@Composable
fun GitHubRepositoriesScreen(
    state: GitHubUiState,
    viewModel: GitHubViewModel
) {
    val themeTokens = LocalAtonTokens.current
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = state.repoSearchQuery,
            onValueChange = { viewModel.setRepoSearchQuery(it) },
            placeholder = { Text("Search GitHub repositories…") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = themeTokens.surface.card,
                unfocusedContainerColor = themeTokens.surface.surface
            ),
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
                    shape = RoundedCornerShape(8.dp),
                    border = null,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = themeTokens.surface.card,
                        selectedContainerColor = themeTokens.accent.primaryContainer,
                        selectedLabelColor = themeTokens.accent.onPrimaryContainer
                    ),
                    label = { Text(filter.label) },
                    modifier = Modifier.testTag("github_repo_filter_${filter.name.lowercase()}")
                )
            }
        }

        if (state.repositories.isEmpty() && !state.isLoading) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No repositories loaded. Tap Search or choose another filter.", color = themeTokens.text.secondary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(state.repositories, key = { it.fullName }) { repo ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = themeTokens.surface.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { viewModel.openRepository(repo) }
                            .testTag("github_repo_card_${repo.fullName}")
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = repo.fullName,
                                    style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold),
                                    color = themeTokens.text.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusChip(
                                    text = if (repo.isPrivate) "Private" else "Public",
                                    tone = if (repo.isPrivate) StatusChipTone.WARNING else StatusChipTone.NEUTRAL
                                )
                            }
                            if (repo.description.isNotBlank()) {
                                Text(repo.description, style = MaterialTheme.typography.bodySmall, color = themeTokens.text.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (repo.language.isNotBlank()) {
                                    Text(repo.language, style = MaterialTheme.typography.labelSmall, color = themeTokens.accent.primary)
                                }
                                Text("★ ${repo.stargazersCount}", style = MaterialTheme.typography.labelSmall, color = themeTokens.text.secondary)
                                Text(repo.defaultBranch, style = AtonMonoTypography.small, color = themeTokens.text.secondary)
                                if (repo.canPush) {
                                    Text("Push", style = MaterialTheme.typography.labelSmall, color = LocalAtonTokens.current.status.success)
                                }
                            }
                        }
                    }
                }

                item {
                    val pag = state.repoPagination
                    if (pag.hasPrev || pag.hasNext) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Button(
                                onClick = { viewModel.loadRepositories(state.repoFilter, (pag.currentPage - 1).coerceAtLeast(1)) },
                                enabled = pag.hasPrev,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = themeTokens.surface.surfaceHigh,
                                    contentColor = themeTokens.text.primary
                                )
                            ) { Text("Previous") }
                            Text("Page ${pag.currentPage}", modifier = Modifier.align(Alignment.CenterVertically))
                            Button(
                                onClick = { viewModel.loadRepositories(state.repoFilter, pag.nextPage ?: (pag.currentPage + 1)) },
                                enabled = pag.hasNext,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = themeTokens.surface.surfaceHigh,
                                    contentColor = themeTokens.text.primary
                                )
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
    val themeTokens = LocalAtonTokens.current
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
                shape = RoundedCornerShape(16.dp),
                color = themeTokens.surface.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = repo.fullName,
                            style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f)
                        )
                        StatusChip(
                            text = if (repo.isPrivate) "Private" else "Public",
                            tone = if (repo.isPrivate) StatusChipTone.WARNING else StatusChipTone.NEUTRAL
                        )
                    }
                    if (repo.description.isNotBlank()) {
                        Text(repo.description, style = MaterialTheme.typography.bodyMedium, color = themeTokens.text.secondary)
                    }
                    Text(
                        "Branch: ${state.selectedBranch} · Admin=${repo.canAdmin} · Push=${repo.canPush}",
                        style = AtonMonoTypography.small,
                        color = themeTokens.accent.primary
                    )
                    if (state.branches.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.branches) { br ->
                                FilterChip(
                                    selected = br.name == state.selectedBranch,
                                    onClick = { viewModel.selectBranch(br.name) },
                                    shape = RoundedCornerShape(8.dp),
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = themeTokens.surface.surface,
                                        selectedContainerColor = themeTokens.accent.primaryContainer,
                                        selectedLabelColor = themeTokens.accent.onPrimaryContainer
                                    ),
                                    label = { Text(br.name, style = AtonMonoTypography.small) }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Repository workspace") {
                SettingsItemRow("Files & code search", "Browse tree, read/edit files, commit changes", Icons.Rounded.FolderOpen, tileTint = AtonTileTint.BLUE, onClick = { viewModel.openFilesBrowser() }, testTag = "github_open_files_row")
                SettingsItemRow("Branches", "${state.branches.size} loaded · Create, delete, merge branches", Icons.Rounded.AltRoute, tileTint = AtonTileTint.PURPLE, onClick = { viewModel.loadBranchesScreen() }, testTag = "github_open_branches_row")
                SettingsItemRow("Commits & project sync", "Inspect diffs, compare branches, pull/push workspace", Icons.Rounded.Commit, tileTint = AtonTileTint.CYAN, onClick = { viewModel.loadCommitsScreen() }, testTag = "github_open_commits_row")
                SettingsItemRow("Pull requests", "Review diffs, comments, create & merge PRs", Icons.Rounded.MergeType, tileTint = AtonTileTint.GREEN, onClick = { viewModel.loadPullRequestsScreen() }, testTag = "github_open_prs_row")
                SettingsItemRow("Issues", "Search, create, comment, label, close/reopen", Icons.Rounded.BugReport, tileTint = AtonTileTint.AMBER, onClick = { viewModel.loadIssuesScreen() }, testTag = "github_open_issues_row")
                SettingsItemRow("GitHub Actions", "Workflows, run jobs, logs, dispatch & cancel", Icons.Rounded.PlayCircle, tileTint = AtonTileTint.BLUE, onClick = { viewModel.loadActionsScreen() }, testTag = "github_open_actions_row")
                SettingsItemRow("Releases & tags", "Manage releases, assets & Git tags", Icons.Rounded.NewReleases, tileTint = AtonTileTint.PURPLE, showDivider = false, onClick = { viewModel.loadReleasesScreen() }, testTag = "github_open_releases_row")
            }
        }

        item {
            SettingsCard(title = "Settings & governance") {
                SettingsItemRow(
                    title = "Edit repository settings",
                    subtitle = "Description, homepage, visibility, topics",
                    icon = Icons.Rounded.Settings,
                    tileTint = AtonTileTint.NEUTRAL,
                    onClick = { showSettingsDialog = true }
                )
                SettingsItemRow(
                    title = "Inspect branch protection, webhooks & collaborators",
                    subtitle = "Protection rule, ${state.collaborators.size} collaborators, ${state.webhooks.size} webhooks",
                    icon = Icons.Rounded.Security,
                    tileTint = AtonTileTint.AMBER,
                    showDivider = false,
                    onClick = { viewModel.loadRepoSecurityAndAdminInfo() }
                )
            }
        }

        state.branchProtection?.let { prot ->
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = themeTokens.surface.surface, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Branch protection (${prot.branch})", style = MaterialTheme.typography.titleSmall)
                        Text(prot.summary, style = MaterialTheme.typography.bodySmall)
                        if (state.collaborators.isNotEmpty()) {
                            Text("Collaborators: ${state.collaborators.joinToString { "${it.login}(${it.roleName})" }}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (state.webhooks.isNotEmpty()) {
                            Text("Webhooks: ${state.webhooks.joinToString { "${it.id}:${it.configUrl}" }}", style = AtonMonoTypography.small)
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = themeTokens.surface.surfaceHigh,
            title = { Text("Repository settings", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = homepage, onValueChange = { homepage = it }, label = { Text("Homepage URL") }, singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = AtonMonoTypography.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = topics, onValueChange = { topics = it }, label = { Text("Topics (comma-separated)") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Private repository")
                        Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSettingsDialog = false
                        viewModel.updateRepoSettings(desc, homepage, isPrivate, topics)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeTokens.fill.primary,
                        contentColor = themeTokens.fill.onPrimary
                    ),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSettingsDialog = false }) { Text("Cancel") } }
        )
    }
}
