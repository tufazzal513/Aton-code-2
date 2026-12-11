package com.atoncode.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.commands.CommandTemplateParser
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.BackgroundTaskEntity
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.GitHubAccountEntity
import com.atoncode.app.core.database.McpServerEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.ProjectEntity
import com.atoncode.app.core.database.ProviderConnectionEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.files.ProjectLoadedConfig
import com.atoncode.app.core.github.GitHubDeviceCodeResponse
import com.atoncode.app.core.github.GitHubSecretRedactor
import com.atoncode.app.core.mcp.McpRuntimeSnapshot
import com.atoncode.app.core.mcp.McpToolPermissionOverride
import com.atoncode.app.core.mcp.McpToolRegistry
import com.atoncode.app.core.mcp.McpTransportType
import com.atoncode.app.core.shell.NativePtyProbe
import com.atoncode.app.core.shell.PrefixManager
import com.atoncode.app.core.shell.PtyEnvironment
import com.atoncode.app.core.ui.theme.AtonThemeSeed
import com.atoncode.app.core.ui.theme.BuiltInThemes
import com.atoncode.app.core.ui.theme.ThemeManager
import com.atoncode.app.data.preferences.AiResponseLanguage
import com.atoncode.app.data.preferences.FallbackModelTarget
import com.atoncode.app.data.preferences.UserPreferences
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.EditorAutosaveMode
import com.atoncode.app.domain.model.EditorColorScheme
import com.atoncode.app.domain.model.PermissionCategory
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ReasoningEffort
import com.atoncode.app.domain.model.TerminalApprovalMode
import com.atoncode.app.domain.model.ThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val providers: List<ProviderEntity> = emptyList(),
    val apiKeys: List<ApiKeyMetadataEntity> = emptyList(),
    val models: List<ModelEntity> = emptyList(),
    val providerConnections: List<ProviderConnectionEntity> = emptyList(),
    val permissionRules: List<PermissionRuleEntity> = emptyList(),
    val customCommands: List<CustomCommandEntity> = emptyList(),
    val skills: List<SkillEntity> = emptyList(),
    val mcpServers: List<McpServerEntity> = emptyList(),
    val mcpSnapshots: Map<String, McpRuntimeSnapshot> = emptyMap(),
    val backgroundTasks: List<BackgroundTaskEntity> = emptyList(),
    val projects: List<ProjectEntity> = emptyList(),
    val projectPermissionRules: List<PermissionRuleEntity> = emptyList(),
    val projectCustomCommands: List<CustomCommandEntity> = emptyList(),
    val projectSkills: List<SkillEntity> = emptyList(),
    val isTestingConnection: Boolean = false,
    val fetchingModelsProviderId: String? = null,
    val importProgress: Pair<Int, Int>? = null,
    val statusMessage: String? = null,
    val webSearchTestStatus: String? = null,
    val mcpInspectOutput: String? = null,
    val gitHubActiveAccount: GitHubAccountEntity? = null,
    val isVerifyingGitHubPat: Boolean = false,
    val gitHubPatError: String? = null,
    val gitHubDeviceCode: GitHubDeviceCodeResponse? = null,
    val isPollingGitHubDevice: Boolean = false,
    val gitHubAuthError: String? = null,
    val storageStatus: com.atoncode.app.data.repository.WorkspaceStorageStatus =
        com.atoncode.app.data.repository.WorkspaceStorageStatus(),
    /** Bundled Debian/PRoot environment. Null until the manager is reachable. */
    val linuxEnvironment: com.atoncode.app.core.linux.LinuxEnvironmentState =
        com.atoncode.app.core.linux.LinuxEnvironmentState()
)

