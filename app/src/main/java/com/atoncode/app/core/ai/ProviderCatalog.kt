package com.atoncode.app.core.ai

import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ProviderPreset

object ProviderCatalog {

    const val CUSTOM_OPENAI_PRESET_ID = "custom_openai"
    const val CUSTOM_ANTHROPIC_PRESET_ID = "custom_anthropic"

    val allPresets: List<ProviderPreset> = listOf(
        ProviderPreset(
            id = "openai",
            name = "OpenAI",
            category = "Frontier",
            baseUrl = "https://api.openai.com/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportedProtocols = listOf(ApiProtocol.OPENAI_CHAT_COMPLETIONS, ApiProtocol.OPENAI_RESPONSES),
            supportsModelDiscovery = true,
            capabilitiesNotes = "Supports Chat Completions (/chat/completions), Responses API (/responses), /models discovery, streaming SSE, and tool calling."
        ),
        ProviderPreset(
            id = "anthropic",
            name = "Anthropic",
            category = "Frontier",
            baseUrl = "https://api.anthropic.com",
            protocol = ApiProtocol.ANTHROPIC_MESSAGES,
            supportsModelDiscovery = true,
            capabilitiesNotes = "Uses x-api-key + anthropic-version headers, /v1/messages SSE streaming, tool_use, and /v1/models discovery."
        ),
        ProviderPreset(
            id = "gemini",
            name = "Google Gemini",
            category = "Frontier",
            baseUrl = "https://generativelanguage.googleapis.com",
            protocol = ApiProtocol.GOOGLE_GEMINI,
            supportsModelDiscovery = true,
            capabilitiesNotes = "Uses x-goog-api-key header, /v1beta/models discovery, generateContent / streamGenerateContent SSE, and functionDeclarations."
        ),
        ProviderPreset(
            id = "openrouter",
            name = "OpenRouter",
            category = "Aggregator",
            baseUrl = "https://openrouter.ai/api/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = true,
            capabilitiesNotes = "OpenAI-compatible aggregator; /models returns context_length and parameter capability metadata."
        ),
        ProviderPreset(
            id = "groq",
            name = "Groq",
            category = "Fast Inference",
            baseUrl = "https://api.groq.com/openai/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = true,
            capabilitiesNotes = "OpenAI-compatible endpoint with /models discovery, SSE streaming, and tool calling."
        ),
        ProviderPreset(
            id = "deepseek",
            name = "DeepSeek",
            category = "Frontier",
            baseUrl = "https://api.deepseek.com/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = true,
            capabilitiesNotes = "OpenAI-compatible endpoint; reasoning models may emit reasoning_content deltas during streaming."
        ),
        ProviderPreset(
            id = "mistral",
            name = "Mistral",
            category = "Frontier",
            baseUrl = "https://api.mistral.ai/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = true,
            capabilitiesNotes = "OpenAI-compatible /v1/models and /v1/chat/completions with streaming and function calling."
        ),
        ProviderPreset(
            id = "xai",
            name = "xAI",
            category = "Frontier",
            baseUrl = "https://api.x.ai/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = true,
            capabilitiesNotes = "OpenAI-compatible Grok API with /models discovery, streaming, and tool calling."
        ),
        ProviderPreset(
            id = "together",
            name = "Together AI",
            category = "Inference",
            baseUrl = "https://api.together.xyz/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = true,
            capabilitiesNotes = "OpenAI-compatible inference API; tool calling support varies by hosted model."
        ),
        ProviderPreset(
            id = "cerebras",
            name = "Cerebras",
            category = "Fast Inference",
            baseUrl = "https://api.cerebras.ai/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = true,
            capabilitiesNotes = "OpenAI-compatible high-speed inference API with /models discovery and streaming."
        ),
        ProviderPreset(
            id = "fireworks",
            name = "Fireworks AI",
            category = "Inference",
            baseUrl = "https://api.fireworks.ai/inference/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = true,
            capabilitiesNotes = "OpenAI-compatible /inference/v1 endpoint; supports /models discovery and streaming."
        ),
        ProviderPreset(
            id = "perplexity",
            name = "Perplexity",
            category = "Search AI",
            baseUrl = "https://api.perplexity.ai",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = false,
            supportsToolCalling = false,
            capabilitiesNotes = "Perplexity Sonar API does not publish a /models discovery endpoint; enter model IDs manually (e.g. sonar, sonar-pro). Tool calling is not generally supported."
        ),
        ProviderPreset(
            id = "huggingface",
            name = "Hugging Face Inference",
            category = "Inference",
            baseUrl = "https://router.huggingface.co/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = true,
            capabilitiesNotes = "Hugging Face OpenAI-compatible router; streaming and tool calling depend on the target model/provider."
        ),
        ProviderPreset(
            id = "ollama",
            name = "Ollama",
            category = "Local Server",
            baseUrl = "http://127.0.0.1:11434",
            protocol = ApiProtocol.OLLAMA_LOCAL,
            supportedProtocols = listOf(ApiProtocol.OLLAMA_LOCAL, ApiProtocol.OPENAI_CHAT_COMPLETIONS),
            supportsModelDiscovery = true,
            isLocal = true,
            requiresApiKey = false,
            capabilitiesNotes = "Connects to local/LAN Ollama server via /api/tags and /api/chat. Local HTTP permitted only for trusted servers."
        ),
        ProviderPreset(
            id = "lmstudio",
            name = "LM Studio",
            category = "Local Server",
            baseUrl = "http://127.0.0.1:1234/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportsModelDiscovery = true,
            isLocal = true,
            requiresApiKey = false,
            capabilitiesNotes = "Connects to local/LAN LM Studio OpenAI-compatible server. Tool calling depends on the loaded GGUF/MLX model."
        ),
        ProviderPreset(
            id = CUSTOM_OPENAI_PRESET_ID,
            name = "Custom OpenAI-Compatible",
            category = "Custom",
            baseUrl = "https://",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            supportedProtocols = listOf(ApiProtocol.OPENAI_CHAT_COMPLETIONS, ApiProtocol.OPENAI_RESPONSES),
            supportsModelDiscovery = true,
            isCustom = true,
            requiresApiKey = false,
            capabilitiesNotes = "Connects to any OpenAI Chat Completions or Responses API compatible endpoint with optional custom headers."
        ),
        ProviderPreset(
            id = CUSTOM_ANTHROPIC_PRESET_ID,
            name = "Custom Anthropic-Compatible",
            category = "Custom",
            baseUrl = "https://",
            protocol = ApiProtocol.ANTHROPIC_MESSAGES,
            supportedProtocols = listOf(ApiProtocol.ANTHROPIC_MESSAGES),
            supportsModelDiscovery = true,
            isCustom = true,
            requiresApiKey = false,
            capabilitiesNotes = "Connects to any Anthropic Messages API compatible proxy or server with optional custom headers."
        )
    )

    val categories: List<String> = listOf(
        "All", "Frontier", "Fast Inference", "Inference", "Aggregator", "Search AI", "Local Server", "Custom"
    )

    fun findPreset(id: String): ProviderPreset? = allPresets.firstOrNull { it.id == id }
}
