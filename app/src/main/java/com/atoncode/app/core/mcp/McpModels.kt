package com.atoncode.app.core.mcp

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

enum class McpTransportType(val label: String) {
    STREAMABLE_HTTP("Streamable HTTP"),
    HTTP_SSE("HTTP + SSE (Legacy)"),
    STDIO("Local Stdio (Gated)");

    companion object {
        fun fromStored(raw: String): McpTransportType = when (raw.trim().uppercase()) {
            "STREAMABLE_HTTP" -> STREAMABLE_HTTP
            "STDIO" -> STDIO
            else -> HTTP_SSE
        }
    }
}

enum class McpConnectionState(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    ERROR("Error")
}

enum class McpToolPermissionOverride(val label: String) {
    DEFAULT("Default (Follow Rule)"),
    ALWAYS_ALLOW("Always Allow"),
    DENY("Deny")
}

@Serializable
data class McpToolDescriptor(
    val name: String,
    val description: String = "",
    val inputSchema: JsonObject = JsonObject(emptyMap()),
    val readOnlyHint: Boolean = false
)

@Serializable
data class McpResourceDescriptor(
    val uri: String,
    val name: String = "",
    val description: String = "",
    val mimeType: String = ""
)

@Serializable
data class McpPromptArgument(
    val name: String,
    val description: String = "",
    val required: Boolean = false
)

@Serializable
data class McpPromptDescriptor(
    val name: String,
    val description: String = "",
    val arguments: List<McpPromptArgument> = emptyList()
)

@Serializable
data class McpServerCapabilities(
    val protocolVersion: String = "",
    val serverName: String = "",
    val serverVersion: String = "",
    val supportsTools: Boolean = false,
    val supportsResources: Boolean = false,
    val supportsPrompts: Boolean = false
)

data class McpRuntimeSnapshot(
    val serverId: String,
    val state: McpConnectionState = McpConnectionState.DISCONNECTED,
    val capabilities: McpServerCapabilities = McpServerCapabilities(),
    val tools: List<McpToolDescriptor> = emptyList(),
    val resources: List<McpResourceDescriptor> = emptyList(),
    val prompts: List<McpPromptDescriptor> = emptyList(),
    val lastError: String? = null,
    val connectedAt: Long? = null
)

data class McpToolInvocationResult(
    val isError: Boolean,
    val contentText: String,
    val isTruncated: Boolean = false
)

data class McpResourceContent(
    val uri: String,
    val mimeType: String = "",
    val textContent: String,
    val isTruncated: Boolean = false
)

data class McpPromptResult(
    val description: String = "",
    val renderedText: String
)

data class RegisteredMcpTool(
    val serverId: String,
    val serverName: String,
    val remoteTool: McpToolDescriptor,
    val agentToolName: String,
    val permissionOverride: McpToolPermissionOverride = McpToolPermissionOverride.DEFAULT
)
