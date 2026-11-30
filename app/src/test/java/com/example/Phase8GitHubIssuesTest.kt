package com.example

import com.atoncode.app.core.database.GitHubAccountEntity
import com.atoncode.app.core.github.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress

class Phase8GitHubIssuesTest {

    private var activeServer: HttpServer? = null

    @After
    fun tearDown() {
        activeServer?.stop(0)
        activeServer = null
    }

    private fun setupEnvironment(server: HttpServer): GitHubIssuesManager {
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val accountDao = FakeGitHubAccountDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(apiClient, accountDao, tokenStore)

        runBlocking {
            accountDao.upsert(
                GitHubAccountEntity(
                    id = "acc_issues_tester",
                    login = "issues_tester",
                    isConnected = true,
                    statusMessage = "Connected"
                )
            )
            tokenStore.storeToken("github_token_acc_issues_tester", "ghp_issueToken123")
        }

        return GitHubIssuesManager(apiClient, authManager)
    }

    @Test
    fun `listIssues excludes pull requests and supports filtering`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/repo/issues") { exchange ->
            if (exchange.requestMethod == "GET") {
                val query = exchange.requestURI.rawQuery.orEmpty()
                assertTrue(query.contains("state=open"))
                val res = """
                    [
                      {
                        "number": 10,
                        "title": "Bug in editor cursor",
                        "body": "Cursor jumps randomly",
                        "state": "open",
                        "user": {"login": "reporter"},
                        "labels": [{"name": "bug"}, {"name": "ui"}],
                        "assignees": [{"login": "issues_tester"}],
                        "comments": 2,
                        "html_url": "https://github.com/aton/repo/issues/10"
                      },
                      {
                        "number": 11,
                        "title": "A pull request masquerading as issue",
                        "body": "PR in issues endpoint",
                        "state": "open",
                        "user": {"login": "pr_dev"},
                        "pull_request": {"url": "https://api.github.com/repos/aton/repo/pulls/11"}
                      }
                    ]
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else {
                val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
                assertTrue(body.contains("\"title\":\"Crash on launch\""))
                val res = """
                    {
                      "number": 12,
                      "title": "Crash on launch",
                      "body": "Stack trace attached",
                      "state": "open",
                      "user": {"login": "issues_tester"},
                      "labels": [{"name": "critical"}],
                      "assignees": [],
                      "comments": 0,
                      "html_url": "https://github.com/aton/repo/issues/12"
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(201, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            }
        }
        server.start()

        val issuesManager = setupEnvironment(server)
        val page = issuesManager.listIssues("aton", "repo", IssueStateFilter.OPEN).getOrThrow()

        // PR entry #11 must be filtered out!
        assertEquals(1, page.items.size)
        val issue = page.items[0]
        assertEquals(10, issue.number)
        assertEquals("Bug in editor cursor", issue.title)
        assertEquals(listOf("bug", "ui"), issue.labels)
        assertEquals(listOf("issues_tester"), issue.assignees)
        assertFalse(issue.isPullRequest)

        // Create issue
        val created = issuesManager.createIssue("aton", "repo", "Crash on launch", "Stack trace attached", listOf("critical")).getOrThrow()
        assertEquals(12, created.number)
        assertEquals(listOf("critical"), created.labels)
    }

    @Test
    fun `issue search comments update and closing lifecycle executes cleanly`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/search/issues") { exchange ->
            assertTrue(exchange.requestURI.rawQuery.orEmpty().contains("is%3Aissue"))
            val res = """
                {
                  "items": [
                    {
                      "number": 20,
                      "title": "Memory leak in terminal session",
                      "body": "Details here",
                      "state": "open",
                      "user": {"login": "analyst"},
                      "labels": [{"name": "perf"}]
                    }
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/issues/20") { exchange ->
            if (exchange.requestMethod == "GET") {
                val res = """
                    {
                      "number": 20,
                      "title": "Memory leak in terminal session",
                      "body": "Details here",
                      "state": "open",
                      "user": {"login": "analyst"},
                      "labels": [{"name": "perf"}],
                      "comments": 1
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else {
                val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
                assertTrue(body.contains("\"state\":\"closed\""))
                val res = """
                    {
                      "number": 20,
                      "title": "Memory leak in terminal session",
                      "body": "Fixed in PR #42",
                      "state": "closed",
                      "user": {"login": "analyst"},
                      "labels": [{"name": "perf"}]
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            }
        }

        server.createContext("/repos/aton/repo/issues/20/comments") { exchange ->
            val res = """
                {"id": 888, "body": "Root cause identified.", "user": {"login": "issues_tester"}}
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(201, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val issuesManager = setupEnvironment(server)

        // Search
        val searchHits = issuesManager.searchIssues("aton", "repo", "terminal memory leak").getOrThrow()
        assertEquals(1, searchHits.items.size)
        assertEquals(20, searchHits.items[0].number)

        // Comment
        val comment = issuesManager.addComment("aton", "repo", 20, "Root cause identified.").getOrThrow()
        assertEquals(888L, comment.id)
        assertEquals("Root cause identified.", comment.body)

        // Close issue
        val closed = issuesManager.updateIssue("aton", "repo", 20, state = "closed").getOrThrow()
        assertEquals("closed", closed.state)
    }
}