class SettingsViewModel(
    private val repository: AtonRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val linuxEnvironment: com.atoncode.app.core.linux.LinuxEnvironmentManager? = null,
    /**
     * Installs the native Termux prefix. Null when the app was created without a
     * `Context` (unit tests); the section then reports "unavailable".
     */
    private val prefixManager: PrefixManager? = null,
    /** Path of the unpacked native libraries; holds `libtermux.so`. */
    private val nativeLibDir: String? = null
) : ViewModel() {

    private val asyncState = MutableStateFlow(Pair<Boolean, String?>(false, null))
    private val fetchingModelsState = MutableStateFlow<String?>(null)
    private val importProgressState = MutableStateFlow<Pair<Int, Int>?>(null)
    private val phase7InspectState = MutableStateFlow(Pair<String?, String?>(null, null))
    private val projectConfigState = MutableStateFlow(ProjectLoadedConfig())
    private val githubAuthBundleState = MutableStateFlow(GitHubSettingsBundle())
    private val linuxDiagnostics = MutableStateFlow<String?>(null)
    private var gitHubDevicePollJob: Job? = null

    /** Output of the last [runLinuxDiagnostics] call, shown on the settings card. */
    val linuxDiagnosticsState: StateFlow<String?> = linuxDiagnostics

    init {
        viewModelScope.launch {
            combine(
                repository.activeProjectId,
                repository.sessions,
                repository.projects
            ) { activePid, sessions, projects ->
                activePid
                    ?: sessions.firstOrNull { !it.projectId.isNullOrBlank() }?.projectId
                    ?: projects.maxByOrNull { it.lastOpenedAt }?.id
            }.collect { targetProjectId ->
                projectConfigState.value = repository.loadProjectConfig(targetProjectId)
            }
        }
    }

    private val configFlows = combine(
        preferencesRepository.preferencesFlow,
        repository.providers,
        repository.allApiKeys,
        repository.allModels,
        repository.providerConnections
    ) { prefs, providers, keys, models, connections ->
        ConfigBundle(prefs, providers, keys, models, connections)
    }

    private val toolFlows = combine(
        repository.permissionRules,
        repository.customCommands,
        repository.skills,
        repository.mcpServers,
        asyncState
    ) { rules, cmds, skills, mcp, async ->
        ToolBundle(rules, cmds, skills, mcp, async.first, async.second)
    }

    private val phase7RuntimeFlows = combine(
        repository.mcpServerManager.runtimeSnapshots,
        repository.backgroundTasks,
        repository.projects,
        phase7InspectState,
        fetchingModelsState
    ) { snaps, bgTasks, projects, inspectPair, fetchingId ->
        Phase7RuntimeBundle(snaps, bgTasks, projects, inspectPair.first, inspectPair.second, fetchingId)
    }

    private val gitHubFlow = combine(
        repository.gitHubRepository.authManager.activeAccountFlow,
        githubAuthBundleState
    ) { activeAccount, authBundle ->
        activeAccount to authBundle
    }

    private val extraMetaFlow = combine(
        projectConfigState,
        importProgressState,
        gitHubFlow
    ) { projCfg, importProgress, ghPair ->
        ExtraMetaBundle(projCfg, importProgress, ghPair.first, ghPair.second)
    }

    /** Bundled Linux environment state; a static value when unavailable. */
    private val linuxStateFlow: kotlinx.coroutines.flow.Flow<com.atoncode.app.core.linux.LinuxEnvironmentState> =
        linuxEnvironment?.state ?: kotlinx.coroutines.flow.flowOf(com.atoncode.app.core.linux.LinuxEnvironmentState())

    val uiState: StateFlow<SettingsUiState> = combine(
        configFlows,
        toolFlows,
        phase7RuntimeFlows,
        // Nested so the outer combine stays at five sources, which is the
        // largest overload kotlinx.coroutines provides with typed lambdas.
        combine(extraMetaFlow, linuxStateFlow) { extra, linux -> extra to linux },
        repository.workspaceStorageStatus
    ) { cfg, tools, p7, extraAndLinux, storageStatus ->
        val extra = extraAndLinux.first
        val linuxState = extraAndLinux.second
        val ghBundle = extra.gitHubBundle
        SettingsUiState(
            preferences = cfg.prefs,
            providers = cfg.providers,
            apiKeys = cfg.keys,
            models = cfg.models,
            providerConnections = cfg.connections,
            permissionRules = tools.rules,
            customCommands = tools.cmds,
            skills = tools.skills,
            mcpServers = tools.mcp,
            mcpSnapshots = p7.mcpSnapshots,
            backgroundTasks = p7.backgroundTasks,
            projects = p7.projects,
            projectPermissionRules = extra.projectConfig.permissionRules,
            projectCustomCommands = extra.projectConfig.commands,
            projectSkills = extra.projectConfig.skills,
            isTestingConnection = tools.isTesting,
            fetchingModelsProviderId = p7.fetchingModelsProviderId,
            importProgress = extra.importProgress,
            statusMessage = tools.statusMessage,
            webSearchTestStatus = p7.webSearchTestStatus,
            mcpInspectOutput = p7.mcpInspectOutput,
            gitHubActiveAccount = extra.gitHubActiveAccount,
            isVerifyingGitHubPat = ghBundle.isVerifyingPat,
            gitHubPatError = ghBundle.patError,
            gitHubDeviceCode = ghBundle.deviceCode,
            isPollingGitHubDevice = ghBundle.isPollingDevice,
            gitHubAuthError = ghBundle.authError,
            storageStatus = storageStatus,
            linuxEnvironment = linuxState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState(storageStatus = repository.workspaceStorageStatus.value)
    )

    val mcpToolRegistry: McpToolRegistry
        get() = repository.mcpServerManager.toolRegistry

    private data class ExtraMetaBundle(
        val projectConfig: ProjectLoadedConfig,
        val importProgress: Pair<Int, Int>?,
        val gitHubActiveAccount: GitHubAccountEntity?,
        val gitHubBundle: GitHubSettingsBundle
    )

    private data class GitHubSettingsBundle(
        val isVerifyingPat: Boolean = false,
        val patError: String? = null,
        val deviceCode: GitHubDeviceCodeResponse? = null,
        val isPollingDevice: Boolean = false,
        val authError: String? = null
    )

    fun hasNotificationPermission(): Boolean =
        repository.backgroundCoordinator?.hasNotificationPermission() ?: true

    private data class ConfigBundle(
        val prefs: UserPreferences,
        val providers: List<ProviderEntity>,
        val keys: List<ApiKeyMetadataEntity>,
        val models: List<ModelEntity>,
        val connections: List<ProviderConnectionEntity>
    )

    private data class ToolBundle(
        val rules: List<PermissionRuleEntity>,
        val cmds: List<CustomCommandEntity>,
        val skills: List<SkillEntity>,
        val mcp: List<McpServerEntity>,
        val isTesting: Boolean,
        val statusMessage: String?
    )

    private data class Phase7RuntimeBundle(
        val mcpSnapshots: Map<String, McpRuntimeSnapshot>,
        val backgroundTasks: List<BackgroundTaskEntity>,
        val projects: List<ProjectEntity>,
        val webSearchTestStatus: String?,
        val mcpInspectOutput: String?,
        val fetchingModelsProviderId: String?
    )

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    // ---- Theme gallery -----------------------------------------------------

    /** The gallery's list of themes plus the active id. */
    val themeManager: ThemeManager get() = preferencesRepository.themeManager

    val themeState: StateFlow<ThemeManager.State> = preferencesRepository.themeManager
        .stateFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ThemeManager.State(BuiltInThemes.all, BuiltInThemes.ATON_DARK_ID)
        )

    fun selectTheme(id: String) {
        viewModelScope.launch { preferencesRepository.themeManager.setActiveTheme(id) }
    }

    fun saveCustomTheme(seed: AtonThemeSeed) {
        viewModelScope.launch { preferencesRepository.themeManager.upsertCustomTheme(seed) }
    }

    fun applyCustomTheme(seed: AtonThemeSeed) {
        viewModelScope.launch {
            val id = preferencesRepository.themeManager.upsertCustomTheme(seed)
            preferencesRepository.themeManager.setActiveTheme(id)
        }
    }

    fun deleteCustomTheme(id: String) {
        viewModelScope.launch { preferencesRepository.themeManager.deleteCustomTheme(id) }
    }

    fun setAppLanguage(languageCode: String) {
        viewModelScope.launch { preferencesRepository.setAppLanguage(languageCode) }
    }

    fun setAutoApproveCommands(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoApproveCommands(enabled) }
    }

    fun setCommandTimeoutSeconds(seconds: Int) {
        viewModelScope.launch { preferencesRepository.setCommandTimeoutSeconds(seconds) }
    }

    fun setGitHubClientId(clientId: String) {
        viewModelScope.launch { preferencesRepository.setGithubClientId(clientId) }
    }

    fun connectGitHubWithPat(rawToken: String) {
        viewModelScope.launch {
            githubAuthBundleState.value = githubAuthBundleState.value.copy(
                isVerifyingPat = true,
                patError = null
            )
            val res = repository.gitHubRepository.authManager.connectWithPat(rawToken)
            res.fold(
                onSuccess = { authRes ->
                    githubAuthBundleState.value = githubAuthBundleState.value.copy(
                        isVerifyingPat = false,
                        patError = null
                    )
                    asyncState.value = asyncState.value.copy(
                        second = "Connected to GitHub as @${authRes.profile.login}"
                    )
                },
                onFailure = { err ->
                    val safeMsg = GitHubSecretRedactor.redact(err.message ?: "Unable to verify GitHub token.")
                    githubAuthBundleState.value = githubAuthBundleState.value.copy(
                        isVerifyingPat = false,
                        patError = safeMsg
                    )
                }
            )
        }
    }

    fun startGitHubDeviceFlow(clientId: String) {
        val cleanClientId = clientId.trim()
        if (cleanClientId.isEmpty()) {
            githubAuthBundleState.value = githubAuthBundleState.value.copy(
                authError = "Enter a GitHub OAuth Client ID first."
            )
            return
        }
        gitHubDevicePollJob?.cancel()
        gitHubDevicePollJob = viewModelScope.launch {
            preferencesRepository.setGithubClientId(cleanClientId)
            githubAuthBundleState.value = githubAuthBundleState.value.copy(
                isPollingDevice = true,
                authError = null,
                deviceCode = null
            )
            val codeRes = repository.gitHubRepository.authManager.requestDeviceCode(
                clientId = cleanClientId,
                scopes = listOf("repo", "read:user")
            )
            if (codeRes.isFailure) {
                val safeMsg = GitHubSecretRedactor.redact(
                    codeRes.exceptionOrNull()?.message ?: "Failed to request GitHub device code."
                )
                githubAuthBundleState.value = githubAuthBundleState.value.copy(
                    isPollingDevice = false,
                    authError = safeMsg
                )
                return@launch
            }
            val code = codeRes.getOrThrow()
            githubAuthBundleState.value = githubAuthBundleState.value.copy(
                deviceCode = code,
                isPollingDevice = true,
                authError = null
            )
            val pollRes = repository.gitHubRepository.authManager.pollDeviceAccessToken(
                clientId = cleanClientId,
                deviceCode = code.deviceCode,
                initialIntervalSeconds = code.intervalSeconds,
                expiresInSeconds = code.expiresInSeconds
            )
            pollRes.fold(
                onSuccess = { authRes ->
                    githubAuthBundleState.value = githubAuthBundleState.value.copy(
                        deviceCode = null,
                        isPollingDevice = false,
                        authError = null
                    )
                    asyncState.value = asyncState.value.copy(
                        second = "Connected to GitHub as @${authRes.profile.login}"
                    )
                },
                onFailure = { err ->
                    val safeMsg = GitHubSecretRedactor.redact(
                        err.message ?: "GitHub authorization did not complete."
                    )
                    githubAuthBundleState.value = githubAuthBundleState.value.copy(
                        isPollingDevice = false,
                        authError = safeMsg
                    )
                }
            )
        }
    }

    fun cancelGitHubDeviceFlow() {
        gitHubDevicePollJob?.cancel()
        gitHubDevicePollJob = null
        githubAuthBundleState.value = githubAuthBundleState.value.copy(
            deviceCode = null,
            isPollingDevice = false,
            authError = null
        )
    }

    fun disconnectGitHub() {
        gitHubDevicePollJob?.cancel()
        gitHubDevicePollJob = null
        viewModelScope.launch {
            val activeId = repository.gitHubRepository.authManager.getActiveAccount()?.id
            if (!activeId.isNullOrBlank()) {
                repository.gitHubRepository.authManager.disconnectAccount(activeId)
            }
            repository.gitHubRepository.clearSelection()
            githubAuthBundleState.value = GitHubSettingsBundle()
            asyncState.value = asyncState.value.copy(second = "GitHub disconnected")
        }
    }

    fun setDefaultAgentMode(mode: AgentMode) {
        viewModelScope.launch { preferencesRepository.setDefaultAgentMode(mode) }
    }

    fun setReasoningEffort(effort: ReasoningEffort) {
        viewModelScope.launch { preferencesRepository.setReasoningEffort(effort) }
    }

    fun setContextCompactionLimit(limit: Int) {
        viewModelScope.launch { preferencesRepository.setContextCompactionLimit(limit) }
    }

    fun setMaxOutputTokens(tokens: Int) {
        viewModelScope.launch { preferencesRepository.setMaxOutputTokens(tokens) }
    }

    fun setTemperature(temperature: Float) {
        viewModelScope.launch { preferencesRepository.setTemperature(temperature) }
    }

    fun setContextStrategy(strategy: ContextStrategy) {
        viewModelScope.launch { preferencesRepository.setContextStrategy(strategy) }
    }

    fun setAiResponseLanguage(language: AiResponseLanguage) {
        viewModelScope.launch { preferencesRepository.setAiResponseLanguage(language) }
    }

    fun setAutoKeyFallback(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoKeyFallback(enabled) }
    }

    fun setBackgroundWorkEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBackgroundWorkEnabled(enabled) }
    }

    fun setBackgroundNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBackgroundNotificationsEnabled(enabled) }
    }

    fun setVoiceCompletionEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setVoiceCompletionEnabled(enabled) }
    }

    fun setEditorFontSizeSp(sizeSp: Int) {
        viewModelScope.launch { preferencesRepository.setEditorFontSizeSp(sizeSp) }
    }

    fun setEditorTabSize(tabSize: Int) {
        viewModelScope.launch { preferencesRepository.setEditorTabSize(tabSize) }
    }

    fun setEditorInsertSpaces(insertSpaces: Boolean) {
        viewModelScope.launch { preferencesRepository.setEditorInsertSpaces(insertSpaces) }
    }

    fun setEditorWordWrap(wordWrap: Boolean) {
        viewModelScope.launch { preferencesRepository.setEditorWordWrap(wordWrap) }
    }

    fun setEditorShowLineNumbers(showLineNumbers: Boolean) {
        viewModelScope.launch { preferencesRepository.setEditorShowLineNumbers(showLineNumbers) }
    }

    fun setEditorAutosaveMode(mode: EditorAutosaveMode) {
        viewModelScope.launch { preferencesRepository.setEditorAutosaveMode(mode) }
    }

    fun setEditorAutoCloseBrackets(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setEditorAutoCloseBrackets(enabled) }
    }

    fun setEditorShowWhitespace(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setEditorShowWhitespace(enabled) }
    }

    fun setEditorFoldArrows(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setEditorFoldArrows(enabled) }
    }

    fun setEditorColorScheme(scheme: EditorColorScheme) {
        viewModelScope.launch { preferencesRepository.setEditorColorScheme(scheme) }
    }

    fun setProjectTreeShowHidden(showHidden: Boolean) {
        viewModelScope.launch { preferencesRepository.setProjectTreeShowHidden(showHidden) }
    }

    fun setProjectTreeShowDetails(showDetails: Boolean) {
        viewModelScope.launch { preferencesRepository.setProjectTreeShowDetails(showDetails) }
    }

    fun setWebSearchConfig(
        enabled: Boolean,
        provider: String,
        apiUrl: String,
        newRawApiKey: String? = null,
        clearApiKey: Boolean = false,
        maxResults: Int = 5
    ) {
        viewModelScope.launch {
            val repo = repository.webSearchRepository
            if (repo != null) {
                repo.saveConfiguration(enabled, provider, apiUrl, newRawApiKey, clearApiKey, maxResults).fold(
                    onSuccess = { msg -> asyncState.value = asyncState.value.copy(second = msg) },
                    onFailure = { err -> asyncState.value = asyncState.value.copy(second = err.message ?: "Invalid search config") }
                )
            } else {
                preferencesRepository.setWebSearchConfig(enabled, provider, apiUrl, null, maxResults)
                asyncState.value = asyncState.value.copy(second = "Web search settings saved")
            }
        }
    }

    fun testWebSearchConnection(
        provider: String,
        apiUrl: String,
        candidateApiKey: String?,
        maxResults: Int
    ) {
        val repo = repository.webSearchRepository ?: return
        viewModelScope.launch {
            asyncState.value = true to null
            phase7InspectState.value = phase7InspectState.value.copy(first = null)
            repo.testConnection(provider, apiUrl, candidateApiKey, maxResults).fold(
                onSuccess = { res ->
                    asyncState.value = false to null
                    phase7InspectState.value = phase7InspectState.value.copy(
                        first = "Connected to ${res.provider}: ${res.results.size} result(s) in ${res.latencyMs}ms"
                    )
                },
                onFailure = { err ->
                    asyncState.value = false to null
                    phase7InspectState.value = phase7InspectState.value.copy(
                        first = err.message ?: "Web search test failed."
                    )
                }
            )
        }
    }

    fun setDefaultProviderAndModel(providerId: String, modelId: String) {
        viewModelScope.launch {
            preferencesRepository.setDefaultProviderAndModel(providerId, modelId)
            if (modelId.isNotBlank()) {
                repository.addManualModel(providerId, modelId, setAsDefault = true)
            }
            asyncState.value = asyncState.value.copy(second = "Default model updated")
        }
    }

    fun testDefaultProviderConnection() {
        val state = uiState.value
        val provider = state.providers.firstOrNull { it.id == state.preferences.defaultProviderId }
            ?: state.providers.firstOrNull()
        if (provider == null) {
            asyncState.value = false to "No provider configured yet."
            return
        }
        viewModelScope.launch {
            asyncState.value = true to null
            repository.testProviderConnection(provider, state.preferences.autoKeyFallback).fold(
                onSuccess = { msg -> asyncState.value = false to "${provider.name}: $msg" },
                onFailure = { err -> asyncState.value = false to "${provider.name}: ${err.message ?: "Connection failed"}" }
            )
        }
    }

    fun toggleProviderEnabled(provider: ProviderEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setProviderEnabled(provider, enabled)
            if (enabled) {
                val activeModel = provider.customModelId.ifBlank { provider.defaultModelId }
                if (activeModel.isNotBlank()) {
                    preferencesRepository.setDefaultProviderAndModel(provider.id, activeModel)
                }
            }
        }
    }

    fun saveCustomOrEditedProvider(
        existingId: String?,
        presetId: String?,
        name: String,
        baseUrl: String,
        protocol: ApiProtocol,
        modelIdsCsv: String,
        rawApiKey: String,
        allowInsecureHttp: Boolean,
        onCompleted: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.upsertCustomOrEditedProvider(
                existingId = existingId,
                presetId = presetId,
                name = name,
                baseUrl = baseUrl,
                protocol = protocol,
                modelIdsCsv = modelIdsCsv,
                rawApiKey = rawApiKey,
                allowInsecureHttp = allowInsecureHttp
            ).fold(
                onSuccess = { saved ->
                    val defaultModel = saved.customModelId.ifBlank { saved.defaultModelId }
                    if (defaultModel.isNotBlank()) {
                        preferencesRepository.setDefaultProviderAndModel(saved.id, defaultModel)
                    }
                    val label = if (existingId != null) "Provider updated ✓" else "Provider added ✓"
                    asyncState.value = asyncState.value.copy(second = label)
                    onCompleted()
                },
                onFailure = { err ->
                    asyncState.value = asyncState.value.copy(second = err.message ?: "Could not save provider")
                }
            )
        }
    }

    fun deleteOrDisconnectProvider(providerId: String) {
        viewModelScope.launch {
            repository.disconnectOrDeleteProvider(providerId)
            preferencesRepository.removeFallbacksForProvider(providerId)
            asyncState.value = asyncState.value.copy(second = "Provider removed")
        }
    }

    fun fetchModelsForProvider(providerId: String) {
        viewModelScope.launch {
            fetchingModelsState.value = providerId
            repository.discoverModels(providerId).fold(
                onSuccess = { list ->
                    fetchingModelsState.value = null
                    asyncState.value = asyncState.value.copy(second = "${list.size} models found ✓")
                },
                onFailure = { err ->
                    fetchingModelsState.value = null
                    asyncState.value = asyncState.value.copy(second = err.message ?: "Failed to fetch models")
                }
            )
        }
    }

    suspend fun discoverUnsavedEndpointModels(
        baseUrl: String,
        protocol: ApiProtocol,
        rawApiKey: String,
        allowInsecureHttp: Boolean
    ): Result<List<String>> {
        return repository.discoverUnsavedEndpointModels(
            baseUrl = baseUrl,
            protocol = protocol,
            rawApiKey = rawApiKey,
            allowInsecureHttp = allowInsecureHttp
        ).map { list -> list.map { it.modelId } }
    }

    fun addProviderApiKey(providerId: String, rawKey: String) {
        viewModelScope.launch {
            val count = uiState.value.apiKeys.count { it.providerId == providerId }
            val label = if (count == 0) "Primary Key" else "Backup Key ${count + 1}"
            runCatching {
                repository.addApiKey(providerId, label, rawKey, isDefault = count == 0)
            }.onFailure { err ->
                asyncState.value = asyncState.value.copy(second = err.message ?: "Failed to store key")
            }
        }
    }

    fun deleteProviderApiKey(keyId: String) {
        viewModelScope.launch {
            repository.deleteApiKey(keyId)
        }
    }

    fun addFallbackModel(providerId: String, providerName: String, modelId: String) {
        viewModelScope.launch {
            preferencesRepository.addFallbackTarget(
                FallbackModelTarget(providerId = providerId, providerName = providerName, modelId = modelId)
            )
        }
    }

    fun moveFallbackModel(index: Int, delta: Int) {
        viewModelScope.launch {
            preferencesRepository.moveFallbackTarget(index, delta)
        }
    }

    fun removeFallbackModel(index: Int) {
        viewModelScope.launch {
            preferencesRepository.removeFallbackTarget(index)
        }
    }

    fun resetLimitFlags() {
        viewModelScope.launch {
            val count = repository.resetAllKeyLimitFlags()
            asyncState.value = asyncState.value.copy(
                second = if (count > 0) "Limit flags reset ($count key(s))" else "Limit flags reset ✓"
            )
        }
    }

    suspend fun buildProvidersBackupJson(includeKeys: Boolean = false): String {
        val prefs = uiState.value.preferences
        return repository.buildProvidersBackupJson(
            fallbackOrder = prefs.fallbackOrder,
            includeKeys = includeKeys,
            activeProviderId = prefs.defaultProviderId,
            autoSwitch = prefs.autoKeyFallback
        )
    }

    fun importProvidersBackupJson(rawJson: String) {
        viewModelScope.launch {
            importProgressState.value = 0 to 1
            repository.importProvidersBackupJsonWithSummary(
                rawJson = rawJson,
                onProgress = { completed, total ->
                    importProgressState.value = completed to total.coerceAtLeast(1)
                }
            ).fold(
                onSuccess = { result ->
                    importProgressState.value = null
                    if (result.autoSwitch != null) {
                        preferencesRepository.setAutoKeyFallback(result.autoSwitch)
                    }
                    if (!result.activeProviderId.isNullOrBlank()) {
                        preferencesRepository.setDefaultProviderAndModel(
                            result.activeProviderId,
                            result.activeModelId.orEmpty()
                        )
                    }
                    if (result.fallbackOrder.isNotEmpty()) {
                        preferencesRepository.setFallbackOrder(result.fallbackOrder)
                    }
                    asyncState.value = asyncState.value.copy(
                        second = result.formatSummaryMessage()
                    )
                },
                onFailure = { err ->
                    importProgressState.value = null
                    asyncState.value = asyncState.value.copy(
                        second = err.message ?: "Invalid backup JSON"
                    )
                }
            )
        }
    }

    fun setPermissionMode(mode: PermissionMode) {
        viewModelScope.launch {
            preferencesRepository.setPermissionMode(mode)
            asyncState.value = asyncState.value.copy(second = "Permission mode: ${mode.label}")
        }
    }

    fun updatePermissionRule(category: PermissionCategory, scope: String, decision: PermissionDecision) {
        viewModelScope.launch {
            repository.upsertPermissionRule(
                PermissionRuleEntity(
                    id = "${scope.lowercase()}_${category.name.lowercase()}",
                    category = category.name,
                    scope = scope,
                    decision = decision.name
                )
            )
        }
    }

    fun addCustomPatternPermissionRule(
        toolKey: String,
        pattern: String,
        decision: PermissionDecision
    ) {
        viewModelScope.launch {
            val cleanTool = toolKey.trim().lowercase().ifBlank { "shell" }
            val cleanPattern = pattern.trim().ifBlank { "*" }
            val category = when (cleanTool) {
                "shell" -> PermissionCategory.EXECUTE_COMMANDS
                "edit" -> PermissionCategory.EDIT_FILES
                "read" -> PermissionCategory.READ_FILES
                "webfetch", "websearch" -> PermissionCategory.NETWORK_REQUESTS
                "mcp" -> PermissionCategory.MCP_TOOLS
                "external_directory" -> PermissionCategory.EXTERNAL_FILES
                else -> PermissionCategory.EXECUTE_COMMANDS
            }
            val scopeValue = "$cleanTool:$cleanPattern"
            val id = "rule_${cleanTool}_${UUID.randomUUID().toString().take(8)}"
            repository.upsertPermissionRule(
                PermissionRuleEntity(
                    id = id,
                    category = category.name,
                    scope = scopeValue,
                    decision = decision.name
                )
            )
            asyncState.value = asyncState.value.copy(second = "Permission rule added")
        }
    }

    fun deletePermissionRule(id: String) {
        viewModelScope.launch {
            repository.deletePermissionRule(id)
        }
    }

    fun disconnectWorkspace() {
        viewModelScope.launch {
            preferencesRepository.setTerminalDefaultWorkingDir("")
            preferencesRepository.clearGitHubSelection()
            asyncState.value = asyncState.value.copy(second = "Workspace disconnected")
        }
    }

    // --- Bundled Linux environment -----------------------------------------

    /**
     * Unpacks the Debian rootfs. Progress is published through
     * [LinuxEnvironmentManager.state], so the UI needs no polling.
     */
    fun installLinuxEnvironment() {
        val manager = linuxEnvironment ?: run {
            asyncState.value = asyncState.value.copy(second = "Linux environment is unavailable in this build.")
            return
        }
        viewModelScope.launch {
            manager.refresh()
            val result = manager.install()
            if (result.isFailure) {
                asyncState.value = asyncState.value.copy(
                    second = "Linux setup failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
                )
            } else {
                asyncState.value = asyncState.value.copy(second = "Linux environment installed")
            }
        }
    }

    fun resetLinuxEnvironment() {
        val manager = linuxEnvironment ?: return
        viewModelScope.launch {
            val result = manager.reset()
            asyncState.value = asyncState.value.copy(
                second = if (result.isSuccess) "Linux filesystem removed" else "Could not remove the Linux filesystem"
            )
        }
    }

    fun refreshLinuxEnvironment() {
        val manager = linuxEnvironment ?: return
        viewModelScope.launch { manager.refresh() }
    }

    /** Runs the environment's self-check and shows the output on the card. */
    fun runLinuxDiagnostics() {
        val manager = linuxEnvironment ?: return
        viewModelScope.launch {
            val report = manager.diagnose()
            linuxDiagnostics.value = report
        }
    }

    fun clearLinuxDiagnostics() {
        linuxDiagnostics.value = null
    }

    // --- Native Termux prefix (libtermux.so PTY, no PRoot) ------------------

    /** True when this build packaged `libtermux.so` for the device's ABI. */
    fun nativePtyAvailable(): Boolean = PtyEnvironment.hasLibtermux(nativeLibDir)

    /**
     * True when the native Termux prefix has already been extracted. Used by the
     * settings status strip so a slim build (no PRoot, no Debian rootfs) does not
     * permanently read "not installed" after the prefix was installed fine.
     */
    fun nativePrefixInstalled(): Boolean = prefixManager?.isInstalled() ?: false

    /**
     * Runs a real command through the native pseudo-terminal and prints what
     * came back.
     *
     * This is the spike that decides whether the native-prefix path is viable on
     * this device: `libtermux.so` creates the pty with `fork()`+`setsid()` inside
     * the app process, and on some 32-bit builds that can fail with `ENOSYS`.
     * The probe's output is the evidence, so it is printed verbatim rather than
     * summarised.
     */
    fun runNativePtyProbe() {
        viewModelScope.launch {
            val env = PtyEnvironment.inspect(nativeLibDir)
            val body = buildString {
                appendLine("=== Native PTY self-check ===")
                appendLine("ABIs: ${env.supportedAbis.joinToString(", ").ifBlank { "unknown" }}")
                appendLine("Primary ABI: ${env.primaryAbi.ifBlank { "unknown" }}")
                appendLine("64-bit process: ${env.is64Bit}")
                appendLine("SDK: ${env.sdkInt}")
                appendLine("Seccomp mode: ${env.seccompMode}")
                appendLine("libtermux.so: ${env.libtermuxPath ?: "not packaged for this ABI"}")
                if (!env.hasLibtermux) {
                    appendLine()
                    appendLine("Native PTY unavailable: libtermux.so is missing.")
                    appendLine("The APK was built without the armeabi-v7a library.")
                } else {
                    appendLine("Running /system/bin/sh on the pty…")
                    appendLine()
                    val result = kotlinx.coroutines.withContext(
                        kotlinx.coroutines.Dispatchers.IO
                    ) { NativePtyProbe().run() }
                    appendLine("pty created: ${result.ptyCreated}")
                    appendLine("pid: ${result.pid}")
                    appendLine("exit code: ${result.exitCode ?: "none"}")
                    result.error?.let { appendLine("error: $it") }
                    appendLine()
                    appendLine("--- output ---")
                    appendLine(result.output.trim())
                }
                linuxEnvironment?.let { manager ->
                    appendLine()
                    appendLine(manager.diagnose())
                }
            }
            linuxDiagnostics.value = body
        }
    }

    /**
     * Extracts the bundled Termux bootstrap into the app's data directory and
     * writes the apt/dpkg configuration the prefix needs.
     */
    fun installNativePrefix() {
        val manager = prefixManager ?: run {
            asyncState.value = asyncState.value.copy(second = "Native prefix is unavailable in this build.")
            return
        }
        viewModelScope.launch {
            linuxDiagnostics.value = "Extracting the Termux bootstrap… this can take a minute."
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                manager.install()
            }
            val body = buildString {
                appendLine("=== Native prefix install ===")
                appendLine(result.message)
                appendLine()
                if (result.success && manager.layout.bash.isFile) {
                    appendLine("Running bash --version on the pty…")
                    appendLine()
                    val probe = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        NativePtyProbe().run(
                            shellPath = manager.layout.bash.absolutePath,
                            cwd = manager.layout.homeDir.absolutePath,
                            command = "echo ATON_PREFIX_OK; echo \$PREFIX; bash --version | head -n 1; id",
                            environment = NativePtyProbe.prefixEnvironment(
                                prefixPath = "${manager.guestFilesDir}/usr",
                                homePath = "${manager.guestFilesDir}/home"
                            )
                        )
                    }
                    appendLine("pty created: ${probe.ptyCreated}")
                    appendLine("exit code: ${probe.exitCode ?: "none"}")
                    probe.error?.let { appendLine("error: $it") }
                    appendLine()
                    appendLine("--- output ---")
                    appendLine(probe.output.trim())
                }
                appendLine()
                manager.statusLines().forEach { appendLine(it) }
            }
            linuxDiagnostics.value = body
            asyncState.value = asyncState.value.copy(second = result.message)
        }
    }

    // --- Terminal behaviour -------------------------------------------------
    // These six values were already read by TerminalEngineConfig and the
    // terminal screen, but nothing could change them from the UI.

    fun setTerminalApprovalMode(mode: TerminalApprovalMode) {
        viewModelScope.launch { preferencesRepository.setTerminalApprovalMode(mode) }
    }

    fun setTerminalAutoScroll(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setTerminalAutoScroll(enabled) }
    }

    fun setTerminalFontSizeSp(sizeSp: Int) {
        viewModelScope.launch { preferencesRepository.setTerminalFontSizeSp(sizeSp) }
    }

    fun setTerminalHistoryEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setTerminalHistoryEnabled(enabled) }
    }

    fun setTerminalOutputLineLimit(limit: Int) {
        viewModelScope.launch { preferencesRepository.setTerminalOutputLineLimit(limit) }
    }

    fun setTerminalTimeoutSeconds(seconds: Int) {
        viewModelScope.launch { preferencesRepository.setTerminalTimeoutSeconds(seconds) }
    }

    fun saveCustomCommand(id: String?, name: String, desc: String, instructions: String, enabled: Boolean) {
        viewModelScope.launch {
            val cleanName = CommandTemplateParser.normalizeCommandName(name)
            if (cleanName.isBlank()) {
                asyncState.value = asyncState.value.copy(second = "Command name must contain letters or digits.")
                return@launch
            }
            val placeholders = CommandTemplateParser.extractPlaceholders(instructions)
            repository.upsertCustomCommand(
                CustomCommandEntity(
                    id = id ?: "cmd_${UUID.randomUUID().toString().take(8)}",
                    name = cleanName,
                    description = desc.trim(),
                    promptInstructions = instructions.trim(),
                    isEnabled = enabled,
                    placeholderHint = if (placeholders.isEmpty()) "{{input}}" else placeholders.joinToString(", ") { "{{$it}}" },
                    updatedAt = System.currentTimeMillis()
                )
            )
            asyncState.value = asyncState.value.copy(second = "Saved command $cleanName")
        }
    }

    fun deleteCustomCommand(id: String) {
        viewModelScope.launch { repository.deleteCustomCommand(id) }
    }

    fun saveSkill(
        id: String?,
        name: String,
        description: String,
        instructions: String,
        enabled: Boolean,
        priority: Int = 50,
        triggersText: String = "",
        tokenBudgetChars: Int = 2400
    ) {
        viewModelScope.launch {
            val triggers = triggersText.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val entity = repository.skillRepository.saveSkill(
                id = id,
                name = name,
                description = description,
                instructions = instructions,
                isEnabled = enabled,
                priority = priority,
                triggers = triggers,
                tokenBudgetChars = tokenBudgetChars
            )
            asyncState.value = asyncState.value.copy(
                second = if (entity.isValid) "Saved skill '${entity.name}'" else entity.validationError
            )
        }
    }

    fun importSkillMarkdown(rawMarkdown: String) {
        viewModelScope.launch {
            repository.skillRepository.importMarkdownSkill(rawMarkdown).fold(
                onSuccess = { asyncState.value = asyncState.value.copy(second = "Imported skill '${it.name}'") },
                onFailure = { asyncState.value = asyncState.value.copy(second = it.message ?: "Failed to import skill") }
            )
        }
    }

    fun deleteSkill(id: String) {
        viewModelScope.launch { repository.deleteSkill(id) }
    }

    fun saveMcpServer(
        id: String?,
        name: String,
        endpoint: String,
        transport: McpTransportType,
        authHeader: String,
        clearAuthHeader: Boolean,
        enabled: Boolean,
        allowLocalNetwork: Boolean
    ) {
        viewModelScope.launch {
            repository.mcpServerManager.saveServer(
                id = id,
                name = name,
                endpoint = endpoint,
                transport = transport,
                newAuthHeader = authHeader.takeIf { it.isNotBlank() },
                clearAuthHeader = clearAuthHeader,
                isEnabled = enabled,
                allowLocalNetwork = allowLocalNetwork
            ).fold(
                onSuccess = { asyncState.value = asyncState.value.copy(second = "Saved MCP server '${it.name}'") },
                onFailure = { asyncState.value = asyncState.value.copy(second = it.message ?: "Failed to save MCP server") }
            )
        }
    }

    fun connectMcpServer(serverId: String) {
        viewModelScope.launch {
            repository.mcpServerManager.connectAndDiscover(serverId).fold(
                onSuccess = { snap ->
                    asyncState.value = asyncState.value.copy(
                        second = "Connected (${snap.tools.size} tool(s), ${snap.resources.size} resource(s))"
                    )
                },
                onFailure = { err ->
                    asyncState.value = asyncState.value.copy(second = err.message ?: "MCP connection failed")
                }
            )
        }
    }

    fun disconnectMcpServer(serverId: String) {
        viewModelScope.launch {
            repository.mcpServerManager.disconnect(serverId)
            asyncState.value = asyncState.value.copy(second = "Disconnected MCP server")
        }
    }

    fun setMcpToolPermission(serverId: String, toolName: String, override: McpToolPermissionOverride) {
        viewModelScope.launch {
            repository.mcpServerManager.setToolPermissionOverride(serverId, toolName, override)
        }
    }

    fun readMcpResource(serverId: String, uri: String) {
        viewModelScope.launch {
            repository.mcpServerManager.readResource(serverId, uri).fold(
                onSuccess = { res -> phase7InspectState.value = phase7InspectState.value.copy(second = res.textContent) },
                onFailure = { err -> phase7InspectState.value = phase7InspectState.value.copy(second = "Error: ${err.message}") }
            )
        }
    }

    fun previewMcpPrompt(serverId: String, promptName: String) {
        viewModelScope.launch {
            repository.mcpServerManager.getPrompt(serverId, promptName).fold(
                onSuccess = { res -> phase7InspectState.value = phase7InspectState.value.copy(second = res.renderedText.ifBlank { res.description }) },
                onFailure = { err -> phase7InspectState.value = phase7InspectState.value.copy(second = "Error: ${err.message}") }
            )
        }
    }

    fun clearMcpInspectOutput() {
        phase7InspectState.value = phase7InspectState.value.copy(second = null)
    }

    fun deleteMcpServer(id: String) {
        viewModelScope.launch { repository.deleteMcpServer(id) }
    }

    fun cancelBackgroundTask(bgTaskId: String) {
        repository.backgroundCoordinator?.requestCancel(bgTaskId)
    }

    fun clearCompletedBackgroundTasks() {
        viewModelScope.launch { repository.backgroundCoordinator?.clearCompleted() }
    }

    fun clearSessionHistory() {
        viewModelScope.launch {
            repository.clearAllSessions()
            asyncState.value = asyncState.value.copy(second = "All session history cleared")
        }
    }

    fun exportWorkspaceJson(): String {
        val s = uiState.value
        return buildString {
            appendLine("{")
            appendLine("  \"app\": \"ATON CODE\",")
            appendLine("  \"themeMode\": \"${s.preferences.themeMode.name}\",")
            appendLine("  \"defaultAgentMode\": \"${s.preferences.defaultAgentMode.name}\",")
            appendLine("  \"providersConfigured\": ${s.providers.count { it.connectionStatus != "UNCONFIGURED" }},")
            appendLine("  \"apiKeysConfigured\": ${s.apiKeys.size},")
            appendLine("  \"modelsCached\": ${s.models.size},")
            appendLine("  \"customCommandsCount\": ${s.customCommands.size},")
            appendLine("  \"skillsCount\": ${s.skills.size},")
            appendLine("  \"mcpServersCount\": ${s.mcpServers.size}")
            appendLine("}")
        }
    }

    fun clearStatusMessage() {
        asyncState.value = asyncState.value.copy(second = null)
    }

    class Factory(
        private val repository: AtonRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val linuxEnvironment: com.atoncode.app.core.linux.LinuxEnvironmentManager? = null,
        private val prefixManager: PrefixManager? = null,
        private val nativeLibDir: String? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                repository,
                preferencesRepository,
                linuxEnvironment,
                prefixManager,
                nativeLibDir
            ) as T
        }
    }
}
