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

    fun parse(rawOutput: String): StructuredToolParseResult {
        val trimmed = rawOutput.trim()
        if (trimmed.isEmpty()) return StructuredToolParseResult.NotAToolCall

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
            val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?: return StructuredToolParseResult.MalformedToolEnvelope("Tool call at index $index is missing a valid string 'name'.")
            if (name.isBlank()) {
                return StructuredToolParseResult.MalformedToolEnvelope("Tool call at index $index has a blank 'name'.")
            }
            val argsElem = obj["arguments"]
            val argsJson = when (argsElem) {
                null -> "{}"
                is JsonObject -> argsElem.toString()
                is JsonPrimitive -> {
                    val str = argsElem.contentOrNull?.trim().orEmpty()
                    if (str.isEmpty()) "{}" else runCatching { json.parseToJsonElement(str).jsonObject.toString() }
                        .getOrElse {
                            return StructuredToolParseResult.MalformedToolEnvelope("Tool '$name' has invalid JSON string arguments.")
                        }
                }
                else -> return StructuredToolParseResult.MalformedToolEnvelope("Tool '$name' arguments must be a JSON object.")
            }
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: "struct_${UUID.randomUUID().toString().take(8)}"
            parsedCalls.add(ProviderToolCall(id = id, name = name, argumentsJson = argsJson))
        }

        val thought = (rootObj["thought"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return StructuredToolParseResult.ToolCalls(parsedCalls, thought)
    }
}
