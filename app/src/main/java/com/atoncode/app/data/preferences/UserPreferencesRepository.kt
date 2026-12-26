package com.atoncode.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.atoncode.app.core.github.GitHubPreferences
import com.atoncode.app.core.github.GitHubPreferencesSource
import com.atoncode.app.core.search.WebSearchPreferences
import com.atoncode.app.core.search.WebSearchPreferencesSource
import com.atoncode.app.domain.model.AgentMode
import com.atoncode.app.domain.model.AiResponseLanguage
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.EditorAutosaveMode
import com.atoncode.app.domain.model.EditorColorScheme
import com.atoncode.app.domain.model.FallbackModelTarget
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ReasoningEffort
import com.atoncode.app.domain.model.TerminalApprovalMode
import com.atoncode.app.domain.model.ThemeMode
import com.atoncode.app.domain.model.ToolCallingMode
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PersistedEditorTab(
    val relativePath: String,
    val isPreview: Boolean = false,
    val cursorIndex: Int = 0,
    val scrollOffset: Int = 0
)

@Serializable
data class PersistedProjectTabsState(
    val tabs: List<PersistedEditorTab> = emptyList(),
    val activeRelativePath: String? = null
)

private val Context.atonDataStore: DataStore<Preferences> by preferencesDataStore(name = "aton_preferences")

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    /** Material You (wallpaper) colouring. Off by default; Android 12+ only. */
    val materialYouEnabled: Boolean = false,
    val activeThemeId: String = "",
    val customThemesJson: String = "",
    val defaultAgentMode: AgentMode = AgentMode.BUILD,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.MEDIUM,
    val autoKeyFallback: Boolean = true,
    val backgroundWorkEnabled: Boolean = true,
    val backgroundNotificationsEnabled: Boolean = true,
    val voiceCompletionEnabled: Boolean = false,
    val webSearchEnabled: Boolean = false,
    val webSearchProvider: String = "Tavily",
    val webSearchApiUrl: String = "https://api.tavily.com/search",
    val webSearchApiKeyPreview: String = "",
    val webSearchMaxResults: Int = 5,
    val defaultProviderId: String = "anthropic",
    val defaultModelId: String = "",
    val contextCompactionLimit: Int = 12,
    val maxOutputTokens: Int = 1024,
    val temperature: Float = 0.2f,
    val contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
    val permissionMode: PermissionMode = PermissionMode.ASK_EVERY_TIME,
    val terminalDefaultWorkingDir: String = "",
    val terminalTimeoutSeconds: Int = 30,
    val terminalOutputLineLimit: Int = 1000,
    val terminalHistoryEnabled: Boolean = true,
    val terminalApprovalMode: TerminalApprovalMode = TerminalApprovalMode.ASK_EVERY_TIME,
    val terminalAutoScroll: Boolean = true,
    val terminalFontSizeSp: Int = 13,
    val githubSelectedAccountId: String = "",
    val githubSelectedOwner: String = "",
    val githubSelectedRepo: String = "",
    val githubSelectedBranch: String = "",
    val githubPermissionMode: String = "ASK_EVERY_TIME",
    val backgroundOnboardingDismissed: Boolean = false,
    val fallbackOrder: List<FallbackModelTarget> = emptyList(),
    val appLanguage: String = "system",
    val lastModelPerProvider: Map<String, String> = emptyMap(),
    val customSafWorkspaceUri: String = "",
    val autoApproveCommands: Boolean = false,
    val commandTimeoutSeconds: Int = 60,
    val shellToolEnabled: Boolean = false,
    val githubClientId: String = "",
    val toolCallingModeByModel: Map<String, ToolCallingMode> = emptyMap(),
    val storageOnboardingDismissed: Boolean = false,
    val legacyMigrationDismissed: Boolean = false,
    val aiResponseLanguage: AiResponseLanguage = AiResponseLanguage.AUTO,
    // Project Tree & Code Editor IDE preferences
    val editorFontSizeSp: Int = 13,
    val editorTabSize: Int = 4,
    val editorInsertSpaces: Boolean = true,
    val editorWordWrap: Boolean = false,
    val editorShowLineNumbers: Boolean = true,
    val editorAutosaveMode: EditorAutosaveMode = EditorAutosaveMode.OFF,
    val editorAutoCloseBrackets: Boolean = true,
    val editorShowWhitespace: Boolean = false,
    val editorFoldArrows: Boolean = true,
    val editorColorScheme: EditorColorScheme = EditorColorScheme.AUTO,
    /** E1: when true (default) the workspace opens files in the new sora-editor surface. */
    val editorNewEditorEnabled: Boolean = true,
    val projectTreeShowHidden: Boolean = false,
    val projectTreeShowDetails: Boolean = true,
    val projectTreePaneWidthDp: Float = 280f,
    val projectTreeExpandedByProject: Map<String, List<String>> = emptyMap(),
    val projectEditorTabsByProject: Map<String, PersistedProjectTabsState> = emptyMap(),
    val ideBottomPanelTab: String = "",
    val ideBottomPanelHeightDp: Float = 260f
)

