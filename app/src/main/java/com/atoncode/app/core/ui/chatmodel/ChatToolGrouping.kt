package com.atoncode.app.core.ui.chatmodel

import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.domain.model.ToolExecutionStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

const val MAX_VISIBLE_COLLAPSED_TOOL_ROWS = 20
const val MAX_DISPLAY_OUTPUT_CHARS = 3000
const val MAX_QUESTION_OPTION_CHIPS = 3

data class CollapsedToolItem(
    val primary: ToolExecutionEntity,
    val repeatCount: Int = 1,
    val executions: List<ToolExecutionEntity> = listOf(primary)
) {
    val stableKey: String
        get() = primary.id.ifBlank { "${primary.toolName}_${primary.createdAt}_${repeatCount}" }
}

sealed interface TurnToolSegment {
    data class ToolGroupSegment(
        val items: List<CollapsedToolItem>,
        val totalStepCount: Int
    ) : TurnToolSegment

    data class CommandSegment(
        val execution: ToolExecutionEntity
    ) : TurnToolSegment

    data class QuestionSegment(
        val execution: ToolExecutionEntity
    ) : TurnToolSegment
}

fun isCommandExecutionTool(toolName: String): Boolean =
    toolName.trim().lowercase() in setOf(
        "run_command",
        // Removed by the PIVOT v2 cleanup, but rows stored by older builds must keep
        // rendering as command cards rather than degrade to a generic card.
        "terminal_run_command"
    )

fun isQuestionTool(toolName: String): Boolean =
    toolName.trim().lowercase() in setOf("question", "ask_question")

/**
 * STEP 6d-3 — the command text stored for a `run_command` tool call, or null when
 * the stored arguments are blank / malformed / have no non-blank `command`.
 * Pure helper: never executes anything, only reads the persisted arguments JSON.
 */
fun shellCommandTextForRerun(argumentsJson: String): String? {
    val trimmed = argumentsJson.trim()
    if (trimmed.isEmpty()) return null
    return runCatching {
        val json = Json.parseToJsonElement(trimmed) as? JsonObject ?: return@runCatching null
        val cmd = (json["command"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()
        cmd?.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

/**
 * Whether a finished `run_command` card may show the Re-run button.
 *
 * Only the current `run_command` tool is re-runnable (the removed legacy
 * `terminal_run_command` rows stay read-only — no `core/terminal` path is ever
 * brought back). In-progress / waiting-approval rows are never re-runnable, and
 * the re-run itself always goes through the same policy + approval gate.
 */
fun isRerunnableShellCommand(execution: ToolExecutionEntity): Boolean {
    if (execution.toolName.trim().lowercase() != "run_command") return false
    val status = execution.status.trim().uppercase()
    if (status == ToolExecutionStatus.RUNNING_COMMAND.name ||
        status == ToolExecutionStatus.WAITING_APPROVAL.name ||
        status == ToolExecutionStatus.THINKING.name
    ) {
        return false
    }
    return shellCommandTextForRerun(execution.argumentsJson) != null
}

fun partitionTurnToolSegments(executions: List<ToolExecutionEntity>): List<TurnToolSegment> {
    if (executions.isEmpty()) return emptyList()
    val segments = mutableListOf<TurnToolSegment>()
    val buffer = mutableListOf<ToolExecutionEntity>()

    fun flushBuffer() {
        if (buffer.isEmpty()) return
        val merged = mergeRepeatedReads(buffer)
        segments.add(
            TurnToolSegment.ToolGroupSegment(
                items = merged,
                totalStepCount = buffer.size
            )
        )
        buffer.clear()
    }

    for (exec in executions) {
        when {
            isCommandExecutionTool(exec.toolName) -> {
                flushBuffer()
                segments.add(TurnToolSegment.CommandSegment(exec))
            }
            isQuestionTool(exec.toolName) -> {
                flushBuffer()
                segments.add(TurnToolSegment.QuestionSegment(exec))
            }
            else -> buffer.add(exec)
        }
    }
    flushBuffer()
    return segments
}

fun mergeRepeatedReads(executions: List<ToolExecutionEntity>): List<CollapsedToolItem> {
    if (executions.isEmpty()) return emptyList()
    val out = mutableListOf<CollapsedToolItem>()
    val readKeyToIndex = mutableMapOf<Pair<String, String>, Int>()

    for (exec in executions) {
        val bucket = readMergeBucket(exec.toolName)
        val rawPath = exec.targetPath?.trim()?.takeIf { it.isNotEmpty() }
            ?: extractJsonStringArg(exec.argumentsJson, listOf("path", "filePath"))
        if (bucket != null && !rawPath.isNullOrBlank()) {
            val normalizedPath = com.atoncode.app.core.files.PathSanitizer.sanitizeRelativePath(rawPath)
                ?.joinToString("/")
                ?.lowercase()
                ?: rawPath.replace('\\', '/').removePrefix("./").trimStart('/').lowercase()
            val key = bucket to normalizedPath
            val existingIdx = readKeyToIndex[key]
            if (existingIdx != null) {
                val prev = out[existingIdx]
                out[existingIdx] = prev.copy(
                    primary = exec,
                    repeatCount = prev.repeatCount + 1,
                    executions = prev.executions + exec
                )
                continue
            }
            readKeyToIndex[key] = out.size
        }
        out.add(CollapsedToolItem(primary = exec))
    }
    return out
}

fun <T> visibleRecentRows(
    items: List<T>,
    showAll: Boolean,
    maxRows: Int = MAX_VISIBLE_COLLAPSED_TOOL_ROWS
): Pair<List<T>, Int> {
    if (showAll || items.size <= maxRows) return items to 0
    return items.takeLast(maxRows) to items.size
}

fun truncateOutputForDisplay(
    text: String,
    maxChars: Int = MAX_DISPLAY_OUTPUT_CHARS
): Pair<String, Boolean> {
    if (text.length <= maxChars) return text to false
    return "${text.take(maxChars)}\n… (truncated to $maxChars of ${text.length} chars; tap Expand for full output)" to true
}

fun formatMergedToolTarget(exec: ToolExecutionEntity): String {
    val rawPath = exec.targetPath?.takeIf { it.isNotBlank() }
        ?: extractJsonStringArg(exec.argumentsJson, listOf("path", "filePath", "source_path", "source"))
    return if (!rawPath.isNullOrBlank()) {
        rawPath.substringAfterLast('/').ifBlank { rawPath }
    } else if (exec.summary.isNotBlank() && exec.summary != exec.toolName) {
        exec.summary
    } else {
        extractJsonStringArg(
            exec.argumentsJson,
            listOf("query", "pattern", "command", "url", "name", "new_name")
        ).orEmpty()
    }
}

private fun readMergeBucket(toolName: String): String? = when (toolName.trim().lowercase()) {
    "read_file", "read_file_range" -> "read"
    "get_file_metadata", "file_stat" -> "meta"
    else -> null
}

private fun extractJsonStringArg(raw: String, keys: List<String>): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return runCatching {
        val json = Json.parseToJsonElement(trimmed) as? JsonObject ?: return@runCatching null
        for (k in keys) {
            val v = (json[k] as? JsonPrimitive)?.contentOrNull?.trim()
            if (!v.isNullOrBlank()) return@runCatching v
        }
        null
    }.getOrNull()
}
