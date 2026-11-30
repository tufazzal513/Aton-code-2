package com.atoncode.app.core.github

import com.atoncode.app.core.database.*
import com.atoncode.app.core.security.SecureKeyStore
import com.atoncode.app.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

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
    val preferencesRepository: UserPreferencesRepository? = null,
    val apiClient: GitHubApiClient = GitHubApiClient()
) {
    constructor(
        db: AtonDatabase,
        tokenStore: GitHubTokenStore,
        preferencesRepository: UserPreferencesRepository? = null,
        apiClient: GitHubApiClient = GitHubApiClient()
    ) : this(
        accountDao = db.githubAccountDao(),
        repoDao = db.githubRepositoryDao(),
        branchDao = db.githubBranchDao(),
        permissionDao = db.githubPermissionDao(),
        historyDao = db.githubOperationHistoryDao(),
        tokenStore = tokenStore,
        preferencesRepository = preferencesRepository,
        apiClient = apiClient
    )

    constructor(
        db: AtonDatabase,
        keyStore: SecureKeyStore,
        preferencesRepository: UserPreferencesRepository? = null,
        apiClient: GitHubApiClient = GitHubApiClient()
    ) : this(
        db = db,
        tokenStore = KeystoreGitHubTokenStore(keyStore),
        preferencesRepository = preferencesRepository,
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
        val raw = preferencesRepository?.preferencesFlow?.first()?.githubPermissionMode
            ?: return GitHubPermissionMode.ASK_EVERY_TIME
        return runCatching { GitHubPermissionMode.valueOf(raw) }
            .getOrDefault(GitHubPermissionMode.ASK_EVERY_TIME)
    }

    suspend fun setPermissionMode(mode: GitHubPermissionMode) {
        preferencesRepository?.setGitHubPermissionMode(mode.name)
    }

    suspend fun selectRepository(repo: GitHubRepo, branch: String = repo.defaultBranch) {
        _selectedRepo.value = repo
        val account = authManager.getActiveAccount()
        if (account != null) {
            repositoryManager.markRepositoryAccessed(account.id, repo.fullName)
            preferencesRepository?.setGitHubSelection(
                accountId = account.id,
                owner = repo.owner,
                repo = repo.name,
                branch = branch.ifBlank { repo.defaultBranch }
            )
        }
    }

    suspend fun refreshSelectedRepositoryIfConfigured(): GitHubRepo? {
        val prefs = preferencesRepository?.preferencesFlow?.first() ?: return _selectedRepo.value
        if (prefs.githubSelectedOwner.isBlank() || prefs.githubSelectedRepo.isBlank()) return _selectedRepo.value
        val active = authManager.getActiveAccount() ?: return null
        if (!active.isConnected) return null
        val loaded = repositoryManager.getRepositoryDetails(prefs.githubSelectedOwner, prefs.githubSelectedRepo).getOrNull()
        if (loaded != null) _selectedRepo.value = loaded
        return loaded
    }

    suspend fun clearSelection() {
        _selectedRepo.value = null
        preferencesRepository?.clearGitHubSelection()
    }
}
