package com.atoncode.app.core.mcp

import com.atoncode.app.core.database.McpServerEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/**
 * Maintains collision-safe agent tool names for discovered MCP tools and per-tool permission overrides.
 */
class McpToolRegistry {

    private val json = Json { ignoreUnknownKeys = true }
    private val registeredByAgentName = ConcurrentHashMap<String, RegisteredMcpTool>()

    fun rebuildIndex(
        servers: List<McpServerEntity>,
        runtimeSnapshots: Map<String, McpRuntimeSnapshot>,
        reservedBuiltInNames: Set<String>
    ): List<RegisteredMcpTool> {
        val usedNames = reservedBuiltInNames.toMutableSet()
        val resolved = mutableListOf<RegisteredMcpTool>()

        servers
            .filter { it.isEnabled && (it.isConnected || runtimeSnapshots[it.id]?.state == McpConnectionState.CONNECTED) }
            .forEach { server ->
                val snapshot = runtimeSnapshots[server.id]
                val tools = snapshot?.tools?.takeIf { it.isNotEmpty() }
                    ?: decodeTools(server.discoveredToolsJson)
                val overrides = decodePermissions(server.toolPermissionsJson)
                val serverSlug = sanitizeSlug(server.name).ifBlank { sanitizeSlug(server.id) }

                tools.forEach { tool ->
                    val toolSlug = sanitizeSlug(tool.name).ifBlank { "tool" }
                    val baseName = "mcp_${serverSlug}_$toolSlug".take(56)
                    var candidate = baseName
                    var suffix = 2
                    while (candidate in usedNames) {
                        candidate = "${baseName.take(50)}_$suffix"
                        suffix++
                    }
                    usedNames.add(candidate)

                    val reg = RegisteredMcpTool(
                        serverId = server.id,
                        serverName = server.name,
                        remoteTool = tool,
                        agentToolName = candidate,
                        permissionOverride = overrides[tool.name] ?: McpToolPermissionOverride.DEFAULT
                    )
                    resolved.add(reg)
                }
            }

        registeredByAgentName.clear()
        resolved.forEach { registeredByAgentName[it.agentToolName] = it }
        return resolved
    }

    fun getRegisteredTools(): List<RegisteredMcpTool> = registeredByAgentName.values.toList()

    fun findByAgentName(agentToolName: String): RegisteredMcpTool? = registeredByAgentName[agentToolName]

    fun encodeTools(tools: List<McpToolDescriptor>): String = json.encodeToString(tools)

    fun decodeTools(raw: String): List<McpToolDescriptor> {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<McpToolDescriptor>>(raw) }.getOrDefault(emptyList())
    }

    fun decodePermissions(raw: String): Map<String, McpToolPermissionOverride> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val map = json.decodeFromString<Map<String, String>>(raw)
            map.mapValues { (_, v) ->
                runCatching { McpToolPermissionOverride.valueOf(v) }
                    .getOrDefault(McpToolPermissionOverride.DEFAULT)
            }
        }.getOrDefault(emptyMap())
    }

    fun encodePermissions(map: Map<String, McpToolPermissionOverride>): String {
        val filtered = map.filterValues { it != McpToolPermissionOverride.DEFAULT }
            .mapValues { (_, v) -> v.name }
        return if (filtered.isEmpty()) "" else json.encodeToString(filtered)
    }

    private fun sanitizeSlug(raw: String): String {
        return raw.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
    }
}
