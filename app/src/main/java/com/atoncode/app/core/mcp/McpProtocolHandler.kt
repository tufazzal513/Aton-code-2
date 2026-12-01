package com.atoncode.app.core.mcp

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Implements MCP JSON-RPC lifecycle (`initialize`, `tools/list`, `tools/call`,
 * `resources/list`, `resources/read`, `prompts/list`, `prompts/get`) with bounded outputs.
 */
class McpProtocolHandler(
    private val transport: McpTransport
) {
    companion object {
        const val MAX_TOOL_OUTPUT_CHARS = 16_000
        const val MAX_RESOURCE_CHARS = 24_000
        private const val MAX_PAGINATION_PAGES = 10
    }

    suspend fun initialize(): Result<McpServerCapabilities> {
        val params = buildJsonObject {
            put("protocolVersion", "2025-03-26")
            put("capabilities", buildJsonObject {})
            put(
                "clientInfo",
                buildJsonObject {
                    put("name", "ATON CODE")
                    put("version", "1.0.0")
                }
            )
        }
        val result = transport.sendRequest("initialize", params)
            .getOrElse { return Result.failure(it) }

        val obj = runCatching { result.jsonObject }.getOrElse {
            return Result.failure(IllegalStateException("Invalid MCP initialize response."))
        }

        val protocolVersion = obj["protocolVersion"].asStringOrNull().orEmpty()
        val serverInfo = obj["serverInfo"] as? JsonObject
        val serverName = serverInfo?.get("name").asStringOrNull().orEmpty()
        val serverVersion = serverInfo?.get("version").asStringOrNull().orEmpty()
        val caps = obj["capabilities"] as? JsonObject

        // Best-effort initialized notification per MCP spec
        transport.sendNotification("notifications/initialized")

        return Result.success(
            McpServerCapabilities(
                protocolVersion = protocolVersion,
                serverName = serverName,
                serverVersion = serverVersion,
                supportsTools = caps == null || caps.isEmpty() || caps.containsKey("tools"),
                supportsResources = caps?.containsKey("resources") == true,
                supportsPrompts = caps?.containsKey("prompts") == true
            )
        )
    }

    suspend fun listTools(): Result<List<McpToolDescriptor>> = runCatching {
        val collected = mutableListOf<McpToolDescriptor>()
        var cursor: String? = null
        repeat(MAX_PAGINATION_PAGES) {
            val params = cursor?.let { c -> buildJsonObject { put("cursor", c) } }
            val res = transport.sendRequest("tools/list", params).getOrThrow().jsonObject
            val arr = res["tools"] as? JsonArray ?: JsonArray(emptyList())
            arr.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val name = obj["name"].asStringOrNull()?.trim().orEmpty()
                if (name.isNotEmpty()) {
                    val schema = (obj["inputSchema"] as? JsonObject) ?: JsonObject(emptyMap())
                    val annotations = obj["annotations"] as? JsonObject
                    val readOnly = (annotations?.get("readOnlyHint") as? JsonPrimitive)?.booleanOrNull == true
                    collected.add(
                        McpToolDescriptor(
                            name = name,
                            description = obj["description"].asStringOrNull().orEmpty(),
                            inputSchema = schema,
                            readOnlyHint = readOnly
                        )
                    )
                }
            }
            cursor = res["nextCursor"].asStringOrNull()?.takeIf { it.isNotBlank() }
            if (cursor == null) return@runCatching collected
        }
        collected
    }

    suspend fun listResources(): Result<List<McpResourceDescriptor>> = runCatching {
        val collected = mutableListOf<McpResourceDescriptor>()
        var cursor: String? = null
        repeat(MAX_PAGINATION_PAGES) {
            val params = cursor?.let { c -> buildJsonObject { put("cursor", c) } }
            val res = transport.sendRequest("resources/list", params).getOrThrow().jsonObject
            val arr = res["resources"] as? JsonArray ?: JsonArray(emptyList())
            arr.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val uri = obj["uri"].asStringOrNull()?.trim().orEmpty()
                if (uri.isNotEmpty()) {
                    collected.add(
                        McpResourceDescriptor(
                            uri = uri,
                            name = obj["name"].asStringOrNull().orEmpty(),
                            description = obj["description"].asStringOrNull().orEmpty(),
                            mimeType = obj["mimeType"].asStringOrNull().orEmpty()
                        )
                    )
                }
            }
            cursor = res["nextCursor"].asStringOrNull()?.takeIf { it.isNotBlank() }
            if (cursor == null) return@runCatching collected
        }
        collected
    }

    suspend fun listPrompts(): Result<List<McpPromptDescriptor>> = runCatching {
        val collected = mutableListOf<McpPromptDescriptor>()
        var cursor: String? = null
        repeat(MAX_PAGINATION_PAGES) {
            val params = cursor?.let { c -> buildJsonObject { put("cursor", c) } }
            val res = transport.sendRequest("prompts/list", params).getOrThrow().jsonObject
            val arr = res["prompts"] as? JsonArray ?: JsonArray(emptyList())
            arr.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val name = obj["name"].asStringOrNull()?.trim().orEmpty()
                if (name.isNotEmpty()) {
                    val argList = (obj["arguments"] as? JsonArray)?.mapNotNull { argEl ->
                        val argObj = argEl as? JsonObject ?: return@mapNotNull null
                        val argName = argObj["name"].asStringOrNull()?.trim().orEmpty()
                        if (argName.isEmpty()) return@mapNotNull null
                        McpPromptArgument(
                            name = argName,
                            description = argObj["description"].asStringOrNull().orEmpty(),
                            required = (argObj["required"] as? JsonPrimitive)?.booleanOrNull == true
                        )
                    }.orEmpty()
                    collected.add(
                        McpPromptDescriptor(
                            name = name,
                            description = obj["description"].asStringOrNull().orEmpty(),
                            arguments = argList
                        )
                    )
                }
            }
            cursor = res["nextCursor"].asStringOrNull()?.takeIf { it.isNotBlank() }
            if (cursor == null) return@runCatching collected
        }
        collected
    }

    suspend fun callTool(name: String, arguments: JsonObject): Result<McpToolInvocationResult> = runCatching {
        val params = buildJsonObject {
            put("name", name)
            put("arguments", arguments)
        }
        val res = transport.sendRequest("tools/call", params).getOrThrow().jsonObject
        val isError = (res["isError"] as? JsonPrimitive)?.booleanOrNull == true
        val contentArr = res["content"] as? JsonArray
        val joined = if (contentArr != null) {
            contentArr.mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                when (obj["type"].asStringOrNull()) {
                    "text" -> obj["text"].asStringOrNull()
                    "resource" -> {
                        val r = obj["resource"] as? JsonObject
                        r?.get("text").asStringOrNull() ?: r?.get("uri").asStringOrNull()
                    }
                    else -> obj.toString()
                }
            }.joinToString("\n\n")
        } else {
            res.toString()
        }
        val truncated = joined.length > MAX_TOOL_OUTPUT_CHARS
        val bounded = if (truncated) {
            joined.take(MAX_TOOL_OUTPUT_CHARS) + "\n...[MCP tool output truncated]"
        } else {
            joined
        }
        McpToolInvocationResult(
            isError = isError,
            contentText = bounded,
            isTruncated = truncated
        )
    }

    suspend fun readResource(uri: String): Result<McpResourceContent> = runCatching {
        val params = buildJsonObject { put("uri", uri) }
        val res = transport.sendRequest("resources/read", params).getOrThrow().jsonObject
        val contents = res["contents"]?.jsonArray ?: JsonArray(emptyList())
        val first = contents.firstOrNull()?.jsonObject
        val text = contents.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            o["text"].asStringOrNull() ?: o["blob"].asStringOrNull()?.let { "[Binary resource blob (${it.length} base64 chars)]" }
        }.joinToString("\n\n")
        val truncated = text.length > MAX_RESOURCE_CHARS
        val bounded = if (truncated) text.take(MAX_RESOURCE_CHARS) + "\n...[resource truncated]" else text
        McpResourceContent(
            uri = uri,
            mimeType = first?.get("mimeType").asStringOrNull().orEmpty(),
            textContent = bounded,
            isTruncated = truncated
        )
    }

    suspend fun getPrompt(name: String, arguments: Map<String, String>): Result<McpPromptResult> = runCatching {
        val params = buildJsonObject {
            put("name", name)
            if (arguments.isNotEmpty()) {
                put(
                    "arguments",
                    buildJsonObject {
                        arguments.forEach { (k, v) -> put(k, v) }
                    }
                )
            }
        }
        val res = transport.sendRequest("prompts/get", params).getOrThrow().jsonObject
        val desc = res["description"].asStringOrNull().orEmpty()
        val msgs = (res["messages"] as? JsonArray)?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val role = obj["role"].asStringOrNull().orEmpty()
            val contentObj = obj["content"] as? JsonObject
            val text = contentObj?.get("text").asStringOrNull()
                ?: (obj["content"] as? JsonPrimitive)?.contentOrNull
                ?: ""
            if (text.isBlank()) null else if (role.isNotBlank()) "[$role] $text" else text
        }.orEmpty().joinToString("\n\n")

        McpPromptResult(description = desc, renderedText = msgs)
    }

    private fun JsonElement?.asStringOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull
}
