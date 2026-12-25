package com.atoncode.app.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
 * The type scale as named tokens (v2 STEP 4, part 1a).
 *
 * Sizes are declared once here and `AtonTypography` below is built from them,
 * so a future change is one edit instead of twelve. Only the four weights the
 * bundled static Inter/JetBrains Mono files actually provide are used
 * (Regular/Medium/SemiBold/Bold) — see the theme KDoc and the licenses dialog.
 */
object AtonTypeScale {
    val display = 28.sp to 34.sp
    val title = 20.sp to 26.sp
    val heading = 18.sp to 24.sp
    val body = 15.sp to 22.sp
    val bodySmall = 13.sp to 19.sp
    val label = 12.sp to 16.sp
    val mono = 13.sp to 19.sp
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

val AtonTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = AtonTypeScale.display.first,
        lineHeight = AtonTypeScale.display.second,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = AtonTypeScale.body.first,
        lineHeight = AtonTypeScale.body.second,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = AtonTypeScale.label.first,
        lineHeight = AtonTypeScale.label.second,
        letterSpacing = 0.1.sp
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.1.sp
    )
)
