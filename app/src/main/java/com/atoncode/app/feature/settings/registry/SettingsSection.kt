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
        summary = "Terminal, Linux, editor, permissions, commands, GitHub",
        iconKey = "terminal"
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
        summary = "Diagnostics, privacy, licences, about",
        iconKey = "settings"
    )
}

/** Sub-pages a setting can open. Mapped to real navigation routes in the UI layer. */
enum class SettingsSubPage {
    GENERAL,
    APP,
    AI,
    DEVELOP,
    DATA,
    SYSTEM,
    TERMINAL,
    WORKSPACE,
    GITHUB,
    STORAGE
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
