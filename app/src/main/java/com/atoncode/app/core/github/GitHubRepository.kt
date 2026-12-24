package com.atoncode.app.core.github

import com.atoncode.app.core.database.*
import com.atoncode.app.core.security.SecureKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Facade and lifecycle owner for Phase 8 Full GitHub Control Engine.
 * Coordinates authentication, repositories, files, branches, commits/sync, PRs, issues,
 * Actions, releases/tags, gists, fine-grained permissions, and dynamic AI Agent tools.
 */
class GitHubRepository(
    accountDao: GitHubAccountDao,
    repoDao: GitHubRepositoryDao,
    branchDao: GitHubBranchDao,
    permissionDao: GitHubPermissionDao,
    historyDao: GitHubOperationHistoryDao,
    tokenStore: GitHubTokenStore,
    val preferencesSource: GitHubPreferencesSource? = null,
    val apiClient: GitHubApiClient = GitHubApiClient()
) {
    constructor(
        db: AtonDatabase,
        tokenStore: GitHubTokenStore,
        preferencesSource: GitHubPreferencesSource? = null,
        apiClient: GitHubApiClient = GitHubApiClient()
    ) : this(
        accountDao = db.githubAccountDao(),
        repoDao = db.githubRepositoryDao(),
        branchDao = db.githubBranchDao(),
        permissionDao = db.githubPermissionDao(),
        historyDao = db.githubOperationHistoryDao(),
        tokenStore = tokenStore,
        preferencesSource = preferencesSource,
        apiClient = apiClient
    )

    constructor(
        db: AtonDatabase,
        keyStore: SecureKeyStore,
        preferencesSource: GitHubPreferencesSource? = null,
        apiClient: GitHubApiClient = GitHubApiClient()
    ) : this(
        db = db,
        tokenStore = KeystoreGitHubTokenStore(keyStore),
        preferencesSource = preferencesSource,
        apiClient = apiClient
    )

    val authManager = GitHubAuthManager(
        apiClient = apiClient,
        accountDao = accountDao,
        tokenStore = tokenStore
    )

    val repositoryManager = GitHubRepositoryManager(
        apiClient = apiClient,
        authManager = authManager,
        repoDao = repoDao
    )

    val fileManager = GitHubFileManager(
        apiClient = apiClient,
        authManager = authManager
    )

    val branchManager = GitHubBranchManager(
        apiClient = apiClient,
        authManager = authManager,
        branchDao = branchDao
    )

    val commitManager = GitHubCommitManager(
        apiClient = apiClient,
        authManager = authManager,
        fileManager = fileManager
    )

    val pullRequestManager = GitHubPullRequestManager(
        apiClient = apiClient,
        authManager = authManager
    )

    val issuesManager = GitHubIssuesManager(
        apiClient = apiClient,
        authManager = authManager
    )

    val actionsManager = GitHubActionsManager(
        apiClient = apiClient,
        authManager = authManager
    )

    val releaseManager = GitHubReleaseManager(
        apiClient = apiClient,
        authManager = authManager
    )

    val gistManager = GitHubGistManager(
        apiClient = apiClient,
        authManager = authManager
    )

    val permissionManager = GitHubPermissionManager(
        permissionDao = permissionDao,
        historyDao = historyDao
    )

    val toolRegistry = GitHubToolRegistry(this)

    val activeAccountFlow: Flow<GitHubAccountEntity?> = authManager.activeAccountFlow

    private val _selectedRepo = MutableStateFlow<GitHubRepo?>(null)
    val selectedRepo: StateFlow<GitHubRepo?> = _selectedRepo.asStateFlow()

    suspend fun currentPermissionMode(): GitHubPermissionMode {
        val raw = preferencesSource?.readGitHubPreferences()?.permissionMode
            ?: return GitHubPermissionMode.ASK_EVERY_TIME
        return runCatching { GitHubPermissionMode.valueOf(raw) }
            .getOrDefault(GitHubPermissionMode.ASK_EVERY_TIME)
    }

    suspend fun setPermissionMode(mode: GitHubPermissionMode) {
        preferencesSource?.setGitHubPermissionMode(mode.name)
    }

    suspend fun selectRepository(repo: GitHubRepo, branch: String = repo.defaultBranch) {
        _selectedRepo.value = repo
        val account = authManager.getActiveAccount()
        if (account != null) {
            repositoryManager.markRepositoryAccessed(account.id, repo.fullName)
            preferencesSource?.setGitHubSelection(
                accountId = account.id,
                owner = repo.owner,
                repo = repo.name,
                branch = branch.ifBlank { repo.defaultBranch }
            )
        }
    }

    suspend fun refreshSelectedRepositoryIfConfigured(): GitHubRepo? {
        val prefs = preferencesSource?.readGitHubPreferences() ?: return _selectedRepo.value
        if (prefs.selectedOwner.isBlank() || prefs.selectedRepo.isBlank()) return _selectedRepo.value
        val active = authManager.getActiveAccount() ?: return null
        if (!active.isConnected) return null
        val loaded = repositoryManager.getRepositoryDetails(prefs.selectedOwner, prefs.selectedRepo).getOrNull()
        if (loaded != null) _selectedRepo.value = loaded
        return loaded
    }

    suspend fun clearSelection() {
        _selectedRepo.value = null
        preferencesSource?.clearGitHubSelection()
    }
}
