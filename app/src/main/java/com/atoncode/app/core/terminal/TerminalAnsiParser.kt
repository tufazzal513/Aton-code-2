package com.atoncode.app.core.terminal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.atoncode.app.core.ui.theme.AtonTerminalColors

object TerminalAnsiParser {

    private val ANSI_REGEX = Regex("\u001B\\[([0-9;]*)m")

    private val STANDARD_COLORS = arrayOf(
        Color(0xFF000000), // 0 Black
        Color(0xFFCD3131), // 1 Red
        Color(0xFF0DBC79), // 2 Green
        Color(0xFFE5E510), // 3 Yellow
        Color(0xFF2472C8), // 4 Blue
        Color(0xFFBC3FBC), // 5 Magenta
        Color(0xFF11A8CD), // 6 Cyan
        Color(0xFFE5E5E5)  // 7 White
    )

    private val BRIGHT_COLORS = arrayOf(
        Color(0xFF666666), // 0 Bright Black (Gray)
        Color(0xFFF14C4C), // 1 Bright Red
        Color(0xFF23D18B), // 2 Bright Green
        Color(0xFFF5F543), // 3 Bright Yellow
        Color(0xFF3B8EEA), // 4 Bright Blue
        Color(0xFFD670D6), // 5 Bright Magenta
        Color(0xFF29B8DB), // 6 Bright Cyan
        Color(0xFFFFFFFF)  // 7 Bright White
    )

    fun parse(
        raw: String,
        defaultColor: Color,
        palette: AtonTerminalColors? = null
    ): AnnotatedString {
        if (!raw.contains("\u001B[")) {
            return AnnotatedString(raw)
        }

        val standardColors = standard(palette)
        val brightColors = bright(palette)

        return buildAnnotatedString {
            var currentIndex = 0
            var currentColor = defaultColor
            var currentBold = false
            var currentBg: Color? = null

            val matches = ANSI_REGEX.findAll(raw)
            for (match in matches) {
                val matchRange = match.range
                if (matchRange.first > currentIndex) {
                    val segment = raw.substring(currentIndex, matchRange.first)
                    val style = SpanStyle(
                        color = currentColor,
                        fontWeight = if (currentBold) FontWeight.Bold else FontWeight.Normal,
                        background = currentBg ?: Color.Unspecified
                    )
                    pushStyle(style)
                    append(segment)
                    pop()
                }

                // Process ANSI codes
                val codesStr = match.groupValues[1]
                val codes = if (codesStr.isEmpty()) listOf(0) else codesStr.split(';').mapNotNull { it.toIntOrNull() }
                var i = 0
                while (i < codes.size) {
                    when (val code = codes[i]) {
                        0 -> {
                            currentColor = defaultColor
                            currentBold = false
                            currentBg = null
                        }
                        1 -> currentBold = true
                        22 -> currentBold = false
                        in 30..37 -> currentColor = standardColors[code - 30]
                        39 -> currentColor = defaultColor
                        in 40..47 -> currentBg = standardColors[code - 40]
                        49 -> currentBg = null
                        in 90..97 -> currentColor = brightColors[code - 90]
                        in 100..107 -> currentBg = brightColors[code - 100]
                        38 -> {
                            // 38;5;N 256 color
                            if (i + 2 < codes.size && codes[i + 1] == 5) {
                                currentColor = color256(codes[i + 2], palette)
                                i += 2
                            }
                        }
                        48 -> {
                            // 48;5;N 256 background
                            if (i + 2 < codes.size && codes[i + 1] == 5) {
                                currentBg = color256(codes[i + 2], palette)
                                i += 2
                            }
                        }
                    }
                    i++
                }

                currentIndex = matchRange.last + 1
            }

            if (currentIndex < raw.length) {
                val segment = raw.substring(currentIndex)
                val style = SpanStyle(
                    color = currentColor,
                    fontWeight = if (currentBold) FontWeight.Bold else FontWeight.Normal,
                    background = currentBg ?: Color.Unspecified
                )
                pushStyle(style)
                append(segment)
                pop()
            }
        }
    }

    /** The theme's 16 ANSI colours, or the legacy fixed palette when none is set. */
    private fun standard(palette: AtonTerminalColors?): Array<Color> =
        palette?.let { Array(8) { i -> it.ansiAt(i) } } ?: STANDARD_COLORS

    private fun bright(palette: AtonTerminalColors?): Array<Color> =
        palette?.let { Array(8) { i -> it.ansiAt(i + 8) } } ?: BRIGHT_COLORS

    private fun color256(index: Int, palette: AtonTerminalColors?): Color {
        if (palette != null) return palette.ansi256(index)
        return when {
            index in 0..7 -> STANDARD_COLORS[index]
            index in 8..15 -> BRIGHT_COLORS[index - 8]
            index in 16..231 -> {
                val n = index - 16
                val r = (n / 36) * 51
                val g = ((n % 36) / 6) * 51
                val b = (n % 6) * 51
                Color(r, g, b)
            }
            index in 232..255 -> {
                val gray = (index - 232) * 10 + 8
                Color(gray, gray, gray)
            }
            else -> Color.Unspecified
        }
    }
}
