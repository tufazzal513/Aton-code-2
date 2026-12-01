package com.example

import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.feature.chat.ModelEntry
import com.atoncode.app.feature.chat.ModelSelectionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelSelectionHelperTest {

    private fun provider(
        id: String,
        name: String = id,
        baseUrl: String = "https://api.example.com/v1",
        isEnabled: Boolean = true,
        isLocal: Boolean = false,
        allowInsecureHttp: Boolean = false,
        status: String = ConnectionStatus.CONFIGURED.name,
        defaultModelId: String = "",
        customModelId: String = ""
    ) = ProviderEntity(
        id = id,
        name = name,
        category = "Custom",
        baseUrl = baseUrl,
        protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS.name,
        defaultModelId = defaultModelId,
        customModelId = customModelId,
        isEnabled = isEnabled,
        isLocal = isLocal,
        allowInsecureHttp = allowInsecureHttp,
        connectionStatus = status
    )

    private fun key(
        id: String,
        providerId: String,
        isEnabled: Boolean = true,
        isDefault: Boolean = false,
        createdAt: Long = 100L
    ) = ApiKeyMetadataEntity(
        id = id,
        providerId = providerId,
        label = id,
        maskedPreview = "sk-••••1234",
        isEnabled = isEnabled,
        isDefault = isDefault,
        createdAt = createdAt
    )

    private fun model(
        providerId: String,
        modelId: String,
        isCustom: Boolean = false
    ) = ModelEntity(
        id = "${providerId}_$modelId",
        providerId = providerId,
        modelId = modelId,
        displayName = modelId,
        isCustom = isCustom
    )

    @Test
    fun `filterEnabledProviders excludes unconfigured, disabled, invalid url, and keyless remote providers`() {
        val providers = listOf(
            provider("ok", "Valid Provider"),
            provider("unconf", "Unconfigured", status = ConnectionStatus.UNCONFIGURED.name),
            provider("off", "Disabled", isEnabled = false),
            provider("badurl", "Bad URL", baseUrl = ""),
            provider("http_blocked", "Insecure HTTP", baseUrl = "http://remote.example.com/v1", allowInsecureHttp = false),
            provider("nokeys", "No Keys"),
            provider("disabled_key", "Only Disabled Key"),
            provider("ollama", "Ollama", baseUrl = "http://127.0.0.1:11434", isLocal = true, allowInsecureHttp = true)
        )
        val keys = listOf(
            key("k_ok", "ok", isEnabled = true, isDefault = true),
            key("k_unconf", "unconf", isEnabled = true),
            key("k_off", "off", isEnabled = true),
            key("k_bad", "badurl", isEnabled = true),
            key("k_http", "http_blocked", isEnabled = true),
            key("k_dis", "disabled_key", isEnabled = false)
        )

        val enabled = ModelSelectionHelper.filterEnabledProviders(providers, keys)
        assertEquals(listOf("ollama", "ok"), enabled.map { it.id })
    }

    @Test
    fun `buildCombinedModels keeps same modelId across different providers and includes manual models`() {
        val enabled = listOf(
            provider("p1", "wusrouter.com", customModelId = "claude-opus-4-6"),
            provider("p2", "OpenRouter", defaultModelId = "manual-only-model")
        )
        val cached = listOf(
            model("p1", "claude-opus-4-6"),
            model("p1", "claude-sonnet-4-6"),
            model("p2", "claude-opus-4-6"),
            model("disabled_provider", "hidden-model")
        )

        val combined = ModelSelectionHelper.buildCombinedModels(enabled, cached)
        assertEquals(4, combined.size)
        assertEquals(2, combined.count { it.modelId == "claude-opus-4-6" })
        assertTrue(combined.any { it.providerId == "p1" && it.modelId == "claude-opus-4-6" })
        assertTrue(combined.any { it.providerId == "p2" && it.modelId == "claude-opus-4-6" })
        assertTrue(combined.any { it.providerId == "p2" && it.modelId == "manual-only-model" })
        assertTrue(combined.none { it.providerId == "disabled_provider" })
    }

    @Test
    fun `filterModels matches live by both modelId and providerName`() {
        val entries = listOf(
            ModelEntry("custom-wusrouter-com", "wusrouter.com", "claude-opus-4-6"),
            ModelEntry("openrouter", "OpenRouter", "deepseek/deepseek-chat"),
            ModelEntry("groq", "Groq", "llama-3.3-70b")
        )

        assertEquals(
            listOf("claude-opus-4-6"),
            ModelSelectionHelper.filterModels(entries, "opus").map { it.modelId }
        )
        assertEquals(
            listOf("deepseek/deepseek-chat"),
            ModelSelectionHelper.filterModels(entries, "openrouter").map { it.modelId }
        )
        assertEquals(
            listOf("claude-opus-4-6"),
            ModelSelectionHelper.filterModels(entries, "wusrouter").map { it.modelId }
        )
        assertEquals(3, ModelSelectionHelper.filterModels(entries, "   ").size)
    }

    @Test
    fun `resolveModelForProviderChip prefers lastModelPerProvider and falls back to first model`() {
        val p1 = provider("p1", "Provider 1", defaultModelId = "fallback-default")
        val p2 = provider("p2", "Provider 2", defaultModelId = "p2-default")
        val all = listOf(
            ModelEntry("p1", "Provider 1", "alpha-first"),
            ModelEntry("p1", "Provider 1", "zeta-remembered")
        )

        val chosenP1 = ModelSelectionHelper.resolveModelForProviderChip(
            provider = p1,
            allModels = all,
            lastModelPerProvider = mapOf("p1" to "zeta-remembered")
        )
        assertEquals("zeta-remembered", chosenP1)

        val fallbackFirstP1 = ModelSelectionHelper.resolveModelForProviderChip(
            provider = p1,
            allModels = all,
            lastModelPerProvider = emptyMap()
        )
        assertEquals("alpha-first", fallbackFirstP1)

        val fallbackDefaultP2 = ModelSelectionHelper.resolveModelForProviderChip(
            provider = p2,
            allModels = all,
            lastModelPerProvider = emptyMap()
        )
        assertEquals("p2-default", fallbackDefaultP2)
    }

    @Test
    fun `resolveApiKeyIdForProvider preserves current key on same provider and uses primary default on switch`() {
        val keys = listOf(
            key("k_p1_primary", "p1", isEnabled = true, isDefault = true, createdAt = 1L),
            key("k_p1_alt", "p1", isEnabled = true, isDefault = false, createdAt = 2L),
            key("k_p2_backup", "p2", isEnabled = true, isDefault = false, createdAt = 1L),
            key("k_p2_primary", "p2", isEnabled = true, isDefault = true, createdAt = 2L)
        )

        val sameProvider = ModelSelectionHelper.resolveApiKeyIdForProvider(
            providerId = "p1",
            currentSessionProviderId = "p1",
            currentPreferredKeyId = "k_p1_alt",
            apiKeys = keys
        )
        assertEquals("k_p1_alt", sameProvider)

        val switchedProvider = ModelSelectionHelper.resolveApiKeyIdForProvider(
            providerId = "p2",
            currentSessionProviderId = "p1",
            currentPreferredKeyId = "k_p1_alt",
            apiKeys = keys
        )
        assertEquals("k_p2_primary", switchedProvider)
    }
}
