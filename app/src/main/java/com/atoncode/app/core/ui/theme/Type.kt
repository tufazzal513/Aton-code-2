package com.atoncode.app.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.atoncode.agent.R

val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold)
)

/**
 * Monospace family **with the platform text fallback behind it**.
 *
 * `JetBrainsMonoFontFamily` ships one static, latin-only `.ttf`. Any glyph it
 * cannot draw — Bengali above all, plus Devanagari and emoji — is resolved by
 * Android's own fallback chain, so text stays readable instead of turning into
 * missing-glyph boxes. This alias makes that a deliberate, documented choice
 * rather than something a reader has to assume.
 *
 * Do **not** swap this for `FontFamily.Monospace`: Android's built-in mono alias
 * is a different, heavier typeface and it would restyle every code block.
 */
val AtonLegibleMonoFontFamily: FontFamily = JetBrainsMonoFontFamily

/**
 * Centred line height with no trimming (L7 typography).
 *
 * Extra space above and below each line is split evenly instead of piling up
 * under the first line, so single-line rows and multi-line prose keep the same
 * rhythm. Compose 1.7 already ships `includeFontPadding = false`, which the
 * trim needs.
 */
val AtonCenteredLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None
)

/**
 * The type scale as named tokens (v2 STEP 4, part 1a; re-aligned in look L7).
 *
 * Sizes are declared once here and `AtonTypography` below is built from them,
 * so a future change is one edit instead of twelve. Only the four weights the
 * bundled static Inter/JetBrains Mono files actually provide are used
 * (Regular/Medium/SemiBold/Bold) — see the theme KDoc and the licenses dialog.
 *
 * L7 sizes follow the AntiGem-based look plan: body 16/24, secondary body
 * 14/20, caption 13/18, labels 12/16 and 11/14, code stays JetBrains Mono.
 */
object AtonTypeScale {
    val display = 28.sp to 34.sp
    val title = 22.sp to 28.sp
    val section = 20.sp to 26.sp
    val heading = 18.sp to 24.sp
    val body = 16.sp to 24.sp
    val bodyMedium = 14.sp to 20.sp
    val caption = 13.sp to 18.sp
    val label = 12.sp to 16.sp
    val labelSmall = 11.sp to 14.sp
    val mono = 13.sp to 20.sp
}

/**
 * Monospace text styles reserved strictly for code, commands, file paths, model IDs, and token counts.
 */
object AtonMonoTypography {
    val body = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp
    )
    val medium = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp
    )
    val small = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp
    )
}

/**
 * Chat prose metrics (look L7), aligned with the AntiGem-based look plan.
 *
 * User text 16/23, answer 16/25 with 0.1 sp tracking, thinking 13.5/21,
 * headings 20/28 · 18/26 · 16.5/24 · 16/24 (bold, slight negative tracking on
 * H1/H2), quotes and tables 14/21, compact table cells 13/19, fenced code
 * 13/20 and 12/18 in JetBrains Mono. Every style uses the centred, untrimmed
 * line height so prose, bubbles and code share one baseline rhythm.
 */
object AtonChatType {
    val userText = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.1.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val answer = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 25.sp,
        letterSpacing = 0.1.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val thinking = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val heading1 = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val heading2 = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.1).sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val heading3 = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.5.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val heading4 = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val quote = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.1.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val table = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.1.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val tableSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val code = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val codeSmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
    val codeLabel = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp,
        lineHeightStyle = AtonCenteredLineHeight
    )
}

val AtonTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = AtonTypeScale.display.first,
        lineHeight = AtonTypeScale.display.second,
        letterSpacing = (-0.5).sp,
        lineHeightStyle = AtonCenteredLineHeight
    ),
    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = AtonTypeScale.title.first,
        lineHeight = AtonTypeScale.title.second,
        letterSpacing = (-0.3).sp,
        lineHeightStyle = AtonCenteredLineHeight
    ),
    headlineSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = AtonTypeScale.section.first,
        lineHeight = AtonTypeScale.section.second,
        letterSpacing = (-0.2).sp,
        lineHeightStyle = AtonCenteredLineHeight
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = AtonTypeScale.heading.first,
        lineHeight = AtonTypeScale.heading.second,
        letterSpacing = (-0.2).sp,
        lineHeightStyle = AtonCenteredLineHeight
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        lineHeightStyle = AtonCenteredLineHeight
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp,
        lineHeightStyle = AtonCenteredLineHeight
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = AtonTypeScale.body.first,
        lineHeight = AtonTypeScale.body.second,
        letterSpacing = 0.1.sp,
        lineHeightStyle = AtonCenteredLineHeight
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = AtonTypeScale.bodyMedium.first,
        lineHeight = AtonTypeScale.bodyMedium.second,
        letterSpacing = 0.1.sp,
        lineHeightStyle = AtonCenteredLineHeight
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = AtonTypeScale.caption.first,
        lineHeight = AtonTypeScale.caption.second,
        letterSpacing = 0.1.sp,
        lineHeightStyle = AtonCenteredLineHeight
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = AtonTypeScale.label.first,
        lineHeight = AtonTypeScale.label.second,
        letterSpacing = 0.1.sp
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = AtonTypeScale.labelSmall.first,
        lineHeight = AtonTypeScale.labelSmall.second,
        letterSpacing = 0.1.sp
    )
)
