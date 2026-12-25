package com.atoncode.app.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Turns an [AtonThemeSeed] into the full [AtonTokens] tree.
 *
 * Rules (UI_UPDATE_PROMPT.md section B, 2026-12-25):
 *  - Text and status colours are pushed through [Contrast.ensureContrast]
 *    against the surface they sit on, so a badly chosen custom seed still
 *    renders readable text instead of an invisible one.
 *  - Guide fills are fixed: filled primary #4F46E5 with white in both themes,
 *    destructive #DC2626 with white, success #10B981 / warning #F59E0B /
 *    GitHub blue #0EA5E9 with #0F172A text (never white).
 *  - Dark theme accent TEXT/links/small icons are #818CF8; light #4F46E5.
 *  - Editor/terminal area is #0E131F in BOTH themes, with the guide syntax
 *    palette: keyword #F43F5E, function #38BDF8, string #34D399,
 *    number/type #F59E0B, annotation/tag #F472B6, comment readable grey.
 *  - GitHub: push/PR open #10B981, conflict #EF4444, branch #0EA5E9,
 *    merged #8B5CF6. Agent states: thinking/idle #6366F1, generating #10B981,
 *    error/review #EF4444.
 */
object ThemeDerive {

    private val EditorSurface = Color(0xFF0E131F)
    private val GuideOnLightFill = Color(0xFF0F172A)
    private val FillPrimaryDefault = Color(0xFF4F46E5)
    private val FillDestructive = Color(0xFFDC2626)
    private val FillSuccess = Color(0xFF10B981)
    private val FillWarning = Color(0xFFF59E0B)
    private val FillBlue = Color(0xFF0EA5E9)
    private val MergedPurple = Color(0xFF8B5CF6)
    private val ConflictRed = Color(0xFFEF4444)
    private val AgentThinking = Color(0xFF6366F1)
    private val DarkAccentText = Color(0xFF818CF8)
    private val LightAccentText = Color(0xFF4F46E5)

    private val SyntaxKeyword = Color(0xFFF43F5E)
    private val SyntaxFunction = Color(0xFF38BDF8)
    private val SyntaxString = Color(0xFF34D399)
    private val SyntaxNumber = Color(0xFFF59E0B)
    private val SyntaxExtra = Color(0xFFF472B6)
    private val SyntaxComment = Color(0xFF94A3B8)

