package com.atoncode.app.core.agent

import com.atoncode.app.core.ai.ProviderToolDefinition
import com.atoncode.app.core.ai.TokenUsage
import com.atoncode.app.core.commands.ResolvedCommandContext
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.files.ProtectedPaths
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.skills.ActivatedSkillPrompt
import com.atoncode.app.data.preferences.AiResponseLanguage
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ReasoningEffort
import com.atoncode.app.domain.model.TerminalCommandCategory
import com.atoncode.app.domain.model.ToolCallingMode
import kotlinx.serialization.json.JsonObject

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

interface AgentTool {
    val name: String
    val description: String
    val operationKind: ToolOperationKind
    val parametersSchema: JsonObject

    fun validateArguments(args: JsonObject): Result<Unit> = Result.success(Unit)

    fun extractTargetPaths(args: JsonObject): List<String> = emptyList()

    fun summarizeCall(args: JsonObject): String = name

    suspend fun previewDiff(args: JsonObject, context: AgentExecutionContext): FileDiffSummary? = null

    suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult

    fun toProviderDefinition(): ProviderToolDefinition = ProviderToolDefinition(
        name = name,
        description = description,
        parametersSchema = parametersSchema
    )
}

data class CreatedProjectWorkspaceInfo(
    val projectId: String,
    val projectName: String,
    val projectDescription: String = "",
    val projectDisplayPath: String
)

data class ImportedProjectWorkspaceInfo(
    val projectId: String,
    val projectName: String,
    val projectDisplayPath: String,
    val filesCopied: Int,
    val alreadyInWorkspace: Boolean = false
)

data class AgentExecutionContext(
    val sessionId: String,
    val taskId: String,
    val projectId: String? = null,
    val projectName: String? = null,
    val projectDescription: String? = null,
    val projectDisplayPath: String? = null,
    val storage: ProjectStorageOperations? = null,
    val protectedPaths: ProtectedPaths? = null,
    val agentMode: AgentMode = AgentMode.BUILD,
    val permissionMode: PermissionMode = PermissionMode.ASK_EVERY_TIME,
    val autoFallbackEnabled: Boolean = true,
    val maxHistoryMessages: Int = 12,
    val maxOutputTokens: Int = 1024,
    val temperature: Float? = 0.2f,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
    val commandTimeoutSeconds: Int = 60,
    val toolTimeoutMs: Long = 30_000L,
    val autoApproveCommands: Boolean = false,
    val toolCallingMode: ToolCallingMode = ToolCallingMode.AUTO,
    val aiResponseLanguage: AiResponseLanguage = AiResponseLanguage.AUTO,
    val activeSkills: List<ActivatedSkillPrompt> = emptyList(),
    val resolvedCommand: ResolvedCommandContext? = null,
    val dynamicTools: List<AgentTool> = emptyList(),
    val currentExecutionId: String? = null,
    val onToolPartialOutput: (suspend (executionId: String, partialOutput: String) -> Unit)? = null,
    val questionAnswerer: (suspend (questionId: String, args: JsonObject) -> String)? = null,
    val projectCreator: (suspend (name: String, template: String?, description: String?) -> Result<CreatedProjectWorkspaceInfo>)? = null,
    val projectImporter: (suspend (sourcePath: String, newName: String?, skipGitObjects: Boolean) -> Result<ImportedProjectWorkspaceInfo>)? = null,
    val workspaceRootProvider: (() -> String)? = null,
    val contextRefresher: (suspend (AgentExecutionContext) -> AgentExecutionContext)? = null,
    val onAutoSwitchToolCallingMode: (suspend (providerId: String, modelId: String, mode: ToolCallingMode) -> Unit)? = null
)

data class PendingApprovalRequest(
    val approvalId: String,
    val sessionId: String,
    val taskId: String,
    val toolName: String,
    val category: PermissionCategory,
    val actionSummary: String,
    val targetPaths: List<String> = emptyList(),
    val diffPreview: FileDiffSummary? = null,
    val isSensitivePath: Boolean = false,
    val isBulkOperation: Boolean = false,
    val allowAlwaysOption: Boolean = true,
    // STEP 6c — in-memory-only command contract for the approval UI. Never persisted
    // to Room and never a database schema change. `redactedCommand` is already
    // masked by TerminalSecretRedactor before it gets here.
    val redactedCommand: String? = null,
    val workingDirectory: String? = null,
    val riskLevel: CommandRiskLevel? = null,
    val commandCategory: TerminalCommandCategory? = null,
    val policyReason: String? = null
)

enum class AgentPhase {
    IDLE,
    THINKING,
    INSPECTING,
    APPLYING_CHANGES,
    WAITING_APPROVAL,
    COMPLETED,
    CANCELLED,
    FAILED
}

enum class AgentRunStatus {
    COMPLETED,
    PLAN_READY,
    PARTIAL,
    CANCELLED,
    FAILED
}

/**
 * STEP 6d-3 — honest result of asking to re-run one stored `run_command` card.
 * The command itself always goes back through the same policy + approval gate.
 */
enum class ShellRerunOutcome {
    /** A new tool execution started (policy check + approval gate included). */
    STARTED,

    /** An agent run or another re-run is still active for this session. */
    BUSY,

    /** The "Workspace shell tool" switch is off, so no shell command may run. */
    SHELL_TOOL_OFF,

    /** The stored execution is not a re-runnable run_command (legacy row, malformed args). */
    NOT_RERUNNABLE
}

data class AgentRunResult(
    val status: AgentRunStatus,
    val assistantMessageId: String,
    val iterationsUsed: Int,
    val toolCallsCount: Int,
    val inspectedFiles: List<String> = emptyList(),
    val modifiedFiles: List<String> = emptyList(),
    val errorSummary: String? = null
)

data class AgentState(
    val isRunning: Boolean = false,
    val phase: AgentPhase = AgentPhase.IDLE,
    val statusText: String = "",
    val mode: AgentMode = AgentMode.BUILD,
    val pendingApproval: PendingApprovalRequest? = null,
    val activeToolName: String? = null,
    val inspectedFiles: List<String> = emptyList(),
    val modifiedFiles: List<String> = emptyList(),
    val lastUsage: TokenUsage? = null
)

sealed interface AgentEvent {
    data class RunStarted(val taskId: String) : AgentEvent

    data class StatusUpdated(
        val phase: AgentPhase,
        val statusText: String,
        val iteration: Int = 0,
        val activeToolName: String? = null
    ) : AgentEvent

    data class ApprovalRequested(val request: PendingApprovalRequest) : AgentEvent

    data class ApprovalResolved(
        val approvalId: String,
        val decision: PermissionDecision
    ) : AgentEvent

    data class ToolStarted(val execution: ToolExecutionEntity) : AgentEvent

    data class ToolFinished(val execution: ToolExecutionEntity) : AgentEvent

    data class TextStreaming(
        val partialText: String,
        val assistantMessageId: String
    ) : AgentEvent

    data class ReasoningStreaming(
        val partialReasoning: String,
        val assistantMessageId: String,
        val elapsedSeconds: Int = 0
    ) : AgentEvent

    data class UsageReported(val usage: TokenUsage) : AgentEvent

    data class FallbackNotice(val message: String) : AgentEvent

    data class RunFinished(val result: AgentRunResult) : AgentEvent
}
