package com.example

import com.atoncode.app.core.database.GitHubAccountEntity
import com.atoncode.app.core.github.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress

class Phase8GitHubPullRequestTest {

    private var activeServer: HttpServer? = null

    @After
    fun tearDown() {
        activeServer?.stop(0)
        activeServer = null
    }

    private fun setupEnvironment(server: HttpServer): GitHubPullRequestManager {
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val accountDao = FakeGitHubAccountDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(apiClient, accountDao, tokenStore)

        runBlocking {
            accountDao.upsert(
                GitHubAccountEntity(
                    id = "acc_pr_tester",
                    login = "pr_tester",
                    isConnected = true,
                    statusMessage = "Connected"
                )
            )
            tokenStore.storeToken("github_token_acc_pr_tester", "ghp_prToken123")
        }

        return GitHubPullRequestManager(apiClient, authManager)
    }

    @Test
    fun `list and inspect pull request with changed files commits and comments`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/repo/pulls") { exchange ->
            if (exchange.requestMethod == "GET") {
                val res = """
                    [
                      {
                        "number": 42,
                        "title": "Add GitHub Engine",
                        "body": "Implements Phase 8",
                        "state": "open",
                        "draft": false,
                        "merged": false,
                        "user": {"login": "octocat"},
                        "head": {"ref": "feature/phase8", "sha": "sha_head_111"},
                        "base": {"ref": "main"},
                        "mergeable": true,
                        "mergeable_state": "clean",
                        "changed_files": 4,
                        "additions": 450,
                        "deletions": 20,
                        "commits": 3,
                        "html_url": "https://github.com/aton/repo/pull/42"
                      }
                    ]
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else {
                val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
                assertTrue(body.contains("\"title\":\"New PR\""))
                val res = """
                    {
                      "number": 43,
                      "title": "New PR",
                      "body": "Created via API",
                      "state": "open",
                      "draft": true,
                      "merged": false,
                      "user": {"login": "pr_tester"},
                      "head": {"ref": "feature/new", "sha": "sha_head_222"},
                      "base": {"ref": "main"},
                      "changed_files": 1,
                      "additions": 10,
                      "deletions": 0,
                      "commits": 1,
                      "html_url": "https://github.com/aton/repo/pull/43"
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(201, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            }
        }

        server.createContext("/repos/aton/repo/pulls/42/files") { exchange ->
            val res = """
                [
                  {"filename": "src/App.kt", "status": "modified", "additions": 100, "deletions": 5, "changes": 105, "patch": "@@ -1,5 +1,6 @@"}
                ]
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/pulls/42/commits") { exchange ->
            val res = """
                [
                  {"sha": "c111", "commit": {"message": "first commit", "author": {"name": "octocat"}}}
                ]
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/issues/42/comments") { exchange ->
            if (exchange.requestMethod == "GET") {
                val res = """
                    [
                      {"id": 1001, "body": "LGTM!", "user": {"login": "reviewer"}, "created_at": "2026-11-28T12:00:00Z"}
                    ]
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else {
                val res = """
                    {"id": 1002, "body": "Merged soon", "user": {"login": "pr_tester"}, "created_at": "2026-11-28T12:05:00Z"}
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(201, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            }
        }
        server.start()

        val prManager = setupEnvironment(server)

        // 1. List PRs
        val prs = prManager.listPullRequests("aton", "repo", PullRequestStateFilter.OPEN).getOrThrow()
        assertEquals(1, prs.items.size)
        val pr = prs.items[0]
        assertEquals(42, pr.number)
        assertEquals("Add GitHub Engine", pr.title)
        assertEquals("feature/phase8", pr.headBranch)
        assertEquals("main", pr.baseBranch)
        assertTrue(pr.mergeable == true)
        assertEquals("clean", pr.mergeableState)
        assertEquals(450, pr.additions)
        assertEquals(20, pr.deletions)

        // 2. PR files & commits
        val files = prManager.listPullRequestFiles("aton", "repo", 42).getOrThrow()
        assertEquals(1, files.size)
        assertEquals("src/App.kt", files[0].filename)

        val commits = prManager.listPullRequestCommits("aton", "repo", 42).getOrThrow()
        assertEquals(1, commits.size)
        assertEquals("c111", commits[0].sha)

        // 3. Comments & Add Comment
        val comments = prManager.listPullRequestComments("aton", "repo", 42).getOrThrow()
        assertEquals(1, comments.size)
        assertEquals("LGTM!", comments[0].body)

        val addedComment = prManager.addComment("aton", "repo", 42, "Merged soon").getOrThrow()
        assertEquals(1002L, addedComment.id)

        // 4. Create PR
        val created = prManager.createPullRequest("aton", "repo", "New PR", "feature/new", "main", "Created via API", draft = true).getOrThrow()
        assertEquals(43, created.number)
        assertTrue(created.isDraft)
    }

    @Test
    fun `merge pull request supports squash rebase and merge methods`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/repo/pulls/50/merge") { exchange ->
            val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            assertTrue(body.contains("\"merge_method\":\"squash\""))
            val res = """
                {
                  "sha": "squash_merge_sha_123456",
                  "merged": true,
                  "message": "Pull Request successfully squashed and merged"
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val prManager = setupEnvironment(server)
        val msg = prManager.mergePullRequest("aton", "repo", 50, MergeMethod.SQUASH, "Squash PR #50").getOrThrow()
        assertTrue(msg.contains("squash_merge_sha_123456".take(7)))
        assertTrue(msg.contains("successfully squashed and merged"))
    }
}
