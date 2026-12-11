package com.atoncode.app.core.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class IdePalette(
    val isDark: Boolean,
    val editorBg: Color,
    val panelBg: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentTextLight: Color,
    val selection: Color,
    val currentLine: Color,
    val matchedBracketBg: Color,
    val error: Color,
    val warning: Color,
    val ok: Color,
    val gitModified: Color,
    val gitAdded: Color,
    val gitUnversioned: Color,
    val ignored: Color,
    val popupBg: Color,
    val keycapBg: Color,
    val atonBannerBg: Color,
    val atonBannerFg: Color,
    val folderIcon: Color,
    val runChipBg: Color,
    /** Badge colours for the symbol/completion popups, derived from the theme. */
    val symbolBadge: Color,
    val tagBadge: Color,
    val attributeBadge: Color
)

object IdeColors {
    val Dark = IdePalette(
        isDark = true,
        editorBg = Color(0xFF1E1F22),
        panelBg = Color(0xFF2B2D30),
        border = Color(0xFF393B40),
        text = Color(0xFFDFE1E5),
        muted = Color(0xFF868A91),
        accent = Color(0xFF3574F0),
        accentTextLight = Color(0xFF7FA6F5),
        selection = Color(0xFF2E436E),
        currentLine = Color(0xFF26282E),
        matchedBracketBg = Color(0xFF43454A),
        error = Color(0xFFF75464),
        warning = Color(0xFFF2C55C),
        ok = Color(0xFF5FAD65),
        gitModified = Color(0xFF7FA6F5),
        gitAdded = Color(0xFF73BD79),
        gitUnversioned = Color(0xFFD5756C),
        ignored = Color(0xFF7A7E85),
        popupBg = Color(0xFF2B2D30),
        keycapBg = Color(0xFF393B40),
        atonBannerBg = Color(0xFF332914),
        atonBannerFg = Color(0xFFF2C55C),
        folderIcon = Color(0xFF56A8F5),
        runChipBg = Color(0xFF34373B),
        symbolBadge = Color(0xFFC77DBB),
        tagBadge = Color(0xFFD5B778),
        attributeBadge = Color(0xFFB3AE60)
    )

    val Light = IdePalette(
        isDark = false,
        editorBg = Color(0xFFFFFFFF),
        panelBg = Color(0xFFF7F8FA),
        border = Color(0xFFEBECF0),
        text = Color(0xFF000000),
        muted = Color(0xFF6C707E),
        accent = Color(0xFF3574F0),
        accentTextLight = Color(0xFF2563EB),
        selection = Color(0xFFD5E5FF),
        currentLine = Color(0xFFF5F8FE),
        matchedBracketBg = Color(0xFFDBEAFE),
        error = Color(0xFFDB3B4B),
        warning = Color(0xFFC27803),
        ok = Color(0xFF2E8540),
        gitModified = Color(0xFF2563EB),
        gitAdded = Color(0xFF1F883D),
        gitUnversioned = Color(0xFFC93C37),
        ignored = Color(0xFF8C929D),
        popupBg = Color(0xFFFFFFFF),
        keycapBg = Color(0xFFEBECF0),
        atonBannerBg = Color(0xFFFEF3C7),
        atonBannerFg = Color(0xFF92400E),
        folderIcon = Color(0xFF3574F0),
        runChipBg = Color(0xFFEBECF0),
        symbolBadge = Color(0xFF8E3BA6),
        tagBadge = Color(0xFF8A5A00),
        attributeBadge = Color(0xFF6B6F76)
    )

    val Darcula = IdePalette(
        isDark = true,
        editorBg = Color(0xFF2B2B2B),
        panelBg = Color(0xFF3C3F41),
        border = Color(0xFF515151),
        text = Color(0xFFA9B7C6),
        muted = Color(0xFF808080),
        accent = Color(0xFF3574F0),
        accentTextLight = Color(0xFF7FA6F5),
        selection = Color(0xFF214283),
        currentLine = Color(0xFF323232),
        matchedBracketBg = Color(0xFF3B514D),
        error = Color(0xFFBC3F3C),
        warning = Color(0xFFBE9117),
        ok = Color(0xFF629755),
        gitModified = Color(0xFF6897BB),
        gitAdded = Color(0xFF629755),
        gitUnversioned = Color(0xFFD1675A),
        ignored = Color(0xFF787878),
        popupBg = Color(0xFF3C3F41),
        keycapBg = Color(0xFF4B4E50),
        atonBannerBg = Color(0xFF3A301A),
        atonBannerFg = Color(0xFFFFC66D),
        folderIcon = Color(0xFF6897BB),
        runChipBg = Color(0xFF46494B),
        symbolBadge = Color(0xFFC77DBB),
        tagBadge = Color(0xFFD5B778),
        attributeBadge = Color(0xFFB3AE60)
    )

