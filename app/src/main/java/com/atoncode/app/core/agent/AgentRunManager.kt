package com.atoncode.app.core.agent

import com.atoncode.app.core.ai.ApiKeySelectionManager
import com.atoncode.app.core.ai.ChatImageAttachment
import com.atoncode.app.core.ai.ProviderAdapterRegistry
import com.atoncode.app.core.background.BackgroundExecutionCoordinator
import com.atoncode.app.core.commands.ResolvedCommandContext
import com.atoncode.app.core.database.AgentTaskEntity
import com.atoncode.app.core.database.AgentTaskStatus
import com.atoncode.app.core.database.BackgroundTaskStatus
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.mcp.McpServerManager
import com.atoncode.app.core.search.WebSearchRepository
import com.atoncode.app.core.skills.SkillExecutionContext
import com.atoncode.app.core.skills.SkillRepository
import com.atoncode.app.core.terminal.TerminalEngine
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ToolCallingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates active agent tasks across sessions, manages live [AgentState],
 * suspends cleanly for interactive permission/diff approvals, and exposes undo/rollback operations.
 */
class AgentRunManager(
    private val store: AgentStore,
    private val secretRetriever: (String) -> String,
    private val adapterRegistry: ProviderAdapterRegistry,
    private val storageResolver: suspend (projectId: String) -> ProjectStorageOperations?,
    private val keySelectionManager: ApiKeySelectionManager = ApiKeySelectionManager(),
    private val terminalEngine: TerminalEngine? = null,
    private val termuxGateway: TermuxAgentGateway? = null,
    private val skillRepository: SkillRepository? = null,
    private val webSearchRepository: WebSearchRepository? = null,
    private val mcpServerManager: McpServerManager? = null,
    private val backgroundCoordinator: BackgroundExecutionCoordinator? = null,
    private val backgroundPrefsProvider: suspend () -> Pair<Boolean, Boolean> = { true to true },
    private val gitHubRepository: com.atoncode.app.core.github.GitHubRepository? = null,
    private val projectRulesProvider: suspend (String?) -> List<PermissionRuleEntity> = { emptyList() },
    private val projectSkillsProvider: suspend (String?) -> List<SkillEntity> = { emptyList() },
    private val projectCreator: (suspend (sessionId: String, name: String, template: String?, description: String?) -> Result<CreatedProjectWorkspaceInfo>)? = null,
    private val commandPrefsProvider: suspend () -> Pair<Boolean, Int> = { false to 60 },
    private val toolCallingModeProvider: suspend (providerId: String, modelId: String) -> ToolCallingMode = { _, _ -> ToolCallingMode.AUTO },
    private val onToolCallingModeAutoSwitched: (suspend (providerId: String, modelId: String, mode: ToolCallingMode) -> Unit)? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    val toolRegistry = AgentToolRegistry(
        terminalEngine = terminalEngine,
        termuxGateway = termuxGateway,
        includeWorkspaceShellTools = true
    )
    val permissionManager = AgentPermissionManager(
        rulesProvider = { store.getPermissionRules() },
        ruleSaver = { store.upsertPermissionRule(it) },
        gitHubPermissionManager = gitHubRepository?.permissionManager,
        gitHubPermissionModeProvider = {
            gitHubRepository?.currentPermissionMode() ?: com.atoncode.app.core.github.GitHubPermissionMode.ASK_EVERY_TIME
        },
        projectRulesProvider = projectRulesProvider
    )
    val undoManager = AgentUndoManager(store)
    val toolExecutor = AgentToolExecutor(
        registry = toolRegistry,
        store = store,
        permissionManager = permissionManager,
        gitHubAuditLogger = { ghTool, summary, status, decision, err ->
            val repoName = gitHubRepository?.selectedRepo?.value?.fullName
            val acctId = gitHubRepository?.authManager?.getActiveAccount()?.id
            gitHubRepository?.permissionManager?.recordOperation(
                accountId = acctId,
                repoFullName = repoName,
                category = ghTool.githubCategory,
                operationName = ghTool.name,
                targetSummary = summary,
                status = status,
                approvalDecision = decision,
                errorMessage = err
            )
        }
    )
    val loopController = AgentLoopController(
        store = store,
        toolRegistry = toolRegistry,
        toolExecutor = toolExecutor,
        secretRetriever = secretRetriever,
        adapterProvider = { adapterRegistry.adapterFor(it) },
        keySelectionManager = keySelectionManager
    )

    private val _agentStates = MutableStateFlow<Map<String, AgentState>>(emptyMap())
    val agentStates: StateFlow<Map<String, AgentState>> = _agentStates.asStateFlow()

    private val _streamingPreviewBySession = MutableStateFlow<Map<String, Pair<String, String>>>(emptyMap())
    val streamingPreviewBySession: StateFlow<Map<String, Pair<String, String>>> = _streamingPreviewBySession.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pendingApprovals = ConcurrentHashMap<String, CompletableDeferred<PermissionDecision>>()
    private val pendingQuestions = ConcurrentHashMap<String, CompletableDeferred<String>>()

    fun answerQuestion(questionId: String, answer: String): Boolean =
        pendingQuestions.remove(questionId)?.complete(answer) == true

    fun hasPendingQuestion(questionId: String): Boolean =
        pendingQuestions.containsKey(questionId)

    fun stateForSession(sessionId: String): AgentState =
        _agentStates.value[sessionId] ?: AgentState()

    fun startAgentPrompt(
        sessionId: String,
        prompt: String,
        attachments: List<ChatImageAttachment> = emptyList(),
        permissionMode: PermissionMode = PermissionMode.ASK_EVERY_TIME,
        maxIterations: Int = 15,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        visibleUserMessage: String? = null,
        resolvedCommand: ResolvedCommandContext? = null,
        insertUserMessage: Boolean = true
    ) {
        if (activeJobs[sessionId]?.isActive == true) return
        val job = scope.launch {
            val now = System.currentTimeMillis()
            val attachmentSummary = if (attachments.isEmpty()) null else {
                "${attachments.size} image${if (attachments.size == 1) "" else "s"}: ${attachments.joinToString(", ") { it.displayName }}"
            }
            if (insertUserMessage) {
                store.upsertMessage(
                    MessageEntity(
                        id = UUID.randomUUID().toString(),
                        sessionId = sessionId,
                        role = "user",
                        content = visibleUserMessage?.takeIf { it.isNotBlank() } ?: prompt,
                        attachmentSummary = attachmentSummary,
                        status = MessageStatus.COMPLETED,
                        createdAt = now
                    )
                )
            }
            launchLoopInternal(
                sessionId = sessionId,
                prompt = prompt,
                attachments = attachments,
                permissionMode = permissionMode,
                maxIterations = maxIterations,
                autoFallbackEnabled = autoFallbackEnabled,
                maxHistoryMessages = maxHistoryMessages,
                contextStrategy = contextStrategy,
                maxOutputTokens = maxOutputTokens,
                temperature = temperature,
                resolvedCommand = resolvedCommand
            )
        }
        activeJobs[sessionId] = job
    }

    fun approvePlanAndExecuteBuild(
        sessionId: String,
        planTask: AgentTaskEntity,
        permissionMode: PermissionMode,
        maxIterations: Int,
        autoFallbackEnabled: Boolean,
        maxHistoryMessages: Int,
        contextStrategy: ContextStrategy,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f
    ) {
        if (activeJobs[sessionId]?.isActive == true) return
        val job = scope.launch {
            val session = store.getSession(sessionId) ?: return@launch
            store.upsertSession(session.copy(agentMode = AgentMode.BUILD.name, updatedAt = System.currentTimeMillis()))
            val buildPrompt = buildString {
                appendLine("Approved plan from Plan Mode. Switch to BUILD mode and implement the approved plan safely inside the project:")
                appendLine("Original task: ${planTask.taskDescription}")
                planTask.planText?.let {
                    appendLine()
                    appendLine("Approved Plan:")
                    appendLine(it.take(4000))
                }
            }
            store.upsertMessage(
                MessageEntity(
                    id = UUID.randomUUID().toString(),
                    sessionId = sessionId,
                    role = "user",
                    content = "Approved plan — execute changes in Build Mode.",
                    status = MessageStatus.COMPLETED,
                    createdAt = System.currentTimeMillis()
                )
            )
            launchLoopInternal(
                sessionId = sessionId,
                prompt = buildPrompt,
                attachments = emptyList(),
                permissionMode = permissionMode,
                maxIterations = maxIterations,
                autoFallbackEnabled = autoFallbackEnabled,
                maxHistoryMessages = maxHistoryMessages,
                contextStrategy = contextStrategy,
                maxOutputTokens = maxOutputTokens,
                temperature = temperature,
                forcedMode = AgentMode.BUILD
            )
        }
        activeJobs[sessionId] = job
    }

    fun resolveApproval(approvalId: String, decision: PermissionDecision) {
        pendingApprovals.remove(approvalId)?.complete(decision)
    }

    fun stopAgent(sessionId: String) {
        activeJobs.remove(sessionId)?.cancel()
        terminalEngine?.stopProcessesForAgentSession(sessionId)
        pendingApprovals.entries
            .filter { entry ->
                _agentStates.value[sessionId]?.pendingApproval?.approvalId == entry.key
            }
            .forEach { entry ->
                pendingApprovals.remove(entry.key)?.complete(PermissionDecision.DENY)
            }
        pendingQuestions.entries.forEach { entry ->
            pendingQuestions.remove(entry.key)?.complete("The user dismissed the question.")
        }
        updateState(sessionId) {
            it.copy(
                isRunning = false,
                phase = AgentPhase.CANCELLED,
                statusText = "Agent stopped",
                pendingApproval = null
            )
        }
        _streamingPreviewBySession.update { it - sessionId }
    }

    suspend fun undoLastChange(sessionId: String): UndoResult {
        val session = store.getSession(sessionId)
            ?: return UndoResult.Failure("", "", "Session not found.")
        val projectId = session.projectId
            ?: return UndoResult.Failure("", "", "No project attached to this session.")
        val storage = storageResolver(projectId)
            ?: return UndoResult.Failure("", "", "Project folder permission is unavailable. Re-select the project folder.")
        return undoManager.undoLastForSession(sessionId, storage)
    }

    suspend fun undoSpecificChange(sessionId: String, changeId: String): UndoResult {
        val session = store.getSession(sessionId)
            ?: return UndoResult.Failure(changeId, "", "Session not found.")
        val projectId = session.projectId
            ?: return UndoResult.Failure(changeId, "", "No project attached to this session.")
        val storage = storageResolver(projectId)
            ?: return UndoResult.Failure(changeId, "", "Project folder permission is unavailable.")
        return undoManager.undoChange(changeId, storage)
    }

    suspend fun rollbackTask(sessionId: String, taskId: String): Result<RollbackReport> = runCatching {
        val session = store.getSession(sessionId) ?: error("Session not found.")
        val projectId = session.projectId ?: error("No project attached to this session.")
        val storage = storageResolver(projectId) ?: error("Project folder permission is unavailable.")
        undoManager.rollbackTask(taskId, storage)
    }

    private suspend fun launchLoopInternal(
        sessionId: String,
        prompt: String,
        attachments: List<ChatImageAttachment>,
        permissionMode: PermissionMode,
        maxIterations: Int,
        autoFallbackEnabled: Boolean,
        maxHistoryMessages: Int,
        contextStrategy: ContextStrategy,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        forcedMode: AgentMode? = null,
        resolvedCommand: ResolvedCommandContext? = null
    ) {
        val session = store.getSession(sessionId) ?: return
        val mode = forcedMode ?: runCatching { AgentMode.valueOf(session.agentMode) }.getOrDefault(AgentMode.BUILD)
        val project = session.projectId?.let { store.getProject(it) }
        val storage = session.projectId?.let { storageResolver(it) }
        val taskId = UUID.randomUUID().toString()

        val projectSkills = runCatching {
            projectSkillsProvider(project?.id ?: session.projectId)
        }.getOrDefault(emptyList())
        val skillCtx = SkillExecutionContext(
            userPrompt = prompt,
            projectName = project?.name ?: session.projectName,
            projectDescription = project?.description
        )
        val activeSkills = skillRepository?.resolveActiveSkills(
            context = skillCtx,
            extraSkills = projectSkills
        )?.activeSkills
            ?: if (projectSkills.isNotEmpty()) {
                com.atoncode.app.core.skills.SkillActivationManager()
                    .selectActiveFromEntities(projectSkills, skillCtx)
                    .activeSkills
            } else {
                emptyList()
            }

        val dynamicTools = buildList<AgentTool> {
            val searchCfg = webSearchRepository?.currentConfig()
            if (searchCfg?.enabled == true && webSearchRepository != null) {
                add(WebSearchAgentTool { q, count -> webSearchRepository.search(q, count) })
            }
            val mcpMgr = mcpServerManager
            if (mcpMgr != null) {
                val mcpTools = mcpMgr.refreshToolIndex()
                mcpTools.forEach { reg ->
                    add(McpAgentTool(reg) { sId, rName, args -> mcpMgr.invokeTool(sId, rName, args) })
                }
            }
            val ghRepo = gitHubRepository
            if (ghRepo != null) {
                val selectedGhRepo = ghRepo.selectedRepo.value ?: ghRepo.refreshSelectedRepositoryIfConfigured()
                val ghPermMode = ghRepo.currentPermissionMode()
                addAll(
                    ghRepo.toolRegistry.buildToolsForAgentSession(
                        agentMode = mode,
                        permissionMode = ghPermMode,
                        selectedRepo = selectedGhRepo
                    )
                )
            }
        }

        val (autoApproveCommands, commandTimeoutSeconds) = runCatching { commandPrefsProvider() }.getOrDefault(false to 60)
        val resolvedModelForMode = session.modelId.ifBlank {
            store.getProvider(session.providerId)?.let { it.customModelId.ifBlank { it.defaultModelId } }.orEmpty()
        }
        val resolvedToolCallingMode = runCatching {
            toolCallingModeProvider(session.providerId, resolvedModelForMode)
        }.getOrDefault(ToolCallingMode.AUTO)

        val execContext = AgentExecutionContext(
            sessionId = sessionId,
            taskId = taskId,
            projectId = project?.id,
            projectName = project?.name ?: session.projectName,
            projectDescription = project?.description,
            projectDisplayPath = project?.displayPath,
            storage = storage,
            agentMode = mode,
            permissionMode = permissionMode,
            maxIterations = maxIterations.coerceIn(1, 50),
            autoFallbackEnabled = autoFallbackEnabled,
            maxHistoryMessages = maxHistoryMessages,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            commandTimeoutSeconds = commandTimeoutSeconds,
            autoApproveCommands = autoApproveCommands,
            toolCallingMode = resolvedToolCallingMode,
            activeSkills = activeSkills,
            resolvedCommand = resolvedCommand,
            dynamicTools = dynamicTools,
            questionAnswerer = { questionId, args ->
                val deferred = CompletableDeferred<String>()
                pendingQuestions[questionId] = deferred
                updateState(sessionId) {
                    it.copy(
                        phase = AgentPhase.WAITING_APPROVAL,
                        statusText = "Waiting for answer: ${toolRegistry.getTool("question")?.summarizeCall(args) ?: "Question"}"
                    )
                }
                try {
                    deferred.await()
                } catch (ce: CancellationException) {
                    pendingQuestions.remove(questionId)
                    throw ce
                }
            },
            projectCreator = projectCreator?.let { creator ->
                { name, template, description -> creator(sessionId, name, template, description) }
            },
            contextRefresher = { prev ->
                val updatedSession = store.getSession(sessionId)
                val newProjId = updatedSession?.projectId ?: prev.projectId
                val newProj = newProjId?.let { store.getProject(it) }
                val newStorage = newProjId?.let { storageResolver(it) }
                val newSkillsList = runCatching { projectSkillsProvider(newProj?.id ?: newProjId) }.getOrDefault(emptyList())
                val newSkillCtx = SkillExecutionContext(
                    userPrompt = prompt,
                    projectName = newProj?.name ?: updatedSession?.projectName ?: prev.projectName,
                    projectDescription = newProj?.description ?: prev.projectDescription
                )
                val newActiveSkills = skillRepository?.resolveActiveSkills(
                    context = newSkillCtx,
                    extraSkills = newSkillsList
                )?.activeSkills
                    ?: if (newSkillsList.isNotEmpty()) {
                        com.atoncode.app.core.skills.SkillActivationManager()
                            .selectActiveFromEntities(newSkillsList, newSkillCtx)
                            .activeSkills
                    } else {
                        prev.activeSkills
                    }
                prev.copy(
                    projectId = newProj?.id ?: newProjId,
                    projectName = newProj?.name ?: updatedSession?.projectName ?: prev.projectName,
                    projectDescription = newProj?.description ?: prev.projectDescription,
                    projectDisplayPath = newProj?.displayPath ?: prev.projectDisplayPath,
                    storage = newStorage ?: prev.storage,
                    activeSkills = newActiveSkills
                )
            },
            onAutoSwitchToolCallingMode = onToolCallingModeAutoSwitched
        )

        val (bgWorkEnabled, bgNotifEnabled) = runCatching { backgroundPrefsProvider() }.getOrDefault(true to true)
        val bgTask = backgroundCoordinator?.beginTask(
            sessionId = sessionId,
            projectId = project?.id,
            agentTaskId = taskId,
            title = resolvedCommand?.commandName?.let { "$it · ${project?.name ?: session.title}" }
                ?: (project?.name ?: session.title),
            maxIterations = execContext.maxIterations,
            backgroundWorkEnabled = bgWorkEnabled
        )

        updateState(sessionId) {
            AgentState(
                isRunning = true,
                taskId = taskId,
                phase = AgentPhase.THINKING,
                statusText = "Starting ${mode.label} agent…",
                mode = mode,
                currentIteration = 0,
                maxIterations = execContext.maxIterations
            )
        }

        var terminalBgStatus = BackgroundTaskStatus.COMPLETED
        var terminalBgSummary = "Finished"
        var terminalBgError: String? = null

        try {
            val finishedTask = loopController.runTask(
                context = execContext,
                userPrompt = prompt,
                attachments = attachments,
                contextStrategy = contextStrategy,
                onEvent = { event ->
                    handleEvent(sessionId, event)
                    if (bgTask != null && event is AgentEvent.StatusUpdated) {
                        scope.launch {
                            backgroundCoordinator?.updateProgress(
                                bgTaskId = bgTask.id,
                                progressText = event.statusText,
                                iteration = event.iteration,
                                backgroundWorkEnabled = bgWorkEnabled
                            )
                        }
                    }
                },
                approvalRequester = { req ->
                    val deferred = CompletableDeferred<PermissionDecision>()
                    pendingApprovals[req.approvalId] = deferred
                    updateState(sessionId) {
                        it.copy(
                            phase = AgentPhase.WAITING_APPROVAL,
                            statusText = "Waiting for permission: ${req.actionSummary}",
                            pendingApproval = req
                        )
                    }
                    try {
                        deferred.await()
                    } catch (ce: CancellationException) {
                        pendingApprovals.remove(req.approvalId)
                        throw ce
                    }
                }
            )
            terminalBgStatus = when (finishedTask.status) {
                AgentTaskStatus.CANCELLED -> BackgroundTaskStatus.CANCELLED
                AgentTaskStatus.FAILED -> BackgroundTaskStatus.FAILED
                else -> BackgroundTaskStatus.COMPLETED
            }
            terminalBgSummary = when (finishedTask.status) {
                AgentTaskStatus.PLAN_READY -> "Plan ready (${finishedTask.toolCallsCount} tool calls)"
                AgentTaskStatus.COMPLETED -> "Completed (${finishedTask.toolCallsCount} tool calls)"
                AgentTaskStatus.PARTIAL -> "Partially completed"
                AgentTaskStatus.CANCELLED -> "Stopped by user"
                else -> "Failed"
            }
            terminalBgError = finishedTask.errorSummary
        } catch (ce: CancellationException) {
            terminalBgStatus = BackgroundTaskStatus.CANCELLED
            terminalBgSummary = "Stopped by user"
            throw ce
        } catch (t: Throwable) {
            terminalBgStatus = BackgroundTaskStatus.FAILED
            terminalBgSummary = "Agent failed"
            terminalBgError = t.message
            throw t
        } finally {
            if (bgTask != null) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    backgroundCoordinator?.finishTask(
                        bgTaskId = bgTask.id,
                        status = terminalBgStatus,
                        summaryText = terminalBgSummary,
                        errorMessage = terminalBgError,
                        notificationsEnabled = bgNotifEnabled
                    )
                }
            }
            activeJobs.remove(sessionId)
            _streamingPreviewBySession.update { it - sessionId }
            updateState(sessionId) { prev ->
                prev.copy(isRunning = false, pendingApproval = null, activeToolName = null)
            }
        }
    }

    private fun handleEvent(sessionId: String, event: AgentEvent) {
        when (event) {
            is AgentEvent.TaskStarted -> {
                updateState(sessionId) {
                    it.copy(isRunning = true, taskId = event.task.id)
                }
            }
            is AgentEvent.StatusUpdated -> {
                updateState(sessionId) {
                    it.copy(
                        phase = event.phase,
                        statusText = event.statusText,
                        currentIteration = event.iteration,
                        activeToolName = event.activeToolName
                    )
                }
            }
            is AgentEvent.ApprovalRequested -> {
                updateState(sessionId) {
                    it.copy(
                        phase = AgentPhase.WAITING_APPROVAL,
                        statusText = "Waiting approval: ${event.request.actionSummary}",
                        pendingApproval = event.request
                    )
                }
            }
            is AgentEvent.ApprovalResolved -> {
                updateState(sessionId) {
                    it.copy(pendingApproval = null)
                }
            }
            is AgentEvent.ToolStarted -> {
                updateState(sessionId) {
                    it.copy(activeToolName = event.execution.toolName)
                }
            }
            is AgentEvent.ToolFinished -> {
                updateState(sessionId) { prev ->
                    val target = event.execution.targetPath
                    val nextInspected = if (event.execution.status == "COMPLETED" && event.fileChange == null && target != null) {
                        (prev.inspectedFiles + target).distinct()
                    } else prev.inspectedFiles
                    val nextModified = if (event.fileChange != null) {
                        (prev.modifiedFiles + (event.fileChange.newFilePath ?: event.fileChange.filePath)).distinct()
                    } else prev.modifiedFiles
                    val isOk = event.execution.status == "COMPLETED"
                    prev.copy(
                        activeToolName = null,
                        inspectedFiles = nextInspected,
                        modifiedFiles = nextModified,
                        completedOperationsCount = prev.completedOperationsCount + if (isOk) 1 else 0,
                        failedOperationsCount = prev.failedOperationsCount + if (!isOk) 1 else 0
                    )
                }
            }
            is AgentEvent.TextStreaming -> {
                _streamingPreviewBySession.update { map ->
                    if (event.partialText.isEmpty()) map - sessionId
                    else map + (sessionId to (event.assistantMessageId to event.partialText))
                }
            }
            is AgentEvent.UsageReported -> {
                updateState(sessionId) { it.copy(lastUsage = event.usage) }
            }
            is AgentEvent.TaskFinished -> {
                updateState(sessionId) { prev ->
                    prev.copy(
                        isRunning = false,
                        phase = when (event.task.status) {
                            AgentTaskStatus.COMPLETED, AgentTaskStatus.PLAN_READY, AgentTaskStatus.PARTIAL -> AgentPhase.COMPLETED
                            AgentTaskStatus.CANCELLED -> AgentPhase.CANCELLED
                            else -> AgentPhase.FAILED
                        },
                        statusText = when (event.task.status) {
                            AgentTaskStatus.PLAN_READY -> "Plan ready — review & approve to apply changes"
                            AgentTaskStatus.COMPLETED -> "Completed (${event.task.toolCallsCount} tool calls)"
                            AgentTaskStatus.PARTIAL -> "Partially completed (${event.task.errorSummary ?: "review details"})"
                            AgentTaskStatus.CANCELLED -> "Stopped by user"
                            else -> event.task.errorSummary ?: "Failed"
                        },
                        latestPlanTask = if (event.task.status == AgentTaskStatus.PLAN_READY) event.task else prev.latestPlanTask,
                        pendingApproval = null,
                        activeToolName = null
                    )
                }
            }
            is AgentEvent.FallbackNotice -> {
                updateState(sessionId) { it.copy(statusText = event.message) }
            }
        }
    }

    private fun updateState(sessionId: String, transform: (AgentState) -> AgentState) {
        _agentStates.update { current ->
            val prev = current[sessionId] ?: AgentState()
            current + (sessionId to transform(prev))
        }
    }
}
