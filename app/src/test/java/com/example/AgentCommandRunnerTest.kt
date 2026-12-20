package com.example

import com.atoncode.app.core.command.AgentCommandRunner
import com.atoncode.app.core.command.CommandRunResult
import com.atoncode.app.core.command.CommandTerminationState
import com.atoncode.app.core.command.buildLivePartialOutputText
import com.atoncode.app.core.command.buildOutputText
import com.atoncode.app.core.command.parseProcStatParentPid
import com.atoncode.app.core.command.timeoutLabel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * STEP 6b: the only place that really starts a shell process.
 *
 * These tests run on the JVM CI host, so the shell is the JVM fixture
 * (`/bin/sh`). No Android API is needed and no blocked command is ever run.
 */
class AgentCommandRunnerTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private fun dir(): File = tempFolder.newFolder()

    private fun runIn(
        command: String,
        workingDirectory: File,
        timeoutMillis: Long = 5_000L,
        runner: AgentCommandRunner = AgentCommandRunner()
    ): CommandRunResult = runBlocking { runner.run(command, workingDirectory, timeoutMillis) }

    // ------------------------------------------------------------- exit codes

    @Test
    fun `successful command reports the real exit code and stdout`() {
        val result = runIn("echo aton_ok", dir())

        assertEquals(CommandTerminationState.EXITED, result.termination)
        assertEquals(0, result.exitCode ?: -1)
        assertTrue(result.isSuccess)
        assertNull(result.errorMessage)
        assertTrue(result.stdout.contains("aton_ok"))
        assertEquals("", result.stderr)
        assertFalse(result.truncated)
        assertTrue(result.outputText.startsWith("Exit Code: 0"))
        assertTrue(result.outputText.contains("[stdout]"))
        assertFalse(result.outputText.contains("[stderr]"))
        assertFalse(result.outputText.contains("Status:"))
    }

    @Test
    fun `failed command keeps the real exit code and is not success`() {
        val result = runIn("exit 3", dir())

        assertEquals(CommandTerminationState.EXITED, result.termination)
        assertEquals(3, result.exitCode ?: -1)
        assertFalse(result.isSuccess)
        val error = result.errorMessage
        assertTrue(error != null && error.contains("3"))
        assertTrue(result.outputText.startsWith("Exit Code: 3"))
        assertTrue(result.outputText.contains("(no output)"))
    }

    @Test
    fun `command without output reports no output honestly`() {
        val result = runIn("true", dir())

        assertTrue(result.isSuccess)
        assertEquals("", result.stdout)
        assertEquals("", result.stderr)
        assertTrue(result.outputText.contains("(no output)"))
    }

    @Test
    fun `stderr is captured separately from stdout`() {
        val result = runIn("echo only_err 1>&2", dir())

        assertTrue(result.isSuccess)
        assertEquals("", result.stdout)
        assertTrue(result.stderr.contains("only_err"))
        assertTrue(result.outputText.contains("[stderr]"))
        assertFalse(result.outputText.contains("[stdout]"))
    }

    // ---------------------------------------------------------------- capture

    @Test
    fun `capture budget truncates output and says so`() {
        val runner = AgentCommandRunner(maxCaptureBytes = 100)
        val result = runIn("printf '%0400d' 0", dir(), runner = runner)

        assertTrue(result.isSuccess)
        assertTrue(result.truncated)
        assertEquals(100, result.stdout.length)
        assertTrue(result.outputText.contains("was truncated"))
    }

    @Test
    fun `output under the cap is never marked truncated`() {
        val runner = AgentCommandRunner(maxCaptureBytes = 4096)
        val result = runIn("printf '%0100d' 0", dir(), runner = runner)

        assertFalse(result.truncated)
        assertEquals(100, result.stdout.length)
        assertFalse(result.outputText.contains("was truncated"))
    }

    // ---------------------------------------------------------------- timeout

    @Test
    fun `timeout stops the process and reports it honestly`() {
        val result = runIn("sleep 5", dir(), timeoutMillis = 500L)

        assertEquals(CommandTerminationState.TIMED_OUT, result.termination)
        assertNull(result.exitCode)
        assertFalse(result.isSuccess)
        val error = result.errorMessage
        assertTrue(error != null && error.contains("timed out"))
        assertTrue(error != null && error.contains("500ms"))
        assertTrue(result.outputText.startsWith("Exit Code: -1"))
        assertTrue(result.outputText.contains("Status: Timed out after 500ms."))
    }

    // -------------------------------------------------------- working folder

    @Test
    fun `missing working directory fails without starting a process`() {
        val missing = File(tempFolder.root, "definitely_missing_dir")
        assertFalse(missing.exists())

        val result = runIn("echo never", missing)

        assertEquals(CommandTerminationState.FAILED, result.termination)
        assertNull(result.exitCode)
        assertFalse(result.isSuccess)
        val error = result.errorMessage
        assertTrue(error != null && error.contains("Working directory does not exist"))
        assertEquals("", result.outputText)
    }

    @Test
    fun `working directory with spaces runs in that exact folder`() {
        val spaced = tempFolder.newFolder("my project")

        val result = runIn("pwd", spaced)

        assertTrue(result.isSuccess)
        assertEquals(spaced.canonicalPath, result.stdout.trim().let { File(it).canonicalPath })
        assertEquals(spaced.absolutePath, result.workingDirectory)
        assertTrue(result.outputText.contains("Working Directory: ${spaced.absolutePath}"))
    }

    // ----------------------------------------------------------- redaction

    @Test
    fun `secret looking values are redacted before they leave the runner`() {
        val result = runIn("echo password=hunter2hunter2secret", dir())

        assertTrue(result.isSuccess)
        assertFalse(result.stdout.contains("hunter2hunter2secret"))
        assertTrue(result.stdout.contains("[REDACTED]"))
        assertFalse(result.outputText.contains("hunter2hunter2secret"))
    }

    // ------------------------------------------------------ partial output

    @Test
    fun `partial output snapshots carry the working directory while running`() {
        val workDir = dir()
        val snapshots = mutableListOf<String>()

        val result = runBlocking {
            AgentCommandRunner().run(
                command = "echo partial_marker; sleep 2",
                workingDirectory = workDir,
                timeoutMillis = 5_000L,
                onPartialOutput = { snapshot -> snapshots.add(snapshot) }
            )
        }

        assertTrue(result.isSuccess)
        assertTrue(result.stdout.contains("partial_marker"))
        assertTrue("partial output callback never fired", snapshots.isNotEmpty())
        assertTrue(snapshots.all { it.contains("Working Directory: ${workDir.absolutePath}") })
        assertTrue(snapshots.any { it.contains("partial_marker") })
        assertFalse(snapshots.any { it.contains("Exit Code:") })
    }

    // ----------------------------------------------------------- /proc parse

    @Test
    fun `proc stat parser reads pid and parent pid after the last paren`() {
        assertEquals(123 to 45, parseProcStatParentPid("123 (my proc (x)) S 45 0 0 0 -1"))
        assertEquals(7 to 1, parseProcStatParentPid("7 (sh) R 1 7 7 0 -1"))
    }

    @Test
    fun `proc stat parser returns null for malformed input`() {
        assertNull(parseProcStatParentPid(""))
        assertNull(parseProcStatParentPid("no-parens-here"))
        assertNull(parseProcStatParentPid("12 (x) S not_a_number 0"))
        assertNull(parseProcStatParentPid("12 (x)"))
    }

    // --------------------------------------------------------------- helpers

    @Test
    fun `timeout label keeps whole seconds and shows sub second values in ms`() {
        assertEquals("5s", timeoutLabel(5_000L))
        assertEquals("60s", timeoutLabel(60_000L))
        assertEquals("500ms", timeoutLabel(500L))
        assertEquals("1500ms", timeoutLabel(1_500L))
    }

    @Test
    fun `timeout seconds are clamped to the supported range`() {
        assertEquals(60, AgentCommandRunner.resolveTimeoutSeconds(null, 60))
        assertEquals(30, AgentCommandRunner.resolveTimeoutSeconds(30, 60))
        assertEquals(5, AgentCommandRunner.resolveTimeoutSeconds(0, 60))
        assertEquals(5, AgentCommandRunner.resolveTimeoutSeconds(-9, 60))
        assertEquals(300, AgentCommandRunner.resolveTimeoutSeconds(999, 60))
    }

    @Test
    fun `output text keeps the shape the chat ui parses`() {
        val text = buildOutputText(
            exitCode = 0,
            workDir = "/tmp/x",
            stdout = "hello\n",
            stderr = "",
            truncated = false,
            statusLine = null
        )

        assertTrue(text.startsWith("Exit Code: 0"))
        assertTrue(text.contains("Working Directory: /tmp/x"))
        assertTrue(text.contains("[stdout]"))
        assertTrue(text.contains("hello"))
        assertFalse(text.contains("[stderr]"))
        assertFalse(text.contains("(no output)"))
        assertFalse(text.contains("Status:"))

        val timedOut = buildOutputText(
            exitCode = -1,
            workDir = "/tmp/x",
            stdout = "",
            stderr = "boom",
            truncated = true,
            statusLine = "Timed out after 5s. Process tree terminated after timeout."
        )

        assertTrue(timedOut.contains("Status: Timed out after 5s."))
        assertTrue(timedOut.contains("was truncated"))
        assertTrue(timedOut.contains("[stderr]"))
        assertTrue(timedOut.contains("boom"))
    }

    @Test
    fun `partial output text never pretends to have an exit code`() {
        val live = buildLivePartialOutputText("/tmp/x", "out", "err")

        assertTrue(live.contains("Working Directory: /tmp/x"))
        assertTrue(live.contains("[stdout]"))
        assertTrue(live.contains("[stderr]"))
        assertFalse(live.contains("Exit Code:"))
    }
}
