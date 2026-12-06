package com.atoncode.app.data.repository

import android.net.Uri
import com.atoncode.app.core.agent.AgentRunManager
import com.atoncode.app.core.agent.RoomAgentStore
import com.atoncode.app.core.agent.TermuxAgentGateway
import com.atoncode.app.core.ai.ApiKeySelectionManager
import com.atoncode.app.core.ai.ChatImageAttachment
import com.atoncode.app.core.ai.DiscoveredModel
import com.atoncode.app.core.ai.ProviderAdapterRegistry
import com.atoncode.app.core.ai.ProviderCatalog
import com.atoncode.app.core.ai.ProviderConnectionResult
import com.atoncode.app.core.ai.ProviderError
import com.atoncode.app.core.ai.ProviderErrorType
import com.atoncode.app.core.ai.ProviderException
import com.atoncode.app.core.ai.ProviderValidator
import com.atoncode.app.core.background.BackgroundExecutionCoordinator
import com.atoncode.app.core.background.BackgroundPlatformBridge
import com.atoncode.app.core.commands.CustomCommandExecutor
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.database.BackgroundTaskEntity
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.McpServerEntity
import com.atoncode.app.core.database.MessageEntity
import com.atoncode.app.core.database.MessageStatus
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SessionEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.database.TerminalHistoryEntity
import com.atoncode.app.core.database.ToolExecutionEntity
import com.atoncode.app.core.files.LocalDirectoryFileStore
import com.atoncode.app.core.files.ProjectConfigLoader
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.files.ProjectLoadedConfig
import com.atoncode.app.core.files.ProjectPathResolver
import com.atoncode.app.core.files.ProjectStorageOperations
import com.atoncode.app.core.files.SafProjectStorageBackend
import com.atoncode.app.core.mcp.McpServerManager
import com.atoncode.app.core.mcp.McpServerRepository
import com.atoncode.app.core.search.WebSearchRepository
import com.atoncode.app.core.security.SecureKeyStore
import com.atoncode.app.core.skills.SkillRepository
import com.atoncode.app.core.terminal.AndroidShellBackend
import com.atoncode.app.core.terminal.RoomTerminalHistoryStore
import com.atoncode.app.core.terminal.TerminalBackend
import com.atoncode.app.core.terminal.TerminalEngine
import com.atoncode.app.core.terminal.TerminalEngineConfig
import com.atoncode.app.core.terminal.TerminalHistoryRepository
import com.atoncode.app.core.terminal.TerminalPermissionManager
import com.atoncode.app.core.terminal.TerminalProcessManager
import com.atoncode.app.core.terminal.TerminalSessionManager
import com.atoncode.app.core.termux.TermuxAccessLevel
import com.atoncode.app.core.termux.TermuxBridge
import com.atoncode.app.core.termux.TermuxEnvironmentStatus
import com.atoncode.app.core.termux.TermuxReleaseCheckResult
import com.atoncode.app.core.termux.TermuxRunResult
import com.atoncode.app.core.termux.TermuxStatus
import com.atoncode.app.data.preferences.FallbackModelTarget
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.ContextStrategy
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID

sealed interface TermuxChatEvent {
    val sessionId: String
    val eventId: String

    data class GuidedConnect(
        override val sessionId: String,
        val status: TermuxEnvironmentStatus,
        override val eventId: String = UUID.randomUUID().toString()
    ) : TermuxChatEvent

    data class InteractiveCommand(
        override val sessionId: String,
        val command: String,
        val workDir: String?,
        override val eventId: String = UUID.randomUUID().toString()
    ) : TermuxChatEvent

    data class UpdateCheck(
        override val sessionId: String,
        val release: TermuxReleaseCheckResult,
        override val eventId: String = UUID.randomUUID().toString()
    ) : TermuxChatEvent
}

data class TermuxRuntimeState(
    val status: TermuxEnvironmentStatus? = null,
    val isChecking: Boolean = false,
    val lastError: String = ""
)

data class WorkspaceStorageStatus(
    val hasAllFilesAccess: Boolean = true,
    val workspaceRootPath: String = ProjectPathResolver.DEFAULT_WORKSPACE_ROOT_PATH,
    val fallbackProjectsPath: String = "",
    val isWorkspaceReady: Boolean = true,
    val workspaceCreationError: String? = null,
    val availableSpaceBytes: Long = 0L,
    val usedSpaceBytes: Long = 0L,
    val projectFolderCount: Int = 0,
    val legacyFolderExists: Boolean = false,
    val legacyProjectNames: List<String> = emptyList(),
    val legacyFolderPath: String = ProjectPathResolver.LEGACY_WORKSPACE_ROOT_PATH
) {
    val isLimitedStorageMode: Boolean get() = !hasAllFilesAccess
}

data class ImportProjectOutcome(
    val project: ProjectEntity,
    val filesCopied: Int,
    val totalBytes: Long,
    val alreadyInWorkspace: Boolean
)

