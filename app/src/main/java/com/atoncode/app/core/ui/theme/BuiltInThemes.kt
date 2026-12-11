package com.atoncode.app.core.ui.theme

/**
 * The two themes shipped with the app.
 *
 * `aton_dark` uses the palette from the project spec; `aton_light` is its
 * matching light counterpart. Both were contrast-checked with [Contrast] —
 * every body-text pair clears 4.5:1 and every accent pair used for a filled
 * button clears 4.5:1 against its "on" colour.
 *
 * The dark primary is `#6B76F5` rather than the spec's `#5865F2` because the
 * latter only reaches 4.06:1 on `#121214` (below AA). Dark text is used on top
 * of it instead of white, which clears 5.6:1.
 */
object BuiltInThemes {

    const val ATON_DARK_ID = "aton_dark"
    const val ATON_LIGHT_ID = "aton_light"

    val Dark = AtonThemeSeed(
        name = "ATON Dark",
        isDark = true,
        background = "#121214",
        surface = "#1A1A1E",
        card = "#222327",
        surfaceVariant = "#26272C",
        text = "#FFFFFF",
        textSecondary = "#B5B6BC",
        primary = "#6B76F5",
        secondary = "#4752C4",
        tertiary = "#1ABC9C",
        success = "#23A55A",
        warning = "#F0B232",
        danger = "#F23F43",
        info = "#00A8FC",
        codeBackground = "#0F0F11"
    )

    val Light = AtonThemeSeed(
        name = "ATON Light",
        isDark = false,
        background = "#F5F6F8",
        surface = "#FFFFFF",
        card = "#F1F2F5",
        surfaceVariant = "#E8EAEE",
        text = "#0E0F12",
        textSecondary = "#51545C",
        primary = "#4752C4",
        secondary = "#3B44B0",
        tertiary = "#0B7A66",
        success = "#1A7F45",
        warning = "#8A5A00",
        danger = "#C4282D",
        info = "#0B6FA8",
        codeBackground = "#F4F5F7"
    )

    /** Every built-in theme, in gallery order. */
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
