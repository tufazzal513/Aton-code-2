package com.atoncode.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        SessionEntity::class,
        MessageEntity::class,
        ProjectEntity::class,
        ProviderEntity::class,
        ApiKeyMetadataEntity::class,
        ModelEntity::class,
        ProviderConnectionEntity::class,
        ToolExecutionEntity::class,
        PermissionRuleEntity::class,
        McpServerEntity::class,
        CustomCommandEntity::class,
        SkillEntity::class,
        TerminalHistoryEntity::class,
        BackgroundTaskEntity::class,
        GitHubAccountEntity::class,
        GitHubRepositoryEntity::class,
        GitHubBranchEntity::class,
        GitHubOperationHistoryEntity::class,
        GitHubPermissionEntity::class
    ],
    version = 10,
    exportSchema = true
)
abstract class AtonDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun projectDao(): ProjectDao
    abstract fun providerDao(): ProviderDao
    abstract fun apiKeyMetadataDao(): ApiKeyMetadataDao
    abstract fun modelDao(): ModelDao
    abstract fun providerConnectionDao(): ProviderConnectionDao
    abstract fun toolExecutionDao(): ToolExecutionDao
    abstract fun permissionRuleDao(): PermissionRuleDao
    abstract fun mcpServerDao(): McpServerDao
    abstract fun customCommandDao(): CustomCommandDao
    abstract fun skillDao(): SkillDao
    abstract fun terminalHistoryDao(): TerminalHistoryDao
    abstract fun backgroundTaskDao(): BackgroundTaskDao
    abstract fun githubAccountDao(): GitHubAccountDao
    abstract fun githubRepositoryDao(): GitHubRepositoryDao
    abstract fun githubBranchDao(): GitHubBranchDao
    abstract fun githubOperationHistoryDao(): GitHubOperationHistoryDao
    abstract fun githubPermissionDao(): GitHubPermissionDao

    companion object {
        @Volatile
        private var INSTANCE: AtonDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN description TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN preferredApiKeyId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE sessions ADD COLUMN lastInputTokens INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sessions ADD COLUMN lastOutputTokens INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sessions ADD COLUMN totalTokensUsed INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE providers ADD COLUMN supportsStreaming INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE providers ADD COLUMN supportsToolCalling INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE providers ADD COLUMN allowInsecureHttp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE providers ADD COLUMN capabilitiesNotes TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE models ADD COLUMN supportsText INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE models ADD COLUMN supportsStreaming INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE models ADD COLUMN supportsImageInput INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE models ADD COLUMN supportsToolCalling INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE models ADD COLUMN supportsStructuredOutput INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE models ADD COLUMN discoveredAt INTEGER NOT NULL DEFAULT 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS api_key_metadata (
                        id TEXT NOT NULL PRIMARY KEY,
                        providerId TEXT NOT NULL,
                        label TEXT NOT NULL,
                        maskedPreview TEXT NOT NULL,
                        isEnabled INTEGER NOT NULL,
                        isDefault INTEGER NOT NULL,
                        connectionStatus TEXT NOT NULL,
                        lastError TEXT,
                        lastErrorType TEXT,
                        failureCount INTEGER NOT NULL,
                        cooldownUntilMs INTEGER NOT NULL,
                        lastUsedAt INTEGER,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                // Preserve non-secret metadata from legacy api_keys table if present, then drop raw/legacy table
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO api_key_metadata (
                        id, providerId, label, maskedPreview, isEnabled, isDefault,
                        connectionStatus, lastError, lastErrorType, failureCount,
                        cooldownUntilMs, lastUsedAt, createdAt
                    )
                    SELECT id, providerId, label, maskedPreview, isEnabled, isDefault,
                           connectionStatus, lastError, NULL, 0, 0, NULL, createdAt
                    FROM api_keys
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE IF EXISTS api_keys")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS provider_connections (
                        providerId TEXT NOT NULL PRIMARY KEY,
                        status TEXT NOT NULL,
                        diagnosticMessage TEXT NOT NULL,
                        errorType TEXT,
                        latencyMs INTEGER,
                        discoveredModelsCount INTEGER,
                        supportsStreaming INTEGER,
                        supportsToolCalling INTEGER,
                        lastFallbackNotice TEXT,
                        lastTestedAt INTEGER
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN status TEXT NOT NULL DEFAULT 'COMPLETED'")
                db.execSQL("ALTER TABLE messages ADD COLUMN providerId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE messages ADD COLUMN modelId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE messages ADD COLUMN errorMessage TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE messages ADD COLUMN errorType TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE messages ADD COLUMN inputTokens INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE messages ADD COLUMN outputTokens INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE messages ADD COLUMN totalTokens INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE messages ADD COLUMN requestMetadataJson TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agent_tasks (
                        id TEXT NOT NULL PRIMARY KEY,
                        sessionId TEXT NOT NULL,
                        projectId TEXT,
                        taskDescription TEXT NOT NULL,
                        mode TEXT NOT NULL,
                        status TEXT NOT NULL,
                        planText TEXT,
                        errorSummary TEXT,
                        iterationsUsed INTEGER NOT NULL,
                        toolCallsCount INTEGER NOT NULL,
                        startedAt INTEGER NOT NULL,
                        completedAt INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE tool_executions ADD COLUMN taskId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE tool_executions ADD COLUMN summary TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE tool_executions ADD COLUMN targetPath TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE tool_executions ADD COLUMN errorMessage TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE tool_executions ADD COLUMN approvalDecision TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE tool_executions ADD COLUMN durationMs INTEGER DEFAULT NULL")

                db.execSQL("ALTER TABLE file_changes ADD COLUMN taskId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE file_changes ADD COLUMN newFilePath TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE file_changes ADD COLUMN previousHash TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE file_changes ADD COLUMN newHash TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE file_changes ADD COLUMN diffText TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE file_changes ADD COLUMN addedLines INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE file_changes ADD COLUMN removedLines INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE file_changes ADD COLUMN modifiedLines INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS terminal_history (
                        id TEXT NOT NULL PRIMARY KEY,
                        terminalSessionId TEXT NOT NULL,
                        projectId TEXT,
                        commandText TEXT NOT NULL,
                        workingDirectory TEXT NOT NULL,
                        startedAt INTEGER NOT NULL,
                        completedAt INTEGER,
                        exitCode INTEGER,
                        status TEXT NOT NULL,
                        riskLevel TEXT NOT NULL,
                        commandCategory TEXT NOT NULL,
                        approvalRequired INTEGER NOT NULL,
                        approvalDecision TEXT,
                        outputSummary TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "UPDATE permission_rules SET decision = 'ALLOW_ONCE' WHERE id = 'global_exec' AND decision = 'DENY'"
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN authHeaderPreview TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN allowLocalNetwork INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN protocolVersion TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN serverNameRemote TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN serverVersion TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN capabilitiesJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN discoveredToolsJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN discoveredResourcesJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN discoveredPromptsJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN toolPermissionsJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN lastError TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN lastConnectedAt INTEGER DEFAULT NULL")

                db.execSQL("ALTER TABLE custom_commands ADD COLUMN placeholderHint TEXT NOT NULL DEFAULT '{{input}}'")
                db.execSQL("ALTER TABLE custom_commands ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE skills ADD COLUMN sourceFormat TEXT NOT NULL DEFAULT 'PLAIN'")
                db.execSQL("ALTER TABLE skills ADD COLUMN rawMarkdown TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE skills ADD COLUMN priority INTEGER NOT NULL DEFAULT 50")
                db.execSQL("ALTER TABLE skills ADD COLUMN triggersJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE skills ADD COLUMN tokenBudgetChars INTEGER NOT NULL DEFAULT 2400")
                db.execSQL("ALTER TABLE skills ADD COLUMN isValid INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE skills ADD COLUMN validationError TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE skills ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS background_tasks (
                        id TEXT NOT NULL PRIMARY KEY,
                        sessionId TEXT NOT NULL,
                        projectId TEXT,
                        taskId TEXT,
                        title TEXT NOT NULL,
                        executionKind TEXT NOT NULL,
                        status TEXT NOT NULL,
                        progressText TEXT NOT NULL,
                        iteration INTEGER NOT NULL,
                        maxIterations INTEGER NOT NULL,
                        errorMessage TEXT,
                        workRequestId TEXT,
                        createdAt INTEGER NOT NULL,
                        startedAt INTEGER,
                        completedAt INTEGER,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS github_accounts (
                        id TEXT NOT NULL PRIMARY KEY,
                        login TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        email TEXT NOT NULL,
                        avatarUrl TEXT NOT NULL,
                        profileUrl TEXT NOT NULL,
                        authMethod TEXT NOT NULL,
                        scopesCsv TEXT NOT NULL,
                        clientId TEXT NOT NULL,
                        maskedTokenPreview TEXT NOT NULL,
                        tokenExpiresAt INTEGER,
                        isConnected INTEGER NOT NULL,
                        statusMessage TEXT NOT NULL,
                        lastVerifiedAt INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS github_repositories (
                        id TEXT NOT NULL PRIMARY KEY,
                        numericId INTEGER NOT NULL,
                        owner TEXT NOT NULL,
                        name TEXT NOT NULL,
                        fullName TEXT NOT NULL,
                        description TEXT NOT NULL,
                        homepageUrl TEXT NOT NULL,
                        defaultBranch TEXT NOT NULL,
                        isPrivate INTEGER NOT NULL,
                        isFork INTEGER NOT NULL,
                        isArchived INTEGER NOT NULL,
                        language TEXT NOT NULL,
                        topicsCsv TEXT NOT NULL,
                        stargazersCount INTEGER NOT NULL,
                        openIssuesCount INTEGER NOT NULL,
                        canAdmin INTEGER NOT NULL,
                        canPush INTEGER NOT NULL,
                        canPull INTEGER NOT NULL,
                        ownerType TEXT NOT NULL,
                        htmlUrl TEXT NOT NULL,
                        updatedAtIso TEXT NOT NULL,
                        syncedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS github_branches (
                        id TEXT NOT NULL PRIMARY KEY,
                        repoFullName TEXT NOT NULL,
                        name TEXT NOT NULL,
                        commitSha TEXT NOT NULL,
                        isProtected INTEGER NOT NULL,
                        isDefault INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS github_operation_history (
                        id TEXT NOT NULL PRIMARY KEY,
                        accountLogin TEXT NOT NULL,
                        repoFullName TEXT NOT NULL,
                        branch TEXT NOT NULL,
                        category TEXT NOT NULL,
                        operationName TEXT NOT NULL,
                        targetResource TEXT NOT NULL,
                        summary TEXT NOT NULL,
                        riskLevel TEXT NOT NULL,
                        approvalStatus TEXT NOT NULL,
                        executionStatus TEXT NOT NULL,
                        errorMessage TEXT,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS github_permissions (
                        id TEXT NOT NULL PRIMARY KEY,
                        category TEXT NOT NULL,
                        scope TEXT NOT NULL,
                        decision TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL("CREATE INDEX IF NOT EXISTS index_github_repositories_fullName ON github_repositories(fullName)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_github_repositories_owner ON github_repositories(owner)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_github_branches_repoFullName ON github_branches(repoFullName)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_github_operation_history_createdAt ON github_operation_history(createdAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_github_operation_history_repoFullName ON github_operation_history(repoFullName)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_github_permissions_scope ON github_permissions(scope)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN fileCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN lastIndexedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN templateType TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS agent_tasks")
                db.execSQL("DROP TABLE IF EXISTS file_changes")
            }
        }

        fun getInstance(context: Context): AtonDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): AtonDatabase {
            return Room.databaseBuilder(
                context,
                AtonDatabase::class.java,
                "aton_code.db"
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10
                )
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            INSTANCE?.let { seedDefaults(it) }
                        }
                    }
                })
                .build()
        }

        suspend fun seedDefaults(db: AtonDatabase) {
            val defaultProviders = listOf(
                ProviderEntity("anthropic", "Anthropic", "Frontier", "https://api.anthropic.com", ApiProtocol.ANTHROPIC_MESSAGES.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("openai", "OpenAI", "Frontier", "https://api.openai.com/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("gemini", "Google Gemini", "Frontier", "https://generativelanguage.googleapis.com", ApiProtocol.GOOGLE_GEMINI.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("openrouter", "OpenRouter", "Aggregator", "https://openrouter.ai/api/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("groq", "Groq", "Fast Inference", "https://api.groq.com/openai/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("deepseek", "DeepSeek", "Frontier", "https://api.deepseek.com/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("mistral", "Mistral", "Frontier", "https://api.mistral.ai/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("xai", "xAI", "Frontier", "https://api.x.ai/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("together", "Together AI", "Inference", "https://api.together.xyz/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("cerebras", "Cerebras", "Fast Inference", "https://api.cerebras.ai/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("fireworks", "Fireworks AI", "Inference", "https://api.fireworks.ai/inference/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true),
                ProviderEntity("perplexity", "Perplexity", "Search AI", "https://api.perplexity.ai", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = false, supportsStreaming = true, supportsToolCalling = false, capabilitiesNotes = "No /models discovery endpoint; manual model entry required (e.g. sonar, sonar-pro). Tool calling is not generally supported."),
                ProviderEntity("huggingface", "Hugging Face Inference", "Inference", "https://router.huggingface.co/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true, capabilitiesNotes = "OpenAI-compatible router. Tool calling and discovery depend on the selected upstream model/provider."),
                ProviderEntity("ollama", "Ollama", "Local Server", "http://127.0.0.1:11434", ApiProtocol.OLLAMA_LOCAL.name, isLocal = true, allowInsecureHttp = true, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true, capabilitiesNotes = "Local HTTP endpoint allowed for trusted loopback/LAN Ollama servers."),
                ProviderEntity("lmstudio", "LM Studio", "Local Server", "http://127.0.0.1:1234/v1", ApiProtocol.OPENAI_CHAT_COMPLETIONS.name, isLocal = true, allowInsecureHttp = true, supportsModelDiscovery = true, supportsStreaming = true, supportsToolCalling = true, capabilitiesNotes = "Local HTTP endpoint allowed for trusted loopback/LAN LM Studio servers.")
            )
            if (db.providerDao().count() == 0) {
                db.providerDao().insertAllIgnore(defaultProviders)
            }

            val defaultCommands = listOf(
                CustomCommandEntity("cmd_fix", "/fix", "Diagnose and repair bugs or failing logic", "Inspect the relevant files, pinpoint the root cause, and propose or apply a minimal verified fix."),
                CustomCommandEntity("cmd_explain", "/explain", "Explain architecture, symbols, or control flow", "Analyze the selected code or project structure and explain how it works clearly."),
                CustomCommandEntity("cmd_refactor", "/refactor", "Clean up and modularize code safely", "Refactor the target code for readability and maintainability without altering behavior."),
                CustomCommandEntity("cmd_review", "/review", "Audit code for bugs, edge cases, and security", "Perform a thorough code review focusing on correctness, edge cases, and security."),
                CustomCommandEntity("cmd_test", "/test", "Design or add unit tests", "Identify untested paths and write clean unit tests for the module."),
                CustomCommandEntity("cmd_build", "/build", "Implement a new feature end-to-end", "Design and implement the requested feature cleanly across affected files."),
                CustomCommandEntity("cmd_debug", "/debug", "Trace errors and stack traces", "Analyze symptoms, inspect related logs/code, and trace the underlying failure.")
            )
            db.customCommandDao().insertAllIgnore(defaultCommands)

            // Seed default conservative global permission rules
            val defaultRules = listOf(
                PermissionRuleEntity("global_read", PermissionCategory.READ_FILES.name, "GLOBAL", PermissionDecision.ALWAYS_ALLOW.name),
                PermissionRuleEntity("global_search", PermissionCategory.SEARCH_FILES.name, "GLOBAL", PermissionDecision.ALWAYS_ALLOW.name),
                PermissionRuleEntity("global_create", PermissionCategory.CREATE_FILES.name, "GLOBAL", PermissionDecision.ALLOW_ONCE.name),
                PermissionRuleEntity("global_edit", PermissionCategory.EDIT_FILES.name, "GLOBAL", PermissionDecision.ALLOW_ONCE.name),
                PermissionRuleEntity("global_write", PermissionCategory.WRITE_FILES.name, "GLOBAL", PermissionDecision.ALLOW_ONCE.name),
                PermissionRuleEntity("global_rename", PermissionCategory.RENAME_FILES.name, "GLOBAL", PermissionDecision.ALLOW_ONCE.name),
                PermissionRuleEntity("global_delete", PermissionCategory.DELETE_FILES.name, "GLOBAL", PermissionDecision.ALLOW_ONCE.name),
                PermissionRuleEntity("global_exec", PermissionCategory.EXECUTE_COMMANDS.name, "GLOBAL", PermissionDecision.ALLOW_ONCE.name),
                PermissionRuleEntity("global_ext", PermissionCategory.EXTERNAL_FILES.name, "GLOBAL", PermissionDecision.DENY.name),
                PermissionRuleEntity("global_net", PermissionCategory.NETWORK_REQUESTS.name, "GLOBAL", PermissionDecision.ALLOW_ONCE.name),
                PermissionRuleEntity("global_mcp", PermissionCategory.MCP_TOOLS.name, "GLOBAL", PermissionDecision.ALLOW_ONCE.name),
                PermissionRuleEntity("global_gh_read", PermissionCategory.GITHUB_READ.name, "GLOBAL", PermissionDecision.ALWAYS_ALLOW.name),
                PermissionRuleEntity("global_gh_write", PermissionCategory.GITHUB_WRITE.name, "GLOBAL", PermissionDecision.ALLOW_ONCE.name),
                PermissionRuleEntity("global_gh_admin", PermissionCategory.GITHUB_ADMIN.name, "GLOBAL", PermissionDecision.ALLOW_ONCE.name)
            )
            db.permissionRuleDao().insertAllIgnore(defaultRules)
        }
    }
}
