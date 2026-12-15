package com.atoncode.app.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Turns a 14-value [AtonThemeSeed] into the full [AtonTokens] tree.
 *
 * Rules that keep derived themes coherent:
 *  - every text/status/syntax colour is pushed through [Contrast.ensureContrast]
 *    against the surface it will sit on, so a badly chosen seed still renders
 *    readable text instead of an invisible one;
 *  - "on" colours for filled buttons are chosen by contrast, not hard-coded;
 *  - container colours are a low-alpha wash of the accent over the surface,
 *    which automatically follows both light and dark themes.
 */
object ThemeDerive {

    fun tokens(seed: AtonThemeSeed, id: String = BuiltInThemes.idOf(seed)): AtonTokens {
        val bg = seed.backgroundColor
        val surface = seed.surfaceColor
        val card = seed.cardColor
        val variant = seed.surfaceVariantColor
        val codeBg = seed.codeBackgroundColor

        val textPrimary = Contrast.ensureContrast(seed.textColor, bg)
        val textSecondary = Contrast.ensureContrast(seed.textSecondaryColor, bg)
        // Muted is intentionally weaker than secondary but still legible: it is
        // pulled 18% of the way toward the background (so it really does look
        // quieter than secondary in BOTH themes) and then pushed back up to the
        // AA floor, which keeps it readable even for a badly chosen custom seed.
        val textMuted = Contrast.ensureContrast(
            mix(textSecondary, bg, 0.18f),
            bg,
            Contrast.AA_TEXT
        )

        val primary = Contrast.ensureContrast(seed.primaryColor, bg, Contrast.AA_LARGE)
        val secondary = Contrast.ensureContrast(seed.secondaryColor, bg, Contrast.AA_LARGE)
        val tertiary = Contrast.ensureContrast(seed.tertiaryColor, bg, Contrast.AA_LARGE)

        val success = Contrast.ensureContrast(seed.successColor, bg, Contrast.AA_TEXT)
        val warning = Contrast.ensureContrast(seed.warningColor, bg, Contrast.AA_TEXT)
        val danger = Contrast.ensureContrast(seed.dangerColor, bg, Contrast.AA_TEXT)
        val info = Contrast.ensureContrast(seed.infoColor, bg, Contrast.AA_TEXT)

        val successContainer = container(success, bg)
        val warningContainer = container(warning, bg)
        val dangerContainer = container(danger, bg)
        val infoContainer = container(info, bg)
        val planContainer = container(tertiary, bg)
        val primaryContainer = container(primary, bg)

        return AtonTokens(
            id = id,
            isDark = seed.isDark,
            surface = AtonSurfaceColors(
                background = bg,
                surface = surface,
                card = card,
                surfaceVariant = variant,
                surfaceHigh = high(card, seed.isDark),
                overlay = bg.copy(alpha = if (seed.isDark) 0.72f else 0.55f)
            ),
            text = AtonTextColors(
                primary = textPrimary,
                secondary = textSecondary,
                muted = textMuted,
                onAccent = Contrast.bestOn(primary),
                inverse = if (seed.isDark) Color(0xFF0B0C10) else Color(0xFFFFFFFF)
            ),
            line = AtonLineColors(
                border = Contrast.ensureContrast(seed.surfaceVariantColor, bg, 1.4),
                outline = Contrast.ensureContrast(seed.textSecondaryColor, bg, Contrast.AA_LARGE),
                subtle = variant.copy(alpha = 0.6f),
                divider = variant
            ),
            accent = AtonAccentColors(
                primary = primary,
                onPrimary = Contrast.bestOn(primary),
                primaryContainer = primaryContainer,
                onPrimaryContainer = Contrast.ensureContrast(primary, primaryContainer),
                secondary = secondary,
                onSecondary = Contrast.bestOn(secondary),
                tertiary = tertiary,
                onTertiary = Contrast.bestOn(tertiary)
            ),
            status = AtonStatusColors(
                success = success,
                successContainer = successContainer,
                onSuccessContainer = Contrast.ensureContrast(success, successContainer),
                warning = warning,
                warningContainer = warningContainer,
                onWarningContainer = Contrast.ensureContrast(warning, warningContainer),
                danger = danger,
                dangerContainer = dangerContainer,
                onDangerContainer = Contrast.ensureContrast(danger, dangerContainer),
                info = info,
                infoContainer = infoContainer,
                onInfoContainer = Contrast.ensureContrast(info, infoContainer),
                plan = tertiary,
                planContainer = planContainer,
                onPlanContainer = Contrast.ensureContrast(tertiary, planContainer)
            ),
            chat = AtonChatColors(
                userBubble = if (seed.isDark) mix(surface, primary, 0.22f) else mix(primaryContainer, surface, 0.45f),
                onUserBubble = textPrimary,
                assistantBubble = if (seed.isDark) surface else bg,
                onAssistantBubble = textPrimary,
                thinkingBackground = if (seed.isDark) card else mix(bg, texture(seed), 0.5f),
                onThinking = Contrast.ensureContrast(textSecondary, card),
                thinkingBorder = variant,
                inputBackground = if (seed.isDark) card else surface,
                inputBorder = if (seed.isDark) variant else mix(variant, textSecondary, 0.25f)
            ),
            code = AtonCodeColors(
                background = codeBg,
                onBackground = Contrast.ensureContrast(seed.textColor, codeBg),
                inlineBackground = mix(codeBg, variant, if (seed.isDark) 0.5f else 0.35f),
                inlineText = Contrast.ensureContrast(seed.textColor, mix(codeBg, variant, 0.4f)),
                border = Contrast.ensureContrast(variant, codeBg, 1.3)
            ),
            editor = editor(seed, bg, surface, variant, codeBg, textPrimary, textSecondary),
            terminal = terminal(seed, bg, foreground = Contrast.ensureContrast(seed.textColor, bg)),
            syntax = syntax(seed, codeBg)
        )
    }

