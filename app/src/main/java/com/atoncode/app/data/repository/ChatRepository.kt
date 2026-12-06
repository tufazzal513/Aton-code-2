package com.atoncode.app.data.repository

import com.atoncode.app.core.ai.AiProviderAdapter
import com.atoncode.app.core.ai.ApiKeySelectionManager
import com.atoncode.app.core.ai.ChatCompletionRequest
import com.atoncode.app.core.ai.ChatContextBuilder
import com.atoncode.app.core.ai.ChatImageAttachment
import com.atoncode.app.core.ai.ChatImageAttachmentHelper
import com.atoncode.app.core.ai.ChatStreamEvent
import com.atoncode.app.core.ai.ProviderAdapterRegistry
import com.atoncode.app.core.ai.ProviderError
import com.atoncode.app.core.ai.ProviderErrorClassifier
import com.atoncode.app.core.ai.ProviderErrorType
import com.atoncode.app.core.ai.ProviderException
import com.atoncode.app.core.ai.TokenUsage
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.ReasoningEffort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import com.atoncode.app.core.agent.AgentPromptBuilder
import com.atoncode.app.data.preferences.AiResponseLanguage
import com.atoncode.app.data.preferences.FallbackModelTarget
import com.atoncode.app.data.preferences.UserPreferencesRepository
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID
import kotlin.math.round

sealed interface SessionStreamUpdate {
    data class FallbackNotice(val message: String) : SessionStreamUpdate
    data class StreamingText(
        val partialText: String,
        val reasoningText: String = "",
        val assistantMessageId: String = "",
        val thinkingElapsedSeconds: Int = 0
    ) : SessionStreamUpdate
    data class ContextPrepared(
        val includedCount: Int,
        val omittedCount: Int,
        val knownContextWindow: Int?
    ) : SessionStreamUpdate
    data class UsageReported(val usage: TokenUsage) : SessionStreamUpdate
    data class Finished(val message: MessageEntity, val usage: TokenUsage?) : SessionStreamUpdate
    data class Failed(val errorMessage: String) : SessionStreamUpdate
}

interface ChatStore {
    suspend fun getSession(sessionId: String): SessionEntity?
    suspend fun upsertSession(session: SessionEntity)
    suspend fun recordSessionTokenUsage(sessionId: String, inputTokens: Int, outputTokens: Int, totalTokens: Int)
    suspend fun getMessagesForSession(sessionId: String): List<MessageEntity>
    suspend fun getMessageById(messageId: String): MessageEntity?
    suspend fun upsertMessage(message: MessageEntity)
    suspend fun updateStreamingContent(messageId: String, content: String, status: String)
    suspend fun deleteMessageById(messageId: String)
    suspend fun deleteMessagesAfter(sessionId: String, afterTimestamp: Long)
    suspend fun getProvider(providerId: String): ProviderEntity?
    suspend fun upsertProvider(provider: ProviderEntity)
    suspend fun getEnabledKeysForProvider(providerId: String): List<ApiKeyMetadataEntity>
    suspend fun upsertApiKeyMetadata(key: ApiKeyMetadataEntity)
    suspend fun getModelsForProvider(providerId: String): List<ModelEntity>
    suspend fun upsertProviderConnection(connection: ProviderConnectionEntity)
    suspend fun getFallbackOrder(): List<FallbackModelTarget> = emptyList()
    suspend fun getAiResponseLanguage(): AiResponseLanguage = AiResponseLanguage.AUTO
}

class RoomChatStore(
    private val db: AtonDatabase,
    private val preferencesRepository: UserPreferencesRepository? = null
) : ChatStore {
    override suspend fun getSession(sessionId: String): SessionEntity? = db.sessionDao().getById(sessionId)
    override suspend fun upsertSession(session: SessionEntity) = db.sessionDao().upsert(session)
    override suspend fun recordSessionTokenUsage(sessionId: String, inputTokens: Int, outputTokens: Int, totalTokens: Int) =
        db.sessionDao().recordTokenUsage(sessionId, inputTokens, outputTokens, totalTokens)
    override suspend fun getMessagesForSession(sessionId: String): List<MessageEntity> =
        db.messageDao().getForSession(sessionId)
    override suspend fun getMessageById(messageId: String): MessageEntity? = db.messageDao().getById(messageId)
    override suspend fun upsertMessage(message: MessageEntity) = db.messageDao().insert(message)
    override suspend fun updateStreamingContent(messageId: String, content: String, status: String) =
        db.messageDao().updateStreamingContent(messageId, content, status)
    override suspend fun deleteMessageById(messageId: String) = db.messageDao().deleteById(messageId)
    override suspend fun deleteMessagesAfter(sessionId: String, afterTimestamp: Long) =
        db.messageDao().deleteAfterTimestamp(sessionId, afterTimestamp)
    override suspend fun getProvider(providerId: String): ProviderEntity? = db.providerDao().getById(providerId)
    override suspend fun upsertProvider(provider: ProviderEntity) = db.providerDao().upsert(provider)
    override suspend fun getEnabledKeysForProvider(providerId: String): List<ApiKeyMetadataEntity> =
        db.apiKeyMetadataDao().getEnabledForProvider(providerId)
    override suspend fun upsertApiKeyMetadata(key: ApiKeyMetadataEntity) = db.apiKeyMetadataDao().upsert(key)
    override suspend fun getModelsForProvider(providerId: String): List<ModelEntity> =
        db.modelDao().observeForProvider(providerId).first()
    override suspend fun upsertProviderConnection(connection: ProviderConnectionEntity) =
        db.providerConnectionDao().upsert(connection)
    override suspend fun getFallbackOrder(): List<FallbackModelTarget> =
        preferencesRepository?.preferencesFlow?.first()?.fallbackOrder.orEmpty()
    override suspend fun getAiResponseLanguage(): AiResponseLanguage =
        preferencesRepository?.aiResponseLanguageFlow?.first() ?: AiResponseLanguage.AUTO
}

