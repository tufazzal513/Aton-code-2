package com.atoncode.app.core.ui.theme

/**
 * The two themes shipped with the app (v2 STEP 4, part 1a).
 *
 * Both were contrast-checked with [Contrast] and with an offline WCAG 2.1
 * calculation before being written here; `ThemeSystemTest` re-checks every pair
 * on each test run, so a future edit that drops a body-text pair below AA fails
 * the build instead of reaching the UI.
 *
 * Design intent (MASTER_PROMPT_v2 STEP 4): a warm-neutral surface with a single
 * gold-amber accent that matches the app's gold-on-black logo. Light is a warm
 * off-white with white cards; dark is a near-black slate with lifted cards.
 *
 * Accent (v2 STEP 4, part 4-ACCENT — changed from teal to gold-amber at the
 * user's request so the accent matches `aton_logo_tile`): light `#945E00`
 * (white text on it = 5.44:1, accent on background = 5.17:1), dark `#F4C97A`
 * (near-black text on it = 11.75:1, accent on background = 11.63:1).
 *
 * `warning` deliberately sits at a distinctly redder hue (light `#A83A00`,
 * dark `#FF9A62`, both ~hue 21 against the accent's ~hue 38) so a warning chip
 * can never be mistaken for the accent. The retired teal survives as `info`
 * (light `#2F6F6A`, dark `#5FB8AE`).
 *
 * See `STEP4_PLAN.md` §B2 for the accent candidates that were compared.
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
        primary = "#F4C97A",
        secondary = "#BFA07A",
        tertiary = "#C0A0B8",
        success = "#4ADE80",
        warning = "#FF9A62",
        danger = "#F87171",
        info = "#5FB8AE",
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
        primary = "#945E00",
        secondary = "#7A5A2E",
        tertiary = "#6E5468",
        success = "#1F7A4D",
        warning = "#A83A00",
        danger = "#B3261E",
        info = "#2F6F6A",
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