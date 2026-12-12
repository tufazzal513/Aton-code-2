package com.atoncode.app.feature.settings.registry

/**
 * The single source of truth for settings search and deep links.
 *
 * Pure Kotlin on purpose: no Compose types, so [SettingsRegistryTest] runs on
 * the JVM like every other unit test in this project.
 *
 * Rules baked into this file:
 *  * `preferenceKeys` maps every DataStore key to exactly one entry, so a
 *    search hit can scroll to the row that owns the key (`focusKey`).
 *  * Only names and keywords are searchable — never stored values.
 *  * The 22-key-to-62-entry mapping is verified by a unit test, so silently
 *    renaming a DataStore key fails CI instead of losing user settings.
 */
object SettingsRegistry {

    /** All five sections, in home-screen order. */
    val sections: List<SettingsSection> = SettingsSection.entries.toList()

    val entries: List<SettingEntry> by lazy { buildEntries() }

    private val byId: Map<String, SettingEntry> by lazy { entries.associateBy { it.id } }

    /** Every DataStore key covered by the registry, keyed by the owning entry. */
    val preferenceKeyOwner: Map<String, String> by lazy {
        val map = LinkedHashMap<String, String>()
        entries.forEach { entry ->
            entry.preferenceKeys.forEach { key -> map[key] = entry.id }
        }
        map
    }

    fun byId(id: String): SettingEntry? = byId[id.trim()]

    fun sectionOf(section: SettingsSection): List<SettingEntry> =
        entries.filter { it.section == section }

    /** Entry that owns a DataStore key, used by `focusKey` deep links. */
    fun ownerOfPreferenceKey(key: String): SettingEntry? =
        preferenceKeyOwner[key]?.let { byId[it] }

