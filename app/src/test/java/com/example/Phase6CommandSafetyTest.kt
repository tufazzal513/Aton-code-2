package com.example

import com.atoncode.app.core.command.CommandRiskClassifier
import com.atoncode.app.core.command.OutputSanitizer
import com.atoncode.app.core.command.ShellCommandParser
import com.atoncode.app.core.command.TerminalSecretRedactor
import com.atoncode.app.core.command.WorkingDirectoryValidator
import com.atoncode.app.domain.model.CommandRiskLevel
import com.atoncode.app.domain.model.TerminalCommandCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The command-safety core of Phase 6 that survived the PIVOT: working-directory
 * confinement, shell parsing and risk classification. These tests came from
 * `Phase6TerminalEngineTest` (deleted with the terminal engine) and are carried
 * over unchanged, because the classes
 * under test are still the gate that `run_command` relies on.
 */
class Phase6CommandSafetyTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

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
        assertTrue(WorkingDirectoryValidator.isProtectedPathString("/data/user/0/com.atoncode.agent/shared_prefs"))
        assertTrue(WorkingDirectoryValidator.isProtectedPathString("/data/user/0/com.other.app/files"))

        // PART A (2026-12-25): the workspace of the NEW app id is still allowed.
        val newIdFiles = File(fakeAppUserRoot, "data/user/0/com.atoncode.agent/files/terminal_workspace").apply { mkdirs() }
        assertTrue(WorkingDirectoryValidator.validateDirectory(newIdFiles, listOf(newIdFiles)).isSuccess)
        assertFalse(WorkingDirectoryValidator.isProtectedPathString(newIdFiles.absolutePath))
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
        assertFalse(CommandRiskClassifier.isAlwaysAllowPermitted(curlEval))
    }

    @Test
    fun `test 06b a person may run bash but an agent may not`() {
        val workDir = tempFolder.newFolder("shell_wd")

        // A human at the terminal: allowed, but only behind approval.
        val human = CommandRiskClassifier.classify(
            ShellCommandParser.parse("bash -c 'echo hi'"), workDir, listOf(workDir), interactive = true
        )
        assertEquals(CommandRiskLevel.HIGH_RISK, human.riskLevel)
        assertFalse(CommandRiskClassifier.isAlwaysAllowPermitted(human))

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
    fun `output sanitizer strips ansi escapes and keeps plain text`() {
        val colored = "\u001B[32mok\u001B[0m and \u001B[1;31mfailed\u001B[0m"
        assertEquals("ok and failed", OutputSanitizer.stripAnsi(colored))

        // Carriage returns and CRLF are normalised to plain newlines.
        assertEquals("a\nb\nc", OutputSanitizer.stripAnsi("a\r\nb\rc"))
        assertEquals("plain output", OutputSanitizer.stripAnsi("plain output"))
    }

    @Test
    fun `output sanitizer redacts secret-like tokens`() {
        assertFalse(OutputSanitizer.redactSecrets("token=sk-abcdefghijklmnop1234").contains("sk-abcdefghijklmnop1234"))
        assertFalse(OutputSanitizer.redactSecrets("Authorization: Bearer abcdefghijklmnop").contains("abcdefghijklmnop"))
        assertFalse(OutputSanitizer.redactSecrets("api_key: 'supersecretvalue123'").contains("supersecretvalue123"))
        assertEquals("[REDACTED]", OutputSanitizer.redactSecrets("sk-abcdefghijklmnop1234"))
    }

    @Test
    fun `secret redactor masks credentials in commands and shell output`() {
        assertFalse(TerminalSecretRedactor.redact("curl -H 'Authorization: Bearer abcdefghijkl'").contains("abcdefghijkl"))
        assertNotEquals(
            "password=hunter2hunter2",
            TerminalSecretRedactor.redact("password=hunter2hunter2")
        )
        assertFalse(TerminalSecretRedactor.redact("export API_KEY=sk-abcdefghijklmnop1234").contains("sk-abcdefghijklmnop1234"))
    }
}
