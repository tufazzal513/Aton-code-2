package com.atoncode.app.feature.github

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.database.GitHubAccountEntity
import com.atoncode.app.core.database.GitHubOperationHistoryEntity
import com.atoncode.app.core.database.GitHubPermissionEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.github.*
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.domain.model.PermissionDecision
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class GitHubSection {
    HOME, LOGIN, REPOSITORIES, REPO_DETAIL, FILES, FILE_VIEWER,
    BRANCHES, COMMITS, PULL_REQUESTS, ISSUES, ACTIONS, RELEASES, GISTS
}

data class GitHubUiState(
    val currentSection: GitHubSection = GitHubSection.HOME,
    val accounts: List<GitHubAccountEntity> = emptyList(),
    val activeAccount: GitHubAccountEntity? = null,
    val pkceSession: GitHubPkceSession? = null,
    val deviceCode: GitHubDeviceCodeResponse? = null,
    val isPollingDevice: Boolean = false,
    val permissionMode: GitHubPermissionMode = GitHubPermissionMode.ASK_EVERY_TIME,
    val permissionRules: List<GitHubPermissionEntity> = emptyList(),
    val operationHistory: List<GitHubOperationHistoryEntity> = emptyList(),
    val pendingApproval: GitHubApprovalRequest? = null,

    // Repositories
    val repoFilter: GitHubRepoFilter = GitHubRepoFilter.ALL,
    val repoSearchQuery: String = "",
    val repositories: List<GitHubRepo> = emptyList(),
    val repoPagination: GitHubPagination = GitHubPagination(),
    val selectedRepo: GitHubRepo? = null,
    val selectedBranch: String = "",
    val collaborators: List<GitHubCollaborator> = emptyList(),
    val webhooks: List<GitHubWebhook> = emptyList(),
    val branchProtection: GitHubBranchProtection? = null,

    // Files
    val currentPath: String = "",
    val directoryItems: List<GitHubContentItem> = emptyList(),
    val codeSearchResults: List<GitHubCodeSearchHit> = emptyList(),
    val viewedFile: GitHubFileContent? = null,
    val viewedFileHistory: List<GitHubCommitSummary> = emptyList(),

    // Branches & Commits & Sync
    val branches: List<GitHubBranch> = emptyList(),
    val commits: List<GitHubCommitSummary> = emptyList(),
    val selectedCommitDetail: GitHubCommitDetail? = null,
    val branchCompareResult: GitHubCompareResult? = null,
    val workspaceSyncStatus: GitHubWorkspaceSyncStatus? = null,
    val availableProjects: List<ProjectEntity> = emptyList(),
    val selectedProjectId: String = "",

    // Pull Requests & Issues
    val prFilter: PullRequestStateFilter = PullRequestStateFilter.OPEN,
    val pullRequests: List<GitHubPullRequest> = emptyList(),
    val selectedPr: GitHubPullRequest? = null,
    val selectedPrFiles: List<GitHubCommitFileDiff> = emptyList(),
    val selectedPrCommits: List<GitHubCommitSummary> = emptyList(),
    val selectedPrComments: List<GitHubIssueComment> = emptyList(),

    val issueFilter: IssueStateFilter = IssueStateFilter.OPEN,
    val issues: List<GitHubIssue> = emptyList(),
    val selectedIssue: GitHubIssue? = null,
    val selectedIssueComments: List<GitHubIssueComment> = emptyList(),

    // Actions, Releases, Gists
    val workflows: List<GitHubWorkflow> = emptyList(),
    val workflowRuns: List<GitHubWorkflowRun> = emptyList(),
    val selectedRunJobs: List<GitHubWorkflowJob> = emptyList(),
    val selectedRunLogs: GitHubWorkflowLogsBundle? = null,
    val releases: List<GitHubRelease> = emptyList(),
    val tags: List<GitHubTag> = emptyList(),
    val gists: List<GitHubGist> = emptyList(),

    val isLoading: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class GitHubViewModel(
    private val atonRepository: AtonRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val gh: GitHubRepository = atonRepository.gitHubRepository
    private val sectionHistory = ArrayDeque<GitHubSection>()
    private val approvalDeferreds = ConcurrentHashMap<String, CompletableDeferred<GitHubApprovalDecision>>()

    private val _uiState = MutableStateFlow(GitHubUiState())
    val uiState: StateFlow<GitHubUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                gh.authManager.accounts,
                gh.authManager.activeAccountFlow,
                gh.permissionManager.rules,
                gh.permissionManager.operationHistory,
                preferencesRepository.preferencesFlow,
                atonRepository.projects
            ) { arr ->
                @Suppress("UNCHECKED_CAST")
                val accounts = arr[0] as List<GitHubAccountEntity>
                val active = arr[1] as GitHubAccountEntity?
                @Suppress("UNCHECKED_CAST")
                val rules = arr[2] as List<GitHubPermissionEntity>
                @Suppress("UNCHECKED_CAST")
                val history = arr[3] as List<GitHubOperationHistoryEntity>
                val prefs = arr[4] as com.atoncode.app.data.preferences.UserPreferences
                @Suppress("UNCHECKED_CAST")
                val projects = arr[5] as List<ProjectEntity>
                val mode = runCatching { GitHubPermissionMode.valueOf(prefs.githubPermissionMode) }
                    .getOrDefault(GitHubPermissionMode.ASK_EVERY_TIME)
                val targetProjId = _uiState.value.selectedProjectId.ifBlank { projects.firstOrNull()?.id.orEmpty() }
                _uiState.update { prev ->
                    prev.copy(
                        accounts = accounts,
                        activeAccount = active,
                        permissionRules = rules,
                        operationHistory = history,
                        permissionMode = mode,
                        availableProjects = projects,
                        selectedProjectId = targetProjId
                    )
                }
            }.collect()
        }

        viewModelScope.launch {
            gh.authManager.pendingPkceSession.collect { sess ->
                _uiState.update { it.copy(pkceSession = sess) }
            }
        }
        viewModelScope.launch {
            gh.authManager.lastOAuthEventMessage.collect { msg ->
                if (!msg.isNullOrBlank()) {
                    _uiState.update { it.copy(statusMessage = msg) }
                    gh.authManager.clearPendingOAuthEventMessage()
                    if (_uiState.value.currentSection == GitHubSection.LOGIN) {
                        navigateTo(GitHubSection.REPOSITORIES, clearStack = true)
                        loadRepositories()
                    }
                }
            }
        }
    }

    fun navigateTo(section: GitHubSection, clearStack: Boolean = false) {
        val current = _uiState.value.currentSection
        if (clearStack) {
            sectionHistory.clear()
        } else if (current != section) {
            sectionHistory.addLast(current)
        }
        _uiState.update { it.copy(currentSection = section, errorMessage = null) }
    }

    fun navigateBack(): Boolean {
        val prev = sectionHistory.removeLastOrNull() ?: return false
        _uiState.update { it.copy(currentSection = prev, errorMessage = null) }
        return true
    }

    fun clearBannerMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    // --- Approvals ---
    fun submitApprovalDecision(approvalId: String, decision: GitHubApprovalDecision) {
        approvalDeferreds.remove(approvalId)?.complete(decision)
        _uiState.update { it.copy(pendingApproval = null) }
    }

    private suspend fun executeGuarded(
        category: GitHubOperationCategory,
        operationName: String,
        actionTitle: String,
        actionSummary: String,
        affectedTarget: String,
        forceExplicit: Boolean = false,
        block: suspend () -> Result<Unit>
    ) {
        val account = gh.authManager.getActiveAccount()
        val repo = _uiState.value.selectedRepo
        val check = gh.permissionManager.evaluate(
            category = category,
            repoFullName = repo?.fullName,
            mode = _uiState.value.permissionMode,
            forceExplicitApproval = forceExplicit
        )
        if (check.outcome == GitHubPermissionOutcome.DENY) {
            gh.permissionManager.recordOperation(account?.id, repo?.fullName, category, operationName, affectedTarget, "DENIED", PermissionDecision.DENY.name, check.reason)
            _uiState.update { it.copy(errorMessage = check.reason) }
            return
        }

        var decisionLabel = "AUTO_ALLOWED"
        if (check.outcome == GitHubPermissionOutcome.REQUIRE_APPROVAL) {
            val req = GitHubApprovalRequest(
                approvalId = UUID.randomUUID().toString(),
                accountId = account?.id.orEmpty(),
                repoFullName = repo?.fullName ?: "Account",
                targetBranch = _uiState.value.selectedBranch.ifBlank { null },
                category = category,
                riskLevel = check.riskLevel,
                actionTitle = actionTitle,
                actionSummary = actionSummary,
                affectedTarget = affectedTarget,
                allowAlwaysOption = check.allowAlwaysOption
            )
            val deferred = CompletableDeferred<GitHubApprovalDecision>()
            approvalDeferreds[req.approvalId] = deferred
            _uiState.update { it.copy(pendingApproval = req) }
            val decision = deferred.await()
            decisionLabel = decision.name
            if (decision == GitHubApprovalDecision.DENY) {
                gh.permissionManager.recordOperation(account?.id, repo?.fullName, category, operationName, affectedTarget, "DENIED", decisionLabel, "Cancelled by user")
                _uiState.update { it.copy(statusMessage = "$actionTitle canceled by user.") }
                return
            }
            if (decision == GitHubApprovalDecision.ALLOW_CATEGORY_ALWAYS && check.allowAlwaysOption) {
                gh.permissionManager.persistRuleDecision(category, repo?.fullName ?: "GLOBAL", PermissionDecision.ALWAYS_ALLOW)
            }
        }

        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        val result = block()
        _uiState.update { it.copy(isLoading = false) }
        if (result.isSuccess) {
            gh.permissionManager.recordOperation(account?.id, repo?.fullName, category, operationName, affectedTarget, "COMPLETED", decisionLabel, null)
        } else {
            val rawMsg = result.exceptionOrNull()?.message ?: "Operation failed."
            val safeMsg = GitHubSecretRedactor.redact(rawMsg)
            gh.permissionManager.recordOperation(account?.id, repo?.fullName, category, operationName, affectedTarget, "FAILED", decisionLabel, safeMsg)
            _uiState.update { it.copy(errorMessage = safeMsg) }
        }
    }

    // --- Authentication ---
    fun startBrowserOAuth(
        clientId: String,
        redirectUri: String = GitHubAuthManager.DEFAULT_REDIRECT_URI,
        digitalAssetLinksVerified: Boolean = false
    ): GitHubPkceSession? {
        return runCatching {
            gh.authManager.startBrowserOAuthPkce(
                clientId = clientId,
                redirectUri = redirectUri,
                digitalAssetLinksVerified = digitalAssetLinksVerified
            )
        }
            .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message?.let(GitHubSecretRedactor::redact)) } }
            .getOrNull()
    }

    fun requestDeviceCode(clientId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = gh.authManager.requestDeviceCode(clientId)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    deviceCode = res.getOrNull(),
                    errorMessage = res.exceptionOrNull()?.message?.let(GitHubSecretRedactor::redact)
                )
            }
        }
    }

    fun pollDeviceAuthorization(clientId: String) {
        val code = _uiState.value.deviceCode ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isPollingDevice = true, errorMessage = null) }
            val res = gh.authManager.pollDeviceAccessToken(
                clientId = clientId,
                deviceCode = code.deviceCode,
                initialIntervalSeconds = code.intervalSeconds,
                expiresInSeconds = code.expiresInSeconds
            )
            _uiState.update {
                it.copy(
                    isPollingDevice = false,
                    deviceCode = if (res.isSuccess) null else it.deviceCode,
                    statusMessage = res.getOrNull()?.let { r -> "Connected as @${r.profile.login}" },
                    errorMessage = res.exceptionOrNull()?.message?.let(GitHubSecretRedactor::redact)
                )
            }
            if (res.isSuccess) {
                navigateTo(GitHubSection.REPOSITORIES, clearStack = true)
                loadRepositories()
            }
        }
    }

    fun connectWithPat(token: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = gh.authManager.connectWithPat(token)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    statusMessage = res.getOrNull()?.let { r -> "Connected as @${r.profile.login}" },
                    errorMessage = res.exceptionOrNull()?.message?.let(GitHubSecretRedactor::redact)
                )
            }
            if (res.isSuccess) {
                navigateTo(GitHubSection.HOME, clearStack = true)
                loadRepositories()
            }
        }
    }

    fun verifyActiveSession() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = gh.authManager.verifyActiveAccount()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    statusMessage = res.getOrNull()?.let { p -> "Verified active token for @${p.login}" },
                    errorMessage = res.exceptionOrNull()?.message?.let(GitHubSecretRedactor::redact)
                )
            }
        }
    }

    fun switchAccount(accountId: String) {
        viewModelScope.launch {
            gh.authManager.switchActiveAccount(accountId)
            gh.clearSelection()
            _uiState.update { it.copy(selectedRepo = null, repositories = emptyList(), statusMessage = "Switched GitHub account") }
            loadRepositories()
        }
    }

    fun disconnectAccount(accountId: String) {
        viewModelScope.launch {
            gh.authManager.disconnectAccount(accountId)
            gh.clearSelection()
            _uiState.update { it.copy(selectedRepo = null, repositories = emptyList(), statusMessage = "Disconnected GitHub account") }
        }
    }

    fun logoutAllAccounts() {
        viewModelScope.launch {
            gh.authManager.logoutAllAccounts()
            gh.clearSelection()
            _uiState.update {
                it.copy(
                    selectedRepo = null,
                    repositories = emptyList(),
                    deviceCode = null,
                    statusMessage = "Signed out all GitHub accounts and erased Keystore tokens"
                )
            }
        }
    }

    // --- Permissions & Rules ---
    fun setPermissionMode(mode: GitHubPermissionMode) {
        viewModelScope.launch {
            gh.setPermissionMode(mode)
            _uiState.update { it.copy(statusMessage = "GitHub permission mode: ${mode.label}") }
        }
    }

    fun updatePermissionRule(category: GitHubOperationCategory, scope: String, decision: PermissionDecision) {
        viewModelScope.launch {
            gh.permissionManager.persistRuleDecision(category, scope, decision)
        }
    }

    fun clearOperationHistory() {
        viewModelScope.launch {
            gh.permissionManager.clearOperationHistory()
            _uiState.update { it.copy(statusMessage = "Cleared GitHub operation history.") }
        }
    }

    // --- Repositories ---
    fun loadRepositories(filter: GitHubRepoFilter = _uiState.value.repoFilter, page: Int = 1) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, repoFilter = filter, errorMessage = null) }
            val q = _uiState.value.repoSearchQuery.trim()
            val res = if (q.isNotEmpty()) {
                gh.repositoryManager.searchRepositories(q, page)
            } else {
                gh.repositoryManager.listRepositories(filter, page)
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    repositories = res.getOrNull()?.items ?: it.repositories,
                    repoPagination = res.getOrNull()?.pagination ?: it.repoPagination,
                    errorMessage = res.exceptionOrNull()?.message
                )
            }
        }
    }

    fun setRepoSearchQuery(query: String) {
        _uiState.update { it.copy(repoSearchQuery = query) }
    }

    fun openRepository(repo: GitHubRepo) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, selectedRepo = repo, selectedBranch = repo.defaultBranch, errorMessage = null) }
            gh.selectRepository(repo, repo.defaultBranch)
            val details = gh.repositoryManager.getRepositoryDetails(repo.owner, repo.name).getOrDefault(repo)
            val branches = gh.branchManager.listBranches(details.owner, details.name, details.defaultBranch).getOrNull()?.items.orEmpty()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    selectedRepo = details,
                    selectedBranch = details.defaultBranch,
                    branches = branches
                )
            }
            navigateTo(GitHubSection.REPO_DETAIL)
        }
    }

    fun selectBranch(branch: String) {
        _uiState.update { it.copy(selectedBranch = branch) }
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch { gh.selectRepository(repo, branch) }
    }

    fun updateRepoSettings(description: String, homepage: String, isPrivate: Boolean, topicsCsv: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_SETTINGS,
                operationName = "update_repo_settings",
                actionTitle = "Update Repository Settings",
                actionSummary = "Update settings for ${repo.fullName} (private=$isPrivate)",
                affectedTarget = repo.fullName
            ) {
                val updated = gh.repositoryManager.updateRepositoryMetadata(repo.owner, repo.name, description, homepage, isPrivate).getOrThrow()
                val topics = topicsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val finalTopics = if (topics.isNotEmpty()) gh.repositoryManager.replaceRepositoryTopics(repo.owner, repo.name, topics).getOrDefault(updated.topics) else updated.topics
                _uiState.update { it.copy(selectedRepo = updated.copy(topics = finalTopics), statusMessage = "Updated ${updated.fullName} settings") }
                Result.success(Unit)
            }
        }
    }

    fun loadRepoSecurityAndAdminInfo() {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val collabs = gh.repositoryManager.listCollaborators(repo.owner, repo.name).getOrElse { emptyList() }
            val hooks = gh.repositoryManager.listWebhooks(repo.owner, repo.name).getOrElse { emptyList() }
            val prot = gh.repositoryManager.getBranchProtection(repo.owner, repo.name, _uiState.value.selectedBranch.ifBlank { repo.defaultBranch }).getOrNull()
            _uiState.update { it.copy(isLoading = false, collaborators = collabs, webhooks = hooks, branchProtection = prot) }
        }
    }

    // --- Files ---
    fun openFilesBrowser(path: String = "") {
        val repo = _uiState.value.selectedRepo ?: return
        val branch = _uiState.value.selectedBranch.ifBlank { repo.defaultBranch }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, currentPath = path, codeSearchResults = emptyList(), errorMessage = null) }
            val res = gh.fileManager.listDirectory(repo.owner, repo.name, path, branch)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    directoryItems = res.getOrElse { emptyList() },
                    errorMessage = res.exceptionOrNull()?.message
                )
            }
            if (_uiState.value.currentSection != GitHubSection.FILES) {
                navigateTo(GitHubSection.FILES)
            }
        }
    }

    fun searchRepoCode(query: String) {
        val repo = _uiState.value.selectedRepo ?: return
        val branch = _uiState.value.selectedBranch.ifBlank { repo.defaultBranch }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = gh.fileManager.searchCode(repo.owner, repo.name, query, branch)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    codeSearchResults = res.getOrElse { emptyList() },
                    errorMessage = res.exceptionOrNull()?.message
                )
            }
        }
    }

    fun openFileViewer(path: String) {
        val repo = _uiState.value.selectedRepo ?: return
        val branch = _uiState.value.selectedBranch.ifBlank { repo.defaultBranch }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = gh.fileManager.readFile(repo.owner, repo.name, path, branch)
            val hist = gh.fileManager.getFileCommitHistory(repo.owner, repo.name, path, branch).getOrElse { emptyList() }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    viewedFile = res.getOrNull(),
                    viewedFileHistory = hist,
                    errorMessage = res.exceptionOrNull()?.message
                )
            }
            if (res.isSuccess && _uiState.value.currentSection != GitHubSection.FILE_VIEWER) {
                navigateTo(GitHubSection.FILE_VIEWER)
            }
        }
    }

    fun saveRemoteFile(path: String, content: String, commitMessage: String, expectedSha: String?, createOnly: Boolean) {
        val repo = _uiState.value.selectedRepo ?: return
        val branch = _uiState.value.selectedBranch.ifBlank { repo.defaultBranch }
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_FILE_WRITE,
                operationName = if (createOnly) "create_file" else "update_file",
                actionTitle = if (createOnly) "Create GitHub File" else "Commit File Edit",
                actionSummary = "$commitMessage\nTarget: ${repo.fullName}@$branch/$path",
                affectedTarget = "${repo.fullName}:$branch/$path"
            ) {
                val c = gh.fileManager.createOrUpdateFile(repo.owner, repo.name, path, content, commitMessage, branch, expectedSha, createOnly).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Committed ${path.substringAfterLast('/')} (${c.shortSha})") }
                if (_uiState.value.currentSection == GitHubSection.FILE_VIEWER) openFileViewer(path) else openFilesBrowser(_uiState.value.currentPath)
                Result.success(Unit)
            }
        }
    }

    fun renameRemoteFile(oldPath: String, newPath: String, commitMessage: String) {
        val repo = _uiState.value.selectedRepo ?: return
        val branch = _uiState.value.selectedBranch.ifBlank { repo.defaultBranch }
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_FILE_WRITE,
                operationName = "rename_file",
                actionTitle = "Rename Remote File",
                actionSummary = "Move $oldPath -> $newPath on ${repo.fullName}@$branch",
                affectedTarget = "${repo.fullName}:$branch/$oldPath"
            ) {
                val c = gh.fileManager.renameFile(repo.owner, repo.name, oldPath, newPath, branch, commitMessage).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Renamed to $newPath (${c.shortSha})") }
                openFileViewer(newPath)
                Result.success(Unit)
            }
        }
    }

    fun deleteRemoteFile(path: String, sha: String, commitMessage: String) {
        val repo = _uiState.value.selectedRepo ?: return
        val branch = _uiState.value.selectedBranch.ifBlank { repo.defaultBranch }
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_FILE_DELETE,
                operationName = "delete_file",
                actionTitle = "Delete Remote File",
                actionSummary = "Permanently delete $path on ${repo.fullName}@$branch ($commitMessage)",
                affectedTarget = "${repo.fullName}:$branch/$path",
                forceExplicit = true
            ) {
                gh.fileManager.deleteFile(repo.owner, repo.name, path, commitMessage, branch, sha).getOrThrow()
                _uiState.update { it.copy(viewedFile = null, statusMessage = "Deleted $path from $branch") }
                navigateBack()
                openFilesBrowser(_uiState.value.currentPath)
                Result.success(Unit)
            }
        }
    }

    fun downloadRemoteFileToProject(remotePath: String) {
        val repo = _uiState.value.selectedRepo ?: return
        val branch = _uiState.value.selectedBranch.ifBlank { repo.defaultBranch }
        val projectId = _uiState.value.selectedProjectId
        viewModelScope.launch {
            val storage = atonRepository.resolveProjectStorage(projectId)
            if (storage == null) {
                _uiState.update { it.copy(errorMessage = "Select a local ATON CODE project first to download files.") }
                return@launch
            }
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = gh.fileManager.downloadFileToWorkspace(repo.owner, repo.name, remotePath, branch, storage)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    statusMessage = res.getOrNull()?.let { p -> "Downloaded $p to project workspace" },
                    errorMessage = res.exceptionOrNull()?.message
                )
            }
        }
    }

    // --- Branches, Commits & Workspace Sync ---
    fun loadBranchesScreen() {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = gh.branchManager.listBranches(repo.owner, repo.name, repo.defaultBranch)
            _uiState.update { it.copy(isLoading = false, branches = res.getOrNull()?.items ?: it.branches, errorMessage = res.exceptionOrNull()?.message) }
            if (_uiState.value.currentSection != GitHubSection.BRANCHES) navigateTo(GitHubSection.BRANCHES)
        }
    }

    fun createBranch(newName: String, fromRef: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_BRANCH_MANAGEMENT,
                operationName = "create_branch",
                actionTitle = "Create Branch",
                actionSummary = "Create '$newName' from '$fromRef' on ${repo.fullName}",
                affectedTarget = "${repo.fullName}:$newName"
            ) {
                gh.branchManager.createBranch(repo.owner, repo.name, newName, fromRef).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Created branch $newName") }
                loadBranchesScreen()
                Result.success(Unit)
            }
        }
    }

    fun deleteBranch(branchName: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_BRANCH_MANAGEMENT,
                operationName = "delete_branch",
                actionTitle = "Delete Branch",
                actionSummary = "Delete branch '$branchName' on ${repo.fullName}",
                affectedTarget = "${repo.fullName}:$branchName",
                forceExplicit = true
            ) {
                gh.branchManager.deleteBranch(repo.owner, repo.name, branchName).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Deleted branch $branchName") }
                loadBranchesScreen()
                Result.success(Unit)
            }
        }
    }

    fun mergeBranches(baseBranch: String, headBranch: String, commitMessage: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_MERGE,
                operationName = "merge_branches",
                actionTitle = "Merge Branches",
                actionSummary = "Merge '$headBranch' into '$baseBranch' on ${repo.fullName}",
                affectedTarget = "${repo.fullName}:$headBranch->$baseBranch",
                forceExplicit = true
            ) {
                val res = gh.branchManager.mergeBranches(repo.owner, repo.name, baseBranch, headBranch, commitMessage.ifBlank { null }).getOrThrow()
                _uiState.update { it.copy(statusMessage = res.message.ifBlank { "Merged $headBranch -> $baseBranch" }) }
                loadBranchesScreen()
                Result.success(Unit)
            }
        }
    }

    fun loadCommitsScreen() {
        val repo = _uiState.value.selectedRepo ?: return
        val branch = _uiState.value.selectedBranch.ifBlank { repo.defaultBranch }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, selectedCommitDetail = null, errorMessage = null) }
            val res = gh.commitManager.listCommits(repo.owner, repo.name, branch)
            val syncStatus = _uiState.value.selectedProjectId.takeIf { it.isNotBlank() }?.let { pid ->
                atonRepository.resolveProjectStorage(pid)?.let { gh.commitManager.inspectWorkspaceSyncStatus(it).getOrNull() }
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    commits = res.getOrNull()?.items ?: it.commits,
                    workspaceSyncStatus = syncStatus,
                    errorMessage = res.exceptionOrNull()?.message
                )
            }
            if (_uiState.value.currentSection != GitHubSection.COMMITS) navigateTo(GitHubSection.COMMITS)
        }
    }

    fun inspectCommit(sha: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = gh.commitManager.getCommitDetails(repo.owner, repo.name, sha)
            _uiState.update { it.copy(isLoading = false, selectedCommitDetail = res.getOrNull(), errorMessage = res.exceptionOrNull()?.message) }
        }
    }

    fun compareBranches(baseBranch: String, headBranch: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = gh.commitManager.compareBranches(repo.owner, repo.name, baseBranch, headBranch)
            _uiState.update { it.copy(isLoading = false, branchCompareResult = res.getOrNull(), errorMessage = res.exceptionOrNull()?.message) }
        }
    }

    fun selectProjectForSync(projectId: String) {
        _uiState.update { it.copy(selectedProjectId = projectId) }
        viewModelScope.launch {
            val storage = atonRepository.resolveProjectStorage(projectId) ?: return@launch
            val sync = gh.commitManager.inspectWorkspaceSyncStatus(storage).getOrNull()
            _uiState.update { it.copy(workspaceSyncStatus = sync) }
        }
    }

    fun pullSnapshotToWorkspace() {
        val repo = _uiState.value.selectedRepo ?: return
        val branch = _uiState.value.selectedBranch.ifBlank { repo.defaultBranch }
        val projectId = _uiState.value.selectedProjectId
        viewModelScope.launch {
            val storage = atonRepository.resolveProjectStorage(projectId)
            if (storage == null) {
                _uiState.update { it.copy(errorMessage = "Select an authorized local project workspace first.") }
                return@launch
            }
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_FILE_WRITE,
                operationName = "pull_snapshot",
                actionTitle = "Pull Snapshot to Workspace",
                actionSummary = "Download ${repo.fullName}@$branch text files into local project workspace",
                affectedTarget = "${repo.fullName}:$branch"
            ) {
                val manifest = gh.commitManager.pullRepositorySnapshotToWorkspace(repo.owner, repo.name, branch, storage).getOrThrow()
                val sync = gh.commitManager.inspectWorkspaceSyncStatus(storage).getOrNull()
                _uiState.update { it.copy(workspaceSyncStatus = sync, statusMessage = "Pulled ${manifest.files.size} files into workspace") }
                Result.success(Unit)
            }
        }
    }

    fun pushWorkspaceToGitHub(commitMessage: String) {
        val repo = _uiState.value.selectedRepo ?: return
        val projectId = _uiState.value.selectedProjectId
        viewModelScope.launch {
            val storage = atonRepository.resolveProjectStorage(projectId)
            if (storage == null) {
                _uiState.update { it.copy(errorMessage = "Select an authorized local project workspace first.") }
                return@launch
            }
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_PUSH,
                operationName = "push_workspace",
                actionTitle = "Push Workspace Changes to GitHub",
                actionSummary = "Commit & push changed workspace files to GitHub ($commitMessage)",
                affectedTarget = repo.fullName,
                forceExplicit = true
            ) {
                val commit = gh.commitManager.pushWorkspaceChangesToGitHub(storage, commitMessage).getOrThrow()
                val sync = gh.commitManager.inspectWorkspaceSyncStatus(storage).getOrNull()
                _uiState.update { it.copy(workspaceSyncStatus = sync, statusMessage = "Pushed workspace commit ${commit.shortSha}") }
                loadCommitsScreen()
                Result.success(Unit)
            }
        }
    }

    // --- Pull Requests ---
    fun loadPullRequestsScreen(filter: PullRequestStateFilter = _uiState.value.prFilter) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, prFilter = filter, errorMessage = null) }
            val res = gh.pullRequestManager.listPullRequests(repo.owner, repo.name, filter)
            _uiState.update { it.copy(isLoading = false, pullRequests = res.getOrNull()?.items ?: it.pullRequests, errorMessage = res.exceptionOrNull()?.message) }
            if (_uiState.value.currentSection != GitHubSection.PULL_REQUESTS) navigateTo(GitHubSection.PULL_REQUESTS)
        }
    }

    fun inspectPullRequest(number: Int) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val pr = gh.pullRequestManager.getPullRequestDetails(repo.owner, repo.name, number).getOrNull()
            val files = gh.pullRequestManager.listPullRequestFiles(repo.owner, repo.name, number).getOrElse { emptyList() }
            val commits = gh.pullRequestManager.listPullRequestCommits(repo.owner, repo.name, number).getOrElse { emptyList() }
            val comments = gh.pullRequestManager.listPullRequestComments(repo.owner, repo.name, number).getOrElse { emptyList() }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    selectedPr = pr,
                    selectedPrFiles = files,
                    selectedPrCommits = commits,
                    selectedPrComments = comments
                )
            }
        }
    }

    fun clearSelectedPr() {
        _uiState.update { it.copy(selectedPr = null) }
    }

    fun createPullRequest(title: String, head: String, base: String, body: String, draft: Boolean) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_PULL_REQUEST,
                operationName = "create_pr",
                actionTitle = "Create Pull Request",
                actionSummary = "Open PR '$title' ($head -> $base) on ${repo.fullName}",
                affectedTarget = "${repo.fullName}:$head->$base"
            ) {
                val pr = gh.pullRequestManager.createPullRequest(repo.owner, repo.name, title, head, base, body, draft).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Created PR #${pr.number}") }
                loadPullRequestsScreen()
                Result.success(Unit)
            }
        }
    }

    fun addPrComment(number: Int, body: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_PULL_REQUEST,
                operationName = "comment_pr",
                actionTitle = "Comment on PR #$number",
                actionSummary = "Post comment on ${repo.fullName}#$number",
                affectedTarget = "${repo.fullName}#$number"
            ) {
                gh.pullRequestManager.addComment(repo.owner, repo.name, number, body).getOrThrow()
                inspectPullRequest(number)
                _uiState.update { it.copy(statusMessage = "Comment added to PR #$number") }
                Result.success(Unit)
            }
        }
    }

    fun requestPrReviewers(number: Int, reviewersCsv: String) {
        val repo = _uiState.value.selectedRepo ?: return
        val reviewers = reviewersCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_PULL_REQUEST,
                operationName = "request_reviewers",
                actionTitle = "Request PR Reviewers",
                actionSummary = "Request reviewers (${reviewers.joinToString()}) on PR #$number",
                affectedTarget = "${repo.fullName}#$number"
            ) {
                gh.pullRequestManager.requestReviewers(repo.owner, repo.name, number, reviewers).getOrThrow()
                inspectPullRequest(number)
                _uiState.update { it.copy(statusMessage = "Requested reviewers on PR #$number") }
                Result.success(Unit)
            }
        }
    }

    fun togglePrState(number: Int, newState: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_PULL_REQUEST,
                operationName = "update_pr_state",
                actionTitle = if (newState == "closed") "Close PR #$number" else "Reopen PR #$number",
                actionSummary = "Set PR #$number state to $newState",
                affectedTarget = "${repo.fullName}#$number"
            ) {
                gh.pullRequestManager.updatePullRequestState(repo.owner, repo.name, number, newState).getOrThrow()
                inspectPullRequest(number)
                loadPullRequestsScreen()
                _uiState.update { it.copy(statusMessage = "PR #$number is now $newState") }
                Result.success(Unit)
            }
        }
    }

    fun mergePullRequest(number: Int, method: MergeMethod) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_MERGE,
                operationName = "merge_pr",
                actionTitle = "Merge PR #$number",
                actionSummary = "Merge PR #$number using ${method.label} on ${repo.fullName}",
                affectedTarget = "${repo.fullName}#$number",
                forceExplicit = true
            ) {
                val msg = gh.pullRequestManager.mergePullRequest(repo.owner, repo.name, number, method).getOrThrow()
                _uiState.update { it.copy(selectedPr = null, statusMessage = msg) }
                loadPullRequestsScreen()
                Result.success(Unit)
            }
        }
    }

    // --- Issues ---
    fun loadIssuesScreen(filter: IssueStateFilter = _uiState.value.issueFilter, query: String = "") {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, issueFilter = filter, errorMessage = null) }
            val res = if (query.isNotBlank()) {
                gh.issuesManager.searchIssues(repo.owner, repo.name, query, filter)
            } else {
                gh.issuesManager.listIssues(repo.owner, repo.name, filter)
            }
            _uiState.update { it.copy(isLoading = false, issues = res.getOrNull()?.items ?: it.issues, errorMessage = res.exceptionOrNull()?.message) }
            if (_uiState.value.currentSection != GitHubSection.ISSUES) navigateTo(GitHubSection.ISSUES)
        }
    }

    fun inspectIssue(number: Int) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val issue = gh.issuesManager.getIssueDetails(repo.owner, repo.name, number).getOrNull()
            val comments = gh.issuesManager.listIssueComments(repo.owner, repo.name, number).getOrElse { emptyList() }
            _uiState.update { it.copy(isLoading = false, selectedIssue = issue, selectedIssueComments = comments) }
        }
    }

    fun clearSelectedIssue() {
        _uiState.update { it.copy(selectedIssue = null) }
    }

    fun createIssue(title: String, body: String, labelsCsv: String, assigneesCsv: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_ISSUE_MANAGEMENT,
                operationName = "create_issue",
                actionTitle = "Create Issue",
                actionSummary = "Create issue '$title' in ${repo.fullName}",
                affectedTarget = repo.fullName
            ) {
                val labels = labelsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val assignees = assigneesCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val issue = gh.issuesManager.createIssue(repo.owner, repo.name, title, body, labels, assignees).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Created Issue #${issue.number}") }
                loadIssuesScreen()
                Result.success(Unit)
            }
        }
    }

    fun addIssueComment(number: Int, body: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_ISSUE_MANAGEMENT,
                operationName = "comment_issue",
                actionTitle = "Comment on Issue #$number",
                actionSummary = "Add comment to ${repo.fullName}#$number",
                affectedTarget = "${repo.fullName}#$number"
            ) {
                gh.issuesManager.addComment(repo.owner, repo.name, number, body).getOrThrow()
                inspectIssue(number)
                _uiState.update { it.copy(statusMessage = "Comment posted to #$number") }
                Result.success(Unit)
            }
        }
    }

    fun toggleIssueState(number: Int, newState: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_ISSUE_MANAGEMENT,
                operationName = "update_issue_state",
                actionTitle = if (newState == "closed") "Close Issue #$number" else "Reopen Issue #$number",
                actionSummary = "Set Issue #$number state to $newState",
                affectedTarget = "${repo.fullName}#$number"
            ) {
                gh.issuesManager.updateIssue(repo.owner, repo.name, number, state = newState).getOrThrow()
                inspectIssue(number)
                loadIssuesScreen()
                _uiState.update { it.copy(statusMessage = "Issue #$number is now $newState") }
                Result.success(Unit)
            }
        }
    }

    // --- Actions ---
    fun loadActionsScreen() {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val wfs = gh.actionsManager.listWorkflows(repo.owner, repo.name).getOrElse { emptyList() }
            val runs = gh.actionsManager.listWorkflowRuns(repo.owner, repo.name).getOrElse { GitHubPage(emptyList(), GitHubPagination()) }.items
            _uiState.update { it.copy(isLoading = false, workflows = wfs, workflowRuns = runs) }
            if (_uiState.value.currentSection != GitHubSection.ACTIONS) navigateTo(GitHubSection.ACTIONS)
        }
    }

    fun inspectWorkflowRun(runId: Long) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val jobs = gh.actionsManager.listRunJobs(repo.owner, repo.name, runId).getOrElse { emptyList() }
            val logs = gh.actionsManager.getWorkflowRunLogs(repo.owner, repo.name, runId).getOrNull()
            _uiState.update { it.copy(isLoading = false, selectedRunJobs = jobs, selectedRunLogs = logs) }
        }
    }

    fun triggerWorkflow(workflowIdOrFile: String, ref: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_ACTIONS,
                operationName = "trigger_workflow",
                actionTitle = "Trigger Workflow Dispatch",
                actionSummary = "Dispatch workflow '$workflowIdOrFile' on ref '$ref' in ${repo.fullName}",
                affectedTarget = "${repo.fullName}:$workflowIdOrFile@$ref",
                forceExplicit = true
            ) {
                gh.actionsManager.triggerWorkflowDispatch(repo.owner, repo.name, workflowIdOrFile, ref).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Dispatched workflow on $ref") }
                loadActionsScreen()
                Result.success(Unit)
            }
        }
    }

    fun cancelRun(runId: Long) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_ACTIONS,
                operationName = "cancel_run",
                actionTitle = "Cancel Workflow Run #$runId",
                actionSummary = "Cancel run #$runId on ${repo.fullName}",
                affectedTarget = "${repo.fullName}/runs/$runId",
                forceExplicit = true
            ) {
                gh.actionsManager.cancelWorkflowRun(repo.owner, repo.name, runId).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Requested cancellation for run $runId") }
                loadActionsScreen()
                Result.success(Unit)
            }
        }
    }

    fun rerunFailedJobs(runId: Long) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_ACTIONS,
                operationName = "rerun_failed_jobs",
                actionTitle = "Rerun Failed Jobs #$runId",
                actionSummary = "Rerun failed jobs for run #$runId on ${repo.fullName}",
                affectedTarget = "${repo.fullName}/runs/$runId",
                forceExplicit = true
            ) {
                gh.actionsManager.rerunFailedJobs(repo.owner, repo.name, runId).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Triggered rerun for failed jobs") }
                loadActionsScreen()
                Result.success(Unit)
            }
        }
    }

    // --- Releases & Tags ---
    fun loadReleasesScreen() {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val rels = gh.releaseManager.listReleases(repo.owner, repo.name).getOrNull()?.items.orEmpty()
            val tags = gh.releaseManager.listTags(repo.owner, repo.name).getOrNull()?.items.orEmpty()
            _uiState.update { it.copy(isLoading = false, releases = rels, tags = tags) }
            if (_uiState.value.currentSection != GitHubSection.RELEASES) navigateTo(GitHubSection.RELEASES)
        }
    }

    fun createRelease(tagName: String, title: String, notes: String, target: String, prerelease: Boolean) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_RELEASE,
                operationName = "create_release",
                actionTitle = "Publish GitHub Release",
                actionSummary = "Publish release '$tagName' ($title) on ${repo.fullName}",
                affectedTarget = "${repo.fullName}:$tagName",
                forceExplicit = true
            ) {
                val r = gh.releaseManager.createRelease(repo.owner, repo.name, tagName, title, notes, target, draft = false, prerelease = prerelease).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Published release ${r.tagName}") }
                loadReleasesScreen()
                Result.success(Unit)
            }
        }
    }

    fun deleteRelease(releaseId: Long, tagName: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_RELEASE,
                operationName = "delete_release",
                actionTitle = "Delete Release $tagName",
                actionSummary = "Delete release $tagName on ${repo.fullName}",
                affectedTarget = "${repo.fullName}:$tagName",
                forceExplicit = true
            ) {
                gh.releaseManager.deleteRelease(repo.owner, repo.name, releaseId).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Deleted release $tagName") }
                loadReleasesScreen()
                Result.success(Unit)
            }
        }
    }

    fun createTag(tagName: String, targetSha: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_RELEASE,
                operationName = "create_tag",
                actionTitle = "Create Git Tag $tagName",
                actionSummary = "Create tag $tagName at ${targetSha.take(7)} on ${repo.fullName}",
                affectedTarget = "${repo.fullName}:$tagName",
                forceExplicit = true
            ) {
                gh.releaseManager.createTag(repo.owner, repo.name, tagName, targetSha).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Created tag $tagName") }
                loadReleasesScreen()
                Result.success(Unit)
            }
        }
    }

    fun deleteTag(tagName: String) {
        val repo = _uiState.value.selectedRepo ?: return
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_RELEASE,
                operationName = "delete_tag",
                actionTitle = "Delete Tag $tagName",
                actionSummary = "Delete tag $tagName from ${repo.fullName}",
                affectedTarget = "${repo.fullName}:$tagName",
                forceExplicit = true
            ) {
                gh.releaseManager.deleteTag(repo.owner, repo.name, tagName).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Deleted tag $tagName") }
                loadReleasesScreen()
                Result.success(Unit)
            }
        }
    }

    // --- Gists ---
    fun loadGistsScreen() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = gh.gistManager.listGists()
            _uiState.update { it.copy(isLoading = false, gists = res.getOrNull()?.items ?: it.gists, errorMessage = res.exceptionOrNull()?.message) }
            if (_uiState.value.currentSection != GitHubSection.GISTS) navigateTo(GitHubSection.GISTS)
        }
    }

    fun createGist(description: String, filename: String, content: String, isPublic: Boolean) {
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_FILE_WRITE,
                operationName = "create_gist",
                actionTitle = "Create GitHub Gist",
                actionSummary = "Create ${if (isPublic) "public" else "secret"} gist '$filename'",
                affectedTarget = filename
            ) {
                gh.gistManager.createGist(description, isPublic, mapOf(filename to content)).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Created Gist '$filename'") }
                loadGistsScreen()
                Result.success(Unit)
            }
        }
    }

    fun deleteGist(gistId: String) {
        viewModelScope.launch {
            executeGuarded(
                category = GitHubOperationCategory.GITHUB_FILE_DELETE,
                operationName = "delete_gist",
                actionTitle = "Delete Gist",
                actionSummary = "Permanently delete Gist $gistId",
                affectedTarget = gistId,
                forceExplicit = true
            ) {
                gh.gistManager.deleteGist(gistId).getOrThrow()
                _uiState.update { it.copy(statusMessage = "Deleted Gist $gistId") }
                loadGistsScreen()
                Result.success(Unit)
            }
        }
    }

    class Factory(
        private val repository: AtonRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GitHubViewModel(repository, preferencesRepository) as T
        }
    }
}
