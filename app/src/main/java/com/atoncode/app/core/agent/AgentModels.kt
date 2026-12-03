package com.atoncode.app.core.agent

import com.atoncode.app.core.ai.ProviderToolDefinition
import com.atoncode.app.core.ai.TokenUsage
import com.atoncode.app.core.commands.ResolvedCommandContext
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.skills.ActivatedSkillPrompt
import com.atoncode.app.core.terminal.TerminalApprovalDecision
import com.atoncode.app.core.terminal.TerminalApprovalRequest
import com.atoncode.app.data.preferences.AiResponseLanguage
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ToolCallingMode
import kotlinx.serialization.json.JsonObject

data class CreatedProjectWorkspaceInfo(
    val projectId: String,
    val projectName: String,
    val projectDescription: String,
    val projectDisplayPath: String
)

data class ImportedProjectWorkspaceInfo(
    val projectId: String,
    val projectName: String,
    val projectDisplayPath: String,
    val filesCopied: Int,
    val alreadyInWorkspace: Boolean = false
)

enum class ToolOperationKind(
    val isMutating: Boolean,
    val defaultCategory: PermissionCategory
) {
    READ(isMutating = false, defaultCategory = PermissionCategory.READ_FILES),
    SEARCH(isMutating = false, defaultCategory = PermissionCategory.SEARCH_FILES),
    ANALYZE(isMutating = false, defaultCategory = PermissionCategory.READ_FILES),
    CREATE(isMutating = true, defaultCategory = PermissionCategory.CREATE_FILES),
    EDIT(isMutating = true, defaultCategory = PermissionCategory.EDIT_FILES),
    RENAME(isMutating = true, defaultCategory = PermissionCategory.RENAME_FILES),
    DELETE(isMutating = true, defaultCategory = PermissionCategory.DELETE_FILES),
    COMMAND(isMutating = true, defaultCategory = PermissionCategory.EXECUTE_COMMANDS),
    WEB_SEARCH(isMutating = false, defaultCategory = PermissionCategory.NETWORK_REQUESTS),
    MCP_READ(isMutating = false, defaultCategory = PermissionCategory.MCP_TOOLS),
    MCP_ACTION(isMutating = true, defaultCategory = PermissionCategory.MCP_TOOLS),
    GITHUB_READ(isMutating = false, defaultCategory = PermissionCategory.GITHUB_READ),
    GITHUB_WRITE(isMutating = true, defaultCategory = PermissionCategory.GITHUB_WRITE),
    GITHUB_ADMIN(isMutating = true, defaultCategory = PermissionCategory.GITHUB_ADMIN)
}

data class AgentToolResult(
    val toolName: String,
    val isSuccess: Boolean,
    val summary: String,
    val outputText: String,
    val targetPath: String? = null,
    val errorMessage: String? = null,
    val durationMs: Long = 0L
)

data class PendingApprovalRequest(
    val approvalId: String,
    val sessionId: String,
    val taskId: String,
    val toolName: String,
    val category: PermissionCategory,
    val actionSummary: String,
    val targetPaths: List<String>,
    val diffPreview: FileDiffSummary? = null,
    val isSensitivePath: Boolean = false,
    val isBulkOperation: Boolean = false,
    val allowAlwaysOption: Boolean = true
)

val TERMUX_TOOL_NAMES = setOf(
    "termux_status",
    "termux_connect",
    "termux_open",
    "termux_run",
    "termux_logs",
    "termux_stop",
    "termux_update_packages",
    "termux_check_app_update",
    "android_permission_help"
)

