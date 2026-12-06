package com.atoncode.app.core.ai

import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.ReasoningEffort
import kotlinx.serialization.json.JsonObject

enum class ProviderErrorType(val connectionStatus: ConnectionStatus, val userTitle: String) {
    INVALID_API_KEY(ConnectionStatus.INVALID_API_KEY, "Invalid API key"),
    EXPIRED_API_KEY(ConnectionStatus.INVALID_API_KEY, "Expired API key"),
    FORBIDDEN(ConnectionStatus.INVALID_API_KEY, "Access forbidden"),
    BAD_REQUEST(ConnectionStatus.ENDPOINT_ERROR, "Invalid request"),
    MODEL_UNAVAILABLE(ConnectionStatus.MODEL_UNAVAILABLE, "Model unavailable"),
    ENDPOINT_ERROR(ConnectionStatus.ENDPOINT_ERROR, "Endpoint error"),
    TIMEOUT(ConnectionStatus.NETWORK_ERROR, "Request timed out"),
    PAYLOAD_TOO_LARGE(ConnectionStatus.ERROR, "Payload too large"),
    RATE_LIMITED(ConnectionStatus.RATE_LIMITED, "Rate limited"),
    QUOTA_EXCEEDED(ConnectionStatus.QUOTA_EXCEEDED, "Quota exceeded"),
    TEMPORARY_RESTRICTION(ConnectionStatus.RATE_LIMITED, "Temporary provider restriction"),
    SERVER_ERROR(ConnectionStatus.ERROR, "Provider server error"),
    DNS_ERROR(ConnectionStatus.NETWORK_ERROR, "DNS lookup failed"),
    SSL_ERROR(ConnectionStatus.NETWORK_ERROR, "TLS/SSL handshake failed"),
    MALFORMED_JSON(ConnectionStatus.ENDPOINT_ERROR, "Malformed JSON response"),
    UNSUPPORTED_PROTOCOL(ConnectionStatus.UNSUPPORTED_PROTOCOL, "Unsupported protocol"),
    UNSUPPORTED_STREAMING(ConnectionStatus.UNSUPPORTED_PROTOCOL, "Streaming unsupported"),
    UNSUPPORTED_TOOL_CALLING(ConnectionStatus.UNSUPPORTED_PROTOCOL, "Tool calling unsupported"),
    NETWORK_ERROR(ConnectionStatus.NETWORK_ERROR, "Network error"),
    UNKNOWN(ConnectionStatus.ERROR, "Provider error");

    val isEligibleForKeyFallback: Boolean
        get() = this == RATE_LIMITED || this == QUOTA_EXCEEDED || this == TEMPORARY_RESTRICTION
}

data class ProviderError(
    val type: ProviderErrorType,
    val message: String,
    val httpCode: Int? = null,
    val retryAfterSeconds: Long? = null
) {
    val isEligibleForKeyFallback: Boolean get() = type.isEligibleForKeyFallback

    fun isLimitOrQuotaError(): Boolean {
        if (httpCode == 400 || httpCode == 401) return false
        if (isEligibleForKeyFallback || httpCode == 429 || httpCode == 402) return true
        val lower = message.lowercase()
        return lower.contains("quota") ||
            lower.contains("rate limit") ||
            lower.contains("rate_limit") ||
            lower.contains("insufficient")
    }
}

data class ProviderCapabilities(
    val supportsText: Boolean = true,
    val supportsStreaming: Boolean = true,
    val supportsImageInput: Boolean? = null,
    val supportsToolCalling: Boolean = true,
    val supportsStructuredOutput: Boolean? = null,
    val supportsModelDiscovery: Boolean = true,
    val notes: String = ""
)

data class DiscoveredModel(
    val modelId: String,
    val displayName: String,
    val contextWindow: Int? = null,
    val supportsText: Boolean = true,
    val supportsStreaming: Boolean? = null,
    val supportsImageInput: Boolean? = null,
    val supportsToolCalling: Boolean? = null,
    val supportsStructuredOutput: Boolean? = null,
    val isManual: Boolean = false
)

