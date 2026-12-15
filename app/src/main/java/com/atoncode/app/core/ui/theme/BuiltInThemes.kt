package com.atoncode.app.core.ui.theme

/**
 * The two themes shipped with the app (v2 STEP 4, part 1a).
 *
 * Both were contrast-checked with [Contrast] and with an offline WCAG 2.1
 * calculation before being written here; `ThemeSystemTest` re-checks every pair
 * on each test run, so a future edit that drops a body-text pair below AA fails
 * the build instead of reaching the UI.
 *
 * Design intent (MASTER_PROMPT_v2 STEP 4): a calm, warm-neutral surface with a
 * single muted teal accent — deliberately not Claude's orange and not Google's
 * blue. Light is a warm off-white with white cards; dark is a near-black slate
 * with lifted cards.
 *
 * Accent: light `#2F6F6A` (white text on it = 5.83:1), dark `#5FB8AE`
 * (near-black text on it = 8.33:1). See `STEP4_PLAN.md` §B2 for the three
 * candidates that were compared.
 *
 * The theme *ids* are deliberately unchanged (`aton_dark` / `aton_light`) so the
 * `active_theme_id` value already stored in DataStore keeps resolving after the
 * palette swap — no preference migration is needed.
 */
object BuiltInThemes {

    const val ATON_DARK_ID = "aton_dark"
    const val ATON_LIGHT_ID = "aton_light"

    val Dark = AtonThemeSeed(
        name = "Aton Dark",
        isDark = true,
        background = "#14161A",
        surface = "#1B1E23",
        card = "#21242A",
        surfaceVariant = "#343940",
        text = "#ECEBE8",
        textSecondary = "#A8A9A6",
        primary = "#5FB8AE",
        secondary = "#7BA9A0",
        tertiary = "#C0A0B8",
        success = "#4ADE80",
        warning = "#E8B44A",
        danger = "#F87171",
        info = "#5CC8E8",
        codeBackground = "#101216"
    )

    val Light = AtonThemeSeed(
        name = "Aton Light",
        isDark = false,
        background = "#FAF9F7",
        surface = "#FFFFFF",
        card = "#F4F2EE",
        surfaceVariant = "#D2CCC2",
        text = "#1C1B19",
        textSecondary = "#5C5953",
        primary = "#2F6F6A",
        secondary = "#3F5A56",
        tertiary = "#6E5468",
        success = "#1F7A4D",
        warning = "#8A5A00",
        danger = "#B3261E",
        info = "#1A6B8A",
        codeBackground = "#F4F3F0"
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