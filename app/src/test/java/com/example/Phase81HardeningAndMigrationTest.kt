package com.example

import androidx.sqlite.db.SupportSQLiteDatabase
import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentPromptBuilder
import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.database.GitHubAccountEntity
import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.core.github.*
import com.atoncode.app.core.security.BiometricAuthPromptHelper
import com.atoncode.app.core.security.SecureKeyStore
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.PermissionMode
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.net.InetSocketAddress
import java.nio.file.Files

class Phase81HardeningAndMigrationTest {

    private var activeServer: HttpServer? = null

    @After
    fun tearDown() {
        activeServer?.stop(0)
        activeServer = null
    }

    @Test
    fun `migration 7 to 8 matches exported room schema v8 and preserves phase 1 to 7 data in real sqlite`() {
        val schemaFile = listOf(
            File("schemas/com.atoncode.app.core.database.AtonDatabase/8.json"),
            File("app/schemas/com.atoncode.app.core.database.AtonDatabase/8.json")
        ).firstOrNull { it.exists() }
        assertNotNull("Expected Room exported 8.json schema file to exist", schemaFile)

        val root = Json.parseToJsonElement(schemaFile!!.readText()).jsonObject
        val dbObj = root["database"]!!.jsonObject
        assertEquals(8, dbObj["version"]!!.jsonPrimitive.int)

        val entities = dbObj["entities"]!!.jsonArray.associateBy {
            it.jsonObject["tableName"]!!.jsonPrimitive.content
        }

        val expectedPhase8Tables = setOf(
            "github_accounts",
            "github_repositories",
            "github_branches",
            "github_operation_history",
            "github_permissions"
        )
        expectedPhase8Tables.forEach { table ->
            assertTrue("Schema 8.json missing Phase 8 table $table", entities.containsKey(table))
        }

        // Capture all SQL executed by AtonDatabase.MIGRATION_7_8
        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args?.firstOrNull() as? String
                    if (sql != null) executedSql += sql
                    null
                }
                else -> null
            }
        } as SupportSQLiteDatabase

        AtonDatabase.MIGRATION_7_8.migrate(dbProxy)
        assertTrue("MIGRATION_7_8 executed too few statements", executedSql.size >= 11)

        // Execute v7 fixture + MIGRATION_7_8 against real sqlite3 binary if available
        val sqliteBin = listOf(
            File("/opt/android/sdk/platform-tools/sqlite3"),
            File("/usr/bin/sqlite3")
        ).firstOrNull { it.exists() && it.canExecute() }

        if (sqliteBin != null) {
            val tempDir = Files.createTempDirectory("aton_mig_test").toFile()
            val dbFile = File(tempDir, "test_v7_to_v8.db")
            try {
                // Seed representative Phase 1-7 tables & rows before MIGRATION_7_8
                val v7SeedSql = """
                    CREATE TABLE sessions (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL);
                    CREATE TABLE projects (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL);
                    CREATE TABLE mcp_servers (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL);
                    CREATE TABLE custom_commands (id TEXT NOT NULL PRIMARY KEY, command TEXT NOT NULL);
                    CREATE TABLE skills (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL);
                    CREATE TABLE terminal_history (id TEXT NOT NULL PRIMARY KEY, commandText TEXT NOT NULL);
                    CREATE TABLE background_tasks (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL);
                    INSERT INTO sessions (id, title) VALUES ('sess_1', 'Phase 4 Session');
                    INSERT INTO projects (id, name) VALUES ('proj_1', 'ATON Sample');
                    INSERT INTO mcp_servers (id, name) VALUES ('mcp_1', 'Local Server');
                    INSERT INTO skills (id, name) VALUES ('skill_1', 'Android Clean Architecture');
                """.trimIndent()
                runSqlite(sqliteBin, dbFile, v7SeedSql)

                // Run every statement produced by MIGRATION_7_8
                val migrationScript = executedSql.joinToString(";\n") + ";"
                runSqlite(sqliteBin, dbFile, migrationScript)

                // Verify Phase 1-7 records survived intact
                val preservedSession = runSqlite(sqliteBin, dbFile, "SELECT title FROM sessions WHERE id='sess_1';").trim()
                val preservedSkill = runSqlite(sqliteBin, dbFile, "SELECT name FROM skills WHERE id='skill_1';").trim()
                assertEquals("Phase 4 Session", preservedSession)
                assertEquals("Android Clean Architecture", preservedSkill)

                // Compare every Phase 8 table column set & index against Room 8.json
                for (tableName in expectedPhase8Tables) {
                    val entityObj = entities[tableName]!!.jsonObject
                    val expectedColumns = entityObj["fields"]!!.jsonArray
                        .map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
                        .toSet()

                    val pragmaOut = runSqlite(sqliteBin, dbFile, "PRAGMA table_info($tableName);")
                    val actualColumns = pragmaOut.lineSequence()
                        .mapNotNull { line -> line.split('|').getOrNull(1)?.trim() }
                        .filter { it.isNotEmpty() }
                        .toSet()

                    assertEquals("Column mismatch on migrated table $tableName", expectedColumns, actualColumns)

                    val expectedIndices = entityObj["indices"]?.jsonArray.orEmpty()
                        .map { it.jsonObject["name"]!!.jsonPrimitive.content }
                        .toSet()
                    val actualIndicesOut = runSqlite(
                        sqliteBin,
                        dbFile,
                        "SELECT name FROM sqlite_master WHERE type='index' AND tbl_name='$tableName' AND name NOT LIKE 'sqlite_autoindex%';"
                    )
                    val actualIndices = actualIndicesOut.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .toSet()
                    assertEquals("Index mismatch on migrated table $tableName", expectedIndices, actualIndices)
                }
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun `migration 9 to 10 drops agent_tasks and file_changes while preserving sessions messages and tool_executions`() {
        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL") {
                val sql = args?.firstOrNull() as? String
                if (sql != null) executedSql += sql
            }
            null
        } as SupportSQLiteDatabase

        AtonDatabase.MIGRATION_9_10.migrate(dbProxy)
        assertTrue(executedSql.any { it.contains("DROP TABLE IF EXISTS agent_tasks") })
        assertTrue(executedSql.any { it.contains("DROP TABLE IF EXISTS file_changes") })

        val sqliteBin = listOf(
            File("/opt/android/sdk/platform-tools/sqlite3"),
            File("/usr/bin/sqlite3")
        ).firstOrNull { it.exists() && it.canExecute() }

        if (sqliteBin != null) {
            val tempDir = Files.createTempDirectory("aton_mig9_10_test").toFile()
            val dbFile = File(tempDir, "test_v9_to_v10.db")
            try {
                val v9SeedSql = """
                    CREATE TABLE sessions (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL);
                    CREATE TABLE messages (id TEXT NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL, content TEXT NOT NULL);
                    CREATE TABLE tool_executions (id TEXT NOT NULL PRIMARY KEY, taskId TEXT NOT NULL, toolName TEXT NOT NULL);
                    CREATE TABLE agent_tasks (id TEXT NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL);
                    CREATE TABLE file_changes (id TEXT NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL);
                    INSERT INTO sessions (id, title) VALUES ('s1', 'Keep Session');
                    INSERT INTO messages (id, sessionId, content) VALUES ('m1', 's1', 'Keep Message');
                    INSERT INTO tool_executions (id, taskId, toolName) VALUES ('te1', 't1', 'read_file');
                    INSERT INTO agent_tasks (id, sessionId) VALUES ('t1', 's1');
                    INSERT INTO file_changes (id, sessionId) VALUES ('fc1', 's1');
                """.trimIndent()
                runSqlite(sqliteBin, dbFile, v9SeedSql)
                runSqlite(sqliteBin, dbFile, executedSql.joinToString(";\n") + ";")

                assertEquals("Keep Session", runSqlite(sqliteBin, dbFile, "SELECT title FROM sessions WHERE id='s1';").trim())
                assertEquals("Keep Message", runSqlite(sqliteBin, dbFile, "SELECT content FROM messages WHERE id='m1';").trim())
                assertEquals("read_file", runSqlite(sqliteBin, dbFile, "SELECT toolName FROM tool_executions WHERE id='te1';").trim())
                val remainingTables = runSqlite(sqliteBin, dbFile, "SELECT name FROM sqlite_master WHERE type='table';")
                    .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                assertFalse("agent_tasks" in remainingTables)
                assertFalse("file_changes" in remainingTables)
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun `agent prompt builder and tool outputs never contain raw github tokens`() {
        val tools = emptyList<com.atoncode.app.core.agent.AgentTool>()
        val context = AgentExecutionContext(
            sessionId = "s1",
            taskId = "t1",
            projectId = "p1",
            projectName = "Demo",
            projectDescription = "Demo",
            projectDisplayPath = "/workspace",
            storage = null,
            agentMode = AgentMode.PLAN,
            permissionMode = PermissionMode.ASK_EVERY_TIME
        )
        val systemPrompt = AgentPromptBuilder.buildSystemPrompt(context, tools, useStructuredToolFallback = false)
        assertTrue(systemPrompt.contains("[UNTRUSTED_GITHUB_CONTENT]"))
        assertFalse(systemPrompt.contains("ghp_"))
        assertFalse(systemPrompt.contains("github_pat_"))

        val wrapped = GitHubToolRegistry.wrapUntrusted(
            "issue_body",
            "Failed with Authorization: Bearer gho_secretLeak123456 and user code WDJB-MJHT"
        )
        assertFalse(wrapped.contains("gho_secretLeak123456"))
        assertFalse(wrapped.contains("WDJB-MJHT"))
        assertTrue(wrapped.contains("[REDACTED_AUTH]"))
        assertTrue(wrapped.contains("[REDACTED_USER_CODE]"))
    }

    @Test
    fun `authentication tier policy cleanly separates interactive biometric from background service`() {
        assertFalse(BiometricAuthPromptHelper.isAuthenticationRequiredFor(SecureKeyStore.AuthenticationTier.BACKGROUND_SERVICE))
        assertTrue(BiometricAuthPromptHelper.isAuthenticationRequiredFor(SecureKeyStore.AuthenticationTier.INTERACTIVE_BIOMETRIC))
    }

    @Test
    fun `github tool registry exposes all 63 hardened tools and enforces mode scope and admin gates`() = runBlocking {
        val accountDao = FakeGitHubAccountDao()
        val repoDao = FakeGitHubRepositoryDao()
        val branchDao = FakeGitHubBranchDao()
        val permDao = FakeGitHubPermissionDao()
        val histDao = FakeGitHubOperationHistoryDao()
        val tokenStore = InMemoryGitHubTokenStore()

        val repoFacade = GitHubRepository(
            accountDao = accountDao,
            repoDao = repoDao,
            branchDao = branchDao,
            permissionDao = permDao,
            historyDao = histDao,
            tokenStore = tokenStore
        )

        // When disconnected, 0 tools exposed
        assertTrue(repoFacade.toolRegistry.buildToolsForAgentSession(AgentMode.BUILD).isEmpty())

        // Connect full-scope account
        accountDao.upsert(
            GitHubAccountEntity(
                id = "acc_full",
                login = "octocat",
                scopesCsv = "repo,read:user,workflow,gist",
                isConnected = true,
                statusMessage = GitHubAccountStatus.CONNECTED.label
            )
        )
        tokenStore.storeToken("github_token_acc_full", "gho_validToken123456")

        val fullRepo = GitHubRepo(
            id = 10L, owner = "aton", name = "core", fullName = "aton/core", description = "",
            isPrivate = true, defaultBranch = "main", htmlUrl = "", canAdmin = true, canPush = true
        )

        // 1. Full BUILD mode with canPush=true, canAdmin=true -> 63 tools
        val buildTools = repoFacade.toolRegistry.buildToolsForAgentSession(
            agentMode = AgentMode.BUILD,
            permissionMode = GitHubPermissionMode.ASK_EVERY_TIME,
            selectedRepo = fullRepo
        )
        assertEquals(63, buildTools.size)
        val buildNames = buildTools.map { it.name }.toSet()
        val newPhase81Tools = setOf(
            "github_list_pr_comments",
            "github_get_workflow_run",
            "github_list_webhooks",
            "github_download_file_to_workspace",
            "github_update_pull_request",
            "github_rerun_workflow_jobs",
            "github_create_webhook",
            "github_delete_webhook"
        )
        assertTrue("Missing new Phase 8.1 tools", buildNames.containsAll(newPhase81Tools))

        // 2. PLAN mode -> strictly read-only (30 read tools when admin=true, 29 when admin=false)
        val planAdminTools = repoFacade.toolRegistry.buildToolsForAgentSession(
            agentMode = AgentMode.PLAN,
            permissionMode = GitHubPermissionMode.ALLOW_APPROVED_CATEGORIES,
            selectedRepo = fullRepo
        )
        assertTrue(planAdminTools.all { !(it as GitHubAgentTool).githubCategory.isMutating })
        assertTrue(planAdminTools.any { it.name == "github_list_webhooks" })
        assertEquals(30, planAdminTools.size)

        val nonAdminRepo = fullRepo.copy(canAdmin = false, canPush = false)
        val planNonAdminTools = repoFacade.toolRegistry.buildToolsForAgentSession(
            agentMode = AgentMode.PLAN,
            permissionMode = GitHubPermissionMode.ASK_EVERY_TIME,
            selectedRepo = nonAdminRepo
        )
        assertFalse(planNonAdminTools.any { it.name == "github_list_webhooks" })
        assertEquals(29, planNonAdminTools.size)

        // 3. Read Only permission mode -> strips all mutations even in BUILD mode
        val readOnlyTools = repoFacade.toolRegistry.buildToolsForAgentSession(
            agentMode = AgentMode.BUILD,
            permissionMode = GitHubPermissionMode.ALLOW_READ_ONLY,
            selectedRepo = fullRepo
        )
        assertTrue(readOnlyTools.all { !(it as GitHubAgentTool).githubCategory.isMutating })

        // 4. Non-admin BUILD repo omits admin webhooks & repo settings tools
        val nonAdminBuildNames = repoFacade.toolRegistry.buildToolsForAgentSession(
            agentMode = AgentMode.BUILD,
            permissionMode = GitHubPermissionMode.ASK_EVERY_TIME,
            selectedRepo = nonAdminRepo
        ).map { it.name }.toSet()
        assertFalse("github_create_webhook" in nonAdminBuildNames)
        assertFalse("github_delete_webhook" in nonAdminBuildNames)
        assertFalse("github_list_webhooks" in nonAdminBuildNames)
        assertFalse("github_update_repo_settings" in nonAdminBuildNames)

        // 5. Token with only public_repo scope omits workflow writes and gists
        accountDao.upsert(
            GitHubAccountEntity(
                id = "acc_full",
                login = "octocat",
                scopesCsv = "public_repo",
                isConnected = true,
                statusMessage = GitHubAccountStatus.CONNECTED.label
            )
        )
        val limitedScopeNames = repoFacade.toolRegistry.buildToolsForAgentSession(
            agentMode = AgentMode.BUILD,
            permissionMode = GitHubPermissionMode.ASK_EVERY_TIME,
            selectedRepo = fullRepo
        ).map { it.name }.toSet()
        assertFalse("github_list_gists" in limitedScopeNames)
        assertFalse("github_create_gist" in limitedScopeNames)
        assertFalse("github_trigger_workflow" in limitedScopeNames)
        assertFalse("github_rerun_workflow_jobs" in limitedScopeNames)

        // 6. Webhook creation/deletion category requires explicit interactive confirmation
        val webhookCheck = repoFacade.permissionManager.evaluate(
            category = GitHubOperationCategory.GITHUB_ADMIN,
            repoFullName = fullRepo.fullName,
            mode = GitHubPermissionMode.ALLOW_APPROVED_CATEGORIES,
            agentMode = AgentMode.BUILD
        )
        assertEquals(GitHubPermissionOutcome.REQUIRE_APPROVAL, webhookCheck.outcome)
        assertFalse(webhookCheck.allowAlwaysOption)

        // 7. Error & history persistence redacts user codes, device codes, and tokens
        repoFacade.permissionManager.recordOperation(
            accountId = "acc_full",
            repoFullName = "aton/core",
            category = GitHubOperationCategory.GITHUB_ADMIN,
            operationName = "github_create_webhook",
            targetSummary = "Hook failed for user code WDJB-MJHT",
            status = "FAILED",
            approvalDecision = "APPROVE_ONCE",
            errorMessage = "Authorization: Bearer gho_leakedToken99887766 with ghd_secretDeviceCode123456"
        )
        val latest = histDao.list.first()
        assertFalse(latest.summary.contains("WDJB-MJHT"))
        assertTrue(latest.summary.contains("[REDACTED_USER_CODE]"))
        assertFalse(latest.errorMessage.orEmpty().contains("gho_leakedToken99887766"))
        assertFalse(latest.errorMessage.orEmpty().contains("ghd_secretDeviceCode123456"))
        assertTrue(latest.errorMessage.orEmpty().contains("[REDACTED_AUTH]"))
        assertTrue(latest.errorMessage.orEmpty().contains("[REDACTED_DEVICE_CODE]"))
    }

    @Test
    fun `new phase 8_1 tools execute against mock http github api cleanly`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        activeServer = server

        server.createContext("/repos/aton/app/hooks") { exchange ->
            if (exchange.requestMethod == "GET") {
                val res = """[{"id":555,"name":"web","active":true,"events":["push"],"config":{"url":"https://ci.atoncode.test/hook"}}]""".toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, res.size.toLong())
                exchange.responseBody.use { it.write(res) }
            } else {
                exchange.sendResponseHeaders(405, -1)
            }
        }
        server.createContext("/repos/aton/app/actions/runs/9001/rerun-failed-jobs") { exchange ->
            exchange.sendResponseHeaders(201, -1)
        }
        server.createContext("/repos/aton/app/contents/README.md") { exchange ->
            val encoded = java.util.Base64.getEncoder().encodeToString("# Hardened\n".toByteArray())
            val res = """{"type":"file","name":"README.md","path":"README.md","sha":"abc1234","size":11,"encoding":"base64","content":"$encoded"}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, res.size.toLong())
            exchange.responseBody.use { it.write(res) }
        }
        server.start()

        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val accountDao = FakeGitHubAccountDao()
        val tokenStore = InMemoryGitHubTokenStore()
        accountDao.upsert(
            GitHubAccountEntity(
                id = "acc_exec",
                login = "exec_user",
                scopesCsv = "repo,workflow,gist",
                isConnected = true,
                statusMessage = "Connected"
            )
        )
        tokenStore.storeToken("github_token_acc_exec", "ghp_execToken123456")

        val gh = GitHubRepository(
            accountDao = accountDao,
            repoDao = FakeGitHubRepositoryDao(),
            branchDao = FakeGitHubBranchDao(),
            permissionDao = FakeGitHubPermissionDao(),
            historyDao = FakeGitHubOperationHistoryDao(),
            tokenStore = tokenStore,
            apiClient = GitHubApiClient(apiBaseUrl = baseUrl, oauthBaseUrl = baseUrl)
        )
        val tools = gh.toolRegistry.buildToolsForAgentSession(
            agentMode = AgentMode.BUILD,
            selectedRepo = GitHubRepo(1, "aton", "app", "aton/app", "", false, "main", "", canAdmin = true, canPush = true)
        ).associateBy { it.name }

        val tempWorkspace = Files.createTempDirectory("aton_gh_ws").toFile()
        try {
            val localStore = LocalDirectoryFileStore(tempWorkspace)
            val execCtx = AgentExecutionContext(
                sessionId = "s",
                taskId = "t",
                projectId = "p",
                projectName = "App",
                projectDescription = "",
                projectDisplayPath = tempWorkspace.absolutePath,
                storage = localStore,
                agentMode = AgentMode.BUILD,
                permissionMode = PermissionMode.ASK_EVERY_TIME
            )

            val hooksRes = tools["github_list_webhooks"]!!.execute(
                buildJsonObject { put("owner", "aton"); put("repo", "app") },
                execCtx
            )
            assertTrue(hooksRes.isSuccess)
            assertTrue(hooksRes.outputText.contains("ci.atoncode.test/hook"))

            val rerunRes = tools["github_rerun_workflow_jobs"]!!.execute(
                buildJsonObject { put("owner", "aton"); put("repo", "app"); put("runId", 9001) },
                execCtx
            )
            assertTrue(rerunRes.isSuccess)

            val dlRes = tools["github_download_file_to_workspace"]!!.execute(
                buildJsonObject { put("owner", "aton"); put("repo", "app"); put("remotePath", "README.md"); put("localTargetPath", "docs/README.md") },
                execCtx
            )
            assertTrue(dlRes.isSuccess)
            assertEquals("# Hardened\n", File(tempWorkspace, "docs/README.md").readText())
        } finally {
            tempWorkspace.deleteRecursively()
        }
    }

    private fun runSqlite(bin: File, dbFile: File, sql: String): String {
        val process = ProcessBuilder(bin.absolutePath, dbFile.absolutePath)
            .redirectErrorStream(true)
            .start()
        process.outputStream.bufferedWriter().use { w ->
            w.write(sql)
            w.newLine()
            w.write(".quit\n")
        }
        val output = process.inputStream.bufferedReader().readText()
        val code = process.waitFor()
        if (code != 0) {
            fail("sqlite3 exited with $code: $output\nSQL:\n$sql")
        }
        return output
    }
}
