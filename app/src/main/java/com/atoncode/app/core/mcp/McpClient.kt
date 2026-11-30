package com.atoncode.app.core.mcp

import kotlinx.serialization.json.JsonObject

/**
 * High-level single-server MCP client coordinating transport connection, handshake,
 * capability discovery, and tool/resource/prompt execution.
 */
class McpClient(
    private val transport: McpTransport
) {
    private val protocol = McpProtocolHandler(transport)

    @Volatile
    var capabilities: McpServerCapabilities = McpServerCapabilities()
        private set

    fun isConnected(): Boolean = transport.isConnected()

    suspend fun connectAndInitialize(): Result<McpServerCapabilities> {
        transport.connect().getOrElse { return Result.failure(it) }
        val caps = protocol.initialize().getOrElse { err ->
            transport.close()
            return Result.failure(err)
        }
        capabilities = caps
        return Result.success(caps)
    }

    suspend fun discoverTools(): Result<List<McpToolDescriptor>> = protocol.listTools()

    suspend fun discoverResources(): Result<List<McpResourceDescriptor>> = protocol.listResources()

    suspend fun discoverPrompts(): Result<List<McpPromptDescriptor>> = protocol.listPrompts()

    suspend fun callTool(name: String, arguments: JsonObject): Result<McpToolInvocationResult> =
        protocol.callTool(name, arguments)

    suspend fun readResource(uri: String): Result<McpResourceContent> =
        protocol.readResource(uri)

    suspend fun getPrompt(name: String, arguments: Map<String, String> = emptyMap()): Result<McpPromptResult> =
        protocol.getPrompt(name, arguments)

    fun close() {
        transport.close()
    }
}
