package com.atoncode.app.core.github

import kotlinx.serialization.Serializable

enum class GitHubAuthMethod(val label: String) {
    DEVICE_FLOW("Device Flow (Recommended)"),
    PAT("Personal Access Token"),
    BROWSER_OAUTH("Browser OAuth (App Links)")
}

enum class GitHubAccountStatus(val label: String) {
    CONNECTED("Connected"),
    EXPIRED("Expired"),
    REVOKED("Revoked"),
    DISCONNECTED("Disconnected")
}

enum class GitHubRepoFilter(val label: String) {
    ALL("All"),
    OWNER("Owned"),
    PRIVATE("Private"),
    PUBLIC("Public"),
    ORGS("Organizations"),
    RECENT("Recent")
}

enum class GitHubPermissionMode(val label: String, val description: String) {
    ASK_EVERY_TIME(
        label = "Ask Every Time",
        description = "Prompt for approval before every mutating or admin GitHub operation."
    ),
    ALLOW_READ_ONLY(
        label = "Read Only",
        description = "Permit inspection and read actions only; block all writes, pushes, merges, and triggers."
    ),
    ALLOW_APPROVED_CATEGORIES(
        label = "Allow Approved Categories",
        description = "Auto-allow user-approved write categories; still require explicit approval for critical actions."
    ),
    MANUAL_APPROVAL_ONLY(
        label = "Manual Approval Only",
        description = "Always require explicit interactive confirmation for every GitHub mutation."
    )
}

enum class GitHubOperationCategory(
    val label: String,
    val description: String,
    val isMutating: Boolean,
    val riskLevel: GitHubRiskLevel,
    val alwaysRequireExplicitApproval: Boolean
) {
    GITHUB_READ("GitHub Read", "Read repositories, files, branches, commits, PRs, issues, workflows, and gists", false, GitHubRiskLevel.READ_ONLY, false),
    GITHUB_FILE_WRITE("GitHub File Write", "Create, edit, or rename files in GitHub repositories", true, GitHubRiskLevel.MEDIUM, false),
    GITHUB_FILE_DELETE("GitHub File Delete", "Delete files from GitHub repositories", true, GitHubRiskLevel.HIGH, true),
    GITHUB_BRANCH_MANAGEMENT("GitHub Branches", "Create or delete repository branches", true, GitHubRiskLevel.HIGH, false),
    GITHUB_COMMIT("GitHub Commit", "Create commits in remote repository", true, GitHubRiskLevel.MEDIUM, false),
    GITHUB_PUSH("GitHub Push", "Push commits or update branch refs on GitHub", true, GitHubRiskLevel.HIGH, true),
    GITHUB_PULL_REQUEST("GitHub Pull Requests", "Create, update, close, or comment on pull requests", true, GitHubRiskLevel.MEDIUM, false),
    GITHUB_MERGE("GitHub Merge", "Merge pull requests or branches on GitHub", true, GitHubRiskLevel.CRITICAL, true),
    GITHUB_ISSUE_MANAGEMENT("GitHub Issues", "Create, edit, comment on, or close issues", true, GitHubRiskLevel.LOW, false),
    GITHUB_ACTIONS("GitHub Actions", "Trigger, cancel, or rerun GitHub Actions workflows", true, GitHubRiskLevel.HIGH, true),
    GITHUB_RELEASE("GitHub Releases & Tags", "Create, update, or delete releases, assets, and tags", true, GitHubRiskLevel.HIGH, true),
    GITHUB_SETTINGS("GitHub Settings", "Modify repository visibility, description, topics, or homepage", true, GitHubRiskLevel.CRITICAL, true),
    GITHUB_ADMIN("GitHub Admin", "Manage collaborators, webhooks, and repository admin actions", true, GitHubRiskLevel.CRITICAL, true)
}

enum class GitHubRiskLevel(val label: String) {
    READ_ONLY("Read Only"),
    LOW("Low Risk"),
    MEDIUM("Medium Risk"),
    HIGH("High Risk"),
    CRITICAL("Critical")
}

enum class GitHubPermissionOutcome {
    ALLOW,
    REQUIRE_APPROVAL,
    DENY
}

enum class MergeMethod(val apiValue: String, val label: String) {
    MERGE("merge", "Create Merge Commit"),
    SQUASH("squash", "Squash and Merge"),
    REBASE("rebase", "Rebase and Merge")
}

enum class PullRequestStateFilter(val apiValue: String, val label: String) {
    OPEN("open", "Open"),
    CLOSED("closed", "Closed"),
    ALL("all", "All")
}

enum class IssueStateFilter(val apiValue: String, val label: String) {
    OPEN("open", "Open"),
    CLOSED("closed", "Closed"),
    ALL("all", "All")
}

