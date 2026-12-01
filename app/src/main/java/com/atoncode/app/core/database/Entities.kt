package com.atoncode.app.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val projectId: String? = null,
    val projectName: String? = null,
    val providerId: String,
    val modelId: String,
    val preferredApiKeyId: String? = null,
    val agentMode: String = "BUILD",
    val lastActivitySummary: String = "New session",
    val messageCount: Int = 0,
    val lastInputTokens: Int = 0,
    val lastOutputTokens: Int = 0,
    val totalTokensUsed: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

object MessageStatus {
    const val SENDING = "SENDING"
    const val STREAMING = "STREAMING"
    const val COMPLETED = "COMPLETED"
    const val STOPPED = "STOPPED"
    const val ERROR = "ERROR"
}

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String, // "user", "assistant", "system"
    val content: String,
    val attachmentSummary: String? = null,
    val isError: Boolean = false,
    val status: String = MessageStatus.COMPLETED,
    val providerId: String? = null,
    val modelId: String? = null,
    val errorMessage: String? = null,
    val errorType: String? = null,
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
    val totalTokens: Int? = null,
    val requestMetadataJson: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val treeUri: String,
    val displayPath: String,
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val fileCount: Int = 0,
    val lastIndexedAt: Long = 0L,
    val templateType: String = ""
)

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val baseUrl: String,
    val protocol: String,
    val defaultModelId: String = "",
    val customModelId: String = "",
    val customHeadersJson: String = "",
    val isEnabled: Boolean = true,
    val isCustom: Boolean = false,
    val isLocal: Boolean = false,
    val supportsModelDiscovery: Boolean = true,
    val supportsStreaming: Boolean = true,
    val supportsToolCalling: Boolean = true,
    val allowInsecureHttp: Boolean = false,
    val capabilitiesNotes: String = "",
    val connectionStatus: String = "UNCONFIGURED",
    val lastTestedAt: Long? = null
)

@Entity(tableName = "api_key_metadata")
data class ApiKeyMetadataEntity(
    @PrimaryKey val id: String,
    val providerId: String,
    val label: String,
    val maskedPreview: String,
    val isEnabled: Boolean = true,
    val isDefault: Boolean = false,
    val connectionStatus: String = "CONFIGURED",
    val lastError: String? = null,
    val lastErrorType: String? = null,
    val failureCount: Int = 0,
    val cooldownUntilMs: Long = 0L,
    val lastUsedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "models")
data class ModelEntity(
    @PrimaryKey val id: String,
    val providerId: String,
    val modelId: String,
    val displayName: String,
    val isCustom: Boolean = false,
    val isDefault: Boolean = false,
    val contextWindow: Int? = null,
    val supportsText: Boolean = true,
    val supportsStreaming: Boolean? = null,
    val supportsImageInput: Boolean? = null,
    val supportsToolCalling: Boolean? = null,
    val supportsStructuredOutput: Boolean? = null,
    val discoveredAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "provider_connections")
data class ProviderConnectionEntity(
    @PrimaryKey val providerId: String,
    val status: String = "UNCONFIGURED",
    val diagnosticMessage: String = "",
    val errorType: String? = null,
    val latencyMs: Long? = null,
    val discoveredModelsCount: Int? = null,
    val supportsStreaming: Boolean? = null,
    val supportsToolCalling: Boolean? = null,
    val lastFallbackNotice: String? = null,
    val lastTestedAt: Long? = null
)

object AgentTaskStatus {
    const val RUNNING = "RUNNING"
    const val WAITING_APPROVAL = "WAITING_APPROVAL"
    const val PLAN_READY = "PLAN_READY"
    const val COMPLETED = "COMPLETED"
    const val PARTIAL = "PARTIAL"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
}

@Entity(tableName = "agent_tasks")
data class AgentTaskEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val projectId: String? = null,
    val taskDescription: String,
    val mode: String, // BUILD, PLAN
    val status: String = AgentTaskStatus.RUNNING,
    val planText: String? = null,
    val errorSummary: String? = null,
    val iterationsUsed: Int = 0,
    val toolCallsCount: Int = 0,
    val startedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
)

@Entity(tableName = "tool_executions")
data class ToolExecutionEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val messageId: String,
    val taskId: String? = null,
    val toolName: String,
    val argumentsJson: String,
    val summary: String = "",
    val targetPath: String? = null,
    val resultText: String = "",
    val errorMessage: String? = null,
    val approvalDecision: String? = null,
    val status: String,
    val durationMs: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
)

@Entity(tableName = "file_changes")
data class FileChangeEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val projectId: String,
    val taskId: String? = null,
    val filePath: String,
    val newFilePath: String? = null,
    val previousContent: String?,
    val newContent: String?,
    val previousHash: String? = null,
    val newHash: String? = null,
    val diffText: String = "",
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val modifiedLines: Int = 0,
    val operationType: String, // CREATE, EDIT, DELETE, RENAME
    val isUndone: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "permission_rules")
data class PermissionRuleEntity(
    @PrimaryKey val id: String,
    val category: String,
    val scope: String, // "GLOBAL" or projectId
    val decision: String, // ALLOW_ONCE, ALWAYS_ALLOW, DENY
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "mcp_servers")
data class McpServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val endpoint: String,
    val transport: String = "STREAMABLE_HTTP",
    val authHeader: String = "",
    val isEnabled: Boolean = true,
    val isConnected: Boolean = false,
    val discoveredToolsCount: Int = 0,
    val authHeaderPreview: String = "",
    val allowLocalNetwork: Boolean = false,
    val protocolVersion: String = "",
    val serverNameRemote: String = "",
    val serverVersion: String = "",
    val capabilitiesJson: String = "",
    val discoveredToolsJson: String = "",
    val discoveredResourcesJson: String = "",
    val discoveredPromptsJson: String = "",
    val toolPermissionsJson: String = "",
    val lastError: String? = null,
    val lastConnectedAt: Long? = null
)

