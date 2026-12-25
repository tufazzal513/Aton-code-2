package com.atoncode.app.feature.settings

import androidx.compose.ui.graphics.Color
import com.atoncode.app.core.ui.theme.AtonThemeSeed
import com.atoncode.app.core.ui.theme.BuiltInThemes
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What the colour picker edits. [hue] is 0..360, [saturation] and [value]
 * are 0..1 (HSV). Kept as plain Kotlin (no Compose state) so the hex ↔ HSV
 * conversion and validation can be unit tested on the JVM.
 */
data class ThemeHsv(
    val hue: Float,
    val saturation: Float,
    val value: Float
)

/**
 * One colour box in the custom theme editor. [key] is stable (used for test
 * tags and to remember the last picked colours); [field] is the matching
 * property of [AtonThemeSeed].
 */
data class ThemeColorField(
    val key: String,
    val label: String,
    val hint: String,
    val read: (AtonThemeSeed) -> String,
    val write: (AtonThemeSeed, String) -> AtonThemeSeed
)

/**
 * Pure helpers behind the colour picker (UI_UPDATE_PROMPT.md section C):
 * hex validation, hex ↔ HSV, the ready-made palette (guide colours first)
 * and the low-contrast warning pairs. No Android dependency.
 */
object ThemeColorMath {

    /** "#RRGGBB" or "RRGGBB" — exactly six hex digits. */
    private val hexPattern = Regex("#?[0-9A-Fa-f]{6}")

    /**
     * Returns the canonical "#RRGGBB" form of [input], or null when the text
     * is not a valid six-digit hex colour. Whitespace around it is ignored.
     */
    fun normalizeHex(input: String): String? {
        val trimmed = input.trim()
        if (!hexPattern.matches(trimmed)) return null
        return "#" + trimmed.removePrefix("#").uppercase()
    }

    /** Canonical "#RRGGBB" for [red]/[green]/[blue] components 0..255. */
    fun hexOf(red: Int, green: Int, blue: Int): String =
        "#%02X%02X%02X".format(
            red.coerceIn(0, 255),
            green.coerceIn(0, 255),
            blue.coerceIn(0, 255)
        )

    /** Hex of a Compose [Color] as "#RRGGBB" — delegates to the seed helper. */
    fun hexOf(color: Color): String = AtonThemeSeed.toHex(color)

    /**
     * Converts a hex colour to its HSV form. Invalid input returns black
     * (hue 0, saturation 0, value 0). Neutral greys report hue 0 so the hue
     * slider keeps the last hue the caller passes via [fallbackHue].
     */
    fun hexToHsv(hex: String, fallbackHue: Float = 0f): ThemeHsv? {
        val normalized = normalizeHex(hex) ?: return null
        return colorToHsv(AtonThemeSeed.parse(normalized), fallbackHue)
    }

