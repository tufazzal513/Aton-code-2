package com.atoncode.app.core.mcp

import com.atoncode.app.core.database.McpServerDao
import com.atoncode.app.core.database.McpServerEntity
import com.atoncode.app.core.network.RemoteEndpointValidator
import com.atoncode.app.core.security.SecureKeyStore
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Persists MCP server configurations in Room while isolating auth tokens/headers in Android Keystore.
 * Automatically scrubs legacy plaintext `authHeader` columns from Room into [SecureKeyStore].
 */
class McpServerRepository(
    private val mcpServerDao: McpServerDao,
    private val keyStore: SecureKeyStore
) {
    companion object {
        fun keyIdForServer(serverId: String): String = "mcp_auth_$serverId"

        fun maskAuthHeader(rawAuth: String): String {
            val lines = rawAuth.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return ""
            return lines.joinToString(", ") { line ->
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val hName = line.substring(0, colon).trim()
                    val hVal = line.substring(colon + 1).trim()
                    "$hName: ${maskToken(hVal)}"
                } else {
                    maskToken(line)
                }
            }
        }

        private fun maskToken(token: String): String {
            if (token.length <= 8) return "••••••••"
            return "${token.take(4)}••••${token.takeLast(4)}"
        }
    }

    val servers: Flow<List<McpServerEntity>> = mcpServerDao.observeAll()

    suspend fun getAll(): List<McpServerEntity> {
        val list = mcpServerDao.getAll()
        return list.map { scrubLegacyPlaintextIfPresent(it) }
    }

    suspend fun getById(id: String): McpServerEntity? {
        val existing = mcpServerDao.getById(id) ?: return null
        return scrubLegacyPlaintextIfPresent(existing)
    }

    suspend fun saveServer(
        id: String?,
        name: String,
        endpoint: String,
        transport: McpTransportType,
        newAuthHeader: String?,
        clearAuthHeader: Boolean = false,
        isEnabled: Boolean = true,
        allowLocalNetwork: Boolean = false
    ): Result<McpServerEntity> = runCatching {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "MCP server name cannot be blank." }
        val cleanEndpoint = endpoint.trim()
        require(cleanEndpoint.isNotEmpty()) { "MCP endpoint/command cannot be blank." }

        if (transport != McpTransportType.STDIO) {
            val validation = RemoteEndpointValidator.validateHttpEndpoint(
                rawUrl = cleanEndpoint,
                allowLocalNetwork = allowLocalNetwork,
                requireHttpsForPublic = true,
                resolveDns = false
            )
            require(validation.isValid) { validation.errorMessage ?: "Invalid MCP endpoint URL." }
        }

        val targetId = id?.takeIf { it.isNotBlank() } ?: "mcp_${UUID.randomUUID().toString().take(8)}"
        val existing = mcpServerDao.getById(targetId)
        val keyId = keyIdForServer(targetId)
        var preview = existing?.authHeaderPreview.orEmpty()
        val trimmedNewAuth = newAuthHeader?.trim().orEmpty()

        if (clearAuthHeader) {
            keyStore.deleteSecret(keyId)
            preview = ""
        } else if (trimmedNewAuth.isNotEmpty()) {
            check(keyStore.storeSecret(keyId, trimmedNewAuth)) {
                "Unable to encrypt MCP auth token in Android Keystore."
            }
            preview = maskAuthHeader(trimmedNewAuth)
        }

        val entity = (existing ?: McpServerEntity(id = targetId, name = cleanName, endpoint = cleanEndpoint)).copy(
            name = cleanName,
            endpoint = cleanEndpoint,
            transport = transport.name,
            authHeader = "", // Never persist plaintext auth header in Room
            authHeaderPreview = preview,
            isEnabled = isEnabled,
            allowLocalNetwork = allowLocalNetwork,
            lastError = null
        )
        mcpServerDao.upsert(entity)
        entity
    }

    suspend fun upsertRaw(entity: McpServerEntity) {
        mcpServerDao.upsert(entity.copy(authHeader = ""))
    }

    suspend fun deleteServer(id: String) {
        keyStore.deleteSecret(keyIdForServer(id))
        mcpServerDao.deleteById(id)
    }

    fun retrieveAuthHeader(serverId: String): String =
        keyStore.retrieveSecret(keyIdForServer(serverId))

    private suspend fun scrubLegacyPlaintextIfPresent(entity: McpServerEntity): McpServerEntity {
        val legacy = entity.authHeader.trim()
        if (legacy.isEmpty()) return entity
        val keyId = keyIdForServer(entity.id)
        if (keyStore.retrieveSecret(keyId).isBlank()) {
            keyStore.storeSecret(keyId, legacy)
        }
        val scrubbed = entity.copy(
            authHeader = "",
            authHeaderPreview = entity.authHeaderPreview.ifBlank { maskAuthHeader(legacy) }
        )
        mcpServerDao.upsert(scrubbed)
        return scrubbed
    }
}