class UserPreferencesRepository internal constructor(
    private val customDataStore: DataStore<Preferences>?,
    private val context: Context?
) : WebSearchPreferencesSource, GitHubPreferencesSource {
    constructor(context: Context) : this(customDataStore = null, context = context)
    internal constructor(dataStore: DataStore<Preferences>) : this(customDataStore = dataStore, context = null)

    private val dataStore: DataStore<Preferences>
        get() = customDataStore ?: requireNotNull(context).atonDataStore

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_THEME = booleanPreferencesKey("dynamic_theme_enabled")
        val ACTIVE_THEME_ID = stringPreferencesKey("active_theme_id")
        val CUSTOM_THEMES_JSON = stringPreferencesKey("custom_themes_json")
        val DEFAULT_AGENT_MODE = stringPreferencesKey("default_agent_mode")
        val REASONING_EFFORT = stringPreferencesKey("reasoning_effort")
        val AUTO_KEY_FALLBACK = booleanPreferencesKey("auto_key_fallback")
        val BACKGROUND_WORK = booleanPreferencesKey("background_work_enabled")
        val BACKGROUND_NOTIFICATIONS = booleanPreferencesKey("background_notifications")
        val VOICE_COMPLETION_ENABLED = booleanPreferencesKey("voice_completion_enabled")
        val WEB_SEARCH_ENABLED = booleanPreferencesKey("web_search_enabled")
        val WEB_SEARCH_PROVIDER = stringPreferencesKey("web_search_provider")
        val WEB_SEARCH_API_URL = stringPreferencesKey("web_search_api_url")
        val WEB_SEARCH_API_KEY_PREVIEW = stringPreferencesKey("web_search_api_key_preview")
        val WEB_SEARCH_MAX_RESULTS = intPreferencesKey("web_search_max_results")
        val DEFAULT_PROVIDER_ID = stringPreferencesKey("default_provider_id")
        val DEFAULT_MODEL_ID = stringPreferencesKey("default_model_id")
        val CONTEXT_LIMIT = intPreferencesKey("context_compaction_limit")
        val MAX_OUTPUT_TOKENS = intPreferencesKey("max_output_tokens")
        val TEMPERATURE = floatPreferencesKey("temperature")
        val CONTEXT_STRATEGY = stringPreferencesKey("context_strategy")
        val PERMISSION_MODE = stringPreferencesKey("permission_mode")
        val TERMINAL_DEFAULT_DIR = stringPreferencesKey("terminal_default_working_dir")
        val TERMINAL_TIMEOUT_SEC = intPreferencesKey("terminal_timeout_seconds")
        val TERMINAL_LINE_LIMIT = intPreferencesKey("terminal_output_line_limit")
        val TERMINAL_HISTORY_ENABLED = booleanPreferencesKey("terminal_history_enabled")
        val TERMINAL_APPROVAL_MODE = stringPreferencesKey("terminal_approval_mode")
        val TERMINAL_AUTO_SCROLL = booleanPreferencesKey("terminal_auto_scroll")
        val TERMINAL_FONT_SIZE = intPreferencesKey("terminal_font_size_sp")
        val GITHUB_ACCOUNT_ID = stringPreferencesKey("github_selected_account_id")
        val GITHUB_SELECTED_OWNER = stringPreferencesKey("github_selected_owner")
        val GITHUB_SELECTED_REPO = stringPreferencesKey("github_selected_repo")
        val GITHUB_SELECTED_BRANCH = stringPreferencesKey("github_selected_branch")
        val GITHUB_PERMISSION_MODE = stringPreferencesKey("github_permission_mode")
        val BACKGROUND_ONBOARDING_DISMISSED = booleanPreferencesKey("background_onboarding_dismissed")
        val FALLBACK_ORDER_JSON = stringPreferencesKey("fallback_order_json")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val LAST_MODEL_PER_PROVIDER_JSON = stringPreferencesKey("last_model_per_provider_json")
        val CUSTOM_SAF_WORKSPACE_URI = stringPreferencesKey("custom_saf_workspace_uri")
        val AUTO_APPROVE_COMMANDS = booleanPreferencesKey("auto_approve_commands")
        val COMMAND_TIMEOUT_SECONDS = intPreferencesKey("command_timeout_seconds")
        val SHELL_TOOL_ENABLED = booleanPreferencesKey("shell_tool_enabled")
        val GITHUB_CLIENT_ID = stringPreferencesKey("github_client_id")
        val TOOL_CALLING_MODE_BY_MODEL_JSON = stringPreferencesKey("tool_calling_mode_by_model_json")
        val STORAGE_ONBOARDING_DISMISSED = booleanPreferencesKey("storage_onboarding_dismissed")
        val LEGACY_MIGRATION_DISMISSED = booleanPreferencesKey("legacy_migration_dismissed")
        val AI_RESPONSE_LANGUAGE = stringPreferencesKey("ai_response_language")
        // Project Tree & Code Editor IDE keys
        val EDITOR_FONT_SIZE_SP = intPreferencesKey("editor_font_size_sp")
        val EDITOR_TAB_SIZE = intPreferencesKey("editor_tab_size")
        val EDITOR_INSERT_SPACES = booleanPreferencesKey("editor_insert_spaces")
        val EDITOR_WORD_WRAP = booleanPreferencesKey("editor_word_wrap")
        val EDITOR_SHOW_LINE_NUMBERS = booleanPreferencesKey("editor_show_line_numbers")
        val EDITOR_AUTOSAVE_MODE = stringPreferencesKey("editor_autosave_mode")
        val EDITOR_AUTO_CLOSE_BRACKETS = booleanPreferencesKey("editor_auto_close_brackets")
        val EDITOR_SHOW_WHITESPACE = booleanPreferencesKey("editor_show_whitespace")
        val EDITOR_FOLD_ARROWS = booleanPreferencesKey("editor_fold_arrows")
        val EDITOR_COLOR_SCHEME = stringPreferencesKey("editor_color_scheme")
        val EDITOR_NEW_EDITOR_ENABLED = booleanPreferencesKey("editor_new_editor_enabled")
        val PROJECT_TREE_SHOW_HIDDEN = booleanPreferencesKey("project_tree_show_hidden")
        val PROJECT_TREE_SHOW_DETAILS = booleanPreferencesKey("project_tree_show_details")
        val PROJECT_TREE_PANE_WIDTH_DP = floatPreferencesKey("project_tree_pane_width_dp")
        val PROJECT_TREE_EXPANDED_JSON = stringPreferencesKey("project_tree_expanded_json")
        val PROJECT_EDITOR_TABS_JSON = stringPreferencesKey("project_editor_tabs_json")
        val IDE_BOTTOM_PANEL_TAB = stringPreferencesKey("ide_bottom_panel_tab")
        val IDE_BOTTOM_PANEL_HEIGHT_DP = floatPreferencesKey("ide_bottom_panel_height_dp")
    }

    /**
     * A corrupt or unreadable preferences file must not crash the app.
     *
     * Only [IOException] is swallowed — that is the documented DataStore failure
     * for damaged files (CorruptionException is an IOException) and for a full
     * disk. Anything else is a programming error and is rethrown so it is not
     * hidden.
     */
    private val safeData: Flow<Preferences> = dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val preferencesFlow: Flow<UserPreferences> = safeData.map { prefs ->
        UserPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
            materialYouEnabled = prefs[Keys.DYNAMIC_THEME] ?: false,
            activeThemeId = prefs[Keys.ACTIVE_THEME_ID] ?: "",
            customThemesJson = prefs[Keys.CUSTOM_THEMES_JSON] ?: "",
            defaultAgentMode = prefs[Keys.DEFAULT_AGENT_MODE]?.let { runCatching { AgentMode.valueOf(it) }.getOrNull() } ?: AgentMode.BUILD,
            reasoningEffort = prefs[Keys.REASONING_EFFORT]?.let { runCatching { ReasoningEffort.valueOf(it) }.getOrNull() } ?: ReasoningEffort.AUTO,
            autoKeyFallback = prefs[Keys.AUTO_KEY_FALLBACK] ?: true,
            backgroundWorkEnabled = prefs[Keys.BACKGROUND_WORK] ?: true,
            backgroundNotificationsEnabled = prefs[Keys.BACKGROUND_NOTIFICATIONS] ?: true,
            voiceCompletionEnabled = prefs[Keys.VOICE_COMPLETION_ENABLED] ?: false,
            webSearchEnabled = prefs[Keys.WEB_SEARCH_ENABLED] ?: false,
            webSearchProvider = prefs[Keys.WEB_SEARCH_PROVIDER] ?: "Tavily",
            webSearchApiUrl = prefs[Keys.WEB_SEARCH_API_URL] ?: "https://api.tavily.com/search",
            webSearchApiKeyPreview = prefs[Keys.WEB_SEARCH_API_KEY_PREVIEW] ?: "",
            webSearchMaxResults = (prefs[Keys.WEB_SEARCH_MAX_RESULTS] ?: 5).coerceIn(1, 10),
            defaultProviderId = prefs[Keys.DEFAULT_PROVIDER_ID] ?: "anthropic",
            defaultModelId = prefs[Keys.DEFAULT_MODEL_ID] ?: "",
            contextCompactionLimit = prefs[Keys.CONTEXT_LIMIT] ?: 12,
            maxOutputTokens = (prefs[Keys.MAX_OUTPUT_TOKENS] ?: 1024).coerceIn(0, 8192),
            temperature = (prefs[Keys.TEMPERATURE] ?: 0.2f).coerceIn(0.0f, 1.5f),
            contextStrategy = prefs[Keys.CONTEXT_STRATEGY]?.let { runCatching { ContextStrategy.valueOf(it) }.getOrNull() } ?: ContextStrategy.SLIDING_WINDOW,
            permissionMode = prefs[Keys.PERMISSION_MODE]?.let { runCatching { PermissionMode.valueOf(it) }.getOrNull() } ?: PermissionMode.ASK_EVERY_TIME,
            terminalDefaultWorkingDir = prefs[Keys.TERMINAL_DEFAULT_DIR] ?: "",
            terminalTimeoutSeconds = (prefs[Keys.TERMINAL_TIMEOUT_SEC] ?: 30).coerceIn(5, 300),
            terminalOutputLineLimit = (prefs[Keys.TERMINAL_LINE_LIMIT] ?: 1000).coerceIn(100, 5000),
            terminalHistoryEnabled = prefs[Keys.TERMINAL_HISTORY_ENABLED] ?: true,
            terminalApprovalMode = prefs[Keys.TERMINAL_APPROVAL_MODE]?.let { runCatching { TerminalApprovalMode.valueOf(it) }.getOrNull() } ?: TerminalApprovalMode.ASK_EVERY_TIME,
            terminalAutoScroll = prefs[Keys.TERMINAL_AUTO_SCROLL] ?: true,
            terminalFontSizeSp = (prefs[Keys.TERMINAL_FONT_SIZE] ?: 13).coerceIn(10, 22),
            githubSelectedAccountId = prefs[Keys.GITHUB_ACCOUNT_ID] ?: "",
            githubSelectedOwner = prefs[Keys.GITHUB_SELECTED_OWNER] ?: "",
            githubSelectedRepo = prefs[Keys.GITHUB_SELECTED_REPO] ?: "",
            githubSelectedBranch = prefs[Keys.GITHUB_SELECTED_BRANCH] ?: "",
            githubPermissionMode = prefs[Keys.GITHUB_PERMISSION_MODE] ?: "ASK_EVERY_TIME",
            backgroundOnboardingDismissed = prefs[Keys.BACKGROUND_ONBOARDING_DISMISSED] ?: false,
            fallbackOrder = prefs[Keys.FALLBACK_ORDER_JSON]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw -> runCatching { json.decodeFromString<List<FallbackModelTarget>>(raw) }.getOrNull() }
                ?: emptyList(),
            appLanguage = prefs[Keys.APP_LANGUAGE] ?: "system",
            lastModelPerProvider = decodeLastModelPerProvider(prefs[Keys.LAST_MODEL_PER_PROVIDER_JSON]),
            customSafWorkspaceUri = prefs[Keys.CUSTOM_SAF_WORKSPACE_URI] ?: "",
            autoApproveCommands = prefs[Keys.AUTO_APPROVE_COMMANDS] ?: false,
            commandTimeoutSeconds = (prefs[Keys.COMMAND_TIMEOUT_SECONDS] ?: 60).coerceIn(5, 300),
            shellToolEnabled = prefs[Keys.SHELL_TOOL_ENABLED] ?: false,
            githubClientId = prefs[Keys.GITHUB_CLIENT_ID] ?: "",
            toolCallingModeByModel = decodeToolCallingModes(prefs[Keys.TOOL_CALLING_MODE_BY_MODEL_JSON]),
            storageOnboardingDismissed = prefs[Keys.STORAGE_ONBOARDING_DISMISSED] ?: false,
            legacyMigrationDismissed = prefs[Keys.LEGACY_MIGRATION_DISMISSED] ?: false,
            aiResponseLanguage = AiResponseLanguage.fromStored(prefs[Keys.AI_RESPONSE_LANGUAGE]),
            editorFontSizeSp = (prefs[Keys.EDITOR_FONT_SIZE_SP] ?: 13).coerceIn(10, 24),
            editorTabSize = (prefs[Keys.EDITOR_TAB_SIZE] ?: 4).let { if (it in setOf(2, 4, 8)) it else 4 },
            editorInsertSpaces = prefs[Keys.EDITOR_INSERT_SPACES] ?: true,
            editorWordWrap = prefs[Keys.EDITOR_WORD_WRAP] ?: false,
            editorShowLineNumbers = prefs[Keys.EDITOR_SHOW_LINE_NUMBERS] ?: true,
            editorAutosaveMode = prefs[Keys.EDITOR_AUTOSAVE_MODE]
                ?.let { runCatching { EditorAutosaveMode.valueOf(it) }.getOrNull() }
                ?: EditorAutosaveMode.OFF,
            editorAutoCloseBrackets = prefs[Keys.EDITOR_AUTO_CLOSE_BRACKETS] ?: true,
            editorShowWhitespace = prefs[Keys.EDITOR_SHOW_WHITESPACE] ?: false,
            editorFoldArrows = prefs[Keys.EDITOR_FOLD_ARROWS] ?: true,
            editorColorScheme = prefs[Keys.EDITOR_COLOR_SCHEME]
                ?.let { runCatching { EditorColorScheme.valueOf(it) }.getOrNull() }
                ?: EditorColorScheme.AUTO,
            editorNewEditorEnabled = prefs[Keys.EDITOR_NEW_EDITOR_ENABLED] ?: true,
            projectTreeShowHidden = prefs[Keys.PROJECT_TREE_SHOW_HIDDEN] ?: false,
            projectTreeShowDetails = prefs[Keys.PROJECT_TREE_SHOW_DETAILS] ?: true,
            projectTreePaneWidthDp = (prefs[Keys.PROJECT_TREE_PANE_WIDTH_DP] ?: 280f).coerceIn(200f, 520f),
            projectTreeExpandedByProject = decodeExpandedPathsMap(prefs[Keys.PROJECT_TREE_EXPANDED_JSON]),
            projectEditorTabsByProject = decodeProjectTabsMap(prefs[Keys.PROJECT_EDITOR_TABS_JSON]),
            ideBottomPanelTab = prefs[Keys.IDE_BOTTOM_PANEL_TAB] ?: "",
            ideBottomPanelHeightDp = (prefs[Keys.IDE_BOTTOM_PANEL_HEIGHT_DP] ?: 260f).coerceIn(120f, 900f)
        )
    }

    val aiResponseLanguageFlow: Flow<AiResponseLanguage> = safeData.map { prefs ->
        AiResponseLanguage.fromStored(prefs[Keys.AI_RESPONSE_LANGUAGE])
    }

    /** Narrow contract used by `core/search/WebSearchRepository`. */
    override suspend fun readWebSearchPreferences(): WebSearchPreferences {
        val prefs = preferencesFlow.first()
        return WebSearchPreferences(
            enabled = prefs.webSearchEnabled,
            provider = prefs.webSearchProvider,
            apiUrl = prefs.webSearchApiUrl,
            apiKeyPreview = prefs.webSearchApiKeyPreview,
            maxResults = prefs.webSearchMaxResults
        )
    }

    /** Narrow contract used by `core/github/GitHubRepository`. */
    override suspend fun readGitHubPreferences(): GitHubPreferences {
        val prefs = preferencesFlow.first()
        return GitHubPreferences(
            permissionMode = prefs.githubPermissionMode,
            selectedOwner = prefs.githubSelectedOwner,
            selectedRepo = prefs.githubSelectedRepo
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    /**
     * Shared with [com.atoncode.app.core.ui.theme.ThemeManager] so the gallery
     * and the preferences screen write to the same three keys.
     */
    val themeManager: com.atoncode.app.core.ui.theme.ThemeManager by lazy {
        com.atoncode.app.core.ui.theme.ThemeManager(dataStore)
    }

    /** Turns Material You colouring on/off; ignored below Android 12. */
    suspend fun setMaterialYouEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_THEME] = enabled }
    }

    suspend fun setActiveThemeId(id: String) {
        dataStore.edit { it[Keys.ACTIVE_THEME_ID] = id }
    }

    suspend fun setCustomThemesJson(jsonText: String) {
        dataStore.edit { it[Keys.CUSTOM_THEMES_JSON] = jsonText }
    }

    suspend fun setDefaultAgentMode(mode: AgentMode) {
        dataStore.edit { it[Keys.DEFAULT_AGENT_MODE] = mode.name }
    }

    suspend fun setReasoningEffort(effort: ReasoningEffort) {
        dataStore.edit { it[Keys.REASONING_EFFORT] = effort.name }
    }

    suspend fun setAutoKeyFallback(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_KEY_FALLBACK] = enabled }
    }

    suspend fun setBackgroundWorkEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BACKGROUND_WORK] = enabled }
    }

    suspend fun setBackgroundNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BACKGROUND_NOTIFICATIONS] = enabled }
    }

    suspend fun setVoiceCompletionEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.VOICE_COMPLETION_ENABLED] = enabled }
    }

    override suspend fun setWebSearchConfig(
        enabled: Boolean,
        provider: String,
        apiUrl: String,
        apiKeyPreview: String?,
        maxResults: Int
    ) {
        dataStore.edit {
            it[Keys.WEB_SEARCH_ENABLED] = enabled
            it[Keys.WEB_SEARCH_PROVIDER] = provider
            it[Keys.WEB_SEARCH_API_URL] = apiUrl
            it[Keys.WEB_SEARCH_MAX_RESULTS] = maxResults.coerceIn(1, 10)
            if (apiKeyPreview != null) {
                it[Keys.WEB_SEARCH_API_KEY_PREVIEW] = apiKeyPreview
            }
        }
    }

    suspend fun setDefaultProviderAndModel(providerId: String, modelId: String) {
        dataStore.edit {
            it[Keys.DEFAULT_PROVIDER_ID] = providerId
            it[Keys.DEFAULT_MODEL_ID] = modelId
        }
    }

    suspend fun setContextCompactionLimit(limit: Int) {
        dataStore.edit { it[Keys.CONTEXT_LIMIT] = limit.coerceIn(4, 100) }
    }

    suspend fun setMaxOutputTokens(tokens: Int) {
        dataStore.edit { it[Keys.MAX_OUTPUT_TOKENS] = tokens.coerceIn(0, 8192) }
    }

    suspend fun setTemperature(temperature: Float) {
        dataStore.edit { it[Keys.TEMPERATURE] = temperature.coerceIn(0.0f, 1.5f) }
    }

    suspend fun setContextStrategy(strategy: ContextStrategy) {
        dataStore.edit { it[Keys.CONTEXT_STRATEGY] = strategy.name }
    }

    suspend fun setPermissionMode(mode: PermissionMode) {
        dataStore.edit { it[Keys.PERMISSION_MODE] = mode.name }
    }

    suspend fun setTerminalDefaultWorkingDir(path: String) {
        dataStore.edit { it[Keys.TERMINAL_DEFAULT_DIR] = path.trim() }
    }

    suspend fun setTerminalTimeoutSeconds(seconds: Int) {
        dataStore.edit { it[Keys.TERMINAL_TIMEOUT_SEC] = seconds.coerceIn(5, 300) }
    }

    suspend fun setTerminalOutputLineLimit(limit: Int) {
        dataStore.edit { it[Keys.TERMINAL_LINE_LIMIT] = limit.coerceIn(100, 5000) }
    }

    suspend fun setTerminalHistoryEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.TERMINAL_HISTORY_ENABLED] = enabled }
    }

    suspend fun setTerminalApprovalMode(mode: TerminalApprovalMode) {
        dataStore.edit { it[Keys.TERMINAL_APPROVAL_MODE] = mode.name }
    }

    suspend fun setTerminalAutoScroll(enabled: Boolean) {
        dataStore.edit { it[Keys.TERMINAL_AUTO_SCROLL] = enabled }
    }

    suspend fun setTerminalFontSizeSp(sizeSp: Int) {
        dataStore.edit { it[Keys.TERMINAL_FONT_SIZE] = sizeSp.coerceIn(10, 22) }
    }

    override suspend fun setGitHubSelection(
        accountId: String?,
        owner: String,
        repo: String,
        branch: String
    ) {
        dataStore.edit {
            if (accountId != null) it[Keys.GITHUB_ACCOUNT_ID] = accountId
            it[Keys.GITHUB_SELECTED_OWNER] = owner
            it[Keys.GITHUB_SELECTED_REPO] = repo
            it[Keys.GITHUB_SELECTED_BRANCH] = branch
        }
    }

    override suspend fun clearGitHubSelection() {
        dataStore.edit {
            it[Keys.GITHUB_ACCOUNT_ID] = ""
            it[Keys.GITHUB_SELECTED_OWNER] = ""
            it[Keys.GITHUB_SELECTED_REPO] = ""
            it[Keys.GITHUB_SELECTED_BRANCH] = ""
        }
    }

    override suspend fun setGitHubPermissionMode(modeName: String) {
        dataStore.edit { it[Keys.GITHUB_PERMISSION_MODE] = modeName }
    }

    suspend fun setBackgroundOnboardingDismissed(dismissed: Boolean) {
        dataStore.edit { it[Keys.BACKGROUND_ONBOARDING_DISMISSED] = dismissed }
    }

    suspend fun setStorageOnboardingDismissed(dismissed: Boolean) {
        dataStore.edit { it[Keys.STORAGE_ONBOARDING_DISMISSED] = dismissed }
    }

    suspend fun setLegacyMigrationDismissed(dismissed: Boolean) {
        dataStore.edit { it[Keys.LEGACY_MIGRATION_DISMISSED] = dismissed }
    }

    suspend fun setFallbackOrder(order: List<FallbackModelTarget>) {
        dataStore.edit { it[Keys.FALLBACK_ORDER_JSON] = json.encodeToString(order) }
    }

    suspend fun addFallbackTarget(target: FallbackModelTarget) {
        dataStore.edit { prefs ->
            val current = decodeFallbackOrder(prefs[Keys.FALLBACK_ORDER_JSON])
            if (current.none { it.providerId == target.providerId && it.modelId == target.modelId }) {
                prefs[Keys.FALLBACK_ORDER_JSON] = json.encodeToString(current + target)
            }
        }
    }

    suspend fun moveFallbackTarget(index: Int, delta: Int) {
        dataStore.edit { prefs ->
            val current = decodeFallbackOrder(prefs[Keys.FALLBACK_ORDER_JSON]).toMutableList()
            val targetIndex = index + delta
            if (index in current.indices && targetIndex in current.indices) {
                val item = current.removeAt(index)
                current.add(targetIndex, item)
                prefs[Keys.FALLBACK_ORDER_JSON] = json.encodeToString(current)
            }
        }
    }

    suspend fun removeFallbackTarget(index: Int) {
        dataStore.edit { prefs ->
            val current = decodeFallbackOrder(prefs[Keys.FALLBACK_ORDER_JSON]).toMutableList()
            if (index in current.indices) {
                current.removeAt(index)
                prefs[Keys.FALLBACK_ORDER_JSON] = json.encodeToString(current)
            }
        }
    }

    suspend fun removeFallbacksForProvider(providerId: String) {
        dataStore.edit { prefs ->
            val current = decodeFallbackOrder(prefs[Keys.FALLBACK_ORDER_JSON])
            val filtered = current.filterNot { it.providerId == providerId }
            if (filtered.size != current.size) {
                prefs[Keys.FALLBACK_ORDER_JSON] = json.encodeToString(filtered)
            }
        }
    }

    suspend fun setAppLanguage(languageCode: String) {
        val normalized = when (languageCode.lowercase()) {
            "en", "bn", "system" -> languageCode.lowercase()
            else -> "system"
        }
        dataStore.edit { it[Keys.APP_LANGUAGE] = normalized }
    }

    suspend fun setAiResponseLanguage(language: AiResponseLanguage) {
        dataStore.edit { it[Keys.AI_RESPONSE_LANGUAGE] = language.code }
    }

    suspend fun setAiResponseLanguage(languageCode: String) {
        setAiResponseLanguage(AiResponseLanguage.fromStored(languageCode))
    }

    suspend fun setLastModelForProvider(providerId: String, modelId: String) {
        val cleanProvider = providerId.trim()
        val cleanModel = modelId.trim()
        if (cleanProvider.isEmpty() || cleanModel.isEmpty()) return
        dataStore.edit { prefs ->
            val updated = decodeLastModelPerProvider(prefs[Keys.LAST_MODEL_PER_PROVIDER_JSON]).toMutableMap()
            updated[cleanProvider] = cleanModel
            prefs[Keys.LAST_MODEL_PER_PROVIDER_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun setCustomSafWorkspaceUri(uri: String) {
        dataStore.edit { it[Keys.CUSTOM_SAF_WORKSPACE_URI] = uri.trim() }
    }

    suspend fun setAutoApproveCommands(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_APPROVE_COMMANDS] = enabled }
    }

    suspend fun setCommandTimeoutSeconds(seconds: Int) {
        dataStore.edit { it[Keys.COMMAND_TIMEOUT_SECONDS] = seconds.coerceIn(5, 300) }
    }

    suspend fun setShellToolEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.SHELL_TOOL_ENABLED] = enabled }
    }

    suspend fun setGithubClientId(clientId: String) {
        dataStore.edit { it[Keys.GITHUB_CLIENT_ID] = clientId.trim() }
    }

    suspend fun setToolCallingMode(providerId: String, modelId: String, mode: ToolCallingMode) {
        val key = toolCallingModeKey(providerId, modelId)
        if (key == "::") return
        dataStore.edit { prefs ->
            val updated = decodeToolCallingModes(prefs[Keys.TOOL_CALLING_MODE_BY_MODEL_JSON])
                .mapValues { it.value.name }
                .toMutableMap()
            updated[key] = mode.name
            prefs[Keys.TOOL_CALLING_MODE_BY_MODEL_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun setEditorFontSizeSp(sizeSp: Int) {
        dataStore.edit { it[Keys.EDITOR_FONT_SIZE_SP] = sizeSp.coerceIn(10, 24) }
    }

    suspend fun setEditorTabSize(tabSize: Int) {
        val normalized = when {
            tabSize <= 2 -> 2
            tabSize >= 8 -> 8
            else -> 4
        }
        dataStore.edit { it[Keys.EDITOR_TAB_SIZE] = normalized }
    }

    suspend fun setEditorInsertSpaces(insertSpaces: Boolean) {
        dataStore.edit { it[Keys.EDITOR_INSERT_SPACES] = insertSpaces }
    }

    suspend fun setEditorWordWrap(wordWrap: Boolean) {
        dataStore.edit { it[Keys.EDITOR_WORD_WRAP] = wordWrap }
    }

    suspend fun setEditorShowLineNumbers(showLineNumbers: Boolean) {
        dataStore.edit { it[Keys.EDITOR_SHOW_LINE_NUMBERS] = showLineNumbers }
    }

    suspend fun setEditorAutosaveMode(mode: EditorAutosaveMode) {
        dataStore.edit { it[Keys.EDITOR_AUTOSAVE_MODE] = mode.name }
    }

    suspend fun setEditorAutoCloseBrackets(enabled: Boolean) {
        dataStore.edit { it[Keys.EDITOR_AUTO_CLOSE_BRACKETS] = enabled }
    }

    suspend fun setEditorShowWhitespace(enabled: Boolean) {
        dataStore.edit { it[Keys.EDITOR_SHOW_WHITESPACE] = enabled }
    }

    suspend fun setEditorFoldArrows(enabled: Boolean) {
        dataStore.edit { it[Keys.EDITOR_FOLD_ARROWS] = enabled }
    }

    suspend fun setEditorColorScheme(scheme: EditorColorScheme) {
        dataStore.edit { it[Keys.EDITOR_COLOR_SCHEME] = scheme.name }
    }

    suspend fun setEditorNewEditorEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.EDITOR_NEW_EDITOR_ENABLED] = enabled }
    }

    suspend fun setIdeBottomPanelState(tabName: String, heightDp: Float) {
        dataStore.edit {
            it[Keys.IDE_BOTTOM_PANEL_TAB] = tabName
            it[Keys.IDE_BOTTOM_PANEL_HEIGHT_DP] = heightDp.coerceIn(120f, 900f)
        }
    }

    suspend fun setProjectTreeShowHidden(showHidden: Boolean) {
        dataStore.edit { it[Keys.PROJECT_TREE_SHOW_HIDDEN] = showHidden }
    }

    suspend fun setProjectTreeShowDetails(showDetails: Boolean) {
        dataStore.edit { it[Keys.PROJECT_TREE_SHOW_DETAILS] = showDetails }
    }

    suspend fun setProjectTreePaneWidthDp(widthDp: Float) {
        dataStore.edit { it[Keys.PROJECT_TREE_PANE_WIDTH_DP] = widthDp.coerceIn(200f, 520f) }
    }

    suspend fun setExpandedFoldersForProject(projectId: String, expandedPaths: List<String>) {
        if (projectId.isBlank()) return
        dataStore.edit { prefs ->
            val current = decodeExpandedPathsMap(prefs[Keys.PROJECT_TREE_EXPANDED_JSON]).toMutableMap()
            current[projectId] = expandedPaths.distinct().take(500)
            prefs[Keys.PROJECT_TREE_EXPANDED_JSON] = json.encodeToString(current)
        }
    }

    suspend fun setEditorTabsForProject(projectId: String, tabsState: PersistedProjectTabsState) {
        if (projectId.isBlank()) return
        dataStore.edit { prefs ->
            val current = decodeProjectTabsMap(prefs[Keys.PROJECT_EDITOR_TABS_JSON]).toMutableMap()
            current[projectId] = tabsState
            prefs[Keys.PROJECT_EDITOR_TABS_JSON] = json.encodeToString(current)
        }
    }

    private fun decodeFallbackOrder(raw: String?): List<FallbackModelTarget> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<FallbackModelTarget>>(raw) }.getOrDefault(emptyList())
    }

    private fun decodeLastModelPerProvider(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
    }

    private fun decodeToolCallingModes(raw: String?): Map<String, ToolCallingMode> {
        if (raw.isNullOrBlank()) return emptyMap()
        val decoded = runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
        return decoded.mapNotNull { (key, value) ->
            val mode = runCatching { ToolCallingMode.valueOf(value) }.getOrNull() ?: return@mapNotNull null
            key to mode
        }.toMap()
    }

    private fun decodeExpandedPathsMap(raw: String?): Map<String, List<String>> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, List<String>>>(raw) }.getOrDefault(emptyMap())
    }

    private fun decodeProjectTabsMap(raw: String?): Map<String, PersistedProjectTabsState> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, PersistedProjectTabsState>>(raw) }.getOrDefault(emptyMap())
    }

    companion object {
        fun toolCallingModeKey(providerId: String, modelId: String): String =
            "${providerId.trim()}::${modelId.trim()}"
    }
}
