package com.example

import com.atoncode.app.core.database.GitHubAccountEntity
import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.core.github.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress
import java.util.Base64

class Phase8GitHubGitOperationsTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private var activeServer: HttpServer? = null

    @After
    fun tearDown() {
        activeServer?.stop(0)
        activeServer = null
    }

    private fun setupEnvironment(server: HttpServer): Triple<GitHubBranchManager, GitHubCommitManager, GitHubFileManager> {
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val accountDao = FakeGitHubAccountDao()
        val branchDao = FakeGitHubBranchDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(apiClient, accountDao, tokenStore)

        runBlocking {
            accountDao.upsert(
                GitHubAccountEntity(
                    id = "acc_git_tester",
                    login = "git_tester",
                    isConnected = true,
                    statusMessage = "Connected"
                )
            )
            tokenStore.storeToken("github_token_acc_git_tester", "ghp_gitToken123")
        }

        val fileManager = GitHubFileManager(apiClient, authManager)
        val branchManager = GitHubBranchManager(apiClient, authManager, branchDao)
        val commitManager = GitHubCommitManager(apiClient, authManager, fileManager)
        return Triple(branchManager, commitManager, fileManager)
    }

    @Test
    fun `branch management list create delete and merge operations succeed`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/repo/branches") { exchange ->
            val res = """
                [
                  {"name": "main", "commit": {"sha": "sha_main_111"}, "protected": true},
                  {"name": "feature/ui", "commit": {"sha": "sha_feat_222"}, "protected": false}
                ]
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/git/refs") { exchange ->
            val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            assertTrue(body.contains("refs/heads/feature/agent"))
            val res = """
                {
                  "ref": "refs/heads/feature/agent",
                  "object": {"sha": "sha_agent_333"}
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(201, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/git/refs/heads/feature/agent") { exchange ->
            assertEquals("DELETE", exchange.requestMethod)
            exchange.sendResponseHeaders(204, -1)
        }

        server.createContext("/repos/aton/repo/merges") { exchange ->
            val res = """
                {
                  "sha": "sha_merge_444",
                  "commit": {
                    "message": "Merge feature/ui into main",
                    "author": {"name": "Bot"}
                  }
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val (branchManager, _, _) = setupEnvironment(server)

        // List
        val branches = branchManager.listBranches("aton", "repo", "main").getOrThrow()
        assertEquals(2, branches.items.size)
        assertEquals("main", branches.items[0].name)
        assertTrue(branches.items[0].isProtected)
        assertTrue(branches.items[0].isDefault)

        // Create
        val newBranch = branchManager.createBranch("aton", "repo", "feature/agent", "0123456789012345678901234567890123456789").getOrThrow()
        assertEquals("feature/agent", newBranch.name)

        // Delete
        val delRes = branchManager.deleteBranch("aton", "repo", "feature/agent")
        assertTrue(delRes.isSuccess)

        // Merge
        val merge = branchManager.mergeBranches("aton", "repo", "main", "feature/ui", "Merge feature/ui into main").getOrThrow()
        assertEquals("sha_merge_444", merge.sha)
        assertEquals("Merge feature/ui into main", merge.message)
    }

    @Test
    fun `multi-file atomic commit using Git Data API creates blobs tree commit and updates ref`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        val refHandler = com.sun.net.httpserver.HttpHandler { exchange ->
            if (exchange.requestMethod == "GET") {
                val res = """{"object": {"sha": "head_commit_sha_123"}}""".toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else if (exchange.requestMethod == "PATCH") {
                val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
                assertTrue(body.contains("new_commit_sha_999"))
                val res = """{"object": {"sha": "new_commit_sha_999"}}""".toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            }
        }
        server.createContext("/repos/aton/repo/git/ref/heads/main", refHandler)
        server.createContext("/repos/aton/repo/git/refs/heads/main", refHandler)

        server.createContext("/repos/aton/repo/git/commits/head_commit_sha_123") { exchange ->
            val res = """{"tree": {"sha": "base_tree_sha_456"}}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/git/blobs") { exchange ->
            val res = """{"sha": "created_blob_sha_789"}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(201, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/git/trees") { exchange ->
            val res = """{"sha": "created_tree_sha_888"}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(201, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/git/commits") { exchange ->
            val res = """
                {
                  "sha": "new_commit_sha_999",
                  "message": "Atomic multi-file update",
                  "author": {"name": "Agent", "date": "2026-11-28T12:00:00Z"},
                  "html_url": "https://github.com/aton/repo/commit/new_commit_sha_999"
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(201, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val (_, commitManager, _) = setupEnvironment(server)
        val changes = listOf(
            GitHubCommitInputFile(path = "src/NewFile.kt", content = "class NewFile", delete = false),
            GitHubCommitInputFile(path = "old/DeletedFile.kt", content = null, delete = true)
        )

        val commit = commitManager.commitAndPushMultiFile("aton", "repo", "main", "Atomic multi-file update", changes).getOrThrow()
        assertEquals("new_commit_sha_999", commit.sha)
        assertEquals("new_com", commit.shortSha)
        assertEquals("Atomic multi-file update", commit.message)
    }

    @Test
    fun `pull snapshot to workspace and push workspace changes back to github`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        val initialContent = "val appVersion = \"1.0.0\""
        val b64 = Base64.getEncoder().encodeToString(initialContent.toByteArray(Charsets.UTF_8))

        server.createContext("/repos/aton/repo/commits") { exchange ->
            if (exchange.requestMethod == "GET") {
                val res = """
                    [
                      {"sha": "c_init_111", "commit": {"message": "init", "author": {"name": "Author", "date": "2026-11-28T12:00:00Z"}}}
                    ]
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else {
                val res = """
                    {
                      "sha": "c_pushed_222",
                      "message": "Push local edits",
                      "author": {"name": "Author", "date": "2026-11-28T12:00:00Z"}
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(201, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            }
        }

        server.createContext("/repos/aton/repo/git/trees/main") { exchange ->
            val res = """
                {
                  "sha": "tree_main",
                  "tree": [
                    {"path": "config.kt", "mode": "100644", "type": "blob", "sha": "blob_cfg", "size": ${initialContent.length}}
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/contents/config.kt") { exchange ->
            val res = """
                {
                  "name": "config.kt",
                  "path": "config.kt",
                  "sha": "blob_cfg",
                  "size": ${initialContent.length},
                  "type": "file",
                  "content": "$b64\n"
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        val refHandler2 = com.sun.net.httpserver.HttpHandler { exchange ->
            if (exchange.requestMethod == "GET") {
                val res = """{"object": {"sha": "c_init_111"}}""".toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else {
                val res = """{"object": {"sha": "c_pushed_222"}}""".toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            }
        }
        server.createContext("/repos/aton/repo/git/ref/heads/main", refHandler2)
        server.createContext("/repos/aton/repo/git/refs/heads/main", refHandler2)

        server.createContext("/repos/aton/repo/git/commits") { exchange ->
            val res = """
                {
                  "sha": "c_pushed_222",
                  "message": "Push local edits",
                  "author": {"name": "Author", "date": "2026-11-28T12:00:00Z"},
                  "html_url": "https://github.com/aton/repo/commit/c_pushed_222"
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(201, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/git/commits/c_init_111") { exchange ->
            val res = """{"tree": {"sha": "tree_main"}}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/git/blobs") { exchange ->
            val res = """{"sha": "new_blob_sha"}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(201, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/repo/git/trees") { exchange ->
            val res = """{"sha": "new_tree_sha"}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(201, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val (_, commitManager, _) = setupEnvironment(server)
        val projectDir = tempFolder.newFolder("sync_workspace")
        val storage = LocalDirectoryFileStore(projectDir)

        // 1. Pull snapshot into workspace
        val manifest = commitManager.pullRepositorySnapshotToWorkspace("aton", "repo", "main", storage).getOrThrow()
        assertEquals(1, manifest.files.size)
        assertEquals("config.kt", manifest.files[0].path)

        // Verify clean sync status initially
        val cleanStatus = commitManager.inspectWorkspaceSyncStatus(storage).getOrThrow()
        assertTrue(cleanStatus.isSynced)
        assertTrue(cleanStatus.modifiedPaths.isEmpty())
        assertTrue(cleanStatus.addedPaths.isEmpty())

        // 2. Modify local file and add a new file
        storage.writeFile("config.kt", "val appVersion = \"2.0.0\"")
        storage.writeFile("Feature.kt", "class Feature")

        val dirtyStatus = commitManager.inspectWorkspaceSyncStatus(storage).getOrThrow()
        assertEquals(listOf("config.kt"), dirtyStatus.modifiedPaths)
        assertEquals(listOf("Feature.kt"), dirtyStatus.addedPaths)

        // 3. Push workspace changes back to GitHub
        val pushCommit = commitManager.pushWorkspaceChangesToGitHub(storage, "Push local edits").getOrThrow()
        assertEquals("c_pushed_222", pushCommit.sha)

        // Sync status is clean again relative to updated manifest
        val postPushStatus = commitManager.inspectWorkspaceSyncStatus(storage).getOrThrow()
        assertTrue(postPushStatus.modifiedPaths.isEmpty())
        assertTrue(postPushStatus.addedPaths.isEmpty())
    }
}
