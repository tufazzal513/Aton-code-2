package com.atoncode.app.core.mcp

import com.atoncode.app.core.database.McpServerEntity
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe registry of live [McpClient] transport sessions keyed by server ID.
 */
class McpConnectionManager(
    private val transportFactory: (McpServerEntity, String) -> McpTransport = { server, rawAuth ->
        when (McpTransportType.fromStored(server.transport)) {
            McpTransportType.STREAMABLE_HTTP -> StreamableHttpMcpTransport(
                endpointUrl = server.endpoint,
                rawAuthHeader = rawAuth,
                allowLocalNetwork = server.allowLocalNetwork
            )
            McpTransportType.HTTP_SSE -> HttpSseMcpTransport(
                sseEndpointUrl = server.endpoint,
                rawAuthHeader = rawAuth,
                allowLocalNetwork = server.allowLocalNetwork
            )
            McpTransportType.STDIO -> StdioMcpTransport(
                commandLine = server.endpoint,
                allowLocalStdio = server.allowLocalNetwork
            )
        }
    }
) {
    private val activeClients = ConcurrentHashMap<String, McpClient>()

    suspend fun connect(server: McpServerEntity, rawAuthHeader: String): Result<McpClient> {
        disconnect(server.id)
        val client = McpClient(transportFactory(server, rawAuthHeader))
        val initRes = client.connectAndInitialize()
        return initRes.fold(
            onSuccess = {
                activeClients[server.id] = client
                Result.success(client)
            },
            onFailure = { err ->
                client.close()
                Result.failure(err)
            }
        )
    }

    fun getConnectedClient(serverId: String): McpClient? =
        activeClients[serverId]?.takeIf { it.isConnected() }

    fun disconnect(serverId: String) {
        activeClients.remove(serverId)?.close()
    }

    fun closeAll() {
        activeClients.keys.toList().forEach { disconnect(it) }
    }
}
