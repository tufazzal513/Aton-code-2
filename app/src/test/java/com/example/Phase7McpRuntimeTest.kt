package com.example

import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.McpAgentTool
import com.atoncode.app.core.agent.PermissionCheckOutcome
import com.atoncode.app.core.database.McpServerEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.mcp.HttpSseMcpTransport
import com.atoncode.app.core.mcp.McpClient
import com.atoncode.app.core.mcp.McpConnectionManager
import com.atoncode.app.core.mcp.McpConnectionState
import com.atoncode.app.core.mcp.McpProtocolHandler
import com.atoncode.app.core.mcp.McpResourceDescriptor
import com.atoncode.app.core.mcp.McpRuntimeSnapshot
import com.atoncode.app.core.mcp.McpServerCapabilities
import com.atoncode.app.core.mcp.McpToolDescriptor
import com.atoncode.app.core.mcp.McpToolPermissionOverride
import com.atoncode.app.core.mcp.McpToolRegistry
import com.atoncode.app.core.mcp.RegisteredMcpTool
import com.atoncode.app.core.mcp.StdioMcpTransport
import com.atoncode.app.core.mcp.StreamableHttpMcpTransport
import com.atoncode.app.core.network.RemoteEndpointValidator
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.OutputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class Phase7McpRuntimeTest {

    private var activeServer: HttpServer? = null
    private val json = Json { ignoreUnknownKeys = true }

    @After
    fun tearDown() {
        activeServer?.stop(0)
        activeServer = null
    }

    @Test
    fun `streamable http transport executes full mcp initialize tools resources and prompts lifecycle`() = runBlocking {
        val observedHeaders = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/mcp") { exchange ->
            val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            observedHeaders.add(auth)
            val reqText = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            val reqObj = json.parseToJsonElement(reqText).jsonObject
            val id = (reqObj["id"] as? JsonPrimitive)?.longOrNull
            val method = reqObj["method"]?.jsonPrimitive?.content.orEmpty()

            if (method == "notifications/initialized") {
                exchange.sendResponseHeaders(202, -1)
                exchange.close()
                return@createContext
            }

            val resultJson = when (method) {
                "initialize" -> """{"protocolVersion":"2025-03-26","capabilities":{"tools":{},"resources":{},"prompts":{}},"serverInfo":{"name":"LocalTestMCP","version":"1.2.0"}}"""
                "tools/list" -> """{"tools":[{"name":"lookup_docs","description":"Lookup SDK docs","inputSchema":{"type":"object","properties":{"topic":{"type":"string"}}},"annotations":{"readOnlyHint":true}},{"name":"deploy_note","description":"Publish deploy note","inputSchema":{"type":"object"}}]}"""
                "resources/list" -> """{"resources":[{"uri":"docs://sdk/overview","name":"SDK Overview","description":"Architecture notes","mimeType":"text/markdown"}]}"""
                "resources/read" -> """{"contents":[{"uri":"docs://sdk/overview","mimeType":"text/markdown","text":"# Overview\nUse HTTPS endpoints."}]}"""
                "prompts/list" -> """{"prompts":[{"name":"review_checklist","description":"Checklist prompt","arguments":[{"name":"component","required":true}]}]}"""
                "prompts/get" -> """{"description":"Checklist prompt","messages":[{"role":"user","content":{"type":"text","text":"Review component Auth"}}]}"""
                "tools/call" -> {
                    val toolName = reqObj["params"]?.jsonObject?.get("name")?.jsonPrimitive?.content.orEmpty()
                    """{"isError":false,"content":[{"type":"text","text":"Result from $toolName"}]}"""
                }
                else -> """{}"""
            }

            val responseBody = """{"jsonrpc":"2.0","id":$id,"result":$resultJson}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.responseHeaders.add("Mcp-Session-Id", "sess-test-1")
            exchange.sendResponseHeaders(200, responseBody.size.toLong())
            exchange.responseBody.use { it.write(responseBody) }
        }
        server.start()

        val url = "http://127.0.0.1:${server.address.port}/mcp"
        val transport = StreamableHttpMcpTransport(
            endpointUrl = url,
            rawAuthHeader = "secret-mcp-token",
            allowLocalNetwork = true
        )
        val client = McpClient(transport)
        val caps = client.connectAndInitialize().getOrThrow()
        val tools = client.discoverTools().getOrThrow()
        val resources = client.discoverResources().getOrThrow()
        val prompts = client.discoverPrompts().getOrThrow()

        assertTrue(client.isConnected())
        assertEquals("LocalTestMCP", caps.serverName)
        assertEquals(2, tools.size)
        assertTrue(tools.first { it.name == "lookup_docs" }.readOnlyHint)
        assertEquals(1, resources.size)
        assertEquals(1, prompts.size)
        assertTrue(observedHeaders.all { it == "Bearer secret-mcp-token" })

        val toolRes = client.callTool("lookup_docs", buildJsonObject { put("topic", "auth") }).getOrThrow()
        assertFalse(toolRes.isError)
        assertTrue(toolRes.contentText.contains("Result from lookup_docs"))

        val resContent = client.readResource("docs://sdk/overview").getOrThrow()
        assertTrue(resContent.textContent.contains("Use HTTPS endpoints."))

        val promptRes = client.getPrompt("review_checklist", mapOf("component" to "Auth")).getOrThrow()
        assertTrue(promptRes.renderedText.contains("Review component Auth"))

        client.close()
    }

    @Test
    fun `legacy http sse transport completes endpoint handshake and correlates async responses`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        activeServer = server

        val sseWriterRef = AtomicReference<OutputStream?>(null)

        server.createContext("/sse") { exchange ->
            exchange.responseHeaders.add("Content-Type", "text/event-stream")
            exchange.responseHeaders.add("Cache-Control", "no-cache")
            exchange.sendResponseHeaders(200, 0)
            val out = exchange.responseBody
            sseWriterRef.set(out)
            val endpointEvent = "event: endpoint\ndata: /messages?sessionId=abc\n\n".toByteArray(Charsets.UTF_8)
            out.write(endpointEvent)
            out.flush()
            // Keep SSE open until server stops
            Thread.sleep(5_000L)
        }

        server.createContext("/messages") { exchange ->
            val reqText = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            val reqObj = json.parseToJsonElement(reqText).jsonObject
            val id = (reqObj["id"] as? JsonPrimitive)?.longOrNull
            val method = reqObj["method"]?.jsonPrimitive?.content.orEmpty()

            exchange.sendResponseHeaders(202, -1)
            exchange.close()

            if (method != "notifications/initialized" && id != null) {
                val payload = when (method) {
                    "initialize" -> """{"jsonrpc":"2.0","id":$id,"result":{"protocolVersion":"2024-11-05","capabilities":{"tools":{}},"serverInfo":{"name":"LegacySseServer","version":"0.9"}}}"""
                    "tools/list" -> """{"jsonrpc":"2.0","id":$id,"result":{"tools":[{"name":"ping","description":"Ping SSE"}]}}"""
                    else -> """{"jsonrpc":"2.0","id":$id,"result":{}}"""
                }
                val frame = "event: message\ndata: $payload\n\n".toByteArray(Charsets.UTF_8)
                sseWriterRef.get()?.let { out ->
                    synchronized(out) {
                        out.write(frame)
                        out.flush()
                    }
                }
            }
        }
        server.start()

        val sseUrl = "http://127.0.0.1:${server.address.port}/sse"
        val transport = HttpSseMcpTransport(sseEndpointUrl = sseUrl, allowLocalNetwork = true)
        assertTrue(transport.connect().isSuccess)

        val protocol = McpProtocolHandler(transport)
        val caps = protocol.initialize().getOrThrow()
        assertEquals("LegacySseServer", caps.serverName)
        val tools = protocol.listTools().getOrThrow()
        assertEquals(listOf("ping"), tools.map { it.name })
        transport.close()
    }

    @Test
    fun `stdio transport is gated disabled by default and remote validator blocks ssrf metadata hosts`() = runBlocking {
        val stdio = StdioMcpTransport(commandLine = "echo test", allowLocalStdio = false)
        val connectRes = stdio.connect()
        assertTrue(connectRes.isFailure)
        assertTrue(connectRes.exceptionOrNull() is UnsupportedOperationException)

        val metadataCheck = RemoteEndpointValidator.validateHttpEndpoint(
            rawUrl = "http://169.254.169.254/latest/meta-data",
            allowLocalNetwork = true
        )
        assertFalse(metadataCheck.isValid)

        val publicHttp = RemoteEndpointValidator.validateHttpEndpoint(
            rawUrl = "http://api.example.com/mcp",
            allowLocalNetwork = false,
            requireHttpsForPublic = true
        )
        assertFalse(publicHttp.isValid)

        val embeddedCreds = RemoteEndpointValidator.validateHttpEndpoint(
            rawUrl = "https://user:pass@mcp.example.com/sse",
            allowLocalNetwork = false
        )
        assertFalse(embeddedCreds.isValid)

        val localBlockedByDefault = RemoteEndpointValidator.validateHttpEndpoint(
            rawUrl = "http://127.0.0.1:8080/mcp",
            allowLocalNetwork = false
        )
        assertFalse(localBlockedByDefault.isValid)

        val localAllowedWhenOptedIn = RemoteEndpointValidator.validateHttpEndpoint(
            rawUrl = "http://127.0.0.1:8080/mcp",
            allowLocalNetwork = true
        )
        assertTrue(localAllowedWhenOptedIn.isValid)
    }

    @Test
    fun `mcp tool registry avoids built-in collisions and enforces plan mode plus per-tool permissions`() = runBlocking {
        val registry = McpToolRegistry()
        val server = McpServerEntity(
            id = "srv_docs",
            name = "Docs",
            endpoint = "https://docs.example.com/mcp",
            isEnabled = true,
            isConnected = true,
            toolPermissionsJson = registry.encodePermissions(
                mapOf(
                    "delete_doc" to McpToolPermissionOverride.DENY,
                    "read_file" to McpToolPermissionOverride.ALWAYS_ALLOW
                )
            )
        )
        val snapshot = McpRuntimeSnapshot(
            serverId = "srv_docs",
            state = McpConnectionState.CONNECTED,
            capabilities = McpServerCapabilities(supportsTools = true),
            tools = listOf(
                McpToolDescriptor(name = "read_file", description = "Read remote doc", readOnlyHint = true),
                McpToolDescriptor(name = "delete_doc", description = "Delete remote doc", readOnlyHint = false),
                McpToolDescriptor(name = "create_ticket", description = "Create ticket", readOnlyHint = false)
            )
        )

        val registered = registry.rebuildIndex(
            servers = listOf(server),
            runtimeSnapshots = mapOf("srv_docs" to snapshot),
            reservedBuiltInNames = setOf("read_file", "mcp_docs_read_file")
        )
        assertEquals(3, registered.size)
        val readReg = registered.first { it.remoteTool.name == "read_file" }
        assertTrue(readReg.agentToolName != "read_file")
        assertTrue(readReg.agentToolName != "mcp_docs_read_file")

        val permManager = AgentPermissionManager(
            rulesProvider = { emptyList<PermissionRuleEntity>() },
            ruleSaver = {}
        )

        val mcpReadTool = McpAgentTool(readReg) { _, _, _ -> error("unused") }
        val mcpActionTool = McpAgentTool(registered.first { it.remoteTool.name == "create_ticket" }) { _, _, _ -> error("unused") }
        val mcpDeniedTool = McpAgentTool(registered.first { it.remoteTool.name == "delete_doc" }) { _, _, _ -> error("unused") }

        // Plan Mode blocks mutating MCP_ACTION even under FULL_PROJECT_ACCESS
        val planActionEval = permManager.evaluate(
            tool = mcpActionTool,
            targetPaths = listOf("mcp://Docs/create_ticket"),
            agentMode = AgentMode.PLAN,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "proj_1"
        )
        assertEquals(PermissionCheckOutcome.DENY, planActionEval.outcome)

        // Read-only MCP tool with ALWAYS_ALLOW override is allowed in Plan Mode
        val planReadEval = permManager.evaluate(
            tool = mcpReadTool,
            targetPaths = listOf("mcp://Docs/read_file"),
            agentMode = AgentMode.PLAN,
            permissionMode = PermissionMode.ALLOW_FILE_EDITING,
            projectId = "proj_1"
        )
        assertEquals(PermissionCheckOutcome.ALLOW, planReadEval.outcome)

        // Per-tool DENY blocks even in Build + Full Project Access
        val deniedEval = permManager.evaluate(
            tool = mcpDeniedTool,
            targetPaths = listOf("mcp://Docs/delete_doc"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = "proj_1"
        )
        assertEquals(PermissionCheckOutcome.DENY, deniedEval.outcome)
    }

    private class InMemoryMcpServerDao : com.atoncode.app.core.database.McpServerDao {
        private val map = java.util.concurrent.ConcurrentHashMap<String, McpServerEntity>()
        private val flow = kotlinx.coroutines.flow.MutableStateFlow<List<McpServerEntity>>(emptyList())
        private fun refresh() { flow.value = map.values.sortedBy { it.name } }
        override fun observeAll(): kotlinx.coroutines.flow.Flow<List<McpServerEntity>> = flow
        override suspend fun getAll(): List<McpServerEntity> = map.values.sortedBy { it.name }
        override suspend fun getById(id: String): McpServerEntity? = map[id]
        override suspend fun upsert(server: McpServerEntity) { map[server.id] = server; refresh() }
        override suspend fun deleteById(id: String) { map.remove(id); refresh() }
    }

    private class InMemoryMcpKeyStore : com.atoncode.app.core.security.SecureKeyStore(null) {
        private val secrets = java.util.concurrent.ConcurrentHashMap<String, String>()
        override fun storeSecret(keyId: String, rawSecret: String, tier: AuthenticationTier): Boolean {
            secrets[keyId] = rawSecret
            return true
        }
        override fun retrieveSecret(keyId: String, tier: AuthenticationTier): String = secrets[keyId].orEmpty()
        override fun deleteSecret(keyId: String) { secrets.remove(keyId) }
    }

    @Test
    fun `mcp test sends initialize then tools list with saved multi-line headers and reports count or exact error without leaking headers`() = runBlocking {
        val methodsObserved = CopyOnWriteArrayList<String>()
        val authHeadersObserved = CopyOnWriteArrayList<String>()
        val customHeadersObserved = CopyOnWriteArrayList<String>()
        var failToolsList = false

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server
        server.createContext("/mcp") { exchange ->
            authHeadersObserved.add(exchange.requestHeaders.getFirst("Authorization").orEmpty())
            customHeadersObserved.add(exchange.requestHeaders.getFirst("X-Tenant-Key").orEmpty())

            val reqText = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            val reqObj = json.parseToJsonElement(reqText).jsonObject
            val id = (reqObj["id"] as? JsonPrimitive)?.longOrNull
            val method = reqObj["method"]?.jsonPrimitive?.content.orEmpty()
            methodsObserved.add(method)

            if (method == "notifications/initialized") {
                exchange.sendResponseHeaders(202, -1)
                exchange.close()
                return@createContext
            }

            if (method == "tools/list" && failToolsList) {
                val errBody = """{"jsonrpc":"2.0","id":$id,"error":{"code":-32001,"message":"Unauthorized workspace token"}}""".toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, errBody.size.toLong())
                exchange.responseBody.use { it.write(errBody) }
                return@createContext
            }

            val resultJson = when (method) {
                // Intentionally omit `tools` from capabilities to ensure tools/list is still executed
                "initialize" -> """{"protocolVersion":"2025-03-26","capabilities":{},"serverInfo":{"name":"HeaderTestMCP","version":"1.0"}}"""
                "tools/list" -> """{"tools":[{"name":"search_docs","description":"Search docs"},{"name":"get_doc","description":"Fetch doc"}]}"""
                else -> """{}"""
            }
            val body = """{"jsonrpc":"2.0","id":$id,"result":$resultJson}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()

        val dao = InMemoryMcpServerDao()
        val keyStore = InMemoryMcpKeyStore()
        val repo = com.atoncode.app.core.mcp.McpServerRepository(dao, keyStore)
        val manager = com.atoncode.app.core.mcp.McpServerManager(repo)

        val secretAuth = "Bearer super-secret-mcp-9999"
        val secretTenant = "tenant-secret-4242"
        val saved = manager.saveServer(
            id = null,
            name = "context7",
            endpoint = "http://127.0.0.1:${server.address.port}/mcp",
            transport = com.atoncode.app.core.mcp.McpTransportType.STREAMABLE_HTTP,
            newAuthHeader = "Authorization: $secretAuth\nX-Tenant-Key: $secretTenant",
            isEnabled = true,
            allowLocalNetwork = true
        ).getOrThrow()

        // Ensure masked preview never leaks raw header values
        assertFalse(saved.authHeaderPreview.contains(secretAuth))
        assertFalse(saved.authHeaderPreview.contains(secretTenant))

        // 1. Success path: initialize -> notifications/initialized -> tools/list
        val snap = manager.connectAndDiscover(saved.id).getOrThrow()
        assertEquals(McpConnectionState.CONNECTED, snap.state)
        assertEquals(2, snap.tools.size)
        assertEquals(listOf("initialize", "notifications/initialized", "tools/list"), methodsObserved.take(3))
        assertTrue(authHeadersObserved.all { it == secretAuth })
        assertTrue(customHeadersObserved.all { it == secretTenant })

        // 2. Failure path on tools/list sets ERROR state with exact error message
        manager.disconnect(saved.id)
        failToolsList = true
        val errRes = manager.connectAndDiscover(saved.id)
        assertTrue(errRes.isFailure)
        val failedSnap = manager.runtimeSnapshots.value[saved.id]
        assertEquals(McpConnectionState.ERROR, failedSnap?.state)
        assertTrue(failedSnap?.lastError?.contains("Unauthorized workspace token") == true)
    }
}
