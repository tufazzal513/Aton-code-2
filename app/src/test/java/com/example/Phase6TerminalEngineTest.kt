package com.example

import com.atoncode.app.core.agent.AgentEvent
import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentLoopController
import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.AgentPromptBuilder
import com.atoncode.app.core.agent.AgentStore
import com.atoncode.app.core.agent.AgentToolExecutor
import com.atoncode.app.core.agent.AgentToolRegistry
import com.atoncode.app.core.agent.ToolExecutionSessionState
import com.atoncode.app.core.ai.AiProviderAdapter
import com.atoncode.app.core.ai.ChatCompletionRequest
import com.atoncode.app.core.ai.ChatStreamEvent
import com.atoncode.app.core.ai.DiscoveredModel
import com.atoncode.app.core.ai.ProviderCapabilities
import com.atoncode.app.core.ai.ProviderConnectionResult
import com.atoncode.app.core.ai.ProviderToolCall
import com.atoncode.app.core.ai.TokenUsage
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.database.TerminalExecutionStatus
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.terminal.AndroidShellBackend
import com.atoncode.app.core.terminal.CommandRiskClassifier
import com.atoncode.app.core.terminal.DetectedExecutable
import com.atoncode.app.core.terminal.InMemoryTerminalHistoryStore
import com.atoncode.app.core.terminal.ShellCommandParser
import com.atoncode.app.core.terminal.TerminalApprovalDecision
import com.atoncode.app.core.terminal.TerminalBackend
import com.atoncode.app.core.terminal.TerminalBackendOutcome
import com.atoncode.app.core.terminal.TerminalCommand
import com.atoncode.app.core.terminal.TerminalEngine
import com.atoncode.app.core.terminal.TerminalEngineConfig
import com.atoncode.app.core.terminal.TerminalEnvironmentInfo
import com.atoncode.app.core.terminal.TerminalEvent
import com.atoncode.app.core.terminal.TerminalHistoryRepository
import com.atoncode.app.core.terminal.TerminalPermissionManager
import com.atoncode.app.core.terminal.TerminalPermissionOutcome
import com.atoncode.app.core.terminal.TerminalProcessHandle
import com.atoncode.app.core.terminal.TerminalProcessManager
import com.atoncode.app.core.terminal.TerminalSecretRedactor
import com.atoncode.app.core.terminal.TerminalSessionManager
import com.atoncode.app.core.terminal.WorkingDirectoryValidator
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.TerminalApprovalMode
import com.atoncode.app.domain.model.TerminalCommandCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.util.UUID