class AtonRepository(
    private val db: AtonDatabase,
    private val keyStore: SecureKeyStore,
    private val fileManager: ProjectFileManager,
    private val adapterRegistry: ProviderAdapterRegistry = ProviderAdapterRegistry(),
    private val keySelectionManager: ApiKeySelectionManager = ApiKeySelectionManager(),
    appFilesDir: File = File(System.getProperty("java.io.tmpdir") ?: "/tmp", "aton_files"),
    appCacheDir: File = File(System.getProperty("java.io.tmpdir") ?: "/tmp", "aton_cache"),
    terminalBackend: TerminalBackend = AndroidShellBackend(),
    terminalConfigProvider: suspend () -> TerminalEngineConfig = { TerminalEngineConfig() },
    private val preferencesRepository: UserPreferencesRepository? = null,
    backgroundPlatformBridge: BackgroundPlatformBridge? = null,
    val termuxBridge: TermuxBridge? = null
) {
    val chatRepository: ChatRepository = ChatRepository(
        db = db,
        secretRetriever = { keyId -> keyStore.retrieveSecret(keyId) },
        adapterRegistry = adapterRegistry,
        keySelectionManager = keySelectionManager,
        preferencesRepository = preferencesRepository
    )

    val terminalHistoryStore: RoomTerminalHistoryStore = RoomTerminalHistoryStore(db)
    val terminalHistoryRepository: TerminalHistoryRepository = TerminalHistoryRepository(terminalHistoryStore)
    val terminalPermissionManager: TerminalPermissionManager = TerminalPermissionManager(
        rulesProvider = { terminalHistoryStore.getPermissionRules() },
        ruleSaver = { terminalHistoryStore.upsertPermissionRule(it) }
    )
    val terminalProcessManager: TerminalProcessManager = TerminalProcessManager()
    val terminalSessionManager: TerminalSessionManager = TerminalSessionManager()
    val terminalEngine: TerminalEngine = TerminalEngine(
        appFilesDir = appFilesDir,
        appCacheDir = appCacheDir,
        backend = terminalBackend,
        permissionManager = terminalPermissionManager,
        processManager = terminalProcessManager,
        historyRepository = terminalHistoryRepository,
        historyStore = terminalHistoryStore,
        sessionManager = terminalSessionManager,
        configProvider = terminalConfigProvider
    )

    val skillRepository: SkillRepository = SkillRepository(db.skillDao())
    val customCommandExecutor: CustomCommandExecutor = CustomCommandExecutor(db.customCommandDao())
    val mcpServerRepository: McpServerRepository = McpServerRepository(db.mcpServerDao(), keyStore)
    val mcpServerManager: McpServerManager = McpServerManager(
        repository = mcpServerRepository,
        reservedBuiltInToolNames = { agentRunManager.toolRegistry.builtInToolNames() }
    )
    val webSearchRepository: WebSearchRepository? = preferencesRepository?.let {
        WebSearchRepository(preferencesRepository = it, keyStore = keyStore)
    }
    val backgroundCoordinator: BackgroundExecutionCoordinator? = backgroundPlatformBridge?.let { bridge ->
        BackgroundExecutionCoordinator(
            dao = db.backgroundTaskDao(),
            platformBridge = bridge,
            onCancelSessionRequested = { sessionId -> agentRunManager.stopAgent(sessionId) }
        )
    }

    val gitHubRepository: com.atoncode.app.core.github.GitHubRepository =
        com.atoncode.app.core.github.GitHubRepository(
            db = db,
            keyStore = keyStore,
            preferencesRepository = preferencesRepository
        )

    private val _termuxChatEvents = MutableStateFlow<Map<String, TermuxChatEvent>>(emptyMap())

    fun observeTermuxChatEvent(sessionId: String): Flow<TermuxChatEvent?> =
        _termuxChatEvents.map { it[sessionId] }

    fun postTermuxChatEvent(event: TermuxChatEvent) {
        _termuxChatEvents.update { it + (event.sessionId to event) }
    }

    fun dismissTermuxChatEvent(sessionId: String) {
        _termuxChatEvents.update { it - sessionId }
    }

    private val _termuxRuntimeState = MutableStateFlow(TermuxRuntimeState())
    val termuxRuntimeState: StateFlow<TermuxRuntimeState> = _termuxRuntimeState.asStateFlow()

    private val _workspaceStorageStatus = MutableStateFlow(WorkspaceStorageStatus())
    val workspaceStorageStatus: StateFlow<WorkspaceStorageStatus> = _workspaceStorageStatus.asStateFlow()

    suspend fun refreshWorkspaceStorageStatus(): WorkspaceStorageStatus = withContext(Dispatchers.IO) {
        val hasAllFiles = runCatching { fileManager.hasAllFilesAccess() }.getOrDefault(false)
        val fallbackPath = runCatching { fileManager.fallbackProjectsRoot().absolutePath }.getOrDefault("")
        val ensureResult = runCatching { fileManager.ensureDefaultWorkspacesRoot() }.getOrElse { err ->
            com.atoncode.app.core.files.WorkspaceRootEnsureResult(
                directory = File(ProjectPathResolver.DEFAULT_WORKSPACE_ROOT_PATH),
                isReady = false,
                errorMessage = err.message ?: "Unable to initialize workspace root."
            )
        }
        val diskStats = if (ensureResult.isReady) {
            com.atoncode.app.core.files.ProjectWorkspaceManager.computeDirectoryStats(ensureResult.directory)
        } else {
            com.atoncode.app.core.files.WorkspaceDiskStats(0L, 0)
        }
        val availBytes = runCatching { fileManager.getAvailableSpaceBytes(ensureResult.directory) }.getOrDefault(0L)
        val legacyDir = runCatching { fileManager.legacyWorkspaceDirectory() }.getOrNull()
        val legacyProjects = if (hasAllFiles && legacyDir != null) {
            com.atoncode.app.core.files.ProjectWorkspaceManager.listLegacyProjects(legacyDir)
        } else {
            emptyList()
        }
        val hasLegacyLooseFiles = hasAllFiles && legacyDir != null &&
            legacyDir.exists() && legacyDir.isDirectory && legacyDir.canRead() &&
            legacyDir.listFiles().orEmpty().any { !it.name.startsWith(".") }

        val snapshot = WorkspaceStorageStatus(
            hasAllFilesAccess = hasAllFiles,
            workspaceRootPath = ensureResult.directory.absolutePath,
            fallbackProjectsPath = fallbackPath,
            isWorkspaceReady = ensureResult.isReady,
            workspaceCreationError = ensureResult.errorMessage,
            availableSpaceBytes = availBytes,
            usedSpaceBytes = diskStats.totalBytes,
            projectFolderCount = diskStats.subfolderCount,
            legacyFolderExists = legacyProjects.isNotEmpty() || hasLegacyLooseFiles,
            legacyProjectNames = legacyProjects.map { it.name },
            legacyFolderPath = legacyDir?.absolutePath ?: ProjectPathResolver.LEGACY_WORKSPACE_ROOT_PATH
        )
        _workspaceStorageStatus.value = snapshot
        snapshot
    }

    fun allFilesAccessIntent(): android.content.Intent = fileManager.buildAllFilesAccessIntent()

    fun allFilesAccessFallbackIntent(): android.content.Intent = fileManager.buildAllFilesAccessFallbackIntent()

    fun openWorkspaceFolderInFiles(path: String = _workspaceStorageStatus.value.workspaceRootPath): Result<Unit> =
        fileManager.openFolderInSystemFiles(path)

    suspend fun refreshTermuxStatus(
        workDir: String? = null,
        probe: Boolean = true
    ): TermuxEnvironmentStatus? = withContext(Dispatchers.IO) {
        val bridge = termuxBridge ?: return@withContext null
        _termuxRuntimeState.update { it.copy(isChecking = true) }
        try {
            val resolvedWorkDir = ProjectPathResolver.resolveTermuxWorkDir(workDir, null).resolvedPath
            val status = bridge.status(workDir = resolvedWorkDir, probeExternalApps = probe)
            val errMsg = if (status.status == TermuxStatus.READY) "" else status.detailMessage
            preferencesRepository?.setTermuxStatusSnapshot(
                connected = status.status == TermuxStatus.READY,
                checkedAtMs = status.checkedAtMs,
                lastError = errMsg
            )
            _termuxRuntimeState.value = TermuxRuntimeState(
                status = status,
                isChecking = false,
                lastError = errMsg
            )
            status
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            val safeErr = t.message
                ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                ?: "Unable to verify Termux status."
            _termuxRuntimeState.update { prev ->
                prev.copy(isChecking = false, lastError = safeErr)
            }
            null
        }
    }

    suspend fun disconnectTermux() {
        termuxBridge?.clearVerifiedCache()
        preferencesRepository?.setTermuxStatusSnapshot(
            connected = false,
            checkedAtMs = 0L,
            lastError = ""
        )
        val refreshed = termuxBridge?.status(workDir = null, probeExternalApps = false)
        _termuxRuntimeState.value = TermuxRuntimeState(
            status = refreshed,
            isChecking = false,
            lastError = ""
        )
    }

    val termuxAgentGateway: TermuxAgentGateway? = termuxBridge?.let { bridge ->
        object : TermuxAgentGateway {
            override suspend fun checkStatus(workDir: String?, probe: Boolean): TermuxEnvironmentStatus {
                return refreshTermuxStatus(workDir, probe) ?: bridge.status(workDir, probe)
            }

            override suspend fun runCommand(
                command: String,
                workDir: String?,
                background: Boolean,
                timeoutSec: Int
            ): TermuxRunResult = bridge.run(
                command = command,
                workDir = workDir,
                background = background,
                timeoutSec = timeoutSec
            )

            override fun openTermux(): Result<Unit> = bridge.openTermux()

            override fun openTermuxWithCommand(command: String, workDir: String?): Result<Unit> =
                bridge.openTermuxWithCommand(command, workDir)

            override suspend fun checkAppUpdate(): TermuxReleaseCheckResult =
                bridge.checkForTermuxAppUpdate()

            override suspend fun currentPrefs(): Pair<TermuxAccessLevel, Boolean> {
                val prefs = preferencesRepository?.preferencesFlow?.first()
                return (prefs?.termuxAccessLevel ?: TermuxAccessLevel.READ_WRITE) to
                    (prefs?.termuxAgentEnabled ?: true)
            }

            override suspend fun appLanguage(): String {
                return preferencesRepository?.preferencesFlow?.first()?.appLanguage ?: "system"
            }

            override suspend fun permissionRules(): List<PermissionRuleEntity> {
                return db.permissionRuleDao().observeAll().first()
            }

            override suspend fun notifyGuidedConnect(sessionId: String, status: TermuxEnvironmentStatus) {
                postTermuxChatEvent(TermuxChatEvent.GuidedConnect(sessionId = sessionId, status = status))
            }

            override suspend fun notifyInteractiveCommand(sessionId: String, command: String, workDir: String?) {
                postTermuxChatEvent(
                    TermuxChatEvent.InteractiveCommand(
                        sessionId = sessionId,
                        command = command,
                        workDir = workDir
                    )
                )
            }

            override suspend fun notifyUpdateAvailable(sessionId: String, release: TermuxReleaseCheckResult) {
                postTermuxChatEvent(TermuxChatEvent.UpdateCheck(sessionId = sessionId, release = release))
            }

            override fun latestDiagnostics() = bridge.lastDiagnostics.value
        }
    }

    val agentRunManager: AgentRunManager = AgentRunManager(
        store = RoomAgentStore(db, preferencesRepository),
        secretRetriever = { keyId -> keyStore.retrieveSecret(keyId) },
        adapterRegistry = adapterRegistry,
        storageResolver = { projectId -> resolveProjectStorage(projectId) },
        keySelectionManager = keySelectionManager,
        // Wired so the agent gets the same terminal the user sees. It used to
        // be null, which silently left the agent without any command tool
        // unless the external Termux app happened to be installed.
        terminalEngine = terminalEngine,
        termuxGateway = termuxAgentGateway,
        skillRepository = skillRepository,
        webSearchRepository = webSearchRepository,
        mcpServerManager = mcpServerManager,
        backgroundCoordinator = backgroundCoordinator,
        backgroundPrefsProvider = {
            val prefs = preferencesRepository?.preferencesFlow?.first()
            if (prefs == null) true to true
            else prefs.backgroundWorkEnabled to prefs.backgroundNotificationsEnabled
        },
        gitHubRepository = gitHubRepository,
        projectRulesProvider = { projectId -> loadProjectConfig(projectId).permissionRules },
        projectSkillsProvider = { projectId -> loadProjectConfig(projectId).skills },
        projectCreator = { sessionId, name, template, description ->
            createProjectForChatSession(sessionId, name, template, description)
        },
        projectImporter = { sessionId, sourcePath, newName, skipGitObjects ->
            importProjectForChatSession(sessionId, sourcePath, newName, skipGitObjects)
        },
        workspaceRootProvider = {
            fileManager.defaultWorkspacesRoot().absolutePath
        },
        commandPrefsProvider = {
            val prefs = preferencesRepository?.preferencesFlow?.first()
            if (prefs == null) false to 60
            else prefs.autoApproveCommands to prefs.commandTimeoutSeconds
        },
        toolCallingModeProvider = { providerId, modelId ->
            val prefs = preferencesRepository?.preferencesFlow?.first()
            val key = UserPreferencesRepository.toolCallingModeKey(providerId, modelId)
            prefs?.toolCallingModeByModel?.get(key) ?: com.atoncode.app.domain.model.ToolCallingMode.AUTO
        },
        onToolCallingModeAutoSwitched = { providerId, modelId, mode ->
            preferencesRepository?.setToolCallingMode(providerId, modelId, mode)
        },
        aiResponseLanguageProvider = {
            preferencesRepository?.aiResponseLanguageFlow?.first()
                ?: com.atoncode.app.data.preferences.AiResponseLanguage.AUTO
        }
    )

    // Terminal History
    val terminalHistory: Flow<List<TerminalHistoryEntity>> = terminalHistoryRepository.history
    suspend fun clearTerminalHistory() = terminalHistoryRepository.clearAll()
    suspend fun deleteTerminalSessionHistory(terminalSessionId: String) =
        terminalHistoryRepository.deleteForSession(terminalSessionId)

    // Sessions
    val sessions: Flow<List<SessionEntity>> = db.sessionDao().observeAll()
    fun observeSession(id: String): Flow<SessionEntity?> = db.sessionDao().observeById(id)
    fun observeMessages(sessionId: String): Flow<List<MessageEntity>> = db.messageDao().observeForSession(sessionId)
    fun observeToolExecutions(sessionId: String): Flow<List<ToolExecutionEntity>> = db.toolExecutionDao().observeForSession(sessionId)

    suspend fun createSession(
        title: String,
        project: ProjectEntity?,
        providerId: String,
        modelId: String,
        agentMode: AgentMode,
        preferredApiKeyId: String? = null
    ): SessionEntity {
        val now = System.currentTimeMillis()
        val session = SessionEntity(
            id = UUID.randomUUID().toString(),
            title = title.ifBlank { project?.name ?: "Untitled Session" },
            projectId = project?.id,
            projectName = project?.name,
            providerId = providerId,
            modelId = modelId,
            preferredApiKeyId = preferredApiKeyId,
            agentMode = agentMode.name,
            lastActivitySummary = if (project != null) "Attached to ${project.name}" else "No project attached",
            createdAt = now,
            updatedAt = now
        )
        db.sessionDao().upsert(session)
        return session
    }

    suspend fun renameSession(sessionId: String, newTitle: String) {
        if (newTitle.isNotBlank()) {
            db.sessionDao().rename(sessionId, newTitle.trim())
        }
    }

    suspend fun updateSessionAgentMode(sessionId: String, mode: AgentMode) {
        db.sessionDao().updateAgentMode(sessionId, mode.name)
    }

    suspend fun updateSessionProviderModel(
        sessionId: String,
        providerId: String,
        modelId: String,
        preferredApiKeyId: String? = null
    ) {
        db.sessionDao().updateProviderModel(sessionId, providerId, modelId, preferredApiKeyId)
    }

    suspend fun deleteSession(sessionId: String) {
        agentRunManager.stopAgent(sessionId)
        db.toolExecutionDao().deleteForSession(sessionId)
        db.messageDao().deleteForSession(sessionId)
        db.sessionDao().deleteById(sessionId)
    }

    suspend fun clearAllSessions() {
        db.toolExecutionDao().clearAll()
        db.messageDao().clearAll()
        db.sessionDao().clearAll()
    }

    suspend fun insertChatMessage(
        sessionId: String,
        role: String,
        content: String,
        isError: Boolean = false
    ): MessageEntity {
        val now = System.currentTimeMillis()
        val msg = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = role,
            content = content,
            isError = isError,
            status = MessageStatus.COMPLETED,
            createdAt = now
        )
        db.messageDao().insert(msg)
        db.sessionDao().getById(sessionId)?.let { session ->
            db.sessionDao().upsert(session.copy(updatedAt = now))
        }
        return msg
    }

    suspend fun getProjectDisplayPath(projectId: String?): String? {
        if (projectId.isNullOrBlank()) return null
        val raw = db.projectDao().getById(projectId)?.displayPath?.takeIf { it.isNotBlank() } ?: return null
        return ProjectPathResolver.resolveAbsolutePath(raw) ?: raw
    }

    suspend fun appendUserMessageAndCheckProvider(
        sessionId: String,
        content: String,
        attachmentSummary: String? = null
    ) {
        streamSessionReply(
            sessionId = sessionId,
            content = content,
            attachmentSummary = attachmentSummary,
            autoFallbackEnabled = true
        ).collect { /* default consumer when called fire-and-forget */ }
    }

    fun streamSessionReply(
        sessionId: String,
        content: String,
        attachments: List<com.atoncode.app.core.ai.ChatImageAttachment> = emptyList(),
        attachmentSummary: String? = null,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: com.atoncode.app.domain.model.ContextStrategy = com.atoncode.app.domain.model.ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: com.atoncode.app.domain.model.ReasoningEffort = com.atoncode.app.domain.model.ReasoningEffort.AUTO
    ): Flow<SessionStreamUpdate> = chatRepository.sendMessage(
        sessionId = sessionId,
        content = content,
        attachments = attachments,
        attachmentSummary = attachmentSummary,
        autoFallbackEnabled = autoFallbackEnabled,
        maxHistoryMessages = maxHistoryMessages,
        contextStrategy = contextStrategy,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature,
        reasoningEffort = reasoningEffort
    )

    fun regenerateLastResponse(
        sessionId: String,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: com.atoncode.app.domain.model.ContextStrategy = com.atoncode.app.domain.model.ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: com.atoncode.app.domain.model.ReasoningEffort = com.atoncode.app.domain.model.ReasoningEffort.AUTO
    ): Flow<SessionStreamUpdate> = chatRepository.regenerateLastResponse(
        sessionId = sessionId,
        autoFallbackEnabled = autoFallbackEnabled,
        maxHistoryMessages = maxHistoryMessages,
        contextStrategy = contextStrategy,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature,
        reasoningEffort = reasoningEffort
    )

    fun retryFailedMessage(
        sessionId: String,
        failedMessageId: String,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: com.atoncode.app.domain.model.ContextStrategy = com.atoncode.app.domain.model.ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: com.atoncode.app.domain.model.ReasoningEffort = com.atoncode.app.domain.model.ReasoningEffort.AUTO
    ): Flow<SessionStreamUpdate> = chatRepository.retryFailedMessage(
        sessionId = sessionId,
        failedMessageId = failedMessageId,
        autoFallbackEnabled = autoFallbackEnabled,
        maxHistoryMessages = maxHistoryMessages,
        contextStrategy = contextStrategy,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature,
        reasoningEffort = reasoningEffort
    )

    fun continueAssistantMessage(
        sessionId: String,
        messageId: String,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: com.atoncode.app.domain.model.ContextStrategy = com.atoncode.app.domain.model.ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: com.atoncode.app.domain.model.ReasoningEffort = com.atoncode.app.domain.model.ReasoningEffort.AUTO
    ): Flow<SessionStreamUpdate> = chatRepository.continueAssistantMessage(
        sessionId = sessionId,
        messageId = messageId,
        autoFallbackEnabled = autoFallbackEnabled,
        maxHistoryMessages = maxHistoryMessages,
        contextStrategy = contextStrategy,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature,
        reasoningEffort = reasoningEffort
    )

    suspend fun deleteMessage(sessionId: String, messageId: String) {
        chatRepository.deleteMessage(sessionId, messageId)
    }

    suspend fun rewindAndUpdateUserMessage(
        sessionId: String,
        messageId: String,
        newContent: String
    ): Result<MessageEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val target = db.messageDao().getById(messageId)
                ?: error("Message not found.")
            require(target.sessionId == sessionId) { "Message does not belong to session." }
            val updated = target.copy(
                content = newContent.trim(),
                isError = false,
                status = MessageStatus.COMPLETED
            )
            db.messageDao().insert(updated)
            db.messageDao().deleteAfterTimestamp(sessionId, target.createdAt)
            db.toolExecutionDao().deleteAfterTimestamp(sessionId, target.createdAt)
            updated
        }
    }

    suspend fun summarizeOlderContext(
        sessionId: String,
        keepRecentCount: Int = 6,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f,
        reasoningEffort: com.atoncode.app.domain.model.ReasoningEffort =
            com.atoncode.app.domain.model.ReasoningEffort.AUTO
    ): Result<MessageEntity> {
        return chatRepository.summarizeOlderContext(sessionId, keepRecentCount, maxOutputTokens, temperature, reasoningEffort)
    }

    // Projects
    val projects: Flow<List<ProjectEntity>> = db.projectDao().observeAll()
    fun observeProject(projectId: String): Flow<ProjectEntity?> = db.projectDao().observeById(projectId)

    suspend fun inspectSafFolder(treeUri: Uri) = run {
        fileManager.takePersistablePermission(treeUri)
        fileManager.inspectFolder(treeUri)
    }

    suspend fun registerSafProject(
        treeUri: Uri,
        customName: String? = null,
        description: String = ""
    ): ProjectEntity {
        fileManager.takePersistablePermission(treeUri)
        val existing = db.projectDao().getByTreeUri(treeUri.toString())
        val folderName = customName?.trim()?.takeIf { it.isNotBlank() } ?: fileManager.getDisplayName(treeUri)
        val displayPath = fileManager.formatDisplayPath(treeUri)
        val now = System.currentTimeMillis()
        val entity = if (existing != null) {
            existing.copy(
                name = folderName,
                description = description.trim().ifBlank { existing.description },
                displayPath = displayPath,
                lastOpenedAt = now
            )
        } else {
            ProjectEntity(
                id = UUID.randomUUID().toString(),
                name = folderName,
                description = description.trim(),
                treeUri = treeUri.toString(),
                displayPath = displayPath,
                lastOpenedAt = now,
                createdAt = now
            )
        }
        db.projectDao().upsert(entity)
        return entity
    }

    suspend fun registerNamedProject(
        displayPath: String,
        customName: String,
        createReadme: Boolean = true
    ): ProjectEntity? {
        val rawTrimmed = displayPath.trim()
        val cleanPath = if (rawTrimmed.isBlank()) {
            ""
        } else {
            ProjectPathResolver.resolveAbsolutePath(rawTrimmed) ?: rawTrimmed
        }
        val cleanName = customName.trim().ifBlank {
            ProjectPathResolver.extractFolderName(cleanPath)
        }
        if (cleanPath.isBlank() && cleanName.isBlank()) return null

        val allExisting = db.projectDao().observeAll().first()
        val matched = allExisting.firstOrNull { project ->
            val existingNorm = ProjectPathResolver.resolveAbsolutePath(project.displayPath) ?: project.displayPath
            (cleanPath.isNotBlank() && existingNorm.equals(cleanPath, ignoreCase = true)) ||
                (cleanName.isNotBlank() && project.name.equals(cleanName, ignoreCase = true))
        }
        val now = System.currentTimeMillis()
        if (matched != null) {
            val existingNorm = ProjectPathResolver.resolveAbsolutePath(matched.displayPath) ?: matched.displayPath
            val updated = matched.copy(
                name = cleanName.ifBlank { matched.name },
                displayPath = cleanPath.ifBlank { existingNorm },
                lastOpenedAt = now
            )
            db.projectDao().upsert(updated)
            return updated
        }

        if (cleanPath.isBlank()) {
            return createLocalWorkspaceProject(name = cleanName, createReadme = createReadme)
        }

        val resolvedName = cleanName.ifBlank { "Project" }
        val resolvedPath = cleanPath
        val entity = ProjectEntity(
            id = UUID.randomUUID().toString(),
            name = resolvedName,
            description = "",
            treeUri = "",
            displayPath = resolvedPath,
            lastOpenedAt = now,
            createdAt = now
        )
        db.projectDao().upsert(entity)
        return entity
    }

    suspend fun addSessionCopyContextNote(
        sessionId: String,
        sourceFolder: String,
        whatToCopy: String
    ) {
        val cleanSource = sourceFolder.trim()
        if (cleanSource.isBlank()) return
        val scopeText = whatToCopy.trim().ifBlank { "everything (features, UI, and logic)" }
        db.messageDao().insert(
            MessageEntity(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                role = "system",
                content = "Copy from another project (read-only reference): $cleanSource\nScope: $scopeText",
                status = MessageStatus.COMPLETED,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateProjectMetadata(projectId: String, name: String, description: String) {
        val cleanName = name.trim()
        if (cleanName.isNotBlank()) {
            db.projectDao().updateMetadata(projectId, cleanName, description.trim())
        }
    }

    suspend fun regrantProjectUri(projectId: String, newTreeUri: Uri) {
        fileManager.takePersistablePermission(newTreeUri)
        db.projectDao().updateTreeUri(
            id = projectId,
            treeUri = newTreeUri.toString(),
            displayPath = fileManager.formatDisplayPath(newTreeUri)
        )
    }

    fun hasProjectPermission(treeUriString: String): Boolean {
        return runCatching { fileManager.hasPersistedPermission(Uri.parse(treeUriString)) }
            .getOrDefault(false)
    }

    private val _activeProjectId = MutableStateFlow<String?>(null)
    val activeProjectId: StateFlow<String?> = _activeProjectId.asStateFlow()

    private val _pendingComposerDrafts = MutableStateFlow<Map<String, String>>(emptyMap())
    val pendingComposerDrafts: StateFlow<Map<String, String>> = _pendingComposerDrafts.asStateFlow()

    fun markSessionProjectOpened(projectId: String?) {
        if (!projectId.isNullOrBlank()) {
            _activeProjectId.value = projectId
        }
    }

    fun queueComposerDraft(sessionId: String, draft: String) {
        if (sessionId.isBlank() || draft.isBlank()) return
        _pendingComposerDrafts.update { current ->
            val existing = current[sessionId].orEmpty()
            val combined = if (existing.isBlank()) draft else "$existing\n\n$draft"
            current + (sessionId to combined)
        }
    }

    fun consumeComposerDraft(sessionId: String): String? {
        val draft = _pendingComposerDrafts.value[sessionId] ?: return null
        _pendingComposerDrafts.update { it - sessionId }
        return draft
    }

    suspend fun resolveProjectStorage(projectId: String): ProjectStorageOperations? {
        val project = db.projectDao().getById(projectId) ?: return null
        val uri = project.treeUri.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { Uri.parse(raw) }.getOrNull()
        }
        if (uri != null && runCatching { fileManager.hasPersistedPermission(uri) }.getOrDefault(false)) {
            return SafProjectStorageBackend(fileManager, uri)
        }
        val normalizedPath = ProjectPathResolver.resolveAbsolutePath(project.displayPath)
        val localDir = normalizedPath?.let(::File)
        if (localDir != null && localDir.exists() && localDir.isDirectory && localDir.canRead()) {
            return LocalDirectoryFileStore(localDir)
        }
        return null
    }

    suspend fun loadProjectConfig(projectId: String?): ProjectLoadedConfig = withContext(Dispatchers.IO) {
        if (projectId.isNullOrBlank()) return@withContext ProjectLoadedConfig()
        val storage = resolveProjectStorage(projectId) ?: return@withContext ProjectLoadedConfig()
        ProjectConfigLoader.loadAll(storage)
    }

    fun observeSessionsForProject(projectId: String): Flow<List<SessionEntity>> =
        db.sessionDao().observeForProject(projectId)

    suspend fun createLocalWorkspaceProject(
        name: String,
        description: String = "",
        template: com.atoncode.app.core.files.ProjectTemplate = com.atoncode.app.core.files.ProjectTemplate.EMPTY,
        createReadme: Boolean = true
    ): ProjectEntity = withContext(Dispatchers.IO) {
        val rootDir = fileManager.defaultWorkspacesRoot()
        val dir = com.atoncode.app.core.files.ProjectWorkspaceManager.createLocalWorkspace(
            rootParentDir = rootDir,
            name = name,
            description = description,
            template = template,
            createReadme = createReadme
        ).getOrThrow()
        val now = System.currentTimeMillis()
        val entity = ProjectEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            description = description.trim(),
            treeUri = "",
            displayPath = dir.absolutePath,
            lastOpenedAt = now,
            createdAt = now,
            fileCount = 0,
            lastIndexedAt = 0L,
            templateType = template.name
        )
        db.projectDao().upsert(entity)
        // Background indexing
        indexProjectStats(entity.id)
        entity
    }

    suspend fun createProjectForChatSession(
        sessionId: String,
        name: String,
        templateName: String? = null,
        description: String? = null
    ): Result<com.atoncode.app.core.agent.CreatedProjectWorkspaceInfo> = runCatching {
        val trimmedName = name.trim()
        require(trimmedName.isNotEmpty()) { "Project name must not be blank." }
        val resolvedTemplate = templateName
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { raw ->
                com.atoncode.app.core.files.ProjectTemplate.entries.firstOrNull {
                    it.name.equals(raw, ignoreCase = true) ||
                        it.label.equals(raw, ignoreCase = true)
                }
            }
            ?: com.atoncode.app.core.files.ProjectTemplate.EMPTY
        val entity = createLocalWorkspaceProject(
            name = trimmedName,
            description = description?.trim().orEmpty(),
            template = resolvedTemplate,
            createReadme = true
        )
        db.sessionDao().updateProjectLink(
            id = sessionId,
            projectId = entity.id,
            projectName = entity.name,
            updatedAt = System.currentTimeMillis()
        )
        com.atoncode.app.core.agent.CreatedProjectWorkspaceInfo(
            projectId = entity.id,
            projectName = entity.name,
            projectDescription = entity.description,
            projectDisplayPath = entity.displayPath
        )
    }

    suspend fun importProjectFromPath(
        sourcePath: String,
        newName: String? = null,
        skipGitObjects: Boolean = false,
        sessionId: String? = null,
        onProgress: (com.atoncode.app.core.files.CopyProjectProgress) -> Unit = {}
    ): Result<ImportProjectOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedSource = ProjectPathResolver.resolveAbsolutePath(sourcePath)
                ?: throw IllegalArgumentException("Invalid source path: '$sourcePath'")
            val workspaceEnsure = fileManager.ensureDefaultWorkspacesRoot()
            if (!workspaceEnsure.isReady) {
                throw IllegalStateException(
                    workspaceEnsure.errorMessage ?: "Workspace folder '${workspaceEnsure.directory.absolutePath}' is not ready."
                )
            }
            val workspaceRoot = workspaceEnsure.directory
            val sourceFile = File(resolvedSource)
            if (!sourceFile.exists()) {
                throw IllegalStateException("Cannot access '$resolvedSource': not found.")
            }
            if (!sourceFile.canRead()) {
                throw SecurityException("Cannot access '$resolvedSource': permission denied. Grant All files access in Settings.")
            }

            // Inside-workspace short-circuit: never ask or duplicate if already inside AtonCodeProjects
            if (sourceFile.isDirectory &&
                ProjectPathResolver.isInsideWorkspace(resolvedSource, workspaceRoot.absolutePath)
            ) {
                val registered = registerNamedProject(
                    displayPath = sourceFile.canonicalPath,
                    customName = newName?.trim()?.takeIf { it.isNotEmpty() } ?: sourceFile.name,
                    createReadme = false
                ) ?: throw IllegalStateException("Unable to register existing workspace folder '${sourceFile.canonicalPath}'.")
                if (!sessionId.isNullOrBlank()) {
                    db.sessionDao().updateProjectLink(
                        id = sessionId,
                        projectId = registered.id,
                        projectName = registered.name,
                        updatedAt = System.currentTimeMillis()
                    )
                }
                indexProjectStats(registered.id)
                refreshWorkspaceStorageStatus()
                return@runCatching ImportProjectOutcome(
                    project = registered,
                    filesCopied = 0,
                    totalBytes = 0L,
                    alreadyInWorkspace = true
                )
            }

            val copyRes = com.atoncode.app.core.files.ProjectWorkspaceManager.copyProjectIntoWorkspace(
                sourceFile = sourceFile,
                workspaceRoot = workspaceRoot,
                requestedName = newName,
                skipGitObjects = skipGitObjects,
                onProgress = onProgress
            ).getOrThrow()

            val now = System.currentTimeMillis()
            val entity = ProjectEntity(
                id = UUID.randomUUID().toString(),
                name = copyRes.projectName,
                description = "Imported from $resolvedSource",
                treeUri = "",
                displayPath = copyRes.destinationDir.absolutePath,
                lastOpenedAt = now,
                createdAt = now,
                fileCount = copyRes.filesCopied,
                lastIndexedAt = now,
                templateType = "LOCAL_IMPORT"
            )
            db.projectDao().upsert(entity)
            if (!sessionId.isNullOrBlank()) {
                db.sessionDao().updateProjectLink(
                    id = sessionId,
                    projectId = entity.id,
                    projectName = entity.name,
                    updatedAt = now
                )
            }
            indexProjectStats(entity.id)
            refreshWorkspaceStorageStatus()
            ImportProjectOutcome(
                project = entity,
                filesCopied = copyRes.filesCopied,
                totalBytes = copyRes.totalBytes,
                alreadyInWorkspace = false
            )
        }
    }

    suspend fun importProjectForChatSession(
        sessionId: String,
        sourcePath: String,
        newName: String? = null,
        skipGitObjects: Boolean = false
    ): Result<com.atoncode.app.core.agent.ImportedProjectWorkspaceInfo> =
        importProjectFromPath(
            sourcePath = sourcePath,
            newName = newName,
            skipGitObjects = skipGitObjects,
            sessionId = sessionId
        ).map { outcome ->
            com.atoncode.app.core.agent.ImportedProjectWorkspaceInfo(
                projectId = outcome.project.id,
                projectName = outcome.project.name,
                projectDisplayPath = outcome.project.displayPath,
                filesCopied = outcome.filesCopied,
                alreadyInWorkspace = outcome.alreadyInWorkspace
            )
        }

    suspend fun migrateLegacyProjects(deleteOriginals: Boolean = false): Result<com.atoncode.app.core.files.LegacyMigrationResult> =
        withContext(Dispatchers.IO) {
            val legacyDir = fileManager.legacyWorkspaceDirectory()
            val targetEnsure = fileManager.ensureDefaultWorkspacesRoot()
            if (!targetEnsure.isReady) {
                return@withContext Result.failure(
                    IllegalStateException(targetEnsure.errorMessage ?: "Cannot prepare workspace root '${targetEnsure.directory.absolutePath}'.")
                )
            }
            val result = com.atoncode.app.core.files.ProjectWorkspaceManager.migrateLegacyProjects(
                legacyRoot = legacyDir,
                targetRoot = targetEnsure.directory,
                deleteOriginals = deleteOriginals
            )
            result.onSuccess { res ->
                val existingProjects = db.projectDao().observeAll().first()
                res.migrated.forEach { entry ->
                    val oldNorm = ProjectPathResolver.resolveAbsolutePath(entry.oldPath) ?: entry.oldPath
                    val matching = existingProjects.firstOrNull { proj ->
                        val projNorm = ProjectPathResolver.resolveAbsolutePath(proj.displayPath) ?: proj.displayPath
                        projNorm.equals(oldNorm, ignoreCase = true)
                    }
                    val now = System.currentTimeMillis()
                    if (matching != null) {
                        db.projectDao().upsert(
                            matching.copy(
                                displayPath = entry.destinationDir.absolutePath,
                                lastOpenedAt = now
                            )
                        )
                    } else {
                        registerNamedProject(
                            displayPath = entry.destinationDir.absolutePath,
                            customName = entry.projectName,
                            createReadme = false
                        )
                    }
                }
                refreshWorkspaceStorageStatus()
            }
            result
        }

    suspend fun rescanWorkspaceProjects(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val ensure = fileManager.ensureDefaultWorkspacesRoot()
            require(ensure.isReady) {
                ensure.errorMessage ?: "Cannot access workspace '${ensure.directory.absolutePath}'."
            }
            val root = ensure.directory
            val existing = db.projectDao().observeAll().first()
            val knownPaths = existing.mapNotNull { proj ->
                (ProjectPathResolver.resolveAbsolutePath(proj.displayPath) ?: proj.displayPath)
                    .trimEnd('/')
                    .takeIf { it.isNotEmpty() }
            }.toMutableSet()

            var addedCount = 0
            val subdirs = root.listFiles().orEmpty()
                .filter { it.isDirectory && !it.name.startsWith(".") }
                .sortedBy { it.name.lowercase() }
            for (dir in subdirs) {
                val abs = dir.absolutePath.trimEnd('/')
                if (knownPaths.none { it.equals(abs, ignoreCase = true) }) {
                    val created = registerNamedProject(
                        displayPath = abs,
                        customName = dir.name,
                        createReadme = false
                    )
                    if (created != null) {
                        knownPaths.add(abs)
                        addedCount++
                    }
                }
            }
            refreshWorkspaceStorageStatus()
            addedCount
        }
    }

    suspend fun importZipArchiveProject(
        zipInputStream: java.io.InputStream,
        customName: String,
        description: String = "",
        onProgress: (Int) -> Unit = {}
    ): ProjectEntity = withContext(Dispatchers.IO) {
        val ensure = fileManager.ensureDefaultWorkspacesRoot()
        require(ensure.isReady) {
            ensure.errorMessage ?: "Cannot access workspace '${ensure.directory.absolutePath}'."
        }
        val rootDir = ensure.directory
        val uniqueDirName = com.atoncode.app.core.files.ProjectWorkspaceManager.sanitizeUniqueDirectoryName(customName, rootDir)
        val targetDir = File(rootDir, uniqueDirName)
        val summary = com.atoncode.app.core.files.ProjectWorkspaceManager.extractZipSafe(
            zipInputStream = zipInputStream,
            destDir = targetDir,
            skipDirs = com.atoncode.app.core.files.ProjectWorkspaceManager.IMPORT_SKIP_DIRS,
            onProgress = onProgress
        ).getOrThrow()
        val now = System.currentTimeMillis()
        val entity = ProjectEntity(
            id = UUID.randomUUID().toString(),
            name = customName.trim().ifBlank { uniqueDirName },
            description = description.trim(),
            treeUri = "",
            displayPath = targetDir.absolutePath,
            lastOpenedAt = now,
            createdAt = now,
            fileCount = summary.filesExtracted,
            lastIndexedAt = now,
            templateType = "ZIP_IMPORT"
        )
        db.projectDao().upsert(entity)
        refreshWorkspaceStorageStatus()
        entity
    }

    suspend fun exportProjectZip(
        projectId: String,
        outputStream: java.io.OutputStream
    ): Result<Int> = withContext(Dispatchers.IO) {
        val storage = resolveProjectStorage(projectId)
            ?: return@withContext Result.failure(IllegalStateException("Cannot access storage for project $projectId"))
        com.atoncode.app.core.files.ProjectWorkspaceManager.exportWorkspaceToZip(storage, outputStream)
    }

    suspend fun indexProjectStats(
        projectId: String,
        limit: Int = com.atoncode.app.core.files.ProjectWorkspaceManager.DEFAULT_INDEX_LIMIT
    ): com.atoncode.app.core.files.IndexedProjectSummary? = withContext(Dispatchers.IO) {
        val storage = resolveProjectStorage(projectId) ?: return@withContext null
        val summary = com.atoncode.app.core.files.ProjectWorkspaceManager.indexProject(storage, limit = limit)
        val now = System.currentTimeMillis()
        db.projectDao().updateProjectStats(projectId, summary.totalIndexedCount, now)
        summary
    }

    suspend fun listProjectRelativePaths(
        projectId: String?,
        limit: Int = 400
    ): List<String> = withContext(Dispatchers.IO) {
        if (projectId.isNullOrBlank()) return@withContext emptyList()
        val storage = resolveProjectStorage(projectId) ?: return@withContext emptyList()
        com.atoncode.app.core.files.ProjectWorkspaceManager.indexProject(storage, limit = limit)
            .previewFiles
            .asSequence()
            .filterNot { it.isDirectory }
            .map { it.relativePath }
            .toList()
    }

    suspend fun getProject(projectId: String): ProjectEntity? = db.projectDao().getById(projectId)
    suspend fun touchProject(projectId: String) = db.projectDao().touch(projectId)
    suspend fun deleteProject(projectId: String, deleteLocalFiles: Boolean = false) {
        if (deleteLocalFiles) {
            val project = db.projectDao().getById(projectId)
            val resolvedPath = project?.displayPath?.takeIf { it.isNotBlank() && project.treeUri.isBlank() }
                ?.let { ProjectPathResolver.resolveAbsolutePath(it) ?: it }
            if (resolvedPath != null) {
                val dir = File(resolvedPath)
                if (dir.exists() && dir.isDirectory) {
                    runCatching { dir.deleteRecursively() }
                }
            }
        }
        db.projectDao().deleteById(projectId)
    }

    // Providers, Keys, Models & Diagnostics
    val providers: Flow<List<ProviderEntity>> = db.providerDao().observeAll()
    val allApiKeys: Flow<List<ApiKeyMetadataEntity>> = db.apiKeyMetadataDao().observeAll()
    val allModels: Flow<List<ModelEntity>> = db.modelDao().observeAll()
    val providerConnections: Flow<List<ProviderConnectionEntity>> = db.providerConnectionDao().observeAll()

    fun observeProvider(providerId: String): Flow<ProviderEntity?> = db.providerDao().observeById(providerId)
    fun observeKeysForProvider(providerId: String): Flow<List<ApiKeyMetadataEntity>> = db.apiKeyMetadataDao().observeForProvider(providerId)
    fun observeModelsForProvider(providerId: String): Flow<List<ModelEntity>> = db.modelDao().observeForProvider(providerId)
    fun observeProviderConnection(providerId: String): Flow<ProviderConnectionEntity?> = db.providerConnectionDao().observeForProvider(providerId)

    suspend fun saveProvider(provider: ProviderEntity) {
        db.providerDao().upsert(provider)
    }

    suspend fun setProviderEnabled(provider: ProviderEntity, enabled: Boolean) {
        db.providerDao().upsert(provider.copy(isEnabled = enabled))
    }

    suspend fun upsertProviderFromForm(
        existingId: String?,
        presetId: String?,
        name: String,
        baseUrl: String,
        protocol: ApiProtocol,
        defaultModelId: String,
        customModelId: String,
        customHeadersInput: String,
        allowInsecureHttp: Boolean,
        supportsStreaming: Boolean,
        supportsToolCalling: Boolean,
        rawApiKey: String
    ): Result<ProviderEntity> = runCatching {
        val preset = presetId?.let { ProviderCatalog.findPreset(it) }
        val isCustom = existingId?.startsWith("custom_") == true || (preset?.isCustom == true) || existingId == null && preset == null
        val isLocal = preset?.isLocal == true || ProviderValidator.validateEndpoint(baseUrl, allowInsecureHttp).isLocalHost
        val supportsDiscovery = preset?.supportsModelDiscovery ?: (protocol != ApiProtocol.ANTHROPIC_MESSAGES || presetId == "anthropic")

        val validation = ProviderValidator.validateProviderConfig(
            name = name,
            baseUrl = baseUrl,
            protocol = protocol,
            defaultModelId = defaultModelId,
            customModelId = customModelId,
            supportsModelDiscovery = supportsDiscovery,
            allowInsecureHttp = allowInsecureHttp,
            customHeadersInput = customHeadersInput
        )
        require(validation.isValid) { validation.errors.joinToString("\n") }

        val targetId = existingId ?: if (preset != null && !preset.isCustom && db.providerDao().getById(preset.id) == null) {
            preset.id
        } else {
            "custom_${UUID.randomUUID().toString().take(8)}"
        }

        val existing = db.providerDao().getById(targetId)
        val hasExistingKeys = db.apiKeyMetadataDao().getEnabledForProvider(targetId).isNotEmpty()
        val hasKey = rawApiKey.isNotBlank() || hasExistingKeys

        val entity = ProviderEntity(
            id = targetId,
            name = name.trim(),
            category = existing?.category ?: preset?.category ?: "Custom",
            baseUrl = validation.endpointValidation.normalizedUrl,
            protocol = protocol.name,
            defaultModelId = defaultModelId.trim(),
            customModelId = customModelId.trim(),
            customHeadersJson = ProviderValidator.formatHeadersForStorage(customHeadersInput),
            isEnabled = existing?.isEnabled ?: true,
            isCustom = existing?.isCustom ?: isCustom,
            isLocal = existing?.isLocal ?: isLocal,
            supportsModelDiscovery = existing?.supportsModelDiscovery ?: supportsDiscovery,
            supportsStreaming = supportsStreaming,
            supportsToolCalling = supportsToolCalling,
            allowInsecureHttp = allowInsecureHttp,
            capabilitiesNotes = existing?.capabilitiesNotes?.ifBlank { preset?.capabilitiesNotes.orEmpty() }
                ?: preset?.capabilitiesNotes.orEmpty(),
            connectionStatus = when {
                existing?.connectionStatus == ConnectionStatus.CONNECTED.name &&
                    existing.baseUrl == validation.endpointValidation.normalizedUrl -> ConnectionStatus.CONNECTED.name
                hasKey || isLocal -> ConnectionStatus.CONFIGURED.name
                else -> ConnectionStatus.UNCONFIGURED.name
            },
            lastTestedAt = existing?.lastTestedAt
        )
        db.providerDao().upsert(entity)
        if (rawApiKey.isNotBlank()) {
            addApiKey(targetId, "Primary Key", rawApiKey, isDefault = !hasExistingKeys)
        }
        val effectiveModel = customModelId.trim().ifBlank { defaultModelId.trim() }
        if (effectiveModel.isNotBlank()) {
            addManualModel(targetId, effectiveModel, setAsDefault = true)
        }
        entity
    }

    suspend fun createCustomProvider(
        name: String,
        endpoint: String,
        protocol: ApiProtocol,
        modelId: String,
        rawApiKey: String,
        customHeadersInput: String = "",
        allowInsecureHttp: Boolean = false
    ): ProviderEntity {
        val result = upsertProviderFromForm(
            existingId = null,
            presetId = if (protocol == ApiProtocol.ANTHROPIC_MESSAGES) ProviderCatalog.CUSTOM_ANTHROPIC_PRESET_ID else ProviderCatalog.CUSTOM_OPENAI_PRESET_ID,
            name = name,
            baseUrl = endpoint,
            protocol = protocol,
            defaultModelId = modelId,
            customModelId = modelId,
            customHeadersInput = customHeadersInput,
            allowInsecureHttp = allowInsecureHttp,
            supportsStreaming = true,
            supportsToolCalling = true,
            rawApiKey = rawApiKey
        )
        return result.getOrThrow()
    }

    suspend fun deleteProvider(providerId: String) {
        val keys = db.apiKeyMetadataDao().observeForProvider(providerId).first()
        keys.forEach { keyStore.deleteSecret(it.id) }
        db.apiKeyMetadataDao().deleteForProvider(providerId)
        db.providerConnectionDao().deleteForProvider(providerId)
        db.providerDao().deleteById(providerId)
    }

    suspend fun deleteCustomProvider(providerId: String) {
        deleteProvider(providerId)
    }

    suspend fun disconnectOrDeleteProvider(providerId: String) {
        val provider = db.providerDao().getById(providerId) ?: return
        val keys = db.apiKeyMetadataDao().observeForProvider(providerId).first()
        keys.forEach { keyStore.deleteSecret(it.id) }
        db.apiKeyMetadataDao().deleteForProvider(providerId)
        db.providerConnectionDao().deleteForProvider(providerId)
        if (provider.isCustom || providerId.startsWith("custom_")) {
            db.providerDao().deleteById(providerId)
        } else {
            db.providerDao().upsert(
                provider.copy(
                    isEnabled = false,
                    connectionStatus = ConnectionStatus.UNCONFIGURED.name,
                    lastTestedAt = null
                )
            )
        }
    }

    suspend fun resetAllKeyLimitFlags(): Int {
        val allKeys = db.apiKeyMetadataDao().observeAll().first()
        var resetCount = 0
        allKeys.forEach { key ->
            val needsReset = key.cooldownUntilMs > 0L ||
                key.failureCount > 0 ||
                key.lastError != null ||
                key.lastErrorType != null ||
                key.connectionStatus == ConnectionStatus.RATE_LIMITED.name ||
                key.connectionStatus == ConnectionStatus.QUOTA_EXCEEDED.name ||
                key.connectionStatus == ConnectionStatus.ERROR.name ||
                key.connectionStatus == ConnectionStatus.NETWORK_ERROR.name
            if (needsReset) {
                resetCount++
                val restoredStatus = if (key.connectionStatus == ConnectionStatus.INVALID_API_KEY.name) {
                    key.connectionStatus
                } else {
                    ConnectionStatus.CONFIGURED.name
                }
                db.apiKeyMetadataDao().upsert(
                    key.copy(
                        cooldownUntilMs = 0L,
                        failureCount = 0,
                        lastError = null,
                        lastErrorType = null,
                        connectionStatus = restoredStatus
                    )
                )
            }
        }
        return resetCount
    }

    suspend fun addApiKey(providerId: String, label: String, rawKey: String, isDefault: Boolean = false) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return
        val existing = db.apiKeyMetadataDao().getEnabledForProvider(providerId)
        val makeDefault = isDefault || existing.isEmpty()
        val keyId = UUID.randomUUID().toString()
        val stored = keyStore.storeSecret(keyId, trimmed)
        check(stored) { "Unable to encrypt API key in Android Keystore." }
        val masked = keyStore.maskKey(trimmed)

        db.apiKeyMetadataDao().upsert(
            ApiKeyMetadataEntity(
                id = keyId,
                providerId = providerId,
                label = label.trim().ifBlank { "API Key" },
                maskedPreview = masked,
                isEnabled = true,
                isDefault = makeDefault,
                connectionStatus = ConnectionStatus.CONFIGURED.name
            )
        )
        if (makeDefault) {
            db.apiKeyMetadataDao().setDefaultKey(providerId, keyId)
        }
        val provider = db.providerDao().getById(providerId)
        if (provider != null && provider.connectionStatus == ConnectionStatus.UNCONFIGURED.name) {
            db.providerDao().upsert(provider.copy(connectionStatus = ConnectionStatus.CONFIGURED.name))
        }
    }

    suspend fun updateApiKey(keyId: String, newLabel: String, newRawSecret: String?) {
        val existing = db.apiKeyMetadataDao().getById(keyId) ?: return
        val cleanSecret = newRawSecret?.trim().orEmpty()
        val updatedPreview = if (cleanSecret.isNotEmpty()) {
            val stored = keyStore.storeSecret(keyId, cleanSecret)
            check(stored) { "Unable to encrypt updated API key." }
            keyStore.maskKey(cleanSecret)
        } else {
            existing.maskedPreview
        }
        db.apiKeyMetadataDao().upsert(
            existing.copy(
                label = newLabel.trim().ifBlank { existing.label },
                maskedPreview = updatedPreview,
                connectionStatus = if (cleanSecret.isNotEmpty()) ConnectionStatus.CONFIGURED.name else existing.connectionStatus,
                lastError = if (cleanSecret.isNotEmpty()) null else existing.lastError,
                failureCount = if (cleanSecret.isNotEmpty()) 0 else existing.failureCount,
                cooldownUntilMs = if (cleanSecret.isNotEmpty()) 0L else existing.cooldownUntilMs
            )
        )
    }

    suspend fun toggleApiKey(key: ApiKeyMetadataEntity, enabled: Boolean) {
        db.apiKeyMetadataDao().upsert(key.copy(isEnabled = enabled))
    }

    suspend fun setDefaultApiKey(providerId: String, keyId: String) {
        db.apiKeyMetadataDao().setDefaultKey(providerId, keyId)
    }

    suspend fun deleteApiKey(keyId: String) {
        keyStore.deleteSecret(keyId)
        db.apiKeyMetadataDao().deleteById(keyId)
    }

    suspend fun testSingleApiKey(provider: ProviderEntity, key: ApiKeyMetadataEntity): Result<ProviderConnectionResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val adapter = adapterRegistry.adapterFor(provider)
                    ?: throw ProviderException(ProviderError(ProviderErrorType.UNSUPPORTED_PROTOCOL, "Unsupported protocol: ${provider.protocol}"))
                val rawKey = keyStore.retrieveSecret(key.id)
                if (rawKey.isBlank()) {
                    throw ProviderException(ProviderError(ProviderErrorType.INVALID_API_KEY, "Stored secret missing for '${key.label}'. Please edit and re-enter this key."))
                }
                val result = adapter.testConnection(provider, rawKey)
                val updatedKey = if (result.status == ConnectionStatus.CONNECTED) {
                    keySelectionManager.applySuccessMetadata(key)
                } else {
                    val err = result.error ?: ProviderError(ProviderErrorType.NETWORK_ERROR, result.message)
                    keySelectionManager.applyFailureMetadata(key, err)
                }
                db.apiKeyMetadataDao().upsert(updatedKey)
                persistConnectionDiagnostic(provider, result, fallbackNotice = null)
                if (result.status != ConnectionStatus.CONNECTED) {
                    throw ProviderException(result.error ?: ProviderError(ProviderErrorType.NETWORK_ERROR, result.message))
                }
                result
            }
        }

    suspend fun testProviderConnection(
        provider: ProviderEntity,
        autoFallbackEnabled: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val adapter = adapterRegistry.adapterFor(provider)
                ?: throw ProviderException(ProviderError(ProviderErrorType.UNSUPPORTED_PROTOCOL, "Unsupported protocol: ${provider.protocol}"))

            db.providerConnectionDao().upsert(
                ProviderConnectionEntity(
                    providerId = provider.id,
                    status = ConnectionStatus.CONNECTING.name,
                    diagnosticMessage = "Connecting to ${provider.baseUrl}…",
                    lastTestedAt = System.currentTimeMillis()
                )
            )

            val keys = db.apiKeyMetadataDao().getEnabledForProvider(provider.id)
            val requiresKey = !provider.isLocal && !provider.isCustom
            if (requiresKey && keys.isEmpty()) {
                val err = ProviderError(ProviderErrorType.INVALID_API_KEY, "Add at least one enabled API key before testing connection.")
                val res = ProviderConnectionResult(ConnectionStatus.UNCONFIGURED, err.message, err)
                persistConnectionDiagnostic(provider, res, null)
                error(err.message)
            }

            if (keys.isEmpty()) {
                val res = adapter.testConnection(provider, null)
                persistConnectionDiagnostic(provider, res, null)
                if (res.status != ConnectionStatus.CONNECTED) error(res.message)
                return@runCatching res.message
            }

            val attempted = mutableSetOf<String>()
            var selection = keySelectionManager.selectInitialKey(keys, attemptedKeyIds = attempted)
            var fallbackNotice: String? = null

            while (selection.selectedKey != null) {
                val key = selection.selectedKey!!
                val rawKey = keyStore.retrieveSecret(key.id)
                val res = if (rawKey.isBlank()) {
                    ProviderConnectionResult(
                        ConnectionStatus.INVALID_API_KEY,
                        "Key '${key.label}' secret is missing from secure storage.",
                        ProviderError(ProviderErrorType.INVALID_API_KEY, "Stored secret missing for '${key.label}'.")
                    )
                } else {
                    adapter.testConnection(provider, rawKey)
                }

                if (res.status == ConnectionStatus.CONNECTED) {
                    db.apiKeyMetadataDao().upsert(keySelectionManager.applySuccessMetadata(key))
                    persistConnectionDiagnostic(provider, res, fallbackNotice)
                    return@runCatching if (fallbackNotice != null) "${res.message}\n$fallbackNotice" else res.message
                }

                val err = res.error ?: ProviderError(ProviderErrorType.NETWORK_ERROR, res.message)
                attempted.add(key.id)
                db.apiKeyMetadataDao().upsert(keySelectionManager.applyFailureMetadata(key, err))

                val next = keySelectionManager.selectNextFallbackKey(keys, key, err, autoFallbackEnabled, attempted)
                if (next.selectedKey != null) {
                    fallbackNotice = next.fallbackNotice
                    selection = next
                } else {
                    persistConnectionDiagnostic(provider, res, fallbackNotice)
                    error(res.message)
                }
            }

            val blocked = selection.blockedReason ?: "No healthy API keys available."
            val res = ProviderConnectionResult(ConnectionStatus.RATE_LIMITED, blocked)
            persistConnectionDiagnostic(provider, res, fallbackNotice)
            error(blocked)
        }
    }

    suspend fun testUnsavedProviderConnection(
        presetId: String?,
        name: String,
        baseUrl: String,
        protocol: ApiProtocol,
        defaultModelId: String,
        customModelId: String,
        customHeadersInput: String,
        allowInsecureHttp: Boolean,
        supportsStreaming: Boolean,
        supportsToolCalling: Boolean,
        rawApiKey: String
    ): Result<ProviderConnectionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val preset = presetId?.let { ProviderCatalog.findPreset(it) }
            val endpointCheck = ProviderValidator.validateEndpoint(baseUrl, allowInsecureHttpForRemote = allowInsecureHttp)
            require(endpointCheck.isValid) { endpointCheck.errorMessage ?: "Invalid endpoint URL." }

            val validation = ProviderValidator.validateProviderConfig(
                name = name.ifBlank { preset?.name ?: "Custom Provider" },
                baseUrl = baseUrl,
                protocol = protocol,
                defaultModelId = defaultModelId,
                customModelId = customModelId,
                supportsModelDiscovery = preset?.supportsModelDiscovery ?: true,
                allowInsecureHttp = allowInsecureHttp,
                customHeadersInput = customHeadersInput
            )
            require(validation.isValid) { validation.errors.joinToString("\n") }

            val isLocal = preset?.isLocal == true || endpointCheck.isLocalHost
            val isCustom = preset?.isCustom == true || preset == null
            val probeProvider = ProviderEntity(
                id = preset?.id ?: "probe_custom",
                name = name.trim().ifBlank { "Custom Provider" },
                category = preset?.category ?: "Custom",
                baseUrl = endpointCheck.normalizedUrl,
                protocol = protocol.name,
                defaultModelId = defaultModelId.trim(),
                customModelId = customModelId.trim(),
                customHeadersJson = ProviderValidator.formatHeadersForStorage(customHeadersInput),
                isEnabled = true,
                isCustom = isCustom,
                isLocal = isLocal,
                supportsModelDiscovery = preset?.supportsModelDiscovery ?: true,
                supportsStreaming = supportsStreaming,
                supportsToolCalling = supportsToolCalling,
                allowInsecureHttp = allowInsecureHttp
            )

            val adapter = adapterRegistry.adapterFor(probeProvider)
                ?: throw ProviderException(ProviderError(ProviderErrorType.UNSUPPORTED_PROTOCOL, "Unsupported protocol: ${protocol.label}"))

            val cleanKey = rawApiKey.trim().takeIf { it.isNotEmpty() }
            if (!isLocal && !isCustom && cleanKey == null) {
                throw ProviderException(ProviderError(ProviderErrorType.INVALID_API_KEY, "Enter an API key to test this provider."))
            }

            val result = adapter.testConnection(probeProvider, cleanKey)
            if (result.status != ConnectionStatus.CONNECTED) {
                throw ProviderException(result.error ?: ProviderError(ProviderErrorType.NETWORK_ERROR, result.message))
            }
            result
        }
    }

    private suspend fun persistConnectionDiagnostic(
        provider: ProviderEntity,
        result: ProviderConnectionResult,
        fallbackNotice: String?
    ) {
        val now = System.currentTimeMillis()
        db.providerDao().upsert(
            provider.copy(
                connectionStatus = result.status.name,
                lastTestedAt = now
            )
        )
        db.providerConnectionDao().upsert(
            ProviderConnectionEntity(
                providerId = provider.id,
                status = result.status.name,
                diagnosticMessage = result.message,
                errorType = result.error?.type?.name,
                latencyMs = result.latencyMs,
                discoveredModelsCount = result.discoveredModelsCount,
                supportsStreaming = result.detectedCapabilities?.supportsStreaming,
                supportsToolCalling = result.detectedCapabilities?.supportsToolCalling,
                lastFallbackNotice = fallbackNotice,
                lastTestedAt = now
            )
        )
    }

    suspend fun discoverModels(providerId: String): Result<List<ModelEntity>> = withContext(Dispatchers.IO) {
        runCatching {
            val provider = db.providerDao().getById(providerId) ?: error("Provider not found")
            val adapter = adapterRegistry.adapterFor(provider)
                ?: throw ProviderException(ProviderError(ProviderErrorType.UNSUPPORTED_PROTOCOL, "Unsupported protocol: ${provider.protocol}"))

            val keys = db.apiKeyMetadataDao().getEnabledForProvider(providerId)
            val key = keySelectionManager.selectInitialKey(keys).selectedKey
            val rawKey = key?.let { keyStore.retrieveSecret(it.id) }
            if (!provider.isLocal && !provider.isCustom && rawKey.isNullOrBlank()) {
                error("Add an enabled API key before discovering models.")
            }

            val discovered: List<DiscoveredModel> = adapter.discoverModels(provider, rawKey).getOrThrow()
            val existingModels = db.modelDao().observeForProvider(providerId).first()
            val existingByModelId = existingModels.associateBy { it.modelId }
            val defaultId = existingModels.firstOrNull { it.isDefault }?.modelId ?: provider.defaultModelId
            val now = System.currentTimeMillis()

            db.modelDao().clearDiscoveredForProvider(providerId)
            val entities = discovered.map { m ->
                val existing = existingByModelId[m.modelId]
                ModelEntity(
                    id = "${providerId}_${m.modelId}",
                    providerId = providerId,
                    modelId = m.modelId,
                    displayName = m.displayName,
                    isCustom = existing?.isCustom ?: false,
                    isDefault = m.modelId == defaultId,
                    contextWindow = m.contextWindow ?: existing?.contextWindow,
                    supportsText = m.supportsText,
                    supportsStreaming = m.supportsStreaming,
                    supportsImageInput = m.supportsImageInput,
                    supportsToolCalling = m.supportsToolCalling,
                    supportsStructuredOutput = m.supportsStructuredOutput,
                    discoveredAt = now
                )
            }
            db.modelDao().upsertAll(entities)
            if (entities.isNotEmpty() && provider.defaultModelId.isBlank()) {
                val preferred = entities.first().modelId
                db.providerDao().upsert(provider.copy(defaultModelId = preferred))
                db.modelDao().setDefaultModel(providerId, preferred)
            }
            entities
        }
    }

    suspend fun addManualModel(
        providerId: String,
        modelId: String,
        displayName: String? = null,
        setAsDefault: Boolean = true
    ): ModelEntity {
        val cleanId = modelId.trim()
        require(cleanId.isNotBlank()) { "Model ID cannot be blank" }
        val existing = db.modelDao().observeForProvider(providerId).first().firstOrNull { it.modelId == cleanId }
        val entity = ModelEntity(
            id = "${providerId}_${cleanId}",
            providerId = providerId,
            modelId = cleanId,
            displayName = displayName?.trim()?.ifBlank { cleanId } ?: existing?.displayName ?: cleanId,
            isCustom = true,
            isDefault = setAsDefault,
            contextWindow = existing?.contextWindow,
            supportsText = true
        )
        db.modelDao().upsert(entity)
        if (setAsDefault) {
            setDefaultModelForProvider(providerId, cleanId)
        }
        return entity
    }

    suspend fun updateModelContextWindow(modelEntityId: String, contextWindow: Int?) {
        db.modelDao().updateContextWindow(modelEntityId, contextWindow?.takeIf { it > 0 })
    }

    suspend fun setDefaultModelForProvider(providerId: String, modelId: String) {
        val cleanId = modelId.trim()
        db.modelDao().setDefaultModel(providerId, cleanId)
        val provider = db.providerDao().getById(providerId)
        if (provider != null) {
            db.providerDao().upsert(provider.copy(defaultModelId = cleanId))
        }
    }

    suspend fun deleteModel(modelId: String) {
        db.modelDao().deleteById(modelId)
    }

    suspend fun discoverUnsavedEndpointModels(
        baseUrl: String,
        protocol: ApiProtocol,
        rawApiKey: String,
        allowInsecureHttp: Boolean
    ): Result<List<DiscoveredModel>> = withContext(Dispatchers.IO) {
        runCatching {
            val endpointCheck = ProviderValidator.validateEndpoint(baseUrl, allowInsecureHttpForRemote = allowInsecureHttp)
            require(endpointCheck.isValid) { endpointCheck.errorMessage ?: "Invalid endpoint URL." }
            val probe = ProviderEntity(
                id = "probe_models",
                name = "Probe",
                category = "Custom",
                baseUrl = endpointCheck.normalizedUrl,
                protocol = protocol.name,
                isEnabled = true,
                isCustom = true,
                isLocal = endpointCheck.isLocalHost,
                supportsModelDiscovery = true,
                allowInsecureHttp = allowInsecureHttp
            )
            val adapter = adapterRegistry.adapterFor(probe)
                ?: throw ProviderException(ProviderError(ProviderErrorType.UNSUPPORTED_PROTOCOL, "Unsupported protocol: ${protocol.label}"))
            adapter.discoverModels(probe, rawApiKey.trim().takeIf { it.isNotEmpty() }).getOrThrow()
        }
    }

    suspend fun upsertCustomOrEditedProvider(
        existingId: String?,
        presetId: String?,
        name: String,
        baseUrl: String,
        protocol: ApiProtocol,
        modelIdsCsv: String,
        rawApiKey: String,
        allowInsecureHttp: Boolean
    ): Result<ProviderEntity> = withContext(Dispatchers.IO) {
        val modelIds = modelIdsCsv
            .split(',', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val firstModel = modelIds.firstOrNull().orEmpty()
        val existingProvider = existingId?.let { db.providerDao().getById(it) }
        val effectivePresetId = presetId ?: when {
            existingProvider != null && !existingProvider.isCustom -> existingProvider.id
            protocol == ApiProtocol.ANTHROPIC_MESSAGES -> ProviderCatalog.CUSTOM_ANTHROPIC_PRESET_ID
            else -> ProviderCatalog.CUSTOM_OPENAI_PRESET_ID
        }
        val savedResult = upsertProviderFromForm(
            existingId = existingId,
            presetId = effectivePresetId,
            name = name,
            baseUrl = baseUrl,
            protocol = protocol,
            defaultModelId = firstModel.ifBlank { existingProvider?.defaultModelId.orEmpty() },
            customModelId = firstModel,
            customHeadersInput = existingProvider?.customHeadersJson.orEmpty(),
            allowInsecureHttp = allowInsecureHttp,
            supportsStreaming = existingProvider?.supportsStreaming ?: true,
            supportsToolCalling = existingProvider?.supportsToolCalling ?: true,
            rawApiKey = rawApiKey
        )
        savedResult.mapCatching { saved ->
            if (!saved.isEnabled) {
                db.providerDao().upsert(saved.copy(isEnabled = true))
            }
            if (modelIds.isNotEmpty()) {
                modelIds.forEachIndexed { idx, mid ->
                    addManualModel(saved.id, mid, setAsDefault = idx == 0)
                }
            }
            db.providerDao().getById(saved.id) ?: saved
        }
    }

    @Serializable
    data class ProviderBackupEntry(
        val id: String,
        val name: String,
        val baseUrl: String,
        val protocol: String,
        val defaultModelId: String = "",
        val customModelId: String = "",
        val isEnabled: Boolean = true,
        val isCustom: Boolean = false,
        val isLocal: Boolean = false,
        val allowInsecureHttp: Boolean = false,
        val modelIds: List<String> = emptyList(),
        val maskedKeyPreviews: List<String> = emptyList(),
        val apiKeys: List<String> = emptyList()
    )

    @Serializable
    data class ClozedCustomProviderEntry(
        val id: String,
        val name: String,
        val kind: String,
        val api: String,
        val models: List<String> = emptyList()
    )

    @Serializable
    data class ClozedChainEntry(
        val p: String,
        val m: String
    )

    @Serializable
    data class ProvidersBackupPayload(
        val app: String = "ATON CODE",
        val format: String = "clozed-providers",
        val version: Int = 1,
        val exportedAtMs: Long = System.currentTimeMillis(),
        val active: String = "",
        val providers: List<ProviderBackupEntry> = emptyList(),
        val fallbackOrder: List<FallbackModelTarget> = emptyList(),
        val custom: List<ClozedCustomProviderEntry> = emptyList(),
        val keys: Map<String, String> = emptyMap(),
        val allKeys: Map<String, List<String>> = emptyMap(),
        val enabled: Map<String, Boolean> = emptyMap(),
        val chain: List<ClozedChainEntry> = emptyList(),
        val autoSwitch: Boolean = true
    )

    data class ProviderImportResult(
        val providersImported: Int,
        val keysImported: Int,
        val modelsImported: Int,
        val formatDetected: String,
        val fallbackOrder: List<FallbackModelTarget> = emptyList(),
        val activeProviderId: String? = null,
        val activeModelId: String? = null,
        val autoSwitch: Boolean? = null
    ) {
        fun formatSummaryMessage(): String = if (providersImported == 0) {
            "No providers found in this file (format: $formatDetected)"
        } else {
            "Imported $providersImported providers, $keysImported keys, $modelsImported models"
        }
    }

    internal data class ParsedBackupProvider(
        val id: String,
        val name: String,
        val baseUrl: String,
        val protocol: ApiProtocol,
        val defaultModelId: String,
        val customModelId: String,
        val isEnabled: Boolean,
        val isCustom: Boolean,
        val isLocal: Boolean,
        val allowInsecureHttp: Boolean,
        val modelIds: List<String>,
        val apiKeys: List<String>
    )

    internal data class ParsedBackupPayload(
        val formatDetected: String,
        val providers: List<ParsedBackupProvider>,
        val fallbackOrder: List<FallbackModelTarget>,
        val activeProviderId: String? = null,
        val activeModelId: String? = null,
        val autoSwitch: Boolean? = null
    )

    private val backupJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun buildProvidersBackupJson(
        fallbackOrder: List<FallbackModelTarget>,
        includeKeys: Boolean = false,
        activeProviderId: String = "",
        autoSwitch: Boolean = true
    ): String = withContext(Dispatchers.IO) {
        buildBackupJsonInternal(
            allProviders = db.providerDao().observeAll().first(),
            allKeys = db.apiKeyMetadataDao().observeAll().first(),
            allModels = db.modelDao().observeAll().first(),
            keyStore = keyStore,
            fallbackOrder = fallbackOrder,
            includeKeys = includeKeys,
            activeProviderId = activeProviderId,
            autoSwitch = autoSwitch
        )
    }

    suspend fun importProvidersBackupJson(rawJson: String): Result<Pair<Int, List<FallbackModelTarget>>> =
        importProvidersBackupJsonWithSummary(rawJson).map { summary ->
            summary.providersImported to summary.fallbackOrder
        }

    suspend fun importProvidersBackupJsonWithSummary(
        rawJson: String,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<ProviderImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = parseBackupPayloadInternal(rawJson)
            if (parsed.providers.isEmpty()) {
                return@runCatching ProviderImportResult(
                    providersImported = 0,
                    keysImported = 0,
                    modelsImported = 0,
                    formatDetected = parsed.formatDetected,
                    fallbackOrder = parsed.fallbackOrder,
                    activeProviderId = parsed.activeProviderId,
                    activeModelId = parsed.activeModelId,
                    autoSwitch = parsed.autoSwitch
                )
            }

            var totalKeysImported = 0
            var totalModelsImported = 0
            val totalProviders = parsed.providers.size
            onProgress(0, totalProviders)

            parsed.providers.forEachIndexed { idx, entry ->
                val existing = db.providerDao().getById(entry.id)
                val preset = ProviderCatalog.findPreset(entry.id)
                val existingKeys = db.apiKeyMetadataDao().observeForProvider(entry.id).first()
                val existingSecrets = existingKeys
                    .map { keyStore.retrieveSecret(it.id).trim() }
                    .filter { it.isNotEmpty() }
                    .toMutableSet()
                val hadNoKeys = existingKeys.isEmpty()

                val now = System.currentTimeMillis()
                val newKeyEntities = mutableListOf<ApiKeyMetadataEntity>()
                entry.apiKeys.forEachIndexed { kIdx, rawKey ->
                    val trimmedKey = rawKey.trim()
                    if (trimmedKey.isNotEmpty() && existingSecrets.add(trimmedKey)) {
                        val keyId = UUID.randomUUID().toString()
                        val stored = keyStore.storeSecret(keyId, trimmedKey)
                        check(stored) { "Unable to encrypt API key in Android Keystore." }
                        val isPrimary = hadNoKeys && kIdx == 0
                        val label = if (isPrimary) "Primary Key" else "Backup Key ${existingSecrets.size}"
                        newKeyEntities += ApiKeyMetadataEntity(
                            id = keyId,
                            providerId = entry.id,
                            label = label,
                            maskedPreview = keyStore.maskKey(trimmedKey),
                            isEnabled = true,
                            isDefault = isPrimary,
                            connectionStatus = ConnectionStatus.CONFIGURED.name,
                            createdAt = now + kIdx
                        )
                    }
                }

                val existingModelsMap = db.modelDao().observeForProvider(entry.id).first().associateBy { it.modelId }
                val effectiveDefaultModel = entry.defaultModelId.ifBlank {
                    existingModelsMap.values.firstOrNull { it.isDefault }?.modelId.orEmpty()
                        .ifBlank { existing?.defaultModelId.orEmpty() }
                        .ifBlank { entry.modelIds.firstOrNull().orEmpty() }
                }
                val modelEntities = entry.modelIds.map { modelId ->
                    val prevModel = existingModelsMap[modelId]
                    ModelEntity(
                        id = "${entry.id}_$modelId",
                        providerId = entry.id,
                        modelId = modelId,
                        displayName = prevModel?.displayName?.ifBlank { modelId } ?: modelId,
                        isCustom = true,
                        isDefault = modelId == effectiveDefaultModel,
                        contextWindow = prevModel?.contextWindow,
                        supportsText = true
                    )
                }

                val providerEntity = ProviderEntity(
                    id = entry.id,
                    name = entry.name.ifBlank { existing?.name ?: "Imported Provider" },
                    category = existing?.category ?: preset?.category ?: "Custom",
                    baseUrl = entry.baseUrl.ifBlank { existing?.baseUrl.orEmpty() },
                    protocol = entry.protocol.name,
                    defaultModelId = effectiveDefaultModel.ifBlank { existing?.defaultModelId.orEmpty() },
                    customModelId = entry.customModelId.ifBlank { effectiveDefaultModel.ifBlank { existing?.customModelId.orEmpty() } },
                    customHeadersJson = existing?.customHeadersJson.orEmpty(),
                    isEnabled = entry.isEnabled,
                    isCustom = entry.isCustom || preset == null || preset.isCustom,
                    isLocal = entry.isLocal,
                    supportsModelDiscovery = existing?.supportsModelDiscovery ?: preset?.supportsModelDiscovery ?: true,
                    supportsStreaming = existing?.supportsStreaming ?: true,
                    supportsToolCalling = existing?.supportsToolCalling ?: true,
                    allowInsecureHttp = entry.allowInsecureHttp || entry.baseUrl.startsWith("http://", ignoreCase = true),
                    capabilitiesNotes = existing?.capabilitiesNotes.orEmpty(),
                    connectionStatus = if (newKeyEntities.isNotEmpty() || existingKeys.isNotEmpty() || entry.isLocal) {
                        ConnectionStatus.CONFIGURED.name
                    } else {
                        existing?.connectionStatus ?: ConnectionStatus.CONFIGURED.name
                    },
                    lastTestedAt = existing?.lastTestedAt
                )

                db.withTransaction {
                    db.providerDao().upsert(providerEntity)
                    if (newKeyEntities.isNotEmpty()) {
                        db.apiKeyMetadataDao().upsertAll(newKeyEntities)
                        val defaultKey = newKeyEntities.firstOrNull { it.isDefault }
                        if (defaultKey != null) {
                            db.apiKeyMetadataDao().setDefaultKey(entry.id, defaultKey.id)
                        }
                    }
                    if (modelEntities.isNotEmpty()) {
                        db.modelDao().upsertAll(modelEntities)
                        if (effectiveDefaultModel.isNotBlank()) {
                            db.modelDao().setDefaultModel(entry.id, effectiveDefaultModel)
                        }
                    }
                }

                totalKeysImported += newKeyEntities.size
                totalModelsImported += modelEntities.size
                onProgress(idx + 1, totalProviders)
            }

            ProviderImportResult(
                providersImported = parsed.providers.size,
                keysImported = totalKeysImported,
                modelsImported = totalModelsImported,
                formatDetected = parsed.formatDetected,
                fallbackOrder = parsed.fallbackOrder,
                activeProviderId = parsed.activeProviderId,
                activeModelId = parsed.activeModelId,
                autoSwitch = parsed.autoSwitch
            )
        }
    }

    companion object {
        private val companionBackupJson = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }

        internal fun parseBackupPayloadInternal(rawJson: String): ParsedBackupPayload {
            val root = companionBackupJson.parseToJsonElement(rawJson)
            require(root is JsonObject) { "Backup JSON must be an object." }

            val declaredFormat = root["format"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val providersArr = root["providers"] as? JsonArray
            val hasNonEmptyProvidersArray = providersArr != null && providersArr.isNotEmpty()
            val hasCustomArray = root["custom"] is JsonArray

            val detectedFormat = when {
                hasNonEmptyProvidersArray -> "aton"
                declaredFormat.equals("clozed-providers", ignoreCase = true) || hasCustomArray -> "clozed-providers"
                providersArr != null -> "aton"
                declaredFormat.isNotBlank() -> declaredFormat
                else -> "unknown"
            }

            return when (detectedFormat) {
                "aton" -> {
                    val payload = companionBackupJson.decodeFromString<ProvidersBackupPayload>(rawJson)
                    val providers = payload.providers.map { entry ->
                        val protocol = runCatching { ApiProtocol.valueOf(entry.protocol) }
                            .getOrDefault(ApiProtocol.OPENAI_CHAT_COMPLETIONS)
                        val preset = ProviderCatalog.findPreset(entry.id)
                        val targetId = if (preset != null && !preset.isCustom) preset.id else entry.id.ifBlank {
                            "custom_${UUID.randomUUID().toString().take(8)}"
                        }
                        val models = (entry.modelIds + listOf(entry.defaultModelId, entry.customModelId))
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .distinct()
                        val defaultModel = entry.defaultModelId.trim()
                            .ifBlank { entry.customModelId.trim() }
                            .ifBlank { models.firstOrNull().orEmpty() }
                        val dedupKeys = entry.apiKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                        ParsedBackupProvider(
                            id = targetId,
                            name = entry.name,
                            baseUrl = entry.baseUrl,
                            protocol = protocol,
                            defaultModelId = defaultModel,
                            customModelId = entry.customModelId.trim().ifBlank { defaultModel },
                            isEnabled = entry.isEnabled,
                            isCustom = entry.isCustom || preset == null || preset.isCustom,
                            isLocal = entry.isLocal,
                            allowInsecureHttp = entry.allowInsecureHttp,
                            modelIds = models,
                            apiKeys = dedupKeys
                        )
                    }
                    val activePid = payload.active.trim().takeIf { ap ->
                        ap.isNotEmpty() && providers.any { it.id == ap }
                    }
                    val activeModel = activePid?.let { pid ->
                        providers.firstOrNull { it.id == pid }?.defaultModelId
                    }
                    ParsedBackupPayload(
                        formatDetected = "aton",
                        providers = providers,
                        fallbackOrder = payload.fallbackOrder,
                        activeProviderId = activePid,
                        activeModelId = activeModel,
                        autoSwitch = root["autoSwitch"]?.jsonPrimitive?.booleanOrNull
                    )
                }

                "clozed-providers" -> {
                    val customArr = (root["custom"] as? JsonArray).orEmpty()
                    val enabledObj = root["enabled"] as? JsonObject
                    val allKeysObj = root["allKeys"] as? JsonObject
                    val keysObj = root["keys"] as? JsonObject
                    val chainArr = (root["chain"] as? JsonArray).orEmpty()
                    val activeProvider = root["active"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    val autoSwitch = root["autoSwitch"]?.jsonPrimitive?.booleanOrNull

                    val rawChainPairs = chainArr.mapNotNull { el ->
                        val obj = el as? JsonObject ?: return@mapNotNull null
                        val p = obj["p"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val m = obj["m"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        if (p.isBlank() || m.isBlank()) null else p to m
                    }

                    val parsedProviders = mutableListOf<ParsedBackupProvider>()
                    val nameById = mutableMapOf<String, String>()

                    customArr.forEach { el ->
                        val item = el as? JsonObject ?: return@forEach
                        val id = item["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        if (id.isBlank()) return@forEach

                        val name = item["name"]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { id } ?: id
                        nameById[id] = name
                        val apiUrl = item["api"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val kind = item["kind"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val protocol = if (kind.equals("anthropic", ignoreCase = true)) {
                            ApiProtocol.ANTHROPIC_MESSAGES
                        } else {
                            ApiProtocol.OPENAI_CHAT_COMPLETIONS
                        }

                        val rawModels = (item["models"] as? JsonArray)
                            ?.mapNotNull { mEl ->
                                runCatching { mEl.jsonPrimitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()
                            }
                            ?.distinct()
                            .orEmpty()
                        val chainModelForProvider = rawChainPairs.firstOrNull { it.first == id }?.second
                        val defaultModel = chainModelForProvider ?: rawModels.firstOrNull().orEmpty()
                        val finalModels = if (defaultModel.isNotBlank() && defaultModel !in rawModels) {
                            listOf(defaultModel) + rawModels
                        } else {
                            rawModels
                        }

                        val keysFromAll = if (allKeysObj != null && allKeysObj.containsKey(id)) {
                            (allKeysObj[id] as? JsonArray)
                                ?.mapNotNull { kEl ->
                                    runCatching { kEl.jsonPrimitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()
                                }
                                .orEmpty()
                                .takeIf { it.isNotEmpty() }
                        } else {
                            null
                        }
                        val resolvedKeys = (keysFromAll ?: run {
                            when (val fallbackEl = keysObj?.get(id)) {
                                is JsonArray -> fallbackEl.mapNotNull {
                                    runCatching { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }.getOrNull()
                                }
                                else -> listOfNotNull(
                                    runCatching { fallbackEl?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()
                                )
                            }
                        }).distinct()

                        val isEnabled = runCatching { enabledObj?.get(id)?.jsonPrimitive?.booleanOrNull }.getOrNull() ?: true
                        val preset = ProviderCatalog.findPreset(id)

                        parsedProviders += ParsedBackupProvider(
                            id = id,
                            name = name,
                            baseUrl = apiUrl,
                            protocol = protocol,
                            defaultModelId = defaultModel,
                            customModelId = defaultModel,
                            isEnabled = isEnabled,
                            isCustom = preset == null || preset.isCustom || id.startsWith("custom", ignoreCase = true),
                            isLocal = apiUrl.contains("127.0.0.1") || apiUrl.contains("localhost", ignoreCase = true),
                            allowInsecureHttp = apiUrl.startsWith("http://", ignoreCase = true),
                            modelIds = finalModels,
                            apiKeys = resolvedKeys
                        )
                    }

                    val fallbackOrder = rawChainPairs
                        .filter { (p, _) -> p in nameById }
                        .map { (p, m) ->
                            FallbackModelTarget(
                                providerId = p,
                                providerName = nameById[p] ?: p,
                                modelId = m
                            )
                        }
                    val validActiveProvider = activeProvider?.takeIf { ap -> parsedProviders.any { it.id == ap } }
                    val activeModel = validActiveProvider?.let { pid ->
                        parsedProviders.firstOrNull { it.id == pid }?.defaultModelId
                            ?: rawChainPairs.firstOrNull { it.first == pid }?.second
                    }

                    ParsedBackupPayload(
                        formatDetected = "clozed-providers",
                        providers = parsedProviders,
                        fallbackOrder = fallbackOrder,
                        activeProviderId = validActiveProvider,
                        activeModelId = activeModel,
                        autoSwitch = autoSwitch
                    )
                }

                else -> ParsedBackupPayload(
                    formatDetected = detectedFormat,
                    providers = emptyList(),
                    fallbackOrder = emptyList()
                )
            }
        }

        internal fun buildBackupJsonInternal(
            allProviders: List<ProviderEntity>,
            allKeys: List<ApiKeyMetadataEntity>,
            allModels: List<ModelEntity>,
            keyStore: SecureKeyStore,
            fallbackOrder: List<FallbackModelTarget>,
            includeKeys: Boolean,
            activeProviderId: String = "",
            autoSwitch: Boolean = true
        ): String {
            val keysByProvider = allKeys.groupBy { it.providerId }
            val modelsByProvider = allModels.groupBy { it.providerId }

            val connected = allProviders.filter { p ->
                val pKeys = keysByProvider[p.id].orEmpty()
                pKeys.isNotEmpty() || p.isCustom || (p.isLocal && p.connectionStatus != ConnectionStatus.UNCONFIGURED.name)
            }
            val customEntries = mutableListOf<ClozedCustomProviderEntry>()
            val primaryKeyMap = linkedMapOf<String, String>()
            val allKeysMap = linkedMapOf<String, List<String>>()
            val enabledMap = linkedMapOf<String, Boolean>()

            val entries = connected.map { p ->
                val pKeys = keysByProvider[p.id].orEmpty()
                    .sortedWith(compareByDescending<ApiKeyMetadataEntity> { it.isDefault }.thenBy { it.createdAt })
                val pModels = (modelsByProvider[p.id].orEmpty().map { it.modelId } +
                    listOf(p.defaultModelId, p.customModelId))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                val plainKeys = if (includeKeys) {
                    pKeys.map { meta -> keyStore.retrieveSecret(meta.id).trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                } else {
                    emptyList()
                }

                customEntries += ClozedCustomProviderEntry(
                    id = p.id,
                    name = p.name,
                    kind = if (p.protocol == ApiProtocol.ANTHROPIC_MESSAGES.name) "anthropic" else "openai",
                    api = p.baseUrl,
                    models = pModels
                )
                enabledMap[p.id] = p.isEnabled
                if (includeKeys && plainKeys.isNotEmpty()) {
                    primaryKeyMap[p.id] = plainKeys.first()
                    allKeysMap[p.id] = plainKeys
                }

                ProviderBackupEntry(
                    id = p.id,
                    name = p.name,
                    baseUrl = p.baseUrl,
                    protocol = p.protocol,
                    defaultModelId = p.defaultModelId,
                    customModelId = p.customModelId,
                    isEnabled = p.isEnabled,
                    isCustom = p.isCustom,
                    isLocal = p.isLocal,
                    allowInsecureHttp = p.allowInsecureHttp,
                    modelIds = pModels,
                    maskedKeyPreviews = pKeys.map { it.maskedPreview },
                    apiKeys = plainKeys
                )
            }
            val effectiveActive = activeProviderId.takeIf { id -> connected.any { it.id == id } }
                ?: connected.firstOrNull { it.isEnabled }?.id
                ?: connected.firstOrNull()?.id.orEmpty()
            val chainEntries = fallbackOrder
                .filter { target -> connected.any { it.id == target.providerId } && target.modelId.isNotBlank() }
                .map { target -> ClozedChainEntry(p = target.providerId, m = target.modelId) }

            return companionBackupJson.encodeToString(
                ProvidersBackupPayload(
                    active = effectiveActive,
                    providers = entries,
                    fallbackOrder = fallbackOrder,
                    custom = customEntries,
                    keys = primaryKeyMap,
                    allKeys = allKeysMap,
                    enabled = enabledMap,
                    chain = chainEntries,
                    autoSwitch = autoSwitch
                )
            )
        }

        internal suspend fun importBackupJsonInternal(
            rawJson: String,
            providerDao: com.atoncode.app.core.database.ProviderDao,
            apiKeyDao: com.atoncode.app.core.database.ApiKeyMetadataDao,
            keyStore: SecureKeyStore,
            addApiKeyFn: suspend (providerId: String, label: String, rawKey: String, isDefault: Boolean) -> Unit,
            addManualModelFn: suspend (providerId: String, modelId: String, setAsDefault: Boolean) -> Unit
        ): Result<Pair<Int, List<FallbackModelTarget>>> = runCatching {
            val parsed = parseBackupPayloadInternal(rawJson)
            var importedCount = 0
            parsed.providers.forEach { entry ->
                val existing = providerDao.getById(entry.id)
                val preset = ProviderCatalog.findPreset(entry.id)
                val entity = ProviderEntity(
                    id = entry.id,
                    name = entry.name.ifBlank { existing?.name ?: "Imported Provider" },
                    category = existing?.category ?: preset?.category ?: "Custom",
                    baseUrl = entry.baseUrl.ifBlank { existing?.baseUrl.orEmpty() },
                    protocol = entry.protocol.name,
                    defaultModelId = entry.defaultModelId,
                    customModelId = entry.customModelId,
                    isEnabled = entry.isEnabled,
                    isCustom = entry.isCustom,
                    isLocal = entry.isLocal,
                    supportsModelDiscovery = existing?.supportsModelDiscovery ?: preset?.supportsModelDiscovery ?: true,
                    supportsStreaming = existing?.supportsStreaming ?: true,
                    supportsToolCalling = existing?.supportsToolCalling ?: true,
                    allowInsecureHttp = entry.allowInsecureHttp,
                    connectionStatus = if (entry.apiKeys.isNotEmpty() || entry.isLocal) {
                        ConnectionStatus.CONFIGURED.name
                    } else {
                        existing?.connectionStatus ?: ConnectionStatus.CONFIGURED.name
                    }
                )
                providerDao.upsert(entity)
                val existingSecrets = apiKeyDao.observeForProvider(entry.id).first()
                    .map { keyStore.retrieveSecret(it.id).trim() }
                    .filter { it.isNotEmpty() }
                    .toMutableSet()
                val hadNoKeys = existingSecrets.isEmpty()
                entry.apiKeys.forEachIndexed { idx, rawKey ->
                    val trimmed = rawKey.trim()
                    if (trimmed.isNotEmpty() && existingSecrets.add(trimmed)) {
                        val isPrimary = hadNoKeys && idx == 0
                        val label = if (isPrimary) "Primary Key" else "Backup Key ${existingSecrets.size}"
                        addApiKeyFn(entry.id, label, trimmed, isPrimary)
                    }
                }
                entry.modelIds.forEach { modelId ->
                    addManualModelFn(entry.id, modelId, modelId == entry.defaultModelId)
                }
                importedCount++
            }
            importedCount to parsed.fallbackOrder
        }
    }

    // Permissions, Commands, Skills, MCP, Background Tasks
    val permissionRules: Flow<List<PermissionRuleEntity>> = db.permissionRuleDao().observeAll()
    suspend fun upsertPermissionRule(rule: PermissionRuleEntity) = db.permissionRuleDao().upsert(rule)
    suspend fun deletePermissionRule(id: String) = db.permissionRuleDao().deleteById(id)

    val customCommands: Flow<List<CustomCommandEntity>> = db.customCommandDao().observeAll()
    suspend fun upsertCustomCommand(cmd: CustomCommandEntity) = db.customCommandDao().upsert(cmd)
    suspend fun deleteCustomCommand(id: String) = db.customCommandDao().deleteById(id)

    val skills: Flow<List<SkillEntity>> = db.skillDao().observeAll()
    suspend fun upsertSkill(skill: SkillEntity) = db.skillDao().upsert(skill)
    suspend fun deleteSkill(id: String) = db.skillDao().deleteById(id)

    val mcpServers: Flow<List<McpServerEntity>> = db.mcpServerDao().observeAll()
    suspend fun upsertMcpServer(server: McpServerEntity) = mcpServerRepository.upsertRaw(server)
    suspend fun deleteMcpServer(id: String) = mcpServerManager.deleteServer(id)

    val backgroundTasks: Flow<List<BackgroundTaskEntity>> =
        backgroundCoordinator?.allTasks ?: db.backgroundTaskDao().observeAll()
    val activeBackgroundTasks: Flow<List<BackgroundTaskEntity>> =
        backgroundCoordinator?.activeTasks ?: emptyFlow()
}
