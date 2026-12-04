package com.atoncode.app.core.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.atoncode.app.domain.model.ThemeMode

private val DarkColorScheme = darkColorScheme(
    primary = AtonPrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = AtonPrimaryBlueContainer,
    onPrimaryContainer = Color(0xFFBFDBFE),
    secondary = AtonAccentCyan,
    onSecondary = Color(0xFF082F49),
    secondaryContainer = AtonDarkSurfaceHigh,
    onSecondaryContainer = AtonDarkTextPrimary,
    tertiary = AtonPlanPurple,
    onTertiary = Color.White,
    tertiaryContainer = AtonPlanPurpleContainer,
    onTertiaryContainer = Color(0xFFE9D5FF),
    background = AtonDarkBackground,
    onBackground = AtonDarkTextPrimary,
    surface = AtonDarkSurface,
    onSurface = AtonDarkTextPrimary,
    surfaceVariant = AtonDarkSurfaceElevated,
    onSurfaceVariant = AtonDarkTextSecondary,
    surfaceContainerLowest = AtonDarkBackground,
    surfaceContainerLow = AtonDarkSurface,
    surfaceContainer = AtonDarkSurfaceElevated,
    surfaceContainerHigh = AtonDarkSurfaceHigh,
    outline = AtonDarkBorder,
    outlineVariant = AtonDarkBorderSubtle,
    error = AtonError,
    onError = Color.White,
    errorContainer = AtonErrorContainer,
    onErrorContainer = Color(0xFFFECACA)
)

private val LightColorScheme = lightColorScheme(
    primary = AtonPrimaryBluePressed,
    onPrimary = Color.White,
    primaryContainer = AtonLightPrimaryContainer,
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = AtonLightSurfaceHigh,
    onSecondaryContainer = AtonLightTextPrimary,
    tertiary = Color(0xFF7E22CE),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF3E8FF),
    onTertiaryContainer = Color(0xFF581C87),
    background = AtonLightBackground,
    onBackground = AtonLightTextPrimary,
    surface = AtonLightSurface,
    onSurface = AtonLightTextPrimary,
    surfaceVariant = AtonLightSurfaceElevated,
    onSurfaceVariant = AtonLightTextSecondary,
    surfaceContainerLowest = AtonLightSurface,
    surfaceContainerLow = AtonLightBackground,
    surfaceContainer = AtonLightSurfaceElevated,
    surfaceContainerHigh = AtonLightSurfaceHigh,
    outline = AtonLightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = AtonError,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B)
)

val AtonShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

object AtonSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
}

@Immutable
data class AtonSemanticColors(
    val isDark: Boolean,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val planAccent: Color,
    val planContainer: Color,
    val infoAccent: Color,
    val infoContainer: Color,
    val bannerTealContainer: Color,
    val bannerTealContent: Color,
    val codeSurface: Color,
    val subtleBorder: Color,
    val mutedText: Color
)

val LocalAtonColors = staticCompositionLocalOf {
    AtonSemanticColors(
        isDark = true,
        success = AtonSuccess,
        successContainer = AtonSuccessContainer,
        warning = AtonWarning,
        warningContainer = AtonWarningContainer,
        planAccent = AtonPlanPurple,
        planContainer = AtonPlanPurpleContainer,
        infoAccent = AtonAccentCyan,
        infoContainer = Color(0xFF0E2F44),
        bannerTealContainer = AtonTealBannerDark,
        bannerTealContent = AtonTealBannerDarkContent,
        codeSurface = Color(0xFF0D1117),
        subtleBorder = AtonDarkBorder,
        mutedText = AtonDarkTextMuted
    )
}

@Composable
fun AtonCodeTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val semanticColors = if (isDark) {
        AtonSemanticColors(
            isDark = true,
            success = AtonSuccess,
            successContainer = AtonSuccessContainer,
            warning = AtonWarning,
            warningContainer = AtonWarningContainer,
            planAccent = AtonPlanPurple,
            planContainer = AtonPlanPurpleContainer,
            infoAccent = AtonAccentCyan,
            infoContainer = Color(0xFF0E2F44),
            bannerTealContainer = AtonTealBannerDark,
            bannerTealContent = AtonTealBannerDarkContent,
            codeSurface = Color(0xFF0D1117),
            subtleBorder = AtonDarkBorder,
            mutedText = AtonDarkTextMuted
        )
    } else {
        AtonSemanticColors(
            isDark = false,
            success = Color(0xFF15803D),
            successContainer = Color(0xFFDCFCE7),
            warning = Color(0xFFB45309),
            warningContainer = Color(0xFFFEF3C7),
            planAccent = Color(0xFF7E22CE),
            planContainer = Color(0xFFF3E8FF),
            infoAccent = Color(0xFF0369A1),
            infoContainer = Color(0xFFE0F2FE),
            bannerTealContainer = AtonTealBannerLight,
            bannerTealContent = AtonTealBannerLightContent,
            codeSurface = Color(0xFFF1F5F9),
            subtleBorder = AtonLightBorder,
            mutedText = AtonLightTextSecondary
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                @Suppress("DEPRECATION")
                window.statusBarColor = Color.Transparent.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = Color.Transparent.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    CompositionLocalProvider(
        LocalAtonColors provides semanticColors,
        LocalIdeColors provides IdeColors.forDarkMode(isDark)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AtonTypography,
            shapes = AtonShapes,
            content = content
        )
    }
}
