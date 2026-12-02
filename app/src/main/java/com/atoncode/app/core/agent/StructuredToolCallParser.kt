package com.atoncode.app.core.agent

import com.atoncode.app.core.ai.ProviderToolCall
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.util.UUID

sealed interface StructuredToolParseResult {
    data class ToolCalls(val calls: List<ProviderToolCall>, val preambleText: String = "") : StructuredToolParseResult
    data object NotAToolCall : StructuredToolParseResult
    data class MalformedToolEnvelope(val reason: String) : StructuredToolParseResult
}

/**
 * Strict structured-output tool-call parser used ONLY when a model/provider lacks native
 * function/tool calling and structured-output fallback is explicitly active.
 *
 * Expected envelope (entire response or sole JSON fenced block):
 * {
 *   "aton_tool_calls": [
 *     { "name": "read_file", "arguments": { "path": "README.md" } }
 *   ],
 *   "thought": "optional"
 * }
 *
 * Arbitrary natural language prose or ordinary code blocks will NEVER trigger tool execution.
 */
object StructuredToolCallParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    private val fencedJsonRegex = Regex("^```(?:json)?\\s*\\n([\\s\\S]*?)\\n```\\s*$", RegexOption.IGNORE_CASE)
    private val fencedToolBlockRegex = Regex("```tool\\s*\\n([\\s\\S]*?)\\n```", RegexOption.IGNORE_CASE)

    fun parse(rawOutput: String): StructuredToolParseResult {
        val trimmed = rawOutput.trim()
        if (trimmed.isEmpty()) return StructuredToolParseResult.NotAToolCall

        val toolBlockMatches = fencedToolBlockRegex.findAll(rawOutput).toList()
        if (toolBlockMatches.isNotEmpty()) {
            return parseToolBlocks(rawOutput, toolBlockMatches)
        }

        val candidateJson = when {
            trimmed.startsWith("{") && trimmed.endsWith("}") -> trimmed
            else -> fencedJsonRegex.matchEntire(trimmed)?.groupValues?.getOrNull(1)?.trim()
                ?: return StructuredToolParseResult.NotAToolCall
        }

        val rootElement: JsonElement = runCatching { json.parseToJsonElement(candidateJson) }
            .getOrElse {
                return if (candidateJson.contains("\"aton_tool_calls\"")) {
                    StructuredToolParseResult.MalformedToolEnvelope("Malformed JSON tool envelope: ${it.message}")
                } else {
                    StructuredToolParseResult.NotAToolCall
                }
            }

        val rootObj = rootElement as? JsonObject ?: return StructuredToolParseResult.NotAToolCall
        val callsElement = rootObj["aton_tool_calls"] ?: return StructuredToolParseResult.NotAToolCall
        val callsArray = callsElement as? JsonArray
            ?: return StructuredToolParseResult.MalformedToolEnvelope("'aton_tool_calls' must be a JSON array.")

        if (callsArray.isEmpty()) {
            return StructuredToolParseResult.NotAToolCall
        }

        val parsedCalls = mutableListOf<ProviderToolCall>()
        callsArray.forEachIndexed { index, item ->
            val obj = item as? JsonObject
                ?: return StructuredToolParseResult.MalformedToolEnvelope("Tool call entry at index $index must be a JSON object.")
            when (val single = parseSingleCallObject(obj, "Tool call at index $index")) {
                is SingleCallParse.Valid -> parsedCalls.add(single.call)
                is SingleCallParse.Error -> return StructuredToolParseResult.MalformedToolEnvelope(single.reason)
            }
        }

        val thought = (rootObj["thought"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return StructuredToolParseResult.ToolCalls(parsedCalls, thought)
    }

    private fun parseToolBlocks(
        rawOutput: String,
        matches: List<MatchResult>
    ): StructuredToolParseResult {
        val parsedCalls = mutableListOf<ProviderToolCall>()
        matches.forEachIndexed { index, match ->
            val inner = match.groupValues[1].trim()
            val obj = runCatching { json.parseToJsonElement(inner) as? JsonObject }
                .getOrElse {
                    return StructuredToolParseResult.MalformedToolEnvelope("Malformed JSON inside ```tool block #${index + 1}: ${it.message}")
                }
                ?: return StructuredToolParseResult.MalformedToolEnvelope("```tool block #${index + 1} must contain a JSON object.")

            when (val single = parseSingleCallObject(obj, "```tool block #${index + 1}")) {
                is SingleCallParse.Valid -> parsedCalls.add(single.call)
                is SingleCallParse.Error -> return StructuredToolParseResult.MalformedToolEnvelope(single.reason)
            }
        }
        val preamble = fencedToolBlockRegex.replace(rawOutput, "").trim()
        return StructuredToolParseResult.ToolCalls(parsedCalls, preamble)
    }

    private sealed interface SingleCallParse {
        data class Valid(val call: ProviderToolCall) : SingleCallParse
        data class Error(val reason: String) : SingleCallParse
    }

    private fun parseSingleCallObject(obj: JsonObject, label: String): SingleCallParse {
        val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?: return SingleCallParse.Error("$label is missing a valid string 'name'.")
        if (name.isBlank()) {
            return SingleCallParse.Error("$label has a blank 'name'.")
        }
        val argsElem = obj["arguments"] ?: obj["args"]
        val argsJson = when (argsElem) {
            null -> "{}"
            is JsonObject -> argsElem.toString()
            is JsonPrimitive -> {
                val str = argsElem.contentOrNull?.trim().orEmpty()
                if (str.isEmpty()) "{}" else runCatching { json.parseToJsonElement(str).jsonObject.toString() }
                    .getOrElse {
                        return SingleCallParse.Error("Tool '$name' has invalid JSON string arguments.")
                    }
            }
            else -> return SingleCallParse.Error("Tool '$name' arguments must be a JSON object.")
        }
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: "struct_${UUID.randomUUID().toString().take(8)}"
        return SingleCallParse.Valid(ProviderToolCall(id = id, name = name, argumentsJson = argsJson))
    }
}
