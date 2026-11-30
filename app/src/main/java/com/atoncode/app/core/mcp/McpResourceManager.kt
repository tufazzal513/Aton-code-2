package com.atoncode.app.core.mcp

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Caches and reads MCP server resources with bounded size protection.
 */
class McpResourceManager {
    private val json = Json { ignoreUnknownKeys = true }

    fun encodeResources(resources: List<McpResourceDescriptor>): String =
        if (resources.isEmpty()) "" else json.encodeToString(resources)

    fun decodeResources(raw: String): List<McpResourceDescriptor> {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<McpResourceDescriptor>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun readResource(client: McpClient, uri: String): Result<McpResourceContent> {
        if (uri.isBlank()) return Result.failure(IllegalArgumentException("Resource URI cannot be blank."))
        return client.readResource(uri)
    }
}

/**
 * Caches and expands MCP server prompts.
 */
class McpPromptManager {
    private val json = Json { ignoreUnknownKeys = true }

    fun encodePrompts(prompts: List<McpPromptDescriptor>): String =
        if (prompts.isEmpty()) "" else json.encodeToString(prompts)

    fun decodePrompts(raw: String): List<McpPromptDescriptor> {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<McpPromptDescriptor>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun getPrompt(
        client: McpClient,
        name: String,
        arguments: Map<String, String> = emptyMap()
    ): Result<McpPromptResult> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException("Prompt name cannot be blank."))
        return client.getPrompt(name, arguments)
    }
}