    /**
     * Ranked substring search: title hit beats keyword hit beats summary hit.
     * Blank query returns everything so an empty search box shows the full home.
     */
    fun search(query: String): List<SettingEntry> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return entries
        return entries
            .mapNotNull { entry ->
                val score = score(entry, needle)
                if (score == 0) null else entry to score
            }
            .sortedWith(compareByDescending<Pair<SettingEntry, Int>> { it.second }.thenBy { it.first.id })
            .map { it.first }
    }

    private fun score(entry: SettingEntry, needle: String): Int {
        var best = 0
        if (entry.title.lowercase().contains(needle)) best = 3
        if (entry.keywords.any { it.lowercase().contains(needle) }) best = maxOf(best, 2)
        if (entry.summary.lowercase().contains(needle)) best = maxOf(best, 1)
        return best
    }

    private fun buildEntries(): List<SettingEntry> = listOf(
        // ---------------------------------------------------------------- GENERAL
        SettingEntry(
            id = "general.appearance",
            title = "Appearance",
            summary = "Theme mode, theme gallery, custom themes",
            section = SettingsSection.GENERAL,
            keywords = listOf(
                "appearance", "theme", "themes", "dark", "light", "system", "amoled",
                "color", "colour", "palette", "custom theme", "theme gallery"
            ),
            iconKey = "palette",
            destination = SettingsDestination.SubPage(SettingsSubPage.APP),
            focusKey = "appearance_section",
            preferenceKeys = listOf("theme_mode", "active_theme_id", "custom_themes_json")
        ),
        SettingEntry(
            id = "general.language",
            title = "App language",
            summary = "Language used by the app",
            section = SettingsSection.GENERAL,
            keywords = listOf("language", "locale", "english", "bengali", "বাংলা", "app language"),
            iconKey = "language",
            destination = SettingsDestination.SubPage(SettingsSubPage.APP),
            focusKey = "appearance_section",
            preferenceKeys = listOf("app_language")
        ),
        SettingEntry(
            id = "general.ai_language",
            title = "AI response language",
            summary = "Language the assistant replies in",
            section = SettingsSection.GENERAL,
            keywords = listOf(
                "ai response language", "response language", "language", "bengali",
                "english", "auto", "reply language"
            ),
            iconKey = "language",
            destination = SettingsDestination.SubPage(SettingsSubPage.GENERAL),
            focusKey = "ai_language_section",
            preferenceKeys = listOf("ai_response_language")
        ),
        SettingEntry(
            id = "general.background",
            title = "Background work & voice",
            summary = "Keep tasks running, notifications, spoken completion",
            section = SettingsSection.GENERAL,
            keywords = listOf(
                "background work", "background", "voice", "notifications", "battery",
                "tts", "speak", "completion", "onboarding"
            ),
            iconKey = "notifications",
            destination = SettingsDestination.SubPage(SettingsSubPage.GENERAL),
            focusKey = "background_work_section",
            preferenceKeys = listOf(
                "background_work_enabled", "background_notifications",
                "voice_completion_enabled", "background_onboarding_dismissed"
            )
        ),

        // --------------------------------------------------------------------- AI
        SettingEntry(
            id = "ai.providers",
            title = "Providers & API keys",
            summary = "Add providers, save keys, pick the default model",
            section = SettingsSection.AI,
            keywords = listOf(
                "providers", "provider", "api keys", "api key", "keys", "models", "model",
                "fetch models", "custom endpoint", "endpoint", "default model",
                "default provider", "anthropic", "openai", "gemini", "openrouter", "local"
            ),
            iconKey = "key",
            destination = SettingsDestination.SubPage(SettingsSubPage.AI),
            focusKey = "providers_section",
            preferenceKeys = listOf(
                "default_provider_id", "default_model_id", "last_model_per_provider_json"
            )
        ),
        SettingEntry(
            id = "ai.autoswitch",
            title = "Auto-switch on limits",
            summary = "Fall back to the next provider when a quota runs out",
            section = SettingsSection.AI,
            keywords = listOf(
                "auto-switch", "auto switch", "fallback", "limit", "limits", "quota",
                "failover", "switch provider"
            ),
            iconKey = "swap",
            destination = SettingsDestination.SubPage(SettingsSubPage.AI),
            focusKey = "auto_switch_section",
            preferenceKeys = listOf("auto_key_fallback", "fallback_order_json")
        ),
        SettingEntry(
            id = "ai.reasoning",
            title = "Reasoning & limits",
            summary = "Effort, max output tokens, temperature, context budget",
            section = SettingsSection.AI,
            keywords = listOf(
                "reasoning", "effort", "max output tokens", "max tokens", "temperature",
                "context", "sliding", "token budget", "compaction", "strategy",
                "agent mode", "build", "plan"
            ),
            iconKey = "auto_awesome",
            destination = SettingsDestination.SubPage(SettingsSubPage.AI),
            focusKey = "reasoning_section",
            preferenceKeys = listOf(
                "reasoning_effort", "max_output_tokens", "temperature",
                "context_compaction_limit", "context_strategy", "default_agent_mode"
            )
        ),
        SettingEntry(
            id = "ai.skills",
            title = "Skills",
            summary = "Reusable instructions the agent can follow",
            section = SettingsSection.AI,
            keywords = listOf("skills", "skill", "reusable instructions", "markdown skill", "instructions"),
            iconKey = "skills",
            destination = SettingsDestination.SubPage(SettingsSubPage.AI),
            focusKey = "skills_section"
        ),
        SettingEntry(
            id = "ai.mcp",
            title = "MCP servers",
            summary = "Connect HTTP MCP servers and allow their tools",
            section = SettingsSection.AI,
            keywords = listOf("mcp", "servers", "server", "tools", "tool", "http", "resources", "prompts"),
            iconKey = "hub",
            destination = SettingsDestination.Dialog(SettingsDialogTarget.MCP),
            focusKey = "mcp_section"
        ),
        SettingEntry(
            id = "ai.websearch",
            title = "Web search",
            summary = "Search provider, API URL, results per query",
            section = SettingsSection.AI,
            keywords = listOf(
                "web search", "search", "tavily", "bing", "serper", "api url",
                "max results", "results"
            ),
            iconKey = "search",
            destination = SettingsDestination.Dialog(SettingsDialogTarget.WEB_SEARCH),
            preferenceKeys = listOf(
                "web_search_enabled", "web_search_provider", "web_search_api_url",
                "web_search_api_key_preview", "web_search_max_results"
            )
        ),
        SettingEntry(
            id = "ai.tool_calling",
            title = "Tool calling",
            summary = "Native or structured tool calls per model",
            section = SettingsSection.AI,
            keywords = listOf("tool calling", "tool use", "structured", "native", "function calling", "json mode"),
            iconKey = "hub",
            destination = SettingsDestination.SubPage(SettingsSubPage.AI),
            focusKey = "reasoning_section",
            preferenceKeys = listOf("tool_calling_mode_by_model_json")
        ),

        // ---------------------------------------------------------------- DEVELOP
        SettingEntry(
            id = "dev.permissions",
            title = "Permissions",
            summary = "Auto-approve, permission rules, full project access",
            section = SettingsSection.DEVELOP,
            keywords = listOf(
                "permissions", "permission", "auto-approve", "auto approve", "rules",
                "wildcard", "allow", "ask", "deny", "full project access", "risky", "safety"
            ),
            iconKey = "shield",
            destination = SettingsDestination.Dialog(SettingsDialogTarget.PERMISSIONS),
            focusKey = "auto_approve_section",
            preferenceKeys = listOf("permission_mode")
        ),
        SettingEntry(
            id = "dev.commands",
            title = "Commands & execution",
            summary = "Auto-approve commands, timeout, custom slash commands",
            section = SettingsSection.DEVELOP,
            keywords = listOf(
                "commands", "command", "custom commands", "slash commands", "execution",
                "timeout", "auto-approve commands", "shell"
            ),
            iconKey = "terminal",
            destination = SettingsDestination.SubPage(SettingsSubPage.DEVELOP),
            focusKey = "commands_exec_section",
            preferenceKeys = listOf("auto_approve_commands", "command_timeout_seconds")
        ),
        SettingEntry(
            id = "dev.terminal",
            title = "Terminal behaviour",
            summary = "Approval mode, timeout, output limit, font size, auto-scroll",
            section = SettingsSection.DEVELOP,
            keywords = listOf(
                "terminal", "shell", "approval mode", "timeout", "font size",
                "auto-scroll", "auto scroll", "history", "output lines", "working dir"
            ),
            iconKey = "terminal",
            destination = SettingsDestination.SubPage(SettingsSubPage.TERMINAL),
            focusKey = "terminal_behaviour_section",
            preferenceKeys = listOf(
                "terminal_approval_mode", "terminal_timeout_seconds",
                "terminal_output_line_limit", "terminal_history_enabled",
                "terminal_auto_scroll", "terminal_font_size_sp",
                "terminal_default_working_dir"
            )
        ),
        SettingEntry(
            id = "dev.linux",
            title = "Linux environment",
            summary = "PRoot Debian rootfs and the native Termux prefix",
            section = SettingsSection.DEVELOP,
            keywords = listOf(
                "linux", "debian", "proot", "rootfs", "environment", "apt", "python",
                "node", "gcc", "prefix", "termux", "bash", "diagnostics", "toolchain"
            ),
            iconKey = "terminal",
            destination = SettingsDestination.SubPage(SettingsSubPage.TERMINAL),
            focusKey = "linux_section"
        ),
        SettingEntry(
            id = "dev.editor",
            title = "Editor & files",
            summary = "Font size, tab size, word wrap, line numbers, autosave",
            section = SettingsSection.DEVELOP,
            keywords = listOf(
                "editor", "files", "code", "font size", "tab size", "spaces",
                "word wrap", "line numbers", "autosave", "brackets", "whitespace",
                "hidden files", "ignored", "tree", "color scheme", "darcula"
            ),
            iconKey = "code",
            destination = SettingsDestination.SubPage(SettingsSubPage.WORKSPACE),
            focusKey = "editor_files_section",
            preferenceKeys = listOf(
                "editor_font_size_sp", "editor_tab_size", "editor_insert_spaces",
                "editor_word_wrap", "editor_show_line_numbers", "editor_autosave_mode",
                "editor_auto_close_brackets", "editor_show_whitespace",
                "editor_fold_arrows", "editor_color_scheme"
            )
        ),
        SettingEntry(
            id = "dev.project_tree",
            title = "Project tree",
            summary = "Hidden files, details, saved expansion and open tabs",
            section = SettingsSection.DEVELOP,
            keywords = listOf("project tree", "tree", "hidden files", "details", "pane width", "expanded", "tabs"),
            iconKey = "folder",
            destination = SettingsDestination.SubPage(SettingsSubPage.WORKSPACE),
            focusKey = "editor_files_section",
            preferenceKeys = listOf(
                "project_tree_show_hidden", "project_tree_show_details",
                "project_tree_pane_width_dp", "project_tree_expanded_json",
                "project_editor_tabs_json"
            )
        ),
        SettingEntry(
            id = "dev.ide_layout",
            title = "IDE layout",
            summary = "Remembered bottom panel tab and height",
            section = SettingsSection.DEVELOP,
            keywords = listOf("ide", "layout", "bottom panel", "panel", "height", "problems", "terminal tab"),
            iconKey = "code",
            destination = SettingsDestination.SubPage(SettingsSubPage.WORKSPACE),
            focusKey = "editor_files_section",
            preferenceKeys = listOf("ide_bottom_panel_tab", "ide_bottom_panel_height_dp")
        ),
        SettingEntry(
            id = "dev.github",
            title = "GitHub",
            summary = "Sign in with a PAT or device flow, pick owner, repo and branch",
            section = SettingsSection.DEVELOP,
            keywords = listOf(
                "github", "pat", "token", "device flow", "repositories", "repo",
                "git", "owner", "branch", "account", "client id", "sign in"
            ),
            iconKey = "github",
            destination = SettingsDestination.SubPage(SettingsSubPage.GITHUB),
            focusKey = "github_section",
            preferenceKeys = listOf(
                "github_selected_account_id", "github_selected_owner",
                "github_selected_repo", "github_selected_branch",
                "github_permission_mode", "github_client_id"
            )
        ),

        // ------------------------------------------------------------------- DATA
        SettingEntry(
            id = "data.storage",
            title = "Storage & workspace",
            summary = "Workspace root, SAF folder, storage permissions",
            section = SettingsSection.DATA,
            keywords = listOf(
                "storage", "workspace", "folder", "files", "saf", "root",
                "permissions", "disconnect", "migration", "onboarding"
            ),
            iconKey = "storage",
            destination = SettingsDestination.SubPage(SettingsSubPage.STORAGE),
            focusKey = "storage_section",
            preferenceKeys = listOf(
                "custom_saf_workspace_uri", "storage_onboarding_dismissed",
                "legacy_migration_dismissed"
            )
        ),
        SettingEntry(
            id = "data.backup",
            title = "Backup & restore",
            summary = "Export or import providers, share a backup, paste JSON",
            section = SettingsSection.DATA,
            keywords = listOf(
                "backup", "restore", "export", "import", "share", "json",
                "providers backup", "paste", "transfer"
            ),
            iconKey = "backup",
            destination = SettingsDestination.SubPage(SettingsSubPage.DATA),
            focusKey = "providers_section"
        ),
        SettingEntry(
            id = "data.history",
            title = "Session history",
            summary = "Delete all sessions and chat messages",
            section = SettingsSection.DATA,
            keywords = listOf("history", "sessions", "chats", "clear", "delete", "reset", "wipe"),
            iconKey = "history",
            destination = SettingsDestination.Dialog(SettingsDialogTarget.CLEAR_HISTORY)
        ),
        SettingEntry(
            id = "data.background_tasks",
            title = "Background tasks",
            summary = "Running agent jobs, cancel or clear finished",
            section = SettingsSection.DATA,
            keywords = listOf("background tasks", "tasks", "jobs", "running", "cancel", "queue"),
            iconKey = "notifications",
            destination = SettingsDestination.Dialog(SettingsDialogTarget.BACKGROUND_TASKS)
        ),

        // ----------------------------------------------------------------- SYSTEM
        SettingEntry(
            id = "system.diagnostics",
            title = "Diagnostics",
            summary = "Probe the shell environment and PRoot runtime",
            section = SettingsSection.SYSTEM,
            keywords = listOf("diagnostics", "troubleshoot", "probe", "log", "error", "environment", "paths"),
            iconKey = "bug",
            destination = SettingsDestination.SubPage(SettingsSubPage.SYSTEM),
            focusKey = "native_prefix_section"
        ),
        SettingEntry(
            id = "system.agent",
            title = "Agent defaults",
            summary = "Default agent mode, effort and context limit",
            section = SettingsSection.SYSTEM,
            keywords = listOf("agent", "mode", "default agent mode", "effort", "context"),
            iconKey = "auto_awesome",
            destination = SettingsDestination.Dialog(SettingsDialogTarget.AGENT)
        ),
        SettingEntry(
            id = "system.privacy",
            title = "Privacy & security",
            summary = "How keys are stored and where requests go",
            section = SettingsSection.SYSTEM,
            keywords = listOf("privacy", "security", "keystore", "encryption", "keys", "data"),
            iconKey = "shield",
            destination = SettingsDestination.Dialog(SettingsDialogTarget.PRIVACY)
        ),
        SettingEntry(
            id = "system.licenses",
            title = "Open-source licences",
            summary = "Libraries this app is built with",
            section = SettingsSection.SYSTEM,
            keywords = listOf("licences", "licenses", "open-source", "open source", "credits", "apache"),
            iconKey = "info",
            destination = SettingsDestination.Dialog(SettingsDialogTarget.LICENSES)
        ),
        SettingEntry(
            id = "system.about",
            title = "About",
            summary = "Version and build information",
            section = SettingsSection.SYSTEM,
            keywords = listOf("about", "version", "build", "update", "app info"),
            iconKey = "info",
            destination = SettingsDestination.SubPage(SettingsSubPage.SYSTEM),
            focusKey = "about_section"
        )
    )
}
