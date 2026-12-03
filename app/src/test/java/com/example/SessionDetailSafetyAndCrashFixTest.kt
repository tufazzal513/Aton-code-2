package com.example

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.text.AnnotatedString
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.DatabaseConfiguration
import androidx.room.InvalidationTracker
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.atoncode.app.domain.model.ToolExecutionStatus
import com.atoncode.app.core.database.ApiKeyMetadataDao
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.database.BackgroundTaskDao
import com.atoncode.app.core.database.CustomCommandDao
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.GitHubAccountDao
import com.atoncode.app.core.database.GitHubBranchDao
import com.atoncode.app.core.database.GitHubOperationHistoryDao
import com.atoncode.app.core.database.GitHubPermissionDao
import com.atoncode.app.core.database.GitHubRepositoryDao
import com.atoncode.app.core.database.McpServerDao
import com.atoncode.app.core.database.MessageDao
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.database.ModelDao
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.PermissionRuleDao
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectDao
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ProviderConnectionDao
import com.atoncode.app.core.database.ProviderDao
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionDao
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.database.SkillDao
import com.atoncode.app.core.database.TerminalHistoryDao
import com.atoncode.app.core.database.ToolExecutionDao
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.security.SecureKeyStore
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.feature.chat.MarkdownBlock
import com.atoncode.app.feature.chat.MarkdownParser
import com.atoncode.app.feature.chat.SessionDetailUiState
import com.atoncode.app.feature.chat.SessionDetailViewModel
import com.atoncode.app.feature.chat.extractThinkingAndCleanContent
import com.atoncode.app.feature.editor.CodeLanguage
import com.atoncode.app.feature.editor.SyntaxHighlighter
import com.atoncode.app.feature.editor.SyntaxThemePalette
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class SessionDetailSafetyAndCrashFixTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class InMemoryChatStore {
        val sessions = MutableStateFlow<Map<String, SessionEntity>>(emptyMap())
        val messages = MutableStateFlow<List<MessageEntity>>(emptyList())
        val toolExecutions = MutableStateFlow<List<ToolExecutionEntity>>(emptyList())
        val projects = MutableStateFlow<Map<String, ProjectEntity>>(emptyMap())
        val providers = MutableStateFlow<List<ProviderEntity>>(emptyList())
        val apiKeys = MutableStateFlow<List<ApiKeyMetadataEntity>>(emptyList())
        val models = MutableStateFlow<List<ModelEntity>>(emptyList())
        val commands = MutableStateFlow<List<CustomCommandEntity>>(emptyList())
        val permissionRules = MutableStateFlow<List<PermissionRuleEntity>>(emptyList())

        var sessionFlowError: Throwable? = null
        var projectLookupError: Throwable? = null
        var deletedSessionIds = mutableListOf<String>()
    }

    private fun <T> emptyDaoProxy(clazz: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return Proxy.newProxyInstance(clazz.classLoader, arrayOf(clazz)) { _, method, _ ->
            when {
                method.returnType == Flow::class.java -> emptyFlow<Any>()
                method.returnType == List::class.java -> emptyList<Any>()
                method.returnType == Int::class.javaPrimitiveType -> 0
                method.returnType == Long::class.javaPrimitiveType -> 0L
                method.returnType == Boolean::class.javaPrimitiveType -> false
                else -> null
            }
        } as T
    }

    private fun createTestDatabase(store: InMemoryChatStore): AtonDatabase {
        val sessionDao = object : SessionDao by emptyDaoProxy(SessionDao::class.java) {
            override fun observeById(id: String): Flow<SessionEntity?> = flow {
                store.sessionFlowError?.let { throw it }
                store.sessions.map { it[id] }.collect { emit(it) }
            }

            override suspend fun getById(id: String): SessionEntity? = store.sessions.value[id]

            override suspend fun upsert(session: SessionEntity) {
                store.sessions.value = store.sessions.value + (session.id to session)
            }

            override suspend fun deleteById(id: String) {
                store.deletedSessionIds.add(id)
                store.sessions.value = store.sessions.value - id
            }
        }

        val messageDao = object : MessageDao by emptyDaoProxy(MessageDao::class.java) {
            override fun observeForSession(sessionId: String): Flow<List<MessageEntity>> =
                store.messages.map { list -> list.filter { it.sessionId == sessionId }.sortedBy { it.createdAt } }

            override suspend fun getForSession(sessionId: String): List<MessageEntity> =
                store.messages.value.filter { it.sessionId == sessionId }.sortedBy { it.createdAt }

            override suspend fun deleteForSession(sessionId: String) {
                store.messages.value = store.messages.value.filterNot { it.sessionId == sessionId }
            }
        }

        val toolExecutionDao = object : ToolExecutionDao by emptyDaoProxy(ToolExecutionDao::class.java) {
            override fun observeForSession(sessionId: String): Flow<List<ToolExecutionEntity>> =
                store.toolExecutions.map { list -> list.filter { it.sessionId == sessionId }.sortedBy { it.createdAt } }

            override suspend fun getForTask(taskId: String): List<ToolExecutionEntity> =
                store.toolExecutions.value.filter { it.taskId == taskId }.sortedBy { it.createdAt }

            override suspend fun deleteForSession(sessionId: String) {
                store.toolExecutions.value = store.toolExecutions.value.filterNot { it.sessionId == sessionId }
            }
        }

        val projectDao = object : ProjectDao by emptyDaoProxy(ProjectDao::class.java) {
            override suspend fun getById(id: String): ProjectEntity? {
                store.projectLookupError?.let { throw it }
                return store.projects.value[id]
            }

            override fun observeById(id: String): Flow<ProjectEntity?> =
                store.projects.map { it[id] }
        }

        val providerDao = object : ProviderDao by emptyDaoProxy(ProviderDao::class.java) {
            override fun observeAll(): Flow<List<ProviderEntity>> = store.providers
        }

        val apiKeyDao = object : ApiKeyMetadataDao by emptyDaoProxy(ApiKeyMetadataDao::class.java) {
            override fun observeAll(): Flow<List<ApiKeyMetadataEntity>> = store.apiKeys
        }

        val modelDao = object : ModelDao by emptyDaoProxy(ModelDao::class.java) {
            override fun observeAll(): Flow<List<ModelEntity>> = store.models
        }

        val commandDao = object : CustomCommandDao by emptyDaoProxy(CustomCommandDao::class.java) {
            override fun observeAll(): Flow<List<CustomCommandEntity>> = store.commands
        }

        val ruleDao = object : PermissionRuleDao by emptyDaoProxy(PermissionRuleDao::class.java) {
            override fun observeAll(): Flow<List<PermissionRuleEntity>> = store.permissionRules
        }

        val dummyOpenHelper = Proxy.newProxyInstance(
            SupportSQLiteOpenHelper::class.java.classLoader,
            arrayOf(SupportSQLiteOpenHelper::class.java)
        ) { _, _, _ -> null } as SupportSQLiteOpenHelper

        return object : AtonDatabase() {
            override fun sessionDao(): SessionDao = sessionDao
            override fun messageDao(): MessageDao = messageDao
            override fun projectDao(): ProjectDao = projectDao
            override fun providerDao(): ProviderDao = providerDao
            override fun apiKeyMetadataDao(): ApiKeyMetadataDao = apiKeyDao
            override fun modelDao(): ModelDao = modelDao
            override fun providerConnectionDao(): ProviderConnectionDao = emptyDaoProxy(ProviderConnectionDao::class.java)
            override fun toolExecutionDao(): ToolExecutionDao = toolExecutionDao
            override fun permissionRuleDao(): PermissionRuleDao = ruleDao
            override fun mcpServerDao(): McpServerDao = emptyDaoProxy(McpServerDao::class.java)
            override fun customCommandDao(): CustomCommandDao = commandDao
            override fun skillDao(): SkillDao = emptyDaoProxy(SkillDao::class.java)
            override fun terminalHistoryDao(): TerminalHistoryDao = emptyDaoProxy(TerminalHistoryDao::class.java)
            override fun backgroundTaskDao(): BackgroundTaskDao = emptyDaoProxy(BackgroundTaskDao::class.java)
            override fun githubAccountDao(): GitHubAccountDao = emptyDaoProxy(GitHubAccountDao::class.java)
            override fun githubRepositoryDao(): GitHubRepositoryDao = emptyDaoProxy(GitHubRepositoryDao::class.java)
            override fun githubBranchDao(): GitHubBranchDao = emptyDaoProxy(GitHubBranchDao::class.java)
            override fun githubOperationHistoryDao(): GitHubOperationHistoryDao = emptyDaoProxy(GitHubOperationHistoryDao::class.java)
            override fun githubPermissionDao(): GitHubPermissionDao = emptyDaoProxy(GitHubPermissionDao::class.java)

            @Suppress("OVERRIDE_DEPRECATION")
            override fun createOpenHelper(config: DatabaseConfiguration): SupportSQLiteOpenHelper = dummyOpenHelper
            override fun createInvalidationTracker(): InvalidationTracker =
                InvalidationTracker(this, emptyMap(), emptyMap(), "sessions")
            override fun clearAllTables() = Unit
        }
    }

    private fun TestScope.createViewModel(
        sessionId: String,
        store: InMemoryChatStore
    ): Pair<SessionDetailViewModel, MutableList<SessionDetailUiState>> {
        val db = createTestDatabase(store)
        val dummyContext: Context = ContextWrapper(null)
        val prefsFile = tempFolder.newFile("prefs_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { prefsFile }
        val prefsRepo = UserPreferencesRepository(dataStore)
        val repo = AtonRepository(
            db = db,
            keyStore = SecureKeyStore(null),
            fileManager = ProjectFileManager(dummyContext),
            appFilesDir = tempFolder.newFolder("files_${System.nanoTime()}"),
            appCacheDir = tempFolder.newFolder("cache_${System.nanoTime()}"),
            preferencesRepository = prefsRepo
        )
        val vm = SessionDetailViewModel(
            sessionId = sessionId,
            repository = repo,
            preferencesRepository = prefsRepo
        )
        val collected = mutableListOf<SessionDetailUiState>()
        backgroundScope.launch {
            vm.uiState.collect { collected.add(it) }
        }
        return vm to collected
    }

    @Test
    fun `loads session with no messages, empty content message, tool with no output, and consecutive tool calls without exception`() = runTest {
        val sessionId = "sess_edge"
        val store = InMemoryChatStore()
        store.sessions.value = mapOf(
            sessionId to SessionEntity(
                id = sessionId,
                title = "Edge Session",
                providerId = "openai",
                modelId = "gpt-test"
            )
        )

        val (vm, _) = createViewModel(sessionId, store)
        advanceUntilIdle()

        // 1. Session with NO messages and NO tool calls
        var state = vm.uiState.first { it.session?.id == sessionId }
        assertNull(state.sessionLoadError)
        assertTrue(state.messages.isEmpty())
        assertTrue(state.toolExecutions.isEmpty())

        // 2. Session with a message with EMPTY content
        store.messages.value = listOf(
            MessageEntity(
                id = "msg_empty",
                sessionId = sessionId,
                role = "assistant",
                content = "",
                status = MessageStatus.COMPLETED,
                createdAt = 100L
            )
        )
        advanceUntilIdle()
        state = vm.uiState.first { it.messages.size == 1 }
        assertNull(state.sessionLoadError)
        assertEquals("", state.messages.first().content)

        // 3. Session with a tool execution with NO output
        store.toolExecutions.value = listOf(
            ToolExecutionEntity(
                id = "tool_no_out",
                sessionId = sessionId,
                messageId = "msg_empty",
                toolName = "read_file",
                argumentsJson = """{"path":"README.md"}""",
                resultText = "",
                status = ToolExecutionStatus.COMPLETED.name,
                createdAt = 150L
            )
        )
        advanceUntilIdle()
        state = vm.uiState.first { it.toolExecutions.size == 1 }
        assertNull(state.sessionLoadError)
        assertEquals("", state.toolExecutions.first().resultText)

        // 4. Consecutive tool calls ONLY (messages cleared, multiple orphaned/consecutive tool executions)
        store.messages.value = emptyList()
        store.toolExecutions.value = listOf(
            ToolExecutionEntity(
                id = "tool_1",
                sessionId = sessionId,
                messageId = "",
                toolName = "list_files",
                argumentsJson = "{}",
                resultText = "",
                status = ToolExecutionStatus.COMPLETED.name,
                createdAt = 200L
            ),
            ToolExecutionEntity(
                id = "tool_2",
                sessionId = sessionId,
                messageId = "missing_msg",
                toolName = "read_file",
                argumentsJson = """{"path":"a.kt"}""",
                resultText = "",
                status = ToolExecutionStatus.COMPLETED.name,
                createdAt = 210L
            ),
            ToolExecutionEntity(
                id = "tool_3",
                sessionId = sessionId,
                messageId = "missing_msg_2",
                toolName = "run_command",
                argumentsJson = """{"command":"echo ok"}""",
                resultText = "ok",
                status = ToolExecutionStatus.COMPLETED.name,
                createdAt = 220L
            )
        )
        advanceUntilIdle()
        state = vm.uiState.first { it.messages.isEmpty() && it.toolExecutions.size == 3 }
        assertNull(state.sessionLoadError)
        assertEquals(3, state.toolExecutions.size)
    }

    @Test
    fun `session load flow error exposes inline error state and supports retry and delete without crashing`() = runTest {
        val sessionId = "sess_broken"
        val store = InMemoryChatStore()
        store.sessionFlowError = IllegalStateException("Corrupted Room row")

        val (vm, _) = createViewModel(sessionId, store)
        advanceUntilIdle()

        val errorState = vm.uiState.first { it.sessionLoadError != null }
        assertEquals("Could not load this session", errorState.sessionLoadError)

        // Fix the backing error and retry
        store.sessionFlowError = null
        store.sessions.value = mapOf(
            sessionId to SessionEntity(
                id = sessionId,
                title = "Recovered Session",
                providerId = "openai",
                modelId = "gpt-test"
            )
        )
        vm.retryLoadSession()
        advanceUntilIdle()

        val recovered = vm.uiState.first { it.sessionLoadError == null && it.session?.id == sessionId }
        assertNotNull(recovered.session)
        assertEquals("Recovered Session", recovered.session?.title)

        // Deleting the session works cleanly
        val deletedSignal = CompletableDeferred<Unit>()
        vm.deleteSession { deletedSignal.complete(Unit) }
        repeat(100) {
            advanceUntilIdle()
            if (deletedSignal.isCompleted) return@repeat
            Thread.sleep(20)
        }
        assertTrue(
            "Expected deleteSession onDeleted callback (snackbar=${vm.uiState.value.snackbarEvent})",
            deletedSignal.isCompleted
        )
        assertTrue(store.deletedSessionIds.contains(sessionId))
    }

    @Test
    fun `refreshTermuxOnResume never throws even if project lookup fails`() = runTest {
        val sessionId = "sess_termux_err"
        val store = InMemoryChatStore()
        store.sessions.value = mapOf(
            sessionId to SessionEntity(
                id = sessionId,
                title = "Termux Err Session",
                projectId = "proj_bad",
                providerId = "openai",
                modelId = "gpt-test"
            )
        )
        store.projectLookupError = RuntimeException("Database locked during resume")

        val (vm, _) = createViewModel(sessionId, store)
        advanceUntilIdle()

        vm.refreshTermuxOnResume()
        advanceUntilIdle()

        val state = vm.uiState.first { it.session?.id == sessionId }
        assertNull(state.sessionLoadError)
    }

    @Test
    fun `markdown parser, thinking extractor, and syntax highlighter handle empty, unclosed fences, and giant strings safely`() {
        // Empty text
        assertTrue(MarkdownParser.parseBlocks("").isEmpty())
        assertTrue(MarkdownParser.parseInline("").isEmpty())
        assertEquals("" to "", extractThinkingAndCleanContent(""))
        assertEquals(
            AnnotatedString(""),
            SyntaxHighlighter.highlight("", CodeLanguage.KOTLIN, SyntaxThemePalette.forDarkMode(true))
        )

        // Unclosed code fence
        val unclosedBlocks = MarkdownParser.parseBlocks("```kotlin\nfun hello() {\n  println(\"unclosed")
        assertEquals(1, unclosedBlocks.size)
        assertTrue(unclosedBlocks.first() is MarkdownBlock.CodeFence)
        assertEquals(false, (unclosedBlocks.first() as MarkdownBlock.CodeFence).isClosed)

        // Pathological long single quoted string (previously triggered StackOverflowError in Regex)
        val giantQuotedCode = "val s = \"" + "a".repeat(12_000) + "\\n" + "b".repeat(12_000) + "\""
        val highlightedLong = SyntaxHighlighter.highlight(
            giantQuotedCode,
            CodeLanguage.KOTLIN,
            SyntaxThemePalette.forDarkMode(true)
        )
        assertEquals(giantQuotedCode, highlightedLong.text)

        // Unclosed quote & unclosed block comment
        val unclosedSyntax = "/* unclosed comment\nval x = \"unclosed string\n<!-- html"
        assertEquals(
            unclosedSyntax,
            SyntaxHighlighter.highlight(unclosedSyntax, CodeLanguage.HTML, SyntaxThemePalette.forDarkMode(false)).text
        )

        // Giant <think> block and unclosed <think>
        val giantThink = "<think>" + "reasoning ".repeat(3_000) + "</think>\nFinal answer"
        val (thinking, clean) = extractThinkingAndCleanContent(giantThink)
        assertTrue(thinking.startsWith("reasoning"))
        assertEquals("Final answer", clean)

        val unclosedThink = "<think>partial reasoning without close"
        assertEquals("" to unclosedThink, extractThinkingAndCleanContent(unclosedThink))

        // Extreme markdown > 80k chars
        val giantMd = "# Title\n\n" + "word ".repeat(20_000)
        val giantBlocks = MarkdownParser.parseBlocks(giantMd)
        assertTrue(giantBlocks.isNotEmpty())
    }
}
