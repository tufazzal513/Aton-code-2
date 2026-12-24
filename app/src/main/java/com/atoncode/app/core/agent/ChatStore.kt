package com.atoncode.app.core.agent

import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.domain.model.AiResponseLanguage
import com.atoncode.app.domain.model.FallbackModelTarget

/**
 * Persistence contract for chat sessions, messages, providers, keys and models.
 *
 * Lives in `core/agent` so the AI Agent Engine does not depend on `data`;
 * the Room-backed implementation is `data.repository.RoomChatStore`.
 */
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
