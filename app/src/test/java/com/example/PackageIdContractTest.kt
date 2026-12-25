package com.example

import com.atoncode.agent.BuildConfig
import com.atoncode.app.core.background.AgentBackgroundService
import com.atoncode.app.core.command.AgentCommandPolicy
import com.atoncode.app.core.command.CommandPolicyDecision
import com.atoncode.app.core.command.CommandRiskClassifier
import com.atoncode.app.core.command.ShellCommandParser
import com.atoncode.app.core.command.WorkingDirectoryValidator
import com.atoncode.app.domain.model.CommandRiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * PART A (2026-12-25): the app id moved to `com.atoncode.agent`.
 * These pure JVM tests pin the new id and prove that the shell safety rules
 * cover the NEW id as well as the old one (best-effort text matching).
 */
class PackageIdContractTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun `application id is the new agent package`() {
        assertEquals("com.atoncode.agent", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun `foreground service actions use the new package prefix`() {
        assertTrue(AgentBackgroundService.ACTION_START_OR_UPDATE.startsWith("com.atoncode.agent.action."))
        assertTrue(AgentBackgroundService.ACTION_STOP_TASK.startsWith("com.atoncode.agent.action."))
        assertTrue(AgentBackgroundService.ACTION_STOP_SERVICE.startsWith("com.atoncode.agent.action."))
    }

    @Test
    fun `new app id private path is blocked by the risk classifier`() {
        val workDir = tempFolder.newFolder("pkg_risk_wd")
        val newId = CommandRiskClassifier.classify(
            ShellCommandParser.parse("cat /data/data/com.atoncode.agent/shared_prefs/x.xml"),
            workDir,
            listOf(workDir)
        )
        assertEquals(CommandRiskLevel.BLOCKED, newId.riskLevel)
        assertTrue(newId.reason.contains("App-private path blocked"))

        val oldId = CommandRiskClassifier.classify(
            ShellCommandParser.parse("cat /data/data/com.atoncode.app/shared_prefs/x.xml"),
            workDir,
            listOf(workDir)
        )
        assertEquals(CommandRiskLevel.BLOCKED, oldId.riskLevel)
    }

    @Test
    fun `new app id private path is blocked by the agent command policy`() {
        val root = tempFolder.newFolder("pkg_policy_root").apply {
            File(this, "a.txt").writeText("hello\n")
        }
        val verdict = AgentCommandPolicy.evaluate(
            rawCommand = "cat /data/data/com.atoncode.agent/files/x",
            workingDirectory = root,
            allowedRoots = listOf(root)
        )
        assertEquals(CommandPolicyDecision.BLOCK, verdict.decision)
        assertTrue(verdict.reason.contains("App-private path blocked"))
    }

    @Test
    fun `new app id data directory is a protected path string`() {
        assertTrue(WorkingDirectoryValidator.isProtectedPathString("/data/user/0/com.atoncode.agent/shared_prefs"))
        assertTrue(WorkingDirectoryValidator.isProtectedPathString("/data/user/0/com.atoncode.app/shared_prefs"))
    }
}
