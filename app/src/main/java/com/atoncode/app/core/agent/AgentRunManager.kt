package com.atoncode.app.core.agent

import com.atoncode.app.core.ai.ApiKeySelectionManager
import com.atoncode.app.core.ai.ChatImageAttachment
import com.atoncode.app.core.ai.ProviderAdapterRegistry
import com.atoncode.app.core.ai.ProviderToolCall
import com.atoncode.app.core.background.BackgroundExecutionCoordinator
import com.atoncode.app.core.commands.ResolvedCommandContext
import com.atoncode.app.core.database.BackgroundTaskStatus
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.mcp.McpServerManager
import com.atoncode.app.core.search.WebSearchRepository
import com.atoncode.app.core.skills.SkillExecutionContext
import com.atoncode.app.core.skills.SkillRepository
import com.atoncode.app.data.preferences.AiResponseLanguage
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ReasoningEffort
import com.atoncode.app.domain.model.ToolCallingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates active agent runs across sessions, manages live [AgentState],
 * and suspends cleanly for interactive permission/diff approvals.
 */
class AgentRunManager(
    private val store: AgentStore,
    private val secretRetriever: (String) -> String,
    private val adapterRegistry: ProviderAdapterRegistry,
    private val storageResolver: suspend (projectId: String) -> ProjectStorageOperations?,
    private val keySelectionManager: ApiKeySelectionManager = ApiKeySelectionManager(),
    private val skillRepository: SkillRepository? = null,
    private val webSearchRepository: WebSearchRepository? = null,
    private val mcpServerManager: McpServerManager? = null,
    private val backgroundCoordinator: BackgroundExecutionCoordinator? = null,
    private val backgroundPrefsProvider: suspend () -> Pair<Boolean, Boolean> = { true to true },
    private val gitHubRepository: com.atoncode.app.core.github.GitHubRepository? = null,
    private val projectRulesProvider: suspend (String?) -> List<PermissionRuleEntity> = { emptyList() },
    private val projectSkillsProvider: suspend (String?) -> List<SkillEntity> = { emptyList() },
    private val projectCreator: (suspend (sessionId: String, name: String, template: String?, description: String?) -> Result<CreatedProjectWorkspaceInfo>)? = null,
    private val projectImporter: (suspend (sessionId: String, sourcePath: String, newName: String?, skipGitObjects: Boolean) -> Result<ImportedProjectWorkspaceInfo>)? = null,
    private val workspaceRootProvider: (() -> String)? = null,
    private val protectedPathsProvider: (() -> com.atoncode.app.core.files.ProtectedPaths?)? = null,
    private val commandPrefsProvider: suspend () -> Pair<Boolean, Int> = { false to 60 },
    private val shellToolEnabledProvider: () -> Boolean = { false },
    private val toolCallingModeProvider: suspend (providerId: String, modelId: String) -> ToolCallingMode = { _, _ -> ToolCallingMode.AUTO },
    private val onToolCallingModeAutoSwitched: (suspend (providerId: String, modelId: String, mode: ToolCallingMode) -> Unit)? = null,
    private val aiResponseLanguageProvider: suspend () -> AiResponseLanguage = { AiResponseLanguage.AUTO },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    val toolRegistry = AgentToolRegistry(
        includeWorkspaceShellTools = runCatching { shellToolEnabledProvider() }.getOrDefault(false)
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

    data class StreamingReasoningPreview(
        val assistantMessageId: String,
        val text: String,
        val elapsedSeconds: Int
    )

    data class AgentWorkspaceMutationEvent(
        val projectId: String?,
        val sessionId: String,
        val toolName: String,
        val targetPath: String?,
        val timestampMs: Long = System.currentTimeMillis()
    )

    private val _agentStates = MutableStateFlow<Map<String, AgentState>>(emptyMap())
    val agentStates: StateFlow<Map<String, AgentState>> = _agentStates.asStateFlow()

    private val _streamingPreviewBySession = MutableStateFlow<Map<String, Pair<String, String>>>(emptyMap())
    val streamingPreviewBySession: StateFlow<Map<String, Pair<String, String>>> = _streamingPreviewBySession.asStateFlow()

    private val _streamingReasoningBySession = MutableStateFlow<Map<String, StreamingReasoningPreview>>(emptyMap())
    val streamingReasoningBySession: StateFlow<Map<String, StreamingReasoningPreview>> = _streamingReasoningBySession.asStateFlow()

    private val _activeStreamingMessageIdBySession = MutableStateFlow<Map<String, String>>(emptyMap())
    val activeStreamingMessageIdBySession: StateFlow<Map<String, String>> = _activeStreamingMessageIdBySession.asStateFlow()

    private val _workspaceMutationEvents = kotlinx.coroutines.flow.MutableSharedFlow<AgentWorkspaceMutationEvent>(
        extraBufferCapacity = 32
    )
    val workspaceMutationEvents: kotlinx.coroutines.flow.SharedFlow<AgentWorkspaceMutationEvent> = _workspaceMutationEvents

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeRerunJobs = ConcurrentHashMap<String, Job>()
    private val activeSessionProjectIds = ConcurrentHashMap<String, String>()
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
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
        visibleUserMessage: String? = null,
        resolvedCommand: ResolvedCommandContext? = null,
        insertUserMessage: Boolean = true
    ) {
        if (activeJobs[sessionId]?.isActive == true || activeRerunJobs.containsKey(sessionId)) return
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
                autoFallbackEnabled = autoFallbackEnabled,
                maxHistoryMessages = maxHistoryMessages,
                contextStrategy = contextStrategy,
                maxOutputTokens = maxOutputTokens,
                temperature = temperature,
                reasoningEffort = reasoningEffort,
                resolvedCommand = resolvedCommand
            )
        }
        activeJobs[sessionId] = job
    }

    fun resolveApproval(approvalId: String, decision: PermissionDecision) {
        pendingApprovals.remove(approvalId)?.complete(decision)
    }

    /**
     * STEP 6d-3 — Re-run one finished `run_command` card through the SAME safe path.
     *
     * The stored arguments JSON is executed by a dedicated [AgentToolExecutor] whose
     * registry includes the workspace/shell tools, so `run_command` re-checks
     * [com.atoncode.app.core.command.AgentCommandPolicy] right before starting a
     * process and the executor's approval branch still asks the user (inline
     * approval card via [pendingApprovals] / [resolveApproval]) for anything that is
     * not on the read-only auto-allow list. No `core/terminal` engine is involved.
     *
     * The switch "Workspace shell tool" stays the master gate: when it is off, no
     * shell command may run, including a re-run. A new [ToolExecutionEntity] is
     * persisted on the same message so the chat shows the new attempt next to the
     * original card; the original row is never modified.
     */
    fun rerunShellCommand(
        sessionId: String,
        stored: ToolExecutionEntity,
        permissionMode: PermissionMode = PermissionMode.ASK_EVERY_TIME
    ): ShellRerunOutcome {
        if (!runCatching { shellToolEnabledProvider() }.getOrDefault(false)) {
            return ShellRerunOutcome.SHELL_TOOL_OFF
        }
        if (stored.toolName.trim().lowercase() != "run_command" || stored.sessionId != sessionId) {
            return ShellRerunOutcome.NOT_RERUNNABLE
        }
        val parsed = stored.argumentsJson.trim().takeIf { it.isNotEmpty() }?.let { raw ->
            runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        } ?: return ShellRerunOutcome.NOT_RERUNNABLE
        val command = (parsed["command"] as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.contentOrNull
            ?.trim()
        if (command.isNullOrEmpty()) return ShellRerunOutcome.NOT_RERUNNABLE
        if (activeJobs[sessionId]?.isActive == true || activeRerunJobs.containsKey(sessionId)) {
            return ShellRerunOutcome.BUSY
        }
        // Keep only the arguments run_command itself declares, so a legacy or edited
        // row can never smuggle unexpected keys into a re-run.
        val cleanArgumentsJson = buildJsonObject {
            put("command", JsonPrimitive(command))
            (parsed["workingDirectory"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { put("workingDirectory", JsonPrimitive(it)) }
            (parsed["timeoutSeconds"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.toIntOrNull()
                ?.let { put("timeoutSeconds", JsonPrimitive(it.coerceIn(5, 300))) }
        }.toString()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val session = store.getSession(sessionId) ?: return@launch
            launchShellRerun(session, stored, cleanArgumentsJson, permissionMode)
        }
        activeRerunJobs[sessionId] = job
        job.invokeOnCompletion { activeRerunJobs.remove(sessionId) }
        job.start()
        return ShellRerunOutcome.STARTED
    }

    private suspend fun launchShellRerun(
        session: com.atoncode.app.core.database.SessionEntity,
        stored: ToolExecutionEntity,
        cleanArgumentsJson: String,
        permissionMode: PermissionMode
    ) {
        val sessionId = session.id
        val project = session.projectId?.let { store.getProject(it) }
        val storage = session.projectId?.let { storageResolver(it) }
        val mode = runCatching { AgentMode.valueOf(session.agentMode) }.getOrDefault(AgentMode.BUILD)
        val (autoApproveCommands, commandTimeoutSeconds) = runCatching { commandPrefsProvider() }.getOrDefault(false to 60)
        val rerunRegistry = AgentToolRegistry(includeWorkspaceShellTools = true)
        val rerunExecutor = AgentToolExecutor(
            registry = rerunRegistry,
            store = store,
            permissionManager = permissionManager
        )
        val rerunContext = AgentExecutionContext(
            sessionId = sessionId,
            taskId = UUID.randomUUID().toString(),
            projectId = project?.id,
            projectName = project?.name ?: session.projectName,
            projectDescription = project?.description,
            projectDisplayPath = project?.displayPath,
            storage = storage,
            protectedPaths = protectedPathsProvider?.invoke(),
            agentMode = mode,
            permissionMode = permissionMode,
            commandTimeoutSeconds = commandTimeoutSeconds,
            autoApproveCommands = autoApproveCommands
        )
        val call = ProviderToolCall(
            id = UUID.randomUUID().toString(),
            name = "run_command",
            argumentsJson = cleanArgumentsJson
        )
        session.projectId?.let { activeSessionProjectIds[sessionId] = it }
        updateState(sessionId) {
            it.copy(
                isRunning = true,
                phase = AgentPhase.APPLYING_CHANGES,
                statusText = "Re-running command…",
                pendingApproval = null,
                activeToolName = "run_command"
            )
        }
        var wasCancelled = false
        try {
            rerunExecutor.execute(
                call = call,
                messageId = stored.messageId,
                context = rerunContext,
                sessionState = ToolExecutionSessionState(),
                onEvent = { event -> handleEvent(sessionId, event) },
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
        } catch (ce: CancellationException) {
            wasCancelled = true
            throw ce
        } catch (t: Throwable) {
            // AgentToolExecutor already records a tool failure as a FAILED execution row.
            val ignored = t.message
        } finally {
            _activeStreamingMessageIdBySession.update { it - sessionId }
            pendingApprovals.entries
                .filter { entry -> _agentStates.value[sessionId]?.pendingApproval?.approvalId == entry.key }
                .forEach { entry -> pendingApprovals.remove(entry.key) }
            activeSessionProjectIds.remove(sessionId)
            updateState(sessionId) { prev ->
                prev.copy(
                    isRunning = false,
                    phase = if (wasCancelled) AgentPhase.CANCELLED else AgentPhase.COMPLETED,
                    statusText = if (wasCancelled) "Agent stopped" else "Command finished",
                    pendingApproval = null,
                    activeToolName = null
                )
            }
        }
    }

    fun stopAgent(sessionId: String) {
        activeJobs.remove(sessionId)?.cancel()
        activeRerunJobs.remove(sessionId)?.cancel()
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
        _streamingReasoningBySession.update { it - sessionId }
        _activeStreamingMessageIdBySession.update { it - sessionId }
    }

    private suspend fun launchLoopInternal(
        sessionId: String,
        prompt: String,
        attachments: List<ChatImageAttachment>,
        permissionMode: PermissionMode,
        autoFallbackEnabled: Boolean,
        maxHistoryMessages: Int,
        contextStrategy: ContextStrategy,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
        forcedMode: AgentMode? = null,
        resolvedCommand: ResolvedCommandContext? = null
    ) {
        val session = store.getSession(sessionId) ?: return
        val mode = forcedMode ?: runCatching { AgentMode.valueOf(session.agentMode) }.getOrDefault(AgentMode.BUILD)
        val project = session.projectId?.let { store.getProject(it) }
        val storage = session.projectId?.let { storageResolver(it) }
        session.projectId?.let { activeSessionProjectIds[sessionId] = it }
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
        val resolvedAiResponseLanguage = runCatching { aiResponseLanguageProvider() }.getOrDefault(AiResponseLanguage.AUTO)

        val execContext = AgentExecutionContext(
            sessionId = sessionId,
            taskId = taskId,
            projectId = project?.id,
            projectName = project?.name ?: session.projectName,
            projectDescription = project?.description,
            projectDisplayPath = project?.displayPath,
            storage = storage,
            protectedPaths = protectedPathsProvider?.invoke(),
            agentMode = mode,
            permissionMode = permissionMode,
            autoFallbackEnabled = autoFallbackEnabled,
            maxHistoryMessages = maxHistoryMessages,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            reasoningEffort = reasoningEffort,
            commandTimeoutSeconds = commandTimeoutSeconds,
            autoApproveCommands = autoApproveCommands,
            toolCallingMode = resolvedToolCallingMode,
            aiResponseLanguage = resolvedAiResponseLanguage,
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
            projectImporter = projectImporter?.let { importer ->
                { sourcePath, newName, skipGitObjects -> importer(sessionId, sourcePath, newName, skipGitObjects) }
            },
            workspaceRootProvider = workspaceRootProvider,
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
                val refreshedAiResponseLanguage = runCatching { aiResponseLanguageProvider() }.getOrDefault(prev.aiResponseLanguage)
                val resolvedId = newProj?.id ?: newProjId
                if (!resolvedId.isNullOrBlank()) activeSessionProjectIds[sessionId] = resolvedId
                prev.copy(
                    projectId = resolvedId,
                    projectName = newProj?.name ?: updatedSession?.projectName ?: prev.projectName,
                    projectDescription = newProj?.description ?: prev.projectDescription,
                    projectDisplayPath = newProj?.displayPath ?: prev.projectDisplayPath,
                    storage = newStorage ?: prev.storage,
                    aiResponseLanguage = refreshedAiResponseLanguage,
                    activeSkills = newActiveSkills,
                    projectImporter = prev.projectImporter,
                    workspaceRootProvider = prev.workspaceRootProvider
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
            maxIterations = 0,
            backgroundWorkEnabled = bgWorkEnabled
        )

        updateState(sessionId) {
            AgentState(
                isRunning = true,
                phase = AgentPhase.THINKING,
                statusText = "Thinking…",
                mode = mode
            )
        }

        var terminalBgStatus = BackgroundTaskStatus.COMPLETED
        var terminalBgSummary = "Finished"
        var terminalBgError: String? = null

        try {
            val finishedRun = loopController.runTask(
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
            terminalBgStatus = when (finishedRun.status) {
                AgentRunStatus.CANCELLED -> BackgroundTaskStatus.CANCELLED
                AgentRunStatus.FAILED -> BackgroundTaskStatus.FAILED
                else -> BackgroundTaskStatus.COMPLETED
            }
            terminalBgSummary = when (finishedRun.status) {
                AgentRunStatus.PLAN_READY -> "Plan ready"
                AgentRunStatus.COMPLETED -> "Completed"
                AgentRunStatus.PARTIAL -> "Partially completed"
                AgentRunStatus.CANCELLED -> "Stopped by user"
                AgentRunStatus.FAILED -> "Failed"
            }
            terminalBgError = finishedRun.errorSummary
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
            activeSessionProjectIds.remove(sessionId)
            _streamingPreviewBySession.update { it - sessionId }
            _streamingReasoningBySession.update { it - sessionId }
            _activeStreamingMessageIdBySession.update { it - sessionId }
            updateState(sessionId) { prev ->
                prev.copy(isRunning = false, pendingApproval = null, activeToolName = null)
            }
        }
    }

    private fun handleEvent(sessionId: String, event: AgentEvent) {
        when (event) {
            is AgentEvent.RunStarted -> {
                updateState(sessionId) {
                    it.copy(isRunning = true)
                }
            }
            is AgentEvent.StatusUpdated -> {
                updateState(sessionId) {
                    it.copy(
                        phase = event.phase,
                        statusText = event.statusText,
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
                if (event.execution.messageId.isNotBlank()) {
                    _activeStreamingMessageIdBySession.update { it + (sessionId to event.execution.messageId) }
                }
                updateState(sessionId) {
                    it.copy(activeToolName = event.execution.toolName)
                }
            }
            is AgentEvent.ToolFinished -> {
                val target = event.execution.targetPath
                val isOk = event.execution.status == "COMPLETED"
                val isMutating = event.execution.toolName in setOf(
                    "create_file", "create_directory", "write_file",
                    "replace_text", "insert_text", "delete_file", "rename_file",
                    "move_file", "copy_file"
                )
                val isCommandTool = event.execution.toolName in setOf(
                    "terminal_run_command", "run_command",
                    "run_terminal_command", "run_shell_command", "github_pull_sync"
                )
                if (isOk && (isMutating || isCommandTool)) {
                    _workspaceMutationEvents.tryEmit(
                        AgentWorkspaceMutationEvent(
                            projectId = activeSessionProjectIds[sessionId],
                            sessionId = sessionId,
                            toolName = event.execution.toolName,
                            targetPath = target
                        )
                    )
                }
                updateState(sessionId) { prev ->
                    val nextInspected = if (isOk && !isMutating && target != null) {
                        (prev.inspectedFiles + target).distinct()
                    } else prev.inspectedFiles
                    val nextModified = if (isOk && isMutating && target != null) {
                        (prev.modifiedFiles + target).distinct()
                    } else prev.modifiedFiles
                    prev.copy(
                        activeToolName = null,
                        inspectedFiles = nextInspected,
                        modifiedFiles = nextModified
                    )
                }
            }
            is AgentEvent.TextStreaming -> {
                if (event.assistantMessageId.isNotBlank()) {
                    _activeStreamingMessageIdBySession.update { it + (sessionId to event.assistantMessageId) }
                }
                _streamingPreviewBySession.update { map ->
                    if (event.partialText.isEmpty()) map - sessionId
                    else map + (sessionId to (event.assistantMessageId to event.partialText))
                }
            }
            is AgentEvent.ReasoningStreaming -> {
                if (event.assistantMessageId.isNotBlank()) {
                    _activeStreamingMessageIdBySession.update { it + (sessionId to event.assistantMessageId) }
                }
                _streamingReasoningBySession.update { map ->
                    map + (sessionId to StreamingReasoningPreview(
                        assistantMessageId = event.assistantMessageId,
                        text = event.partialReasoning,
                        elapsedSeconds = event.elapsedSeconds
                    ))
                }
            }
            is AgentEvent.UsageReported -> {
                updateState(sessionId) { it.copy(lastUsage = event.usage) }
            }
            is AgentEvent.RunFinished -> {
                _streamingPreviewBySession.update { it - sessionId }
                _streamingReasoningBySession.update { it - sessionId }
                _activeStreamingMessageIdBySession.update { it - sessionId }
                updateState(sessionId) { prev ->
                    prev.copy(
                        isRunning = false,
                        phase = when (event.result.status) {
                            AgentRunStatus.COMPLETED, AgentRunStatus.PLAN_READY, AgentRunStatus.PARTIAL -> AgentPhase.COMPLETED
                            AgentRunStatus.CANCELLED -> AgentPhase.CANCELLED
                            AgentRunStatus.FAILED -> AgentPhase.FAILED
                        },
                        statusText = when (event.result.status) {
                            AgentRunStatus.PLAN_READY -> "Plan ready"
                            AgentRunStatus.COMPLETED -> "Completed"
                            AgentRunStatus.PARTIAL -> "Partially completed"
                            AgentRunStatus.CANCELLED -> "Stopped by user"
                            AgentRunStatus.FAILED -> event.result.errorSummary ?: "Failed"
                        },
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
