package com.atoncode.app.feature.settings.registry

/**
 * Where tapping a search result sends the user.
 *
 * Sealed on purpose: a free-form string would let a typo point at a page that
 * does not exist. Every branch is resolved by the UI layer in one place.
 */
sealed interface SettingsDestination {
    /** Opens a settings sub-page (full screen). */
    data class SubPage(val page: SettingsSubPage) : SettingsDestination

    /** Opens a dialog or bottom sheet that is hosted by the settings screens. */
    data class Dialog(val dialog: SettingsDialogTarget) : SettingsDestination

    /** Leaves settings entirely (provider list, GitHub, models, …). */
    data class External(val routeKey: String) : SettingsDestination
}

/**
 * One searchable setting.
 *
 * [title] and [summary] are display text; [keywords] are search-only aliases.
 * **Never** put stored values in here — no API keys, tokens, paths or model
 * ids. Search must only ever match names and keywords.
 *
 * [focusKey] is an optional Compose test tag inside the destination screen; the
 * target screen scrolls to it so the user lands on the exact row.
 *
 * [preferenceKeys] are the DataStore key names this setting writes. They are
 * used only to prove coverage in tests and to route `focusKey` deep links —
 * their *values* are never read here.
 */
data class SettingEntry(
    val id: String,
    val title: String,
    val summary: String,
    val section: SettingsSection,
    val keywords: List<String> = emptyList(),
    val iconKey: String = "settings",
    val destination: SettingsDestination = SettingsDestination.SubPage(SettingsSubPage.GENERAL),
    val focusKey: String? = null,
    val preferenceKeys: List<String> = emptyList()
) {
    /** Everything the search index may look at — never values, only names. */
    internal val searchableText: String =
        buildString {
            append(title)
            summary.takeIf { it.isNotBlank() }?.let { append(' ').append(it) }
            keywords.forEach { append(' ').append(it) }
            id.let { append(' ').append(it) }
        }.lowercase()
}
