package com.atoncode.app.core.ai

import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.domain.model.ApiProtocol

class ProviderAdapterRegistry(
    httpClient: StreamingHttpClient = StreamingHttpClient()
) {
    val openAiAdapter = OpenAiCompatibleAdapter(httpClient)
    val anthropicAdapter = AnthropicAdapter(httpClient)
    val geminiAdapter = GeminiAdapter(httpClient)
    val ollamaAdapter = OllamaAdapter(httpClient)

    fun adapterFor(protocol: ApiProtocol): AiProviderAdapter? = when (protocol) {
        ApiProtocol.OPENAI_CHAT_COMPLETIONS,
        ApiProtocol.OPENAI_RESPONSES -> openAiAdapter
        ApiProtocol.ANTHROPIC_MESSAGES -> anthropicAdapter
        ApiProtocol.GOOGLE_GEMINI -> geminiAdapter
        ApiProtocol.OLLAMA_LOCAL -> ollamaAdapter
    }

    fun adapterFor(provider: ProviderEntity): AiProviderAdapter? {
        val protocol = runCatching { ApiProtocol.valueOf(provider.protocol) }.getOrNull() ?: return null
        return adapterFor(protocol)
    }
}
