package com.atoncode.app.core.agent

import com.atoncode.app.core.ai.ProviderToolCall
import com.atoncode.app.core.command.AgentCommandPolicy
import com.atoncode.app.core.command.CommandApprovalDetails
import com.atoncode.app.core.command.CommandPolicyDecision
import com.atoncode.app.core.command.CommandPolicyVerdict
import com.atoncode.app.core.command.TerminalSecretRedactor
import java.io.File
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ToolExecutionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.util.UUID

data class ToolExecutionSessionState(
    val sessionApprovedCategories: MutableSet<PermissionCategory> = mutableSetOf(),
    val inspectedFiles: LinkedHashSet<String> = linkedSetOf(),
    val modifiedFiles: LinkedHashSet<String> = linkedSetOf(),
    var completedOperations: Int = 0,
    var failedOperations: Int = 0
)

/**
 * Mediates every tool invocation with:
 * - Registry lookup & strict JSON argument validation
 * - Path safety & Plan Mode enforcement
 * - AgentPermissionManager policy & interactive approval suspension
 * - Per-tool execution timeout & Room persistence of ToolExecutionEntity
 */
class AgentToolExecutor(
    private val registry: AgentToolRegistry,
    private val store: AgentStore,
    private val permissionManager: AgentPermissionManager,
    private val gitHubAuditLogger: (suspend (
        tool: com.atoncode.app.core.github.GitHubAgentTool,
        targetSummary: String,
        status: String,
        approvalDecision: String?,
        errorMessage: String?
    ) -> Unit)? = null
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    suspend fun execute(
        call: ProviderToolCall,
        messageId: String,
        context: AgentExecutionContext,
        sessionState: ToolExecutionSessionState,
        onEvent: suspend (AgentEvent) -> Unit,
        approvalRequester: suspend (PendingApprovalRequest) -> PermissionDecision
    ): AgentToolResult {
        val startedAt = System.currentTimeMillis()
        val executionId = UUID.randomUUID().toString()
        val tool = context.dynamicTools.firstOrNull { it.name == call.name } ?: registry.getTool(call.name)

        if (tool == null) {
            val err = "Unknown tool '${call.name}'. Only registered project tools may be invoked."
            val failedExec = ToolExecutionEntity(
                id = executionId,
                sessionId = context.sessionId,
                messageId = messageId,
                taskId = context.taskId,
                toolName = call.name,
                argumentsJson = sanitizeTextForLog(call.argumentsJson),
                summary = "Unknown tool: ${call.name}",
                resultText = "",
                errorMessage = err,
                status = ToolExecutionStatus.FAILED.name,
                durationMs = System.currentTimeMillis() - startedAt,
                createdAt = startedAt,
                completedAt = System.currentTimeMillis()
            )
            store.upsertToolExecution(failedExec)
            onEvent(AgentEvent.ToolFinished(failedExec))
            sessionState.failedOperations++
            return AgentToolResult(call.name, false, failedExec.summary, "", errorMessage = err)
        }

        val parsedArgs: JsonObject = runCatching {
            val elem = if (call.argumentsJson.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(call.argumentsJson)
            elem as? JsonObject ?: throw IllegalArgumentException("Tool arguments must be a JSON object.")
        }.getOrElse { err ->
            val msg = "Invalid JSON arguments for ${tool.name}: ${err.message}"
            val failedExec = ToolExecutionEntity(
                id = executionId,
                sessionId = context.sessionId,
                messageId = messageId,
                taskId = context.taskId,
                toolName = tool.name,
                argumentsJson = sanitizeTextForLog(call.argumentsJson),
                summary = "Invalid arguments for ${tool.name}",
                resultText = "",
                errorMessage = msg,
                status = ToolExecutionStatus.FAILED.name,
                durationMs = System.currentTimeMillis() - startedAt,
                createdAt = startedAt,
                completedAt = System.currentTimeMillis()
            )
            store.upsertToolExecution(failedExec)
            onEvent(AgentEvent.ToolFinished(failedExec))
            sessionState.failedOperations++
            return AgentToolResult(tool.name, false, failedExec.summary, "", errorMessage = msg)
        }

        val validationResult = tool.validateArguments(parsedArgs)
        if (validationResult.isFailure) {
            val msg = validationResult.exceptionOrNull()?.message ?: "Invalid parameters."
            val failedExec = ToolExecutionEntity(
                id = executionId,
                sessionId = context.sessionId,
                messageId = messageId,
                taskId = context.taskId,
                toolName = tool.name,
                argumentsJson = sanitizeTextForLog(parsedArgs.toString()),
                summary = tool.summarizeCall(parsedArgs),
                targetPath = tool.extractTargetPaths(parsedArgs).firstOrNull(),
                resultText = "",
                errorMessage = msg,
                status = ToolExecutionStatus.FAILED.name,
                durationMs = System.currentTimeMillis() - startedAt,
                createdAt = startedAt,
                completedAt = System.currentTimeMillis()
            )
            store.upsertToolExecution(failedExec)
            onEvent(AgentEvent.ToolFinished(failedExec))
            sessionState.failedOperations++
            return AgentToolResult(tool.name, false, failedExec.summary, "", targetPath = failedExec.targetPath, errorMessage = msg)
        }

        val targetPaths = tool.extractTargetPaths(parsedArgs)
        val primaryPath = targetPaths.firstOrNull()
        val summary = tool.summarizeCall(parsedArgs)

        val initialStatus = when {
            tool.name == "question" -> ToolExecutionStatus.WAITING_APPROVAL
            tool.operationKind == ToolOperationKind.READ || tool.operationKind == ToolOperationKind.ANALYZE ||
                tool.operationKind == ToolOperationKind.MCP_READ || tool.operationKind == ToolOperationKind.GITHUB_READ -> ToolExecutionStatus.READING_FILE
            tool.operationKind == ToolOperationKind.SEARCH || tool.operationKind == ToolOperationKind.WEB_SEARCH -> ToolExecutionStatus.SEARCHING_PROJECT
            tool.operationKind == ToolOperationKind.CREATE -> ToolExecutionStatus.WRITING_FILE
            tool.operationKind == ToolOperationKind.EDIT || tool.operationKind == ToolOperationKind.RENAME ||
                tool.operationKind == ToolOperationKind.DELETE || tool.operationKind == ToolOperationKind.MCP_ACTION ||
                tool.operationKind == ToolOperationKind.GITHUB_WRITE || tool.operationKind == ToolOperationKind.GITHUB_ADMIN -> ToolExecutionStatus.EDITING_FILE
            tool.operationKind == ToolOperationKind.COMMAND -> ToolExecutionStatus.RUNNING_COMMAND
            else -> ToolExecutionStatus.RUNNING_COMMAND
        }

        var currentExec = ToolExecutionEntity(
            id = executionId,
            sessionId = context.sessionId,
            messageId = messageId,
            taskId = context.taskId,
            toolName = tool.name,
            argumentsJson = sanitizeTextForLog(parsedArgs.toString()),
            summary = summary,
            targetPath = primaryPath,
            resultText = "",
            status = initialStatus.name,
            createdAt = startedAt
        )
        store.upsertToolExecution(currentExec)
        onEvent(AgentEvent.ToolStarted(currentExec))

        var recordedDecision: PermissionDecision? = null
        var lastPartialFlushMs = 0L
        val partialOutputCallback: suspend (String, String) -> Unit = { execId, partialOut ->
            if (execId == executionId) {
                val now = System.currentTimeMillis()
                if (now - lastPartialFlushMs >= 200L) {
                    lastPartialFlushMs = now
                    val sanitized = sanitizeTextForLog(partialOut).takeLast(4000)
                    currentExec = currentExec.copy(resultText = sanitized)
                    runCatching { store.upsertToolExecution(currentExec) }
                }
            }
        }
        val effectiveContext = context.copy(
            currentExecutionId = executionId,
            onToolPartialOutput = context.onToolPartialOutput ?: partialOutputCallback
        )

        if (tool.operationKind == ToolOperationKind.COMMAND) {
            val rawCommand = (parsedArgs["command"] as? JsonPrimitive)?.content
                ?: (parsedArgs["cmd"] as? JsonPrimitive)?.content
            val isLocalShellTool = tool.name == "run_command"
            val commandDenyReason = evaluateCommandGate(
                context = context,
                rawCommand = rawCommand,
                targetPaths = targetPaths
            )
            if (commandDenyReason != null) {
                val deniedExec = currentExec.copy(
                    status = ToolExecutionStatus.DENIED.name,
                    errorMessage = commandDenyReason,
                    approvalDecision = PermissionDecision.DENY.name,
                    durationMs = System.currentTimeMillis() - startedAt,
                    completedAt = System.currentTimeMillis()
                )
                store.upsertToolExecution(deniedExec)
                onEvent(AgentEvent.ToolFinished(deniedExec))
                sessionState.failedOperations++
                return AgentToolResult(tool.name, false, summary, "", targetPath = primaryPath, errorMessage = commandDenyReason)
            }

            if (isLocalShellTool) {
                // STEP 6a — one policy boundary decides what the agent may run.
                // Blocked commands are refused with the policy's own explanation;
                // only the read-only auto-allow list may skip the approval prompt.
                val policyVerdict = evaluateAgentCommandPolicy(context, rawCommand, parsedArgs)
                if (policyVerdict == null || policyVerdict.decision == CommandPolicyDecision.BLOCK) {
                    val reason = policyVerdict?.reason
                        ?: "No command text was provided to run_command."
                    val blockedExec = currentExec.copy(
                        status = ToolExecutionStatus.DENIED.name,
                        errorMessage = reason,
                        approvalDecision = PermissionDecision.DENY.name,
                        durationMs = System.currentTimeMillis() - startedAt,
                        completedAt = System.currentTimeMillis()
                    )
                    store.upsertToolExecution(blockedExec)
                    onEvent(AgentEvent.ToolFinished(blockedExec))
                    sessionState.failedOperations++
                    return AgentToolResult(tool.name, false, summary, "", targetPath = primaryPath, errorMessage = reason)
                }

                // Narrowed semantics (STEP 6): only the classifier-approved read-only
                // allow-list may skip the prompt, and only when the user turned on
                // "Auto-approve commands". Old wildcard ALLOW rules, session grants and
                // category ALWAYS_ALLOW rules no longer auto-run anything: a command that
                // can write, delete, pipe or touch secrets always asks first.
                val readOnlyAutoAllowed = policyVerdict.decision == CommandPolicyDecision.AUTO_ALLOW &&
                    context.autoApproveCommands
                val requiresApproval = !readOnlyAutoAllowed

                if (requiresApproval) {
                    val approvalId = UUID.randomUUID().toString()
                    val waitingExec = currentExec.copy(status = ToolExecutionStatus.WAITING_APPROVAL.name)
                    store.upsertToolExecution(waitingExec)
                    currentExec = waitingExec

                    // STEP 6c — in-memory command contract for the approval card:
                    // full redacted command, display/project-relative cwd, the risk
                    // badge and the classifier's honest reason. No Room change, no
                    // new table; these are display-only defaults.
                    val approvalProjectRoot = context.projectDisplayPath?.trim().orEmpty()
                        .let { com.atoncode.app.core.files.ProjectPathResolver.resolveAbsolutePath(it) }
                        ?.let { runCatching { File(it).canonicalFile }.getOrNull() }
                    val approvalSubdir = (parsedArgs["workingDirectory"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val approvalWorkingDir = resolvedCommandWorkingDirectory(
                        projectRoot = approvalProjectRoot,
                        requestedSubdir = approvalSubdir,
                        fallback = File(".")
                    )
                    val approvalRequest = PendingApprovalRequest(
                        approvalId = approvalId,
                        sessionId = context.sessionId,
                        taskId = context.taskId,
                        toolName = tool.name,
                        category = PermissionCategory.EXECUTE_COMMANDS,
                        actionSummary = summary,
                        targetPaths = targetPaths,
                        diffPreview = null,
                        isSensitivePath = policyVerdict.involvesSensitiveFile,
                        isBulkOperation = false,
                        redactedCommand = policyVerdict.redactedCommand,
                        workingDirectory = CommandApprovalDetails.displayWorkingDirectory(
                            workingDirectory = approvalWorkingDir,
                            projectRoot = approvalProjectRoot
                        ),
                        riskLevel = policyVerdict.riskLevel,
                        commandCategory = policyVerdict.category,
                        policyReason = policyVerdict.reason,
                        allowAlwaysOption = CommandApprovalDetails.allowAlwaysOption(policyVerdict)
                    )
                    onEvent(AgentEvent.ApprovalRequested(approvalRequest))

                    val decision = approvalRequester(approvalRequest)
                    recordedDecision = decision
                    onEvent(AgentEvent.ApprovalResolved(approvalId, decision))

                    if (decision == PermissionDecision.DENY) {
                        val deniedExec = currentExec.copy(
                            status = ToolExecutionStatus.DENIED.name,
                            errorMessage = "User denied permission to run command.",
                            approvalDecision = decision.name,
                            durationMs = System.currentTimeMillis() - startedAt,
                            completedAt = System.currentTimeMillis()
                        )
                        store.upsertToolExecution(deniedExec)
                        onEvent(AgentEvent.ToolFinished(deniedExec))
                        sessionState.failedOperations++
                        return AgentToolResult(
                            toolName = tool.name,
                            isSuccess = false,
                            summary = summary,
                            outputText = "",
                            targetPath = primaryPath,
                            errorMessage = "User denied approval for $summary."
                        )
                    }

                    // Commands are never blanket-approved from the dialog (STEP 6):
                    // a command that needed asking could write, delete, pipe or touch
                    // secrets. The safe read-only list already runs without asking.
                    if (decision == PermissionDecision.ALWAYS_ALLOW) {
                        sessionState.sessionApprovedCategories.add(PermissionCategory.EXECUTE_COMMANDS)
                    }

                    currentExec = currentExec.copy(
                        status = initialStatus.name,
                        approvalDecision = decision.name
                    )
                    store.upsertToolExecution(currentExec)
                }
            }
        } else if (tool.name == "question") {
            // Built-in interactive question tool executes directly via questionAnswerer
        } else {
            val eval = permissionManager.evaluate(
                tool = tool,
                targetPaths = targetPaths,
                agentMode = context.agentMode,
                permissionMode = context.permissionMode,
                projectId = context.projectId,
                sessionApprovedCategories = sessionState.sessionApprovedCategories,
                mutatedFilesInTaskCount = sessionState.modifiedFiles.size,
                projectDisplayPath = context.projectDisplayPath
            )

            if (eval.outcome == PermissionCheckOutcome.DENY) {
                val deniedExec = currentExec.copy(
                    status = ToolExecutionStatus.DENIED.name,
                    errorMessage = eval.reason,
                    approvalDecision = PermissionDecision.DENY.name,
                    durationMs = System.currentTimeMillis() - startedAt,
                    completedAt = System.currentTimeMillis()
                )
                store.upsertToolExecution(deniedExec)
                onEvent(AgentEvent.ToolFinished(deniedExec))
                sessionState.failedOperations++
                return AgentToolResult(tool.name, false, summary, "", targetPath = primaryPath, errorMessage = eval.reason)
            }

            if (eval.outcome == PermissionCheckOutcome.REQUIRE_APPROVAL) {
                val diffPreview = runCatching { tool.previewDiff(parsedArgs, context) }.getOrNull()
                val approvalId = UUID.randomUUID().toString()
                val waitingExec = currentExec.copy(status = ToolExecutionStatus.WAITING_APPROVAL.name)
                store.upsertToolExecution(waitingExec)
                currentExec = waitingExec

                val approvalRequest = PendingApprovalRequest(
                    approvalId = approvalId,
                    sessionId = context.sessionId,
                    taskId = context.taskId,
                    toolName = tool.name,
                    category = eval.category,
                    actionSummary = summary,
                    targetPaths = targetPaths,
                    diffPreview = diffPreview,
                    isSensitivePath = eval.isSensitivePath,
                    isBulkOperation = eval.isBulkOperation,
                    allowAlwaysOption = !eval.isSensitivePath &&
                        tool.operationKind != ToolOperationKind.DELETE &&
                        (tool !is com.atoncode.app.core.github.GitHubAgentTool ||
                            (!tool.githubCategory.alwaysRequireExplicitApproval && tool.name != "github_delete_branch"))
                )
                onEvent(AgentEvent.ApprovalRequested(approvalRequest))

                val decision = approvalRequester(approvalRequest)
                recordedDecision = decision
                onEvent(AgentEvent.ApprovalResolved(approvalId, decision))

                if (decision == PermissionDecision.DENY) {
                    val deniedExec = currentExec.copy(
                        status = ToolExecutionStatus.DENIED.name,
                        errorMessage = "User denied permission for ${eval.category.label}.",
                        approvalDecision = decision.name,
                        durationMs = System.currentTimeMillis() - startedAt,
                        completedAt = System.currentTimeMillis()
                    )
                    store.upsertToolExecution(deniedExec)
                    onEvent(AgentEvent.ToolFinished(deniedExec))
                    sessionState.failedOperations++
                    return AgentToolResult(
                        toolName = tool.name,
                        isSuccess = false,
                        summary = summary,
                        outputText = "",
                        targetPath = primaryPath,
                        errorMessage = "User denied approval for $summary."
                    )
                }

                if (decision == PermissionDecision.ALWAYS_ALLOW && approvalRequest.allowAlwaysOption) {
                    sessionState.sessionApprovedCategories.add(eval.category)
                    permissionManager.persistRuleDecision(
                        category = eval.category,
                        scope = context.projectId ?: "GLOBAL",
                        decision = PermissionDecision.ALWAYS_ALLOW
                    )
                }

                currentExec = currentExec.copy(
                    status = initialStatus.name,
                    approvalDecision = decision.name
                )
                store.upsertToolExecution(currentExec)
            }
        }

        // STEP 5a — protected-path guard: applies to every tool's absolute target paths and,
        // for run_command, also to its workingDirectory (read from args here so the guard is
        // enforced even when permission was auto-approved).
        val protectedGuard = context.protectedPaths
        if (protectedGuard != null && tool.name != "question") {
            val commandDir = (parsedArgs["workingDirectory"] as? JsonPrimitive)?.content
            val guardCandidates = (targetPaths + listOfNotNull(commandDir))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val violation = guardCandidates.firstNotNullOfOrNull { candidate ->
                protectedGuard.check(candidate, context.projectDisplayPath)
            }
            if (violation != null) {
                val blockedExec = currentExec.copy(
                    status = ToolExecutionStatus.DENIED.name,
                    errorMessage = violation.message,
                    approvalDecision = PermissionDecision.DENY.name,
                    durationMs = System.currentTimeMillis() - startedAt,
                    completedAt = System.currentTimeMillis()
                )
                store.upsertToolExecution(blockedExec)
                onEvent(AgentEvent.ToolFinished(blockedExec))
                sessionState.failedOperations++
                return AgentToolResult(
                    toolName = tool.name,
                    isSuccess = false,
                    summary = summary,
                    outputText = "",
                    targetPath = violation.candidatePath,
                    errorMessage = violation.message
                )
            }
        }

        val executionTimeoutMs = if (tool.operationKind == ToolOperationKind.COMMAND) {
            val requestedSec = ((parsedArgs["timeoutSeconds"] as? JsonPrimitive)?.intOrNull ?: context.commandTimeoutSeconds).coerceIn(5, 300)
            maxOf(context.toolTimeoutMs, (requestedSec * 1000L) + 15_000L)
        } else {
            context.toolTimeoutMs
        }

        return try {
            val toolResult = withTimeout(executionTimeoutMs) {
                tool.execute(parsedArgs, effectiveContext)
            }
            val finishedAt = System.currentTimeMillis()
            if (toolResult.isSuccess) {
                sessionState.completedOperations++
                if (!tool.operationKind.isMutating) {
                    targetPaths.forEach { sessionState.inspectedFiles.add(it) }
                } else {
                    (toolResult.targetPath ?: primaryPath)?.let { sessionState.modifiedFiles.add(it) }
                }
            } else {
                sessionState.failedOperations++
            }

            val completedExec = currentExec.copy(
                summary = toolResult.summary.ifBlank { summary },
                targetPath = toolResult.targetPath ?: primaryPath,
                resultText = sanitizeTextForLog(toolResult.outputText).take(4000),
                errorMessage = toolResult.errorMessage?.let(::sanitizeTextForLog),
                approvalDecision = recordedDecision?.name ?: currentExec.approvalDecision,
                status = if (toolResult.isSuccess) ToolExecutionStatus.COMPLETED.name else ToolExecutionStatus.FAILED.name,
                durationMs = finishedAt - startedAt,
                completedAt = finishedAt
            )
            store.upsertToolExecution(completedExec)
            if (tool is com.atoncode.app.core.github.GitHubAgentTool) {
                runCatching {
                    gitHubAuditLogger?.invoke(
                        tool,
                        summary,
                        completedExec.status,
                        completedExec.approvalDecision,
                        completedExec.errorMessage
                    )
                }
            }
            onEvent(AgentEvent.ToolFinished(completedExec))
            toolResult.copy(durationMs = finishedAt - startedAt)
        } catch (ce: CancellationException) {
            val cancelledExec = currentExec.copy(
                status = ToolExecutionStatus.CANCELLED.name,
                errorMessage = "Cancelled by user.",
                durationMs = System.currentTimeMillis() - startedAt,
                completedAt = System.currentTimeMillis()
            )
            runCatching { store.upsertToolExecution(cancelledExec) }
            onEvent(AgentEvent.ToolFinished(cancelledExec))
            throw ce
        } catch (t: Throwable) {
            val finishedAt = System.currentTimeMillis()
            val errText = sanitizeTextForLog(t.message ?: "Tool execution failed.")
            sessionState.failedOperations++
            val failedExec = currentExec.copy(
                status = ToolExecutionStatus.FAILED.name,
                errorMessage = errText,
                durationMs = finishedAt - startedAt,
                completedAt = finishedAt
            )
            store.upsertToolExecution(failedExec)
            onEvent(AgentEvent.ToolFinished(failedExec))
            AgentToolResult(
                toolName = tool.name,
                isSuccess = false,
                summary = summary,
                outputText = "",
                targetPath = primaryPath,
                errorMessage = errText,
                durationMs = finishedAt - startedAt
            )
        }
    }

    /**
     * STEP 6a — the single command policy boundary.
     *
     * Resolves the same working directory `run_command` will use and asks
     * [AgentCommandPolicy] for one verdict. Returns null when there is no command
     * text at all, and a BLOCK verdict carries the honest reason to show the model.
     */
    private fun evaluateAgentCommandPolicy(
        context: AgentExecutionContext,
        rawCommand: String?,
        parsedArgs: JsonObject
    ): CommandPolicyVerdict? {
        val command = rawCommand?.trim().orEmpty()
        if (command.isEmpty()) return null

        val projectRoot = context.projectDisplayPath?.trim().orEmpty()
            .let { com.atoncode.app.core.files.ProjectPathResolver.resolveAbsolutePath(it) }
            ?.let { runCatching { java.io.File(it).canonicalFile }.getOrNull() }

        // Without a resolvable local project the tool itself fails honestly; the
        // policy still classifies with the safest possible assumption.
        val workingDir = projectRoot ?: java.io.File(".")
        val requestedSubdir = (parsedArgs["workingDirectory"] as? JsonPrimitive)?.content?.trim().orEmpty()
        val effectiveDir = resolvedCommandWorkingDirectory(projectRoot, requestedSubdir, workingDir)
        val allowedRoots = listOfNotNull(projectRoot)
        return AgentCommandPolicy.evaluate(
            rawCommand = command,
            workingDirectory = effectiveDir,
            allowedRoots = allowedRoots
        )
    }

    /**
     * Shared with the approval-request construction so the card always shows the
     * same project-relative directory the executed command will use.
     */
    internal fun resolvedCommandWorkingDirectory(
        projectRoot: File?,
        requestedSubdir: String,
        fallback: File
    ): File {
        val root = projectRoot ?: return fallback
        return if (requestedSubdir.isNotEmpty()) {
            runCatching { java.io.File(root, requestedSubdir).canonicalFile }.getOrNull()
                ?.takeIf { it.path == root.path || it.path.startsWith(root.path + java.io.File.separator) }
                ?: fallback
        } else {
            root
        }
    }

    private suspend fun evaluateCommandGate(
        context: AgentExecutionContext,
        rawCommand: String?,
        targetPaths: List<String>
    ): String? {
        if (context.agentMode == AgentMode.PLAN) {
            return "Plan Mode is read-only and blocks terminal command execution."
        }
        if (context.permissionMode == PermissionMode.ALLOW_READ_ONLY) {
            return "Permission mode is set to Read Only; executing terminal commands is blocked."
        }
        val rules = store.getPermissionRules()
        val candidates = (listOfNotNull(rawCommand?.trim()?.takeIf { it.isNotEmpty() }) + targetPaths).distinct()
        val wildcardShellRule = AgentPermissionManager.findLastMatchingWildcardRule(
            rules = rules,
            toolKey = "shell",
            candidates = candidates,
            isPath = false
        )
        if (wildcardShellRule?.decision == PermissionDecision.DENY.name) {
            return AgentPermissionManager.DENIED_BY_RULE_MESSAGE
        }
        val projectRule = context.projectId?.let { pid ->
            rules.lastOrNull { it.scope == pid && it.category == PermissionCategory.EXECUTE_COMMANDS.name }
        }
        val effective = projectRule ?: rules.lastOrNull {
            it.scope == "GLOBAL" && it.category == PermissionCategory.EXECUTE_COMMANDS.name
        }
        if (effective?.decision == PermissionDecision.DENY.name && wildcardShellRule == null) {
            return AgentPermissionManager.DENIED_BY_RULE_MESSAGE
        }
        return null
    }

    companion object {
        private val secretPattern = Regex(
            "(?:sk-[A-Za-z0-9_\\-]{12,}|AIza[0-9A-Za-z_\\-]{20,}|gh[pousr]_[A-Za-z0-9]{16,}|github_pat_[A-Za-z0-9_]{20,}|Bearer\\s+[A-Za-z0-9._\\-]{12,})",
            RegexOption.IGNORE_CASE
        )

        fun sanitizeTextForLog(text: String): String {
            val masked = secretPattern.replace(text) { "[REDACTED]" }
            val terminalMasked = TerminalSecretRedactor.redact(masked)
            return com.atoncode.app.core.github.GitHubSecretRedactor.redact(terminalMasked)
        }
    }
}