    fun tokens(seed: AtonThemeSeed, id: String = BuiltInThemes.idOf(seed)): AtonTokens {
        val bg = seed.backgroundColor
        val surface = seed.surfaceColor
        val card = seed.cardColor
        val variant = seed.surfaceVariantColor
        val codeBg = seed.codeBackgroundColor

        val textPrimary = Contrast.ensureContrast(seed.textColor, bg)
        val textSecondary = Contrast.ensureContrast(seed.textSecondaryColor, bg)
        // Muted is a quieter step of secondary toward the background that still
        // clears AA — the last passing step is kept, so it is visibly quieter
        // without ever dropping below the readability floor.
        val textMuted = quieter(textSecondary, bg)

        // Accent used as text/icons must clear AA_TEXT on the background.
        val accentPrimary = Contrast.ensureContrast(seed.accentTextColor ?: seed.primaryColor, bg)
        val secondary = Contrast.ensureContrast(seed.secondaryColor, bg, Contrast.AA_LARGE)
        val tertiary = Contrast.ensureContrast(seed.tertiaryColor, bg, Contrast.AA_LARGE)

        val success = Contrast.ensureContrast(seed.successColor, bg)
        val warning = Contrast.ensureContrast(seed.warningColor, bg)
        val danger = Contrast.ensureContrast(seed.dangerColor, bg)
        val info = Contrast.ensureContrast(seed.infoColor, bg)

        val successContainer = container(success, bg)
        val warningContainer = container(warning, bg)
        val dangerContainer = container(danger, bg)
        val infoContainer = container(info, bg)
        val planContainer = container(tertiary, bg)
        val primaryContainer = container(accentPrimary, bg)

        val elevated = seed.elevatedColor ?: high(card, seed.isDark)

        // Filled primary: guide value #4F46E5 for built-ins; custom themes use
        // their own primary unless they set fillPrimary explicitly.
        val fillPrimary = seed.fillPrimaryColor ?: accentPrimary

        return AtonTokens(
            id = id,
            isDark = seed.isDark,
            surface = AtonSurfaceColors(
                background = bg,
                surface = surface,
                card = card,
                surfaceVariant = variant,
                surfaceHigh = elevated,
                overlay = bg.copy(alpha = if (seed.isDark) 0.72f else 0.55f)
            ),
            text = AtonTextColors(
                primary = textPrimary,
                secondary = textSecondary,
                muted = textMuted,
                onAccent = Contrast.bestOn(accentPrimary),
                inverse = if (seed.isDark) Color(0xFF0B0C10) else Color(0xFFFFFFFF)
            ),
            line = AtonLineColors(
                border = variant,
                outline = Contrast.ensureContrast(seed.textSecondaryColor, bg, Contrast.AA_LARGE),
                subtle = variant.copy(alpha = 0.6f),
                divider = variant
            ),
            accent = AtonAccentColors(
                primary = accentPrimary,
                onPrimary = Contrast.bestOn(accentPrimary),
                primaryContainer = primaryContainer,
                onPrimaryContainer = Contrast.ensureContrast(accentPrimary, primaryContainer),
                secondary = secondary,
                onSecondary = Contrast.bestOn(secondary),
                tertiary = tertiary,
                onTertiary = Contrast.bestOn(tertiary),
                brand = seed.primaryColor,
                accentText = accentPrimary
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
            fill = AtonFillColors(
                primary = fillPrimary,
                onPrimary = Contrast.bestOn(fillPrimary),
                success = FillSuccess,
                onSuccess = GuideOnLightFill,
                warning = FillWarning,
                onWarning = GuideOnLightFill,
                info = FillBlue,
                onInfo = GuideOnLightFill,
                destructive = FillDestructive,
                onDestructive = Color(0xFFFFFFFF),
                accentText = accentPrimary
            ),
            github = AtonGitHubColors(
                pushOrOpen = FillSuccess,
                onPushOrOpen = GuideOnLightFill,
                conflict = ConflictRed,
                onConflict = GuideOnLightFill,
                branch = FillBlue,
                onBranch = GuideOnLightFill,
                merged = MergedPurple,
                onMerged = Contrast.bestOn(MergedPurple)
            ),
            agentState = AtonAgentStateColors(
                thinking = AgentThinking,
                generating = FillSuccess,
                errorReview = ConflictRed
            ),
            chat = AtonChatColors(
                userBubble = seed.userBubbleColor
                    ?: if (seed.isDark) mix(surface, accentPrimary, 0.22f) else mix(primaryContainer, surface, 0.45f),
                onUserBubble = textPrimary,
                assistantBubble = if (seed.isDark) surface else bg,
                onAssistantBubble = textPrimary,
                thinkingBackground = if (seed.isDark) card else mix(bg, surface, 0.5f),
                onThinking = Contrast.ensureContrast(textSecondary, if (seed.isDark) card else mix(bg, surface, 0.5f)),
                thinkingBorder = variant,
                inputBackground = if (seed.isDark) card else surface,
                inputBorder = if (seed.isDark) variant else mix(variant, textSecondary, 0.25f)
            ),
            code = AtonCodeColors(
                background = codeBg,
                onBackground = Contrast.ensureContrast(seed.textColor, codeBg),
                inlineBackground = mix(codeBg, Color.White, 0.08f),
                inlineText = Contrast.ensureContrast(seed.textColor, mix(codeBg, Color.White, 0.08f)),
                border = mix(codeBg, Color.White, 0.14f)
            ),
            editor = editor(seed, variant, codeBg, textPrimary, textSecondary),
            terminal = terminal(seed, codeBg),
            syntax = syntax(codeBg)
        )
    }

    private fun editor(
        seed: AtonThemeSeed,
        variant: Color,
        codeBg: Color,
        textPrimary: Color,
        textSecondary: Color
    ): AtonEditorColors {
        // Editor stays on the guide's dark surface (#0E131F) in both themes.
        val text = Contrast.ensureContrast(textPrimary, codeBg)
        val muted = Contrast.ensureContrast(textSecondary, codeBg)
        return AtonEditorColors(
            background = codeBg,
            panel = mix(codeBg, Color.White, 0.06f),
            text = text,
            muted = muted,
            selection = mix(seed.primaryColor, codeBg, 0.35f),
            currentLine = mix(codeBg, Color.White, 0.06f),
            gutter = muted.copy(alpha = 0.70f),
            gutterActive = muted,
            matchedBracket = mix(seed.primaryColor, codeBg, 0.45f),
            findHighlight = FillWarning.copy(alpha = 0.35f),
            findActiveHighlight = FillWarning.copy(alpha = 0.65f),
            diffAdded = FillSuccess.copy(alpha = 0.20f),
            diffRemoved = ConflictRed.copy(alpha = 0.20f),
            gitModified = FillBlue,
            gitAdded = FillSuccess,
            gitUnversioned = ConflictRed,
            popup = mix(codeBg, Color.White, 0.10f),
            keycap = mix(variant, codeBg, 0.75f)
        )
    }

    private fun terminal(seed: AtonThemeSeed, codeBg: Color): AtonTerminalColors {
        // Terminal and editor share the dark surface in both themes, so the
        // dark 16-slot ANSI palette is used for both.
        val ansi = listOf(
            "#3A3D44", "#F26D6D", "#4BD08B", "#E5C07B",
            "#6BA9FF", "#C792EA", "#56D4DD", "#D8DBE2",
            "#5A5E68", "#FF8C8C", "#6BE3A5", "#F0D08A",
            "#8CBEFF", "#D7AEEF", "#7FE6EC", "#FFFFFF"
        )
        return AtonTerminalColors(
            background = codeBg,
            foreground = Contrast.ensureContrast(seed.textColor, codeBg),
            cursor = Contrast.ensureContrast(seed.primaryColor, codeBg, Contrast.AA_LARGE),
            selection = mix(seed.primaryColor, codeBg, 0.30f),
            ansi = ansi.map { AtonThemeSeed.parse(it) }
        )
    }

    private fun syntax(codeBg: Color): AtonSyntaxColors {
        // Guide syntax palette, verified against the code background and pushed
        // to AA_TEXT so a custom lighter code surface stays readable.
        fun onBg(color: Color): Color = Contrast.ensureContrast(color, codeBg, Contrast.AA_TEXT)

        val keyword = onBg(SyntaxKeyword)
        val function = onBg(SyntaxFunction)
        val string = onBg(SyntaxString)
        val number = onBg(SyntaxNumber)
        val comment = onBg(SyntaxComment)
        val extra = onBg(SyntaxExtra)

        return AtonSyntaxColors(
            keyword = keyword,
            type = number,
            string = string,
            number = number,
            comment = comment,
            function = function,
            property = onBg(mix(SyntaxFunction, SyntaxExtra, 0.5f)),
            annotation = extra,
            punctuation = onBg(mix(SyntaxComment, EditorSurface, 0.10f)),
            tag = extra,
            attribute = number,
            defaultText = onBg(Contrast.ensureContrast(Color(0xFFE2E8F0), codeBg)),
            todo = extra
        )
    }

    /**
     * Steps [secondary] toward [bg] in progressively smaller amounts and
     * returns the first step that still clears AA_TEXT, so muted looks quieter
     * than secondary without ever dropping below the readability floor.
     */
    private fun quieter(secondary: Color, bg: Color): Color {
        // Keep a small safety margin above AA so 8-bit colour rounding can
        // never tip the muted tone back below the floor.
        val floor = Contrast.AA_TEXT + 0.01
        var amount = 0.18f
        while (amount >= 0.001f) {
            val candidate = mix(secondary, bg, amount)
            if (candidate != secondary && Contrast.passes(candidate, bg, floor)) return candidate
            amount /= 2f
        }
        // A secondary that only just clears AA (light #64748B on #F8FAFC is
        // 4.55:1) has no room for a proportional step once Compose stores the
        // colour at 8-bit precision: a bigger mix drops below AA and a smaller
        // mix rounds back to secondary. Nudge one channel at a time toward the
        // background and keep the quietest candidate that still clears AA.
        val bgLuminance = Contrast.relativeLuminance(bg)
        var best: Color? = null
        var bestDistance = kotlin.math.abs(Contrast.relativeLuminance(secondary) - bgLuminance)
        val channels = floatArrayOf(secondary.red, secondary.green, secondary.blue)
        val targets = floatArrayOf(bg.red, bg.green, bg.blue)
        for (channel in 0..2) {
            val direction = if (targets[channel] > channels[channel]) 1f else -1f
            for (step in 1..8) {
                val values = channels.copyOf()
                values[channel] = (channels[channel] + direction * step / 255f).coerceIn(0f, 1f)
                val candidate = Color(values[0], values[1], values[2], 1f)
                if (!Contrast.passes(candidate, bg, Contrast.AA_TEXT)) break
                val distance = kotlin.math.abs(Contrast.relativeLuminance(candidate) - bgLuminance)
                if (candidate != secondary && distance < bestDistance) {
                    bestDistance = distance
                    best = candidate
                }
            }
        }
        return best ?: secondary
    }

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
    private fun container(accent: Color, bg: Color): Color = mix(bg, accent, 0.16f)

    private fun high(card: Color, isDark: Boolean): Color =
        if (isDark) mix(card, Color.White, 0.06f) else mix(card, Color.Black, 0.04f)
}
