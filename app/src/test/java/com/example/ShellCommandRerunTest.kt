package com.example

import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.domain.model.ToolExecutionStatus
import com.atoncode.app.core.ui.chatmodel.isRerunnableShellCommand
import com.atoncode.app.core.ui.chatmodel.shellCommandTextForRerun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * STEP 6d-3 — the Re-run button on a finished `run_command` card.
 *
 * These helpers are pure and must never execute anything: they only read the
 * stored arguments JSON. Only the current `run_command` tool may be re-run
 * (legacy `terminal_run_command` rows stay read-only — no `core/terminal` path
 * is brought back), in-progress / waiting rows are never re-runnable, and the
 * re-run itself always goes back through the policy + approval gate.
 */
class ShellCommandRerunTest {

    private fun exec(
        id: String = "e1",
        tool: String = "run_command",
        args: String = """{"command":"ls -al"}""",
        status: String = ToolExecutionStatus.COMPLETED.name
    ) = ToolExecutionEntity(
        id = id,
        sessionId = "s1",
        messageId = "m1",
        toolName = tool,
        argumentsJson = args,
        status = status,
        createdAt = 100L
    )

    @Test
    fun `valid arguments return the trimmed command`() {
        assertEquals("ls -al", shellCommandTextForRerun("""{"command":"ls -al"}"""))
        assertEquals("pwd", shellCommandTextForRerun("""{"command":"  pwd  "}"""))
        assertEquals(
            "cat README.md",
            shellCommandTextForRerun("""{"command":"cat README.md","workingDirectory":"app","timeoutSeconds":30}""")
        )
    }

    @Test
    fun `blank missing or malformed arguments return null`() {
        assertNull(shellCommandTextForRerun(""))
        assertNull(shellCommandTextForRerun("   "))
        assertNull(shellCommandTextForRerun("not json at all"))
        assertNull(shellCommandTextForRerun("[]"))
        assertNull(shellCommandTextForRerun("""{"command":""}"""))
        assertNull(shellCommandTextForRerun("""{"command":"   "}"""))
        assertNull(shellCommandTextForRerun("""{"command":}"""))
        assertNull(shellCommandTextForRerun("""{"workingDirectory":"app"}"""))
        assertNull(shellCommandTextForRerun("""{"command":42}"""))
    }

    @Test
    fun `completed and failed run_command rows are rerunnable`() {
        assertTrue(isRerunnableShellCommand(exec(status = ToolExecutionStatus.COMPLETED.name)))
        assertTrue(isRerunnableShellCommand(exec(status = ToolExecutionStatus.FAILED.name)))
        assertTrue(isRerunnableShellCommand(exec(status = ToolExecutionStatus.DENIED.name)))
        assertTrue(isRerunnableShellCommand(exec(status = ToolExecutionStatus.CANCELLED.name)))
        assertTrue(isRerunnableShellCommand(exec(tool = " Run_Command ", status = ToolExecutionStatus.COMPLETED.name)))
    }

    @Test
    fun `legacy terminal_run_command rows are never rerunnable`() {
        assertFalse(isRerunnableShellCommand(exec(tool = "terminal_run_command")))
        assertFalse(isRerunnableShellCommand(exec(tool = "run_terminal_command")))
        assertFalse(isRerunnableShellCommand(exec(tool = "run_shell_command")))
    }

    @Test
    fun `in progress and waiting rows are never rerunnable`() {
        assertFalse(isRerunnableShellCommand(exec(status = ToolExecutionStatus.RUNNING_COMMAND.name)))
        assertFalse(isRerunnableShellCommand(exec(status = ToolExecutionStatus.WAITING_APPROVAL.name)))
        assertFalse(isRerunnableShellCommand(exec(status = ToolExecutionStatus.THINKING.name)))
    }

    @Test
    fun `malformed arguments or blank tool name are never rerunnable`() {
        assertFalse(isRerunnableShellCommand(exec(args = "")))
        assertFalse(isRerunnableShellCommand(exec(args = "not json")))
        assertFalse(isRerunnableShellCommand(exec(args = """{"command":"  "}""")))
        assertFalse(isRerunnableShellCommand(exec(tool = "")))
        assertFalse(isRerunnableShellCommand(exec(tool = "   ")))
    }
}
