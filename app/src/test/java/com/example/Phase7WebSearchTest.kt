package com.example

import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentPermissionManager
import com.atoncode.app.core.agent.PermissionCheckOutcome
import com.atoncode.app.core.agent.WebSearchAgentTool
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.search.WebSearchClient
import com.atoncode.app.core.search.WebSearchConfig
import com.atoncode.app.core.search.WebSearchProviderRegistry
import com.atoncode.app.core.search.WebSearchProviderType
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

class Phase7WebSearchTest {

    private var activeServer: HttpServer? = null

    @After
    fun tearDown() {
        activeServer?.stop(0)
        activeServer = null
    }

    @Test
    fun `web search client executes real http requests against tavily brave and searxng formats`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/tavily") { exchange ->
            val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            assertTrue(body.contains("\"api_key\":\"tvly-secret\""))
            assertTrue(body.contains("kotlin coroutines"))
            val res = """
                {
                  "results": [
                    {"title":"Kotlin Coroutines Guide","url":"https://kotlinlang.org/docs/coroutines-guide.html","content":"Official guide","score":0.98}
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/brave") { exchange ->
            assertEquals("brave-secret", exchange.requestHeaders.getFirst("X-Subscription-Token"))
            assertTrue(exchange.requestURI.rawQuery.orEmpty().contains("q=compose"))
            val res = """
                {
                  "web": {
                    "results": [
                      {"title":"Jetpack Compose","url":"https://developer.android.com/compose","description":"Modern UI toolkit","age":"2 days ago"}
                    ]
                  }
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/searx") { exchange ->
            assertTrue(exchange.requestURI.rawQuery.orEmpty().contains("format=json"))
            val res = """
                {
                  "results": [
                    {"title":"SearXNG Docs","url":"https://docs.searxng.org","content":"Meta search"}
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/unauth") { exchange ->
            val msg = """{"error":"bad key"}""".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(401, msg.size.toLong())
            exchange.responseBody.use { it.write(msg) }
        }

        server.start()
        val base = "http://127.0.0.1:${server.address.port}"
        val client = WebSearchClient()

        val tavilyRes = client.search(
            WebSearchConfig(
                enabled = true,
                providerType = WebSearchProviderType.TAVILY,
                providerLabel = "Tavily",
                apiUrl = "$base/tavily",
                apiKey = "tvly-secret",
                allowLocalNetwork = true
            ),
            query = "kotlin coroutines"
        ).getOrThrow()
        assertEquals(1, tavilyRes.results.size)
        assertEquals("https://kotlinlang.org/docs/coroutines-guide.html", tavilyRes.results.first().url)

        val braveRes = client.search(
            WebSearchConfig(
                enabled = true,
                providerType = WebSearchProviderType.BRAVE,
                providerLabel = "Brave",
                apiUrl = "$base/brave",
                apiKey = "brave-secret",
                allowLocalNetwork = true
            ),
            query = "compose"
        ).getOrThrow()
        assertEquals("Jetpack Compose", braveRes.results.first().title)

        val searxRes = client.search(
            WebSearchConfig(
                enabled = true,
                providerType = WebSearchProviderType.SEARXNG,
                providerLabel = "SearXNG",
                apiUrl = "$base/searx",
                apiKey = "",
                allowLocalNetwork = true
            ),
            query = "searxng"
        ).getOrThrow()
        assertEquals("SearXNG Docs", searxRes.results.first().title)

        val errRes = client.search(
            WebSearchConfig(
                enabled = true,
                providerType = WebSearchProviderType.CUSTOM,
                providerLabel = "Custom",
                apiUrl = "$base/unauth",
                apiKey = "",
                allowLocalNetwork = true
            ),
            query = "test"
        )
        assertTrue(errRes.isFailure)
        assertTrue(errRes.exceptionOrNull()?.message.orEmpty().contains("401"))
    }

    @Test
    fun `web search client blocks ssrf metadata urls and missing keys before network call`() = runBlocking {
        val client = WebSearchClient()

        val disabled = client.search(
            WebSearchConfig(false, WebSearchProviderType.TAVILY, "Tavily", "https://api.tavily.com/search", "k"),
            "android"
        )
        assertTrue(disabled.isFailure)

        val ssrf = client.search(
            WebSearchConfig(true, WebSearchProviderType.CUSTOM, "Custom", "http://169.254.169.254/latest", "", allowLocalNetwork = true),
            "secret"
        )
        assertTrue(ssrf.isFailure)
        assertTrue(ssrf.exceptionOrNull() is SecurityException)

        val missingKey = WebSearchProviderRegistry.buildRequest(
            WebSearchConfig(true, WebSearchProviderType.TAVILY, "Tavily", "https://api.tavily.com/search", ""),
            "query",
            5
        )
        assertTrue(missingKey.isFailure)
    }

    @Test
    fun `web search agent tool wraps untrusted results and obeys network permission rules`() = runBlocking {
        val tool = WebSearchAgentTool { query, max ->
            Result.success(
                com.atoncode.app.core.search.WebSearchResponse(
                    provider = "Tavily",
                    query = query,
                    results = listOf(
                        com.atoncode.app.core.search.WebSearchResultItem(
                            title = "Result",
                            url = "https://example.com",
                            snippet = "Snippet up to $max"
                        )
                    ),
                    latencyMs = 15L
                )
            )
        }
        val execRes = tool.execute(
            args = buildJsonObject { put("query", "android"); put("maxResults", 3) },
            context = AgentExecutionContext(
                sessionId = "s",
                taskId = "t",
                projectId = null,
                projectName = null,
                projectDescription = null,
                projectDisplayPath = null,
                storage = null,
                agentMode = AgentMode.PLAN,
                permissionMode = PermissionMode.ASK_EVERY_TIME
            )
        )
        assertTrue(execRes.isSuccess)
        assertTrue(execRes.outputText.contains("[UNTRUSTED_WEB_SEARCH_RESULTS"))
        assertTrue(execRes.outputText.contains("https://example.com"))

        // Allowed in Plan Mode when NETWORK_REQUESTS ALWAYS_ALLOW rule exists under ALLOW_FILE_EDITING/READ_ONLY
        val rules = mutableListOf(
            PermissionRuleEntity(
                id = "global_network_requests",
                category = PermissionCategory.NETWORK_REQUESTS.name,
                scope = "GLOBAL",
                decision = PermissionDecision.ALWAYS_ALLOW.name
            )
        )
        val perm = AgentPermissionManager(rulesProvider = { rules }, ruleSaver = {})
        val allowedEval = perm.evaluate(
            tool = tool,
            targetPaths = listOf("web_search:android"),
            agentMode = AgentMode.PLAN,
            permissionMode = PermissionMode.ALLOW_FILE_EDITING,
            projectId = null
        )
        assertEquals(PermissionCheckOutcome.ALLOW, allowedEval.outcome)

        // Explicit DENY blocks even in Full Project Access
        rules[0] = rules[0].copy(decision = PermissionDecision.DENY.name)
        val deniedEval = perm.evaluate(
            tool = tool,
            targetPaths = listOf("web_search:android"),
            agentMode = AgentMode.BUILD,
            permissionMode = PermissionMode.FULL_PROJECT_ACCESS,
            projectId = null
        )
        assertEquals(PermissionCheckOutcome.DENY, deniedEval.outcome)
    }
}
