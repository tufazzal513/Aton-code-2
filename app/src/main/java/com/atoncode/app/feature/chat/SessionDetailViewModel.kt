package com.atoncode.app.feature.chat

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.agent.AgentState
import com.atoncode.app.core.agent.UndoResult
import com.atoncode.app.core.ai.ChatImageAttachment
import com.atoncode.app.core.ai.ChatImageAttachmentHelper
import com.atoncode.app.core.ai.ImageSupportAssessment
import com.atoncode.app.core.ai.ProviderAdapterRegistry
import com.atoncode.app.core.ai.TokenUsage
import com.atoncode.app.core.commands.CustomCommandDispatch
import com.atoncode.app.core.database.AgentTaskEntity
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.FileChangeEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.data.repository.SessionStreamUpdate
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SessionDetailUiState(
    val session: SessionEntity? = null,
    val messages: List<MessageEntity> = emptyList(),
    val toolExecutions: List<ToolExecutionEntity> = emptyList(),
    val agentTasks: List<AgentTaskEntity> = emptyList(),
    val fileChanges: List<FileChangeEntity> = emptyList(),
    val agentState: AgentState = AgentState(),
    val permissionMode: PermissionMode = PermissionMode.ASK_EVERY_TIME,
    val providers: List<ProviderEntity> = emptyList(),
    val apiKeys: List<ApiKeyMetadataEntity> = emptyList(),
    val models: List<ModelEntity> = emptyList(),
    val commands: List<CustomCommandEntity> = emptyList(),
    val projectFiles: List<String> = emptyList(),
    val permissionRules: List<PermissionRuleEntity> = emptyList(),
    val isStreaming: Boolean = false,
    val streamingMessageId: String? = null,
    val streamingText: String = "",
    val streamingReasoning: String = "",
    val fallbackNotice: String? = null,
    val fallbackNotices: List<String> = emptyList(),
    val liveUsage: TokenUsage? = null,
    val pendingAttachments: List<ChatImageAttachment> = emptyList(),
    val attachmentWarning: String? = null,
    val imageSupport: ImageSupportAssessment = ImageSupportAssessment(false, "Checking model capabilities…"),
    val contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
    val contextLimit: Int = 12,
    val maxOutputTokens: Int = 1024,
    val temperature: Float = 0.2f,
    val knownContextWindow: Int? = null,
    val activeContextNotice: String? = null,
    val isSummarizing: Boolean = false,
    val snackbarEvent: String? = null,
    val backgroundNotificationsEnabled: Boolean = true,
    val backgroundWorkEnabled: Boolean = true,
    val streamingStartedAtMs: Long? = null,
    val firstTokenAtMs: Long? = null,
    val streamingPrefixLength: Int = 0,
    val failedMessageDurationsSec: Map<String, Long> = emptyMap()
)

private data class StreamingRuntimeState(
    val isStreaming: Boolean = false,
    val streamingMessageId: String? = null,
    val streamingText: String = "",
    val streamingReasoning: String = "",
    val fallbackNotice: String? = null,
    val fallbackNotices: List<String> = emptyList(),
    val liveUsage: TokenUsage? = null,
    val pendingAttachments: List<ChatImageAttachment> = emptyList(),
    val attachmentWarning: String? = null,
    val activeContextNotice: String? = null,
    val isSummarizing: Boolean = false,
    val snackbarEvent: String? = null,
    val streamingStartedAtMs: Long? = null,
    val firstTokenAtMs: Long? = null,
    val streamingPrefixLength: Int = 0,
    val agentStartedAtMs: Long? = null,
    val agentFirstTokenAtMs: Long? = null,
    val pendingAgentFailureTiming: Pair<Long, Long>? = null,
    val failedMessageDurationsSec: Map<String, Long> = emptyMap()
)

