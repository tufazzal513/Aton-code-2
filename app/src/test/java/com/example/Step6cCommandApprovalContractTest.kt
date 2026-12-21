package com.example

import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.AgentStore
import com.atoncode.app.core.agent.AgentToolExecutor
import com.atoncode.app.core.agent.AgentToolRegistry
import com.atoncode.app.core.agent.AgentToolResult
import com.atoncode.app.core.agent.PendingApprovalRequest
import com.atoncode.app.core.agent.ToolExecutionSessionState
import com.atoncode.app.core.ai.ProviderToolCall
import com.atoncode.app.core.command.CommandApprovalDetails
import com.atoncode.app.core.command.CommandPolicyDecision
import com.atoncode.app.core.command.CommandPolicyVerdict
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.TerminalCommandCategory
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * STEP 6c-1: the command approval contract.
 *
 * Every test drives [AgentToolExecutor] with `run_command` and a fake approval
 * requester that records the [PendingApprovalRequest] and returns DENY, so no
 * approved / destructive command is ever started. The only command that really
 * runs is the safe read-only `pwd` on the JVM fixture shell.
 */
class Step6cCommandApprovalContractTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private class InMemoryContractStore : AgentStore {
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
        override suspend fun upsertToolExecution(execution: ToolExecutionEntity) { toolExecutions[execution.id] = execution }
        override suspend fun getToolExecutionsForTask(taskId: String): List<ToolExecutionEntity> =
            toolExecutions.values.filter { it.taskId == taskId }.sortedBy { it.createdAt }
    }

    private inner class Harness {
        val root: File = tempFolder.newFolder()
        val store = InMemoryContractStore()
        val registry = AgentToolRegistry(includeWorkspaceShellTools = true)
        val permissionManager = AgentPermissionManager(
            { store.getPermissionRules() },
            { store.upsertPermissionRule(it) }
        )
        val executor = AgentToolExecutor(registry, store, permissionManager)
        val requests = mutableListOf<PendingApprovalRequest>()

        init {
            File(root, "a.txt").writeText("hello\n")
            File(root, ".env").writeText("TOKEN=dummy\n")
            File(root, "sub").mkdirs()
            File(root, "sub").resolve("b.txt").writeText("b\n")
            store.projects["proj_1"] = ProjectEntity(
                id = "proj_1",
                name = "DemoApp",
                description = "Test",
                treeUri = root.toURI().toString(),
                displayPath = root.absolutePath
            )
        }

        fun context(autoApproveCommands: Boolean = false) = AgentExecutionContext(
            sessionId = "sess_6c",
            taskId = "task_6c",
            projectId = "proj_1",
            projectName = "DemoApp",
            projectDescription = "Test",
            projectDisplayPath = root.absolutePath,
            storage = null,
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            autoApproveCommands = autoApproveCommands,
            commandTimeoutSeconds = 15
        )

        suspend fun runCommand(
            command: String,
            workingDirectory: String? = null,
            decision: PermissionDecision = PermissionDecision.DENY,
            autoApproveCommands: Boolean = false
        ): AgentToolResult {
            val args = buildJsonObject {
                put("command", command)
                if (workingDirectory != null) put("workingDirectory", workingDirectory)
            }.toString()
            return executor.execute(
                call = ProviderToolCall(id = "call_1", name = "run_command", argumentsJson = args),
                messageId = "msg_agent",
                context = context(autoApproveCommands = autoApproveCommands),
                sessionState = ToolExecutionSessionState(),
                onEvent = { },
                approvalRequester = { request ->
                    requests.add(request)
                    decision
                }
            )
        }

        fun lastRequest(): PendingApprovalRequest = requests.last()
    }

    private fun verdict(
        decision: CommandPolicyDecision = CommandPolicyDecision.REQUIRE_APPROVAL,
        risk: CommandRiskLevel = CommandRiskLevel.MODERATE_RISK,
        category: TerminalCommandCategory = TerminalCommandCategory.FILE_MODIFICATION,
        reason: String = "test",
        sensitive: Boolean = false
    ) = CommandPolicyVerdict(
        decision = decision,
        riskLevel = risk,
        category = category,
        reason = reason,
        involvesSensitiveFile = sensitive,
        redactedCommand = "test"
    )

    // ------------------------------------------------- displays & helpers

    @Test
    fun `displayWorkingDirectory shows root as dot subdir relative and outside absolute`() {
        val root = File("/tmp/proj")
        assertEquals(".", CommandApprovalDetails.displayWorkingDirectory(root, root))
        assertEquals("sub/dir", CommandApprovalDetails.displayWorkingDirectory(File("/tmp/proj/sub/dir"), root))
        assertEquals("/elsewhere", CommandApprovalDetails.displayWorkingDirectory(File("/elsewhere"), root))
        assertEquals(CommandApprovalDetails.UNKNOWN_WORKING_DIRECTORY, CommandApprovalDetails.displayWorkingDirectory(null, root))
        assertEquals(CommandApprovalDetails.UNKNOWN_WORKING_DIRECTORY, CommandApprovalDetails.displayWorkingDirectory(File("  "), root))
        assertEquals("/tmp/proj", CommandApprovalDetails.displayWorkingDirectory(root, null))
    }

    @Test
    fun `riskBadge and warningHighlights name the category and only real facts`() {
        assertEquals(
            "High Risk · Destructive commands",
            CommandApprovalDetails.riskBadge(verdict(risk = CommandRiskLevel.HIGH_RISK, category = TerminalCommandCategory.DESTRUCTIVE))
        )

        val network = CommandApprovalDetails.warningHighlights(
            verdict(category = TerminalCommandCategory.NETWORK, reason = "Network command 'curl'")
        )
        assertTrue(network.any { it.contains("Network access", ignoreCase = true) })

        val destructive = CommandApprovalDetails.warningHighlights(
            verdict(category = TerminalCommandCategory.DESTRUCTIVE, reason = "Destructive command 'rm'", sensitive = true)
        )
        assertTrue(destructive.any { it.contains("Deletes data", ignoreCase = true) })
        assertTrue(destructive.any { it.contains("Sensitive file", ignoreCase = true) })

        val piped = CommandApprovalDetails.warningHighlights(
            verdict(
                risk = CommandRiskLevel.SAFE,
                category = TerminalCommandCategory.READ_ONLY,
                reason = "Pipes, chaining and output redirection change more than one thing"
            )
        )
        assertTrue(piped.any { it.contains("Multiple steps", ignoreCase = true) })

        val fallback = CommandApprovalDetails.warningHighlights(
            verdict(risk = CommandRiskLevel.SAFE, category = TerminalCommandCategory.READ_ONLY, reason = "plain")
        )
        assertEquals(1, fallback.size)
        assertTrue(fallback.single().contains("read-only allow-list", ignoreCase = true))

        listOf(
            TerminalCommandCategory.FILE_MODIFICATION to "Writes files",
            TerminalCommandCategory.PACKAGE_INSTALL to "Package change",
            TerminalCommandCategory.SYSTEM_MODIFICATION to "System/process change",
            TerminalCommandCategory.GIT to "Git change",
            TerminalCommandCategory.BUILD to "Build/runtime tool"
        ).forEach { (category, expected) ->
            val lines = CommandApprovalDetails.warningHighlights(verdict(category = category))
            assertTrue("missing highlight for $category", lines.any { it.contains(expected, ignoreCase = true) })
        }
    }

    @Test
    fun `allowAlwaysOption is true only for a policy auto-allowed safe read-only command without secrets`() {
        assertTrue(
            CommandApprovalDetails.allowAlwaysOption(
                verdict(
                    decision = CommandPolicyDecision.AUTO_ALLOW,
                    risk = CommandRiskLevel.SAFE,
                    category = TerminalCommandCategory.READ_ONLY
                )
            )
        )
        assertFalse(
            CommandApprovalDetails.allowAlwaysOption(
                verdict(
                    decision = CommandPolicyDecision.REQUIRE_APPROVAL,
                    risk = CommandRiskLevel.LOW_RISK,
                    category = TerminalCommandCategory.READ_ONLY
                )
            )
        )
        assertFalse(
            CommandApprovalDetails.allowAlwaysOption(
                verdict(
                    decision = CommandPolicyDecision.AUTO_ALLOW,
                    risk = CommandRiskLevel.MODERATE_RISK,
                    category = TerminalCommandCategory.FILE_MODIFICATION
                )
            )
        )
        assertFalse(
            CommandApprovalDetails.allowAlwaysOption(
                verdict(
                    decision = CommandPolicyDecision.AUTO_ALLOW,
                    risk = CommandRiskLevel.SAFE,
                    category = TerminalCommandCategory.DESTRUCTIVE
                )
            )
        )
        assertFalse(
            CommandApprovalDetails.allowAlwaysOption(
                verdict(
                    decision = CommandPolicyDecision.AUTO_ALLOW,
                    risk = CommandRiskLevel.SAFE,
                    category = TerminalCommandCategory.READ_ONLY,
                    sensitive = true
                )
            )
        )
        assertFalse(
            CommandApprovalDetails.allowAlwaysOption(
                verdict(
                    decision = CommandPolicyDecision.BLOCK,
                    risk = CommandRiskLevel.BLOCKED,
                    category = TerminalCommandCategory.READ_ONLY
                )
            )
        )
    }

    @Test
    fun `new PendingApprovalRequest fields are defaulted so existing approval flows stay compatible`() {
        // Mirrors how Phase5AgentEngineTest test 24 builds / inspects requests
        // with named arguments only.
        val request = PendingApprovalRequest(
            approvalId = "a1",
            sessionId = "s1",
            taskId = "t1",
            toolName = "delete_file",
            category = PermissionCategory.DELETE_FILES,
            actionSummary = "Delete Target.kt",
            targetPaths = listOf("Target.kt"),
            diffPreview = null,
            isSensitivePath = false,
            isBulkOperation = false,
            allowAlwaysOption = false
        )
        assertNull(request.redactedCommand)
        assertNull(request.workingDirectory)
        assertNull(request.riskLevel)
        assertNull(request.commandCategory)
        assertNull(request.policyReason)
        assertFalse(request.allowAlwaysOption)
        assertEquals(listOf("Target.kt"), request.targetPaths)

        // Existing diff-approval detection (`seenRequests.any { it.diffPreview != null }`)
        // keeps working because diffPreview is still the defaulted 8th field.
        val diffRequest = request.copy(diffPreview = com.atoncode.app.core.agent.FileDiffSummary(
            filePath = "Added.kt",
            operationType = "CREATE",
            addedLines = 1,
            removedLines = 0,
            modifiedLines = 0,
            unifiedDiff = "+class Added",
            beforePreview = null,
            afterPreview = "class Added",
            beforeHash = null,
            afterHash = "hash"
        ))
        assertNotNull(diffRequest.diffPreview)
        assertTrue(diffRequest.diffPreview != null)
    }

    @Test
    fun `executor keeps working for non-command approvals with defaulted command fields`() = runBlocking {
        val harness = Harness()
        val result = harness.executor.execute(
            call = ProviderToolCall(
                id = "call_del",
                name = "delete_file",
                argumentsJson = buildJsonObject { put("path", "a.txt") }.toString()
            ),
            messageId = "msg_agent",
            context = harness.context(),
            sessionState = ToolExecutionSessionState(),
            onEvent = { },
            approvalRequester = { request ->
                harness.requests.add(request)
                PermissionDecision.DENY
            }
        )
        assertFalse(result.isSuccess)
        assertEquals(1, harness.requests.size)
        val request = harness.requests.single()
        assertNull(request.redactedCommand)
        assertNull(request.workingDirectory)
        assertNull(request.riskLevel)
        assertNull(request.commandCategory)
        assertNull(request.policyReason)
        assertTrue(File(harness.root, "a.txt").exists())
    }

    // ------------------------------------------- command approval contract

    @Test
    fun `approval request carries redacted command project-relative cwd risk category reason and no always option`() = runBlocking {
        val harness = Harness()
        val rmResult = harness.runCommand("rm a.txt")
        assertFalse(rmResult.isSuccess)
        assertTrue("no approval request for rm", harness.requests.size == 1)
        val rmReq = harness.lastRequest()
        assertEquals("run_command", rmReq.toolName)
        assertEquals(PermissionCategory.EXECUTE_COMMANDS, rmReq.category)
        assertEquals("rm a.txt", rmReq.redactedCommand)
        assertEquals(".", rmReq.workingDirectory)
        assertEquals(CommandRiskLevel.HIGH_RISK, rmReq.riskLevel)
        assertEquals(TerminalCommandCategory.DESTRUCTIVE, rmReq.commandCategory)
        assertTrue(!rmReq.policyReason.isNullOrBlank())
        assertFalse(rmReq.allowAlwaysOption)
        // DENY was returned, so the file was never deleted.
        assertTrue(File(harness.root, "a.txt").exists())

        // Subdirectory cwd is shown project-relative.
        val cpResult = harness.runCommand("cp a.txt b.txt", workingDirectory = "sub")
        assertFalse(cpResult.isSuccess)
        assertEquals(2, harness.requests.size)
        val cpReq = harness.lastRequest()
        assertEquals("cp a.txt b.txt", cpReq.redactedCommand)
        assertEquals("sub", cpReq.workingDirectory)
        assertEquals(CommandRiskLevel.MODERATE_RISK, cpReq.riskLevel)
        assertEquals(TerminalCommandCategory.FILE_MODIFICATION, cpReq.commandCategory)
        assertTrue(!cpReq.policyReason.isNullOrBlank())
        assertFalse(cpReq.allowAlwaysOption)
    }

    @Test
    fun `sensitive command asks with sensitive flag and never offers always allow`() = runBlocking {
        val harness = Harness()
        val result = harness.runCommand("cat .env")
        assertFalse(result.isSuccess)
        val req = harness.requests.single()
        assertEquals("cat .env", req.redactedCommand)
        assertEquals(".", req.workingDirectory)
        assertTrue(req.isSensitivePath)
        assertEquals(CommandRiskLevel.HIGH_RISK, req.riskLevel)
        assertEquals(TerminalCommandCategory.READ_ONLY, req.commandCategory)
        assertFalse(req.allowAlwaysOption)
        assertTrue(req.policyReason.orEmpty().contains("sensitive", ignoreCase = true))
    }

    @Test
    fun `safe read-only command asks once and offers always allow when auto-approve is off`() = runBlocking {
        val harness = Harness()
        val result = harness.runCommand("ls", decision = PermissionDecision.DENY)
        assertFalse(result.isSuccess)
        val req = harness.requests.single()
        assertEquals("ls", req.redactedCommand)
        assertEquals(".", req.workingDirectory)
        assertEquals(CommandRiskLevel.SAFE, req.riskLevel)
        assertEquals(TerminalCommandCategory.READ_ONLY, req.commandCategory)
        assertFalse(req.isSensitivePath)
        assertTrue(req.allowAlwaysOption)
        assertTrue(req.policyReason.orEmpty().contains("read-only", ignoreCase = true))
    }

    @Test
    fun `auto-approved safe read-only command runs without an approval prompt`() = runBlocking {
        val harness = Harness()
        val result = harness.runCommand("pwd", autoApproveCommands = true)
        assertTrue("safe read-only command should succeed, got: ${result.errorMessage}", result.isSuccess)
        assertTrue("safe read-only command must not ask for approval", harness.requests.isEmpty())
    }

    @Test
    fun `raw secrets never reach the approval request or the stored summary and arguments`() = runBlocking {
        val harness = Harness()
        val rawSecret = "supersecretvalue123"
        val rawCommand = "echo token=$rawSecret > out.txt"
        val result = harness.runCommand(rawCommand)
        assertFalse(result.isSuccess)

        val req = harness.requests.single()
        val redacted = req.redactedCommand.orEmpty()
        assertTrue("redacted command missing: $redacted", redacted.contains("[REDACTED]"))
        assertFalse("raw secret leaked in redactedCommand", redacted.contains(rawSecret))
        assertFalse("raw secret leaked in actionSummary", req.actionSummary.contains(rawSecret))
        assertFalse("raw secret leaked in policyReason", req.policyReason.orEmpty().contains(rawSecret))
        assertFalse(req.allowAlwaysOption)

        val stored = harness.store.getToolExecutionsForTask("task_6c")
        assertTrue(stored.isNotEmpty())
        stored.forEach { exec ->
            assertFalse("raw secret leaked in argumentsJson", exec.argumentsJson.contains(rawSecret))
            assertFalse("raw secret leaked in summary", exec.summary.contains(rawSecret))
            assertFalse("raw secret leaked in resultText", exec.resultText.contains(rawSecret))
            assertFalse("raw secret leaked in errorMessage", exec.errorMessage.orEmpty().contains(rawSecret))
        }

        // Direct tool summary must be redacted too (it becomes ToolExecutionEntity.summary
        // and PendingApprovalRequest.actionSummary).
        val runTool = harness.registry.getTool("run_command")!!
        val skSummary = runTool.summarizeCall(buildJsonObject {
            put("command", "echo sk-abcdefghijklmnop123456")
        })
        assertFalse("raw sk- token leaked in summarizeCall", skSummary.contains("sk-abcdefghijklmnop123456"))
        assertTrue(skSummary.contains("[REDACTED]"))

        val envSummary = runTool.summarizeCall(buildJsonObject {
            put("command", "echo token=$rawSecret")
        })
        assertFalse("raw token leaked in summarizeCall", envSummary.contains(rawSecret))
        assertTrue(envSummary.contains("[REDACTED]"))
    }
}