data class AgentExecutionContext(
    val sessionId: String,
    val taskId: String,
    val projectId: String?,
    val projectName: String?,
    val projectDescription: String?,
    val projectDisplayPath: String?,
    val storage: ProjectStorageOperations?,
    val agentMode: AgentMode,
    val permissionMode: PermissionMode,
    val toolTimeoutMs: Long = 15_000L,
    val autoFallbackEnabled: Boolean = true,
    val maxHistoryMessages: Int = 12,
    val maxOutputTokens: Int = 1024,
    val temperature: Float? = 0.2f,
    val commandTimeoutSeconds: Int = 60,
    val autoApproveCommands: Boolean = false,
    val termuxToolsEnabled: Boolean = true,
    val toolCallingMode: ToolCallingMode = ToolCallingMode.AUTO,
    val terminalApprovalRequester: (suspend (TerminalApprovalRequest) -> TerminalApprovalDecision)? = null,
    val termuxApprovalRequester: (suspend (PendingApprovalRequest) -> PermissionDecision)? = null,
    val activeSkills: List<ActivatedSkillPrompt> = emptyList(),
    val resolvedCommand: ResolvedCommandContext? = null,
    val dynamicTools: List<AgentTool> = emptyList(),
    val currentExecutionId: String? = null,
    val questionAnswerer: (suspend (questionId: String, args: JsonObject) -> String)? = null,
    val projectCreator: (suspend (name: String, template: String?, description: String?) -> Result<CreatedProjectWorkspaceInfo>)? = null,
    val contextRefresher: (suspend (AgentExecutionContext) -> AgentExecutionContext)? = null,
    val onAutoSwitchToolCallingMode: (suspend (providerId: String, modelId: String, mode: ToolCallingMode) -> Unit)? = null,
    val projectImporter: (suspend (sourcePath: String, newName: String?, skipGitObjects: Boolean) -> Result<ImportedProjectWorkspaceInfo>)? = null,
    val workspaceRootProvider: (() -> String)? = null,
    val onToolPartialOutput: (suspend (executionId: String, outputText: String) -> Unit)? = null,
    val aiResponseLanguage: AiResponseLanguage = AiResponseLanguage.AUTO
)

interface AgentTool {
    val name: String
    val description: String
    val operationKind: ToolOperationKind
    val parametersSchema: JsonObject

    fun toProviderDefinition(): ProviderToolDefinition = ProviderToolDefinition(
        name = name,
        description = description,
        parametersSchema = parametersSchema
    )

    /** Validates required/typed arguments before permission prompts or execution. */
    fun validateArguments(args: JsonObject): Result<Unit>

    /** Extracts primary project-relative paths referenced by this call for safety & diff preview. */
    fun extractTargetPaths(args: JsonObject): List<String>

    /** Optional human-readable pre-execution summary. */
    fun summarizeCall(args: JsonObject): String

    /** Optional pre-execution diff preview for mutating file operations. */
    suspend fun previewDiff(args: JsonObject, context: AgentExecutionContext): FileDiffSummary? = null

    /** Executes the validated tool strictly inside [context.storage]. */
    suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult
}

enum class AgentPhase {
    IDLE,
    THINKING,
    INSPECTING,
    PREPARING_CHANGES,
    WAITING_APPROVAL,
    APPLYING_CHANGES,
    VERIFYING,
    STREAMING_RESPONSE,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class AgentRunStatus {
    COMPLETED,
    PLAN_READY,
    PARTIAL,
    FAILED,
    CANCELLED
}

data class AgentRunResult(
    val status: AgentRunStatus,
    val assistantMessageId: String? = null,
    val iterationsUsed: Int = 0,
    val toolCallsCount: Int = 0,
    val inspectedFiles: List<String> = emptyList(),
    val modifiedFiles: List<String> = emptyList(),
    val errorSummary: String? = null
)

data class AgentState(
    val isRunning: Boolean = false,
    val phase: AgentPhase = AgentPhase.IDLE,
    val statusText: String = "",
    val mode: AgentMode = AgentMode.BUILD,
    val activeToolName: String? = null,
    val inspectedFiles: List<String> = emptyList(),
    val modifiedFiles: List<String> = emptyList(),
    val pendingApproval: PendingApprovalRequest? = null,
    val lastUsage: TokenUsage? = null
)

sealed interface AgentEvent {
    data class RunStarted(val runId: String) : AgentEvent
    data class StatusUpdated(
        val phase: AgentPhase,
        val statusText: String,
        val iteration: Int,
        val activeToolName: String? = null
    ) : AgentEvent

    data class ApprovalRequested(val request: PendingApprovalRequest) : AgentEvent
    data class ApprovalResolved(val approvalId: String, val decision: PermissionDecision) : AgentEvent
    data class ToolStarted(val execution: ToolExecutionEntity) : AgentEvent
    data class ToolFinished(val execution: ToolExecutionEntity) : AgentEvent
    data class TextStreaming(val partialText: String, val assistantMessageId: String) : AgentEvent
    data class ReasoningStreaming(
        val partialReasoning: String,
        val assistantMessageId: String,
        val elapsedSeconds: Int
    ) : AgentEvent
    data class FallbackNotice(val message: String) : AgentEvent
    data class UsageReported(val usage: TokenUsage) : AgentEvent
    data class RunFinished(val result: AgentRunResult) : AgentEvent
}
