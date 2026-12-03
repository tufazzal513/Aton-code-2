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
            internalErr = -1,
            timestampMs = 1234L
        ).formatSummary()
        assertEquals("Last send: sent=yes · callback=yes · exit=0 · err=-1 (RESULT_OK)", successSummary)
    }

    @Test
    fun resultBundleParsing_treatsResultOkMinusOneAsSuccess_andExitNonZeroAsCommandFailure() {
        // Case 1: err = -1 (Activity.RESULT_OK), exitCode = 0, stdout = "aton_ok\n" => Connected / success
        val okProbe = TermuxOutputProcessor.parseResultBundleData(
            stdout = "aton_ok\n",
            stderr = "",
            exitCode = 0,
            internalErr = -1,
            errmsg = null
        )
        assertTrue(okProbe.isSuccess)
        assertNull(okProbe.errorMessage)
        assertFalse(okProbe.errorMessage.orEmpty().contains("Error code -1"))
        assertTrue(okProbe.stdout.contains("aton_ok"))

        val (probeMeaning, _) = TermuxOutputProcessor.diagnose(
            command = TermuxCommandSpec.TEST_PROBE_CMD,
            stage = com.atoncode.app.core.termux.TermuxCommandStage.SUCCESS,
            sent = true,
            callbackReceived = true,
            elapsedMs = 120L,
            exitCode = okProbe.exitCode,
            err = okProbe.internalErr,
            errmsg = okProbe.errorMessage,
            stdoutPreview = TermuxOutputProcessor.previewForDiagnostics(okProbe.stdout),
            stderrPreview = TermuxOutputProcessor.previewForDiagnostics(okProbe.stderr),
            executablePath = TermuxCommandSpec.TERMUX_BASH_PATH,
            workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
            exceptionClass = null,
            exceptionMessage = null,
            runCommandPermissionGranted = true
        )
        assertEquals("Connected", probeMeaning)

        // Case 2: err = -1, exitCode = 1 => command failed (NOT external apps disabled)
        val cmdFailed = TermuxOutputProcessor.parseResultBundleData(
            stdout = "",
            stderr = "pytest: error: unrecognized arguments",
            exitCode = 1,
            internalErr = -1,
            errmsg = null
        )
        assertFalse(cmdFailed.isSuccess)
        assertNull(cmdFailed.errorMessage)
        val (failMeaning, failFix) = TermuxOutputProcessor.diagnose(
            command = "pytest --bad",
            stage = com.atoncode.app.core.termux.TermuxCommandStage.PARSE_RESULT,
            sent = true,
            callbackReceived = true,
            elapsedMs = 210L,
            exitCode = cmdFailed.exitCode,
            err = cmdFailed.internalErr,
            errmsg = cmdFailed.errorMessage,
            stdoutPreview = TermuxOutputProcessor.previewForDiagnostics(cmdFailed.stdout),
            stderrPreview = TermuxOutputProcessor.previewForDiagnostics(cmdFailed.stderr),
            executablePath = TermuxCommandSpec.TERMUX_BASH_PATH,
            workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
            exceptionClass = null,
            exceptionMessage = null,
            runCommandPermissionGranted = true
        )
        assertTrue(failMeaning.contains("failed", ignoreCase = true))
        assertFalse(failMeaning.contains("allow-external-apps", ignoreCase = true))
        assertTrue(failFix.contains("stderr", ignoreCase = true))
    }

    @Test
    fun diagnostics_coversAllDiagnosisCases_previewCap_noRawNull_andSecretRedaction() {
        // 1. SecurityException / permission denied
        val (secMeaning, secFix) = TermuxOutputProcessor.diagnose(
            command = "echo aton_ok",
            stage = com.atoncode.app.core.termux.TermuxCommandStage.SEND,
            sent = false,
            callbackReceived = false,
            elapsedMs = 5L,
            exitCode = null,
            err = null,
            errmsg = null,
            stdoutPreview = "",
            stderrPreview = "",
            executablePath = TermuxCommandSpec.TERMUX_BASH_PATH,
            workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
            exceptionClass = "SecurityException",
            exceptionMessage = "Permission denial",
            runCommandPermissionGranted = false
        )
        assertTrue(secMeaning.contains("permission", ignoreCase = true))
        assertTrue(secFix.contains("Run commands in Termux environment"))

        // 2. allow-external-apps error
        val (extMeaning, extFix) = TermuxOutputProcessor.diagnose(
            command = "echo aton_ok",
            stage = com.atoncode.app.core.termux.TermuxCommandStage.PARSE_RESULT,
            sent = true,
            callbackReceived = true,
            elapsedMs = 45L,
            exitCode = null,
            err = 2,
            errmsg = "allow-external-apps is not set to true",
            stdoutPreview = "",
            stderrPreview = "",
            executablePath = TermuxCommandSpec.TERMUX_BASH_PATH,
            workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
            exceptionClass = null,
            exceptionMessage = null,
            runCommandPermissionGranted = true
        )
        assertTrue(extMeaning.contains("allow-external-apps"))
        assertTrue(extFix.contains("allow-external-apps = true"))
        assertTrue(extFix.contains("restart Termux", ignoreCase = true))

        // 3. sent=yes, callback=no
        val (cbMeaning, cbFix) = TermuxOutputProcessor.diagnose(
            command = "echo aton_ok",
            stage = com.atoncode.app.core.termux.TermuxCommandStage.WAIT_CALLBACK,
            sent = true,
            callbackReceived = false,
            elapsedMs = 30_000L,
            exitCode = null,
            err = null,
            errmsg = null,
            stdoutPreview = "",
            stderrPreview = "",
            executablePath = TermuxCommandSpec.TERMUX_BASH_PATH,
            workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
            exceptionClass = null,
            exceptionMessage = null,
            runCommandPermissionGranted = true
        )
        assertTrue(cbMeaning.contains("did not answer", ignoreCase = true))
        assertTrue(cbFix.contains("Battery", ignoreCase = true))
        assertTrue(cbFix.contains("Autostart", ignoreCase = true))

        // 4. executable not found
        val (exeMeaning, exeFix) = TermuxOutputProcessor.diagnose(
            command = "echo aton_ok",
            stage = com.atoncode.app.core.termux.TermuxCommandStage.PARSE_RESULT,
            sent = true,
            callbackReceived = true,
            elapsedMs = 40L,
            exitCode = 127,
            err = -1,
            errmsg = "/data/data/com.termux/files/usr/bin/bash: No such file or directory",
            stdoutPreview = "",
            stderrPreview = "",
            executablePath = TermuxCommandSpec.TERMUX_BASH_PATH,
            workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
            exceptionClass = null,
            exceptionMessage = null,
            runCommandPermissionGranted = true
        )
        assertTrue(exeMeaning.contains(TermuxCommandSpec.TERMUX_BASH_PATH))
        assertTrue(exeFix.contains(TermuxCommandSpec.TERMUX_BASH_PATH))

        // 5. Preview capping at 2000 chars, secret redaction, and no literal "null" in plain text log
        val longSecretOut = "OPENAI_API_KEY=sk-projAbCdEf1234567890 " + "a".repeat(2500)
        val preview = TermuxOutputProcessor.previewForDiagnostics(longSecretOut)
        assertFalse(preview.contains("sk-projAbCdEf"))
        assertTrue(preview.length <= TermuxOutputProcessor.MAX_DIAGNOSTIC_PREVIEW_CHARS + 20)

        val diag = com.atoncode.app.core.termux.TermuxDiagnostics(
            timestampMs = 1700000000000L,
            formattedTime = "2026-12-02 10:00:00.000",
            requestId = "req-123",
            command = "OPENAI_API_KEY=sk-projSecretValue999999 python app.py",
            stage = com.atoncode.app.core.termux.TermuxCommandStage.PARSE_RESULT,
            succeeded = false,
            sent = true,
            callbackReceived = true,
            elapsedMs = 150L,
            exitCode = 1,
            err = -1,
            errmsg = null,
            stdoutPreview = preview,
            stderrPreview = "Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
            intentComponent = "com.termux/com.termux.app.RunCommandService",
            intentAction = "com.termux.RUN_COMMAND",
            executablePath = TermuxCommandSpec.TERMUX_BASH_PATH,
            arguments = listOf("-c", "echo hi"),
            workDir = TermuxCommandSpec.TERMUX_HOME_PATH,
            background = true,
            termuxVersion = null,
            runCommandPermissionGranted = true,
            androidApiLevel = 34,
            deviceManufacturer = "Xiaomi",
            whatThisMeans = "Command failed",
            suggestedFix = "Check stderr"
        )
        val logText = diag.formatPlainTextLog()
        assertFalse(logText.contains("sk-projSecretValue999999"))
        assertFalse(logText.contains("eyJhbGciOiJIUzI1Ni"))
        assertFalse(Regex("""\bnull\b""", RegexOption.IGNORE_CASE).containsMatchIn(logText))
        assertTrue(logText.contains("-1 (Activity.RESULT_OK / success)"))
    }
}
