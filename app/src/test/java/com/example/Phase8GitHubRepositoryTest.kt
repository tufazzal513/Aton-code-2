package com.example

import com.atoncode.app.core.database.GitHubAccountEntity
import com.atoncode.app.core.github.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress

class Phase8GitHubRepositoryTest {

    private var activeServer: HttpServer? = null

    @After
    fun tearDown() {
        activeServer?.stop(0)
        activeServer = null
    }

    private fun setupEnvironment(server: HttpServer): Triple<GitHubRepositoryManager, FakeGitHubRepositoryDao, GitHubAuthManager> {
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val accountDao = FakeGitHubAccountDao()
        val repoDao = FakeGitHubRepositoryDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(apiClient, accountDao, tokenStore)

        runBlocking {
            accountDao.upsert(
                GitHubAccountEntity(
                    id = "acc_repo_tester",
                    login = "repo_tester",
                    isConnected = true,
                    statusMessage = "Connected"
                )
            )
            tokenStore.storeToken("github_token_acc_repo_tester", "ghp_repoTestToken123")
        }

        val repoManager = GitHubRepositoryManager(apiClient, authManager, repoDao)
        return Triple(repoManager, repoDao, authManager)
    }

    @Test
    fun `list repositories handles filters pagination link headers and local caching`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/user/repos") { exchange ->
            val auth = exchange.requestHeaders.getFirst("Authorization")
            assertEquals("Bearer ghp_repoTestToken123", auth)
            val query = exchange.requestURI.rawQuery.orEmpty()
            assertTrue(query.contains("visibility=all"))

            val res = """
                [
                  {
                    "id": 101,
                    "name": "aton-code-android",
                    "full_name": "aton/aton-code-android",
                    "private": false,
                    "description": "Android AI IDE",
                    "default_branch": "main",
                    "html_url": "https://github.com/aton/aton-code-android",
                    "stargazers_count": 42,
                    "permissions": {"admin": true, "push": true, "pull": true}
                  },
                  {
                    "id": 102,
                    "name": "private-vault",
                    "full_name": "aton/private-vault",
                    "private": true,
                    "description": "Secure storage",
                    "default_branch": "master",
                    "html_url": "https://github.com/aton/private-vault",
                    "permissions": {"admin": false, "push": true, "pull": true}
                  }
                ]
            """.trimIndent().toByteArray(Charsets.UTF_8)

            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.responseHeaders.add(
                "Link",
                """<http://127.0.0.1:${server.address.port}/user/repos?page=2>; rel="next", <http://127.0.0.1:${server.address.port}/user/repos?page=4>; rel="last""""
            )
            exchange.responseHeaders.add("X-RateLimit-Limit", "5000")
            exchange.responseHeaders.add("X-RateLimit-Remaining", "4988")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val (repoManager, repoDao, _) = setupEnvironment(server)
        val page = repoManager.listRepositories(GitHubRepoFilter.ALL, page = 1).getOrThrow()

        assertEquals(2, page.items.size)
        assertEquals("aton/aton-code-android", page.items[0].fullName)
        assertTrue(page.items[0].canAdmin)
        assertTrue(page.items[0].canPush)
        assertTrue(page.pagination.hasNext)
        assertEquals(2, page.pagination.nextPage)
        assertEquals(4, page.pagination.lastPage)
        assertEquals(4988, page.rateLimit?.remaining)

