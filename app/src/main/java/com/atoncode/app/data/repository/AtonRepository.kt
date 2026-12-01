package com.atoncode.app.data.repository

import android.net.Uri
import com.atoncode.app.core.agent.AgentRunManager
import com.atoncode.app.core.agent.RoomAgentStore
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
import com.atoncode.app.core.database.AgentTaskEntity
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.AtonDatabase
import com.atoncode.app.core.database.BackgroundTaskEntity
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.FileChangeEntity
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
import com.atoncode.app.data.preferences.FallbackModelTarget
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import com.atoncode.app.domain.model.ContextStrategy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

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
    backgroundPlatformBridge: BackgroundPlatformBridge? = null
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

    val agentRunManager: AgentRunManager = AgentRunManager(
        store = RoomAgentStore(db, preferencesRepository),
        secretRetriever = { keyId -> keyStore.retrieveSecret(keyId) },
        adapterRegistry = adapterRegistry,
        storageResolver = { projectId -> resolveProjectStorage(projectId) },
        keySelectionManager = keySelectionManager,
        terminalEngine = terminalEngine,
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
        projectSkillsProvider = { projectId -> loadProjectConfig(projectId).skills }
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
    fun observeAgentTasks(sessionId: String): Flow<List<AgentTaskEntity>> = db.agentTaskDao().observeForSession(sessionId)
    fun observeFileChanges(sessionId: String): Flow<List<FileChangeEntity>> = db.fileChangeDao().observeForSession(sessionId)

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
        db.fileChangeDao().deleteForSession(sessionId)
        db.agentTaskDao().deleteForSession(sessionId)
        db.messageDao().deleteForSession(sessionId)
        db.sessionDao().deleteById(sessionId)
    }

    suspend fun clearAllSessions() {
        db.toolExecutionDao().clearAll()
        db.fileChangeDao().clearAll()
        db.agentTaskDao().clearAll()
        db.messageDao().clearAll()
        db.sessionDao().clearAll()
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
        temperature: Float? = 0.2f
    ): Flow<SessionStreamUpdate> = chatRepository.sendMessage(
        sessionId = sessionId,
        content = content,
        attachments = attachments,
        attachmentSummary = attachmentSummary,
        autoFallbackEnabled = autoFallbackEnabled,
        maxHistoryMessages = maxHistoryMessages,
        contextStrategy = contextStrategy,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature
    )

    fun regenerateLastResponse(
        sessionId: String,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: com.atoncode.app.domain.model.ContextStrategy = com.atoncode.app.domain.model.ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f
    ): Flow<SessionStreamUpdate> = chatRepository.regenerateLastResponse(
        sessionId = sessionId,
        autoFallbackEnabled = autoFallbackEnabled,
        maxHistoryMessages = maxHistoryMessages,
        contextStrategy = contextStrategy,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature
    )

    fun retryFailedMessage(
        sessionId: String,
        failedMessageId: String,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: com.atoncode.app.domain.model.ContextStrategy = com.atoncode.app.domain.model.ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f
    ): Flow<SessionStreamUpdate> = chatRepository.retryFailedMessage(
        sessionId = sessionId,
        failedMessageId = failedMessageId,
        autoFallbackEnabled = autoFallbackEnabled,
        maxHistoryMessages = maxHistoryMessages,
        contextStrategy = contextStrategy,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature
    )

    fun continueAssistantMessage(
        sessionId: String,
        messageId: String,
        autoFallbackEnabled: Boolean = true,
        maxHistoryMessages: Int = 12,
        contextStrategy: com.atoncode.app.domain.model.ContextStrategy = com.atoncode.app.domain.model.ContextStrategy.SLIDING_WINDOW,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f
    ): Flow<SessionStreamUpdate> = chatRepository.continueAssistantMessage(
        sessionId = sessionId,
        messageId = messageId,
        autoFallbackEnabled = autoFallbackEnabled,
        maxHistoryMessages = maxHistoryMessages,
        contextStrategy = contextStrategy,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature
    )

    suspend fun deleteMessage(sessionId: String, messageId: String) {
        chatRepository.deleteMessage(sessionId, messageId)
    }

    suspend fun summarizeOlderContext(
        sessionId: String,
        keepRecentCount: Int = 6,
        maxOutputTokens: Int = 1024,
        temperature: Float? = 0.2f
    ): Result<MessageEntity> {
        return chatRepository.summarizeOlderContext(sessionId, keepRecentCount, maxOutputTokens, temperature)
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
        customName: String
    ): ProjectEntity? {
        val cleanPath = displayPath.trim()
        val cleanName = customName.trim().ifBlank {
            cleanPath.trimEnd('/').substringAfterLast('/').substringAfterLast(':').trim()
        }
        if (cleanPath.isBlank() && cleanName.isBlank()) return null

        val allExisting = db.projectDao().observeAll().first()
        val matched = allExisting.firstOrNull { project ->
            (cleanPath.isNotBlank() && project.displayPath.equals(cleanPath, ignoreCase = true)) ||
                (cleanName.isNotBlank() && project.name.equals(cleanName, ignoreCase = true))
        }
        val now = System.currentTimeMillis()
        if (matched != null) {
            val updated = matched.copy(
                name = cleanName.ifBlank { matched.name },
                displayPath = cleanPath.ifBlank { matched.displayPath },
                lastOpenedAt = now
            )
            db.projectDao().upsert(updated)
            return updated
        }

        val resolvedName = cleanName.ifBlank { "Project" }
        val resolvedPath = cleanPath.ifBlank { "~/$resolvedName" }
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

    fun markSessionProjectOpened(projectId: String?) {
        if (!projectId.isNullOrBlank()) {
            _activeProjectId.value = projectId
        }
    }

    suspend fun resolveProjectStorage(projectId: String): ProjectStorageOperations? {
        val project = db.projectDao().getById(projectId) ?: return null
        val uri = project.treeUri.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { Uri.parse(raw) }.getOrNull()
        }
        if (uri != null && runCatching { fileManager.hasPersistedPermission(uri) }.getOrDefault(false)) {
            return SafProjectStorageBackend(fileManager, uri)
        }
        val localDir = project.displayPath.takeIf { it.isNotBlank() }?.let(::File)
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

    suspend fun getProject(projectId: String): ProjectEntity? = db.projectDao().getById(projectId)
    suspend fun touchProject(projectId: String) = db.projectDao().touch(projectId)
    suspend fun deleteProject(projectId: String) = db.projectDao().deleteById(projectId)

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
    data class ProvidersBackupPayload(
        val app: String = "ATON CODE",
        val version: Int = 1,
        val exportedAtMs: Long = System.currentTimeMillis(),
        val providers: List<ProviderBackupEntry> = emptyList(),
        val fallbackOrder: List<FallbackModelTarget> = emptyList()
    )

    private val backupJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun buildProvidersBackupJson(
        fallbackOrder: List<FallbackModelTarget>,
        includeKeys: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        buildBackupJsonInternal(
            allProviders = db.providerDao().observeAll().first(),
            allKeys = db.apiKeyMetadataDao().observeAll().first(),
            allModels = db.modelDao().observeAll().first(),
            keyStore = keyStore,
            fallbackOrder = fallbackOrder,
            includeKeys = includeKeys
        )
    }

    suspend fun importProvidersBackupJson(rawJson: String): Result<Pair<Int, List<FallbackModelTarget>>> =
        withContext(Dispatchers.IO) {
            importBackupJsonInternal(
                rawJson = rawJson,
                providerDao = db.providerDao(),
                apiKeyDao = db.apiKeyMetadataDao(),
                keyStore = keyStore,
                addApiKeyFn = { pid, label, rawKey, isDefault ->
                    addApiKey(pid, label, rawKey, isDefault)
                },
                addManualModelFn = { pid, modelId, setAsDefault ->
                    addManualModel(pid, modelId, setAsDefault = setAsDefault)
                }
            )
        }

    companion object {
        private val companionBackupJson = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }

        internal fun buildBackupJsonInternal(
            allProviders: List<ProviderEntity>,
            allKeys: List<ApiKeyMetadataEntity>,
            allModels: List<ModelEntity>,
            keyStore: SecureKeyStore,
            fallbackOrder: List<FallbackModelTarget>,
            includeKeys: Boolean
        ): String {
            val keysByProvider = allKeys.groupBy { it.providerId }
            val modelsByProvider = allModels.groupBy { it.providerId }

            val connected = allProviders.filter { p ->
                val pKeys = keysByProvider[p.id].orEmpty()
                pKeys.isNotEmpty() || p.isCustom || (p.isLocal && p.connectionStatus != ConnectionStatus.UNCONFIGURED.name)
            }
            val entries = connected.map { p ->
                val pKeys = keysByProvider[p.id].orEmpty()
                val pModels = modelsByProvider[p.id].orEmpty().map { it.modelId }.distinct()
                val plainKeys = if (includeKeys) {
                    pKeys.map { meta -> keyStore.retrieveSecret(meta.id) }.filter { it.isNotBlank() }
                } else {
                    emptyList()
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
            return companionBackupJson.encodeToString(
                ProvidersBackupPayload(
                    providers = entries,
                    fallbackOrder = fallbackOrder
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
            val payload = companionBackupJson.decodeFromString<ProvidersBackupPayload>(rawJson)
            var importedCount = 0
            payload.providers.forEach { entry ->
                val protocol = runCatching { ApiProtocol.valueOf(entry.protocol) }
                    .getOrDefault(ApiProtocol.OPENAI_CHAT_COMPLETIONS)
                val preset = ProviderCatalog.findPreset(entry.id)
                val targetId = if (preset != null && !preset.isCustom) preset.id else entry.id.ifBlank {
                    "custom_${UUID.randomUUID().toString().take(8)}"
                }
                val existing = providerDao.getById(targetId)
                val entity = ProviderEntity(
                    id = targetId,
                    name = entry.name.ifBlank { existing?.name ?: "Imported Provider" },
                    category = existing?.category ?: preset?.category ?: "Custom",
                    baseUrl = entry.baseUrl.ifBlank { existing?.baseUrl.orEmpty() },
                    protocol = protocol.name,
                    defaultModelId = entry.defaultModelId,
                    customModelId = entry.customModelId,
                    isEnabled = entry.isEnabled,
                    isCustom = entry.isCustom || preset == null || preset.isCustom,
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
                val existingSecrets = apiKeyDao.observeForProvider(targetId).first()
                    .map { keyStore.retrieveSecret(it.id).trim() }
                    .filter { it.isNotEmpty() }
                    .toMutableSet()
                val hadNoKeys = existingSecrets.isEmpty()
                entry.apiKeys.map { it.trim() }.filter { it.isNotBlank() }.forEachIndexed { idx, rawKey ->
                    if (existingSecrets.add(rawKey)) {
                        val label = if (hadNoKeys && idx == 0) "Primary Key" else "Backup Key ${existingSecrets.size}"
                        addApiKeyFn(targetId, label, rawKey, hadNoKeys && idx == 0)
                    }
                }
                entry.modelIds.filter { it.isNotBlank() }.forEachIndexed { idx, modelId ->
                    addManualModelFn(targetId, modelId, idx == 0)
                }
                importedCount++
            }
            importedCount to payload.fallbackOrder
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
