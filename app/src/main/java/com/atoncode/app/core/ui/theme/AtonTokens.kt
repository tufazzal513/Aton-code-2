package com.atoncode.app.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The single source of truth for every colour in the app.
 *
 * Screens must read colours from these tokens — never from `Color(0x…)`
 * literals. [com.atoncode.app.core.ui.theme.ThemeDerive] builds the whole set
 * from a small [AtonThemeSeed]; a new theme only needs 14 seed values.
 *
 * Groups follow the product language: surface → text → line → accent → status
 * → chat → code → editor → terminal.
 */
@Immutable
data class AtonTokens(
    val id: String,
    val isDark: Boolean,

    val surface: AtonSurfaceColors,
    val text: AtonTextColors,
    val line: AtonLineColors,
    val accent: AtonAccentColors,
    val status: AtonStatusColors,
    val chat: AtonChatColors,
    val code: AtonCodeColors,
    val editor: AtonEditorColors,
    val terminal: AtonTerminalColors,
    val syntax: AtonSyntaxColors
)

@Immutable
data class AtonSurfaceColors(
    val background: Color,
    val surface: Color,
    val card: Color,
    val surfaceVariant: Color,
    val surfaceHigh: Color,
    val overlay: Color
)

@Immutable
data class AtonTextColors(
    val primary: Color,
    val secondary: Color,
    val muted: Color,
    val onAccent: Color,
    val inverse: Color
)

@Immutable
data class AtonLineColors(
    val border: Color,
    val outline: Color,
    val subtle: Color,
    val divider: Color
)

@Immutable
data class AtonAccentColors(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val tertiary: Color,
    val onTertiary: Color
)

/** Status colours plus their soft container variants used by banners and chips. */
@Immutable
data class AtonStatusColors(
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val plan: Color,
    val planContainer: Color,
    val onPlanContainer: Color
)

@Immutable
data class AtonChatColors(
    val userBubble: Color,
    val onUserBubble: Color,
    val assistantBubble: Color,
    val onAssistantBubble: Color,
    val thinkingBackground: Color,
    val onThinking: Color,
    val thinkingBorder: Color,
    val inputBackground: Color,
    val inputBorder: Color
)

@Immutable
data class AtonCodeColors(
    val background: Color,
    val onBackground: Color,
    val inlineBackground: Color,
    val inlineText: Color,
    val border: Color
)

@Immutable
data class AtonEditorColors(
    val background: Color,
    val panel: Color,
    val text: Color,
    val muted: Color,
    val selection: Color,
    val currentLine: Color,
    val gutter: Color,
    val gutterActive: Color,
    val matchedBracket: Color,
    val findHighlight: Color,
    val findActiveHighlight: Color,
    val diffAdded: Color,
    val diffRemoved: Color,
    val gitModified: Color,
    val gitAdded: Color,
    val gitUnversioned: Color,
    val popup: Color,
    val keycap: Color
)

/**
 * Terminal palette. The 16 ANSI values drive
 * [com.atoncode.app.core.terminal.TerminalAnsiParser]; they are normalised so
 * that index 0 is always the darkest slot and 7 the lightest, which keeps
 * `ls --color` output readable on both light and dark themes.
 */
@Immutable
data class AtonTerminalColors(
    val background: Color,
    val foreground: Color,
    val cursor: Color,
    val selection: Color,
    val ansi: List<Color>
) {
    fun ansiAt(index: Int): Color = ansi[index.coerceIn(0, ansi.lastIndex)]

    /** 256-colour cube lookup, derived from [ansi] so it follows the theme. */
    fun ansi256(index: Int): Color {
        if (index < 16) return ansiAt(index)
        if (index >= 232) {
            val step = ((index - 232) * 10 + 8) / 255f
            return Color(step, step, step)
        }
        val i = index - 16
        val r = (i / 36) % 6
        val g = (i / 6) % 6
        val b = i % 6
        fun channel(v: Int) = if (v == 0) 0f else (v * 40 + 55) / 255f
        return Color(channel(r), channel(g), channel(b))
    }
}

@Immutable
data class AtonSyntaxColors(
    val keyword: Color,
    val type: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val function: Color,
    val property: Color,
    val annotation: Color,
    val punctuation: Color,
    val tag: Color,
    val attribute: Color,
    val defaultText: Color,
    val todo: Color
)