enum class GitHubHttpErrorType {
    UNAUTHORIZED,
    FORBIDDEN_OR_SCOPE,
    RATE_LIMITED,
    NOT_FOUND,
    CONFLICT_SHA,
    VALIDATION_ERROR,
    BINARY_OR_LARGE_FILE,
    NETWORK_ERROR,
    UNKNOWN
}

class GitHubException(
    val errorType: GitHubHttpErrorType,
    val statusCode: Int,
    override val message: String,
    val retryAfterSeconds: Long? = null,
    val rateLimitRemaining: Int? = null
) : RuntimeException(message)

data class GitHubRateLimitInfo(
    val limit: Int = 0,
    val remaining: Int = 0,
    val resetEpochSeconds: Long = 0L,
    val retryAfterSeconds: Long? = null
)

data class GitHubPagination(
    val currentPage: Int = 1,
    val hasNext: Boolean = false,
    val hasPrev: Boolean = false,
    val nextPage: Int? = null,
    val lastPage: Int? = null
)

data class GitHubPage<T>(
    val items: List<T>,
    val pagination: GitHubPagination,
    val rateLimit: GitHubRateLimitInfo? = null
)

data class GitHubPkceSession(
    val state: String,
    val codeVerifier: String,
    val codeChallenge: String,
    val clientId: String,
    val redirectUri: String,
    val scopes: List<String>,
    val authorizeUrl: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class GitHubDeviceCodeResponse(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int
)

data class GitHubUserProfile(
    val id: Long,
    val login: String,
    val name: String,
    val email: String,
    val avatarUrl: String,
    val htmlUrl: String
)

data class GitHubAuthResult(
    val accountId: String,
    val profile: GitHubUserProfile,
    val authMethod: GitHubAuthMethod,
    val scopes: List<String>,
    val expiresAtMs: Long?
)

data class GitHubRepo(
    val id: Long,
    val owner: String,
    val name: String,
    val fullName: String,
    val description: String,
    val isPrivate: Boolean,
    val defaultBranch: String,
    val htmlUrl: String,
    val homepage: String = "",
    val language: String = "",
    val topics: List<String> = emptyList(),
    val stargazersCount: Int = 0,
    val forksCount: Int = 0,
    val openIssuesCount: Int = 0,
    val canAdmin: Boolean = false,
    val canMaintain: Boolean = false,
    val canPush: Boolean = false,
    val canPull: Boolean = true,
    val updatedAtIso: String = "",
    val isArchived: Boolean = false
)

data class GitHubBranch(
    val name: String,
    val commitSha: String,
    val isProtected: Boolean = false,
    val isDefault: Boolean = false
)

data class GitHubCollaborator(
    val login: String,
    val roleName: String,
    val avatarUrl: String
)

data class GitHubWebhook(
    val id: Long,
    val name: String,
    val active: Boolean,
    val events: List<String>,
    val configUrl: String
)

data class GitHubBranchProtection(
    val branch: String,
    val enabled: Boolean,
    val requirePullRequestReviews: Boolean = false,
    val requiredApprovingReviewCount: Int = 0,
    val requireStatusChecks: Boolean = false,
    val enforceAdmins: Boolean = false,
    val summary: String = ""
)

data class GitHubContentItem(
    val name: String,
    val path: String,
    val sha: String,
    val size: Long,
    val type: String, // "file", "dir", "symlink", "submodule"
    val downloadUrl: String? = null,
    val htmlUrl: String? = null
)

data class GitHubFileContent(
    val name: String,
    val path: String,
    val sha: String,
    val sizeBytes: Long,
    val content: String,
    val isBinary: Boolean,
    val isTooLargeForPreview: Boolean,
    val htmlUrl: String? = null,
    val encoding: String = "utf-8"
)

data class GitHubTreeEntry(
    val path: String,
    val mode: String,
    val type: String, // "blob", "tree"
    val sha: String,
    val size: Long = 0L
)

data class GitHubCodeSearchHit(
    val name: String,
    val path: String,
    val sha: String,
    val repositoryFullName: String,
    val htmlUrl: String
)

data class GitHubCommitInputFile(
    val path: String,
    val content: String? = null,
    val delete: Boolean = false
)

data class GitHubCommitSummary(
    val sha: String,
    val shortSha: String,
    val message: String,
    val authorName: String,
    val authorLogin: String = "",
    val authoredAtIso: String = "",
    val htmlUrl: String = ""
)

data class GitHubCommitFileDiff(
    val filename: String,
    val status: String,
    val additions: Int,
    val deletions: Int,
    val changes: Int,
    val patch: String = ""
)

data class GitHubCommitDetail(
    val summary: GitHubCommitSummary,
    val parentShas: List<String>,
    val treeSha: String,
    val additions: Int,
    val deletions: Int,
    val files: List<GitHubCommitFileDiff>
)

data class GitHubCompareResult(
    val baseBranch: String,
    val headBranch: String,
    val status: String,
    val aheadBy: Int,
    val behindBy: Int,
    val totalCommits: Int,
    val commits: List<GitHubCommitSummary>,
    val files: List<GitHubCommitFileDiff>
)

@Serializable
data class GitHubWorkspaceSyncedFile(
    val path: String,
    val blobSha: String,
    val localLength: Int
)

@Serializable
data class GitHubWorkspaceSyncManifest(
    val owner: String,
    val repo: String,
    val branch: String,
    val commitSha: String,
    val syncedAtMs: Long,
    val files: List<GitHubWorkspaceSyncedFile> = emptyList()
)

data class GitHubWorkspaceSyncStatus(
    val isSynced: Boolean,
    val owner: String = "",
    val repo: String = "",
    val branch: String = "",
    val lastCommitSha: String = "",
    val modifiedPaths: List<String> = emptyList(),
    val addedPaths: List<String> = emptyList(),
    val deletedPaths: List<String> = emptyList(),
    val summary: String = ""
)

data class GitHubPullRequest(
    val number: Int,
    val title: String,
    val body: String,
    val state: String,
    val isDraft: Boolean,
    val isMerged: Boolean,
    val authorLogin: String,
    val headBranch: String,
    val headSha: String,
    val baseBranch: String,
    val mergeable: Boolean?,
    val mergeableState: String,
    val changedFilesCount: Int,
    val additions: Int,
    val deletions: Int,
    val commitsCount: Int,
    val htmlUrl: String,
    val createdAtIso: String,
    val updatedAtIso: String,
    val requestedReviewers: List<String> = emptyList()
)

data class GitHubReviewComment(
    val id: Long,
    val authorLogin: String,
    val body: String,
    val path: String?,
    val line: Int?,
    val createdAtIso: String
)

data class GitHubIssueComment(
    val id: Long,
    val authorLogin: String,
    val body: String,
    val createdAtIso: String,
    val htmlUrl: String = ""
)

data class GitHubIssue(
    val number: Int,
    val title: String,
    val body: String,
    val state: String,
    val authorLogin: String,
    val labels: List<String>,
    val assignees: List<String>,
    val commentsCount: Int,
    val htmlUrl: String,
    val createdAtIso: String,
    val updatedAtIso: String,
    val isPullRequest: Boolean = false
)

data class GitHubWorkflow(
    val id: Long,
    val name: String,
    val path: String,
    val state: String,
    val htmlUrl: String
)

data class GitHubWorkflowRun(
    val id: Long,
    val name: String,
    val workflowId: Long,
    val status: String,
    val conclusion: String?,
    val headBranch: String,
    val headSha: String,
    val event: String,
    val runNumber: Int,
    val htmlUrl: String,
    val createdAtIso: String,
    val updatedAtIso: String
)

data class GitHubWorkflowStep(
    val name: String,
    val status: String,
    val conclusion: String?,
    val number: Int
)

data class GitHubWorkflowJob(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String?,
    val steps: List<GitHubWorkflowStep>
)

data class GitHubWorkflowLogEntry(
    val fileName: String,
    val content: String,
    val truncated: Boolean
)

data class GitHubWorkflowLogsBundle(
    val runId: Long,
    val entries: List<GitHubWorkflowLogEntry>,
    val expiredOrUnavailableReason: String? = null
)

data class GitHubReleaseAsset(
    val id: Long,
    val name: String,
    val contentType: String,
    val sizeBytes: Long,
    val downloadCount: Int,
    val browserDownloadUrl: String
)

data class GitHubRelease(
    val id: Long,
    val tagName: String,
    val name: String,
    val body: String,
    val targetCommitish: String,
    val isDraft: Boolean,
    val isPrerelease: Boolean,
    val htmlUrl: String,
    val uploadUrl: String,
    val publishedAtIso: String,
    val assets: List<GitHubReleaseAsset> = emptyList()
)

data class GitHubTag(
    val name: String,
    val commitSha: String
)

data class GitHubGistFile(
    val filename: String,
    val language: String,
    val sizeBytes: Int,
    val content: String
)

data class GitHubGist(
    val id: String,
    val description: String,
    val isPublic: Boolean,
    val htmlUrl: String,
    val ownerLogin: String,
    val updatedAtIso: String,
    val files: List<GitHubGistFile>
)

data class GitHubApprovalRequest(
    val approvalId: String,
    val accountId: String,
    val repoFullName: String,
    val targetBranch: String?,
    val category: GitHubOperationCategory,
    val riskLevel: GitHubRiskLevel,
    val actionTitle: String,
    val actionSummary: String,
    val affectedTarget: String,
    val allowAlwaysOption: Boolean
)

enum class GitHubApprovalDecision {
    APPROVE_ONCE,
    ALLOW_CATEGORY_ALWAYS,
    DENY
}

data class GitHubPermissionCheckResult(
    val outcome: GitHubPermissionOutcome,
    val category: GitHubOperationCategory,
    val riskLevel: GitHubRiskLevel,
    val reason: String,
    val allowAlwaysOption: Boolean
)