class SessionDetailViewModel(
    private val sessionId: String,
    private val repository: AtonRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val adapterRegistry: ProviderAdapterRegistry = ProviderAdapterRegistry()
) : ViewModel() {

    private val runtimeState = MutableStateFlow(StreamingRuntimeState())
    private val projectCommands = MutableStateFlow<List<CustomCommandEntity>>(emptyList())
    private val projectFiles = MutableStateFlow<List<String>>(emptyList())
    private var activeStreamJob: Job? = null

    private val sessionBundle = combine(
        repository.observeSession(sessionId),
        repository.observeMessages(sessionId),
        repository.observeToolExecutions(sessionId),
        repository.observeAgentTasks(sessionId),
        repository.observeFileChanges(sessionId)
    ) { session, messages, tools, tasks, changes ->
        SessionBundle(session, messages, tools, tasks, changes)
    }

    private val catalogConfigBundle = combine(
        repository.providers,
        repository.allApiKeys,
        repository.allModels,
        repository.customCommands,
        repository.permissionRules
    ) { providers, keys, models, commands, rules ->
        CatalogBundle(providers, keys, models, commands.filter { it.isEnabled }, rules)
    }

    private val configBundle = combine(
        catalogConfigBundle,
        preferencesRepository.preferencesFlow
    ) { catalog, prefs ->
        ConfigBundle(
            providers = catalog.providers,
            keys = catalog.keys,
            models = catalog.models,
            commands = catalog.commands,
            permissionRules = catalog.permissionRules,
            contextStrategy = prefs.contextStrategy,
            contextLimit = prefs.contextCompactionLimit,
            maxOutputTokens = prefs.maxOutputTokens,
            temperature = prefs.temperature,
            permissionMode = prefs.permissionMode,
            backgroundWorkEnabled = prefs.backgroundWorkEnabled,
            backgroundNotificationsEnabled = prefs.backgroundNotificationsEnabled
        )
    }

    private val projectExtrasBundle = combine(projectCommands, projectFiles) { cmds, files ->
        cmds to files
    }

    private val agentRuntimeBundle = combine(
        repository.agentRunManager.agentStates,
        repository.agentRunManager.streamingPreviewBySession
    ) { states, previews ->
        (states[sessionId] ?: AgentState()) to previews[sessionId]
    }

    init {
        viewModelScope.launch {
            combine(
                repository.observeSession(sessionId).map { it?.projectId }.distinctUntilChanged(),
                repository.observeFileChanges(sessionId).map { it.size }.distinctUntilChanged()
            ) { projectId, _ -> projectId }
                .collect { projectId ->
                    repository.markSessionProjectOpened(projectId)
                    if (projectId.isNullOrBlank()) {
                        projectCommands.value = emptyList()
                        projectFiles.value = emptyList()
                    } else {
                        projectCommands.value = repository.loadProjectConfig(projectId).commands
                        projectFiles.value = repository.listProjectRelativePaths(projectId)
                    }
                }
        }
        viewModelScope.launch {
            var wasAgentRunning = false
            combine(agentRuntimeBundle, repository.observeMessages(sessionId)) { agentPair, messages ->
                Triple(agentPair.first, agentPair.second, messages)
            }.collect { (agentState, preview, messages) ->
                val now = System.currentTimeMillis()
                val prev = runtimeState.value
                var updated = prev

                if (agentState.isRunning && !wasAgentRunning) {
                    updated = updated.copy(
                        agentStartedAtMs = updated.agentStartedAtMs ?: now,
                        agentFirstTokenAtMs = if (!preview?.second.isNullOrEmpty()) now else null,
                        pendingAgentFailureTiming = null
                    )
                } else if (agentState.isRunning) {
                    val previewText = preview?.second.orEmpty()
                    if (previewText.isNotEmpty() && updated.agentFirstTokenAtMs == null) {
                        updated = updated.copy(agentFirstTokenAtMs = now)
                    } else if (previewText.isEmpty() && updated.agentFirstTokenAtMs != null) {
                        updated = updated.copy(agentFirstTokenAtMs = null)
                    }
                } else if (!agentState.isRunning && wasAgentRunning) {
                    val startedAt = updated.agentStartedAtMs
                    val failureTiming = if (agentState.phase == com.atoncode.app.core.agent.AgentPhase.FAILED && startedAt != null) {
                        startedAt to now
                    } else null
                    updated = updated.copy(
                        agentStartedAtMs = null,
                        agentFirstTokenAtMs = null,
                        pendingAgentFailureTiming = failureTiming
                    )
                }
                wasAgentRunning = agentState.isRunning

                val pendingFailure = updated.pendingAgentFailureTiming
                if (pendingFailure != null) {
                    val (startMs, endMs) = pendingFailure
                    val errMsg = messages.lastOrNull { it.isError && it.createdAt >= startMs - 2000L }
                    if (errMsg != null) {
                        val elapsedSec = ((endMs - startMs).coerceAtLeast(0L)) / 1000L
                        updated = updated.copy(
                            failedMessageDurationsSec = updated.failedMessageDurationsSec + (errMsg.id to elapsedSec),
                            pendingAgentFailureTiming = null
                        )
                    }
                }

                if (updated != prev) {
                    runtimeState.value = updated
                }
            }
        }
    }

    val uiState: StateFlow<SessionDetailUiState> = combine(
        sessionBundle,
        configBundle,
        runtimeState,
        agentRuntimeBundle,
        projectExtrasBundle
    ) { sess, cfg, stream, agentPair, projExtras ->
        val projCommands = projExtras.first
        val projFiles = projExtras.second
        val session = sess.session
        val agentState = agentPair.first
        val agentStreamPreview = agentPair.second

        val activeProvider = cfg.providers.firstOrNull { it.id == session?.providerId }
        val resolvedModelId = session?.modelId?.ifBlank {
            activeProvider?.customModelId?.ifBlank { activeProvider.defaultModelId }.orEmpty()
        }.orEmpty()
        val modelEntity = cfg.models.firstOrNull {
            it.providerId == activeProvider?.id && it.modelId == resolvedModelId
        }
        val adapterCaps = activeProvider?.let { adapterRegistry.adapterFor(it)?.capabilities(it) }
        val imageSupport = ChatImageAttachmentHelper.assessImageSupport(
            provider = activeProvider,
            model = modelEntity,
            modelId = resolvedModelId,
            adapterCapabilities = adapterCaps
        )

        val effectiveStreaming = stream.isStreaming || agentState.isRunning
        val effectiveStreamingMsgId = stream.streamingMessageId ?: agentStreamPreview?.first
        val effectiveStreamingText = if (stream.isStreaming) stream.streamingText else agentStreamPreview?.second.orEmpty()
        val effectiveStartedAtMs = if (stream.isStreaming) stream.streamingStartedAtMs else stream.agentStartedAtMs
        val effectiveFirstTokenAtMs = if (stream.isStreaming) stream.firstTokenAtMs else stream.agentFirstTokenAtMs
        val mergedCommands = (cfg.commands + projCommands).distinctBy { it.name.lowercase() }

        SessionDetailUiState(
            session = session,
            messages = sess.messages,
            toolExecutions = sess.toolExecutions,
            agentTasks = sess.agentTasks,
            fileChanges = sess.fileChanges,
            agentState = agentState,
            permissionMode = cfg.permissionMode,
            providers = cfg.providers,
            apiKeys = cfg.keys,
            models = cfg.models,
            commands = mergedCommands,
            projectFiles = projFiles,
            permissionRules = cfg.permissionRules,
            isStreaming = effectiveStreaming,
            streamingMessageId = effectiveStreamingMsgId,
            streamingText = effectiveStreamingText,
            streamingReasoning = stream.streamingReasoning,
            fallbackNotice = stream.fallbackNotice,
            fallbackNotices = stream.fallbackNotices,
            liveUsage = agentState.lastUsage ?: stream.liveUsage,
            pendingAttachments = stream.pendingAttachments,
            attachmentWarning = stream.attachmentWarning,
            imageSupport = imageSupport,
            contextStrategy = cfg.contextStrategy,
            contextLimit = cfg.contextLimit,
            maxOutputTokens = cfg.maxOutputTokens,
            temperature = cfg.temperature,
            knownContextWindow = modelEntity?.contextWindow?.takeIf { it > 0 },
            activeContextNotice = stream.activeContextNotice,
            isSummarizing = stream.isSummarizing,
            snackbarEvent = stream.snackbarEvent,
            backgroundNotificationsEnabled = cfg.backgroundNotificationsEnabled,
            backgroundWorkEnabled = cfg.backgroundWorkEnabled,
            streamingStartedAtMs = effectiveStartedAtMs,
            firstTokenAtMs = effectiveFirstTokenAtMs,
            streamingPrefixLength = if (stream.isStreaming) stream.streamingPrefixLength else 0,
            failedMessageDurationsSec = stream.failedMessageDurationsSec
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SessionDetailUiState()
    )

    private data class SessionBundle(
        val session: SessionEntity?,
        val messages: List<MessageEntity>,
        val toolExecutions: List<ToolExecutionEntity>,
        val agentTasks: List<AgentTaskEntity>,
        val fileChanges: List<FileChangeEntity>
    )

    private data class CatalogBundle(
        val providers: List<ProviderEntity>,
        val keys: List<ApiKeyMetadataEntity>,
        val models: List<ModelEntity>,
        val commands: List<CustomCommandEntity>,
        val permissionRules: List<PermissionRuleEntity>
    )

    private data class ConfigBundle(
        val providers: List<ProviderEntity>,
        val keys: List<ApiKeyMetadataEntity>,
        val models: List<ModelEntity>,
        val commands: List<CustomCommandEntity>,
        val permissionRules: List<PermissionRuleEntity>,
        val contextStrategy: ContextStrategy,
        val contextLimit: Int,
        val maxOutputTokens: Int,
        val temperature: Float,
        val permissionMode: PermissionMode,
        val backgroundWorkEnabled: Boolean,
        val backgroundNotificationsEnabled: Boolean
    )

    fun sendPrompt(promptText: String) {
        val trimmed = promptText.trim()
        val attachments = runtimeState.value.pendingAttachments
        val currentlyBusy = runtimeState.value.isStreaming || repository.agentRunManager.stateForSession(sessionId).isRunning
        if ((trimmed.isEmpty() && attachments.isEmpty()) || currentlyBusy) return

        val currentImageSupport = uiState.value.imageSupport
        if (attachments.isNotEmpty() && !currentImageSupport.isSupported) {
            runtimeState.value = runtimeState.value.copy(attachmentWarning = currentImageSupport.reason)
            return
        }

        val effectiveRawPrompt = trimmed.ifBlank { "Analyze the attached image." }
        val activeSession = uiState.value.session
        val modeLabel = runCatching {
            AgentMode.valueOf(activeSession?.agentMode ?: AgentMode.BUILD.name).label
        }.getOrDefault("Build")

        viewModelScope.launch {
            val allDbCommands = repository.customCommands.first()
            val projCmds = projectCommands.value.ifEmpty {
                activeSession?.projectId?.let { repository.loadProjectConfig(it).commands }.orEmpty()
            }
            val mergedAllCommands = (allDbCommands + projCmds).distinctBy { it.name.lowercase() }
            when (
                val dispatch = repository.customCommandExecutor.prepareDispatchFromList(
                    rawInput = effectiveRawPrompt,
                    commands = mergedAllCommands,
                    projectName = activeSession?.projectName,
                    agentModeLabel = modeLabel
                )
            ) {
                is CustomCommandDispatch.RejectedDisabled -> {
                    runtimeState.value = runtimeState.value.copy(snackbarEvent = dispatch.message)
                    return@launch
                }
                is CustomCommandDispatch.ExecuteCommand -> {
                    runtimeState.value = runtimeState.value.copy(
                        pendingAttachments = emptyList(),
                        attachmentWarning = null,
                        agentStartedAtMs = System.currentTimeMillis(),
                        agentFirstTokenAtMs = null,
                        pendingAgentFailureTiming = null
                    )
                    val prefs = preferencesRepository.preferencesFlow.first()
                    repository.agentRunManager.startAgentPrompt(
                        sessionId = sessionId,
                        prompt = dispatch.context.expandedPrompt,
                        attachments = attachments,
                        permissionMode = prefs.permissionMode,
                        maxIterations = prefs.maxAgentIterations,
                        autoFallbackEnabled = prefs.autoKeyFallback,
                        maxHistoryMessages = prefs.contextCompactionLimit,
                        contextStrategy = prefs.contextStrategy,
                        maxOutputTokens = prefs.maxOutputTokens,
                        temperature = prefs.temperature,
                        visibleUserMessage = dispatch.context.rawUserMessage,
                        resolvedCommand = dispatch.context
                    )
                }
                is CustomCommandDispatch.ExecutePlainPrompt -> {
                    runtimeState.value = runtimeState.value.copy(
                        pendingAttachments = emptyList(),
                        attachmentWarning = null,
                        snackbarEvent = dispatch.infoNotice,
                        agentStartedAtMs = System.currentTimeMillis(),
                        agentFirstTokenAtMs = null,
                        pendingAgentFailureTiming = null
                    )
                    val prefs = preferencesRepository.preferencesFlow.first()
                    repository.agentRunManager.startAgentPrompt(
                        sessionId = sessionId,
                        prompt = dispatch.promptText,
                        attachments = attachments,
                        permissionMode = prefs.permissionMode,
                        maxIterations = prefs.maxAgentIterations,
                        autoFallbackEnabled = prefs.autoKeyFallback,
                        maxHistoryMessages = prefs.contextCompactionLimit,
                        contextStrategy = prefs.contextStrategy,
                        maxOutputTokens = prefs.maxOutputTokens,
                        temperature = prefs.temperature
                    )
                }
            }
        }
    }

    fun approvePlanAndExecute(planTask: AgentTaskEntity) {
        if (uiState.value.isStreaming) return
        viewModelScope.launch {
            runtimeState.value = runtimeState.value.copy(
                agentStartedAtMs = System.currentTimeMillis(),
                agentFirstTokenAtMs = null,
                pendingAgentFailureTiming = null
            )
            val prefs = preferencesRepository.preferencesFlow.first()
            repository.agentRunManager.approvePlanAndExecuteBuild(
                sessionId = sessionId,
                planTask = planTask,
                permissionMode = prefs.permissionMode,
                maxIterations = prefs.maxAgentIterations,
                autoFallbackEnabled = prefs.autoKeyFallback,
                maxHistoryMessages = prefs.contextCompactionLimit,
                contextStrategy = prefs.contextStrategy,
                maxOutputTokens = prefs.maxOutputTokens,
                temperature = prefs.temperature
            )
        }
    }

    fun resolveApproval(approvalId: String, decision: PermissionDecision) {
        repository.agentRunManager.resolveApproval(approvalId, decision)
    }

    fun answerQuestion(questionId: String, answer: String) {
        val resolved = repository.agentRunManager.answerQuestion(questionId, answer)
        if (!resolved) {
            sendPrompt(answer)
        }
    }

    fun undoLastFileChange() {
        if (uiState.value.isStreaming) return
        viewModelScope.launch {
            when (val res = repository.agentRunManager.undoLastChange(sessionId)) {
                is UndoResult.Success -> postFeedback(res.message)
                is UndoResult.Conflict -> postFeedback("Undo conflict: ${res.reason}")
                is UndoResult.Failure -> postFeedback("Undo failed: ${res.reason}")
            }
        }
    }

    fun undoFileChange(changeId: String) {
        if (uiState.value.isStreaming) return
        viewModelScope.launch {
            when (val res = repository.agentRunManager.undoSpecificChange(sessionId, changeId)) {
                is UndoResult.Success -> postFeedback(res.message)
                is UndoResult.Conflict -> postFeedback("Undo conflict: ${res.reason}")
                is UndoResult.Failure -> postFeedback("Undo failed: ${res.reason}")
            }
        }
    }

    fun rollbackTask(taskId: String) {
        if (uiState.value.isStreaming) return
        viewModelScope.launch {
            repository.agentRunManager.rollbackTask(sessionId, taskId).fold(
                onSuccess = { report ->
                    val summary = when {
                        report.totalAttempted == 0 -> "No active file changes to roll back for this task."
                        report.isFullyReverted -> "Rolled back all ${report.succeededCount} file change(s)."
                        else -> "Rollback finished: ${report.succeededCount} reverted, ${report.conflictCount} conflicts, ${report.failedCount} failed."
                    }
                    postFeedback(summary)
                },
                onFailure = { err ->
                    postFeedback(err.message ?: "Rollback failed.")
                }
            )
        }
    }

    fun restoreCheckpoint(
        changeIdsDescending: List<String>,
        clearSessionAfterTimestamp: Long? = null
    ) {
        if (uiState.value.isStreaming || changeIdsDescending.isEmpty()) return
        viewModelScope.launch {
            repository.restoreCheckpoint(
                sessionId = sessionId,
                changeIdsDescending = changeIdsDescending,
                clearSessionAfterTimestamp = clearSessionAfterTimestamp
            ).fold(
                onSuccess = { report ->
                    val summary = when {
                        report.isFullyReverted && clearSessionAfterTimestamp != null ->
                            "Restored ${report.succeededCount} file(s) and rewound task."
                        report.isFullyReverted ->
                            "Restored ${report.succeededCount} file(s) to checkpoint."
                        else ->
                            "Restore finished: ${report.succeededCount} reverted, ${report.conflictCount} conflict(s), ${report.failedCount} failed."
                    }
                    postFeedback(summary)
                },
                onFailure = { err ->
                    postFeedback(err.message ?: "Checkpoint restore failed.")
                }
            )
        }
    }

    fun toggleAutoApprove(option: AutoApproveOption, enabled: Boolean) {
        viewModelScope.launch {
            option.categories.forEach { category ->
                if (enabled) {
                    repository.agentRunManager.permissionManager.persistRuleDecision(
                        category = category,
                        scope = "GLOBAL",
                        decision = PermissionDecision.ALWAYS_ALLOW
                    )
                } else {
                    repository.deletePermissionRule("global_${category.name.lowercase()}")
                }
            }
            postFeedback("${option.label} auto-approve ${if (enabled) "enabled" else "disabled"}")
        }
    }

    fun startNewTaskSession(onCreated: (String) -> Unit) {
        val current = uiState.value.session ?: return
        viewModelScope.launch {
            val project = current.projectId?.let { repository.getProject(it) }
            val mode = runCatching { AgentMode.valueOf(current.agentMode) }.getOrDefault(AgentMode.BUILD)
            val created = repository.createSession(
                title = current.projectName?.let { "$it · New task" } ?: "New task",
                project = project,
                providerId = current.providerId,
                modelId = current.modelId,
                agentMode = mode,
                preferredApiKeyId = current.preferredApiKeyId
            )
            onCreated(created.id)
        }
    }

    fun regenerateLastResponse() {
        if (uiState.value.isStreaming) return
        launchStream { prefs ->
            repository.regenerateLastResponse(
                sessionId = sessionId,
                autoFallbackEnabled = prefs.autoFallback,
                maxHistoryMessages = prefs.contextLimit,
                contextStrategy = prefs.contextStrategy,
                maxOutputTokens = prefs.maxOutputTokens,
                temperature = prefs.temperature
            )
        }
    }

    fun retryMessage(failedMessageId: String) {
        if (uiState.value.isStreaming) return
        launchStream { prefs ->
            repository.retryFailedMessage(
                sessionId = sessionId,
                failedMessageId = failedMessageId,
                autoFallbackEnabled = prefs.autoFallback,
                maxHistoryMessages = prefs.contextLimit,
                contextStrategy = prefs.contextStrategy,
                maxOutputTokens = prefs.maxOutputTokens,
                temperature = prefs.temperature
            )
        }
    }

    fun continueMessage(messageId: String) {
        if (uiState.value.isStreaming) return
        val target = uiState.value.messages.firstOrNull { it.id == messageId } ?: return
        val existingLength = target.content.length
        launchStream(initialPrefixLength = existingLength) { prefs ->
            repository.continueAssistantMessage(
                sessionId = sessionId,
                messageId = messageId,
                autoFallbackEnabled = prefs.autoFallback,
                maxHistoryMessages = prefs.contextLimit,
                contextStrategy = prefs.contextStrategy,
                maxOutputTokens = prefs.maxOutputTokens,
                temperature = prefs.temperature
            )
        }
    }

    fun deleteMessage(messageId: String) {
        if (uiState.value.isStreaming) return
        viewModelScope.launch {
            repository.deleteMessage(sessionId, messageId)
            runtimeState.value = runtimeState.value.copy(snackbarEvent = "Message deleted")
        }
    }

    fun renameSession(newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            repository.renameSession(sessionId, clean)
            runtimeState.value = runtimeState.value.copy(snackbarEvent = "Session renamed")
        }
    }

    fun deleteSession(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
            onDeleted()
        }
    }

    fun copyFromProject(sourceFolder: String, whatToCopy: String) {
        val cleanSource = sourceFolder.trim()
        if (cleanSource.isBlank()) return
        val scopeText = whatToCopy.trim().ifBlank { "everything" }
        viewModelScope.launch {
            repository.addSessionCopyContextNote(sessionId, cleanSource, scopeText)
            val prompt = "Copy from another project: $cleanSource\nWhat to copy: $scopeText\nThe agent studies this project (read-only), then rebuilds the features, UI and logic inside the current project, following the current project's structure, naming, theme and dependencies."
            sendPrompt(prompt)
        }
    }

    private data class StreamPrefs(
        val autoFallback: Boolean,
        val contextLimit: Int,
        val contextStrategy: ContextStrategy,
        val maxOutputTokens: Int,
        val temperature: Float
    )

    private fun launchStream(
        initialPrefixLength: Int = 0,
        flowFactory: (StreamPrefs) -> Flow<SessionStreamUpdate>
    ) {
        activeStreamJob?.cancel()
        activeStreamJob = viewModelScope.launch {
            val prefs = preferencesRepository.preferencesFlow.first()
            val startedAtMs = System.currentTimeMillis()
            runtimeState.value = runtimeState.value.copy(
                isStreaming = true,
                streamingMessageId = null,
                streamingText = "",
                streamingReasoning = "",
                fallbackNotice = null,
                fallbackNotices = emptyList(),
                liveUsage = null,
                streamingStartedAtMs = startedAtMs,
                firstTokenAtMs = null,
                streamingPrefixLength = initialPrefixLength
            )
            try {
                flowFactory(
                    StreamPrefs(
                        autoFallback = prefs.autoKeyFallback,
                        contextLimit = prefs.contextCompactionLimit,
                        contextStrategy = prefs.contextStrategy,
                        maxOutputTokens = prefs.maxOutputTokens,
                        temperature = prefs.temperature
                    )
                ).collect { update ->
                    when (update) {
                        is SessionStreamUpdate.FallbackNotice -> {
                            runtimeState.value = runtimeState.value.copy(
                                fallbackNotice = update.message,
                                fallbackNotices = (runtimeState.value.fallbackNotices + update.message).distinct()
                            )
                        }
                        is SessionStreamUpdate.ContextPrepared -> {
                            val note = if (update.omittedCount > 0) {
                                "Context: ${update.includedCount} recent messages sent (${update.omittedCount} older preserved in history)"
                            } else {
                                null
                            }
                            runtimeState.value = runtimeState.value.copy(activeContextNotice = note)
                        }
                        is SessionStreamUpdate.StreamingText -> {
                            val currentFirstToken = runtimeState.value.firstTokenAtMs
                            val nextFirstToken = if (currentFirstToken == null && update.partialText.length > initialPrefixLength) {
                                System.currentTimeMillis()
                            } else {
                                currentFirstToken
                            }
                            runtimeState.value = runtimeState.value.copy(
                                streamingMessageId = update.assistantMessageId.ifBlank { runtimeState.value.streamingMessageId },
                                streamingText = update.partialText,
                                streamingReasoning = update.reasoningText,
                                firstTokenAtMs = nextFirstToken
                            )
                        }
                        is SessionStreamUpdate.UsageReported -> {
                            runtimeState.value = runtimeState.value.copy(liveUsage = update.usage)
                        }
                        is SessionStreamUpdate.Finished -> {
                            val updatedDurations = if (update.message.isError) {
                                val elapsedSec = ((System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)) / 1000L
                                runtimeState.value.failedMessageDurationsSec + (update.message.id to elapsedSec)
                            } else {
                                runtimeState.value.failedMessageDurationsSec
                            }
                            runtimeState.value = runtimeState.value.copy(
                                isStreaming = false,
                                streamingMessageId = null,
                                streamingText = "",
                                streamingReasoning = "",
                                liveUsage = update.usage ?: runtimeState.value.liveUsage,
                                streamingStartedAtMs = null,
                                firstTokenAtMs = null,
                                streamingPrefixLength = 0,
                                failedMessageDurationsSec = updatedDurations
                            )
                        }
                        is SessionStreamUpdate.Failed -> {
                            runtimeState.value = runtimeState.value.copy(
                                isStreaming = false,
                                streamingMessageId = null,
                                streamingText = "",
                                streamingReasoning = "",
                                streamingStartedAtMs = null,
                                firstTokenAtMs = null,
                                streamingPrefixLength = 0
                            )
                        }
                    }
                }
            } finally {
                runtimeState.value = runtimeState.value.copy(
                    isStreaming = false,
                    streamingMessageId = null,
                    streamingText = "",
                    streamingReasoning = "",
                    streamingStartedAtMs = null,
                    firstTokenAtMs = null,
                    streamingPrefixLength = 0
                )
            }
        }
    }

    fun stopStreaming() {
        activeStreamJob?.cancel()
        activeStreamJob = null
        repository.agentRunManager.stopAgent(sessionId)
        runtimeState.value = runtimeState.value.copy(
            isStreaming = false,
            streamingMessageId = null,
            streamingText = "",
            streamingReasoning = "",
            streamingStartedAtMs = null,
            firstTokenAtMs = null,
            streamingPrefixLength = 0,
            agentStartedAtMs = null,
            agentFirstTokenAtMs = null,
            pendingAgentFailureTiming = null
        )
    }

    fun attachImageFromUri(context: Context, uri: Uri) {
        val currentAttachments = runtimeState.value.pendingAttachments
        if (currentAttachments.size >= ChatImageAttachmentHelper.MAX_IMAGES_PER_MESSAGE) {
            runtimeState.value = runtimeState.value.copy(
                attachmentWarning = "Up to ${ChatImageAttachmentHelper.MAX_IMAGES_PER_MESSAGE} images can be attached per message."
            )
            return
        }
        viewModelScope.launch {
            ChatImageAttachmentHelper.loadFromUri(context, uri).fold(
                onSuccess = { att ->
                    val support = uiState.value.imageSupport
                    val warning = if (!support.isSupported) support.reason else null
                    runtimeState.value = runtimeState.value.copy(
                        pendingAttachments = runtimeState.value.pendingAttachments + att,
                        attachmentWarning = warning
                    )
                },
                onFailure = { err ->
                    runtimeState.value = runtimeState.value.copy(
                        attachmentWarning = err.message ?: "Unable to attach image."
                    )
                }
            )
        }
    }

    fun removeAttachment(attachmentId: String) {
        runtimeState.value = runtimeState.value.copy(
            pendingAttachments = runtimeState.value.pendingAttachments.filterNot { it.id == attachmentId }
        )
    }

    fun showUnsupportedImageNotice() {
        runtimeState.value = runtimeState.value.copy(attachmentWarning = uiState.value.imageSupport.reason)
    }

    fun dismissAttachmentWarning() {
        runtimeState.value = runtimeState.value.copy(attachmentWarning = null)
    }

    fun dismissFallbackNotice() {
        runtimeState.value = runtimeState.value.copy(fallbackNotice = null)
    }

    fun postFeedback(message: String) {
        runtimeState.value = runtimeState.value.copy(snackbarEvent = message)
    }

    fun consumeSnackbar() {
        runtimeState.value = runtimeState.value.copy(snackbarEvent = null)
    }

    fun setAgentMode(mode: AgentMode) {
        viewModelScope.launch {
            repository.updateSessionAgentMode(sessionId, mode)
        }
    }

    fun setPermissionMode(mode: PermissionMode) {
        viewModelScope.launch {
            preferencesRepository.setPermissionMode(mode)
            postFeedback("Permission mode: ${mode.label}")
        }
    }

    fun setProviderAndModel(providerId: String, modelId: String, preferredApiKeyId: String? = null) {
        viewModelScope.launch {
            repository.updateSessionProviderModel(sessionId, providerId, modelId, preferredApiKeyId)
            preferencesRepository.setDefaultProviderAndModel(providerId, modelId)
            runtimeState.value = runtimeState.value.copy(
                attachmentWarning = null,
                snackbarEvent = "Switched to $providerId ($modelId)"
            )
        }
    }

    fun setContextStrategy(strategy: ContextStrategy) {
        viewModelScope.launch {
            preferencesRepository.setContextStrategy(strategy)
        }
    }

    fun setContextLimit(limit: Int) {
        viewModelScope.launch {
            preferencesRepository.setContextCompactionLimit(limit)
        }
    }

    fun setMaxOutputTokens(tokens: Int) {
        viewModelScope.launch {
            preferencesRepository.setMaxOutputTokens(tokens)
        }
    }

    fun setTemperature(temperature: Float) {
        viewModelScope.launch {
            preferencesRepository.setTemperature(temperature)
        }
    }

    fun summarizeOlderContext() {
        if (runtimeState.value.isSummarizing || uiState.value.isStreaming) return
        viewModelScope.launch {
            runtimeState.value = runtimeState.value.copy(isSummarizing = true)
            val prefs = preferencesRepository.preferencesFlow.first()
            repository.summarizeOlderContext(
                sessionId = sessionId,
                maxOutputTokens = prefs.maxOutputTokens,
                temperature = prefs.temperature
            ).fold(
                onSuccess = {
                    runtimeState.value = runtimeState.value.copy(
                        isSummarizing = false,
                        snackbarEvent = "Added AI context summary while preserving history."
                    )
                },
                onFailure = { err ->
                    runtimeState.value = runtimeState.value.copy(
                        isSummarizing = false,
                        snackbarEvent = err.message ?: "Unable to summarize context."
                    )
                }
            )
        }
    }

    class Factory(
        private val sessionId: String,
        private val repository: AtonRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SessionDetailViewModel(sessionId, repository, preferencesRepository) as T
        }
    }
}
