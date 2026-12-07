package com.atoncode.app.feature.chat

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.agent.AgentState
import com.atoncode.app.core.ai.ChatImageAttachment
import com.atoncode.app.core.ai.ChatImageAttachmentHelper
import com.atoncode.app.core.ai.ImageSupportAssessment
import com.atoncode.app.core.ai.ProviderAdapterRegistry
import com.atoncode.app.core.ai.TokenUsage
import com.atoncode.app.core.commands.CustomCommandDispatch
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.terminal.TerminalApprovalDecision
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.data.repository.SessionStreamUpdate
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ReasoningEffort
import com.atoncode.app.domain.model.ToolCallingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

data class SessionDetailUiState(
    val session: SessionEntity? = null,
    val messages: List<MessageEntity> = emptyList(),
    val toolExecutions: List<ToolExecutionEntity> = emptyList(),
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
    val streamingThinkingSeconds: Int = 0,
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
    val failedMessageDurationsSec: Map<String, Long> = emptyMap(),
    val appLanguage: String = "system",
    val activeToolCallingMode: ToolCallingMode = ToolCallingMode.AUTO,
    val sessionLoadError: String? = null
)

private data class StreamingRuntimeState(
    val isStreaming: Boolean = false,
    val streamingMessageId: String? = null,
    val streamingText: String = "",
    val streamingReasoning: String = "",
    val streamingThinkingSeconds: Int = 0,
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

private data class AgentRuntimeBundle(
    val state: AgentState = AgentState(),
    val streamingPreview: Pair<String, String>? = null,
    val reasoningPreview: com.atoncode.app.core.agent.AgentRunManager.StreamingReasoningPreview? = null,
    val activeMessageId: String? = null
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
    private val _searchQuery = MutableStateFlow("")
    private val _isRefreshingModels = MutableStateFlow(false)
    private val reloadTrigger = MutableStateFlow(0)
    private var activeStreamJob: Job? = null
    private var modelRefreshJob: Job? = null

    private sealed interface SessionLoadResult {
        data class Loaded(val bundle: SessionBundle) : SessionLoadResult
        data class Failed(val message: String) : SessionLoadResult
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val sessionLoadResult: Flow<SessionLoadResult> = reloadTrigger.flatMapLatest {
        combine(
            repository.observeSession(sessionId),
            repository.observeMessages(sessionId),
            repository.observeToolExecutions(sessionId)
        ) { session, messages, tools ->
            SessionLoadResult.Loaded(SessionBundle(session, messages, tools)) as SessionLoadResult
        }.catch { t ->
            if (t is CancellationException) throw t
            emit(SessionLoadResult.Failed("Could not load this session"))
        }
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
            backgroundNotificationsEnabled = prefs.backgroundNotificationsEnabled,
            appLanguage = prefs.appLanguage,
            toolCallingModeByModel = prefs.toolCallingModeByModel
        )
    }.catch { t ->
        if (t is CancellationException) throw t
        emit(
            ConfigBundle(
                providers = emptyList(),
                keys = emptyList(),
                models = emptyList(),
                commands = emptyList(),
                permissionRules = emptyList(),
                contextStrategy = ContextStrategy.SLIDING_WINDOW,
                contextLimit = 12,
                maxOutputTokens = 1024,
                temperature = 0.2f,
                permissionMode = PermissionMode.ASK_EVERY_TIME,
                backgroundWorkEnabled = true,
                backgroundNotificationsEnabled = true,
                appLanguage = "system",
                toolCallingModeByModel = emptyMap()
            )
        )
    }

    private val projectExtrasBundle = combine(
        projectCommands,
        projectFiles
    ) { cmds, files ->
        ProjectAndChatBundle(cmds, files)
    }.catch { t ->
        if (t is CancellationException) throw t
        emit(
            ProjectAndChatBundle(
                commands = emptyList(),
                files = emptyList()
            )
        )
    }

    private val agentRuntimeBundle: Flow<AgentRuntimeBundle> = combine(
        repository.agentRunManager.agentStates,
        repository.agentRunManager.streamingPreviewBySession,
        repository.agentRunManager.streamingReasoningBySession,
        repository.agentRunManager.activeStreamingMessageIdBySession
    ) { states, previews, reasonings, activeIds ->
        AgentRuntimeBundle(
            state = states[sessionId] ?: AgentState(),
            streamingPreview = previews[sessionId],
            reasoningPreview = reasonings[sessionId],
            activeMessageId = activeIds[sessionId]
        )
    }.catch { t ->
        if (t is CancellationException) throw t
        emit(AgentRuntimeBundle())
    }

    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()
    val isRefreshingModels: StateFlow<Boolean> = _isRefreshingModels.asStateFlow()
    val pendingComposerDrafts: StateFlow<Map<String, String>> = repository.pendingComposerDrafts

    fun consumePendingComposerDraft(): String? = repository.consumeComposerDraft(sessionId)

    val enabledProviders: StateFlow<List<ProviderEntity>> = combine(
        repository.providers,
        repository.allApiKeys
    ) { providers, keys ->
        ModelSelectionHelper.filterEnabledProviders(providers, keys)
    }.catch { t ->
        if (t is CancellationException) throw t
        emit(emptyList())
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val allModels: StateFlow<List<ModelEntry>> = combine(
        enabledProviders,
        repository.allModels
    ) { enabled, models ->
        ModelSelectionHelper.buildCombinedModels(enabled, models)
    }.catch { t ->
        if (t is CancellationException) throw t
        emit(emptyList())
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val selectedProviderId: StateFlow<String> = repository.observeSession(sessionId)
        .map { it?.providerId.orEmpty() }
        .catch { t ->
            if (t is CancellationException) throw t
            emit("")
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val selectedModelId: StateFlow<String> = repository.observeSession(sessionId)
        .map { it?.modelId.orEmpty() }
        .catch { t ->
            if (t is CancellationException) throw t
            emit("")
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    init {
        viewModelScope.launch {
            combine(
                repository.observeSession(sessionId).map { it?.projectId }.distinctUntilChanged(),
                repository.observeToolExecutions(sessionId).map { it.size }.distinctUntilChanged()
            ) { projectId, _ -> projectId }
                .catch { t -> if (t is CancellationException) throw t }
                .collect { projectId ->
                    try {
                        withContext(Dispatchers.IO) {
                            repository.markSessionProjectOpened(projectId)
                            if (projectId.isNullOrBlank()) {
                                projectCommands.value = emptyList()
                                projectFiles.value = emptyList()
                            } else {
                                projectCommands.value = repository.loadProjectConfig(projectId).commands
                                projectFiles.value = repository.listProjectRelativePaths(projectId)
                            }
                        }
                    } catch (t: Throwable) {
                        if (t is CancellationException) throw t
                    }
                }
        }
        viewModelScope.launch {
            var wasAgentRunning = false
            combine(agentRuntimeBundle, repository.observeMessages(sessionId)) { agentBundle, messages ->
                Triple(agentBundle.state, agentBundle.streamingPreview, messages)
            }.catch { t ->
                if (t is CancellationException) throw t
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
        sessionLoadResult,
        configBundle,
        runtimeState,
        agentRuntimeBundle,
        projectExtrasBundle
    ) { loadRes, cfg, stream, agentPair, projExtras ->
        when (loadRes) {
            is SessionLoadResult.Failed -> SessionDetailUiState(
                sessionLoadError = loadRes.message
            )
            is SessionLoadResult.Loaded -> {
                val sess = loadRes.bundle
                val projCommands = projExtras.commands
                val projFiles = projExtras.files
                val session = sess.session
                val agentState = agentPair.state
                val agentStreamPreview = agentPair.streamingPreview
                val agentReasoningPreview = agentPair.reasoningPreview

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
                val effectiveStreamingMsgId = stream.streamingMessageId
                    ?: agentPair.activeMessageId
                    ?: agentStreamPreview?.first
                    ?: agentReasoningPreview?.assistantMessageId
                val effectiveStreamingText = if (stream.isStreaming) stream.streamingText else agentStreamPreview?.second.orEmpty()
                val effectiveStreamingReasoning = if (stream.isStreaming) {
                    stream.streamingReasoning
                } else {
                    agentReasoningPreview?.text.orEmpty()
                }
                val effectiveThinkingSeconds = if (stream.isStreaming) {
                    stream.streamingThinkingSeconds
                } else {
                    agentReasoningPreview?.elapsedSeconds ?: 0
                }
                val effectiveStartedAtMs = if (stream.isStreaming) stream.streamingStartedAtMs else stream.agentStartedAtMs
                val effectiveFirstTokenAtMs = if (stream.isStreaming) stream.firstTokenAtMs else stream.agentFirstTokenAtMs
                val mergedCommands = (cfg.commands + projCommands).distinctBy { it.name.lowercase() }
                val toolCallingKey = UserPreferencesRepository.toolCallingModeKey(
                    activeProvider?.id ?: session?.providerId.orEmpty(),
                    resolvedModelId
                )
                val activeToolCallingMode = cfg.toolCallingModeByModel[toolCallingKey] ?: ToolCallingMode.AUTO

                SessionDetailUiState(
                    session = session,
                    messages = sess.messages,
                    toolExecutions = sess.toolExecutions,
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
                    streamingReasoning = effectiveStreamingReasoning,
                    streamingThinkingSeconds = effectiveThinkingSeconds,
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
                    failedMessageDurationsSec = stream.failedMessageDurationsSec,
                    appLanguage = cfg.appLanguage,
                    activeToolCallingMode = activeToolCallingMode,
                    sessionLoadError = null
                )
            }
        }
    }.catch { t ->
        if (t is CancellationException) throw t
        emit(SessionDetailUiState(sessionLoadError = "Could not load this session"))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SessionDetailUiState()
    )

    fun retryLoadSession() {
        reloadTrigger.value++
    }

    private data class ProjectAndChatBundle(
        val commands: List<CustomCommandEntity>,
        val files: List<String>
    )

    private data class SessionBundle(
        val session: SessionEntity?,
        val messages: List<MessageEntity>,
        val toolExecutions: List<ToolExecutionEntity>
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
        val backgroundNotificationsEnabled: Boolean,
        val appLanguage: String,
        val toolCallingModeByModel: Map<String, ToolCallingMode> = emptyMap()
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
                        autoFallbackEnabled = prefs.autoKeyFallback,
                        maxHistoryMessages = prefs.contextCompactionLimit,
                        contextStrategy = prefs.contextStrategy,
                        maxOutputTokens = prefs.maxOutputTokens,
                        temperature = prefs.temperature,
                        reasoningEffort = prefs.reasoningEffort,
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
                        autoFallbackEnabled = prefs.autoKeyFallback,
                        maxHistoryMessages = prefs.contextCompactionLimit,
                        contextStrategy = prefs.contextStrategy,
                        maxOutputTokens = prefs.maxOutputTokens,
                        temperature = prefs.temperature,
                        reasoningEffort = prefs.reasoningEffort
                    )
                }
            }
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

    fun editUserMessageAndResend(messageId: String, newText: String) {
        val clean = newText.trim()
        if (clean.isEmpty() || uiState.value.isStreaming) return
        viewModelScope.launch {
            repository.rewindAndUpdateUserMessage(sessionId, messageId, clean).fold(
                onSuccess = {
                    runtimeState.value = runtimeState.value.copy(
                        agentStartedAtMs = System.currentTimeMillis(),
                        agentFirstTokenAtMs = null,
                        pendingAgentFailureTiming = null
                    )
                    val prefs = preferencesRepository.preferencesFlow.first()
                    repository.agentRunManager.startAgentPrompt(
                        sessionId = sessionId,
                        prompt = clean,
                        permissionMode = prefs.permissionMode,
                        autoFallbackEnabled = prefs.autoKeyFallback,
                        maxHistoryMessages = prefs.contextCompactionLimit,
                        contextStrategy = prefs.contextStrategy,
                        maxOutputTokens = prefs.maxOutputTokens,
                        temperature = prefs.temperature,
                        reasoningEffort = prefs.reasoningEffort,
                        insertUserMessage = false
                    )
                },
                onFailure = { err ->
                    postFeedback(err.message ?: "Unable to edit message.")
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
                temperature = prefs.temperature,
                reasoningEffort = prefs.reasoningEffort
            )
        }
    }

    fun retryMessage(failedMessageId: String) {
        if (uiState.value.isStreaming) return
        val currentMessages = uiState.value.messages
        val failedIdx = currentMessages.indexOfFirst { it.id == failedMessageId }
        val precedingUser = if (failedIdx > 0) {
            currentMessages.subList(0, failedIdx).lastOrNull { it.role == "user" }
        } else {
            null
        }
        if (precedingUser == null) {
            launchStream { prefs ->
                repository.retryFailedMessage(
                    sessionId = sessionId,
                    failedMessageId = failedMessageId,
                    autoFallbackEnabled = prefs.autoFallback,
                    maxHistoryMessages = prefs.contextLimit,
                    contextStrategy = prefs.contextStrategy,
                    maxOutputTokens = prefs.maxOutputTokens,
                    temperature = prefs.temperature,
                    reasoningEffort = prefs.reasoningEffort
                )
            }
            return
        }

        viewModelScope.launch {
            repository.rewindAndUpdateUserMessage(sessionId, precedingUser.id, precedingUser.content)
            runtimeState.value = runtimeState.value.copy(
                agentStartedAtMs = System.currentTimeMillis(),
                agentFirstTokenAtMs = null,
                pendingAgentFailureTiming = null
            )
            val prefs = preferencesRepository.preferencesFlow.first()
            repository.agentRunManager.startAgentPrompt(
                sessionId = sessionId,
                prompt = precedingUser.content,
                permissionMode = prefs.permissionMode,
                autoFallbackEnabled = prefs.autoKeyFallback,
                maxHistoryMessages = prefs.contextCompactionLimit,
                contextStrategy = prefs.contextStrategy,
                maxOutputTokens = prefs.maxOutputTokens,
                temperature = prefs.temperature,
                reasoningEffort = prefs.reasoningEffort,
                insertUserMessage = false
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
                temperature = prefs.temperature,
                reasoningEffort = prefs.reasoningEffort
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
            try {
                withContext(Dispatchers.IO) {
                    repository.deleteSession(sessionId)
                }
                onDeleted()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                runtimeState.value = runtimeState.value.copy(
                    snackbarEvent = t.message?.takeIf { it.isNotBlank() } ?: "Could not delete session."
                )
            }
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
        val temperature: Float,
        val reasoningEffort: ReasoningEffort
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
                streamingThinkingSeconds = 0,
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
                        temperature = prefs.temperature,
                        reasoningEffort = prefs.reasoningEffort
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
                                streamingThinkingSeconds = update.thinkingElapsedSeconds,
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
                                streamingThinkingSeconds = 0,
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
                                streamingThinkingSeconds = 0,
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
                    streamingThinkingSeconds = 0,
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
            streamingThinkingSeconds = 0,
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

    fun updateModelSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun refreshModelsForEnabledProviders() {
        modelRefreshJob?.cancel()
        modelRefreshJob = viewModelScope.launch {
            val targets = ModelSelectionHelper.filterEnabledProviders(
                providers = repository.providers.first(),
                apiKeys = repository.allApiKeys.first()
            ).filter { it.supportsModelDiscovery }
            if (targets.isEmpty()) return@launch
            _isRefreshingModels.value = true
            try {
                supervisorScope {
                    targets.map { provider ->
                        async {
                            runCatching { repository.discoverModels(provider.id) }
                        }
                    }.awaitAll()
                }
            } finally {
                _isRefreshingModels.value = false
            }
        }
    }

    fun selectProviderFromChip(providerId: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val provider = enabledProviders.value.firstOrNull { it.id == providerId }
                ?: ModelSelectionHelper.filterEnabledProviders(
                    repository.providers.first(),
                    repository.allApiKeys.first()
                ).firstOrNull { it.id == providerId }
                ?: return@launch

            val prefs = preferencesRepository.preferencesFlow.first()
            val currentModels = allModels.value.ifEmpty {
                ModelSelectionHelper.buildCombinedModels(listOf(provider), repository.allModels.first())
            }
            var targetModel = ModelSelectionHelper.resolveModelForProviderChip(
                provider = provider,
                allModels = currentModels,
                lastModelPerProvider = prefs.lastModelPerProvider
            )

            if (targetModel.isBlank() && provider.supportsModelDiscovery) {
                val discovered = runCatching { repository.discoverModels(provider.id).getOrNull() }.getOrNull().orEmpty()
                targetModel = discovered.firstOrNull()?.modelId?.trim().orEmpty()
            }

            if (targetModel.isBlank()) {
                postFeedback("No models available for ${provider.name}. Tap Manage to enter a model ID.")
                return@launch
            }

            val currentSession = uiState.value.session
            val allKeys = repository.allApiKeys.first()
            val resolvedKeyId = ModelSelectionHelper.resolveApiKeyIdForProvider(
                providerId = provider.id,
                currentSessionProviderId = currentSession?.providerId,
                currentPreferredKeyId = currentSession?.preferredApiKeyId,
                apiKeys = allKeys
            )
            applyProviderAndModel(provider.id, provider.name, targetModel, resolvedKeyId)
            onComplete()
        }
    }

    fun selectModelEntry(entry: ModelEntry, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val currentSession = uiState.value.session
            val allKeys = repository.allApiKeys.first()
            val resolvedKeyId = ModelSelectionHelper.resolveApiKeyIdForProvider(
                providerId = entry.providerId,
                currentSessionProviderId = currentSession?.providerId,
                currentPreferredKeyId = currentSession?.preferredApiKeyId,
                apiKeys = allKeys
            )
            applyProviderAndModel(entry.providerId, entry.providerName, entry.modelId, resolvedKeyId)
            onComplete()
        }
    }

    fun setProviderAndModel(providerId: String, modelId: String, preferredApiKeyId: String? = null) {
        viewModelScope.launch {
            val providerName = uiState.value.providers.firstOrNull { it.id == providerId }?.name ?: providerId
            applyProviderAndModel(providerId, providerName, modelId, preferredApiKeyId)
        }
    }

    private suspend fun applyProviderAndModel(
        providerId: String,
        providerName: String,
        modelId: String,
        preferredApiKeyId: String?
    ) {
        val cleanModel = modelId.trim()
        repository.updateSessionProviderModel(sessionId, providerId, cleanModel, preferredApiKeyId)
        preferencesRepository.setDefaultProviderAndModel(providerId, cleanModel)
        preferencesRepository.setLastModelForProvider(providerId, cleanModel)
        runtimeState.value = runtimeState.value.copy(
            attachmentWarning = null,
            snackbarEvent = "Switched to $providerName ($cleanModel)"
        )
    }

    fun setToolCallingMode(mode: ToolCallingMode) {
        val currentSession = uiState.value.session
        val providerId = currentSession?.providerId.orEmpty()
        val provider = uiState.value.providers.firstOrNull { it.id == providerId }
        val modelId = currentSession?.modelId?.ifBlank {
            provider?.customModelId?.ifBlank { provider.defaultModelId }.orEmpty()
        }.orEmpty()
        if (providerId.isBlank() || modelId.isBlank()) return
        viewModelScope.launch {
            preferencesRepository.setToolCallingMode(providerId, modelId, mode)
            postFeedback("Tool calling ($modelId): ${mode.label}")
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
                temperature = prefs.temperature,
                reasoningEffort = prefs.reasoningEffort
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

    /**
     * Re-runs a previously executed shell command inside ATON's built-in terminal.
     * Validation, risk assessment and approval gating are handled by [TerminalEngine]; a
     * non-interactive automated re-run simply rejects approval-gated commands and reports why.
     */
    fun rerunShellCommand(command: String, workingDirectory: String?) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val fallbackDir = repository.getProjectDisplayPath(uiState.value.session?.projectId)
            val targetDir = workingDirectory?.takeIf { it.isNotBlank() } ?: fallbackDir
            runtimeState.value = runtimeState.value.copy(snackbarEvent = "Re-running command…")
            val res = try {
                repository.terminalEngine.executeCommand(
                    rawCommand = trimmed,
                    projectId = uiState.value.session?.projectId,
                    workingDirectoryOverride = targetDir,
                    initiatedByAgent = false,
                    approvalRequester = { TerminalApprovalDecision.REJECT }
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                runtimeState.value = runtimeState.value.copy(
                    snackbarEvent = t.message ?: "Command could not be started."
                )
                return@launch
            }
            val summary = if (res.isSuccess) {
                "Exit ${res.exitCode ?: 0}: ${res.stdout.lineSequence().firstOrNull()?.take(80) ?: "Done"}"
            } else {
                res.errorMessage
                    ?: res.stderr.lineSequence().firstOrNull()?.take(80)
                    ?: "Exit ${res.exitCode ?: -1}"
            }
            runtimeState.value = runtimeState.value.copy(snackbarEvent = summary)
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