package com.atoncode.app.core.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.atoncode.app.domain.model.ThemeMode

/**
 * The active token tree. Every screen should read colours from here (or from
 * `MaterialTheme.colorScheme`, which is built from the same tree).
 *
 * The older [LocalAtonColors] / [AtonSemanticColors] pair is kept working as a
 * compatibility view of the status colours so existing call sites do not have
 * to change in one go.
 */
val LocalAtonTokens = staticCompositionLocalOf { ThemeDerive.tokens(BuiltInThemes.Dark) }

object AtonDimens {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    val radiusSm = 8.dp
    val radiusMd = 12.dp
    val radiusLg = 16.dp
    val radiusPill = 999.dp
}

/**
 * Legacy spacing scale. Prefer [AtonDimens]; this is kept so nothing breaks
 * while screens migrate.
 */
@Deprecated("Use AtonDimens", ReplaceWith("AtonDimens"))
object AtonSpacing {
    val xs = AtonDimens.xs
    val sm = AtonDimens.sm
    val md = AtonDimens.md
    val lg = AtonDimens.lg
    val xl = AtonDimens.xl
}

val AtonShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * Compatibility group for the pre-token semantic colours. Values are projected
 * straight from the active [AtonTokens], so anything still reading
 * `LocalAtonColors.current` follows the theme correctly.
 */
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
    semanticFrom(ThemeDerive.tokens(BuiltInThemes.Dark))
}

private fun semanticFrom(tokens: AtonTokens): AtonSemanticColors = AtonSemanticColors(
    isDark = tokens.isDark,
    success = tokens.status.success,
    successContainer = tokens.status.successContainer,
    warning = tokens.status.warning,
    warningContainer = tokens.status.warningContainer,
    planAccent = tokens.status.plan,
    planContainer = tokens.status.planContainer,
    infoAccent = tokens.status.info,
    infoContainer = tokens.status.infoContainer,
    bannerTealContainer = tokens.status.infoContainer,
    bannerTealContent = tokens.status.onInfoContainer,
    codeSurface = tokens.code.background,
    subtleBorder = tokens.line.border,
    mutedText = tokens.text.muted
)

/** Builds a Material 3 [ColorScheme] from a token tree. */
fun materialColorScheme(tokens: AtonTokens): ColorScheme {
    val base = if (tokens.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = tokens.accent.primary,
        onPrimary = tokens.accent.onPrimary,
        primaryContainer = tokens.accent.primaryContainer,
        onPrimaryContainer = tokens.accent.onPrimaryContainer,
        secondary = tokens.accent.secondary,
        onSecondary = tokens.accent.onSecondary,
        secondaryContainer = tokens.surface.surfaceVariant,
        onSecondaryContainer = tokens.text.primary,
        tertiary = tokens.accent.tertiary,
        onTertiary = tokens.accent.onTertiary,
        tertiaryContainer = tokens.status.planContainer,
        onTertiaryContainer = tokens.status.onPlanContainer,
        background = tokens.surface.background,
        onBackground = tokens.text.primary,
        surface = tokens.surface.surface,
        onSurface = tokens.text.primary,
        surfaceVariant = tokens.surface.surfaceVariant,
        onSurfaceVariant = tokens.text.secondary,
        surfaceContainerLowest = tokens.surface.background,
        surfaceContainerLow = tokens.surface.surface,
        surfaceContainer = tokens.surface.card,
        surfaceContainerHigh = tokens.surface.surfaceHigh,
        outline = tokens.line.outline,
        outlineVariant = tokens.line.border,
        error = tokens.status.danger,
        onError = Contrast.bestOn(tokens.status.danger),
        errorContainer = tokens.status.dangerContainer,
        onErrorContainer = tokens.status.onDangerContainer,
        surfaceTint = tokens.accent.primary,
        scrim = tokens.surface.overlay
    )
}

private fun legacyTokens(themeMode: ThemeMode, systemDark: Boolean): AtonTokens {
    val seed = when (themeMode) {
        ThemeMode.DARK -> BuiltInThemes.Dark
        ThemeMode.LIGHT -> BuiltInThemes.Light
        ThemeMode.SYSTEM -> if (systemDark) BuiltInThemes.Dark else BuiltInThemes.Light
    }
    return ThemeDerive.tokens(seed)
}

/**
 * Whether the device can supply Material You wallpaper colours.
 * Dynamic colour arrived in Android 12 (API 31); below that the call would
 * silently fall back to the seeded palette, so the setting is not even offered.
 */
fun supportsMaterialYou(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun AtonCodeTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    tokens: AtonTokens? = null,
    /**
     * Material You (v2 STEP 4, part 1b). Off by default: the app keeps its own
     * gold-amber identity (part 4-ACCENT) unless the user opts in under
     * Settings > Appearance. Ignored on Android 11 and older.
     */
    materialYou: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    // Resolve the seed OUTSIDE any conditional so the number of remember() slots
    // is identical on every recomposition (a remember() inside a `when` branch
    // corrupts the slot table when the branch changes).
    val resolved = remember(tokens, themeMode, systemDark) {
        when {
            // SYSTEM follows the platform: use a built-in theme that matches the
            // current dark/light setting, even if a custom theme is active.
            themeMode == ThemeMode.SYSTEM && (tokens == null || tokens.isDark != systemDark) ->
                legacyTokens(themeMode, systemDark)
            tokens != null -> tokens
            else -> legacyTokens(themeMode, systemDark)
        }
    }
    // Material You replaces ONLY the Material colour scheme; the app token tree
    // (LocalAtonTokens) still comes from the selected seed, so screens that read
    // tokens keep working and the IDE/code surfaces keep their own palette.
    val context = LocalContext.current
    val dynamicScheme = materialYou && supportsMaterialYou()
    val colorScheme = remember(resolved, dynamicScheme, systemDark) {
        if (dynamicScheme) {
            if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            materialColorScheme(resolved)
        }
    }
    val semanticColors = remember(resolved) { semanticFrom(resolved) }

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
                controller.isAppearanceLightStatusBars = !resolved.isDark
                controller.isAppearanceLightNavigationBars = !resolved.isDark
            }
        }
    }

    CompositionLocalProvider(
        LocalAtonTokens provides resolved,
        LocalAtonColors provides semanticColors,
        LocalIdeColors provides IdeColors.fromTokens(resolved)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AtonTypography,
            shapes = AtonShapes,
            content = content
        )
    }
}