@Entity(tableName = "custom_commands")
data class CustomCommandEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val promptInstructions: String,
    val isEnabled: Boolean = true,
    val placeholderHint: String = "{{input}}",
    val updatedAt: Long = 0L
)

@Entity(tableName = "skills")
data class SkillEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val instructions: String,
    val isEnabled: Boolean = true,
    val sourceFormat: String = "PLAIN",
    val rawMarkdown: String = "",
    val priority: Int = 50,
    val triggersJson: String = "",
    val tokenBudgetChars: Int = 2400,
    val isValid: Boolean = true,
    val validationError: String? = null,
    val updatedAt: Long = 0L
)

object BackgroundTaskStatus {
    const val QUEUED = "QUEUED"
    const val RUNNING = "RUNNING"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
    const val INTERRUPTED = "INTERRUPTED"
}

@Entity(tableName = "background_tasks")
data class BackgroundTaskEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val projectId: String? = null,
    val taskId: String? = null,
    val title: String,
    val executionKind: String = "FOREGROUND_SERVICE",
    val status: String = BackgroundTaskStatus.QUEUED,
    val progressText: String = "",
    val iteration: Int = 0,
    val maxIterations: Int = 15,
    val errorMessage: String? = null,
    val workRequestId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

object TerminalExecutionStatus {
    const val RUNNING = "RUNNING"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val TIMED_OUT = "TIMED_OUT"
    const val CANCELLED = "CANCELLED"
    const val DENIED = "DENIED"
    const val BLOCKED = "BLOCKED"
    const val UNAVAILABLE = "UNAVAILABLE"
}

@Entity(tableName = "terminal_history")
data class TerminalHistoryEntity(
    @PrimaryKey val id: String,
    val terminalSessionId: String,
    val projectId: String? = null,
    val commandText: String,
    val workingDirectory: String,
    val startedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val exitCode: Int? = null,
    val status: String = TerminalExecutionStatus.RUNNING,
    val riskLevel: String,
    val commandCategory: String,
    val approvalRequired: Boolean = false,
    val approvalDecision: String? = null,
    val outputSummary: String = ""
)

@Entity(tableName = "github_accounts")
data class GitHubAccountEntity(
    @PrimaryKey val id: String,
    val login: String,
    val displayName: String = "",
    val email: String = "",
    val avatarUrl: String = "",
    val profileUrl: String = "",
    val authMethod: String = "PAT", // OAUTH_PKCE, OAUTH_DEVICE, PAT, GITHUB_APP
    val scopesCsv: String = "",
    val clientId: String = "",
    val maskedTokenPreview: String = "",
    val tokenExpiresAt: Long? = null,
    val isConnected: Boolean = true,
    val statusMessage: String = "Connected",
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "github_repositories",
    indices = [
        Index(value = ["fullName"], name = "index_github_repositories_fullName"),
        Index(value = ["owner"], name = "index_github_repositories_owner")
    ]
)
data class GitHubRepositoryEntity(
    @PrimaryKey val id: String, // "owner/name"
    val numericId: Long = 0L,
    val owner: String,
    val name: String,
    val fullName: String,
    val description: String = "",
    val homepageUrl: String = "",
    val defaultBranch: String = "main",
    val isPrivate: Boolean = false,
    val isFork: Boolean = false,
    val isArchived: Boolean = false,
    val language: String = "",
    val topicsCsv: String = "",
    val stargazersCount: Int = 0,
    val openIssuesCount: Int = 0,
    val canAdmin: Boolean = false,
    val canPush: Boolean = false,
    val canPull: Boolean = true,
    val ownerType: String = "User", // User or Organization
    val htmlUrl: String = "",
    val updatedAtIso: String = "",
    val syncedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "github_branches",
    indices = [
        Index(value = ["repoFullName"], name = "index_github_branches_repoFullName")
    ]
)
data class GitHubBranchEntity(
    @PrimaryKey val id: String, // "owner/repo:branchName"
    val repoFullName: String,
    val name: String,
    val commitSha: String,
    val isProtected: Boolean = false,
    val isDefault: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "github_operation_history",
    indices = [
        Index(value = ["createdAt"], name = "index_github_operation_history_createdAt"),
        Index(value = ["repoFullName"], name = "index_github_operation_history_repoFullName")
    ]
)
data class GitHubOperationHistoryEntity(
    @PrimaryKey val id: String,
    val accountLogin: String = "",
    val repoFullName: String = "",
    val branch: String = "",
    val category: String,
    val operationName: String,
    val targetResource: String = "",
    val summary: String = "",
    val riskLevel: String = "LOW",
    val approvalStatus: String = "AUTO_ALLOWED", // AUTO_ALLOWED, APPROVED, REJECTED
    val executionStatus: String = "SUCCESS", // SUCCESS, FAILED, DENIED, CANCELLED
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "github_permissions",
    indices = [
        Index(value = ["scope"], name = "index_github_permissions_scope")
    ]
)
data class GitHubPermissionEntity(
    @PrimaryKey val id: String, // "${scope}_${category}"
    val category: String,
    val scope: String = "GLOBAL", // "GLOBAL" or "owner/repo"
    val decision: String = "ALLOW_ONCE", // ALLOW_ONCE, ALWAYS_ALLOW, DENY
    val updatedAt: Long = System.currentTimeMillis()
)
