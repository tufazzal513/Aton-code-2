package com.atoncode.app.core.agent

import com.atoncode.app.core.ai.AiProviderAdapter
import com.atoncode.app.core.ai.ApiKeySelectionManager
import com.atoncode.app.core.ai.ChatCompletionRequest
import com.atoncode.app.core.ai.ChatContextBuilder
import com.atoncode.app.core.ai.ChatImageAttachment
import com.atoncode.app.core.ai.ChatImageAttachmentHelper
import com.atoncode.app.core.ai.ChatStreamEvent
import com.atoncode.app.core.ai.ProviderCapabilities
import com.atoncode.app.core.ai.ProviderChatMessage
import com.atoncode.app.core.ai.ProviderError
import com.atoncode.app.core.ai.ProviderErrorClassifier
import com.atoncode.app.core.ai.ProviderErrorType
import com.atoncode.app.core.ai.ProviderToolCall
import com.atoncode.app.core.ai.TokenUsage
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.data.preferences.AiResponseLanguage
import com.atoncode.app.data.preferences.FallbackModelTarget
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.ToolCallingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID
import kotlin.math.round

/**
 * Autonomous multi-step AI agent loop controller.
 * Runs until the model produces a final response with no tool calls, the user stops it,
 * or the silent 5x identical-call safety guard triggers.
 */
