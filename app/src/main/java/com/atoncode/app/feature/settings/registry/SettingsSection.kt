package com.atoncode.app.feature.settings.registry

/**
 * Top-level settings areas shown on the Settings home (Step 4).
 *
 * The app UI is not localized (identical English literals everywhere, a single
 * `values/strings.xml` with 26 entries and no `values-bn`), so these display
 * strings are English literals for now. If the app is localized later, swap
 * these to `@StringRes` ints — the registry itself stays the same.
 */
enum class SettingsSection(
    val key: String,
    val title: String,
    val summary: String,
    val iconKey: String
) {
    GENERAL(
        key = "general",
        title = "General",
        summary = "Appearance, language, background work",
        iconKey = "palette"
    ),
    AI(
        key = "ai",
        title = "AI",
        summary = "Providers, models, reasoning, skills, MCP, web search",
        iconKey = "auto_awesome"
    ),
    DEVELOP(
        key = "develop",
        title = "Develop",
        summary = "Editor, permissions, commands, project tree, GitHub",
        iconKey = "code"
    ),
    DATA(
        key = "data",
        title = "Data",
        summary = "Storage, backups, history",
        iconKey = "storage"
    ),
    SYSTEM(
        key = "system",
        title = "System",
        summary = "Agent defaults, privacy, licences, about",
        iconKey = "settings"
    )
}

/**
 * Where a search result lands. Every value is backed by something real:
 *  * [APP] -> SettingsAppScreen (theme, language, about)
 *  * [WORKSPACE] -> SettingsWorkspaceScreen (storage, editor, GitHub card)
 *  * [AI] -> SettingsScreen, the "AI" group (providers, auto-switch, reasoning, skills)
 *  * [AGENT] -> SettingsScreen, the "Agent" group (permissions, MCP, commands, background)
 * SettingsDestinationRealityTest checks each one against the real screens.
 */
enum class SettingsSubPage {
    APP,
    WORKSPACE,
    AI,
    AGENT
}

/** Dialogs / bottom sheets a setting can open. */
enum class SettingsDialogTarget {
    AGENT,
    WEB_SEARCH,
    MCP,
    PERMISSIONS,
    BACKGROUND_TASKS,
    CLEAR_HISTORY,
    PRIVACY,
    LICENSES
}