    private fun editor(
        seed: AtonThemeSeed,
        bg: Color,
        surface: Color,
        variant: Color,
        codeBg: Color,
        textPrimary: Color,
        textSecondary: Color
    ): AtonEditorColors {
        val panel = if (seed.isDark) mix(surface, codeBg, 0.35f) else mix(bg, variant, 0.5f)
        val selection = mix(seed.primaryColor, panel, if (seed.isDark) 0.38f else 0.22f)
        return AtonEditorColors(
            background = codeBg,
            panel = panel,
            text = textPrimary,
            muted = textSecondary,
            selection = selection,
            currentLine = mix(surface, codeBg, 0.5f).copy(alpha = 0.65f),
            gutter = textSecondary.copy(alpha = 0.55f),
            gutterActive = textSecondary,
            matchedBracket = mix(seed.primaryColor, panel, 0.30f),
            findHighlight = seed.warningColor.copy(alpha = 0.35f),
            findActiveHighlight = seed.warningColor.copy(alpha = 0.65f),
            diffAdded = seed.successColor.copy(alpha = if (seed.isDark) 0.20f else 0.16f),
            diffRemoved = seed.dangerColor.copy(alpha = if (seed.isDark) 0.20f else 0.16f),
            gitModified = seed.infoColor,
            gitAdded = seed.successColor,
            gitUnversioned = seed.dangerColor,
            popup = surface,
            keycap = variant
        )
    }

    private fun terminal(seed: AtonThemeSeed, bg: Color, foreground: Color): AtonTerminalColors {
        val ansi = if (seed.isDark) {
            listOf(
                "#3A3D44", // black
                "#F26D6D", // red
                "#4BD08B", // green
                "#E5C07B", // yellow
                "#6BA9FF", // blue
                "#C792EA", // magenta
                "#56D4DD", // cyan
                "#D8DBE2", // white
                "#5A5E68", "#FF8C8C", "#6BE3A5", "#F0D08A",
                "#8CBEFF", "#D7AEEF", "#7FE6EC", "#FFFFFF"
            )
        } else {
            listOf(
                "#2B2D33", "#C0392B", "#1A7F45", "#8A5A00",
                "#2B5CB8", "#8E3BA6", "#0B6FA8", "#5A5E66",
                "#6B6F76", "#D9534F", "#22A05A", "#A87200",
                "#3E6FD0", "#A855C4", "#12809A", "#1F2126"
            )
        }
        return AtonTerminalColors(
            background = if (seed.isDark) mix(bg, Color.Black, 0.45f) else mix(bg, Color.White, 0.55f),
            foreground = foreground,
            cursor = seed.primaryColor,
            selection = mix(seed.primaryColor, bg, 0.30f),
            ansi = ansi.map { AtonThemeSeed.parse(it) }
        )
    }

    private fun syntax(seed: AtonThemeSeed, codeBg: Color): AtonSyntaxColors {
        // Syntax colours follow the theme's own accents (so switching theme moves
        // them) and are then pushed through the contrast helper against the code
        // background. `ensureContrast` only guarantees the floor it is given, so
        // the floor must be AA_TEXT — asserting AA_TEXT after asking for
        // AA_LARGE would not be guaranteed.
        fun onBg(color: Color): Color = Contrast.ensureContrast(color, codeBg, Contrast.AA_TEXT)

        val keyword = onBg(seed.primaryColor)
        val type = onBg(seed.tertiaryColor)
        val string = onBg(seed.successColor)
        val number = onBg(seed.warningColor)
        val comment = onBg(seed.textSecondaryColor)
        val function = onBg(seed.infoColor)
        val property = onBg(mix(seed.primaryColor, seed.tertiaryColor, 0.5f))
        val annotation = onBg(mix(seed.tertiaryColor, seed.dangerColor, 0.5f))
        val punctuation = onBg(mix(seed.textSecondaryColor, codeBg, 0.15f))
        val tag = onBg(seed.dangerColor)
        val attribute = onBg(seed.warningColor)

        return AtonSyntaxColors(
            keyword = keyword,
            type = type,
            string = string,
            number = number,
            comment = comment,
            function = function,
            property = property,
            annotation = annotation,
            punctuation = punctuation,
            tag = tag,
            attribute = attribute,
            defaultText = Contrast.ensureContrast(seed.textColor, codeBg, Contrast.AA_TEXT),
            todo = function
        )
    }

    // ---- helpers -----------------------------------------------------------

    /** Mixes [a] toward [b]; [amount] 0 = a, 1 = b. */
    fun mix(a: Color, b: Color, amount: Float): Color {
        val t = amount.coerceIn(0f, 1f)
        return Color(
            red = a.red + (b.red - a.red) * t,
            green = a.green + (b.green - a.green) * t,
            blue = a.blue + (b.blue - a.blue) * t,
            alpha = 1f
        )
    }

    /** Low-alpha wash used for status/plan containers. */
    private fun container(accent: Color, bg: Color): Color =
        mix(bg, accent, 0.16f)

    private fun high(card: Color, isDark: Boolean): Color =
        if (isDark) mix(card, Color.White, 0.06f) else mix(card, Color.Black, 0.04f)

    private fun texture(seed: AtonThemeSeed): Color = seed.surfaceColor
}
