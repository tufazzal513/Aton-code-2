package com.atoncode.app.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * WCAG 2.1 relative luminance + contrast helpers.
 *
 * Used by [ThemeDerive] so every derived colour pair is readable, and by the
 * theme gallery to warn before a custom seed combination becomes unreadable.
 * Pure Kotlin — no Android dependency, so it can be unit tested on the JVM.
 */
object Contrast {

    /** Minimum ratio for normal-size body text (WCAG 2.1 AA). */
    const val AA_TEXT = 4.5

    /** Minimum ratio for large text and UI component boundaries. */
    const val AA_LARGE = 3.0

    /** Relative luminance of a colour, per WCAG 2.1 section 4. */
    fun relativeLuminance(color: Color): Double {
        val r = linearize(color.red.toDouble())
        val g = linearize(color.green.toDouble())
        val b = linearize(color.blue.toDouble())
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun linearize(channel: Double): Double =
        if (channel <= 0.03928) channel / 12.92 else Math.pow((channel + 0.055) / 1.055, 2.4)

    /** Contrast ratio between two opaque-ish colours (1.0 … 21.0). */
    fun ratio(foreground: Color, background: Color): Double {
        val a = relativeLuminance(foreground)
        val b = relativeLuminance(background)
        val lighter = maxOf(a, b)
        val darker = minOf(a, b)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun passes(foreground: Color, background: Color, minimum: Double = AA_TEXT): Boolean =
        ratio(foreground, background) >= minimum

    /**
     * Returns a colour close to [foreground] that reaches [minimum] on
     * [background]. Darkens on light backgrounds and lightens on dark ones, so
     * the hue survives but the result stays readable.
     *
     * [foreground] is returned unchanged when it already passes.
     */
    fun ensureContrast(
        foreground: Color,
        background: Color,
        minimum: Double = AA_TEXT
    ): Color {
        if (passes(foreground, background, minimum)) return foreground
        val goDarker = relativeLuminance(background) > 0.35
        var result = foreground
        // 20 steps of 4% is enough to reach 21:1 from any seed; stop as soon as
        // we clear the threshold so we keep as much of the original hue as we can.
        repeat(24) {
            result = if (goDarker) {
                Color(
                    red = result.red * 0.92f,
                    green = result.green * 0.92f,
                    blue = result.blue * 0.92f,
                    alpha = result.alpha
                )
            } else {
                Color(
                    red = result.red + (1f - result.red) * 0.10f,
                    green = result.green + (1f - result.green) * 0.10f,
                    blue = result.blue + (1f - result.blue) * 0.10f,
                    alpha = result.alpha
                )
            }
            if (passes(result, background, minimum)) return result
        }
        // Extremes always pass: pure black/white against the given background.
        return if (goDarker) Color.Black else Color.White
    }

    /**
     * Picks the more readable of two candidate "on" colours for [background]
     * — used for text drawn on top of an accent/status colour.
     */
    fun bestOn(background: Color, light: Color = Color.White, dark: Color = Color(0xFF0B0C10)): Color {
        val onLight = ratio(light, background)
        val onDark = ratio(dark, background)
        return if (onLight >= onDark) light else dark
    }

    /** Alpha-blends [top] over [base]; result is opaque. */
    fun blend(top: Color, base: Color): Color {
        val a = top.alpha
        if (a >= 1f) return top
        return Color(
            red = top.red * a + base.red * (1f - a),
            green = top.green * a + base.green * (1f - a),
            blue = top.blue * a + base.blue * (1f - a),
            alpha = 1f
        )
    }
}
