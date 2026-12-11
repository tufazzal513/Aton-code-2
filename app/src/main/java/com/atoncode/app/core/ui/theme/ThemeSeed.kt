package com.atoncode.app.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable

/**
 * The 14 seed colours a theme author sets. Everything else is derived by
 * [ThemeDerive], so a custom theme stays coherent without hand-picking
 * forty values.
 *
 * Serialisable because custom themes are stored as JSON in DataStore.
 */
@Immutable
@Serializable
data class AtonThemeSeed(
    val name: String,
    val isDark: Boolean,
    val background: String,
    val surface: String,
    val card: String,
    val surfaceVariant: String,
    val text: String,
    val textSecondary: String,
    val primary: String,
    val secondary: String,
    val tertiary: String,
    val success: String,
    val warning: String,
    val danger: String,
    val info: String,
    val codeBackground: String
) {
    /** Parsed views of the stored hex strings. */
    val backgroundColor: Color get() = parse(background)
    val surfaceColor: Color get() = parse(surface)
    val cardColor: Color get() = parse(card)
    val surfaceVariantColor: Color get() = parse(surfaceVariant)
    val textColor: Color get() = parse(text)
    val textSecondaryColor: Color get() = parse(textSecondary)
    val primaryColor: Color get() = parse(primary)
    val secondaryColor: Color get() = parse(secondary)
    val tertiaryColor: Color get() = parse(tertiary)
    val successColor: Color get() = parse(success)
    val warningColor: Color get() = parse(warning)
    val dangerColor: Color get() = parse(danger)
    val infoColor: Color get() = parse(info)
    val codeBackgroundColor: Color get() = parse(codeBackground)

    companion object {
        fun parse(hex: String): Color {
            val clean = hex.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
            val value = clean.toLongOrNull(16) ?: return Color(0xFF000000)
            return when (clean.length) {
                6 -> Color(0xFF000000L or value)
                8 -> Color(value)
                else -> Color(0xFF000000)
            }
        }

        fun toHex(color: Color): String {
            val r = (color.red * 255f + 0.5f).toInt().coerceIn(0, 255)
            val g = (color.green * 255f + 0.5f).toInt().coerceIn(0, 255)
            val b = (color.blue * 255f + 0.5f).toInt().coerceIn(0, 255)
            return "#%02X%02X%02X".format(r, g, b)
        }
    }
}
