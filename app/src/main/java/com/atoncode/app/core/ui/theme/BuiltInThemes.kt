package com.atoncode.app.core.ui.theme

/**
 * The two themes shipped with the app.
 *
 * Palette (2026-12-25, UI_UPDATE_PROMPT.md section B — replaces the old
 * gold-amber palette; "Aton Gold" is removed and a stored selection of it falls
 * back to the default via [ThemeManager]):
 *  - Light: background #F8FAFC, card #FFFFFF, border #E2E8F0, text #0F172A,
 *    secondary text #64748B, primary indigo #4F46E5, GitHub blue #0EA5E9,
 *    success #10B981, warning #F59E0B, error #EF4444, user bubble #EEF2FF,
 *    editor/terminal area #0E131F.
 *  - Dark: background #0B0F19, card #111827, elevated #1F2937, border #334155,
 *    text #F8FAFC, secondary text #94A3B8, accent #6366F1 (text/links/small
 *    icons #818CF8), user bubble #1E1B4B, editor #0E131F.
 *
 * Theme *ids* are deliberately unchanged (`aton_dark` / `aton_light`) so the
 * `active_theme_id` already stored in DataStore keeps resolving after the
 * palette swap — no preference migration is needed.
 */
object BuiltInThemes {

    const val ATON_DARK_ID = "aton_dark"
    const val ATON_LIGHT_ID = "aton_light"

    val Dark = AtonThemeSeed(
        name = "Aton Dark",
        isDark = true,
        background = "#0B0F19",
        surface = "#111827",
        card = "#111827",
        surfaceVariant = "#334155",
        text = "#F8FAFC",
        textSecondary = "#94A3B8",
        // Dark guide accent fill is #6366F1; text/links/small icons use the
        // readable #818CF8 (accentText) — #4F46E5 is too weak on dark.
        primary = "#6366F1",
        secondary = "#0EA5E9",
        tertiary = "#8B5CF6",
        success = "#10B981",
        warning = "#F59E0B",
        danger = "#EF4444",
        info = "#0EA5E9",
        codeBackground = "#0E131F",
        elevated = "#1F2937",
        userBubble = "#1E1B4B",
        fillPrimary = "#4F46E5",
        accentText = "#818CF8"
    )

    val Light = AtonThemeSeed(
        name = "Aton Light",
        isDark = false,
        background = "#F8FAFC",
        surface = "#FFFFFF",
        card = "#FFFFFF",
        surfaceVariant = "#E2E8F0",
        text = "#0F172A",
        textSecondary = "#64748B",
        primary = "#4F46E5",
        secondary = "#0EA5E9",
        tertiary = "#8B5CF6",
        success = "#10B981",
        warning = "#F59E0B",
        danger = "#EF4444",
        info = "#0EA5E9",
        codeBackground = "#0E131F",
        userBubble = "#EEF2FF",
        fillPrimary = "#4F46E5",
        accentText = "#4F46E5"
    )

    /** Every built-in theme, in gallery order (dark first — the app's default). */
    val all: List<AtonThemeSeed> = listOf(Dark, Light)

    fun byId(id: String): AtonThemeSeed? = all.firstOrNull { idOf(it) == id }

    fun idOf(seed: AtonThemeSeed): String = when (seed.name) {
        Dark.name -> ATON_DARK_ID
        Light.name -> ATON_LIGHT_ID
        else -> seed.name.lowercase().replace(' ', '_')
    }

    /** Fallback used when a stored id no longer exists. */
    val default: AtonThemeSeed = Dark
}