class AgentLoopController(
    private val store: AgentStore,
    private val toolRegistry: AgentToolRegistry,
    private val toolExecutor: AgentToolExecutor,
    private val secretRetriever: (String) -> String,
    private val adapterProvider: (ProviderEntity) -> AiProviderAdapter?,
    private val keySelectionManager: ApiKeySelectionManager = ApiKeySelectionManager()
) {

    suspend fun runTask(
        context: AgentExecutionContext,
        userPrompt: String,
        attachments: List<ChatImageAttachment> = emptyList(),
        contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
        onEvent: suspend (AgentEvent) -> Unit,
        approvalRequester: suspend (PendingApprovalRequest) -> PermissionDecision
    ): AgentRunResult {
        val session = store.getSession(context.sessionId)
            ?: return failEarly(context, "Session not found.", ProviderErrorType.BAD_REQUEST.name, onEvent)

        onEvent(AgentEvent.RunStarted(context.taskId))

        val provider = store.getProvider(session.providerId)
        if (provider == null || !provider.isEnabled) {
            val err = if (provider == null) {
                "Provider '${session.providerId}' is not configured. Select an active provider in Settings → AI Providers."
            } else {
                "Provider '${provider.name}' is disabled. Enable it in Settings → AI Providers."
            }
            return failWithMessage(context, null, null, err, ProviderErrorType.ENDPOINT_ERROR.name, 0, 0, onEvent)
        }

        val resolvedModel = session.modelId.ifBlank { provider.customModelId.ifBlank { provider.defaultModelId } }
        if (resolvedModel.isBlank()) {
            return failWithMessage(
                context, provider.id, null,
                "No model selected for ${provider.name}. Choose a model before running agent tasks.",
                ProviderErrorType.MODEL_UNAVAILABLE.name, 0, 0, onEvent
            )
        }

        val adapter = adapterProvider(provider)
            ?: return failWithMessage(
                context, provider.id, resolvedModel,
                "Protocol '${provider.protocol}' is unsupported.",
                ProviderErrorType.UNSUPPORTED_PROTOCOL.name, 0, 0, onEvent
            )

        val models = store.getModelsForProvider(provider.id)
        val modelEntity = models.firstOrNull { it.modelId == resolvedModel }
        val adapterCaps = adapter.capabilities(provider)

        if (attachments.isNotEmpty()) {
            val imgSupport = ChatImageAttachmentHelper.assessImageSupport(provider, modelEntity, resolvedModel, adapterCaps)
            if (!imgSupport.isSupported) {
                return failWithMessage(
                    context, provider.id, resolvedModel,
                    imgSupport.reason, ProviderErrorType.BAD_REQUEST.name, 0, 0, onEvent
                )
            }
        }

        val keys = store.getEnabledKeysForProvider(provider.id)
        val requiresKey = !provider.isLocal && !provider.isCustom
        if (requiresKey && keys.isEmpty()) {
            return failWithMessage(
                context, provider.id, resolvedModel,
                "No enabled API key configured for ${provider.name}. Add an API key in Settings → Providers.",
                ProviderErrorType.INVALID_API_KEY.name, 0, 0, onEvent
            )
        }

        val resolvedLanguage = if (context.aiResponseLanguage == AiResponseLanguage.AUTO) {
            runCatching { store.getAiResponseLanguage() }.getOrDefault(AiResponseLanguage.AUTO)
        } else {
            context.aiResponseLanguage
        }
        var workingContext = context.copy(aiResponseLanguage = resolvedLanguage)
        val initialStrategy = resolveToolStrategy(
            mode = workingContext.toolCallingMode,
            provider = provider,
            caps = adapterCaps,
            modelEntity = modelEntity
        )
        val nativeToolSupport = initialStrategy.native
        val useStructuredFallback = initialStrategy.useStructuredFallback
        val toolsEnabled = initialStrategy.toolsEnabled

        val effectiveRegistry = toolRegistry.withDynamicTools(workingContext.dynamicTools)
        val activeTools = activeToolsForContext(effectiveRegistry, workingContext, toolsEnabled)
        val providerToolDefs = if (nativeToolSupport) activeTools.map { it.toProviderDefinition() } else emptyList()
        val systemPrompt = AgentPromptBuilder.buildSystemPrompt(
            context = workingContext,
            tools = activeTools,
            useStructuredToolFallback = useStructuredFallback
        )

        val persistedMessages = store.getMessagesForSession(workingContext.sessionId)
        val contextBuild = ChatContextBuilder.buildContext(
            allMessages = persistedMessages,
            systemPrompt = systemPrompt,
            model = modelEntity,
            maxHistoryMessages = workingContext.maxHistoryMessages,
            strategy = contextStrategy,
            latestAttachments = attachments
        )
        if (contextBuild.exceedsKnownLimit) {
            return failWithMessage(
                workingContext, provider.id, resolvedModel,
                contextBuild.errorMessage ?: "Prompt exceeds model context window.",
                ProviderErrorType.PAYLOAD_TOO_LARGE.name, 0, 0, onEvent
            )
        }

        var activeCandidateIndex = 0
        var activeProvider = provider
        var activeModel = resolvedModel
        var activeAdapter = adapter
        var activeModelEntity = modelEntity
        var activeKeys = keys
        var activeRequiresKey = requiresKey
        var activeNativeToolSupport = nativeToolSupport
        var activeUseStructuredFallback = useStructuredFallback
        var activeProviderToolDefs = providerToolDefs
        var activeSystemPrompt = systemPrompt

        val workingMessages = contextBuild.messages.toMutableList()
        val sessionState = ToolExecutionSessionState()
        var lastCallSignature: String? = null
        var consecutiveIdenticalCount = 0
        var consecutiveMalformedCount = 0
        var totalToolCalls = 0
        var iterations = 0
        var totalUsage = TokenUsage(0, 0, 0, resolvedModel, provider.id)
        val assistantMsgId = UUID.randomUUID().toString()
        val assistantCreatedAt = System.currentTimeMillis()
        var assistantPersisted = false

        val totalReasoningAccum = StringBuilder()
        var cumulativeThinkingMs = 0L

        val attemptedKeyIds = mutableSetOf<String>()
        val fallbackNotices = mutableListOf<String>()
        val fallbackTargets: List<FallbackModelTarget> =
            if (context.autoFallbackEnabled) store.getFallbackOrder() else emptyList()
        val candidatePairs = buildList {
            add(provider to resolvedModel)
            fallbackTargets.forEach { target ->
                val m = target.modelId.trim()
                if (target.providerId.isNotBlank() && m.isNotBlank()) {
                    val p = store.getProvider(target.providerId)
                    if (p != null && p.isEnabled && none { it.first.id == p.id && it.second == m }) {
                        add(p to m)
                    }
                }
            }
        }

        suspend fun switchCandidateTo(index: Int): Boolean {
            val (candProvider, candModel) = candidatePairs[index]
            val candAdapter = adapterProvider(candProvider) ?: return false
            val candModels = store.getModelsForProvider(candProvider.id)
            val candModelEntity = candModels.firstOrNull { it.modelId == candModel }
            val candCaps = candAdapter.capabilities(candProvider)
            if (attachments.isNotEmpty()) {
                val imgSupport = ChatImageAttachmentHelper.assessImageSupport(candProvider, candModelEntity, candModel, candCaps)
                if (!imgSupport.isSupported) return false
            }
            val candKeys = store.getEnabledKeysForProvider(candProvider.id)
            val candRequiresKey = !candProvider.isLocal && !candProvider.isCustom
            if (candRequiresKey && candKeys.isEmpty()) return false

            val candStrategy = resolveToolStrategy(
                mode = workingContext.toolCallingMode,
                provider = candProvider,
                caps = candCaps,
                modelEntity = candModelEntity
            )
            val candTools = activeToolsForContext(effectiveRegistry, workingContext, candStrategy.toolsEnabled)
            val candToolDefs = if (candStrategy.native) candTools.map { it.toProviderDefinition() } else emptyList()
            val candSysPrompt = AgentPromptBuilder.buildSystemPrompt(
                context = workingContext,
                tools = candTools,
                useStructuredToolFallback = candStrategy.useStructuredFallback
            )

            activeCandidateIndex = index
            activeProvider = candProvider
            activeModel = candModel
            activeAdapter = candAdapter
            activeModelEntity = candModelEntity
            activeKeys = candKeys
            activeRequiresKey = candRequiresKey
            activeNativeToolSupport = candStrategy.native
            activeUseStructuredFallback = candStrategy.useStructuredFallback
            activeProviderToolDefs = candToolDefs
            activeSystemPrompt = candSysPrompt
            return true
        }

        var currentKey: ApiKeyMetadataEntity? = if (activeKeys.isEmpty()) null else {
            val initSel = keySelectionManager.selectInitialKey(activeKeys, session.preferredApiKeyId, attemptedKeyIds)
            if (initSel.selectedKey != null) {
                initSel.selectedKey
            } else {
                var recovered: ApiKeyMetadataEntity? = null
                if (context.autoFallbackEnabled) {
                    val cooldownRef = activeKeys.firstOrNull()
                    val rawCooldownSecret = cooldownRef?.let { secretRetriever(it.id) }
                    for (nextIdx in 1 until candidatePairs.size) {
                        if (!switchCandidateTo(nextIdx)) continue
                        val selKey = if (activeKeys.isEmpty()) {
                            if (!activeRequiresKey) null else continue
                        } else {
                            keySelectionManager.selectInitialKey(activeKeys, null, attemptedKeyIds).selectedKey ?: continue
                        }
                        val notice = keySelectionManager.formatSwitchNotice(provider.name, cooldownRef, rawCooldownSecret)
                        fallbackNotices.add(notice)
                        onEvent(AgentEvent.FallbackNotice(notice))
                        recovered = selKey
                        break
                    }
                }
                if (recovered == null && (activeCandidateIndex == 0 || activeRequiresKey)) {
                    return failWithMessage(
                        context, provider.id, resolvedModel,
                        initSel.blockedReason ?: "No usable API keys available.",
                        ProviderErrorType.RATE_LIMITED.name, 0, 0, onEvent
                    )
                }
                recovered
            }
        }

        store.upsertMessage(
            MessageEntity(
                id = assistantMsgId,
                sessionId = workingContext.sessionId,
                role = "assistant",
                content = "",
                isError = false,
                status = MessageStatus.STREAMING,
                providerId = activeProvider.id,
                modelId = activeModel,
                createdAt = assistantCreatedAt
            )
        )
        assistantPersisted = true
        onEvent(AgentEvent.TextStreaming("", assistantMsgId))

        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                iterations++
                compactWorkingMessagesIfNeeded(workingMessages, activeModelEntity)
                onEvent(
                    AgentEvent.StatusUpdated(
                        phase = AgentPhase.THINKING,
                        statusText = if (iterations == 1) "Analyzing request…" else "Thinking…",
                        iteration = iterations
                    )
                )

                // Execute single model step (with pre-output same-provider key & cross-provider fallback on limit/quota errors)
                var turnResult: SingleTurnOutcome? = null
                while (turnResult == null) {
                    currentCoroutineContext().ensureActive()
                    val rawKey = currentKey?.let { secretRetriever(it.id) }
                    if (currentKey != null && rawKey.isNullOrBlank() && activeRequiresKey) {
                        return failWithMessage(
                            context, activeProvider.id, activeModel,
                            "Encrypted secret for key '${currentKey.label}' is unavailable.",
                            ProviderErrorType.INVALID_API_KEY.name, iterations, totalToolCalls, onEvent, fallbackNotices
                        )
                    }

                    val protocol = runCatching { ApiProtocol.valueOf(activeProvider.protocol) }.getOrNull()
                    val isOpenAiCompatible = protocol == ApiProtocol.OPENAI_CHAT_COMPLETIONS || protocol == ApiProtocol.OPENAI_RESPONSES
                    val effectiveMaxTokens = if (isOpenAiCompatible) context.maxOutputTokens.takeIf { it > 0 } else null
                    val effectiveTemperature = if (isOpenAiCompatible) {
                        context.temperature?.let { round(it * 100.0) / 100.0 }
                    } else null
                    val request = ChatCompletionRequest(
                        modelId = activeModel,
                        messages = workingMessages.toList(),
                        systemPrompt = activeSystemPrompt,
                        stream = activeProvider.supportsStreaming,
                        tools = activeProviderToolDefs,
                        temperature = effectiveTemperature,
                        maxTokens = effectiveMaxTokens,
                        reasoningEffort = context.reasoningEffort
                    )

                    val accumText = StringBuilder()
                    val turnReasoning = StringBuilder()
                    var turnThinkingStartMs: Long? = null
                    var completedText = ""
                    var turnToolCalls: List<ProviderToolCall> = emptyList()
                    var turnUsage: TokenUsage? = null
                    var turnError: ProviderError? = null
                    var streamCompleted = false

                    activeAdapter.streamChat(activeProvider, rawKey, request).collect { ev ->
                        when (ev) {
                            is ChatStreamEvent.TextDelta -> {
                                accumText.append(ev.text)
                                if (!activeUseStructuredFallback) {
                                    onEvent(AgentEvent.TextStreaming(accumText.toString(), assistantMsgId))
                                }
                            }
                            is ChatStreamEvent.ReasoningDelta -> {
                                if (ev.text.isNotEmpty()) {
                                    if (turnThinkingStartMs == null) {
                                        turnThinkingStartMs = System.currentTimeMillis()
                                    }
                                    turnReasoning.append(ev.text)
                                    val combinedReasoning = if (totalReasoningAccum.isEmpty()) {
                                        turnReasoning.toString()
                                    } else {
                                        "${totalReasoningAccum}\n\n$turnReasoning"
                                    }
                                    val currentTurnElapsed = System.currentTimeMillis() - (turnThinkingStartMs ?: System.currentTimeMillis())
                                    val totalSec = ((cumulativeThinkingMs + currentTurnElapsed).coerceAtLeast(0L) / 1000L).toInt()
                                    onEvent(
                                        AgentEvent.ReasoningStreaming(
                                            partialReasoning = combinedReasoning,
                                            assistantMessageId = assistantMsgId,
                                            elapsedSeconds = totalSec
                                        )
                                    )
                                }
                            }
                            is ChatStreamEvent.ToolCallDelta -> Unit
                            is ChatStreamEvent.Usage -> {
                                turnUsage = ev.usage
                                onEvent(AgentEvent.UsageReported(ev.usage))
                            }
                            is ChatStreamEvent.Completed -> {
                                streamCompleted = true
                                completedText = ev.fullText.ifBlank { accumText.toString() }
                                turnToolCalls = ev.toolCalls
                                turnUsage = ev.usage ?: turnUsage
                            }
                            is ChatStreamEvent.Error -> {
                                turnError = ev.error
                            }
                        }
                    }

                    turnThinkingStartMs?.let { startMs ->
                        cumulativeThinkingMs += (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                    }
                    if (turnReasoning.isNotBlank()) {
                        if (totalReasoningAccum.isNotEmpty()) totalReasoningAccum.append("\n\n")
                        totalReasoningAccum.append(turnReasoning.toString().trim())
                    }

                    if (streamCompleted) {
                        currentKey?.let { k -> store.upsertApiKeyMetadata(keySelectionManager.applySuccessMetadata(k)) }
                        store.upsertProvider(activeProvider.copy(connectionStatus = ConnectionStatus.CONNECTED.name, lastTestedAt = System.currentTimeMillis()))
                        turnUsage?.let { u ->
                            val combinedCost = when {
                                totalUsage.costUsd != null || u.costUsd != null ->
                                    (totalUsage.costUsd ?: 0.0) + (u.costUsd ?: 0.0)
                                else -> null
                            }
                            totalUsage = TokenUsage(
                                inputTokens = totalUsage.inputTokens + u.inputTokens,
                                outputTokens = totalUsage.outputTokens + u.outputTokens,
                                totalTokens = totalUsage.totalTokens + u.totalTokens,
                                modelId = u.modelId,
                                providerId = u.providerId,
                                costUsd = combinedCost
                            )
                            store.recordSessionTokenUsage(context.sessionId, u.inputTokens, u.outputTokens, u.totalTokens)
                        }
                        turnResult = SingleTurnOutcome(completedText, turnToolCalls, turnUsage)
                    } else {
                        val err = turnError ?: ProviderError(
                            ProviderErrorType.NETWORK_ERROR,
                            "Connection closed unexpectedly. The stream ended before the model finished (network/VPN drop, proxy limit or server restart). Text received so far was kept."
                        )
                        if (accumText.isEmpty() &&
                            workingContext.toolCallingMode == ToolCallingMode.AUTO &&
                            activeNativeToolSupport &&
                            isUnsupportedToolCallingError(err, activeProviderToolDefs.isNotEmpty())
                        ) {
                            activeNativeToolSupport = false
                            activeUseStructuredFallback = true
                            workingContext = workingContext.copy(toolCallingMode = ToolCallingMode.TEXT)
                            val fallbackTools = activeToolsForContext(effectiveRegistry, workingContext, true)
                            activeProviderToolDefs = emptyList()
                            activeSystemPrompt = AgentPromptBuilder.buildSystemPrompt(
                                context = workingContext,
                                tools = fallbackTools,
                                useStructuredToolFallback = true
                            )
                            if (workingMessages.isNotEmpty() && workingMessages[0].role == "system") {
                                workingMessages[0] = workingMessages[0].copy(content = activeSystemPrompt)
                            }
                            runCatching {
                                workingContext.onAutoSwitchToolCallingMode?.invoke(
                                    activeProvider.id,
                                    activeModel,
                                    ToolCallingMode.TEXT
                                )
                            }
                            val notice = "Switched $activeModel to text tool-calling mode."
                            fallbackNotices.add(notice)
                            onEvent(AgentEvent.FallbackNotice(notice))
                            continue
                        }
                        val failedKey = currentKey
                        if (failedKey != null) {
                            attemptedKeyIds.add(failedKey.id)
                            store.upsertApiKeyMetadata(keySelectionManager.applyFailureMetadata(failedKey, err))
                        }
                        if (accumText.isEmpty() && context.autoFallbackEnabled && err.isLimitOrQuotaError()) {
                            var switched = false
                            if (failedKey != null) {
                                val next = keySelectionManager.selectNextFallbackKey(
                                    keys = activeKeys,
                                    failedKey = failedKey,
                                    error = err,
                                    autoFallbackEnabled = context.autoFallbackEnabled,
                                    attemptedKeyIds = attemptedKeyIds,
                                    providerName = activeProvider.name,
                                    rawFailedKey = rawKey
                                )
                                if (next.selectedKey != null) {
                                    val notice = next.fallbackNotice
                                        ?: keySelectionManager.formatSwitchNotice(activeProvider.name, failedKey, rawKey)
                                    fallbackNotices.add(notice)
                                    store.upsertProviderConnection(
                                        ProviderConnectionEntity(
                                            providerId = activeProvider.id,
                                            status = err.type.connectionStatus.name,
                                            diagnosticMessage = notice,
                                            errorType = err.type.name,
                                            lastFallbackNotice = notice,
                                            lastTestedAt = System.currentTimeMillis()
                                        )
                                    )
                                    onEvent(AgentEvent.FallbackNotice(notice))
                                    currentKey = next.selectedKey
                                    switched = true
                                }
                            }

                            if (!switched) {
                                val prevProviderName = activeProvider.name
                                val prevProviderId = activeProvider.id
                                for (nextIdx in (activeCandidateIndex + 1) until candidatePairs.size) {
                                    if (!switchCandidateTo(nextIdx)) continue
                                    val nextKey = if (activeKeys.isEmpty()) {
                                        if (!activeRequiresKey) null else continue
                                    } else {
                                        keySelectionManager.selectInitialKey(activeKeys, null, attemptedKeyIds).selectedKey
                                            ?: continue
                                    }
                                    val notice = keySelectionManager.formatSwitchNotice(prevProviderName, failedKey, rawKey)
                                    fallbackNotices.add(notice)
                                    store.upsertProviderConnection(
                                        ProviderConnectionEntity(
                                            providerId = prevProviderId,
                                            status = err.type.connectionStatus.name,
                                            diagnosticMessage = notice,
                                            errorType = err.type.name,
                                            lastFallbackNotice = notice,
                                            lastTestedAt = System.currentTimeMillis()
                                        )
                                    )
                                    onEvent(AgentEvent.FallbackNotice(notice))
                                    currentKey = nextKey
                                    switched = true
                                    break
                                }
                            }

                            if (switched) continue
                        }
                        return failWithMessage(
                            context, activeProvider.id, activeModel,
                            err.message, err.type.name, iterations, totalToolCalls, onEvent, fallbackNotices,
                            existingMessageId = if (assistantPersisted) assistantMsgId else null,
                            existingCreatedAt = assistantCreatedAt,
                            thinkingText = totalReasoningAccum.toString().trim().takeIf { it.isNotEmpty() },
                            thinkingSeconds = (cumulativeThinkingMs / 1000L).toInt().takeIf { it > 0 }
                        )
                    }
                }

                // Decide whether model invoked tools natively or via structured fallback
                var requestedCalls = turnResult.toolCalls
                var assistantTextForHistory = turnResult.text
                var finalResponseText = turnResult.text

                if (requestedCalls.isEmpty() && activeUseStructuredFallback) {
                    when (val parsed = StructuredToolCallParser.parse(turnResult.text)) {
                        is StructuredToolParseResult.ToolCalls -> {
                            consecutiveMalformedCount = 0
                            requestedCalls = parsed.calls
                            assistantTextForHistory = parsed.preambleText
                            finalResponseText = parsed.preambleText
                        }
                        is StructuredToolParseResult.MalformedToolEnvelope -> {
                            consecutiveMalformedCount++
                            if (consecutiveMalformedCount < 4) {
                                workingMessages.add(ProviderChatMessage(role = "assistant", content = turnResult.text))
                                workingMessages.add(
                                    ProviderChatMessage(
                                        role = "user",
                                        content = AgentPromptBuilder.buildStructuredMalformedRetryPrompt(
                                            reason = parsed.reason,
                                            language = workingContext.aiResponseLanguage
                                        )
                                    )
                                )
                                continue
                            }
                        }
                        StructuredToolParseResult.NotAToolCall -> {
                            consecutiveMalformedCount = 0
                        }
                    }
                } else {
                    consecutiveMalformedCount = 0
                }

                // No tool calls -> final answer reached!
                if (requestedCalls.isEmpty()) {
                    val trimmed = finalResponseText.trim()
                    if (trimmed.isEmpty()) {
                        return failWithMessage(
                            context, activeProvider.id, activeModel,
                            "${activeProvider.name} returned an empty response.",
                            ProviderErrorType.ENDPOINT_ERROR.name, iterations, totalToolCalls, onEvent, fallbackNotices,
                            existingMessageId = if (assistantPersisted) assistantMsgId else null,
                            existingCreatedAt = assistantCreatedAt,
                            thinkingText = totalReasoningAccum.toString().trim().takeIf { it.isNotEmpty() },
                            thinkingSeconds = (cumulativeThinkingMs / 1000L).toInt().takeIf { it > 0 }
                        )
                    }
                    val finalMsg = MessageEntity(
                        id = assistantMsgId,
                        sessionId = context.sessionId,
                        role = "assistant",
                        content = trimmed,
                        isError = false,
                        status = MessageStatus.COMPLETED,
                        providerId = activeProvider.id,
                        modelId = activeModel,
                        inputTokens = totalUsage.inputTokens.takeIf { it > 0 },
                        outputTokens = totalUsage.outputTokens.takeIf { it > 0 },
                        totalTokens = totalUsage.totalTokens.takeIf { it > 0 },
                        requestMetadataJson = buildAssistantMetadataJson(
                            fallbackNotices = fallbackNotices,
                            thinkingText = totalReasoningAccum.toString().trim().takeIf { it.isNotEmpty() },
                            thinkingSeconds = (cumulativeThinkingMs / 1000L).toInt().takeIf { it > 0 }
                        ),
                        createdAt = assistantCreatedAt
                    )
                    store.upsertMessage(finalMsg)
                    assistantPersisted = true
                    refreshSessionSummary(context.sessionId, trimmed)

                    val finalStatus = when {
                        context.agentMode == AgentMode.PLAN -> AgentRunStatus.PLAN_READY
                        sessionState.failedOperations > 0 && sessionState.completedOperations > 0 -> AgentRunStatus.PARTIAL
                        sessionState.failedOperations > 0 && sessionState.completedOperations == 0 -> AgentRunStatus.FAILED
                        else -> AgentRunStatus.COMPLETED
                    }

                    val runResult = AgentRunResult(
                        status = finalStatus,
                        assistantMessageId = assistantMsgId,
                        iterationsUsed = iterations,
                        toolCallsCount = totalToolCalls,
                        inspectedFiles = sessionState.inspectedFiles.toList(),
                        modifiedFiles = sessionState.modifiedFiles.toList()
                    )
                    onEvent(
                        AgentEvent.StatusUpdated(
                            phase = AgentPhase.COMPLETED,
                            statusText = if (context.agentMode == AgentMode.PLAN) "Plan ready" else "Completed",
                            iteration = iterations
                        )
                    )
                    onEvent(AgentEvent.RunFinished(runResult))
                    return runResult
                }

                // Append assistant message with tool_calls for native providers
                if (!activeUseStructuredFallback) {
                    workingMessages.add(
                        ProviderChatMessage(
                            role = "assistant",
                            content = assistantTextForHistory,
                            toolCalls = requestedCalls
                        )
                    )
                } else {
                    workingMessages.add(
                        ProviderChatMessage(
                            role = "assistant",
                            content = turnResult.text
                        )
                    )
                }

                // Reset transient streaming text before executing tools
                onEvent(AgentEvent.TextStreaming("", assistantMsgId))

                val structuredObservations = mutableListOf<String>()
                for (call in requestedCalls) {
                    currentCoroutineContext().ensureActive()
                    val signature = normalizeCallSignature(call)
                    if (signature == lastCallSignature) {
                        consecutiveIdenticalCount++
                    } else {
                        lastCallSignature = signature
                        consecutiveIdenticalCount = 1
                    }

                    if (consecutiveIdenticalCount >= MAX_IDENTICAL_CALLS_IN_ROW) {
                        val stuckText = STUCK_REPEAT_MESSAGE
                        store.upsertMessage(
                            MessageEntity(
                                id = assistantMsgId,
                                sessionId = context.sessionId,
                                role = "assistant",
                                content = stuckText,
                                isError = false,
                                status = MessageStatus.COMPLETED,
                                providerId = activeProvider.id,
                                modelId = activeModel,
                                inputTokens = totalUsage.inputTokens.takeIf { it > 0 },
                                outputTokens = totalUsage.outputTokens.takeIf { it > 0 },
                                totalTokens = totalUsage.totalTokens.takeIf { it > 0 },
                                requestMetadataJson = buildAssistantMetadataJson(
                                    fallbackNotices = fallbackNotices,
                                    thinkingText = totalReasoningAccum.toString().trim().takeIf { it.isNotEmpty() },
                                    thinkingSeconds = (cumulativeThinkingMs / 1000L).toInt().takeIf { it > 0 }
                                ),
                                createdAt = assistantCreatedAt
                            )
                        )
                        assistantPersisted = true
                        refreshSessionSummary(context.sessionId, stuckText)

                        val stuckResult = AgentRunResult(
                            status = AgentRunStatus.COMPLETED,
                            assistantMessageId = assistantMsgId,
                            iterationsUsed = iterations,
                            toolCallsCount = totalToolCalls,
                            inspectedFiles = sessionState.inspectedFiles.toList(),
                            modifiedFiles = sessionState.modifiedFiles.toList()
                        )
                        onEvent(AgentEvent.StatusUpdated(AgentPhase.COMPLETED, "Completed", iterations))
                        onEvent(AgentEvent.RunFinished(stuckResult))
                        return stuckResult
                    }

                    totalToolCalls++
                    val toolMeta = effectiveRegistry.getTool(call.name)
                    val phase = when (toolMeta?.operationKind) {
                        ToolOperationKind.CREATE, ToolOperationKind.EDIT, ToolOperationKind.RENAME, ToolOperationKind.DELETE,
                        ToolOperationKind.GITHUB_WRITE, ToolOperationKind.GITHUB_ADMIN -> AgentPhase.APPLYING_CHANGES
                        else -> AgentPhase.INSPECTING
                    }
                    onEvent(
                        AgentEvent.StatusUpdated(
                            phase = phase,
                            statusText = toolMeta?.summarizeCall(
                                runCatching { Json.parseToJsonElement(call.argumentsJson) as? kotlinx.serialization.json.JsonObject }.getOrNull()
                                    ?: kotlinx.serialization.json.JsonObject(emptyMap())
                            ) ?: "Running ${call.name}…",
                            iteration = iterations,
                            activeToolName = call.name
                        )
                    )

                    val result = toolExecutor.execute(
                        call = call,
                        messageId = assistantMsgId,
                        context = workingContext,
                        sessionState = sessionState,
                        onEvent = onEvent,
                        approvalRequester = approvalRequester
                    )

                    if (result.isSuccess && (result.toolName == "create_project" || result.toolName == "import_project")) {
                        val refresher = workingContext.contextRefresher
                        if (refresher != null) {
                            workingContext = refresher.invoke(workingContext)
                            val refreshedTools = activeToolsForContext(
                                effectiveRegistry,
                                workingContext,
                                activeNativeToolSupport || activeUseStructuredFallback
                            )
                            activeSystemPrompt = AgentPromptBuilder.buildSystemPrompt(
                                context = workingContext,
                                tools = refreshedTools,
                                useStructuredToolFallback = activeUseStructuredFallback
                            )
                            if (workingMessages.isNotEmpty() && workingMessages[0].role == "system") {
                                workingMessages[0] = workingMessages[0].copy(content = activeSystemPrompt)
                            }
                        }
                    }

                    val toolContentForLlm = if (result.isSuccess) {
                        "[TOOL RESULT ${result.toolName} OK]\n${result.outputText}"
                    } else {
                        "[TOOL RESULT ${result.toolName} ERROR]\n${result.errorMessage ?: "Unknown tool error."}"
                    }

                    if (!activeUseStructuredFallback) {
                        workingMessages.add(
                            ProviderChatMessage(
                                role = "tool",
                                content = toolContentForLlm,
                                toolCallId = call.id,
                                toolName = result.toolName
                            )
                        )
                    } else {
                        structuredObservations.add(toolContentForLlm)
                    }
                }

                if (activeUseStructuredFallback && structuredObservations.isNotEmpty()) {
                    workingMessages.add(
                        ProviderChatMessage(
                            role = "user",
                            content = AgentPromptBuilder.buildStructuredObservationPrompt(
                                observations = structuredObservations,
                                language = workingContext.aiResponseLanguage
                            )
                        )
                    )
                }
            }
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                store.upsertMessage(
                    MessageEntity(
                        id = assistantMsgId,
                        sessionId = context.sessionId,
                        role = "assistant",
                        content = buildStopSummary(sessionState),
                        isError = false,
                        status = MessageStatus.STOPPED,
                        providerId = activeProvider.id,
                        modelId = activeModel,
                        requestMetadataJson = buildAssistantMetadataJson(
                            fallbackNotices = fallbackNotices,
                            thinkingText = totalReasoningAccum.toString().trim().takeIf { it.isNotEmpty() },
                            thinkingSeconds = (cumulativeThinkingMs / 1000L).toInt().takeIf { it > 0 }
                        ),
                        createdAt = assistantCreatedAt
                    )
                )
                val cancelledResult = AgentRunResult(
                    status = AgentRunStatus.CANCELLED,
                    assistantMessageId = assistantMsgId,
                    iterationsUsed = iterations,
                    toolCallsCount = totalToolCalls,
                    inspectedFiles = sessionState.inspectedFiles.toList(),
                    modifiedFiles = sessionState.modifiedFiles.toList(),
                    errorSummary = "Stopped by user."
                )
                onEvent(AgentEvent.StatusUpdated(AgentPhase.CANCELLED, "Agent stopped", iterations))
                onEvent(AgentEvent.RunFinished(cancelledResult))
            }
            throw ce
        }
    }

    private fun normalizeCallSignature(call: ProviderToolCall): String {
        val normArgs = runCatching {
            val trimmed = call.argumentsJson.trim()
            if (trimmed.isEmpty()) "{}" else Json.parseToJsonElement(trimmed).toString()
        }.getOrElse { call.argumentsJson.trim() }
        return "${call.name}:$normArgs"
    }

    private fun buildStopSummary(state: ToolExecutionSessionState): String = buildString {
        append("Agent stopped by user.")
        if (state.inspectedFiles.isNotEmpty() || state.modifiedFiles.isNotEmpty()) {
            append("\n")
            if (state.inspectedFiles.isNotEmpty()) append("Inspected: ${state.inspectedFiles.joinToString(", ")}. ")
            if (state.modifiedFiles.isNotEmpty()) append("Modified: ${state.modifiedFiles.joinToString(", ")}.")
        }
    }

    private suspend fun failEarly(
        context: AgentExecutionContext,
        errorMessage: String,
        errorType: String,
        onEvent: suspend (AgentEvent) -> Unit
    ): AgentRunResult {
        onEvent(AgentEvent.RunStarted(context.taskId))
        return failWithMessage(context, null, null, errorMessage, errorType, 0, 0, onEvent)
    }

    private suspend fun failWithMessage(
        context: AgentExecutionContext,
        providerId: String?,
        modelId: String?,
        errorMessage: String,
        errorType: String,
        iterationsUsed: Int,
        toolCallsCount: Int,
        onEvent: suspend (AgentEvent) -> Unit,
        fallbackNotices: List<String> = emptyList(),
        existingMessageId: String? = null,
        existingCreatedAt: Long? = null,
        thinkingText: String? = null,
        thinkingSeconds: Int? = null
    ): AgentRunResult {
        val cleanError = ProviderErrorClassifier.sanitizeErrorString(errorMessage, "Request failed.")
        val msgId = existingMessageId ?: UUID.randomUUID().toString()
        store.upsertMessage(
            MessageEntity(
                id = msgId,
                sessionId = context.sessionId,
                role = "assistant",
                content = cleanError,
                isError = true,
                status = MessageStatus.ERROR,
                providerId = providerId,
                modelId = modelId,
                errorMessage = cleanError,
                errorType = errorType,
                requestMetadataJson = buildAssistantMetadataJson(
                    fallbackNotices = fallbackNotices,
                    thinkingText = thinkingText,
                    thinkingSeconds = thinkingSeconds
                ),
                createdAt = existingCreatedAt ?: System.currentTimeMillis()
            )
        )
        val failedResult = AgentRunResult(
            status = AgentRunStatus.FAILED,
            assistantMessageId = msgId,
            iterationsUsed = iterationsUsed,
            toolCallsCount = toolCallsCount,
            errorSummary = cleanError
        )
        onEvent(AgentEvent.StatusUpdated(AgentPhase.FAILED, cleanError, iterationsUsed))
        onEvent(AgentEvent.RunFinished(failedResult))
        return failedResult
    }

    private fun buildAssistantMetadataJson(
        fallbackNotices: List<String>,
        thinkingText: String? = null,
        thinkingSeconds: Int? = null
    ): String? {
        if (fallbackNotices.isEmpty() && thinkingText.isNullOrBlank() && (thinkingSeconds == null || thinkingSeconds <= 0)) {
            return null
        }
        return buildJsonObject {
            if (fallbackNotices.isNotEmpty()) {
                put("fallbackNotices", JsonArray(fallbackNotices.map { JsonPrimitive(it) }))
            }
            if (!thinkingText.isNullOrBlank()) {
                put("thinkingText", thinkingText)
            }
            if (thinkingSeconds != null && thinkingSeconds > 0) {
                put("thinkingSeconds", thinkingSeconds)
            }
        }.toString()
    }

    private suspend fun refreshSessionSummary(sessionId: String, summarySeed: String) {
        val latest = store.getSession(sessionId) ?: return
        val count = store.getMessagesForSession(sessionId).size
        store.upsertSession(
            latest.copy(
                messageCount = count,
                lastActivitySummary = summarySeed.take(80).ifBlank { latest.lastActivitySummary },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun resolveToolStrategy(
        mode: ToolCallingMode,
        provider: ProviderEntity,
        caps: ProviderCapabilities,
        modelEntity: ModelEntity?
    ): ToolStrategy = when (mode) {
        ToolCallingMode.OFF -> ToolStrategy(native = false, useStructuredFallback = false, toolsEnabled = false)
        ToolCallingMode.TEXT -> ToolStrategy(native = false, useStructuredFallback = true, toolsEnabled = true)
        ToolCallingMode.NATIVE -> ToolStrategy(native = true, useStructuredFallback = false, toolsEnabled = true)
        ToolCallingMode.AUTO -> {
            val native = provider.supportsToolCalling &&
                caps.supportsToolCalling &&
                (modelEntity?.supportsToolCalling != false)
            ToolStrategy(native = native, useStructuredFallback = !native, toolsEnabled = true)
        }
    }

    private fun isUnsupportedToolCallingError(err: ProviderError, hadNativeTools: Boolean): Boolean {
        if (err.type == ProviderErrorType.UNSUPPORTED_TOOL_CALLING) return true
        if (!hadNativeTools) return false
        if (err.httpCode == 400 || err.httpCode == 422 || err.type == ProviderErrorType.BAD_REQUEST) {
            val lower = err.message.lowercase()
            return lower.contains("tool") || lower.contains("function")
        }
        return false
    }

    private data class ToolStrategy(
        val native: Boolean,
        val useStructuredFallback: Boolean,
        val toolsEnabled: Boolean
    )

    private data class SingleTurnOutcome(
        val text: String,
        val toolCalls: List<ProviderToolCall>,
        val usage: TokenUsage?
    )

    companion object {
        const val MAX_IDENTICAL_CALLS_IN_ROW = 5
        const val STUCK_REPEAT_MESSAGE = "I seem to be stuck repeating the same action. Tell me how to proceed."
        private const val RECENT_OBSERVATIONS_TO_KEEP = 4
        private const val OBSERVATION_PREFIX = "Observed tool results:"

        internal fun activeToolsForContext(
            registry: AgentToolRegistry,
            context: AgentExecutionContext,
            toolsEnabled: Boolean
        ): List<AgentTool> {
            if (!toolsEnabled) return emptyList()
            val base = registry.toolsForMode(context.agentMode)
            return if (context.termuxToolsEnabled) {
                base
            } else {
                base.filterNot { it.name in TERMUX_TOOL_NAMES }
            }
        }

        /**
         * Compacts older tool outputs when multi-step agent runs approach context limits,
         * keeping system instructions, user messages, and the most recent tool observations intact.
         */
        internal fun compactWorkingMessagesIfNeeded(
            workingMessages: MutableList<ProviderChatMessage>,
            modelEntity: ModelEntity?
        ) {
            val maxChars = modelEntity?.contextWindow?.let { (it * 3).coerceIn(6_000, 180_000) } ?: 96_000
            var totalChars = workingMessages.sumOf { it.content.length }
            if (totalChars <= maxChars) return

            val compactableIndices = workingMessages.indices.filter { idx ->
                val msg = workingMessages[idx]
                msg.role == "tool" ||
                    (msg.role == "user" && msg.content.startsWith(OBSERVATION_PREFIX))
            }
            if (compactableIndices.size <= RECENT_OBSERVATIONS_TO_KEEP) return

            val candidates = compactableIndices.dropLast(RECENT_OBSERVATIONS_TO_KEEP)
            for (idx in candidates) {
                if (totalChars <= maxChars) break
                val msg = workingMessages[idx]
                if (msg.content.length <= 240) continue
                val replacement = if (msg.role == "tool") {
                    "[Compacted earlier ${msg.toolName ?: "tool"} output (${msg.content.length} chars)]"
                } else {
                    "[Compacted earlier tool observations (${msg.content.length} chars)]"
                }
                totalChars -= (msg.content.length - replacement.length)
                workingMessages[idx] = msg.copy(content = replacement)
            }
        }
    }
}
{�r�^