    fun colorToHsv(color: Color, fallbackHue: Float = 0f): ThemeHsv {
        val r = color.red.coerceIn(0f, 1f)
        val g = color.green.coerceIn(0f, 1f)
        val b = color.blue.coerceIn(0f, 1f)
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        val hue = when {
            delta < 1e-4f -> fallbackHue
            max == r -> 60f * (((g - b) / delta) % 6f)
            max == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        val saturation = if (max <= 0f) 0f else delta / max
        return ThemeHsv(hue = normalizeHue(hue), saturation = saturation, value = max)
    }

    /** HSV → "#RRGGBB". Components are clamped so any slider input is safe. */
    fun hsvToHex(hsv: ThemeHsv): String {
        val h = normalizeHue(hsv.hue)
        val s = hsv.saturation.coerceIn(0f, 1f)
        val v = hsv.value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return hexOf(
            ((r1 + m) * 255f).roundToInt(),
            ((g1 + m) * 255f).roundToInt(),
            ((b1 + m) * 255f).roundToInt()
        )
    }

    fun normalizeHue(hue: Float): Float {
        val wrapped = hue % 360f
        return if (wrapped < 0f) wrapped + 360f else wrapped
    }

    /**
     * Ready-made swatches for the picker. Starts with the 2026-12-25 guide
     * colours (accent, surfaces, secondary text, status, syntax) then adds a
     * few neutral greys. Shown in a wrapping row; no role is implied.
     */
    val guidePalette: List<String> = listOf(
        "#4F46E5", "#6366F1", "#818CF8",
        "#0EA5E9", "#8B5CF6", "#EC4899",
        "#10B981", "#34D399", "#F59E0B", "#DC2626",
        "#EF4444", "#F472B6", "#F43F5E", "#38BDF8",
        "#0E131F", "#0F172A", "#1F2937", "#334155",
        "#64748B", "#94A3B8", "#E2E8F0", "#F8FAFC", "#FFFFFF"
    )

    /** Guide colours that are not already in [guidePalette], as a fallback set. */
    val guideExtras: List<String> = listOf(
        "#0B0F19", "#111827", "#EEF2FF", "#1E1B4B"
    )

    /**
     * Low-contrast warnings for the given seed text: text pairs that would be
     * unreadable if used as-is. Empty list = nothing to warn about. The
     * derived theme still fixes contrast, so this is advice, not a block.
     *
     * Status colours are intentionally NOT checked against the background:
     * the guide uses success/warning/blue as bright FILLS with #0F172A text,
     * which have low contrast on a white-ish background by design.
     */
    fun contrastWarnings(seed: AtonThemeSeed): List<String> {
        val out = mutableListOf<String>()
        fun check(label: String, hex: String, background: Color, minimum: Double) {
            val normalized = normalizeHex(hex) ?: return
            val color = AtonThemeSeed.parse(normalized)
            val ratio = com.atoncode.app.core.ui.theme.Contrast.ratio(color, background)
            if (ratio < minimum) {
                val formatted = java.lang.String.format(java.util.Locale.US, "%.1f", ratio)
                out += "$label has low contrast ($formatted:1, needs $minimum:1)"
            }
        }
        val bg = seed.backgroundColor
        check("Text", seed.text, bg, com.atoncode.app.core.ui.theme.Contrast.AA_TEXT)
        check("Secondary text", seed.textSecondary, bg, com.atoncode.app.core.ui.theme.Contrast.AA_TEXT)
        // Guide: accent text, links and small icons use accentText (dark
        // #818CF8) or fall back to primary — checked at body-text AA.
        check(
            "Accent text",
            seed.accentText ?: seed.primary,
            bg,
            com.atoncode.app.core.ui.theme.Contrast.AA_TEXT
        )
        // Optional chat bubble: main text sits on it when present.
        val bubble = seed.userBubbleColor
        if (bubble != null) {
            check(
                "Text on user bubble",
                seed.text,
                bubble,
                com.atoncode.app.core.ui.theme.Contrast.AA_TEXT
            )
        }
        return out
    }

    /**
     * The 18 colour boxes of the editor, in display order: the 14 seed
     * colours, then the four optional guide overrides. An optional box that
     * is empty shows the derived default [fallback] and writes the typed or
     * picked hex into the seed; clearing it returns to the derived default.
     */
    fun colorFields(): List<ThemeColorField> = listOf(
        ThemeColorField("background", "Background", "App background", { it.background }, { s, v -> s.copy(background = v) }),
        ThemeColorField("surface", "Surface", "Panels and sheets", { it.surface }, { s, v -> s.copy(surface = v) }),
        ThemeColorField("card", "Card", "Cards and lists", { it.card }, { s, v -> s.copy(card = v) }),
        ThemeColorField("surfaceVariant", "Surface variant", "Chips and inputs", { it.surfaceVariant }, { s, v -> s.copy(surfaceVariant = v) }),
        ThemeColorField("text", "Text", "Main text", { it.text }, { s, v -> s.copy(text = v) }),
        ThemeColorField("textSecondary", "Text secondary", "Supporting text", { it.textSecondary }, { s, v -> s.copy(textSecondary = v) }),
        ThemeColorField("primary", "Primary", "Accent", { it.primary }, { s, v -> s.copy(primary = v) }),
        ThemeColorField("secondary", "Secondary", "Blue accent", { it.secondary }, { s, v -> s.copy(secondary = v) }),
        ThemeColorField("tertiary", "Tertiary", "Purple accent", { it.tertiary }, { s, v -> s.copy(tertiary = v) }),
        ThemeColorField("success", "Success", "Done and open", { it.success }, { s, v -> s.copy(success = v) }),
        ThemeColorField("warning", "Warning", "Caution", { it.warning }, { s, v -> s.copy(warning = v) }),
        ThemeColorField("danger", "Danger", "Errors", { it.danger }, { s, v -> s.copy(danger = v) }),
        ThemeColorField("info", "Info", "Notes and hints", { it.info }, { s, v -> s.copy(info = v) }),
        ThemeColorField("codeBackground", "Code background", "Editor and code blocks", { it.codeBackground }, { s, v -> s.copy(codeBackground = v) }),
        ThemeColorField("elevated", "Elevated", "Optional — lifted panels", { it.elevated ?: "" }, { s, v -> s.copy(elevated = v.ifBlank { null }) }),
        ThemeColorField("userBubble", "User bubble", "Optional — chat bubble", { it.userBubble ?: "" }, { s, v -> s.copy(userBubble = v.ifBlank { null }) }),
        ThemeColorField("fillPrimary", "Button fill", "Optional — filled button", { it.fillPrimary ?: "" }, { s, v -> s.copy(fillPrimary = v.ifBlank { null }) }),
        ThemeColorField("accentText", "Accent text", "Optional — links and icons", { it.accentText ?: "" }, { s, v -> s.copy(accentText = v.ifBlank { null }) })
    )

    /** Derived default shown in an empty optional box (never null). */
    fun optionalFallback(key: String, isDark: Boolean): String {
        val base = if (isDark) BuiltInThemes.Dark else BuiltInThemes.Light
        return when (key) {
            "userBubble" -> AtonThemeSeed.toHex(base.userBubbleColor ?: base.primaryColor)
            "fillPrimary" -> AtonThemeSeed.toHex(base.fillPrimaryColor ?: base.primaryColor)
            "accentText" -> AtonThemeSeed.toHex(base.accentTextColor ?: base.primaryColor)
            else -> AtonThemeSeed.toHex(base.cardColor)
        }
    }
}