    fun forDarkMode(isDark: Boolean): IdePalette = if (isDark) Dark else Light

    /**
     * Projects a token tree into the legacy [IdePalette] shape so every IDE
     * surface follows the active theme instead of a hard-coded scheme.
     */
    fun fromTokens(tokens: AtonTokens): IdePalette = IdePalette(
        isDark = tokens.isDark,
        editorBg = tokens.editor.background,
        panelBg = tokens.editor.panel,
        border = tokens.line.border,
        text = tokens.editor.text,
        muted = tokens.editor.muted,
        accent = tokens.accent.primary,
        accentTextLight = Contrast.ensureContrast(
            ThemeDerive.mix(tokens.accent.primary, tokens.text.primary, 0.35f),
            tokens.editor.panel,
            Contrast.AA_LARGE
        ),
        selection = tokens.editor.selection,
        currentLine = tokens.editor.currentLine,
        matchedBracketBg = tokens.editor.matchedBracket,
        error = tokens.status.danger,
        warning = tokens.status.warning,
        ok = tokens.status.success,
        gitModified = tokens.editor.gitModified,
        gitAdded = tokens.editor.gitAdded,
        gitUnversioned = tokens.editor.gitUnversioned,
        ignored = tokens.text.muted,
        popupBg = tokens.editor.popup,
        keycapBg = tokens.editor.keycap,
        atonBannerBg = tokens.status.warningContainer,
        atonBannerFg = tokens.status.onWarningContainer,
        folderIcon = tokens.accent.secondary,
        runChipBg = tokens.surface.surfaceVariant,
        symbolBadge = tokens.syntax.property,
        tagBadge = tokens.syntax.tag,
        attributeBadge = tokens.syntax.attribute
    )

    fun forScheme(
        scheme: com.atoncode.app.domain.model.EditorColorScheme,
        systemIsDark: Boolean
    ): IdePalette = when (scheme) {
        com.atoncode.app.domain.model.EditorColorScheme.AUTO -> forDarkMode(systemIsDark)
        com.atoncode.app.domain.model.EditorColorScheme.ATON_DARK -> Dark
        com.atoncode.app.domain.model.EditorColorScheme.DARCULA -> Darcula
        com.atoncode.app.domain.model.EditorColorScheme.INTELLI_LIGHT -> Light
    }

    @Composable
    @ReadOnlyComposable
    fun current(): IdePalette = LocalIdeColors.current ?: forDarkMode(LocalAtonColors.current.isDark)
}

val LocalIdeColors = androidx.compose.runtime.compositionLocalOf<IdePalette?> { null }

object IdeDimensions {
    val ToolbarHeight = 48.dp
    val EditorTabRowHeight = 36.dp
    val BreadcrumbHeight = 24.dp
    val ToolWindowBarHeight = 46.dp
    val StatusBarHeight = 24.dp
    val TreeRowHeight = 30.dp
    val GutterLineNumbersWidth = 34.dp
    val GutterFoldColumnWidth = 15.dp
    val GutterGitBarWidth = 3.dp
    val ErrorStripeWidth = 8.dp
    val BottomPanelMinHeight = 120.dp
    const val BottomPanelMaxHeightFraction = 0.80f
    val PopupMenuCorner = 10.dp
    val SheetCorner = 20.dp
}

object IdeTypography {
    val code = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    )
    val tabs = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp
    )
    val tree = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.sp
    )
    val toolbarTitle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp
    )
    val statusBar = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.sp
    )
    val toolWindowLabel = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 9.5.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.sp
    )
    val breadcrumb = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp
    )
}