        // Verify cached in Room DAO
        val cached = repoDao.getAll()
        assertEquals(2, cached.size)
        assertEquals("aton/aton-code-android", cached[0].fullName)
    }

    @Test
    fun `search repositories executes query and decodes results`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/search/repositories") { exchange ->
            val query = exchange.requestURI.rawQuery.orEmpty()
            assertTrue(query.contains("kotlin") && query.contains("compose"))
            val res = """
                {
                  "total_count": 1,
                  "items": [
                    {
                      "id": 201,
                      "name": "compose-samples",
                      "full_name": "android/compose-samples",
                      "private": false,
                      "description": "Jetpack Compose samples",
                      "default_branch": "main",
                      "stargazers_count": 18200
                    }
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val (repoManager, _, _) = setupEnvironment(server)
        val search = repoManager.searchRepositories("kotlin compose").getOrThrow()
        assertEquals(1, search.items.size)
        assertEquals("android/compose-samples", search.items[0].fullName)
        assertEquals(18200, search.items[0].stargazersCount)
    }

    @Test
    fun `repository metadata and topics update correctly patch remote settings`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/project-x") { exchange ->
            val reqText = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            assertTrue(reqText.contains("\"description\":\"Updated description\""))
            assertTrue(reqText.contains("\"private\":true"))
            val res = """
                {
                  "id": 301,
                  "name": "project-x",
                  "full_name": "aton/project-x",
                  "private": true,
                  "description": "Updated description",
                  "homepage": "https://aton.test",
                  "default_branch": "develop",
                  "topics": ["android", "ai"]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/project-x/topics") { exchange ->
            val res = """{"names":["kotlin","android","ai-agent"]}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val (repoManager, _, _) = setupEnvironment(server)
        val updated = repoManager.updateRepositoryMetadata(
            owner = "aton",
            repo = "project-x",
            description = "Updated description",
            homepage = "https://aton.test",
            isPrivate = true,
            defaultBranch = "develop"
        ).getOrThrow()

        assertEquals("Updated description", updated.description)
        assertTrue(updated.isPrivate)
        assertEquals("develop", updated.defaultBranch)

        val topics = repoManager.replaceRepositoryTopics("aton", "project-x", listOf("kotlin", "android", "ai-agent")).getOrThrow()
        assertEquals(3, topics.size)
        assertTrue(topics.contains("ai-agent"))
    }

    @Test
    fun `branch protection returns rule or graceful disabled summary when 404`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/protected-repo/branches/main/protection") { exchange ->
            val res = """
                {
                  "required_pull_request_reviews": {
                    "required_approving_review_count": 2
                  },
                  "required_status_checks": {
                    "strict": true
                  },
                  "enforce_admins": {
                    "enabled": true
                  }
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/unprotected-repo/branches/feature/protection") { exchange ->
            exchange.sendResponseHeaders(404, -1)
        }
        server.start()

        val (repoManager, _, _) = setupEnvironment(server)

        // 1. Protected branch inspection
        val prot = repoManager.getBranchProtection("aton", "protected-repo", "main").getOrThrow()
        assertTrue(prot.enabled)
        assertTrue(prot.requirePullRequestReviews)
        assertEquals(2, prot.requiredApprovingReviewCount)
        assertTrue(prot.requireStatusChecks)
        assertTrue(prot.enforceAdmins)

        // 2. Unprotected 404 branch returns disabled summary gracefully without error
        val unprot = repoManager.getBranchProtection("aton", "unprotected-repo", "feature").getOrThrow()
        assertFalse(unprot.enabled)
        assertTrue(unprot.summary.contains("no protection rule configured"))
    }

    @Test
    fun `collaborators and webhooks listing and management work cleanly`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/collab-repo/collaborators") { exchange ->
            val res = """
                [
                  {"login": "lead_dev", "role_name": "admin", "avatar_url": "https://avatars.test/1"},
                  {"login": "contributor", "role_name": "write", "avatar_url": "https://avatars.test/2"}
                ]
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/collab-repo/hooks") { exchange ->
            val res = """
                [
                  {"id": 555, "name": "web", "active": true, "events": ["push","pull_request"], "config": {"url": "https://api.test/webhook"}}
                ]
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val (repoManager, _, _) = setupEnvironment(server)
        val collabs = repoManager.listCollaborators("aton", "collab-repo").getOrThrow()
        assertEquals(2, collabs.size)
        assertEquals("lead_dev", collabs[0].login)
        assertEquals("admin", collabs[0].roleName)

        val hooks = repoManager.listWebhooks("aton", "collab-repo").getOrThrow()
        assertEquals(1, hooks.size)
        assertEquals(555L, hooks[0].id)
        assertEquals("https://api.test/webhook", hooks[0].configUrl)
    }
}
