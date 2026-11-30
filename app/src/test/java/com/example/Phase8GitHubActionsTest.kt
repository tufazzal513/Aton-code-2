package com.example

import com.atoncode.app.core.database.GitHubAccountEntity
import com.atoncode.app.core.github.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Phase8GitHubActionsTest {

    private var activeServer: HttpServer? = null

    @After
    fun tearDown() {
        activeServer?.stop(0)
        activeServer = null
    }

    private fun setupEnvironment(server: HttpServer): Triple<GitHubActionsManager, GitHubReleaseManager, GitHubGistManager> {
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val accountDao = FakeGitHubAccountDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(apiClient, accountDao, tokenStore)

        runBlocking {
            accountDao.upsert(
                GitHubAccountEntity(
                    id = "acc_actions_tester",
                    login = "actions_tester",
                    isConnected = true,
                    statusMessage = "Connected"
                )
            )
            tokenStore.storeToken("github_token_acc_actions_tester", "ghp_actionsToken123")
        }

        val actionsManager = GitHubActionsManager(apiClient, authManager)
        val releaseManager = GitHubReleaseManager(apiClient, authManager)
        val gistManager = GitHubGistManager(apiClient, authManager)
        return Triple(actionsManager, releaseManager, gistManager)
    }

    @Test
    fun `workflows runs jobs and zip logs extraction with redaction execute properly`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/repo/actions/workflows") { exchange ->
            val res = """
                {
                  "total_count": 1,
                  "workflows": [
                    {"id": 11, "name": "CI", "path": ".github/workflows/ci.yml", "state": "active"}
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/actions/runs") { exchange ->
            val res = """
                {
                  "total_count": 1,
                  "workflow_runs": [
                    {
                      "id": 101,
                      "name": "CI Run",
                      "workflow_id": 11,
                      "status": "completed",
                      "conclusion": "success",
                      "head_branch": "main",
                      "run_number": 42
                    }
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/actions/runs/101/jobs") { exchange ->
            val res = """
                {
                  "jobs": [
                    {
                      "id": 201,
                      "name": "build_and_test",
                      "status": "completed",
                      "conclusion": "success",
                      "steps": [
                        {"name": "Set up JDK", "status": "completed", "conclusion": "success", "number": 1},
                        {"name": "Run tests", "status": "completed", "conclusion": "success", "number": 2}
                      ]
                    }
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        // Create in-memory zip archive with log content containing sensitive token to verify redaction
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("build_step.log"))
            val logWithToken = "Gradle build finished. Deploy token: ghp_leaked1234567890abcdef in pipeline.\n"
            zos.write(logWithToken.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        val zipData = baos.toByteArray()

        server.createContext("/repos/aton/repo/actions/runs/101/logs") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/zip")
            exchange.sendResponseHeaders(200, zipData.size.toLong())
            exchange.responseBody.use { it.write(zipData) }
        }
        server.start()

        val (actionsManager, _, _) = setupEnvironment(server)

        // Workflows & Runs
        val wfs = actionsManager.listWorkflows("aton", "repo").getOrThrow()
        assertEquals(1, wfs.size)
        assertEquals("CI", wfs[0].name)

        val runs = actionsManager.listWorkflowRuns("aton", "repo").getOrThrow()
        assertEquals(1, runs.items.size)
        assertEquals(101L, runs.items[0].id)
        assertEquals("completed", runs.items[0].status)

        // Jobs
        val jobs = actionsManager.listRunJobs("aton", "repo", 101L).getOrThrow()
        assertEquals(1, jobs.size)
        assertEquals("build_and_test", jobs[0].name)
        assertEquals(2, jobs[0].steps.size)

        // Logs bundle + redaction check
        val logsBundle = actionsManager.getWorkflowRunLogs("aton", "repo", 101L).getOrThrow()
        assertEquals(1, logsBundle.entries.size)
        assertEquals("build_step.log", logsBundle.entries[0].fileName)
        val extractedLog = logsBundle.entries[0].content
        assertFalse(extractedLog.contains("ghp_leaked1234567890abcdef"))
        assertTrue(extractedLog.contains("[REDACTED_GITHUB_TOKEN]"))
    }

    @Test
    fun `actions handles expired logs gracefully and triggers workflow dispatch`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/repo/actions/runs/404/logs") { exchange ->
            exchange.sendResponseHeaders(404, -1)
        }

        server.createContext("/repos/aton/repo/actions/workflows/deploy.yml/dispatches") { exchange ->
            val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            assertTrue(body.contains("\"ref\":\"main\""))
            exchange.sendResponseHeaders(204, -1)
        }

        server.createContext("/repos/aton/repo/actions/runs/101/cancel") { exchange ->
            exchange.sendResponseHeaders(202, -1)
        }
        server.start()

        val (actionsManager, _, _) = setupEnvironment(server)

        // 404 expired logs returns bundle with message without crashing
        val bundle = actionsManager.getWorkflowRunLogs("aton", "repo", 404L).getOrThrow()
        assertNotNull(bundle.expiredOrUnavailableReason)
        assertTrue(bundle.expiredOrUnavailableReason!!.contains("unavailable or expired"))

        // Trigger dispatch
        val dispatchRes = actionsManager.triggerWorkflowDispatch("aton", "repo", "deploy.yml", "main")
        assertTrue(dispatchRes.isSuccess)

        // Cancel run
        val cancelRes = actionsManager.cancelWorkflowRun("aton", "repo", 101L)
        assertTrue(cancelRes.isSuccess)
    }

    @Test
    fun `releases tags and gists management execute successfully`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/repo/releases") { exchange ->
            if (exchange.requestMethod == "GET") {
                val res = """
                    [
                      {"id": 1, "tag_name": "v1.0.0", "name": "Initial Release", "draft": false, "prerelease": false}
                    ]
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else {
                val res = """
                    {"id": 2, "tag_name": "v1.1.0", "name": "Minor Update", "draft": false, "prerelease": false}
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(201, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            }
        }

        server.createContext("/repos/aton/repo/tags") { exchange ->
            val res = """
                [
                  {"name": "v1.0.0", "commit": {"sha": "sha_tag_111"}}
                ]
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/gists") { exchange ->
            if (exchange.requestMethod == "GET") {
                val res = """
                    [
                      {"id": "gist_123", "description": "Snippet", "public": true, "files": {"Snippet.kt": {"filename": "Snippet.kt", "content": "fun test() {}"}}}
                    ]
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else {
                val res = """
                    {"id": "gist_456", "description": "New Gist", "public": false, "files": {"Note.md": {"filename": "Note.md", "content": "# Note"}}}
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(201, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            }
        }
        server.start()

        val (_, releaseManager, gistManager) = setupEnvironment(server)

        // Releases
        val releases = releaseManager.listReleases("aton", "repo").getOrThrow()
        assertEquals(1, releases.items.size)
        assertEquals("v1.0.0", releases.items[0].tagName)

        val createdRelease = releaseManager.createRelease("aton", "repo", "v1.1.0", "Minor Update").getOrThrow()
        assertEquals("v1.1.0", createdRelease.tagName)

        // Tags
        val tags = releaseManager.listTags("aton", "repo").getOrThrow()
        assertEquals(1, tags.items.size)
        assertEquals("v1.0.0", tags.items[0].name)

        // Gists
        val gists = gistManager.listGists().getOrThrow()
        assertEquals(1, gists.items.size)
        assertEquals("gist_123", gists.items[0].id)

        val createdGist = gistManager.createGist("New Gist", isPublic = false, files = mapOf("Note.md" to "# Note")).getOrThrow()
        assertEquals("gist_456", createdGist.id)
        assertFalse(createdGist.isPublic)
    }
}