class ChatRepository(
    private val store: ChatStore,
    private val secretRetriever: (String) -> String,
    private val adapterProvider: (ProviderEntity) -> AiProviderAdapter?,
    private val keySelectionManager: ApiKeySelectionManager = ApiKeySelectionManager()
) {
    constructor(
        db: AtonDatabase,
        secretRetriever: (String) -> String,
        adapterRegistry: ProviderAdapterRegistry,
        keySelectionManager: ApiKeySelectionManager = ApiKeySelectionManager(),
        preferencesRepository: UserPreferencesRepository? = null
    ) : this(
        store = RoomChatStore(db, preferencesRepository),
        secretRetriever = secretRetriever,
        adapterProvider = { provider -> adapterRegistry.adapterFor(provider) },
        keySelectionManager = keySelectionManager
    )

    companion object {
        private const val DB_FLUSH_INTERVAL_MS = 400L
        private const val CONTINUE_PROMPT = "Continue exactly from where you stopped. Do not repeat anything."
    }

    fun sendMessage(
        sessionId: String,
        content: String,
        attachments: List<ChatImageAttachment> = emptyList(),
        attachmentSummary: String? = null,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO
    ): Flow<SessionStreamUpdate> = flow {
        val now = System.currentTimeMillis()
        val computedSummary = attachmentSummary ?: formatAttachmentSummary(attachments)
        val userMsg = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = "user",
            content = content,
            attachmentSummary = computedSummary,
            status = MessageStatus.COMPLETED,
            createdAt = now
        )
        store.upsertMessage(userMsg)

        executeAssistantStream(
            sessionId = sessionId,
            triggerUserMessage = userMsg,
            attachments = attachments,
            autoFallbackEnabled = autoFallbackEnabled,
            maxHistoryMessages = maxHistoryMessages,
            contextStrategy = contextStrategy,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            reasoningEffort = reasoningEffort
        ).collect { emit(it) }
    }

    fun regenerateLastResponse(
        sessionId: String,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO
    ): Flow<SessionStreamUpdate> = flow {
        val all = store.getMessagesForSession(sessionId)
        val lastUser = all.lastOrNull { it.role == "user" }
        if (lastUser == null) {
            emit(SessionStreamUpdate.Failed("No user prompt found to regenerate from."))
            return@flow
        }
        store.deleteMessagesAfter(sessionId, lastUser.createdAt)
        refreshSessionStats(sessionId, lastUser.content)

        executeAssistantStream(
            sessionId = sessionId,
            triggerUserMessage = lastUser,
            attachments = emptyList(),
            autoFallbackEnabled = autoFallbackEnabled,
            maxHistoryMessages = maxHistoryMessages,
            contextStrategy = contextStrategy,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            reasoningEffort = reasoningEffort
        ).collect { emit(it) }
    }

    fun retryFailedMessage(
        sessionId: String,
        failedMessageId: String,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO
    ): Flow<SessionStreamUpdate> = flow {
        val all = store.getMessagesForSession(sessionId)
        val failedMsg = all.firstOrNull { it.id == failedMessageId }
        if (failedMsg == null) {
            emit(SessionStreamUpdate.Failed("Original error message could not be found."))
            return@flow
        }
        val precedingUser = all
            .filter { it.role == "user" && it.createdAt <= failedMsg.createdAt }
            .lastOrNull()
        if (precedingUser == null) {
            emit(SessionStreamUpdate.Failed("No user message found before this failed response."))
            return@flow
        }

        store.deleteMessageById(failedMessageId)
        refreshSessionStats(sessionId, precedingUser.content)

        executeAssistantStream(
            sessionId = sessionId,
            triggerUserMessage = precedingUser,
            attachments = emptyList(),
            autoFallbackEnabled = autoFallbackEnabled,
            maxHistoryMessages = maxHistoryMessages,
            contextStrategy = contextStrategy,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            reasoningEffort = reasoningEffort
        ).collect { emit(it) }
    }

    fun continueAssistantMessage(
        sessionId: String,
        messageId: String,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO
    ): Flow<SessionStreamUpdate> = flow {
        val all = store.getMessagesForSession(sessionId)
        val targetMsg = all.firstOrNull { it.id == messageId }
        if (targetMsg == null) {
            emit(SessionStreamUpdate.Failed("Interrupted message could not be found."))
            return@flow
        }
        val hasPartialText = targetMsg.content.isNotBlank() &&
            !(targetMsg.isError && targetMsg.content == targetMsg.errorMessage) &&
            !(targetMsg.status == MessageStatus.STOPPED && targetMsg.content == "Generation stopped.")
        if (targetMsg.role != "assistant" ||
            (targetMsg.status != MessageStatus.ERROR && targetMsg.status != MessageStatus.STOPPED) ||
            !hasPartialText
        ) {
            emit(SessionStreamUpdate.Failed("Only interrupted assistant messages with partial text can be continued."))
            return@flow
        }
        val precedingUser = all
            .filter { it.role == "user" && it.createdAt <= targetMsg.createdAt }
            .lastOrNull()
        val triggerSeed = precedingUser ?: targetMsg

        executeAssistantStream(
            sessionId = sessionId,
            triggerUserMessage = triggerSeed,
            attachments = emptyList(),
            autoFallbackEnabled = autoFallbackEnabled,
            maxHistoryMessages = maxHistoryMessages,
            contextStrategy = contextStrategy,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            reasoningEffort = reasoningEffort,
            continueTargetMessage = targetMsg
        ).collect { emit(it) }
    }

    suspend fun deleteMessage(sessionId: String, messageId: String) {
        store.deleteMessageById(messageId)
        val remaining = store.getMessagesForSession(sessionId)
        val lastSummary = remaining.lastOrNull { it.role == "user" }?.content ?: remaining.lastOrNull()?.content ?: "Conversation updated"
        refreshSessionStats(sessionId, lastSummary)
    }

    suspend fun summarizeOlderContext(
        sessionId: String,
        keepRecentCount: Int = 6,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO
    ): Result<MessageEntity> {
        val session = store.getSession(sessionId) ?: return Result.failure(IllegalStateException("Session not found."))
        val provider = store.getProvider(session.providerId)
            ?: return Result.failure(IllegalStateException("Provider '${session.providerId}' is not configured."))
        if (!provider.isEnabled) {
            return Result.failure(IllegalStateException("Provider '${provider.name}' is disabled."))
        }
        val resolvedModel = session.modelId.ifBlank { provider.customModelId.ifBlank { provider.defaultModelId } }
        if (resolvedModel.isBlank()) {
            return Result.failure(IllegalStateException("Select a model before summarizing."))
        }
        val adapter = adapterProvider(provider)
            ?: return Result.failure(IllegalStateException("Protocol '${provider.protocol}' is unsupported."))

        val eligible = store.getMessagesForSession(sessionId).filter {
            !it.isError && (it.role == "user" || it.role == "assistant")
        }
        if (eligible.size <= keepRecentCount) {
            return Result.failure(IllegalStateException("Not enough older turns to summarize yet (need more than $keepRecentCount messages)."))
        }
        val older = eligible.dropLast(keepRecentCount)
        val transcript = older.joinToString("\n\n") { "${it.role.uppercase()}: ${it.content}" }

        val keys = store.getEnabledKeysForProvider(provider.id)
        val requiresKey = !provider.isLocal && !provider.isCustom
        val key = if (keys.isEmpty()) null else keySelectionManager.selectInitialKey(keys, session.preferredApiKeyId).selectedKey
        val rawKey = key?.let { secretRetriever(it.id) }
        if (requiresKey && rawKey.isNullOrBlank()) {
            return Result.failure(IllegalStateException("No usable API key found for ${provider.name}."))
        }

        val protocol = runCatching { ApiProtocol.valueOf(provider.protocol) }.getOrNull()
        val isOpenAiCompatible = protocol == ApiProtocol.OPENAI_CHAT_COMPLETIONS || protocol == ApiProtocol.OPENAI_RESPONSES
        val effectiveMaxTokens = if (isOpenAiCompatible) maxOutputTokens.takeIf { it > 0 } else null
        val effectiveTemperature = if (isOpenAiCompatible) {
            temperature?.let { round(it * 100.0) / 100.0 }
        } else null

        val responseLanguage = runCatching { store.getAiResponseLanguage() }.getOrDefault(AiResponseLanguage.AUTO)
        val response = adapter.completeChat(
            provider = provider,
            apiKey = rawKey,
            request = ChatCompletionRequest(
                modelId = resolvedModel,
                messages = listOf(
                    com.atoncode.app.core.ai.ProviderChatMessage(
                        role = "user",
                        content = "Summarize the key technical decisions, file paths, constraints, and unresolved issues from this earlier conversation concisely:\n\n$transcript"
                    )
                ),
                systemPrompt = AgentPromptBuilder.buildSummarySystemPrompt(responseLanguage),
                stream = false,
                temperature = effectiveTemperature,
                maxTokens = effectiveMaxTokens,
                reasoningEffort = reasoningEffort
            )
        ).getOrElse { return Result.failure(it) }

        val summaryText = response.fullText.trim()
        if (summaryText.isBlank()) {
            return Result.failure(IllegalStateException("${provider.name} returned an empty summary."))
        }

        val summaryMsg = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = "system",
            content = "[Context Summary — ${older.size} earlier messages preserved]\n$summaryText",
            status = MessageStatus.COMPLETED,
            providerId = provider.id,
            modelId = resolvedModel,
            inputTokens = response.usage?.inputTokens,
            outputTokens = response.usage?.outputTokens,
            totalTokens = response.usage?.totalTokens,
            createdAt = System.currentTimeMillis()
        )
        store.upsertMessage(summaryMsg)
        refreshSessionStats(sessionId, "Context summary added")
        return Result.success(summaryMsg)
    }

    private fun executeAssistantStream(
        sessionId: String,
        triggerUserMessage: MessageEntity,
        attachments: List<ChatImageAttachment>,
        autoFallbackEnabled: Boolean,
        maxHistoryMessages: Int,
        contextStrategy: ContextStrategy,
        maxOutputTokens: Int,
        temperature: Float?,
        reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
        continueTargetMessage: MessageEntity? = null
    ): Flow<SessionStreamUpdate> = flow {
        val session = store.getSession(sessionId) ?: return@flow
        val provider = store.getProvider(session.providerId)
        val now = System.currentTimeMillis()
        val existingPrefix = continueTargetMessage?.content.orEmpty()

        suspend fun emitSetupError(
            providerId: String?,
            modelId: String?,
            errText: String,
            errorType: String
        ) {
            val msg = if (continueTargetMessage != null) {
                finalizeAssistantError(
                    messageId = continueTargetMessage.id,
                    sessionId = sessionId,
                    providerId = providerId,
                    modelId = modelId,
                    partialContent = existingPrefix,
                    errorMessage = errText,
                    errorType = errorType,
                    usage = null,
                    metadataJson = continueTargetMessage.requestMetadataJson.orEmpty(),
                    createdAt = continueTargetMessage.createdAt
                )
            } else {
                insertErrorAssistantMessage(
                    sessionId = sessionId,
                    providerId = providerId,
                    modelId = modelId,
                    errorMessage = errText,
                    errorType = errorType,
                    timestamp = now + 1
                )
            }
            refreshSessionStats(sessionId, triggerUserMessage.content)
            emit(SessionStreamUpdate.Failed(errText))
            emit(SessionStreamUpdate.Finished(msg, null))
        }

        if (provider == null || !provider.isEnabled) {
            val errText = if (provider == null) {
                "Provider '${session.providerId}' is not configured. Select an active provider in Settings → AI Providers."
            } else {
                "Provider '${provider.name}' is currently disabled. Enable it in Settings → AI Providers."
            }
            emitSetupError(session.providerId, session.modelId.ifBlank { null }, errText, ProviderErrorType.ENDPOINT_ERROR.name)
            return@flow
        }

        val resolvedModel = session.modelId.ifBlank {
            provider.customModelId.ifBlank { provider.defaultModelId }
        }
        if (resolvedModel.isBlank()) {
            val errText = "No model selected for ${provider.name}. Open the Model Selector or Settings → Models to pick or enter a model ID."
            emitSetupError(provider.id, null, errText, ProviderErrorType.MODEL_UNAVAILABLE.name)
            return@flow
        }

        val adapter = adapterProvider(provider)
        if (adapter == null) {
            val errText = "Protocol '${provider.protocol}' is unsupported."
            emitSetupError(provider.id, resolvedModel, errText, ProviderErrorType.UNSUPPORTED_PROTOCOL.name)
            return@flow
        }

        val providerModels = store.getModelsForProvider(provider.id)
        val modelEntity = providerModels.firstOrNull { it.modelId == resolvedModel }

        if (attachments.isNotEmpty()) {
            val support = ChatImageAttachmentHelper.assessImageSupport(
                provider = provider,
                model = modelEntity,
                modelId = resolvedModel,
                adapterCapabilities = adapter.capabilities(provider)
            )
            if (!support.isSupported) {
                emitSetupError(provider.id, resolvedModel, support.reason, ProviderErrorType.BAD_REQUEST.name)
                return@flow
            }
        }

        val keys = store.getEnabledKeysForProvider(provider.id)
        val requiresKey = !provider.isLocal && !provider.isCustom
        if (requiresKey && keys.isEmpty()) {
            val errText = "No enabled API key is configured for ${provider.name}. Open Settings → Providers & API Keys to add your key."
            emitSetupError(provider.id, resolvedModel, errText, ProviderErrorType.INVALID_API_KEY.name)
            return@flow
        }

        val responseLanguage = runCatching { store.getAiResponseLanguage() }.getOrDefault(AiResponseLanguage.AUTO)
        val systemPrompt = buildSystemPrompt(session, responseLanguage)
        val allMessages = store.getMessagesForSession(sessionId)
        val contextSourceMessages = if (continueTargetMessage != null) {
            val targetIdx = allMessages.indexOfFirst { it.id == continueTargetMessage.id }
            val slice = if (targetIdx >= 0) allMessages.take(targetIdx + 1) else allMessages
            slice.map { m ->
                if (m.id == continueTargetMessage.id) {
                    m.copy(isError = false, status = MessageStatus.COMPLETED)
                } else {
                    m
                }
            }
        } else {
            allMessages
        }
        val contextBuild = ChatContextBuilder.buildContext(
            allMessages = contextSourceMessages,
            systemPrompt = systemPrompt,
            model = modelEntity,
            maxHistoryMessages = maxHistoryMessages,
            strategy = contextStrategy,
            latestAttachments = attachments
        )
        if (contextBuild.exceedsKnownLimit) {
            val errText = contextBuild.errorMessage ?: "Message exceeds model context window."
            emitSetupError(provider.id, resolvedModel, errText, ProviderErrorType.PAYLOAD_TOO_LARGE.name)
            return@flow
        }

        val requestMessages = if (continueTargetMessage != null) {
            contextBuild.messages + com.atoncode.app.core.ai.ProviderChatMessage(
                role = "user",
                content = CONTINUE_PROMPT
            )
        } else {
            contextBuild.messages
        }

        emit(
            SessionStreamUpdate.ContextPrepared(
                includedCount = contextBuild.includedCount,
                omittedCount = contextBuild.omittedCount,
                knownContextWindow = contextBuild.knownContextWindow
            )
        )

        val requestMetadataJson = buildNonSecretMetadataJson(
            providerId = provider.id,
            modelId = resolvedModel,
            protocol = provider.protocol,
            includedMessages = contextBuild.includedCount,
            omittedMessages = contextBuild.omittedCount,
            attachmentCount = attachments.size
        )

        val protocol = runCatching { ApiProtocol.valueOf(provider.protocol) }.getOrNull()
        val isOpenAiCompatible = protocol == ApiProtocol.OPENAI_CHAT_COMPLETIONS || protocol == ApiProtocol.OPENAI_RESPONSES
        val effectiveMaxTokens = if (isOpenAiCompatible) maxOutputTokens.takeIf { it > 0 } else null
        val effectiveTemperature = if (isOpenAiCompatible) {
            temperature?.let { round(it * 100.0) / 100.0 }
        } else null

        val request = ChatCompletionRequest(
            modelId = resolvedModel,
            messages = requestMessages,
            systemPrompt = systemPrompt,
            stream = provider.supportsStreaming,
            temperature = effectiveTemperature,
            maxTokens = effectiveMaxTokens,
            reasoningEffort = reasoningEffort
        )

        val attemptedKeyIds = mutableSetOf<String>()
        val fallbackNotices = mutableListOf<String>()
        val fallbackTargets = if (autoFallbackEnabled) store.getFallbackOrder() else emptyList()
        val candidatePairs = buildList {
            add(provider to resolvedModel)
            fallbackTargets.forEach { target ->
                val model = target.modelId.trim()
                if (target.providerId.isNotBlank() && model.isNotBlank()) {
                    val p = store.getProvider(target.providerId)
                    if (p != null && p.isEnabled && none { it.first.id == p.id && it.second == model }) {
                        add(p to model)
                    }
                }
            }
        }

        var activeCandidateIndex = 0
        var activeProvider = provider
        var activeModel = resolvedModel
        var activeAdapter = adapter
        var activeModelEntity = modelEntity
        var activeKeys = keys
        var activeRequiresKey = requiresKey
        var activeContextBuild = contextBuild
        var activeRequest = request
        var activeMetadataJson = requestMetadataJson

        suspend fun selectTargetAt(index: Int): Pair<Boolean, String?> {
            val (candProvider, candModel) = candidatePairs[index]
            val candAdapter = adapterProvider(candProvider)
                ?: return false to "Protocol '${candProvider.protocol}' is unsupported for ${candProvider.name}."
            val candModels = store.getModelsForProvider(candProvider.id)
            val candModelEntity = candModels.firstOrNull { it.modelId == candModel }
            if (attachments.isNotEmpty()) {
                val imgSupport = ChatImageAttachmentHelper.assessImageSupport(
                    provider = candProvider,
                    model = candModelEntity,
                    modelId = candModel,
                    adapterCapabilities = candAdapter.capabilities(candProvider)
                )
                if (!imgSupport.isSupported) {
                    return false to imgSupport.reason
                }
            }
            val candCtxBuild = ChatContextBuilder.buildContext(
                allMessages = contextSourceMessages,
                systemPrompt = systemPrompt,
                model = candModelEntity,
                maxHistoryMessages = maxHistoryMessages,
                strategy = contextStrategy,
                latestAttachments = attachments
            )
            if (candCtxBuild.exceedsKnownLimit) {
                return false to (candCtxBuild.errorMessage ?: "Message exceeds model context window.")
            }
            val candKeys = store.getEnabledKeysForProvider(candProvider.id)
            val candRequiresKey = !candProvider.isLocal && !candProvider.isCustom
            if (candRequiresKey && candKeys.isEmpty()) {
                return false to "No enabled API key configured for ${candProvider.name}."
            }
            val candProtocol = runCatching { ApiProtocol.valueOf(candProvider.protocol) }.getOrNull()
            val candIsOpenAi = candProtocol == ApiProtocol.OPENAI_CHAT_COMPLETIONS || candProtocol == ApiProtocol.OPENAI_RESPONSES
            val candMaxTokens = if (candIsOpenAi) maxOutputTokens.takeIf { it > 0 } else null
            val candTemp = if (candIsOpenAi) temperature?.let { round(it * 100.0) / 100.0 } else null
            val candMessages = if (continueTargetMessage != null) {
                candCtxBuild.messages + com.atoncode.app.core.ai.ProviderChatMessage(
                    role = "user",
                    content = CONTINUE_PROMPT
                )
            } else {
                candCtxBuild.messages
            }

            activeCandidateIndex = index
            activeProvider = candProvider
            activeModel = candModel
            activeAdapter = candAdapter
            activeModelEntity = candModelEntity
            activeKeys = candKeys
            activeRequiresKey = candRequiresKey
            activeContextBuild = candCtxBuild
            activeRequest = ChatCompletionRequest(
                modelId = candModel,
                messages = candMessages,
                systemPrompt = systemPrompt,
                stream = candProvider.supportsStreaming,
                temperature = candTemp,
                maxTokens = candMaxTokens
            )
            activeMetadataJson = buildNonSecretMetadataJson(
                providerId = candProvider.id,
                modelId = candModel,
                protocol = candProvider.protocol,
                includedMessages = candCtxBuild.includedCount,
                omittedMessages = candCtxBuild.omittedCount,
                attachmentCount = attachments.size,
                fallbackNotices = fallbackNotices
            )
            return true to null
        }

        var currentKey: ApiKeyMetadataEntity? = if (activeKeys.isEmpty()) null else {
            val initial = keySelectionManager.selectInitialKey(activeKeys, session.preferredApiKeyId, attemptedKeyIds)
            if (initial.selectedKey != null) {
                initial.selectedKey
            } else {
                var recoveredKey: ApiKeyMetadataEntity? = null
                if (autoFallbackEnabled) {
                    val cooldownRef = activeKeys.firstOrNull()
                    val rawCooldownSecret = cooldownRef?.let { secretRetriever(it.id) }
                    for (nextIdx in 1 until candidatePairs.size) {
                        val (ok, _) = selectTargetAt(nextIdx)
                        if (!ok) continue
                        val nextSel = if (activeKeys.isEmpty()) {
                            if (!activeRequiresKey) KeySelectionOutcomeCompat(null, true) else KeySelectionOutcomeCompat(null, false)
                        } else {
                            val s = keySelectionManager.selectInitialKey(activeKeys, null, attemptedKeyIds)
                            KeySelectionOutcomeCompat(s.selectedKey, s.selectedKey != null)
                        }
                        if (nextSel.valid) {
                            val notice = keySelectionManager.formatSwitchNotice(provider.name, cooldownRef, rawCooldownSecret)
                            fallbackNotices.add(notice)
                            emit(SessionStreamUpdate.FallbackNotice(notice))
                            activeMetadataJson = buildNonSecretMetadataJson(
                                providerId = activeProvider.id,
                                modelId = activeModel,
                                protocol = activeProvider.protocol,
                                includedMessages = activeContextBuild.includedCount,
                                omittedMessages = activeContextBuild.omittedCount,
                                attachmentCount = attachments.size,
                                fallbackNotices = fallbackNotices
                            )
                            recoveredKey = nextSel.key
                            break
                        }
                    }
                }
                if (recoveredKey == null && (activeCandidateIndex == 0 || activeRequiresKey)) {
                    val blocked = initial.blockedReason ?: "No usable API keys available."
                    emitSetupError(provider.id, resolvedModel, blocked, ProviderErrorType.RATE_LIMITED.name)
                    return@flow
                }
                recoveredKey
            }
        }

        val assistantMsgId = continueTargetMessage?.id ?: UUID.randomUUID().toString()
        val assistantCreatedAt = continueTargetMessage?.createdAt
            ?: System.currentTimeMillis().coerceAtLeast(triggerUserMessage.createdAt + 1)
        store.upsertMessage(
            MessageEntity(
                id = assistantMsgId,
                sessionId = sessionId,
                role = "assistant",
                content = existingPrefix,
                isError = false,
                status = MessageStatus.STREAMING,
                providerId = activeProvider.id,
                modelId = activeModel,
                inputTokens = continueTargetMessage?.inputTokens,
                outputTokens = continueTargetMessage?.outputTokens,
                totalTokens = continueTargetMessage?.totalTokens,
                requestMetadataJson = activeMetadataJson,
                createdAt = assistantCreatedAt
            )
        )
        if (continueTargetMessage != null) {
            emit(SessionStreamUpdate.StreamingText(existingPrefix, "", assistantMsgId))
        }

        val accumulated = StringBuilder()
        var finalized = false

        try {
            while (!finalized) {
                val rawKey = currentKey?.let { secretRetriever(it.id) }
                if (currentKey != null && rawKey.isNullOrBlank() && activeRequiresKey) {
                    val errText = "Encrypted secret for key '${currentKey.label}' is unavailable. Re-save this API key."
                    val errMsg = finalizeAssistantError(
                        messageId = assistantMsgId,
                        sessionId = sessionId,
                        providerId = activeProvider.id,
                        modelId = activeModel,
                        partialContent = existingPrefix + accumulated.toString(),
                        errorMessage = errText,
                        errorType = ProviderErrorType.INVALID_API_KEY.name,
                        usage = null,
                        metadataJson = activeMetadataJson,
                        createdAt = assistantCreatedAt
                    )
                    refreshSessionStats(sessionId, triggerUserMessage.content)
                    emit(SessionStreamUpdate.Failed(errText))
                    emit(SessionStreamUpdate.Finished(errMsg, null))
                    finalized = true
                    break
                }

                accumulated.clear()
                val reasoningAccum = StringBuilder()
                var thinkingStartMs: Long? = null
                var streamUsage: TokenUsage? = null
                var streamError: ProviderError? = null
                var lastDbFlushMs = 0L

                fun currentThinkingSec(): Int = thinkingStartMs?.let {
                    ((System.currentTimeMillis() - it).coerceAtLeast(0L) / 1000L).toInt()
                } ?: 0

                activeAdapter.streamChat(activeProvider, rawKey, activeRequest).collect { ev ->
                    when (ev) {
                        is ChatStreamEvent.TextDelta -> {
                            accumulated.append(ev.text)
                            val partial = existingPrefix + accumulated.toString()
                            emit(
                                SessionStreamUpdate.StreamingText(
                                    partialText = partial,
                                    reasoningText = reasoningAccum.toString(),
                                    assistantMessageId = assistantMsgId,
                                    thinkingElapsedSeconds = currentThinkingSec()
                                )
                            )
                            val t = System.currentTimeMillis()
                            if (t - lastDbFlushMs >= DB_FLUSH_INTERVAL_MS) {
                                store.updateStreamingContent(assistantMsgId, partial, MessageStatus.STREAMING)
                                lastDbFlushMs = t
                            }
                        }
                        is ChatStreamEvent.ReasoningDelta -> {
                            if (ev.text.isNotEmpty() && thinkingStartMs == null) {
                                thinkingStartMs = System.currentTimeMillis()
                            }
                            reasoningAccum.append(ev.text)
                            emit(
                                SessionStreamUpdate.StreamingText(
                                    partialText = existingPrefix + accumulated.toString(),
                                    reasoningText = reasoningAccum.toString(),
                                    assistantMessageId = assistantMsgId,
                                    thinkingElapsedSeconds = currentThinkingSec()
                                )
                            )
                        }
                        is ChatStreamEvent.ToolCallDelta -> Unit
                        is ChatStreamEvent.Usage -> {
                            streamUsage = ev.usage
                            emit(SessionStreamUpdate.UsageReported(ev.usage))
                        }
                        is ChatStreamEvent.Completed -> {
                            val newlyGenerated = ev.fullText.ifBlank { accumulated.toString() }
                            val finalText = existingPrefix + newlyGenerated
                            val finalUsage = ev.usage ?: streamUsage
                            if (newlyGenerated.isBlank() && ev.toolCalls.isEmpty()) {
                                val emptyErr = ProviderError(
                                    type = ProviderErrorType.ENDPOINT_ERROR,
                                    message = "${activeProvider.name} returned an empty response."
                                )
                                val msg = finalizeAssistantError(
                                    messageId = assistantMsgId,
                                    sessionId = sessionId,
                                    providerId = activeProvider.id,
                                    modelId = activeModel,
                                    partialContent = existingPrefix,
                                    errorMessage = emptyErr.message,
                                    errorType = emptyErr.type.name,
                                    usage = finalUsage,
                                    metadataJson = activeMetadataJson,
                                    createdAt = assistantCreatedAt
                                )
                                refreshSessionStats(sessionId, triggerUserMessage.content)
                                emit(SessionStreamUpdate.Failed(emptyErr.message))
                                emit(SessionStreamUpdate.Finished(msg, finalUsage))
                                finalized = true
                            } else {
                                currentKey?.let { usedKey ->
                                    store.upsertApiKeyMetadata(keySelectionManager.applySuccessMetadata(usedKey))
                                }
                                store.upsertProvider(
                                    activeProvider.copy(
                                        connectionStatus = ConnectionStatus.CONNECTED.name,
                                        lastTestedAt = System.currentTimeMillis()
                                    )
                                )
                                if (finalUsage != null) {
                                    store.recordSessionTokenUsage(
                                        sessionId = sessionId,
                                        inputTokens = finalUsage.inputTokens,
                                        outputTokens = finalUsage.outputTokens,
                                        totalTokens = finalUsage.totalTokens
                                    )
                                }
                                val mergedInput = if (finalUsage != null) {
                                    (continueTargetMessage?.inputTokens ?: 0) + finalUsage.inputTokens
                                } else {
                                    continueTargetMessage?.inputTokens
                                }
                                val mergedOutput = if (finalUsage != null) {
                                    (continueTargetMessage?.outputTokens ?: 0) + finalUsage.outputTokens
                                } else {
                                    continueTargetMessage?.outputTokens
                                }
                                val mergedTotal = if (finalUsage != null) {
                                    (continueTargetMessage?.totalTokens ?: 0) + finalUsage.totalTokens
                                } else {
                                    continueTargetMessage?.totalTokens
                                }
                                val savedThinkingText = reasoningAccum.toString().trim().takeIf { it.isNotEmpty() }
                                val savedThinkingSec = currentThinkingSec().takeIf { it > 0 }
                                val finalizedMetadataJson = buildNonSecretMetadataJson(
                                    providerId = activeProvider.id,
                                    modelId = activeModel,
                                    protocol = activeProvider.protocol,
                                    includedMessages = activeContextBuild.includedCount,
                                    omittedMessages = activeContextBuild.omittedCount,
                                    attachmentCount = attachments.size,
                                    fallbackNotices = fallbackNotices,
                                    thinkingText = savedThinkingText,
                                    thinkingSeconds = savedThinkingSec
                                )
                                val assistantMsg = MessageEntity(
                                    id = assistantMsgId,
                                    sessionId = sessionId,
                                    role = "assistant",
                                    content = finalText,
                                    isError = false,
                                    status = MessageStatus.COMPLETED,
                                    providerId = activeProvider.id,
                                    modelId = activeModel,
                                    inputTokens = mergedInput,
                                    outputTokens = mergedOutput,
                                    totalTokens = mergedTotal,
                                    requestMetadataJson = finalizedMetadataJson,
                                    createdAt = assistantCreatedAt
                                )
                                store.upsertMessage(assistantMsg)
                                refreshSessionStats(sessionId, triggerUserMessage.content)
                                emit(SessionStreamUpdate.Finished(assistantMsg, finalUsage))
                                finalized = true
                            }
                        }
                        is ChatStreamEvent.Error -> {
                            streamError = ev.error
                        }
                    }
                }

                if (!finalized) {
                    val err = streamError ?: ProviderError(ProviderErrorType.NETWORK_ERROR, "Connection closed unexpectedly. The stream ended before the model finished (network/VPN drop, proxy limit or server restart). Text received so far was kept.")
                    val failedKey = currentKey
                    if (failedKey != null) {
                        attemptedKeyIds.add(failedKey.id)
                        store.upsertApiKeyMetadata(keySelectionManager.applyFailureMetadata(failedKey, err))
                    }

                    // Automatic same-provider key switch then cross-provider fallbackOrder switch ONLY before emitting output
                    // and ONLY on limit/quota errors (never 400, 401, or cancellation).
                    if (accumulated.isEmpty() && autoFallbackEnabled && err.isLimitOrQuotaError()) {
                        var switched = false
                        if (failedKey != null) {
                            val sameProviderNext = keySelectionManager.selectNextFallbackKey(
                                keys = activeKeys,
                                failedKey = failedKey,
                                error = err,
                                autoFallbackEnabled = autoFallbackEnabled,
                                attemptedKeyIds = attemptedKeyIds,
                                providerName = activeProvider.name,
                                rawFailedKey = rawKey
                            )
                            if (sameProviderNext.selectedKey != null) {
                                val notice = sameProviderNext.fallbackNotice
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
                                emit(SessionStreamUpdate.FallbackNotice(notice))
                                activeMetadataJson = buildNonSecretMetadataJson(
                                    providerId = activeProvider.id,
                                    modelId = activeModel,
                                    protocol = activeProvider.protocol,
                                    includedMessages = activeContextBuild.includedCount,
                                    omittedMessages = activeContextBuild.omittedCount,
                                    attachmentCount = attachments.size,
                                    fallbackNotices = fallbackNotices
                                )
                                currentKey = sameProviderNext.selectedKey
                                switched = true
                            }
                        }

                        if (!switched) {
                            val prevProviderName = activeProvider.name
                            val prevProviderId = activeProvider.id
                            for (nextIdx in (activeCandidateIndex + 1) until candidatePairs.size) {
                                val (ok, _) = selectTargetAt(nextIdx)
                                if (!ok) continue
                                val nextKey = if (activeKeys.isEmpty()) {
                                    if (!activeRequiresKey) null else continue
                                } else {
                                    val sel = keySelectionManager.selectInitialKey(activeKeys, null, attemptedKeyIds)
                                    sel.selectedKey ?: continue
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
                                emit(SessionStreamUpdate.FallbackNotice(notice))
                                activeMetadataJson = buildNonSecretMetadataJson(
                                    providerId = activeProvider.id,
                                    modelId = activeModel,
                                    protocol = activeProvider.protocol,
                                    includedMessages = activeContextBuild.includedCount,
                                    omittedMessages = activeContextBuild.omittedCount,
                                    attachmentCount = attachments.size,
                                    fallbackNotices = fallbackNotices
                                )
                                currentKey = nextKey
                                switched = true
                                break
                            }
                        }

                        if (switched) continue
                    }

                    val cleanErrorMsg = com.atoncode.app.core.ai.ProviderErrorClassifier.sanitizeErrorString(
                        err.message,
                        "${err.type.userTitle}."
                    )
                    val errMsg = finalizeAssistantError(
                        messageId = assistantMsgId,
                        sessionId = sessionId,
                        providerId = activeProvider.id,
                        modelId = activeModel,
                        partialContent = existingPrefix + accumulated.toString(),
                        errorMessage = cleanErrorMsg,
                        errorType = err.type.name,
                        usage = streamUsage,
                        metadataJson = activeMetadataJson,
                        createdAt = assistantCreatedAt
                    )
                    refreshSessionStats(sessionId, triggerUserMessage.content)
                    emit(SessionStreamUpdate.Failed(cleanErrorMsg))
                    emit(SessionStreamUpdate.Finished(errMsg, streamUsage))
                    finalized = true
                }
            }
        } catch (ce: CancellationException) {
            if (!finalized) {
                withContext(NonCancellable) {
                    val preserved = existingPrefix + accumulated.toString()
                    val stoppedMsg = MessageEntity(
                        id = assistantMsgId,
                        sessionId = sessionId,
                        role = "assistant",
                        content = preserved.ifBlank { "Generation stopped." },
                        isError = false,
                        status = MessageStatus.STOPPED,
                        providerId = activeProvider.id,
                        modelId = activeModel,
                        inputTokens = continueTargetMessage?.inputTokens,
                        outputTokens = continueTargetMessage?.outputTokens,
                        totalTokens = continueTargetMessage?.totalTokens,
                        requestMetadataJson = activeMetadataJson,
                        createdAt = assistantCreatedAt
                    )
                    store.upsertMessage(stoppedMsg)
                    refreshSessionStats(sessionId, triggerUserMessage.content)
                }
            }
            throw ce
        }
    }

    private suspend fun insertErrorAssistantMessage(
        sessionId: String,
        providerId: String?,
        modelId: String?,
        errorMessage: String,
        errorType: String,
        timestamp: Long
    ): MessageEntity {
        val msg = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = "assistant",
            content = errorMessage,
            isError = true,
            status = MessageStatus.ERROR,
            providerId = providerId,
            modelId = modelId,
            errorMessage = errorMessage,
            errorType = errorType,
            createdAt = timestamp
        )
        store.upsertMessage(msg)
        return msg
    }

    private suspend fun finalizeAssistantError(
        messageId: String,
        sessionId: String,
        providerId: String?,
        modelId: String?,
        partialContent: String,
        errorMessage: String,
        errorType: String,
        usage: TokenUsage?,
        metadataJson: String,
        createdAt: Long
    ): MessageEntity {
        val finalContent = if (partialContent.isNotBlank()) partialContent else errorMessage
        val msg = MessageEntity(
            id = messageId,
            sessionId = sessionId,
            role = "assistant",
            content = finalContent,
            isError = true,
            status = MessageStatus.ERROR,
            providerId = providerId,
            modelId = modelId,
            errorMessage = errorMessage,
            errorType = errorType,
            inputTokens = usage?.inputTokens,
            outputTokens = usage?.outputTokens,
            totalTokens = usage?.totalTokens,
            requestMetadataJson = metadataJson,
            createdAt = createdAt
        )
        store.upsertMessage(msg)
        return msg
    }

    private suspend fun refreshSessionStats(sessionId: String, summarySeed: String) {
        val latest = store.getSession(sessionId) ?: return
        val messages = store.getMessagesForSession(sessionId)
        store.upsertSession(
            latest.copy(
                messageCount = messages.size,
                lastActivitySummary = summarySeed.take(80).ifBlank { latest.lastActivitySummary },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun buildSystemPrompt(
        session: SessionEntity,
        language: AiResponseLanguage = AiResponseLanguage.AUTO
    ): String = AgentPromptBuilder.buildChatSystemPrompt(
        agentMode = session.agentMode,
        projectName = session.projectName,
        language = language
    )

    private fun formatAttachmentSummary(attachments: List<ChatImageAttachment>): String? {
        if (attachments.isEmpty()) return null
        val names = attachments.joinToString(", ") { it.displayName }
        return "${attachments.size} image${if (attachments.size == 1) "" else "s"}: $names"
    }

    private data class KeySelectionOutcomeCompat(
        val key: ApiKeyMetadataEntity?,
        val valid: Boolean
    )

    private fun buildNonSecretMetadataJson(
        providerId: String,
        modelId: String,
        protocol: String,
        includedMessages: Int,
        omittedMessages: Int,
        attachmentCount: Int,
        fallbackNotices: List<String> = emptyList(),
        thinkingText: String? = null,
        thinkingSeconds: Int? = null
    ): String {
        val obj = buildJsonObject {
            put("providerId", providerId)
            put("modelId", modelId)
            put("protocol", protocol)
            put("contextMessages", includedMessages)
            put("omittedMessages", omittedMessages)
            put("attachments", attachmentCount)
            if (fallbackNotices.isNotEmpty()) {
                put("fallbackNotices", JsonArray(fallbackNotices.map { JsonPrimitive(it) }))
            }
            if (!thinkingText.isNullOrBlank()) {
                put("thinkingText", thinkingText)
            }
            if (thinkingSeconds != null && thinkingSeconds > 0) {
                put("thinkingSeconds", thinkingSeconds)
            }
        }
        return obj.toString()
    }
}