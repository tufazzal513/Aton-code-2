package com.example

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.atoncode.app.core.agent.AgentEvent
import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentLoopController
import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.AgentPromptBuilder
import com.atoncode.app.core.agent.AgentRunStatus
import com.atoncode.app.core.agent.AgentStore
import com.atoncode.app.core.agent.AgentToolExecutor
import com.atoncode.app.core.agent.AgentToolRegistry
import com.atoncode.app.core.ai.AiProviderAdapter
import com.atoncode.app.core.ai.ChatCompletionRequest
import com.atoncode.app.core.ai.ChatStreamEvent
import com.atoncode.app.core.ai.DiscoveredModel
import com.atoncode.app.core.ai.ProviderCapabilities
import com.atoncode.app.core.ai.ProviderConnectionResult
import com.atoncode.app.core.ai.TokenUsage
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.data.preferences.AiResponseLanguage
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.ChatRepository
import com.atoncode.app.data.repository.SessionStreamUpdate
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ToolCallingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiResponseLanguageTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private class FakeAgentStore : AgentStore {
        val sessions = linkedMapOf<String, SessionEntity>()
        val messages = linkedMapOf<String, MessageEntity>()
        val projects = linkedMapOf<String, ProjectEntity>()
        val providers = linkedMapOf<String, ProviderEntity>()
        val keys = linkedMapOf<String, ApiKeyMetadataEntity>()
        val models = linkedMapOf<String, ModelEntity>()
        val connections = linkedMapOf<String, ProviderConnectionEntity>()
        val rules = linkedMapOf<String, PermissionRuleEntity>()
        val toolExecutions = linkedMapOf<String, ToolExecutionEntity>()
        var currentAiResponseLanguage: AiResponseLanguage = AiResponseLanguage.AUTO

        override suspend fun getSession(sessionId: String): SessionEntity? = sessions[sessionId]
        override suspend fun upsertSession(session: SessionEntity) { sessions[session.id] = session }
        override suspend fun recordSessionTokenUsage(sessionId: String, inputTokens: Int, outputTokens: Int, totalTokens: Int) {
            val s = sessions[sessionId] ?: return
            sessions[sessionId] = s.copy(
                lastInputTokens = inputTokens,
                lastOutputTokens = outputTokens,
                totalTokensUsed = s.totalTokensUsed + totalTokens
            )
        }
        override suspend fun getMessagesForSession(sessionId: String): List<MessageEntity> =
            messages.values.filter { it.sessionId == sessionId }.sortedBy { it.createdAt }
        override suspend fun getMessageById(messageId: String): MessageEntity? = messages[messageId]
        override suspend fun upsertMessage(message: MessageEntity) { messages[message.id] = message }
        override suspend fun updateStreamingContent(messageId: String, content: String, status: String) {
            messages[messageId]?.let { messages[messageId] = it.copy(content = content, status = status) }
        }
        override suspend fun deleteMessageById(messageId: String) { messages.remove(messageId) }
        override suspend fun deleteMessagesAfter(sessionId: String, afterTimestamp: Long) {
            messages.entries.removeIf { it.value.sessionId == sessionId && it.value.createdAt > afterTimestamp }
        }
        override suspend fun getProvider(providerId: String): ProviderEntity? = providers[providerId]
        override suspend fun upsertProvider(provider: ProviderEntity) { providers[provider.id] = provider }
        override suspend fun getEnabledKeysForProvider(providerId: String): List<ApiKeyMetadataEntity> =
            keys.values.filter { it.providerId == providerId && it.isEnabled }
        override suspend fun upsertApiKeyMetadata(key: ApiKeyMetadataEntity) { keys[key.id] = key }
        override suspend fun getModelsForProvider(providerId: String): List<ModelEntity> =
            models.values.filter { it.providerId == providerId }
        override suspend fun upsertProviderConnection(connection: ProviderConnectionEntity) {
            connections[connection.providerId] = connection
        }
        override suspend fun getAiResponseLanguage(): AiResponseLanguage = currentAiResponseLanguage
        override suspend fun getProject(projectId: String): ProjectEntity? = projects[projectId]
        override suspend fun getPermissionRules(): List<PermissionRuleEntity> = rules.values.toList()
        override suspend fun upsertPermissionRule(rule: PermissionRuleEntity) { rules[rule.id] = rule }
        override suspend fun upsertToolExecution(execution: ToolExecutionEntity) { toolExecutions[execution.id] = execution }
        override suspend fun getToolExecutionsForTask(taskId: String): List<ToolExecutionEntity> =
            toolExecutions.values.filter { it.taskId == taskId }.sortedBy { it.createdAt }
    }

    private class RecordingAdapter(
        private val protocols: List<ApiProtocol>,
        private val caps: ProviderCapabilities,
        private val streamHandler: suspend (Int, ChatCompletionRequest) -> List<ChatStreamEvent> = { _, _ ->
            listOf(
                ChatStreamEvent.TextDelta("ok"),
                ChatStreamEvent.Completed("ok", usage = TokenUsage(10, 5, 15, "test-model", "p1"))
            )
        },
        private val completeHandler: suspend (ChatCompletionRequest) -> ChatStreamEvent.Completed = {
            ChatStreamEvent.Completed("summary ok", usage = TokenUsage(20, 10, 30, "test-model", "p1"))
        }
    ) : AiProviderAdapter {
        var turnCount = 0
        val capturedStreamRequests = mutableListOf<ChatCompletionRequest>()
        val capturedCompleteRequests = mutableListOf<ChatCompletionRequest>()

        override val supportedProtocols: List<ApiProtocol> = protocols
        override fun capabilities(provider: ProviderEntity): ProviderCapabilities = caps
        override suspend fun testConnection(provider: ProviderEntity, apiKey: String?) =
            ProviderConnectionResult(ConnectionStatus.CONNECTED, "OK")
        override suspend fun discoverModels(provider: ProviderEntity, apiKey: String?) =
            Result.success(emptyList<DiscoveredModel>())
        override suspend fun completeChat(provider: ProviderEntity, apiKey: String?, request: ChatCompletionRequest): Result<ChatStreamEvent.Completed> {
            capturedCompleteRequests.add(request)
            return Result.success(completeHandler(request))
        }
        override fun streamChat(provider: ProviderEntity, apiKey: String?, request: ChatCompletionRequest): Flow<ChatStreamEvent> = flow {
            turnCount++
            capturedStreamRequests.add(request)
            for (ev in streamHandler(turnCount, request)) {
                emit(ev)
            }
        }
    }

    private fun baseContext(language: AiResponseLanguage) = AgentExecutionContext(
        sessionId = "sess_1",
        taskId = "task_1",
        projectId = "proj_1",
        projectName = "DemoApp",
        projectDescription = null,
        projectDisplayPath = "/storage/emulated/0/AtonCodeProjects/DemoApp",
        storage = null,
        agentMode = AgentMode.BUILD,
        permissionMode = PermissionMode.ASK_EVERY_TIME,
        aiResponseLanguage = language
    )

    @Test
    fun `prompt builder adds no language rule when Auto is selected`() {
        val registry = AgentToolRegistry()
        val nativePrompt = AgentPromptBuilder.buildSystemPrompt(
            context = baseContext(AiResponseLanguage.AUTO),
            tools = registry.allTools(),
            useStructuredToolFallback = false
        )
        val structuredPrompt = AgentPromptBuilder.buildSystemPrompt(
            context = baseContext(AiResponseLanguage.AUTO),
            tools = registry.allTools(),
            useStructuredToolFallback = true
        )

        assertNull(AgentPromptBuilder.buildResponseLanguageRule(AiResponseLanguage.AUTO))
        assertNull(AgentPromptBuilder.buildSummaryLanguageRule(AiResponseLanguage.AUTO))
        assertFalse(nativePrompt.contains("LANGUAGE RULE"))
        assertFalse(structuredPrompt.contains("LANGUAGE RULE"))
        assertEquals(
            "You are ATON CODE, an Android coding assistant operating in BUILD mode. Active project: DemoApp.",
            AgentPromptBuilder.buildChatSystemPrompt("BUILD", "DemoApp", AiResponseLanguage.AUTO)
        )
        assertEquals(
            "You produce accurate technical conversation summaries preserving concrete symbols, files, and decisions.",
            AgentPromptBuilder.buildSummarySystemPrompt(AiResponseLanguage.AUTO)
        )
    }

    @Test
    fun `prompt builder appends Bengali rule at the very end for native and structured modes`() {
        val registry = AgentToolRegistry()
        val nativePrompt = AgentPromptBuilder.buildSystemPrompt(
            context = baseContext(AiResponseLanguage.BENGALI),
            tools = registry.allTools(),
            useStructuredToolFallback = false
        )
        val structuredPrompt = AgentPromptBuilder.buildSystemPrompt(
            context = baseContext(AiResponseLanguage.BENGALI),
            tools = registry.allTools(),
            useStructuredToolFallback = true
        )
        val expectedRule = AgentPromptBuilder.buildResponseLanguageRule(AiResponseLanguage.BENGALI)!!

        assertTrue(nativePrompt.endsWith(expectedRule))
        assertTrue(structuredPrompt.endsWith(expectedRule))
        assertTrue(structuredPrompt.indexOf("STRUCTURED TOOL CALLING FORMAT:") < structuredPrompt.indexOf("LANGUAGE RULE"))
        assertTrue(expectedRule.contains("Bengali (বাংলা)"))
        assertTrue(expectedRule.contains("Do NOT translate"))
        assertTrue(expectedRule.contains("question"))

        val summaryPrompt = AgentPromptBuilder.buildSummarySystemPrompt(AiResponseLanguage.BENGALI)
        assertTrue(summaryPrompt.contains("Bengali (বাংলা)"))
        assertTrue(summaryPrompt.startsWith("You produce accurate technical conversation summaries"))

        val chatPrompt = AgentPromptBuilder.buildChatSystemPrompt("PLAN", "DemoApp", AiResponseLanguage.BENGALI)
        assertTrue(chatPrompt.endsWith(expectedRule))
        assertTrue(chatPrompt.contains("Do not propose destructive mutations"))
    }

    @Test
    fun `prompt builder appends English rule at the very end for native and structured modes`() {
        val registry = AgentToolRegistry()
        val nativePrompt = AgentPromptBuilder.buildSystemPrompt(
            context = baseContext(AiResponseLanguage.ENGLISH),
            tools = registry.allTools(),
            useStructuredToolFallback = false
        )
        val structuredPrompt = AgentPromptBuilder.buildSystemPrompt(
            context = baseContext(AiResponseLanguage.ENGLISH),
            tools = registry.allTools(),
            useStructuredToolFallback = true
        )
        val expectedRule = AgentPromptBuilder.buildResponseLanguageRule(AiResponseLanguage.ENGLISH)!!

        assertTrue(nativePrompt.endsWith(expectedRule))
        assertTrue(structuredPrompt.endsWith(expectedRule))
        assertTrue(structuredPrompt.indexOf("STRUCTURED TOOL CALLING FORMAT:") < structuredPrompt.indexOf("LANGUAGE RULE"))
        assertTrue(expectedRule.contains("in English"))
        assertTrue(expectedRule.contains("Do NOT translate"))

        val summaryPrompt = AgentPromptBuilder.buildSummarySystemPrompt(AiResponseLanguage.ENGLISH)
        assertTrue(summaryPrompt.contains("in English"))
    }

    @Test
    fun `datastore persists ai response language and defaults to auto`() = runTest {
        val prefsFile = tempFolder.newFile("ai_lang_prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { prefsFile }
        val repo = UserPreferencesRepository(dataStore)

        assertEquals(AiResponseLanguage.AUTO, repo.preferencesFlow.first().aiResponseLanguage)
        assertEquals(AiResponseLanguage.AUTO, repo.aiResponseLanguageFlow.first())

        repo.setAiResponseLanguage(AiResponseLanguage.BENGALI)
        assertEquals(AiResponseLanguage.BENGALI, repo.preferencesFlow.first().aiResponseLanguage)
        assertEquals(AiResponseLanguage.BENGALI, repo.aiResponseLanguageFlow.first())
        val rawPrefs = dataStore.data.first()
        assertEquals("bn", rawPrefs[stringPreferencesKey("ai_response_language")])

        repo.setAiResponseLanguage(AiResponseLanguage.ENGLISH)
        assertEquals(AiResponseLanguage.ENGLISH, repo.preferencesFlow.first().aiResponseLanguage)
        assertEquals("en", dataStore.data.first()[stringPreferencesKey("ai_response_language")])

        repo.setAiResponseLanguage("auto")
        assertEquals(AiResponseLanguage.AUTO, repo.aiResponseLanguageFlow.first())

        dataStore.edit { it[stringPreferencesKey("ai_response_language")] = "unknown_lang" }
        assertEquals(AiResponseLanguage.AUTO, repo.aiResponseLanguageFlow.first())
    }

    @Test
    fun `chat repository reads latest ai response language at send and summary time for OpenAI and Anthropic`() = runTest {
        val store = FakeAgentStore()
        store.providers["openai"] = ProviderEntity(
            id = "openai",
            name = "OpenAI",
            category = "Frontier",
            baseUrl = "https://api.openai.com/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS.name,
            defaultModelId = "gpt-5",
            supportsStreaming = true,
            supportsToolCalling = true
        )
        store.providers["anthropic"] = ProviderEntity(
            id = "anthropic",
            name = "Anthropic",
            category = "Frontier",
            baseUrl = "https://api.anthropic.com/v1",
            protocol = ApiProtocol.ANTHROPIC_MESSAGES.name,
            defaultModelId = "claude-test",
            supportsStreaming = true,
            supportsToolCalling = true
        )
        store.keys["k1"] = ApiKeyMetadataEntity("k1", "openai", "Key", "sk-1", isEnabled = true, isDefault = true)
        store.keys["k2"] = ApiKeyMetadataEntity("k2", "anthropic", "Key", "sk-2", isEnabled = true, isDefault = true)
        store.sessions["s_oai"] = SessionEntity("s_oai", "OpenAI Chat", null, null, "openai", "gpt-5", AgentMode.BUILD.name)
        store.sessions["s_ant"] = SessionEntity("s_ant", "Anthropic Chat", null, null, "anthropic", "claude-test", AgentMode.BUILD.name)

        val openAiAdapter = RecordingAdapter(
            protocols = listOf(ApiProtocol.OPENAI_CHAT_COMPLETIONS),
            caps = ProviderCapabilities(supportsToolCalling = true)
        )
        val anthropicAdapter = RecordingAdapter(
            protocols = listOf(ApiProtocol.ANTHROPIC_MESSAGES),
            caps = ProviderCapabilities(supportsToolCalling = true)
        )
        val repo = ChatRepository(
            store = store,
            secretRetriever = { "secret" },
            adapterProvider = { p -> if (p.id == "anthropic") anthropicAdapter else openAiAdapter }
        )

        // 1. Default Auto -> no LANGUAGE RULE
        repo.sendMessage("s_oai", "hi").toList()
        assertFalse(openAiAdapter.capturedStreamRequests.last().systemPrompt.orEmpty().contains("LANGUAGE RULE"))

        // 2. Switch live to Bengali without recreating ChatRepository
        store.currentAiResponseLanguage = AiResponseLanguage.BENGALI
        repo.sendMessage("s_oai", "Explain build error").toList()
        val openAiSystem = openAiAdapter.capturedStreamRequests.last().systemPrompt.orEmpty()
        assertTrue(openAiSystem.endsWith(AgentPromptBuilder.buildResponseLanguageRule(AiResponseLanguage.BENGALI)!!))

        // 3. Anthropic receives the same rule
        store.currentAiResponseLanguage = AiResponseLanguage.ENGLISH
        repo.sendMessage("s_ant", "বাংলায় বলো").toList()
        val anthropicSystem = anthropicAdapter.capturedStreamRequests.last().systemPrompt.orEmpty()
        assertTrue(anthropicSystem.endsWith(AgentPromptBuilder.buildResponseLanguageRule(AiResponseLanguage.ENGLISH)!!))

        // 4. Summary prompt respects latest language
        for (i in 1..8) {
            store.upsertMessage(
                MessageEntity(
                    id = "m_$i",
                    sessionId = "s_oai",
                    role = if (i % 2 == 1) "user" else "assistant",
                    content = "turn $i",
                    status = MessageStatus.COMPLETED,
                    createdAt = 1000L + i
                )
            )
        }
        store.currentAiResponseLanguage = AiResponseLanguage.BENGALI
        val summaryRes = repo.summarizeOlderContext("s_oai", keepRecentCount = 2)
        assertTrue(summaryRes.isSuccess)
        val sumSys = openAiAdapter.capturedCompleteRequests.last().systemPrompt.orEmpty()
        assertTrue(sumSys.contains("Bengali (বাংলা)"))
    }

    @Test
    fun `agent structured tool fallback mode appends language rule to system and observation prompts`() = runTest {
        val projectRoot = tempFolder.newFolder("demo_proj")
        projectRoot.resolve("README.md").writeText("# Demo Project\n")

        val store = FakeAgentStore()
        store.projects["proj_1"] = ProjectEntity("proj_1", "DemoApp", "Desc", projectRoot.toURI().toString(), projectRoot.absolutePath)
        store.providers["openai"] = ProviderEntity(
            id = "openai",
            name = "OpenAI",
            category = "Custom",
            baseUrl = "https://example.local/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS.name,
            defaultModelId = "local-model",
            isLocal = true,
            supportsStreaming = true,
            supportsToolCalling = false
        )
        store.sessions["sess_1"] = SessionEntity("sess_1", "Structured Agent", "proj_1", "DemoApp", "openai", "local-model", AgentMode.BUILD.name)
        store.upsertMessage(MessageEntity("u1", "sess_1", "user", "Read README", status = MessageStatus.COMPLETED, createdAt = 1L))
        store.currentAiResponseLanguage = AiResponseLanguage.BENGALI

        val adapter = RecordingAdapter(
            protocols = listOf(ApiProtocol.OPENAI_CHAT_COMPLETIONS),
            caps = ProviderCapabilities(supportsToolCalling = false, supportsStructuredOutput = false),
            streamHandler = { turn, _ ->
                if (turn == 1) {
                    val callText = """
                        ```tool
                        {"name":"read_file","args":{"path":"README.md"}}
                        ```
                    """.trimIndent()
                    listOf(ChatStreamEvent.Completed(callText, usage = TokenUsage(10, 10, 20, "local-model", "openai")))
                } else {
                    listOf(ChatStreamEvent.Completed("README পড়া হয়েছে।", usage = TokenUsage(15, 8, 23, "local-model", "openai")))
                }
            }
        )

        val registry = AgentToolRegistry()
        val pm = AgentPermissionManager({ store.getPermissionRules() }, { store.upsertPermissionRule(it) })
        val executor = AgentToolExecutor(registry, store, pm)
        val controller = AgentLoopController(
            store = store,
            toolRegistry = registry,
            toolExecutor = executor,
            secretRetriever = { "" },
            adapterProvider = { adapter }
        )

        val events = mutableListOf<AgentEvent>()
        val result = controller.runTask(
            context = AgentExecutionContext(
                sessionId = "sess_1",
                taskId = "task_1",
                projectId = "proj_1",
                projectName = "DemoApp",
                projectDescription = "Desc",
                projectDisplayPath = projectRoot.absolutePath,
                storage = LocalDirectoryFileStore(projectRoot),
                agentMode = AgentMode.BUILD,
                permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
                toolCallingMode = ToolCallingMode.TEXT,
                aiResponseLanguage = AiResponseLanguage.AUTO // resolved dynamically via store.getAiResponseLanguage()
            ),
            userPrompt = "Read README",
            onEvent = { events.add(it) },
            approvalRequester = { PermissionDecision.ALLOW_ONCE }
        )

        assertEquals(AgentRunStatus.COMPLETED, result.status)
        assertEquals(2, adapter.capturedStreamRequests.size)
        val firstReq = adapter.capturedStreamRequests[0]
        val firstSystem = firstReq.systemPrompt.orEmpty()
        assertTrue(firstSystem.contains("STRUCTURED TOOL CALLING FORMAT:"))
        assertTrue(firstSystem.endsWith(AgentPromptBuilder.buildResponseLanguageRule(AiResponseLanguage.BENGALI)!!))

        val secondReq = adapter.capturedStreamRequests[1]
        val observationMsg = secondReq.messages.last { it.role == "user" }.content
        assertTrue(observationMsg.contains("Observed tool results:"))
        assertTrue(observationMsg.contains("Bengali (বাংলা)"))
    }
}
