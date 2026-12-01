package com.atoncode.app.core.mcp

import com.atoncode.app.core.database.McpServerEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * Coordinates MCP server lifecycle: persistence, connection, capability/tool/resource/prompt
 * discovery, permission overrides, and tool execution.
 */
class McpServerManager(
    private val repository: McpServerRepository,
    private val connectionManager: McpConnectionManager = McpConnectionManager(),
    val toolRegistry: McpToolRegistry = McpToolRegistry(),
    val resourceManager: McpResourceManager = McpResourceManager(),
    val promptManager: McpPromptManager = McpPromptManager(),
    private val reservedBuiltInToolNames: () -> Set<String> = { emptySet() }
) {
    private val json = Json { ignoreUnknownKeys = true }

    val servers: Flow<List<McpServerEntity>> = repository.servers

    private val _runtimeSnapshots = MutableStateFlow<Map<String, McpRuntimeSnapshot>>(emptyMap())
    val runtimeSnapshots: StateFlow<Map<String, McpRuntimeSnapshot>> = _runtimeSnapshots.asStateFlow()

    suspend fun saveServer(
        id: String?,
        name: String,
        endpoint: String,
        transport: McpTransportType,
        newAuthHeader: String?,
        clearAuthHeader: Boolean = false,
        isEnabled: Boolean = true,
        allowLocalNetwork: Boolean = false
    ): Result<McpServerEntity> {
        val result = repository.saveServer(
            id = id,
            name = name,
            endpoint = endpoint,
            transport = transport,
            newAuthHeader = newAuthHeader,
            clearAuthHeader = clearAuthHeader,
            isEnabled = isEnabled,
            allowLocalNetwork = allowLocalNetwork
        )
        result.onSuccess { saved ->
            if (!saved.isEnabled) {
                disconnect(saved.id)
            }
            refreshToolIndex()
        }
        return result
    }

    suspend fun deleteServer(serverId: String) {
        connectionManager.disconnect(serverId)
        _runtimeSnapshots.update { it - serverId }
        repository.deleteServer(serverId)
        refreshToolIndex()
    }

    suspend fun connectAndDiscover(serverId: String): Result<McpRuntimeSnapshot> {
        val server = repository.getById(serverId)
            ?: return Result.failure(IllegalArgumentException("MCP server '$serverId' not found."))
        if (!server.isEnabled) {
            return Result.failure(IllegalStateException("Enable '${server.name}' before connecting."))
        }

        _runtimeSnapshots.update { map ->
            map + (serverId to McpRuntimeSnapshot(serverId, state = McpConnectionState.CONNECTING))
        }

        val authHeader = repository.retrieveAuthHeader(serverId)
        val client = connectionManager.connect(server, authHeader).getOrElse { err ->
            val msg = err.message ?: "MCP connection failed."
            val failedEntity = server.copy(
                isConnected = false,
                lastError = msg
            )
            repository.upsertRaw(failedEntity)
            val snap = McpRuntimeSnapshot(serverId, state = McpConnectionState.ERROR, lastError = msg)
            _runtimeSnapshots.update { it + (serverId to snap) }
            refreshToolIndex()
            return Result.failure(err)
        }

        val caps = client.capabilities
        val tools = client.discoverTools().getOrElse { err ->
            connectionManager.disconnect(serverId)
            val msg = err.message ?: "MCP tools/list failed."
            repository.upsertRaw(
                server.copy(
                    isConnected = false,
                    lastError = msg
                )
            )
            val snap = McpRuntimeSnapshot(serverId, state = McpConnectionState.ERROR, lastError = msg)
            _runtimeSnapshots.update { it + (serverId to snap) }
            refreshToolIndex()
            return Result.failure(err)
        }
        val resources = if (caps.supportsResources) client.discoverResources().getOrDefault(emptyList()) else emptyList()
        val prompts = if (caps.supportsPrompts) client.discoverPrompts().getOrDefault(emptyList()) else emptyList()
        val now = System.currentTimeMillis()

        val updated = server.copy(
            isConnected = true,
            discoveredToolsCount = tools.size,
            protocolVersion = caps.protocolVersion,
            serverNameRemote = caps.serverName,
            serverVersion = caps.serverVersion,
            capabilitiesJson = json.encodeToString(caps),
            discoveredToolsJson = toolRegistry.encodeTools(tools),
            discoveredResourcesJson = resourceManager.encodeResources(resources),
            discoveredPromptsJson = promptManager.encodePrompts(prompts),
            lastError = null,
            lastConnectedAt = now
        )
        repository.upsertRaw(updated)

        val snap = McpRuntimeSnapshot(
            serverId = serverId,
            state = McpConnectionState.CONNECTED,
            capabilities = caps,
            tools = tools,
            resources = resources,
            prompts = prompts,
            lastError = null,
            connectedAt = now
        )
        _runtimeSnapshots.update { it + (serverId to snap) }
        refreshToolIndex()
        return Result.success(snap)
    }

    suspend fun disconnect(serverId: String) {
        connectionManager.disconnect(serverId)
        val existing = repository.getById(serverId)
        if (existing != null && existing.isConnected) {
            repository.upsertRaw(existing.copy(isConnected = false))
        }
        _runtimeSnapshots.update { map ->
            val prev = map[serverId]
            if (prev == null) map
            else map + (serverId to prev.copy(state = McpConnectionState.DISCONNECTED))
        }
        refreshToolIndex()
    }

    suspend fun setToolPermissionOverride(
        serverId: String,
        remoteToolName: String,
        override: McpToolPermissionOverride
    ) {
        val server = repository.getById(serverId) ?: return
        val current = toolRegistry.decodePermissions(server.toolPermissionsJson).toMutableMap()
        if (override == McpToolPermissionOverride.DEFAULT) {
            current.remove(remoteToolName)
        } else {
            current[remoteToolName] = override
        }
        repository.upsertRaw(server.copy(toolPermissionsJson = toolRegistry.encodePermissions(current)))
        refreshToolIndex()
    }

    suspend fun invokeTool(
        serverId: String,
        remoteToolName: String,
        arguments: JsonObject
    ): Result<McpToolInvocationResult> {
        val server = repository.getById(serverId)
            ?: return Result.failure(IllegalArgumentException("MCP server '$serverId' not found."))
        if (!server.isEnabled) {
            return Result.failure(IllegalStateException("MCP server '${server.name}' is disabled."))
        }

        val overrides = toolRegistry.decodePermissions(server.toolPermissionsJson)
        if (overrides[remoteToolName] == McpToolPermissionOverride.DENY) {
            return Result.failure(SecurityException("MCP tool '$remoteToolName' on '${server.name}' is explicitly denied."))
        }

        val client = connectionManager.getConnectedClient(serverId)
            ?: run {
                connectAndDiscover(serverId).getOrElse { return Result.failure(it) }
                connectionManager.getConnectedClient(serverId)
                    ?: return Result.failure(IllegalStateException("MCP server '${server.name}' failed to stay connected."))
            }

        return client.callTool(remoteToolName, arguments)
    }

    suspend fun readResource(serverId: String, uri: String): Result<McpResourceContent> {
        val client = ensureConnectedClient(serverId).getOrElse { return Result.failure(it) }
        return resourceManager.readResource(client, uri)
    }

    suspend fun getPrompt(
        serverId: String,
        promptName: String,
        arguments: Map<String, String> = emptyMap()
    ): Result<McpPromptResult> {
        val client = ensureConnectedClient(serverId).getOrElse { return Result.failure(it) }
        return promptManager.getPrompt(client, promptName, arguments)
    }

    suspend fun refreshToolIndex(): List<RegisteredMcpTool> {
        val all = repository.getAll()
        return toolRegistry.rebuildIndex(
            servers = all,
            runtimeSnapshots = _runtimeSnapshots.value,
            reservedBuiltInNames = reservedBuiltInToolNames()
        )
    }

    private suspend fun ensureConnectedClient(serverId: String): Result<McpClient> {
        connectionManager.getConnectedClient(serverId)?.let { return Result.success(it) }
        connectAndDiscover(serverId).getOrElse { return Result.failure(it) }
        val connected = connectionManager.getConnectedClient(serverId)
            ?: return Result.failure(IllegalStateException("Unable to reach connected MCP client."))
        return Result.success(connected)
    }
}
