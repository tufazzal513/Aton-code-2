package com.example

import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentLoopController
import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.AgentStore
import com.atoncode.app.core.agent.AgentToolExecutor
import com.atoncode.app.core.agent.AgentToolRegistry
import com.atoncode.app.core.agent.AgentPromptBuilder
import com.atoncode.app.core.agent.TERMUX_TOOL_NAMES
import com.atoncode.app.core.agent.TermuxAgentGateway
import com.atoncode.app.core.agent.ToolExecutionSessionState
import com.atoncode.app.core.ai.ProviderToolCall
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.files.WorkingDirResolution
import com.atoncode.app.core.termux.TermuxAccessLevel
import com.atoncode.app.core.termux.TermuxBridge
import com.atoncode.app.core.termux.TermuxCommandSpec
import com.atoncode.app.core.termux.TermuxDiagnosisStep
import com.atoncode.app.core.termux.TermuxEnvironmentStatus
import com.atoncode.app.core.termux.TermuxException
import com.atoncode.app.core.termux.TermuxInstallSource
import com.atoncode.app.core.termux.TermuxLastSendDebug
import com.atoncode.app.core.termux.TermuxOutputProcessor
import com.atoncode.app.core.termux.TermuxReleaseCheckResult
import com.atoncode.app.core.termux.TermuxRunResult
import com.atoncode.app.core.termux.TermuxStatus
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import kotlinx.coroutines.test.runTest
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

class TermuxStatusAndPathResolverTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private class StubTermuxGateway(
        var accessLevel: TermuxAccessLevel = TermuxAccessLevel.READ_WRITE,
        var agentEnabled: Boolean = true
    ) : TermuxAgentGateway {
        val runCalls = mutableListOf<Pair<String, String?>>()
        var failSharedStorageFirstCall = false

        override suspend fun checkStatus(workDir: String?, probe: Boolean): TermuxEnvironmentStatus {
            return TermuxEnvironmentStatus(
                status = TermuxStatus.READY,
                diagnosisStep = TermuxDiagnosisStep.READY,
                versionName = "0.118.1",
                installSource = TermuxInstallSource.GITHUB,
                checkedWorkDir = workDir
            )
        }

        override suspend fun runCommand(
            command: String,
            workDir: String?,
            background: Boolean,
            timeoutSec: Int
        ): TermuxRunResult {
            runCalls.add(command to workDir)
            if (failSharedStorageFirstCall && workDir?.startsWith("/storage/") == true) {
                throw TermuxException(
                    TermuxException.Kind.WORKDIR_NOT_ACCESSIBLE,
                    "Cannot cd to '$workDir'"
                )
            }
            return TermuxRunResult(stdout = "aton_ok\n", stderr = "", exitCode = 0)
        }

        override fun openTermux(): Result<Unit> = Result.success(Unit)
        override fun openTermuxWithCommand(command: String, workDir: String?): Result<Unit> = Result.success(Unit)
        override suspend fun checkAppUpdate(): TermuxReleaseCheckResult = TermuxReleaseCheckResult("0.118.1", "0.118.1", false)
        override suspend fun currentPrefs(): Pair<TermuxAccessLevel, Boolean> = accessLevel to agentEnabled
        override suspend fun appLanguage(): String = "en"
        override suspend fun permissionRules(): List<PermissionRuleEntity> = emptyList()
        override suspend fun notifyGuidedConnect(sessionId: String, status: TermuxEnvironmentStatus) = Unit
        override suspend fun notifyInteractiveCommand(sessionId: String, command: String, workDir: String?) = Unit
        override suspend fun notifyUpdateAvailable(sessionId: String, release: TermuxReleaseCheckResult) = Unit
    }

    private class MinimalAgentStore : AgentStore {
        val toolExecutions = mutableListOf<ToolExecutionEntity>()
        override suspend fun getSession(sessionId: String): SessionEntity? = null
        override suspend fun upsertSession(session: SessionEntity) = Unit
        override suspend fun recordSessionTokenUsage(sessionId: String, inputTokens: Int, outputTokens: Int, totalTokens: Int) = Unit
        override suspend fun getMessagesForSession(sessionId: String): List<MessageEntity> = emptyList()
        override suspend fun getMessageById(messageId: String): MessageEntity? = null
        override suspend fun upsertMessage(message: MessageEntity) = Unit
        override suspend fun updateStreamingContent(messageId: String, content: String, status: String) = Unit
        override suspend fun deleteMessageById(messageId: String) = Unit
        override suspend fun deleteMessagesAfter(sessionId: String, afterTimestamp: Long) = Unit
        override suspend fun getProvider(providerId: String): ProviderEntity? = null
        override suspend fun upsertProvider(provider: ProviderEntity) = Unit
        override suspend fun getEnabledKeysForProvider(providerId: String): List<ApiKeyMetadataEntity> = emptyList()
        override suspend fun upsertApiKeyMetadata(key: ApiKeyMetadataEntity) = Unit
        override suspend fun getModelsForProvider(providerId: String): List<ModelEntity> = emptyList()
        override suspend fun upsertProviderConnection(connection: ProviderConnectionEntity) = Unit
        override suspend fun getProject(projectId: String): ProjectEntity? = null
        override suspend fun getPermissionRules(): List<PermissionRuleEntity> = emptyList()
        override suspend fun upsertPermissionRule(rule: PermissionRuleEntity) = Unit
        override suspend fun upsertToolExecution(execution: ToolExecutionEntity) {
            toolExecutions.add(execution)
        }
        override suspend fun getToolExecutionsForTask(taskId: String): List<ToolExecutionEntity> = emptyList()
    }

    @Test
    fun pathResolver_neverEmitsTilde_expandsLegacyPaths_andPreservesSpaces() {
        val fromDocId = ProjectPathResolver.formatDocumentIdDisplayPath(
            docId = "primary:AtonCode/test project"
        )
        assertEquals("/storage/emulated/0/AtonCode/test project", fromDocId)
        assertFalse(fromDocId.contains("~"))

        assertEquals(
            "/storage/emulated/0/AtonCode/test project",
            ProjectPathResolver.resolveAbsolutePath("~/AtonCode/test project")
        )
        assertEquals(
            "/storage/emulated/0/AtonCode/test project",
            ProjectPathResolver.resolveAbsolutePath("/~/AtonCode/test project")
        )
        assertEquals(
            "/storage/emulated/0/AtonCode/test project",
            ProjectPathResolver.resolveAbsolutePath("~/AtonCode/../AtonCode/test project/")
        )
        assertEquals(
            "/storage/emulated/0/AtonCode/test project",
            ProjectPathResolver.resolveAbsolutePath(
                "content://com.android.externalstorage.documents/tree/primary%3AAtonCode%2Ftest%20project"
            )
        )
        assertNull(
            ProjectPathResolver.resolveAbsolutePath("content://com.android.providers.downloads.documents/document/42")
        )
    }

    @Test
    fun pathResolver_localWorkingDir_createsMissingDirUnderWritableRoot_andReportsExactNormalizedError() {
        val fakeExternalRoot = tempFolder.newFolder("ext_root")
        val missingProjectPath = "~/AtonCode/test project"

        val resolved = ProjectPathResolver.resolveLocalWorkingDirectory(
            projectDisplayPath = missingProjectPath,
            requestedSubdir = null,
            createProjectRootIfMissing = true,
            externalStorageRoot = fakeExternalRoot.absolutePath
        )
        assertTrue(resolved is WorkingDirResolution.Ready)
        val ready = resolved as WorkingDirResolution.Ready
        assertTrue(ready.createdMissingProjectRoot)
        assertTrue(ready.directory.exists())
        assertTrue(ready.directory.isDirectory)
        assertEquals(
            File(fakeExternalRoot, "AtonCode/test project").canonicalPath,
            ready.directory.canonicalPath
        )

        val outside = ProjectPathResolver.resolveLocalWorkingDirectory(
            projectDisplayPath = missingProjectPath,
            requestedSubdir = "../other",
            createProjectRootIfMissing = true,
            externalStorageRoot = fakeExternalRoot.absolutePath
        )
        assertTrue(outside is WorkingDirResolution.Failure)

        val blockedCreate = ProjectPathResolver.resolveLocalWorkingDirectory(
            projectDisplayPath = "~/AtonCode/does_not_exist",
            requestedSubdir = null,
            createProjectRootIfMissing = false,
            externalStorageRoot = fakeExternalRoot.absolutePath
        )
        assertTrue(blockedCreate is WorkingDirResolution.Failure)
        val errMsg = (blockedCreate as WorkingDirResolution.Failure).errorMessage
        assertFalse(errMsg.contains("/~/"))
        assertTrue(errMsg.contains(File(fakeExternalRoot, "AtonCode/does_not_exist").canonicalPath))
    }

    @Test
    fun runCommandTool_executesInsideFolderWithSpaces_whenUsingResolvedLocalPath() = runTest {
        val workspaceDir = File(tempFolder.root, "AtonCode/test project").apply { mkdirs() }
        val registry = AgentToolRegistry(includeWorkspaceShellTools = true)
        val runCommandTool = registry.getTool("run_command")!!

        val ctx = AgentExecutionContext(
            sessionId = "s-1",
            taskId = "t-1",
            projectId = "p-1",
            projectName = "test project",
            projectDescription = "Test",
            projectDisplayPath = workspaceDir.absolutePath,
            storage = null,
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS
        )

        val result = runCommandTool.execute(
            buildJsonObject { put("command", "pwd") },
            ctx
        )
        assertTrue("Expected run_command success, got error: ${result.errorMessage}", result.isSuccess)
        assertTrue(result.outputText.contains(workspaceDir.canonicalPath))
    }

    @Test
    fun termuxRunTool_expandsTildePath_andFallsBackToTermuxHomeWhenSharedStorageUnavailable() = runTest {
        val termuxResolved = ProjectPathResolver.resolveTermuxWorkDir("/~/AtonCode/test project", null)
        assertEquals("/storage/emulated/0/AtonCode/test project", termuxResolved.resolvedPath)
        assertTrue(termuxResolved.isSharedStoragePath)

        // When READ_ONLY (inspection), fallback to Termux home succeeds with explicit note
        val gateway = StubTermuxGateway(accessLevel = TermuxAccessLevel.READ_ONLY).apply {
            failSharedStorageFirstCall = true
        }
        val tool = AgentToolRegistry(termuxGateway = gateway).getTool("termux_run")!!
        val ctx = AgentExecutionContext(
            sessionId = "s-1",
            taskId = "t-1",
            projectId = "p-1",
            projectName = "test project",
            projectDescription = "Test",
            projectDisplayPath = "/~/AtonCode/test project",
            storage = null,
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS
        )

        val res = tool.execute(buildJsonObject { put("command", "ls -la") }, ctx)
        assertTrue(res.isSuccess)
        assertEquals(2, gateway.runCalls.size)
        assertEquals("/storage/emulated/0/AtonCode/test project", gateway.runCalls[0].second)
        assertEquals(TermuxCommandSpec.TERMUX_HOME_PATH, gateway.runCalls[1].second)
        assertTrue(res.outputText.contains("termux-setup-storage"))
        assertTrue(res.outputText.contains(TermuxCommandSpec.TERMUX_HOME_PATH))
    }

    @Test
    fun termuxModels_statusLabel_probeCommand_andNullErrorFiltering() {
        assertEquals("External apps disabled", TermuxStatus.INSTALLED_NOT_ALLOWED.label)
        assertEquals("echo aton_ok", TermuxCommandSpec.TEST_PROBE_CMD)
        assertTrue(TermuxCommandSpec.EXTERNAL_APPS_ENABLE_CMD.contains("allow-external-apps = true"))

        val withLiteralNull = TermuxOutputProcessor.parseResultBundleData(
            stdout = "",
            stderr = "",
            exitCode = null,
            internalErr = 1,
            errmsg = "null"
        )
        val errorMsg = withLiteralNull.errorMessage
        assertNotNull(errorMsg)
        assertFalse(errorMsg.orEmpty().equals("null", ignoreCase = true))
        assertTrue(errorMsg.orEmpty().contains("Error code 1"))

        val withCodeAndMsg = TermuxOutputProcessor.parseResultBundleData(
            stdout = "",
            stderr = "",
            exitCode = null,
            internalErr = 2,
            errmsg = "allow-external-apps is false"
        )
        assertEquals("Error code 2: allow-external-apps is false", withCodeAndMsg.errorMessage)
    }

    @Test
    fun agentToolGating_hidesTermuxToolsFromModelAndExecutorWhenToggleIsOff() = runTest {
        val gateway = StubTermuxGateway(agentEnabled = false)
        val registry = AgentToolRegistry(termuxGateway = gateway, includeWorkspaceShellTools = true)

        val disabledCtx = AgentExecutionContext(
            sessionId = "s-1",
            taskId = "t-1",
            projectId = "p-1",
            projectName = "demo",
            projectDescription = "",
            projectDisplayPath = tempFolder.root.absolutePath,
            storage = null,
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            termuxToolsEnabled = false
        )

        val disabledTools = AgentLoopController.activeToolsForContext(
            registry = registry,
            context = disabledCtx,
            toolsEnabled = true
        )
        assertTrue(disabledTools.none { it.name in TERMUX_TOOL_NAMES })
        assertTrue(disabledTools.any { it.name == "run_command" })

        val disabledPrompt = AgentPromptBuilder.buildSystemPrompt(
            context = disabledCtx,
            tools = disabledTools,
            useStructuredToolFallback = false
        )
        assertTrue(disabledPrompt.contains("Termux tools are disabled in Settings"))
        assertFalse(disabledPrompt.contains("termux_run ["))

        val enabledCtx = disabledCtx.copy(termuxToolsEnabled = true)
        val enabledTools = AgentLoopController.activeToolsForContext(
            registry = registry,
            context = enabledCtx,
            toolsEnabled = true
        )
        assertEquals(9, enabledTools.count { it.name in TERMUX_TOOL_NAMES })

        val store = MinimalAgentStore()
        val permManager = AgentPermissionManager(rulesProvider = { emptyList() }, ruleSaver = {})
        val executor = AgentToolExecutor(registry = registry, store = store, permissionManager = permManager)
        val execResult = executor.execute(
            call = ProviderToolCall(id = "c1", name = "termux_status", argumentsJson = "{}"),
            messageId = "m1",
            context = disabledCtx,
            sessionState = ToolExecutionSessionState(),
            onEvent = {},
            approvalRequester = { PermissionDecision.ALLOW_ONCE }
        )
        assertFalse(execResult.isSuccess)
        assertTrue(execResult.errorMessage.orEmpty().contains("Unknown tool"))
    }

    @Test
    fun termuxBridge_diagnostics_timeouts_andDebugSummary_areClearAndNeverNull() {
        assertEquals(30, TermuxBridge.TEST_CONNECTION_TIMEOUT_SEC)
        assertEquals(120, TermuxBridge.DEFAULT_AGENT_TIMEOUT_SEC)

        val spec = TermuxCommandSpec.forShellCommand(TermuxCommandSpec.TEST_PROBE_CMD, TermuxCommandSpec.TERMUX_HOME_PATH)
        assertEquals(listOf("-c", "echo aton_ok"), spec.arguments)
        assertEquals("/data/data/com.termux/files/home", spec.workDir)

        val secMsg = TermuxBridge.formatExceptionWithClass(SecurityException())
        assertTrue(secMsg.startsWith("SecurityException"))
        assertFalse(secMsg.contains("null"))

        val iseMsg = TermuxBridge.formatExceptionWithClass(IllegalStateException("Not allowed to start service"))
        assertEquals("IllegalStateException: Not allowed to start service", iseMsg)

        val timeoutMsg = TermuxBridge.buildTimeoutDiagnosticsMessage(
            timeoutSec = 30,
            serviceStartAccepted = true,
            callbackReceived = false
        )
        assertTrue(timeoutMsg.contains("Command was sent but no result came back"))
        assertTrue(timeoutMsg.contains("startForegroundService accepted: yes"))
        assertTrue(timeoutMsg.contains("PendingIntent callback received: no"))

        val idleSummary = TermuxLastSendDebug().formatSummary()
        assertEquals("Last send: none yet", idleSummary)

        val successSummary = TermuxLastSendDebug(
            commandPreview = "echo aton_ok",
            sentAccepted = true,
            callbackReceived = true,
            exitCode = 0,
            timestampMs = 1234L
        ).formatSummary()
        assertEquals("Last send: sent=yes · callback=yes · exit=0", successSummary)
    }
}
