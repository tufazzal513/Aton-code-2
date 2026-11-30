package com.example

import com.atoncode.app.core.ai.AnthropicAdapter
import com.atoncode.app.core.ai.ApiKeySelectionManager
import com.atoncode.app.core.ai.ChatCompletionRequest
import com.atoncode.app.core.ai.ChatStreamEvent
import com.atoncode.app.core.ai.GeminiAdapter
import com.atoncode.app.core.ai.OllamaAdapter
import com.atoncode.app.core.ai.OpenAiCompatibleAdapter
import com.atoncode.app.core.ai.ProviderAdapterRegistry
import com.atoncode.app.core.ai.ProviderCatalog
import com.atoncode.app.core.ai.ProviderChatMessage
import com.atoncode.app.core.ai.ProviderError
import com.atoncode.app.core.ai.ProviderErrorClassifier
import com.atoncode.app.core.ai.ProviderErrorType
import com.atoncode.app.core.ai.ProviderValidator
import com.atoncode.app.core.ai.StreamingHttpClient
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class Phase3ProviderEngineTest {

    private fun mockHttpClient(handler: (Request) -> Response): StreamingHttpClient {
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
        return StreamingHttpClient(client)
    }

    private fun jsonResponse(request: Request, code: Int, body: String, retryAfter: String? = null): Response {
        val builder = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
        if (retryAfter != null) {
            builder.header("Retry-After", retryAfter)
        }
        return builder.build()
    }

    private fun sseResponse(request: Request, sseBody: String): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", "text/event-stream")
            .body(sseBody.toResponseBody("text/event-stream; charset=utf-8".toMediaType()))
            .build()
    }

    private fun ndjsonResponse(request: Request, ndjsonBody: String): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", "application/x-ndjson")
            .body(ndjsonBody.toResponseBody("application/x-ndjson; charset=utf-8".toMediaType()))
            .build()
    }

    @Test
    fun `provider catalog defines all 17 supported providers`() {
        val ids = ProviderCatalog.allPresets.map { it.id }.toSet()
        assertEquals(17, ProviderCatalog.allPresets.size)
        val expected = setOf(
            "openai", "anthropic", "gemini", "openrouter", "groq", "deepseek", "mistral",
            "xai", "together", "cerebras", "fireworks", "perplexity", "huggingface",
            "ollama", "lmstudio", ProviderCatalog.CUSTOM_OPENAI_PRESET_ID, ProviderCatalog.CUSTOM_ANTHROPIC_PRESET_ID
        )
        assertEquals(expected, ids)
    }

    @Test
    fun `provider validator enforces https for remote hosts, permits local http, and rejects crlf header injection`() {
        val httpsOk = ProviderValidator.validateEndpoint("https://api.openai.com/v1/")
        assertTrue(httpsOk.isValid)
        assertEquals("https://api.openai.com/v1", httpsOk.normalizedUrl)

        val localHttpOk = ProviderValidator.validateEndpoint("http://127.0.0.1:11434")
        assertTrue(localHttpOk.isValid)
        assertTrue(localHttpOk.isLocalHost)
        assertNotNull(localHttpOk.securityWarning)

        val remoteHttpBlocked = ProviderValidator.validateEndpoint("http://api.example.com/v1", allowInsecureHttpForRemote = false)
        assertFalse(remoteHttpBlocked.isValid)

        val remoteHttpOptIn = ProviderValidator.validateEndpoint("http://api.example.com/v1", allowInsecureHttpForRemote = true)
        assertTrue(remoteHttpOptIn.isValid)

        assertTrue(ProviderValidator.parseCustomHeaders("X-Org: team\nX-Env: prod").isSuccess)
        assertTrue(ProviderValidator.parseCustomHeaders("{\"X-Org\":\"team\"}").isSuccess)
        assertTrue(ProviderValidator.parseCustomHeaders("{\"X-Evil\":\"val\\r\\nInjected: bad\"}").isFailure)
        assertTrue(ProviderValidator.parseCustomHeaders("X-Evil: val\u0000bad").isFailure)

        val noModelConfig = ProviderValidator.validateProviderConfig(
            name = "Perplexity",
            baseUrl = "https://api.perplexity.ai",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
            defaultModelId = "",
            customModelId = "",
            supportsModelDiscovery = false,
            allowInsecureHttp = false,
            customHeadersInput = ""
        )
        assertFalse(noModelConfig.isValid)
    }

    @Test
    fun `error classifier distinguishes auth, rate limit, quota, model unavailable, and network failures`() {
        val invalidKey = ProviderErrorClassifier.classifyHttpError(401, """{"error":{"message":"Incorrect API key provided"}}""")
        assertEquals(ProviderErrorType.INVALID_API_KEY, invalidKey.type)
        assertFalse(invalidKey.isEligibleForKeyFallback)

        val rateLimit = ProviderErrorClassifier.classifyHttpError(429, """{"error":{"message":"Too many requests"}}""", retryAfterHeader = "45")
        assertEquals(ProviderErrorType.RATE_LIMITED, rateLimit.type)
        assertEquals(45L, rateLimit.retryAfterSeconds)
        assertTrue(rateLimit.isEligibleForKeyFallback)

        val quota = ProviderErrorClassifier.classifyHttpError(429, """{"error":{"code":"insufficient_quota","message":"You exceeded your current quota"}}""")
        assertEquals(ProviderErrorType.QUOTA_EXCEEDED, quota.type)
        assertTrue(quota.isEligibleForKeyFallback)

        val missingModel = ProviderErrorClassifier.classifyHttpError(404, """{"error":{"message":"The model foo does not exist"}}""")
        assertEquals(ProviderErrorType.MODEL_UNAVAILABLE, missingModel.type)

        assertEquals(ProviderErrorType.TIMEOUT, ProviderErrorClassifier.classifyThrowable(SocketTimeoutException()).type)
        assertEquals(ProviderErrorType.DNS_ERROR, ProviderErrorClassifier.classifyThrowable(UnknownHostException()).type)
        assertEquals(ProviderErrorType.SSL_ERROR, ProviderErrorClassifier.classifyThrowable(SSLException("bad cert")).type)
    }

    @Test
    fun `api key selection manager falls back on rate limit within same provider and blocks auth fallback and loops`() {
        var nowMs = 10_000L
        val manager = ApiKeySelectionManager(clockMs = { nowMs })
        val key1 = ApiKeyMetadataEntity("k1", "openai", "Primary", "sk-1••••1111", isEnabled = true, isDefault = true)
        val key2 = ApiKeyMetadataEntity("k2", "openai", "Backup", "sk-2••••2222", isEnabled = true, isDefault = false)
        val otherProviderKey = ApiKeyMetadataEntity("k3", "anthropic", "Anthropic", "sk-a••••3333", isEnabled = true, isDefault = true)
        val allKeys = listOf(key1, key2, otherProviderKey)

        // Initial selection honors default key for provider
        val first = manager.selectInitialKey(allKeys.filter { it.providerId == "openai" })
        assertEquals("k1", first.selectedKey?.id)

        // Fallback allowed on 429 rate limit within openai only
        val rateLimitErr = ProviderError(ProviderErrorType.RATE_LIMITED, "429", httpCode = 429, retryAfterSeconds = 30)
        val fallback = manager.selectNextFallbackKey(allKeys, key1, rateLimitErr, autoFallbackEnabled = true, attemptedKeyIds = setOf("k1"))
        assertEquals("k2", fallback.selectedKey?.id)
        assertTrue(fallback.fallbackNotice?.contains("Backup") == true)

        // No infinite loop once all provider keys attempted (never crosses to anthropic k3)
        val exhausted = manager.selectNextFallbackKey(allKeys, key2, rateLimitErr, autoFallbackEnabled = true, attemptedKeyIds = setOf("k1", "k2"))
        assertNull(exhausted.selectedKey)

        // 401 invalid API key never triggers fallback
        val authErr = ProviderError(ProviderErrorType.INVALID_API_KEY, "401", httpCode = 401)
        val authBlocked = manager.selectNextFallbackKey(allKeys, key1, authErr, autoFallbackEnabled = true, attemptedKeyIds = setOf("k1"))
        assertNull(authBlocked.selectedKey)

        // Disabled auto-fallback prevents switch even on 429
        val disabled = manager.selectNextFallbackKey(allKeys, key1, rateLimitErr, autoFallbackEnabled = false, attemptedKeyIds = setOf("k1"))
        assertNull(disabled.selectedKey)

        // Cooldown is applied until the next local day
        val cooled = manager.applyFailureMetadata(key1, rateLimitErr)
        assertEquals(manager.nextLocalMidnightMs(nowMs), cooled.cooldownUntilMs)
        assertTrue(cooled.cooldownUntilMs > nowMs)
        val skippedDuringCooldown = manager.selectInitialKey(listOf(cooled, key2))
        assertEquals("k2", skippedDuringCooldown.selectedKey?.id)
    }

    @Test
    fun `openai adapter handles models discovery, chat completions sse streaming, responses api, and usage`() = runTest {
        val capturedAuth = mutableListOf<String?>()
        val client = mockHttpClient { req ->
            capturedAuth.add(req.header("Authorization"))
            when {
                req.url.encodedPath.endsWith("/models") -> jsonResponse(
                    req,
                    200,
                    """{"data":[{"id":"gpt-4o","context_length":128000,"supported_parameters":["tools","response_format"],"architecture":{"modality":"text+image->text"}}]}"""
                )
                req.url.encodedPath.endsWith("/chat/completions") -> sseResponse(
                    req,
                    listOf(
                        """data: {"choices":[{"delta":{"content":"Hello "}}]}""",
                        "",
                        """data: {"choices":[{"delta":{"content":"world!"}}]}""",
                        "",
                        """data: {"choices":[],"usage":{"prompt_tokens":12,"completion_tokens":4,"total_tokens":16}}""",
                        "",
                        """data: [DONE]""",
                        ""
                    ).joinToString("\n")
                )
                req.url.encodedPath.endsWith("/responses") -> jsonResponse(
                    req,
                    200,
                    """{"output_text":"Responses OK","status":"completed","usage":{"input_tokens":5,"output_tokens":3,"total_tokens":8}}"""
                )
                else -> jsonResponse(req, 404, "{}")
            }
        }

        val adapter = OpenAiCompatibleAdapter(client)
        val provider = ProviderEntity(
            id = "openai",
            name = "OpenAI",
            category = "Frontier",
            baseUrl = "https://api.openai.com/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS.name
        )

        val conn = adapter.testConnection(provider, "test-secret")
        assertEquals(ConnectionStatus.CONNECTED, conn.status)
        assertEquals(1, conn.discoveredModelsCount)

        val models = adapter.discoverModels(provider, "test-secret").getOrThrow()
        assertEquals("gpt-4o", models.single().modelId)
        assertEquals(128000, models.single().contextWindow)
        assertEquals(true, models.single().supportsToolCalling)
        assertEquals(true, models.single().supportsImageInput)

        val events = adapter.streamChat(
            provider,
            "test-secret",
            ChatCompletionRequest("gpt-4o", listOf(ProviderChatMessage("user", "hi")), stream = true)
        ).toList()

        val completed = events.filterIsInstance<ChatStreamEvent.Completed>().single()
        assertEquals("Hello world!", completed.fullText)
        assertEquals(12, completed.usage?.inputTokens)
        assertEquals(4, completed.usage?.outputTokens)
        assertEquals(16, completed.usage?.totalTokens)

        val responsesProvider = provider.copy(protocol = ApiProtocol.OPENAI_RESPONSES.name)
        val respDone = adapter.completeChat(
            responsesProvider,
            "test-secret",
            ChatCompletionRequest("gpt-4o", listOf(ProviderChatMessage("user", "hi")), stream = false)
        ).getOrThrow()
        assertEquals("Responses OK", respDone.fullText)
        assertEquals(8, respDone.usage?.totalTokens)
        assertTrue(capturedAuth.all { it == "Bearer test-secret" })
    }

    @Test
    fun `anthropic adapter sends anthropic headers and streams messages sse with usage`() = runTest {
        var seenKeyHeader: String? = null
        var seenVersionHeader: String? = null
        val client = mockHttpClient { req ->
            seenKeyHeader = req.header("x-api-key")
            seenVersionHeader = req.header("anthropic-version")
            when {
                req.url.encodedPath.endsWith("/v1/models") -> jsonResponse(
                    req,
                    200,
                    """{"data":[{"id":"claude-3-7-sonnet-latest","display_name":"Claude 3.7 Sonnet"}]}"""
                )
                req.url.encodedPath.endsWith("/v1/messages") -> sseResponse(
                    req,
                    listOf(
                        "event: message_start",
                        """data: {"type":"message_start","message":{"usage":{"input_tokens":21}}}""",
                        "",
                        "event: content_block_delta",
                        """data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Claude reply"}}""",
                        "",
                        "event: message_delta",
                        """data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":9}}""",
                        "",
                        "event: message_stop",
                        """data: {"type":"message_stop"}""",
                        ""
                    ).joinToString("\n")
                )
                else -> jsonResponse(req, 404, "{}")
            }
        }

        val adapter = AnthropicAdapter(client)
        val provider = ProviderEntity(
            id = "anthropic",
            name = "Anthropic",
            category = "Frontier",
            baseUrl = "https://api.anthropic.com",
            protocol = ApiProtocol.ANTHROPIC_MESSAGES.name
        )

        val conn = adapter.testConnection(provider, "sk-ant-test")
        assertEquals(ConnectionStatus.CONNECTED, conn.status)
        assertEquals("sk-ant-test", seenKeyHeader)
        assertEquals("2023-06-01", seenVersionHeader)

        val events = adapter.streamChat(
            provider,
            "sk-ant-test",
            ChatCompletionRequest("claude-3-7-sonnet-latest", listOf(ProviderChatMessage("user", "hi")))
        ).toList()
        val done = events.filterIsInstance<ChatStreamEvent.Completed>().single()
        assertEquals("Claude reply", done.fullText)
        assertEquals(21, done.usage?.inputTokens)
        assertEquals(9, done.usage?.outputTokens)
        assertEquals(30, done.usage?.totalTokens)
    }

    @Test
    fun `gemini adapter discovers generateContent models and streams SSE usageMetadata`() = runTest {
        var seenGoogHeader: String? = null
        val client = mockHttpClient { req ->
            seenGoogHeader = req.header("x-goog-api-key")
            when {
                req.url.encodedPath.endsWith("/v1beta/models") -> jsonResponse(
                    req,
                    200,
                    """{"models":[{"name":"models/gemini-2.5-pro","displayName":"Gemini 2.5 Pro","inputTokenLimit":1048576,"supportedGenerationMethods":["generateContent","streamGenerateContent"]}]}"""
                )
                req.url.encodedPath.contains(":streamGenerateContent") -> sseResponse(
                    req,
                    listOf(
                        """data: {"candidates":[{"content":{"parts":[{"text":"Gemini "}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":10,"candidatesTokenCount":5,"totalTokenCount":15}}""",
                        "",
                        """data: {"candidates":[{"content":{"parts":[{"text":"stream"}]}}]}""",
                        ""
                    ).joinToString("\n")
                )
                else -> jsonResponse(req, 404, "{}")
            }
        }

        val adapter = GeminiAdapter(client)
        val provider = ProviderEntity(
            id = "gemini",
            name = "Google Gemini",
            category = "Frontier",
            baseUrl = "https://generativelanguage.googleapis.com",
            protocol = ApiProtocol.GOOGLE_GEMINI.name
        )

        val models = adapter.discoverModels(provider, "AIza-test").getOrThrow()
        assertEquals("gemini-2.5-pro", models.single().modelId)
        assertEquals("AIza-test", seenGoogHeader)

        val events = adapter.streamChat(
            provider,
            "AIza-test",
            ChatCompletionRequest("gemini-2.5-pro", listOf(ProviderChatMessage("user", "hello")))
        ).toList()
        val done = events.filterIsInstance<ChatStreamEvent.Completed>().single()
        assertEquals("Gemini stream", done.fullText)
        assertEquals(15, done.usage?.totalTokens)
    }

    @Test
    fun `ollama adapter discovers local tags and streams ndjson responses`() = runTest {
        val client = mockHttpClient { req ->
            when {
                req.url.encodedPath.endsWith("/api/tags") -> jsonResponse(
                    req,
                    200,
                    """{"models":[{"name":"qwen2.5-coder:7b"}]}"""
                )
                req.url.encodedPath.endsWith("/api/chat") -> ndjsonResponse(
                    req,
                    listOf(
                        """{"message":{"role":"assistant","content":"Local "},"done":false}""",
                        """{"message":{"role":"assistant","content":"OK"},"done":true,"done_reason":"stop","prompt_eval_count":14,"eval_count":6}"""
                    ).joinToString("\n")
                )
                else -> jsonResponse(req, 404, "{}")
            }
        }

        val adapter = OllamaAdapter(client)
        val provider = ProviderEntity(
            id = "ollama",
            name = "Ollama",
            category = "Local Server",
            baseUrl = "http://127.0.0.1:11434",
            protocol = ApiProtocol.OLLAMA_LOCAL.name,
            isLocal = true,
            allowInsecureHttp = true
        )

        val conn = adapter.testConnection(provider, null)
        assertEquals(ConnectionStatus.CONNECTED, conn.status)
        assertEquals(1, conn.discoveredModelsCount)

        val events = adapter.streamChat(
            provider,
            null,
            ChatCompletionRequest("qwen2.5-coder:7b", listOf(ProviderChatMessage("user", "hi")))
        ).toList()
        val done = events.filterIsInstance<ChatStreamEvent.Completed>().single()
        assertEquals("Local OK", done.fullText)
        assertEquals(14, done.usage?.inputTokens)
        assertEquals(6, done.usage?.outputTokens)
        assertEquals(20, done.usage?.totalTokens)
    }

    @Test
    fun `adapter registry resolves all protocols and session entity stores provider model key and usage metadata`() {
        val registry = ProviderAdapterRegistry()
        ApiProtocol.entries.forEach { protocol ->
            assertNotNull("Expected adapter for $protocol", registry.adapterFor(protocol))
        }

        val session = SessionEntity(
            id = "sess-1",
            title = "Refactor Auth",
            providerId = "openai",
            modelId = "gpt-4o",
            preferredApiKeyId = "key-2",
            lastInputTokens = 100,
            lastOutputTokens = 40,
            totalTokensUsed = 140
        )
        assertEquals("openai", session.providerId)
        assertEquals("gpt-4o", session.modelId)
        assertEquals("key-2", session.preferredApiKeyId)
        assertEquals(140, session.totalTokensUsed)
    }
}
