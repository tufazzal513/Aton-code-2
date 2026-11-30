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

class Phase8GitHubFileOperationsTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private var activeServer: HttpServer? = null

    @After
    fun tearDown() {
        activeServer?.stop(0)
        activeServer = null
    }

    private fun setupEnvironment(server: HttpServer): Pair<GitHubFileManager, GitHubAuthManager> {
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        val accountDao = FakeGitHubAccountDao()
        val tokenStore = InMemoryGitHubTokenStore()
        val authManager = GitHubAuthManager(apiClient, accountDao, tokenStore)

        runBlocking {
            accountDao.upsert(
                GitHubAccountEntity(
                    id = "acc_file_tester",
                    login = "file_tester",
                    isConnected = true,
                    statusMessage = "Connected"
                )
            )
            tokenStore.storeToken("github_token_acc_file_tester", "ghp_fileToken123")
        }

        val fileManager = GitHubFileManager(apiClient, authManager)
        return fileManager to authManager
    }

    @Test
    fun `listDirectory sorts directories before files and getTree parses tree blobs`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/app/contents/src") { exchange ->
            val res = """
                [
                  {"name":"MainActivity.kt","path":"src/MainActivity.kt","sha":"sha_file1","size":1024,"type":"file"},
                  {"name":"components","path":"src/components","sha":"sha_dir1","size":0,"type":"dir"}
                ]
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        server.createContext("/repos/aton/app/git/trees/main") { exchange ->
            val res = """
                {
                  "sha": "tree_root",
                  "tree": [
                    {"path": "README.md", "mode": "100644", "type": "blob", "sha": "blob1", "size": 250},
                    {"path": "src/App.kt", "mode": "100644", "type": "blob", "sha": "blob2", "size": 800}
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val (fileManager, _) = setupEnvironment(server)
        val dirItems = fileManager.listDirectory("aton", "app", "src").getOrThrow()
        assertEquals(2, dirItems.size)
        // components (dir) must sort before MainActivity.kt (file)
        assertEquals("components", dirItems[0].name)
        assertEquals("dir", dirItems[0].type)
        assertEquals("MainActivity.kt", dirItems[1].name)
        assertEquals("file", dirItems[1].type)

        val tree = fileManager.getTree("aton", "app", "main").getOrThrow()
        assertEquals(2, tree.size)
        assertEquals("README.md", tree[0].path)
        assertEquals("src/App.kt", tree[1].path)
    }

    @Test
    fun `readFile decodes base64 text and guards against binary or giant files`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        val textContent = "fun main() {\n    println(\"Hello Aton Code!\")\n}"
        val b64Text = Base64.getEncoder().encodeToString(textContent.toByteArray(Charsets.UTF_8))

        // 1. Valid UTF-8 Kotlin file
        server.createContext("/repos/aton/app/contents/src/Main.kt") { exchange ->
            val res = """
                {
                  "name": "Main.kt",
                  "path": "src/Main.kt",
                  "sha": "sha_main_kt",
                  "size": ${textContent.length},
                  "type": "file",
                  "content": "$b64Text\n"
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        // 2. Binary PNG file
        val dummyPngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val b64Png = Base64.getEncoder().encodeToString(dummyPngBytes)
        server.createContext("/repos/aton/app/contents/app/icon.png") { exchange ->
            val res = """
                {
                  "name": "icon.png",
                  "path": "app/icon.png",
                  "sha": "sha_icon_png",
                  "size": 8,
                  "type": "file",
                  "content": "$b64Png\n"
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }

        // 3. File exceeding 512KB preview limit
        server.createContext("/repos/aton/app/contents/huge.log") { exchange ->
            val res = """
                {
                  "name": "huge.log",
                  "path": "huge.log",
                  "sha": "sha_huge",
                  "size": 800000,
                  "type": "file",
                  "content": ""
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val (fileManager, _) = setupEnvironment(server)

        // Read text file
        val textFile = fileManager.readFile("aton", "app", "src/Main.kt").getOrThrow()
        assertEquals("Main.kt", textFile.name)
        assertEquals("src/Main.kt", textFile.path)
        assertEquals(textContent, textFile.content)
        assertFalse(textFile.isBinary)
        assertFalse(textFile.isTooLargeForPreview)

        // Binary file flag
        val binaryFile = fileManager.readFile("aton", "app", "app/icon.png").getOrThrow()
        assertTrue(binaryFile.isBinary)

        // Large file flag
        val largeFile = fileManager.readFile("aton", "app", "huge.log").getOrThrow()
        assertTrue(largeFile.isTooLargeForPreview)
    }

    @Test
    fun `create and update file enforce sha conflict prevention`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/app/contents/existing.txt") { exchange ->
            if (exchange.requestMethod == "GET") {
                val res = """{"sha": "existing_blob_sha_123"}""".toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else if (exchange.requestMethod == "PUT") {
                val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
                assertTrue(body.contains("existing_blob_sha_123"))
                val res = """
                    {
                      "commit": {
                        "sha": "c111222333444555",
                        "message": "Update file",
                        "author": {"name": "Test Author", "date": "2026-11-28T12:00:00Z"}
                      }
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            }
        }
        server.start()

        val (fileManager, _) = setupEnvironment(server)

        // 1. createOnly = true on existing file must fail with 409 conflict
        val conflictRes = fileManager.createOrUpdateFile(
            owner = "aton",
            repo = "app",
            path = "existing.txt",
            content = "New content",
            commitMessage = "Try overwrite",
            branch = "main",
            createOnly = true
        )
        assertTrue(conflictRes.isFailure)
        val ex = conflictRes.exceptionOrNull()
        assertTrue(ex is GitHubException)
        assertEquals(409, (ex as GitHubException).statusCode)

        // 2. update on existing file succeeds and passes remote expected SHA
        val updateRes = fileManager.createOrUpdateFile(
            owner = "aton",
            repo = "app",
            path = "existing.txt",
            content = "Updated content",
            commitMessage = "Update file",
            branch = "main",
            createOnly = false
        )
        assertTrue(updateRes.isSuccess)
        val commit = updateRes.getOrThrow()
        assertEquals("c111222", commit.shortSha)
        assertEquals("Update file", commit.message)
    }

    @Test
    fun `downloadFileToWorkspace writes file into local directory storage`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        val code = "val version = \"1.0.0\""
        val b64 = Base64.getEncoder().encodeToString(code.toByteArray(Charsets.UTF_8))
        server.createContext("/repos/aton/app/contents/build.gradle.kts") { exchange ->
            val res = """
                {
                  "name": "build.gradle.kts",
                  "path": "build.gradle.kts",
                  "sha": "sha_gradle",
                  "size": ${code.length},
                  "type": "file",
                  "content": "$b64\n"
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val (fileManager, _) = setupEnvironment(server)
        val localDir = tempFolder.newFolder("local_repo")
        val storage = LocalDirectoryFileStore(localDir)

        val writtenPath = fileManager.downloadFileToWorkspace("aton", "app", "build.gradle.kts", "main", storage).getOrThrow()
        assertEquals("build.gradle.kts", writtenPath)
        val readBack = storage.readFile("build.gradle.kts").getOrThrow()
        assertEquals(code, readBack.content)
    }
}
