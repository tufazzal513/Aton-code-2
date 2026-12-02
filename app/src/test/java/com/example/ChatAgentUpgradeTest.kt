package com.example

import com.atoncode.app.core.agent.AgentEvent
import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentLoopController
import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.AgentStore
import com.atoncode.app.core.agent.AgentToolExecutor
import com.atoncode.app.core.agent.AgentToolRegistry
import com.atoncode.app.core.agent.CreatedProjectWorkspaceInfo
import com.atoncode.app.core.agent.StructuredToolCallParser
import com.atoncode.app.core.agent.StructuredToolParseResult
import com.atoncode.app.core.ai.AiProviderAdapter
import com.atoncode.app.core.ai.ChatCompletionRequest
import com.atoncode.app.core.ai.ChatStreamEvent
import com.atoncode.app.core.ai.DiscoveredModel
import com.atoncode.app.core.ai.ProviderCapabilities
import com.atoncode.app.core.ai.ProviderConnectionResult
import com.atoncode.app.core.ai.ProviderError
import com.atoncode.app.core.ai.ProviderErrorClassifier
import com.atoncode.app.core.ai.ProviderErrorType
import com.atoncode.app.core.ai.TokenUsage
import com.atoncode.app.core.database.AgentTaskEntity
import com.atoncode.app.core.database.AgentTaskStatus
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.FileChangeEntity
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
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ToolCallingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ChatAgentUpgradeTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private class InMemoryUpgradeStore : AgentStore {
        val sessions = linkedMapOf<String, SessionEntity>()
        val messages = linkedMapOf<String, MessageEntity>()
        val projects = linkedMapOf<String, ProjectEntity>()
        val providers = linkedMapOf<String, ProviderEntity>()
        val keys = linkedMapOf<String, ApiKeyMetadataEntity>()
        val models = linkedMapOf<String, ModelEntity>()
        val connections = linkedMapOf<String, ProviderConnectionEntity>()
        val rules = linkedMapOf<String, PermissionRuleEntity>()
        val tasks = linkedMapOf<String, AgentTaskEntity>()
        val toolExecutions = linkedMapOf<String, ToolExecutionEntity>()
        val fileChanges = linkedMapOf<String, FileChangeEntity>()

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
        override suspend fun getProject(projectId: String): ProjectEntity? = projects[projectId]
        override suspend fun getPermissionRules(): List<PermissionRuleEntity> = rules.values.toList()
        override suspend fun upsertPermissionRule(rule: PermissionRuleEntity) { rules[rule.id] = rule }
        override suspend fun upsertAgentTask(task: AgentTaskEntity) { tasks[task.id] = task }
        override suspend fun getAgentTask(taskId: String): AgentTaskEntity? = tasks[taskId]
        override suspend fun getAgentTasksForSession(sessionId: String): List<AgentTaskEntity> =
            tasks.values.filter { it.sessionId == sessionId }.sortedByDescending { it.startedAt }
        override suspend fun upsertToolExecution(execution: ToolExecutionEntity) { toolExecutions[execution.id] = execution }
        override suspend fun getToolExecutionsForTask(taskId: String): List<ToolExecutionEntity> =
            toolExecutions.values.filter { it.taskId == taskId }.sortedBy { it.createdAt }
        override suspend fun insertFileChange(change: FileChangeEntity) { fileChanges[change.id] = change }
        override suspend fun getFileChangeById(changeId: String): FileChangeEntity? = fileChanges[changeId]
        override suspend fun getActiveFileChangesForTask(taskId: String): List<FileChangeEntity> =
            fileChanges.values.filter { it.taskId == taskId && !it.isUndone }.sortedByDescending { it.createdAt }
        override suspend fun getLatestActiveFileChangeForSession(sessionId: String): FileChangeEntity? =
            fileChanges.values.filter { it.sessionId == sessionId && !it.isUndone }.maxByOrNull { it.createdAt }
        override suspend fun setFileChangeUndone(changeId: String, undone: Boolean) {
            fileChanges[changeId]?.let { fileChanges[changeId] = it.copy(isUndone = undone) }
        }
    }

    private class ScriptedUpgradeAdapter(
        private val caps: ProviderCapabilities = ProviderCapabilities(supportsToolCalling = true, supportsStructuredOutput = true),
        private val handler: suspend (Int, ChatCompletionRequest) -> List<ChatStreamEvent>
    ) : AiProviderAdapter {
        var turnCount = 0
        val capturedRequests = mutableListOf<ChatCompletionRequest>()

        override val supportedProtocols = listOf(ApiProtocol.OPENAI_CHAT_COMPLETIONS)
        override fun capabilities(provider: ProviderEntity) = caps
        override suspend fun testConnection(provider: ProviderEntity, apiKey: String?) =
            ProviderConnectionResult(ConnectionStatus.CONNECTED, "OK")
        override suspend fun discoverModels(provider: ProviderEntity, apiKey: String?) =
            Result.success(emptyList<DiscoveredModel>())
        override suspend fun completeChat(provider: ProviderEntity, apiKey: String?, request: ChatCompletionRequest) =
            Result.failure<ChatStreamEvent.Completed>(UnsupportedOperationException())
        override fun streamChat(provider: ProviderEntity, apiKey: String?, request: ChatCompletionRequest): Flow<ChatStreamEvent> = flow {
            turnCount++
            capturedRequests.add(request)
            for (ev in handler(turnCount, request)) {
                emit(ev)
            }
        }
    }

    private fun seedStore(store: InMemoryUpgradeStore, projectId: String? = "proj_1") {
        if (projectId != null) {
            store.projects[projectId] = ProjectEntity(projectId, "DemoApp", "Test", "file:///demo", "/demo")
        }
        store.providers["openai"] = ProviderEntity(
            id = "openai",
            name = "OpenAI",
            category = "Frontier",
            baseUrl = "https://api.openai.com/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS.name,
            defaultModelId = "gpt-test",
            supportsStreaming = true,
            supportsToolCalling = true
        )
        store.keys["key_1"] = ApiKeyMetadataEntity("key_1", "openai", "Main", "sk-***1", isEnabled = true, isDefault = true)
        store.models["m_1"] = ModelEntity(
            id = "m_1",
            providerId = "openai",
            modelId = "gpt-test",
            displayName = "GPT Test",
            supportsToolCalling = true,
            supportsStructuredOutput = true
        )
        store.sessions["sess_1"] = SessionEntity(
            id = "sess_1",
            title = "Upgrade Session",
            projectId = projectId,
            projectName = if (projectId != null) "DemoApp" else null,
            providerId = "openai",
            modelId = "gpt-test",
            agentMode = AgentMode.BUILD.name
        )
        store.messages["msg_u1"] = MessageEntity(
            id = "msg_u1",
            sessionId = "sess_1",
            role = "user",
            content = "Do task",
            status = MessageStatus.COMPLETED,
            createdAt = 1000L
        )
    }

    @Test
    fun `structured parser parses single and multiple tool blocks with preamble and ignores kotlin blocks`() {
        val single = """
            Let me inspect that file first.
            ```tool
            {"name": "read_file", "args": {"path": "README.md"}}
            ```
        """.trimIndent()
        val res1 = StructuredToolCallParser.parse(single)
        assertTrue(res1 is StructuredToolParseResult.ToolCalls)
        res1 as StructuredToolParseResult.ToolCalls
        assertEquals(1, res1.calls.size)
        assertEquals("read_file", res1.calls[0].name)
        assertTrue(res1.calls[0].argumentsJson.contains("README.md"))
        assertEquals("Let me inspect that file first.", res1.preambleText)

        val multi = """
            Step 1:
            ```tool
            {"name": "read_file", "arguments": {"path": "a.txt"}}
            ```
            ```tool
            {"name": "run_command", "args": {"command": "echo ok"}}
            ```
        """.trimIndent()
        val res2 = StructuredToolCallParser.parse(multi)
        assertTrue(res2 is StructuredToolParseResult.ToolCalls)
        res2 as StructuredToolParseResult.ToolCalls
        assertEquals(2, res2.calls.size)
        assertEquals("read_file", res2.calls[0].name)
        assertEquals("run_command", res2.calls[1].name)

        val proseOnly = "Here is some Kotlin code:\n```kotlin\nfun hi() = Unit\n```"
        assertEquals(StructuredToolParseResult.NotAToolCall, StructuredToolCallParser.parse(proseOnly))
    }

    @Test
    fun `error classifier detects 422 unsupported tool calling and never returns literal null`() {
        val err422 = ProviderErrorClassifier.classifyHttpError(
            422,
            """{"error":{"message":"tool_choice and tools are not supported by this model"}}"""
        )
        assertEquals(ProviderErrorType.UNSUPPORTED_TOOL_CALLING, err422.type)

        val ioNullErr = ProviderErrorClassifier.classifyThrowable(IOException())
        assertFalse(ioNullErr.message.isBlank())
        assertNotEquals("null", ioNullErr.message.lowercase())
        assertFalse(ioNullErr.message.contains(": null", ignoreCase = true))

        val sanitizedNull = ProviderErrorClassifier.sanitizeErrorString("null", "Fallback error")
        assertNotEquals("null", sanitizedNull.lowercase())
        assertTrue(sanitizedNull.isNotBlank())

        val sanitizedThrowable = ProviderErrorClassifier.sanitizeThrowableMessage(
            RuntimeException(null as String?),
            "Fallback error"
        )
        assertNotEquals("null", sanitizedThrowable.lowercase())
        assertTrue(sanitizedThrowable.isNotBlank())
    }

    @Test
    fun `agent loop auto mode switches to text fallback on unsupported tool error and completes`() = runTest {
        val root = tempFolder.newFolder("proj_fallback")
        File(root, "hello.txt").writeText("Hello from file")
        val store = InMemoryUpgradeStore()
        seedStore(store)
        val pm = AgentPermissionManager({ store.getPermissionRules() }, { store.upsertPermissionRule(it) })
        val reg = AgentToolRegistry(includeWorkspaceShellTools = true)

        var switchedMode: ToolCallingMode? = null
        val events = mutableListOf<AgentEvent>()
        val adapter = ScriptedUpgradeAdapter { turn, _ ->
            when (turn) {
                1 -> listOf(
                    ChatStreamEvent.Error(
                        ProviderError(
                            type = ProviderErrorType.UNSUPPORTED_TOOL_CALLING,
                            message = "Model does not support native function tools",
                            httpCode = 422
                        )
                    )
                )
                2 -> listOf(
                    ChatStreamEvent.Completed(
                        fullText = "```tool\n{\"name\":\"read_file\",\"args\":{\"path\":\"hello.txt\"}}\n```",
                        toolCalls = emptyList(),
                        usage = TokenUsage(10, 5, 15, "gpt-test", "openai")
                    )
                )
                else -> listOf(
                    ChatStreamEvent.Completed(
                        fullText = "The file says: Hello from file.",
                        toolCalls = emptyList(),
                        usage = TokenUsage(12, 8, 20, "gpt-test", "openai")
                    )
                )
            }
        }

        val loop = AgentLoopController(store, reg, AgentToolExecutor(reg, store, pm), { "sk-test" }, { adapter })
        val ctx = AgentExecutionContext(
            sessionId = "sess_1",
            taskId = "task_fallback",
            projectId = "proj_1",
            projectName = "DemoApp",
            projectDescription = "Test",
            projectDisplayPath = root.absolutePath,
            storage = LocalDirectoryFileStore(root),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            toolCallingMode = ToolCallingMode.AUTO,
            onAutoSwitchToolCallingMode = { _, _, newMode -> switchedMode = newMode }
        )

        val task = loop.runTask(ctx, "Read hello.txt", onEvent = { events.add(it) }, approvalRequester = { PermissionDecision.ALLOW_ONCE })
        assertEquals(AgentTaskStatus.COMPLETED, task.status)
        assertEquals(ToolCallingMode.TEXT, switchedMode)
        assertTrue(events.any { it is AgentEvent.FallbackNotice && it.message.contains("text tool-calling", ignoreCase = true) })
        assertTrue(adapter.capturedRequests[0].tools.isNotEmpty())
        assertTrue(adapter.capturedRequests[1].tools.isEmpty())
        assertTrue(adapter.capturedRequests[1].systemPrompt.orEmpty().contains("```tool"))
    }

    @Test
    fun `agent loop off mode omits tools and completes directly`() = runTest {
        val root = tempFolder.newFolder("proj_off")
        val store = InMemoryUpgradeStore()
        seedStore(store)
        val pm = AgentPermissionManager({ store.getPermissionRules() }, { store.upsertPermissionRule(it) })
        val reg = AgentToolRegistry(includeWorkspaceShellTools = true)

        val adapter = ScriptedUpgradeAdapter { _, _ ->
            listOf(ChatStreamEvent.Completed("Plain answer without tools.", emptyList()))
        }
        val loop = AgentLoopController(store, reg, AgentToolExecutor(reg, store, pm), { "sk-test" }, { adapter })
        val ctx = AgentExecutionContext(
            sessionId = "sess_1",
            taskId = "task_off",
            projectId = "proj_1",
            projectName = "DemoApp",
            projectDescription = "Test",
            projectDisplayPath = root.absolutePath,
            storage = LocalDirectoryFileStore(root),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            toolCallingMode = ToolCallingMode.OFF
        )

        val task = loop.runTask(ctx, "Just say hi", onEvent = {}, approvalRequester = { PermissionDecision.ALLOW_ONCE })
        assertEquals(AgentTaskStatus.COMPLETED, task.status)
        assertTrue(adapter.capturedRequests.single().tools.isEmpty())
    }

    @Test
    fun `create_project refreshes context in same agent loop and run_command enforces safety and executes`() = runBlocking {
        val newProjDir = tempFolder.newFolder("created_workspace")
        val store = InMemoryUpgradeStore()
        seedStore(store, projectId = null)
        val pm = AgentPermissionManager({ store.getPermissionRules() }, { store.upsertPermissionRule(it) })
        val reg = AgentToolRegistry(includeWorkspaceShellTools = true)

        val createdEntity = ProjectEntity(
            id = "proj_new",
            name = "py-cli",
            description = "Python helper",
            treeUri = newProjDir.toURI().toString(),
            displayPath = newProjDir.absolutePath
        )

        val adapter = ScriptedUpgradeAdapter { turn, _ ->
            when (turn) {
                1 -> listOf(
                    ChatStreamEvent.Completed(
                        fullText = "",
                        toolCalls = listOf(
                            com.atoncode.app.core.ai.ProviderToolCall(
                                id = "c1",
                                name = "create_project",
                                argumentsJson = """{"name":"py-cli","description":"Python helper"}"""
                            )
                        )
                    )
                )
                2 -> listOf(
                    ChatStreamEvent.Completed(
                        fullText = "",
                        toolCalls = listOf(
                            com.atoncode.app.core.ai.ProviderToolCall(
                                id = "c2",
                                name = "run_command",
                                argumentsJson = """{"command":"echo workspace_ok"}"""
                            )
                        )
                    )
                )
                else -> listOf(ChatStreamEvent.Completed("Project created and command succeeded.", emptyList()))
            }
        }

        val loop = AgentLoopController(store, reg, AgentToolExecutor(reg, store, pm), { "sk-test" }, { adapter })
        val initialCtx = AgentExecutionContext(
            sessionId = "sess_1",
            taskId = "task_create_run",
            projectId = null,
            projectName = null,
            projectDescription = "",
            projectDisplayPath = null,
            storage = null,
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            autoApproveCommands = true,
            projectCreator = { name, _, desc ->
                store.projects["proj_new"] = createdEntity.copy(name = name, description = desc.orEmpty())
                Result.success(
                    CreatedProjectWorkspaceInfo(
                        projectId = "proj_new",
                        projectName = name,
                        projectDescription = desc.orEmpty(),
                        projectDisplayPath = newProjDir.absolutePath
                    )
                )
            },
            contextRefresher = { current ->
                current.copy(
                    projectId = "proj_new",
                    projectName = "py-cli",
                    projectDescription = "Python helper",
                    projectDisplayPath = newProjDir.absolutePath,
                    storage = LocalDirectoryFileStore(newProjDir)
                )
            }
        )

        val task = loop.runTask(initialCtx, "Create project and echo", onEvent = {}, approvalRequester = { PermissionDecision.ALLOW_ONCE })
        assertEquals(AgentTaskStatus.COMPLETED, task.status)
        assertEquals("proj_new", task.projectId)
        assertTrue(adapter.capturedRequests[2].systemPrompt.orEmpty().contains("py-cli"))

        val toolExecs = store.getToolExecutionsForTask("task_create_run")
        val runExec = toolExecs.first { it.toolName == "run_command" }
        assertTrue(runExec.resultText.contains("workspace_ok"))

        // Direct RunCommandTool boundary tests: Plan mode, SAF content://, and workingDirectory escape
        val runTool = reg.getTool("run_command")!!
        val validCtx = AgentExecutionContext(
            sessionId = "sess_1",
            taskId = "task_cmd",
            projectId = "proj_new",
            projectName = "py-cli",
            projectDescription = "",
            projectDisplayPath = newProjDir.absolutePath,
            storage = LocalDirectoryFileStore(newProjDir),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            commandTimeoutSeconds = 10
        )

        val planDenied = runTool.execute(
            buildJsonObject { put("command", "echo blocked") },
            validCtx.copy(agentMode = AgentMode.PLAN)
        )
        assertFalse(planDenied.isSuccess)
        assertTrue(planDenied.errorMessage!!.contains("Plan Mode", ignoreCase = true))

        val safDenied = runTool.execute(
            buildJsonObject { put("command", "echo blocked") },
            validCtx.copy(projectDisplayPath = "content://com.android.externalstorage.documents/tree/primary%3ACode")
        )
        assertFalse(safDenied.isSuccess)
        assertTrue(safDenied.errorMessage!!.contains("content://", ignoreCase = true))

        val escapeDenied = runTool.execute(
            buildJsonObject {
                put("command", "pwd")
                put("workingDirectory", "../outside")
            },
            validCtx
        )
        assertFalse(escapeDenied.isSuccess)
        assertTrue(escapeDenied.errorMessage!!.contains("outside", ignoreCase = true))

        val timedOut = runTool.execute(
            buildJsonObject {
                put("command", "sleep 8")
                put("timeoutSeconds", 5)
            },
            validCtx
        )
        assertFalse(timedOut.isSuccess)
        assertTrue(timedOut.errorMessage!!.contains("timed out", ignoreCase = true))
    }
}
