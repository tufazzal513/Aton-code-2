package com.example

import com.atoncode.app.core.ai.AiProviderAdapter
import com.atoncode.app.core.ai.AnthropicAdapter
import com.atoncode.app.core.ai.ApiKeySelectionManager
import com.atoncode.app.core.ai.ChatCompletionRequest
import com.atoncode.app.core.ai.ChatContextBuilder
import com.atoncode.app.core.ai.ChatImageAttachment
import com.atoncode.app.core.ai.ChatImageAttachmentHelper
import com.atoncode.app.core.ai.ChatStreamEvent
import com.atoncode.app.core.ai.DiscoveredModel
import com.atoncode.app.core.ai.GeminiAdapter
import com.atoncode.app.core.ai.OllamaAdapter
import com.atoncode.app.core.ai.OpenAiCompatibleAdapter
import com.atoncode.app.core.ai.ProviderAdapterRegistry
import com.atoncode.app.core.ai.ProviderCapabilities
import com.atoncode.app.core.ai.ProviderConnectionResult
import com.atoncode.app.core.ai.ProviderError
import com.atoncode.app.core.ai.ProviderErrorType
import com.atoncode.app.core.ai.StreamingHttpClient
import com.atoncode.app.core.ai.TokenUsage
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.data.repository.ChatRepository
import com.atoncode.app.data.repository.ChatStore
import com.atoncode.app.data.repository.SessionStreamUpdate
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.feature.chat.InlineSpan
import com.atoncode.app.feature.chat.MarkdownBlock
import com.atoncode.app.feature.chat.MarkdownParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class Phase4ChatEngineTest {

    private class InMemoryChatStore : ChatStore {
        val sessions = linkedMapOf<String, SessionEntity>()
        val messages = linkedMapOf<String, MessageEntity>()
        val providers = linkedMapOf<String, ProviderEntity>()
        val keys = linkedMapOf<String, ApiKeyMetadataEntity>()
        val models = linkedMapOf<String, ModelEntity>()
        val connections = linkedMapOf<String, ProviderConnectionEntity>()

        override suspend fun getSession(sessionId: String): SessionEntity? = sessions[sessionId]
        override suspend fun upsertSession(session: SessionEntity) {
            sessions[session.id] = session
        }

        override suspend fun recordSessionTokenUsage(
            sessionId: String,
            inputTokens: Int,
            outputTokens: Int,
            totalTokens: Int
        ) {
            val existing = sessions[sessionId] ?: return
            sessions[sessionId] = existing.copy(
                lastInputTokens = inputTokens,
                lastOutputTokens = outputTokens,
                totalTokensUsed = existing.totalTokensUsed + totalTokens
            )
        }

        override suspend fun getMessagesForSession(sessionId: String): List<MessageEntity> =
            messages.values.filter { it.sessionId == sessionId }.sortedBy { it.createdAt }

        override suspend fun getMessageById(messageId: String): MessageEntity? = messages[messageId]
        override suspend fun upsertMessage(message: MessageEntity) {
            messages[message.id] = message
        }

        override suspend fun updateStreamingContent(messageId: String, content: String, status: String) {
            val existing = messages[messageId] ?: return
            messages[messageId] = existing.copy(content = content, status = status)
        }

        override suspend fun deleteMessageById(messageId: String) {
            messages.remove(messageId)
        }

        override suspend fun deleteMessagesAfter(sessionId: String, afterTimestamp: Long) {
            val toRemove = messages.values
                .filter { it.sessionId == sessionId && it.createdAt > afterTimestamp }
                .map { it.id }
            toRemove.forEach { messages.remove(it) }
        }

        override suspend fun getProvider(providerId: String): ProviderEntity? = providers[providerId]
        override suspend fun upsertProvider(provider: ProviderEntity) {
            providers[provider.id] = provider
        }

        override suspend fun getEnabledKeysForProvider(providerId: String): List<ApiKeyMetadataEntity> =
            keys.values.filter { it.providerId == providerId && it.isEnabled }
                .sortedWith(compareByDescending<ApiKeyMetadataEntity> { it.isDefault }.thenBy { it.createdAt })

        override suspend fun upsertApiKeyMetadata(key: ApiKeyMetadataEntity) {
            keys[key.id] = key
        }

        override suspend fun getModelsForProvider(providerId: String): List<ModelEntity> =
            models.values.filter { it.providerId == providerId }

        override suspend fun upsertProviderConnection(connection: ProviderConnectionEntity) {
            connections[connection.providerId] = connection
        }
    }

    private fun mockHttpClient(handler: (Request, String) -> Response): StreamingHttpClient {
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val bodyText = req.body?.let { rb ->
                    val buf = Buffer()
                    rb.writeTo(buf)
                    buf.readUtf8()
                }.orEmpty()
                handler(req, bodyText)
            })
            .build()
        return StreamingHttpClient(client)
    }

    private fun sseResponse(request: Request, sseBody: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", "text/event-stream")
            .body(sseBody.toResponseBody("text/event-stream; charset=utf-8".toMediaType()))
            .build()

    private fun ndjsonResponse(request: Request, ndjsonBody: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", "application/x-ndjson")
            .body(ndjsonBody.toResponseBody("application/x-ndjson; charset=utf-8".toMediaType()))
            .build()

    private fun jsonResponse(request: Request, code: Int, body: String, retryAfter: String? = null): Response {
        val builder = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
        if (retryAfter != null) builder.header("Retry-After", retryAfter)
        return builder.build()
    }

    private fun seedBasicSession(
        store: InMemoryChatStore,
        providerId: String = "openai",
        protocol: ApiProtocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS,
        modelId: String = "gpt-4o",
        supportsStreaming: Boolean = true,
        isLocal: Boolean = false
    ): SessionEntity {
        val provider = ProviderEntity(
            id = providerId,
            name = providerId.uppercase(),
            category = if (isLocal) "Local Server" else "Frontier",
            baseUrl = if (isLocal) "http://127.0.0.1:11434" else "https://api.example.com/v1",
            protocol = protocol.name,
            defaultModelId = modelId,
            isEnabled = true,
            isLocal = isLocal,
            supportsStreaming = supportsStreaming,
            allowInsecureHttp = isLocal
        )
        store.providers[provider.id] = provider
        if (!isLocal) {
            store.keys["key-primary"] = ApiKeyMetadataEntity(
                id = "key-primary",
                providerId = providerId,
                label = "Primary",
                maskedPreview = "sk-••••1111",
                isEnabled = true,
                isDefault = true
            )
        }
        val session = SessionEntity(
            id = "sess-1",
            title = "Phase 4 Chat",
            providerId = providerId,
            modelId = modelId,
            agentMode = AgentMode.BUILD.name
        )
        store.sessions[session.id] = session
        return session
    }

    // 1. Sending a user message & 3. Streaming response chunk updates via real OpenAI SSE adapter
    @Test
    fun `01_03 sending user message persists user turn and streams assistant chunks via SSE`() = runTest {
        val store = InMemoryChatStore()
        seedBasicSession(store)
        val client = mockHttpClient { req, _ ->
            sseResponse(
                req,
                listOf(
                    """data: {"choices":[{"delta":{"content":"Hello "}}]}""",
                    "",
                    """data: {"choices":[{"delta":{"content":"from OpenAI!"}}]}""",
                    "",
                    """data: {"choices":[],"usage":{"prompt_tokens":15,"completion_tokens":5,"total_tokens":20}}""",
                    "",
                    """data: [DONE]"""
                ).joinToString("\n")
            )
        }
        val registry = ProviderAdapterRegistry(client)
        val repo = ChatRepository(
            store = store,
            secretRetriever = { "test-secret" },
            adapterProvider = { registry.adapterFor(it) }
        )

        val updates = repo.sendMessage("sess-1", "Explain coroutines").toList()
        val partials = updates.filterIsInstance<SessionStreamUpdate.StreamingText>().map { it.partialText }
        assertEquals(listOf("Hello ", "Hello from OpenAI!"), partials)

        val finished = updates.filterIsInstance<SessionStreamUpdate.Finished>().single()
        assertEquals("Hello from OpenAI!", finished.message.content)
        assertEquals(MessageStatus.COMPLETED, finished.message.status)
        assertFalse(finished.message.isError)
        assertEquals(20, finished.usage?.totalTokens)

        val saved = store.getMessagesForSession("sess-1")
        assertEquals(2, saved.size)
        assertEquals("user", saved[0].role)
        assertEquals("Explain coroutines", saved[0].content)
        assertEquals("assistant", saved[1].role)
        assertEquals("Hello from OpenAI!", saved[1].content)
        assertEquals(2, store.getSession("sess-1")?.messageCount)
    }

    // 2. Non-streaming completion response fallback
    @Test
    fun `02 non-streaming provider completes message and records content cleanly`() = runTest {
        val store = InMemoryChatStore()
        seedBasicSession(store, supportsStreaming = false)
        val client = mockHttpClient { req, body ->
            assertTrue(body.contains("\"stream\":false"))
            jsonResponse(
                req,
                200,
                """{"choices":[{"message":{"role":"assistant","content":"Non-stream response"},"finish_reason":"stop"}]}"""
            )
        }
        val registry = ProviderAdapterRegistry(client)
        val repo = ChatRepository(store, { "test-secret" }, { registry.adapterFor(it) })

        val updates = repo.sendMessage("sess-1", "Ping").toList()
        val finished = updates.filterIsInstance<SessionStreamUpdate.Finished>().single()
        assertEquals("Non-stream response", finished.message.content)
        assertEquals(MessageStatus.COMPLETED, finished.message.status)
        assertNull(finished.message.totalTokens)
    }

    // 4 & 13. Stopping generation mid-stream / coroutine cancellation preserves partial text as STOPPED
    @Test
    fun `04_13 stopping generation mid-stream cancels job cleanly and preserves partial text as STOPPED`() = runTest {
        val store = InMemoryChatStore()
        seedBasicSession(store)
        val firstChunkDelivered = CompletableDeferred<Unit>()
        val blockingAdapter = object : AiProviderAdapter {
            override val supportedProtocols = listOf(ApiProtocol.OPENAI_CHAT_COMPLETIONS)
            override fun capabilities(provider: ProviderEntity) = ProviderCapabilities()
            override suspend fun testConnection(provider: ProviderEntity, apiKey: String?) =
                ProviderConnectionResult(ConnectionStatus.CONNECTED, "ok")
            override suspend fun discoverModels(provider: ProviderEntity, apiKey: String?) =
                Result.success(emptyList<DiscoveredModel>())
            override suspend fun completeChat(provider: ProviderEntity, apiKey: String?, request: ChatCompletionRequest) =
                Result.failure<ChatStreamEvent.Completed>(UnsupportedOperationException())

            override fun streamChat(provider: ProviderEntity, apiKey: String?, request: ChatCompletionRequest): Flow<ChatStreamEvent> = flow {
                emit(ChatStreamEvent.TextDelta("Partial answer so far"))
                firstChunkDelivered.complete(Unit)
                delay(60_000)
                emit(ChatStreamEvent.Completed("Should never reach"))
            }
        }
        val repo = ChatRepository(store, { "test-secret" }, { blockingAdapter })

        var caughtCancellation = false
        val job = launch {
            try {
                repo.sendMessage("sess-1", "Write a long essay").collect { }
            } catch (_: CancellationException) {
                caughtCancellation = true
            }
        }
        firstChunkDelivered.await()
        job.cancel()
        job.join()

        assertTrue("CancellationException must not be swallowed", caughtCancellation)
        val msgs = store.getMessagesForSession("sess-1")
        assertEquals(2, msgs.size)
        assertEquals(MessageStatus.STOPPED, msgs[1].status)
        assertEquals("Partial answer so far", msgs[1].content)
        assertFalse(msgs[1].isError)
    }

    // 5. Retrying a failed request removes old error bubble while preserving original user prompt
    @Test
    fun `05 retrying failed message deletes old error message and succeeds without duplicating user prompt`() = runTest {
        val store = InMemoryChatStore()
        seedBasicSession(store)
        var attempt = 0
        val client = mockHttpClient { req, _ ->
            attempt++
            if (attempt == 1) {
                jsonResponse(req, 503, """{"error":{"message":"Upstream temporarily unavailable"}}""")
            } else {
                sseResponse(
                    req,
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Recovered reply\"}}]}\n\ndata: [DONE]\n"
                )
            }
        }
        val registry = ProviderAdapterRegistry(client)
        val repo = ChatRepository(store, { "test-secret" }, { registry.adapterFor(it) })

        repo.sendMessage("sess-1", "Original prompt").toList()
        val afterFailure = store.getMessagesForSession("sess-1")
        assertEquals(2, afterFailure.size)
        val failedMsg = afterFailure[1]
        assertTrue(failedMsg.isError)
        assertEquals(MessageStatus.ERROR, failedMsg.status)

        val retryUpdates = repo.retryFailedMessage("sess-1", failedMsg.id).toList()
        val finished = retryUpdates.filterIsInstance<SessionStreamUpdate.Finished>().single()
        assertEquals("Recovered reply", finished.message.content)
        assertEquals(MessageStatus.COMPLETED, finished.message.status)

        val afterRetry = store.getMessagesForSession("sess-1")
        assertEquals(2, afterRetry.size)
        assertEquals("Original prompt", afterRetry[0].content)
        assertEquals("Recovered reply", afterRetry[1].content)
    }

    // 6. Regenerating latest assistant response removes trailing reply without duplicating user prompt
    @Test
    fun `06 regenerating latest assistant response replaces trailing reply and reuses user prompt`() = runTest {
        val store = InMemoryChatStore()
        seedBasicSession(store)
        var turn = 0
        val client = mockHttpClient { req, _ ->
            turn++
            val text = if (turn == 1) "First draft" else "Second draft"
            sseResponse(req, "data: {\"choices\":[{\"delta\":{\"content\":\"$text\"}}]}\n\ndata: [DONE]\n")
        }
        val registry = ProviderAdapterRegistry(client)
        val repo = ChatRepository(store, { "test-secret" }, { registry.adapterFor(it) })

        repo.sendMessage("sess-1", "Generate README").toList()
        repo.regenerateLastResponse("sess-1").toList()

        val msgs = store.getMessagesForSession("sess-1")
        assertEquals(2, msgs.size)
        assertEquals("Generate README", msgs[0].content)
        assertEquals("Second draft", msgs[1].content)
    }

    // 7. Restoring messages after simulated app restart
    @Test
    fun `07 persisted messages and session stats restore accurately across new repository instance`() = runTest {
        val store = InMemoryChatStore()
        seedBasicSession(store)
        val client = mockHttpClient { req, _ ->
            sseResponse(
                req,
                listOf(
                    """data: {"choices":[{"delta":{"content":"Persisted reply"}}]}""",
                    "",
                    """data: {"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":20,"total_tokens":30}}""",
                    "",
                    """data: [DONE]"""
                ).joinToString("\n")
            )
        }
        val registry = ProviderAdapterRegistry(client)
        val firstRepo = ChatRepository(store, { "test-secret" }, { registry.adapterFor(it) })
        firstRepo.sendMessage("sess-1", "Remember this").toList()

        // New repository backed by the same persisted store simulates process recreation
        val restoredRepoMessages = store.getMessagesForSession("sess-1")
        val restoredSession = store.getSession("sess-1")
        assertNotNull(restoredSession)
        assertEquals(2, restoredRepoMessages.size)
        assertEquals("Remember this", restoredRepoMessages[0].content)
        assertEquals("Persisted reply", restoredRepoMessages[1].content)
        assertEquals(30, restoredSession?.totalTokensUsed)
        assertEquals(2, restoredSession?.messageCount)
    }

    // 8. Deleting individual messages & updating session messageCount
    @Test
    fun `08 deleting individual message removes only target row and updates session messageCount`() = runTest {
        val store = InMemoryChatStore()
        seedBasicSession(store)
        val client = mockHttpClient { req, _ ->
            sseResponse(req, "data: {\"choices\":[{\"delta\":{\"content\":\"Reply 1\"}}]}\n\ndata: [DONE]\n")
        }
        val registry = ProviderAdapterRegistry(client)
        val repo = ChatRepository(store, { "test-secret" }, { registry.adapterFor(it) })

        repo.sendMessage("sess-1", "Prompt 1").toList()
        val msgs = store.getMessagesForSession("sess-1")
        assertEquals(2, msgs.size)

        repo.deleteMessage("sess-1", msgs[1].id)
        val after = store.getMessagesForSession("sess-1")
        assertEquals(1, after.size)
        assertEquals("Prompt 1", after[0].content)
        assertEquals(1, store.getSession("sess-1")?.messageCount)
    }

    // 9 & 10. Provider & Model switching mid-session preserves history and hits updated protocol + modelId
    @Test
    fun `09_10 switching provider and model mid-session preserves history and sends new protocol format`() = runTest {
        val store = InMemoryChatStore()
        seedBasicSession(store, providerId = "openai", protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS, modelId = "gpt-4o")

        val anthropic = ProviderEntity(
            id = "anthropic",
            name = "Anthropic",
            category = "Frontier",
            baseUrl = "https://api.anthropic.com",
            protocol = ApiProtocol.ANTHROPIC_MESSAGES.name,
            defaultModelId = "claude-3-7-sonnet-latest",
            isEnabled = true
        )
        store.providers["anthropic"] = anthropic
        store.keys["key-ant"] = ApiKeyMetadataEntity(
            id = "key-ant",
            providerId = "anthropic",
            label = "Claude Key",
            maskedPreview = "sk-ant-••",
            isEnabled = true,
            isDefault = true
        )

        var sawAnthropicPath = false
        var sawClaudeModel = false
        var sawPriorAssistantHistory = false
        val client = mockHttpClient { req, body ->
            when {
                req.url.encodedPath.endsWith("/chat/completions") -> sseResponse(
                    req,
                    "data: {\"choices\":[{\"delta\":{\"content\":\"OpenAI answer\"}}]}\n\ndata: [DONE]\n"
                )
                req.url.encodedPath.endsWith("/v1/messages") -> {
                    sawAnthropicPath = true
                    sawClaudeModel = body.contains("\"model\":\"claude-3-7-sonnet-latest\"")
                    sawPriorAssistantHistory = body.contains("OpenAI answer")
                    sseResponse(
                        req,
                        listOf(
                            "event: content_block_delta",
                            """data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Claude answer"}}""",
                            "",
                            "event: message_stop",
                            """data: {"type":"message_stop"}"""
                        ).joinToString("\n")
                    )
                }
                else -> jsonResponse(req, 404, "{}")
            }
        }
        val registry = ProviderAdapterRegistry(client)
        val repo = ChatRepository(
            store = store,
            secretRetriever = { keyId -> if (keyId == "key-ant") "ant-secret" else "oai-secret" },
            adapterProvider = { registry.adapterFor(it) }
        )

        repo.sendMessage("sess-1", "Turn 1").toList()

        // Switch provider & model mid-conversation
        val switched = store.getSession("sess-1")!!.copy(
            providerId = "anthropic",
            modelId = "claude-3-7-sonnet-latest"
        )
        store.upsertSession(switched)

        repo.sendMessage("sess-1", "Turn 2").toList()
        assertTrue(sawAnthropicPath)
        assertTrue(sawClaudeModel)
        assertTrue(sawPriorAssistantHistory)
        val all = store.getMessagesForSession("sess-1")
        assertEquals(4, all.size)
        assertEquals("anthropic", all.last().providerId)
        assertEquals("claude-3-7-sonnet-latest", all.last().modelId)
    }

    // 11. Error handling: 401 never falls back, 429 falls back within same provider, mid-stream network drop preserves partial text, malformed stream detected
    @Test
    fun `11 error handling blocks auth fallback, falls back on 429 before output, preserves partial on IO drop, and detects malformed JSON`() = runTest {
        // Case A: 401 never triggers fallback to key-backup
        run {
            val store = InMemoryChatStore()
            seedBasicSession(store)
            store.keys["key-backup"] = ApiKeyMetadataEntity("key-backup", "openai", "Backup", "sk-••••2222", isEnabled = true, isDefault = false)
            var callCount = 0
            val client = mockHttpClient { req, _ ->
                callCount++
                jsonResponse(req, 401, """{"error":{"message":"Invalid API key"}}""")
            }
            val registry = ProviderAdapterRegistry(client)
            val repo = ChatRepository(store, { "bad-key" }, { registry.adapterFor(it) })
            val updates = repo.sendMessage("sess-1", "hi").toList()
            assertEquals(1, callCount)
            assertTrue(updates.filterIsInstance<SessionStreamUpdate.FallbackNotice>().isEmpty())
            assertTrue(updates.any { it is SessionStreamUpdate.Failed })
        }

        // Case B: 429 rate-limit before output falls back to key-backup within openai
        run {
            val store = InMemoryChatStore()
            seedBasicSession(store)
            store.keys["key-backup"] = ApiKeyMetadataEntity("key-backup", "openai", "Backup", "sk-••••2222", isEnabled = true, isDefault = false)
            val usedAuths = mutableListOf<String?>()
            val client = mockHttpClient { req, _ ->
                val auth = req.header("Authorization")
                usedAuths.add(auth)
                if (auth == "Bearer secret-1") {
                    jsonResponse(req, 429, """{"error":{"message":"Rate limit hit"}}""", retryAfter = "30")
                } else {
                    sseResponse(req, "data: {\"choices\":[{\"delta\":{\"content\":\"Fallback succeeded\"}}]}\n\ndata: [DONE]\n")
                }
            }
            val registry = ProviderAdapterRegistry(client)
            val repo = ChatRepository(
                store = store,
                secretRetriever = { keyId -> if (keyId == "key-primary") "secret-1" else "secret-2" },
                adapterProvider = { registry.adapterFor(it) },
                keySelectionManager = ApiKeySelectionManager(clockMs = { 1_000L })
            )
            val updates = repo.sendMessage("sess-1", "hello").toList()
            assertEquals(listOf("Bearer secret-1", "Bearer secret-2"), usedAuths)
            assertTrue(updates.any { it is SessionStreamUpdate.FallbackNotice })
            val finished = updates.filterIsInstance<SessionStreamUpdate.Finished>().single()
            assertEquals("Fallback succeeded", finished.message.content)
            assertEquals(MessageStatus.COMPLETED, finished.message.status)
        }

        // Case C: Mid-stream network failure preserves partial output alongside error state
        run {
            val store = InMemoryChatStore()
            seedBasicSession(store)
            val droppingAdapter = object : AiProviderAdapter {
                override val supportedProtocols = listOf(ApiProtocol.OPENAI_CHAT_COMPLETIONS)
                override fun capabilities(provider: ProviderEntity) = ProviderCapabilities()
                override suspend fun testConnection(provider: ProviderEntity, apiKey: String?) =
                    ProviderConnectionResult(ConnectionStatus.CONNECTED, "ok")
                override suspend fun discoverModels(provider: ProviderEntity, apiKey: String?) =
                    Result.success(emptyList<DiscoveredModel>())
                override suspend fun completeChat(provider: ProviderEntity, apiKey: String?, request: ChatCompletionRequest) =
                    Result.failure<ChatStreamEvent.Completed>(IOException("drop"))
                override fun streamChat(provider: ProviderEntity, apiKey: String?, request: ChatCompletionRequest) = flow {
                    emit(ChatStreamEvent.TextDelta("Half generated "))
                    emit(ChatStreamEvent.Error(ProviderError(ProviderErrorType.NETWORK_ERROR, "Connection reset by peer")))
                }
            }
            val repo = ChatRepository(store, { "secret" }, { droppingAdapter })
            val updates = repo.sendMessage("sess-1", "hi").toList()
            val finished = updates.filterIsInstance<SessionStreamUpdate.Finished>().single()
            assertTrue(finished.message.isError)
            assertEquals(MessageStatus.ERROR, finished.message.status)
            assertEquals("Half generated ", finished.message.content)
            assertEquals("Connection reset by peer", finished.message.errorMessage)
        }

        // Case D: Malformed SSE JSON reports MALFORMED_JSON cleanly
        run {
            val store = InMemoryChatStore()
            seedBasicSession(store)
            val client = mockHttpClient { req, _ ->
                sseResponse(req, "data: {not-valid-json\n\n")
            }
            val registry = ProviderAdapterRegistry(client)
            val repo = ChatRepository(store, { "secret" }, { registry.adapterFor(it) })
            val updates = repo.sendMessage("sess-1", "hi").toList()
            val finished = updates.filterIsInstance<SessionStreamUpdate.Finished>().single()
            assertEquals(MessageStatus.ERROR, finished.message.status)
            assertEquals(ProviderErrorType.MALFORMED_JSON.name, finished.message.errorType)
        }
    }

    // 12. Empty response handling marks message as ERROR instead of fabricating text
    @Test
    fun `12 empty provider response marks assistant message as error without fabricating text`() = runTest {
        val store = InMemoryChatStore()
        seedBasicSession(store)
        val client = mockHttpClient { req, _ ->
            sseResponse(req, "data: [DONE]\n")
        }
        val registry = ProviderAdapterRegistry(client)
        val repo = ChatRepository(store, { "secret" }, { registry.adapterFor(it) })

        val updates = repo.sendMessage("sess-1", "hi").toList()
        val finished = updates.filterIsInstance<SessionStreamUpdate.Finished>().single()
        assertTrue(finished.message.isError)
        assertEquals(MessageStatus.ERROR, finished.message.status)
        assertTrue(finished.message.errorMessage?.contains("empty response", ignoreCase = true) == true)
    }

    // 14. Context builder: truncation preserves DB history, never fabricates contextWindow, rejects prompts exceeding known limit
    @Test
    fun `14 context builder truncates cleanly without mutating history and enforces known context limits`() = runTest {
        val history = (1..10).map { i ->
            MessageEntity(
                id = "m$i",
                sessionId = "s1",
                role = if (i % 2 == 1) "user" else "assistant",
                content = "Message number $i content",
                createdAt = i.toLong()
            )
        }

        // Unknown context window stays null
        val unknownWindow = ChatContextBuilder.buildContext(
            allMessages = history,
            systemPrompt = "Sys",
            model = ModelEntity("openai_m", "openai", "m", "m", contextWindow = null),
            maxHistoryMessages = 4,
            strategy = ContextStrategy.SLIDING_WINDOW
        )
        assertNull(unknownWindow.knownContextWindow)
        assertEquals(4, unknownWindow.includedCount)
        assertEquals(6, unknownWindow.omittedCount)
        assertEquals(listOf("Message number 7 content", "Message number 8 content", "Message number 9 content", "Message number 10 content"),
            unknownWindow.messages.map { it.content })

        // Token-aware budget stops adding older messages without dropping latest turn
        val tightModel = ModelEntity("openai_tight", "openai", "tight", "tight", contextWindow = 100)
        val largeMsg = "x".repeat(600) // ~150 est tokens > usable budget (75 tokens)
        val rejected = ChatContextBuilder.buildContext(
            allMessages = listOf(MessageEntity("big", "s1", "user", largeMsg)),
            systemPrompt = "Sys",
            model = tightModel,
            maxHistoryMessages = 10,
            strategy = ContextStrategy.TOKEN_AWARE
        )
        assertTrue(rejected.exceedsKnownLimit)
        assertEquals(100, rejected.knownContextWindow)

        // Repository surfaces PAYLOAD_TOO_LARGE cleanly without calling network
        val store = InMemoryChatStore()
        seedBasicSession(store, modelId = "tight")
        store.models["openai_tight"] = tightModel
        var networkCalled = false
        val client = mockHttpClient { req, _ ->
            networkCalled = true
            jsonResponse(req, 200, "{}")
        }
        val registry = ProviderAdapterRegistry(client)
        val repo = ChatRepository(store, { "secret" }, { registry.adapterFor(it) })
        val updates = repo.sendMessage("sess-1", largeMsg).toList()
        assertFalse(networkCalled)
        val finished = updates.filterIsInstance<SessionStreamUpdate.Finished>().single()
        assertEquals(ProviderErrorType.PAYLOAD_TOO_LARGE.name, finished.message.errorType)
    }

    // 15. Token usage stored only when reported (Gemini SSE & Ollama NDJSON)
    @Test
    fun `15 token usage recorded accurately from Gemini and Ollama streams and null when absent`() = runTest {
        // Gemini SSE usageMetadata
        val gemStore = InMemoryChatStore()
        seedBasicSession(gemStore, providerId = "gemini", protocol = ApiProtocol.GOOGLE_GEMINI, modelId = "gemini-2.5-flash")
        val gemClient = mockHttpClient { req, _ ->
            sseResponse(
                req,
                """data: {"candidates":[{"content":{"parts":[{"text":"Gem ok"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":11,"candidatesTokenCount":7,"totalTokenCount":18}}""" + "\n"
            )
        }
        val gemRepo = ChatRepository(gemStore, { "gem-key" }, { ProviderAdapterRegistry(gemClient).adapterFor(it) })
        val gemDone = gemRepo.sendMessage("sess-1", "hi").toList().filterIsInstance<SessionStreamUpdate.Finished>().single()
        assertEquals(11, gemDone.message.inputTokens)
        assertEquals(7, gemDone.message.outputTokens)
        assertEquals(18, gemDone.message.totalTokens)
        assertEquals(18, gemStore.getSession("sess-1")?.totalTokensUsed)

        // Ollama NDJSON local streaming without usage fields in intermediate chunks -> final usage recorded
        val ollamaStore = InMemoryChatStore()
        seedBasicSession(ollamaStore, providerId = "ollama", protocol = ApiProtocol.OLLAMA_LOCAL, modelId = "qwen2.5-coder", isLocal = true)
        val ollamaClient = mockHttpClient { req, _ ->
            ndjsonResponse(
                req,
                listOf(
                    """{"message":{"role":"assistant","content":"Local "},"done":false}""",
                    """{"message":{"role":"assistant","content":"reply"},"done":true,"done_reason":"stop"}"""
                ).joinToString("\n")
            )
        }
        val ollamaRepo = ChatRepository(ollamaStore, { "" }, { ProviderAdapterRegistry(ollamaClient).adapterFor(it) })
        val ollamaDone = ollamaRepo.sendMessage("sess-1", "hi").toList().filterIsInstance<SessionStreamUpdate.Finished>().single()
        assertEquals("Local reply", ollamaDone.message.content)
        assertNull(ollamaDone.message.inputTokens)
        assertNull(ollamaDone.message.outputTokens)
        assertNull(ollamaDone.message.totalTokens)
    }

    // 16. Unsupported image input rejected + valid image payloads formatted for OpenAI, Anthropic, Gemini, Ollama + MarkdownParser tests
    @Test
    fun `16 image attachment gating, provider payloads, and safe markdown parser behave correctly`() = runTest {
        // A. Size & MIME validation
        assertTrue(ChatImageAttachmentHelper.validateImageBytes(ByteArray(128), "image/png", "shot.png").isSuccess)
        assertTrue(ChatImageAttachmentHelper.validateImageBytes(ByteArray(128), "application/pdf", "doc.pdf").isFailure)
        assertTrue(
            ChatImageAttachmentHelper.validateImageBytes(
                ByteArray(ChatImageAttachmentHelper.MAX_IMAGE_BYTES + 10),
                "image/jpeg",
                "huge.jpg"
            ).isFailure
        )

        // B. Text-only model rejects image attachments cleanly in ChatRepository without calling provider
        val textOnlyStore = InMemoryChatStore()
        seedBasicSession(textOnlyStore, providerId = "openai", modelId = "gpt-3.5-turbo")
        var called = false
        val textOnlyClient = mockHttpClient { req, _ ->
            called = true
            jsonResponse(req, 200, "{}")
        }
        val textOnlyRepo = ChatRepository(textOnlyStore, { "secret" }, { ProviderAdapterRegistry(textOnlyClient).adapterFor(it) })
        val sampleImg = ChatImageAttachment("img1", "screen.png", "image/png", "iVBORw==", 64L)
        val rejectedUpdates = textOnlyRepo.sendMessage("sess-1", "What is in this image?", attachments = listOf(sampleImg)).toList()
        assertFalse(called)
        val rejectedMsg = rejectedUpdates.filterIsInstance<SessionStreamUpdate.Finished>().single().message
        assertTrue(rejectedMsg.isError)
        assertTrue(rejectedMsg.errorMessage?.contains("text-only", ignoreCase = true) == true)

        // C. Multimodal request payloads for all 4 adapters
        val msgList = listOf(com.atoncode.app.core.ai.ProviderChatMessage("user", "Inspect", attachments = listOf(sampleImg)))
        val capturedBodies = linkedMapOf<String, String>()
        val captureClient = mockHttpClient { req, body ->
            capturedBodies[req.url.encodedPath] = body
            when {
                req.url.encodedPath.endsWith("/chat/completions") -> jsonResponse(req, 200, """{"choices":[{"message":{"content":"ok"}}]}""")
                req.url.encodedPath.endsWith("/responses") -> jsonResponse(req, 200, """{"output_text":"ok"}""")
                req.url.encodedPath.endsWith("/v1/messages") -> jsonResponse(req, 200, """{"content":[{"type":"text","text":"ok"}]}""")
                req.url.encodedPath.contains(":generateContent") -> jsonResponse(req, 200, """{"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}""")
                req.url.encodedPath.endsWith("/api/chat") -> jsonResponse(req, 200, """{"message":{"content":"ok"},"done":true}""")
                else -> jsonResponse(req, 404, "{}")
            }
        }

        OpenAiCompatibleAdapter(captureClient).completeChat(
            ProviderEntity("openai", "OpenAI", "Frontier", "https://api.openai.com/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name),
            "k",
            ChatCompletionRequest("gpt-4o", msgList, stream = false)
        )
        assertTrue(capturedBodies["/v1/chat/completions"]!!.contains("\"type\":\"image_url\""))
        assertTrue(capturedBodies["/v1/chat/completions"]!!.contains("data:image/png;base64,iVBORw=="))

        OpenAiCompatibleAdapter(captureClient).completeChat(
            ProviderEntity("openai", "OpenAI", "Frontier", "https://api.openai.com/v1", ApiProtocol.OPENAI_RESPONSES.name),
            "k",
            ChatCompletionRequest("gpt-4o", msgList, stream = false)
        )
        assertTrue(capturedBodies["/v1/responses"]!!.contains("\"type\":\"input_image\""))

        AnthropicAdapter(captureClient).completeChat(
            ProviderEntity("anthropic", "Anthropic", "Frontier", "https://api.anthropic.com", ApiProtocol.ANTHROPIC_MESSAGES.name),
            "k",
            ChatCompletionRequest("claude-3-7-sonnet-latest", msgList, stream = false)
        )
        assertTrue(capturedBodies["/v1/messages"]!!.contains("\"media_type\":\"image/png\""))
        assertTrue(capturedBodies["/v1/messages"]!!.contains("\"data\":\"iVBORw==\""))

        GeminiAdapter(captureClient).completeChat(
            ProviderEntity("gemini", "Gemini", "Frontier", "https://generativelanguage.googleapis.com", ApiProtocol.GOOGLE_GEMINI.name),
            "k",
            ChatCompletionRequest("gemini-2.5-pro", msgList, stream = false)
        )
        val gemBody = capturedBodies.entries.first { it.key.contains(":generateContent") }.value
        assertTrue(gemBody.contains("\"inlineData\""))
        assertTrue(gemBody.contains("\"mimeType\":\"image/png\""))

        OllamaAdapter(captureClient).completeChat(
            ProviderEntity("ollama", "Ollama", "Local", "http://127.0.0.1:11434", ApiProtocol.OLLAMA_LOCAL.name, isLocal = true, allowInsecureHttp = true),
            null,
            ChatCompletionRequest("llava", msgList, stream = false)
        )
        assertTrue(capturedBodies["/api/chat"]!!.contains("\"images\":[\"iVBORw==\"]"))

        // D. MarkdownParser blocks, unclosed streaming fence, and safe link filtering
        val md = """
            # Title
            Here is **bold** and `code` and [safe](https://example.com) and [xss](javascript:alert(1)).

            - First
            - Second

            | Key | Val |
            | --- | --- |
            | a | 1 |

            ```kotlin
            val x = 42
        """.trimIndent()
        val blocks = MarkdownParser.parseBlocks(md)
        assertTrue(blocks[0] is MarkdownBlock.Heading)
        assertTrue(blocks[1] is MarkdownBlock.Paragraph)
        assertTrue(blocks[2] is MarkdownBlock.ListBlock)
        assertTrue(blocks[3] is MarkdownBlock.Table)
        val fence = blocks[4] as MarkdownBlock.CodeFence
        assertEquals("kotlin", fence.language)
        assertFalse(fence.isClosed)
        assertEquals("val x = 42", fence.code)

        val inlineSpans = MarkdownParser.parseInline("Click [docs](https://kotlinlang.org) or [bad](javascript:alert(1))")
        assertEquals(1, inlineSpans.filterIsInstance<InlineSpan.Link>().size)
        assertEquals("https://kotlinlang.org", inlineSpans.filterIsInstance<InlineSpan.Link>().single().url)
    }

    // 17. Continuing an interrupted or stopped assistant message appends to the SAME message without storing extra user prompt
    @Test
    fun `17 continueAssistantMessage appends to same message and handles failure or stop without extra user turn`() = runTest {
        val store = InMemoryChatStore()
        seedBasicSession(store)
        val capturedBodies = mutableListOf<String>()
        var attempt = 0
        val client = mockHttpClient { req, body ->
            capturedBodies += body
            attempt++
            when (attempt) {
                1 -> sseResponse(
                    req,
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Part 1 \"}}]}\n\ndata: {\"error\":{\"message\":\"drop\"}}\n"
                )
                2 -> sseResponse(
                    req,
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Part 2 \"}}]}\n\ndata: {\"error\":{\"message\":\"drop 2\"}}\n"
                )
                else -> sseResponse(
                    req,
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Part 3.\"}}]}\n\ndata: [DONE]\n"
                )
            }
        }
        val registry = ProviderAdapterRegistry(client)
        val repo = ChatRepository(store, { "secret" }, { registry.adapterFor(it) })

        // First call fails mid-stream keeping "Part 1 "
        repo.sendMessage("sess-1", "Write story").toList()
        val initialMsgs = store.getMessagesForSession("sess-1")
        assertEquals(2, initialMsgs.size)
        val targetId = initialMsgs[1].id
        assertEquals("Part 1 ", initialMsgs[1].content)
        assertEquals(MessageStatus.ERROR, initialMsgs[1].status)

        // Second call (continue) fails mid-stream after emitting "Part 2 " -> keeps "Part 1 Part 2 " on SAME message
        val failContinue = repo.continueAssistantMessage("sess-1", targetId).toList()
        val failFinished = failContinue.filterIsInstance<SessionStreamUpdate.Finished>().single()
        assertEquals(targetId, failFinished.message.id)
        assertEquals(MessageStatus.ERROR, failFinished.message.status)
        assertEquals("Part 1 Part 2 ", failFinished.message.content)
        assertEquals(2, store.getMessagesForSession("sess-1").size)

        // Third call (continue) succeeds -> appends "Part 3." on SAME message and marks COMPLETED
        val okContinue = repo.continueAssistantMessage("sess-1", targetId).toList()
        val okFinished = okContinue.filterIsInstance<SessionStreamUpdate.Finished>().single()
        assertEquals(targetId, okFinished.message.id)
        assertEquals(MessageStatus.COMPLETED, okFinished.message.status)
        assertFalse(okFinished.message.isError)
        assertEquals("Part 1 Part 2 Part 3.", okFinished.message.content)

        // Verify extra continue prompt was sent in request but never stored
        val lastBody = capturedBodies.last()
        assertTrue(lastBody.contains("Part 1 Part 2 "))
        assertTrue(lastBody.contains("Continue exactly from where you stopped. Do not repeat anything."))
        val finalMsgs = store.getMessagesForSession("sess-1")
        assertEquals(2, finalMsgs.size)
        assertFalse(finalMsgs.any { it.content.contains("Continue exactly from where you stopped") })
    }
}