class Phase6TerminalEngineTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private class FakeTerminalBackend(
        var envProvider: (File, File, File) -> TerminalEnvironmentInfo = { wd, files, cache ->
            TerminalEnvironmentInfo(
                shellPath = "/bin/sh",
                shellName = "sh",
                shellVersion = "POSIX sh (test)",
                isShellAvailable = true,
                currentWorkingDirectory = wd.absolutePath,
                defaultWorkspaceDirectory = File(files, "terminal_workspace").absolutePath,
                appFilesDirectory = files.absolutePath,
                appCacheDirectory = cache.absolutePath,
                androidUidSummary = "Test UID",
                utilities = listOf(DetectedExecutable("ls", "/bin/ls", true), DetectedExecutable("pwd", "/bin/pwd", true)),
                devTools = listOf(DetectedExecutable("git", null, false), DetectedExecutable("node", null, false)),
                limitations = listOf("Sandbox test backend")
            )
        },
        var handler: suspend (
            command: TerminalCommand,
            dir: File,
            onHandle: (TerminalProcessHandle) -> Unit,
            onEvent: suspend (TerminalEvent) -> Unit
        ) -> TerminalBackendOutcome = { cmd, _, onHandle, onEvent ->
            val handle = object : TerminalProcessHandle {
                override val handleId: String = UUID.randomUUID().toString()
                private var alive = true
                override fun isAlive(): Boolean = alive
                override fun writeStdin(input: String): Boolean = true
                override fun closeStdin() {}
                override fun terminate(graceMs: Long) { alive = false }
            }
            onHandle(handle)
            onEvent(TerminalEvent.StdoutChunk(cmd.terminalSessionId, cmd.id, "ok:${cmd.rawCommand}"))
            handle.terminate()
            TerminalBackendOutcome(exitCode = 0)
        }
    ) : TerminalBackend {
        override val backendName: String = "FakeTestBackend"
        override val supportsPersistentShellState: Boolean = false

        override suspend fun detectEnvironment(
            workingDir: File,
            appFilesDir: File,
            appCacheDir: File
        ): TerminalEnvironmentInfo = envProvider(workingDir, appFilesDir, appCacheDir)

        override suspend fun execute(
            command: TerminalCommand,
            validatedWorkingDir: File,
            onHandleCreated: (TerminalProcessHandle) -> Unit,
            onEvent: suspend (TerminalEvent) -> Unit
        ): TerminalBackendOutcome = handler(command, validatedWorkingDir, onHandleCreated, onEvent)
    }

    private class InMemoryAgentStore : AgentStore {
        val sessions = linkedMapOf<String, SessionEntity>()
        val messages = linkedMapOf<String, MessageEntity>()
        val projects = linkedMapOf<String, ProjectEntity>()
        val providers = linkedMapOf<String, ProviderEntity>()
        val keys = linkedMapOf<String, ApiKeyMetadataEntity>()
        val models = linkedMapOf<String, ModelEntity>()
        val connections = linkedMapOf<String, ProviderConnectionEntity>()
        val rules = linkedMapOf<String, PermissionRuleEntity>()
        val toolExecutions = linkedMapOf<String, ToolExecutionEntity>()

        override suspend fun getSession(sessionId: String): SessionEntity? = sessions[sessionId]
        override suspend fun upsertSession(session: SessionEntity) { sessions[session.id] = session }
        override suspend fun recordSessionTokenUsage(sessionId: String, inputTokens: Int, outputTokens: Int, totalTokens: Int) {}
        override suspend fun getMessagesForSession(sessionId: String): List<MessageEntity> =
            messages.values.filter { it.sessionId == sessionId }.sortedBy { it.createdAt }
        override suspend fun getMessageById(messageId: String): MessageEntity? = messages[messageId]
        override suspend fun upsertMessage(message: MessageEntity) { messages[message.id] = message }
        override suspend fun updateStreamingContent(messageId: String, content: String, status: String) {}
        override suspend fun deleteMessageById(messageId: String) { messages.remove(messageId) }
        override suspend fun deleteMessagesAfter(sessionId: String, afterTimestamp: Long) {}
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
        override suspend fun getToolExecutionsForTask(taskId: String): List<ToolExecutionEntity> =
            toolExecutions.values.filter { it.taskId == taskId }
        override suspend fun upsertToolExecution(execution: ToolExecutionEntity) { toolExecutions[execution.id] = execution }
    }

    private fun buildEngine(
        backend: TerminalBackend = FakeTerminalBackend(),
        config: TerminalEngineConfig = TerminalEngineConfig()
    ): Triple<TerminalEngine, InMemoryTerminalHistoryStore, File> {
        val filesDir = tempFolder.newFolder("files_${UUID.randomUUID().toString().take(6)}")
        val cacheDir = tempFolder.newFolder("cache_${UUID.randomUUID().toString().take(6)}")
        val store = InMemoryTerminalHistoryStore()
        val permManager = TerminalPermissionManager(
            rulesProvider = { store.getPermissionRules() },
            ruleSaver = { store.upsertPermissionRule(it) }
        )
        val engine = TerminalEngine(
            appFilesDir = filesDir,
            appCacheDir = cacheDir,
            backend = backend,
            permissionManager = permManager,
            processManager = TerminalProcessManager(),
            historyRepository = TerminalHistoryRepository(store),
            historyStore = store,
            sessionManager = TerminalSessionManager(),
            configProvider = { config }
        )
        return Triple(engine, store, filesDir)
    }

    @Test
    fun `test 01 environment detection inspects real workspace honestly without fabricating tools`() = runTest {
        val filesDir = tempFolder.newFolder("env_files")
        val cacheDir = tempFolder.newFolder("env_cache")
        val workspace = File(filesDir, "terminal_workspace").apply { mkdirs() }
        val realBackend = AndroidShellBackend()
        val info = realBackend.detectEnvironment(workspace, filesDir, cacheDir)

        assertEquals(workspace.absolutePath, info.currentWorkingDirectory)
        assertTrue(info.limitations.isNotEmpty())
        val bogus = info.devTools.firstOrNull { it.name == "nonexistent_tool_xyz" }
        assertNull(bogus)
        if (File("/bin/sh").exists() || File("/system/bin/sh").exists()) {
            assertTrue(info.isShellAvailable)
            assertNotNull(info.shellPath)
        }
    }

    @Test
    fun `test 02 real POSIX shell smoke command captures stdout stderr and non-zero exit codes`() = runBlocking {
        val (engine, _, _) = buildEngine(
            backend = AndroidShellBackend(),
            config = TerminalEngineConfig(approvalMode = TerminalApprovalMode.ALLOW_SAFE_COMMANDS)
        )
        val env = engine.detectEnvironment()
        if (!env.isShellAvailable) return@runBlocking

        val okRes = engine.executeCommand("pwd")
        assertTrue(okRes.isSuccess)
        assertEquals(0, okRes.exitCode)
        assertTrue(okRes.stdout.isNotBlank())

        val failRes = engine.executeCommand("ls definitely_missing_file_phase6_xyz") { TerminalApprovalDecision.ALLOW_ONCE }
        assertEquals(TerminalExecutionStatus.FAILED, failRes.status)
        assertFalse(failRes.isSuccess)
        assertTrue((failRes.exitCode ?: 0) != 0)
        assertTrue(failRes.stderr.isNotBlank() || failRes.combinedOutput.isNotBlank())
    }

    @Test
    fun `test 03 working directory validator allows app workspace even under app-data prefix and blocks traversal or other apps`() {
        val fakeAppUserRoot = tempFolder.newFolder("app_data_root")
        val fakeFiles = File(fakeAppUserRoot, "data/user/0/com.atoncode.app/files/terminal_workspace").apply { mkdirs() }
        val subDir = File(fakeFiles, "sub").apply { mkdirs() }

        assertTrue(WorkingDirectoryValidator.validateDirectory(fakeFiles, listOf(fakeFiles)).isSuccess)
        assertTrue(WorkingDirectoryValidator.validateDirectory(subDir, listOf(fakeFiles)).isSuccess)
        assertTrue(WorkingDirectoryValidator.validateDirectory(File(fakeFiles, "../../shared_prefs"), listOf(fakeFiles)).isFailure)
        assertTrue(WorkingDirectoryValidator.validateDirectory(File("/data/user/0/com.other.app/files"), listOf(fakeFiles)).isFailure)
        assertTrue(WorkingDirectoryValidator.validateDirectory(File("/system/bin"), listOf(fakeFiles)).isFailure)
        assertFalse(WorkingDirectoryValidator.isProtectedPathString(fakeFiles.absolutePath))
        assertTrue(WorkingDirectoryValidator.isProtectedPathString("/data/user/0/com.atoncode.app/shared_prefs"))
        assertTrue(WorkingDirectoryValidator.isProtectedPathString("/data/user/0/com.other.app/files"))
    }

    @Test
    fun `test 04 builtin cd persists CWD per session and rejects traversal outside allowed roots`() = runTest {
        val (engine, _, _) = buildEngine(config = TerminalEngineConfig(approvalMode = TerminalApprovalMode.ASK_EVERY_TIME))
        val session = engine.getOrCreateDefaultSession()
        val workspace = engine.defaultWorkspaceDir()
        val sub = File(workspace, "nested").apply { mkdirs() }

        val cdIn = engine.executeCommand("cd nested", terminalSessionId = session.id)
        assertTrue(cdIn.isSuccess)
        assertEquals(sub.canonicalFile.absolutePath, session.currentWorkingDirectory().absolutePath)

        val cdOut = engine.executeCommand("cd ..", terminalSessionId = session.id)
        assertTrue(cdOut.isSuccess)
        assertEquals(workspace.canonicalFile.absolutePath, session.currentWorkingDirectory().absolutePath)

        val cdEscape = engine.executeCommand("cd ../../etc", terminalSessionId = session.id)
        assertEquals(TerminalExecutionStatus.BLOCKED, cdEscape.status)
        assertEquals(workspace.canonicalFile.absolutePath, session.currentWorkingDirectory().absolutePath)
    }

    @Test
    fun `test 05 symlink directory escape is rejected by canonical root check`() = runTest {
        val (engine, _, _) = buildEngine()
        val outside = tempFolder.newFolder("outside_root")
        val workspace = engine.defaultWorkspaceDir()
        val linkFile = File(workspace, "link_outside").toPath()
        val created = runCatching { Files.createSymbolicLink(linkFile, outside.toPath()) }.isSuccess
        if (!created) return@runTest

        val res = engine.executeCommand("cd link_outside")
        assertEquals(TerminalExecutionStatus.BLOCKED, res.status)
    }

    @Test
    fun `test 06 command parser risk classifier and blocked dangerous patterns work accurately`() {
        val parsed = ShellCommandParser.parse("echo \"hello world\" | grep hello")
        assertNull(parsed.parseError)
        assertTrue(parsed.hasChainingOrPipe)
        assertEquals(2, parsed.segments.size)

        val workDir = tempFolder.newFolder("risk_wd")
        val suEval = CommandRiskClassifier.classify(ShellCommandParser.parse("su -c id"), workDir, listOf(workDir))
        assertEquals(CommandRiskLevel.BLOCKED, suEval.riskLevel)

        val substEval = CommandRiskClassifier.classify(ShellCommandParser.parse("echo \$(whoami)"), workDir, listOf(workDir))
        assertEquals(CommandRiskLevel.BLOCKED, substEval.riskLevel)

        val lsEval = CommandRiskClassifier.classify(ShellCommandParser.parse("ls -la"), workDir, listOf(workDir))
        assertEquals(CommandRiskLevel.SAFE, lsEval.riskLevel)
        assertEquals(TerminalCommandCategory.READ_ONLY, lsEval.category)

        val curlEval = CommandRiskClassifier.classify(ShellCommandParser.parse("curl https://example.com"), workDir, listOf(workDir))
        assertEquals(CommandRiskLevel.HIGH_RISK, curlEval.riskLevel)
        assertEquals(TerminalCommandCategory.NETWORK, curlEval.category)
        assertFalse(TerminalPermissionManager.isAlwaysAllowPermitted(curlEval))
    }

    @Test
    fun `test 06b a person may run bash but an agent may not`() {
        val workDir = tempFolder.newFolder("shell_wd")

        // A human at the terminal: allowed, but only behind approval.
        val human = CommandRiskClassifier.classify(
            ShellCommandParser.parse("bash -c 'echo hi'"), workDir, listOf(workDir), interactive = true
        )
        assertEquals(CommandRiskLevel.HIGH_RISK, human.riskLevel)
        assertFalse(TerminalPermissionManager.isAlwaysAllowPermitted(human))

        // The agent must never reach a nested shell: it would hide what runs.
        val agent = CommandRiskClassifier.classify(
            ShellCommandParser.parse("bash -c 'echo hi'"), workDir, listOf(workDir), interactive = false
        )
        assertEquals(CommandRiskLevel.BLOCKED, agent.riskLevel)

        // Same split for the code-reinterpreting builtins.
        val humanEval = CommandRiskClassifier.classify(
            ShellCommandParser.parse("eval echo hi"), workDir, listOf(workDir), interactive = true
        )
        assertEquals(CommandRiskLevel.HIGH_RISK, humanEval.riskLevel)
        val agentEval = CommandRiskClassifier.classify(
            ShellCommandParser.parse("eval echo hi"), workDir, listOf(workDir), interactive = false
        )
        assertEquals(CommandRiskLevel.BLOCKED, agentEval.riskLevel)

        // A real privilege escalation stays blocked for everyone.
        val humanSu = CommandRiskClassifier.classify(
            ShellCommandParser.parse("su -c id"), workDir, listOf(workDir), interactive = true
        )
        assertEquals(CommandRiskLevel.BLOCKED, humanSu.riskLevel)
    }

    @Test
    fun `test 07 blocked commands and plan mode blocks never hit backend`() = runTest {
        var backendCalled = false
        val fake = FakeTerminalBackend(handler = { cmd, _, _, _ ->
            backendCalled = true
            TerminalBackendOutcome(exitCode = 0)
        })
        val (engine, _, _) = buildEngine(backend = fake)

        val blockedSu = engine.executeCommand("su")
        assertEquals(TerminalExecutionStatus.BLOCKED, blockedSu.status)
        assertFalse(backendCalled)

        val planDenied = engine.executeCommand(
            rawCommand = "mkdir foo",
            initiatedByAgent = true,
            agentMode = AgentMode.PLAN
        )
        assertEquals(TerminalExecutionStatus.DENIED, planDenied.status)
        assertFalse(backendCalled)
    }

    @Test
    fun `test 08 approval policies ask once category always reject and cancel behave strictly`() = runTest {
        var promptCount = 0
        val (engine, _, _) = buildEngine(
            config = TerminalEngineConfig(approvalMode = TerminalApprovalMode.ALLOW_APPROVED_CATEGORIES)
        )

        val rejected = engine.executeCommand("pwd") { TerminalApprovalDecision.REJECT }
        assertEquals(TerminalExecutionStatus.DENIED, rejected.status)

        val cancelled = engine.executeCommand("pwd") { TerminalApprovalDecision.CANCEL }
        assertEquals(TerminalExecutionStatus.CANCELLED, cancelled.status)

        val alwaysRes = engine.executeCommand("pwd") {
            promptCount++
            TerminalApprovalDecision.ALLOW_CATEGORY_ALWAYS
        }
        assertTrue(alwaysRes.isSuccess)
        assertEquals(1, promptCount)

        // Second READ_ONLY command should be auto-allowed by persisted rule without prompting
        val secondRead = engine.executeCommand("ls") {
            promptCount++
            TerminalApprovalDecision.REJECT
        }
        assertTrue(secondRead.isSuccess)
        assertEquals(1, promptCount)
    }

    @Test
    fun `test 09 timeout and cancellation terminate running process without leaving orphaned state`() = runBlocking {
        val (engine, _, _) = buildEngine(
            backend = AndroidShellBackend(),
            config = TerminalEngineConfig(
                timeoutSeconds = 5,
                approvalMode = TerminalApprovalMode.ALLOW_SAFE_COMMANDS
            )
        )
        if (!engine.detectEnvironment().isShellAvailable) return@runBlocking

        val slowBackend = FakeTerminalBackend(handler = { cmd, _, onHandle, _ ->
            var alive = true
            onHandle(object : TerminalProcessHandle {
                override val handleId: String = cmd.id
                override fun isAlive(): Boolean = alive
                override fun writeStdin(input: String): Boolean = true
                override fun closeStdin() {}
                override fun terminate(graceMs: Long) { alive = false }
            })
            while (alive) {
                delay(50)
            }
            TerminalBackendOutcome(cancelled = true)
        })
        val (fakeEngine, _, _) = buildEngine(
            backend = slowBackend,
            config = TerminalEngineConfig(approvalMode = TerminalApprovalMode.ALLOW_SAFE_COMMANDS)
        )
        val session = fakeEngine.getOrCreateDefaultSession()
        val job = launch(Dispatchers.IO) {
            fakeEngine.executeCommand(
                rawCommand = "sleep 20",
                terminalSessionId = session.id
            ) { TerminalApprovalDecision.ALLOW_ONCE }
        }
        delay(200)
        assertTrue(fakeEngine.processManager.isRunning(session.id))
        assertTrue(fakeEngine.stopProcess(session.id))
        job.join()
        assertFalse(fakeEngine.processManager.isRunning(session.id))
    }

    @Test
    fun `test 10 output truncation line limit and secret redaction prevent buffer exhaustion and leaks`() = runTest {
        val secretBackend = FakeTerminalBackend(handler = { cmd, _, _, onEvent ->
            for (i in 1..250) {
                onEvent(TerminalEvent.StdoutChunk(cmd.terminalSessionId, cmd.id, "line $i"))
            }
            onEvent(TerminalEvent.StdoutChunk(cmd.terminalSessionId, cmd.id, "token=sk-1234567890abcdefghijklmn"))
            TerminalBackendOutcome(exitCode = 0)
        })
        val (engine, store, _) = buildEngine(
            backend = secretBackend,
            config = TerminalEngineConfig(outputLineLimit = 100, approvalMode = TerminalApprovalMode.ALLOW_SAFE_COMMANDS)
        )
        val res = engine.executeCommand("echo API_KEY=supersecretvalue12345")
        assertTrue(res.isSuccess)
        assertTrue(res.outputTruncated)
        assertNotNull(res.truncationNotice)
        assertFalse(res.stdout.contains("sk-1234567890abcdefghijklmn"))
        assertTrue(res.stdout.contains("[REDACTED]"))

        val history = store.getRecentHistory()
        assertEquals(1, history.size)
        assertFalse(history[0].commandText.contains("supersecretvalue12345"))
    }

    @Test
    fun `test 11 history persistence respects historyEnabled false toggle`() = runTest {
        val (engine, store, _) = buildEngine(
            config = TerminalEngineConfig(historyEnabled = false, approvalMode = TerminalApprovalMode.ALLOW_SAFE_COMMANDS)
        )
        val res = engine.executeCommand("pwd")
        assertTrue(res.isSuccess)
        assertTrue(store.getRecentHistory().isEmpty())
    }

    @Test
    fun `test 12 multi session creation switching isolation and SAF fallback notice work honestly`() = runTest {
        val (engine, store, _) = buildEngine(
            config = TerminalEngineConfig(approvalMode = TerminalApprovalMode.ALLOW_SAFE_COMMANDS)
        )
        store.projects["p1"] = ProjectEntity(
            id = "p1",
            name = "SafApp",
            description = "",
            treeUri = "content://com.android.externalstorage.documents/tree/primary%3ANonExistentSafTestFolder123",
            displayPath = "/storage/emulated/0/NonExistentSafTestFolder123",
            lastOpenedAt = 1L,
            createdAt = 1L
        )
        val s1 = engine.createNewSession(title = "Shell 1", projectId = "p1")
        val s2 = engine.createNewSession(title = "Shell 2", projectId = null)

        assertFalse(s1.snapshot.value.workingDirectoryResolution?.isProjectPosixAccessible == true)
        assertNotNull(s1.snapshot.value.workingDirectoryResolution?.safLimitationNotice)
        assertEquals(2, engine.sessions.value.size)

        engine.executeCommand("pwd", terminalSessionId = s1.id)
        assertTrue(s1.snapshot.value.outputLines.isNotEmpty())
        assertTrue(s2.snapshot.value.outputLines.isEmpty())

        assertTrue(engine.closeSession(s2.id))
        assertEquals(1, engine.sessions.value.size)
    }

    @Test
    fun `test 13 AgentToolRegistry exposes 29 tools with terminalEngine while preserving 22-tool default`() {
        val (engine, _, _) = buildEngine()
        val defaultReg = AgentToolRegistry()
        assertEquals(22, defaultReg.allTools().size)
        assertEquals(15, defaultReg.toolsForMode(AgentMode.PLAN).size)

        val termReg = AgentToolRegistry(terminalEngine = engine)
        assertEquals(29, termReg.allTools().size)
        assertEquals(20, termReg.toolsForMode(AgentMode.PLAN).size)
        assertNotNull(termReg.getTool("terminal_run_command"))
        assertNotNull(termReg.getTool("terminal_get_environment"))
        assertFalse(termReg.toolsForMode(AgentMode.PLAN).any { it.name == "terminal_run_command" })
        assertTrue(termReg.toolsForMode(AgentMode.PLAN).any { it.name == "terminal_get_environment" })
    }

    @Test
    fun `test 14 AI agent terminal_run_command routes through TerminalEngine approval and respects Plan Mode denial`() = runTest {
        val (engine, _, _) = buildEngine()
        val registry = AgentToolRegistry(terminalEngine = engine)
        val store = InMemoryAgentStore()
        val permManager = AgentPermissionManager({ store.getPermissionRules() }, { store.upsertPermissionRule(it) })
        val executor = AgentToolExecutor(registry, store, permManager)

        val sessionState = ToolExecutionSessionState()
        val buildCtx = AgentExecutionContext(
            sessionId = "s_agent",
            taskId = "t_build",
            projectId = null,
            projectName = null,
            projectDescription = null,
            projectDisplayPath = null,
            storage = null,
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.ASK_EVERY_TIME
        )

        var approvalPromptSeen = false
        val buildRes = executor.execute(
            call = ProviderToolCall("c1", "terminal_run_command", """{"command":"echo hi_agent"}"""),
            messageId = "m1",
            context = buildCtx,
            sessionState = sessionState,
            onEvent = {},
            approvalRequester = { req ->
                approvalPromptSeen = true
                assertEquals(PermissionCategory.EXECUTE_COMMANDS, req.category)
                PermissionDecision.ALLOW_ONCE
            }
        )
        assertTrue(approvalPromptSeen)
        assertTrue(buildRes.isSuccess)
        assertTrue(buildRes.outputText.contains("ok:echo hi_agent"))

        val planCtx = buildCtx.copy(agentMode = AgentMode.PLAN)
        val planRes = executor.execute(
            call = ProviderToolCall("c2", "terminal_run_command", """{"command":"echo blocked"}"""),
            messageId = "m2",
            context = planCtx,
            sessionState = sessionState,
            onEvent = {},
            approvalRequester = { PermissionDecision.ALLOW_ONCE }
        )
        assertFalse(planRes.isSuccess)
        assertTrue((planRes.errorMessage ?: "").contains("Plan Mode", ignoreCase = true))

        val envRes = executor.execute(
            call = ProviderToolCall("c3", "terminal_get_environment", "{}"),
            messageId = "m3",
            context = planCtx,
            sessionState = sessionState,
            onEvent = {},
            approvalRequester = { PermissionDecision.ALLOW_ONCE }
        )
        assertTrue(envRes.isSuccess)
        assertTrue(envRes.outputText.contains("/bin/sh"))
    }
}