data class TokenUsage(
    val inputTokens: Int,
    val outputTokens: Int,
    val totalTokens: Int,
    val modelId: String,
    val providerId: String,
    val costUsd: Double? = null
)

data class ProviderToolDefinition(
    val name: String,
    val description: String,
    val parametersSchema: JsonObject
)

data class ProviderToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class ChatImageAttachment(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val base64Data: String,
    val sizeBytes: Long,
    val localUriString: String? = null
)

data class ProviderChatMessage(
    val role: String, // "system", "user", "assistant", "tool"
    val content: String,
    val attachments: List<ChatImageAttachment> = emptyList(),
    val toolCalls: List<ProviderToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null
)

data class ChatCompletionRequest(
    val modelId: String,
    val messages: List<ProviderChatMessage>,
    val systemPrompt: String? = null,
    val tools: List<ProviderToolDefinition> = emptyList(),
    val stream: Boolean = true,
    val temperature: Double? = null,
    val maxTokens: Int? = null,
    /**
     * User-selected reasoning depth. `null` and [ReasoningEffort.AUTO] both mean
     * "do not send any thinking/reasoning parameter", so non-reasoning models keep working.
     */
    val reasoningEffort: ReasoningEffort? = null
) {
    /** Effort to actually send on the wire; `AUTO` is omitted entirely. */
    val effectiveReasoningEffort: ReasoningEffort?
        get() = reasoningEffort?.takeIf { it != ReasoningEffort.AUTO }

    /**
     * Token budget hinted to providers that take an explicit thinking budget
     * (Anthropic `thinking.budget_tokens`, Gemini `thinkingConfig.thinkingBudget`).
     */
    val thinkingBudgetTokens: Int?
        get() = when (effectiveReasoningEffort) {
            ReasoningEffort.LOW -> 1_024
            ReasoningEffort.MEDIUM -> 4_096
            ReasoningEffort.HIGH -> 16_384
            else -> null
        }
}

sealed interface ChatStreamEvent {
    data class TextDelta(val text: String) : ChatStreamEvent
    data class ReasoningDelta(val text: String) : ChatStreamEvent
    data class ToolCallDelta(val index: Int, val id: String?, val name: String?, val argumentsDelta: String) : ChatStreamEvent
    data class Usage(val usage: TokenUsage) : ChatStreamEvent
    data class Completed(
        val fullText: String,
        val toolCalls: List<ProviderToolCall> = emptyList(),
        val usage: TokenUsage? = null,
        val finishReason: String? = null
    ) : ChatStreamEvent
    data class Error(val error: ProviderError) : ChatStreamEvent
}

data class ProviderConnectionResult(
    val status: ConnectionStatus,
    val message: String,
    val error: ProviderError? = null,
    val discoveredModelsCount: Int? = null,
    val latencyMs: Long? = null,
    val detectedCapabilities: ProviderCapabilities? = null
)

interface AiProviderAdapter {
    val supportedProtocols: List<ApiProtocol>
    fun capabilities(provider: com.atoncode.app.core.database.ProviderEntity): ProviderCapabilities
    suspend fun testConnection(
        provider: com.atoncode.app.core.database.ProviderEntity,
        apiKey: String?
    ): ProviderConnectionResult

    suspend fun discoverModels(
        provider: com.atoncode.app.core.database.ProviderEntity,
        apiKey: String?
    ): Result<List<DiscoveredModel>>

    suspend fun completeChat(
        provider: com.atoncode.app.core.database.ProviderEntity,
        apiKey: String?,
        request: ChatCompletionRequest
    ): Result<ChatStreamEvent.Completed>

    fun streamChat(
        provider: com.atoncode.app.core.database.ProviderEntity,
        apiKey: String?,
        request: ChatCompletionRequest
    ): kotlinx.coroutines.flow.Flow<ChatStreamEvent>
}
