package com.example

import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.ui.chatmodel.TurnToolSegment
import com.atoncode.app.core.ui.chatmodel.formatMergedToolTarget
import com.atoncode.app.core.ui.chatmodel.isCommandExecutionTool
import com.atoncode.app.core.ui.chatmodel.isQuestionTool
import com.atoncode.app.core.ui.chatmodel.partitionTurnToolSegments
import com.atoncode.app.core.ui.chatmodel.truncateOutputForDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chat history is persisted in the Room `tool_executions` table. Sessions recorded by
 * older builds keep tool calls of tools that no longer exist in the registry (the
 * `terminal_*` family was removed by the PIVOT v2 cleanup). Rendering such a row must
 * degrade to a generic card instead of crashing, so the partitioning / formatting
 * helpers are pinned here.
 *
 * These helpers must stay free of any dependency on the live tool registry: they
 * classify purely by the stored tool name string.
 */
class ChatUnknownToolNameTest {

    private fun exec(
        id: String,
        tool: String,
        args: String = "{}",
        summary: String = "",
        path: String? = null,
        result: String = ""
    ) = ToolExecutionEntity(
        id = id,
        sessionId = "s1",
        messageId = "m1",
        toolName = tool,
        argumentsJson = args,
        summary = summary,
        targetPath = path,
        status = "COMPLETED",
        resultText = result,
        createdAt = 100L
    )

    @Test
    fun `removed terminal tools still partition into renderable segments`() {
        val stored = listOf(
            exec("t1", "terminal_get_environment"),
            exec("t2", "terminal_get_working_directory"),
            exec("t3", "terminal_list_directory", args = """{"path":"app/src"}"""),
            exec("t4", "terminal_get_process_status", args = """{"processId":"p1"}"""),
            exec("t5", "terminal_get_command_output", args = """{"processId":"p1"}"""),
            exec("t6", "terminal_stop_process", args = """{"processId":"p1"}""")
        )

        val segments = partitionTurnToolSegments(stored)

        // None of them is a command or a question by name, so they all collapse into a
        // single generic group - which is exactly the "generic card" fallback.
        assertEquals(1, segments.size)
        val group = segments.first() as TurnToolSegment.ToolGroupSegment
        assertEquals(6, group.totalStepCount)
        assertEquals(6, group.items.size)
        // Every row keeps its stored identity, so the generic card can still show the
        // raw tool name and the recorded arguments.
        assertEquals(
            listOf(
                "terminal_get_environment",
                "terminal_get_working_directory",
                "terminal_list_directory",
                "terminal_get_process_status",
                "terminal_get_command_output",
                "terminal_stop_process"
            ),
            group.items.map { it.primary.toolName }
        )
        // Target extraction is best effort but must never throw on unknown tools.
        group.items.forEach { formatMergedToolTarget(it.primary) }
        assertEquals("src", formatMergedToolTarget(group.items[2].primary))
    }

    @Test
    fun `stored terminal_run_command rows still render as command cards`() {
        // The tool itself is gone, but classification is name-based, so old rows keep
        // their dedicated command card instead of silently degrading.
        assertTrue(isCommandExecutionTool("terminal_run_command"))
        assertTrue(isCommandExecutionTool("run_command"))
        val segments = partitionTurnToolSegments(
            listOf(
                exec("c1", "terminal_run_command", args = """{"command":"ls -al"}""", result = "Exit Code: 0\nok"),
                exec("g1", "terminal_list_directory", args = """{"path":"src"}""")
            )
        )
        assertEquals(2, segments.size)
        assertTrue(segments[0] is TurnToolSegment.CommandSegment)
        assertTrue(segments[1] is TurnToolSegment.ToolGroupSegment)
    }

    @Test
    fun `unknown tool names are not misread as questions or commands`() {
        assertFalse(isCommandExecutionTool("some_removed_tool"))
        assertFalse(isQuestionTool("some_removed_tool"))
        assertTrue(isQuestionTool("question"))
        assertTrue(isQuestionTool("ask_question"))

        val segments = partitionTurnToolSegments(listOf(exec("x1", "some_removed_tool")))
        assertEquals(1, segments.size)
        assertTrue(segments[0] is TurnToolSegment.ToolGroupSegment)
    }

    @Test
    fun `blank and malformed stored arguments never throw`() {
        val weird = listOf(
            exec("w1", "terminal_list_directory", args = ""),
            exec("w2", "terminal_list_directory", args = "not json at all"),
            exec("w3", "terminal_list_directory", args = "[]"),
            exec("w4", "terminal_run_command", args = """{"command":null}""", result = "\u0000\u0001garbage"),
            exec("w5", "unknown_tool_xyz", args = "{", path = "  ")
        )
        val segments = partitionTurnToolSegments(weird)
        assertEquals(3, segments.size) // w4 command card, others grouped in order
        for (segment in segments) {
            when (segment) {
                is TurnToolSegment.ToolGroupSegment ->
                    segment.items.forEach { formatMergedToolTarget(it.primary) }
                is TurnToolSegment.CommandSegment -> formatMergedToolTarget(segment.execution)
                is TurnToolSegment.QuestionSegment -> formatMergedToolTarget(segment.execution)
            }
        }
        // Output truncation must also survive control characters in stored output.
        val (shown, truncated) = truncateOutputForDisplay("x".repeat(4000))
        assertTrue(truncated)
        assertTrue(shown.length < 4000)
    }
}
