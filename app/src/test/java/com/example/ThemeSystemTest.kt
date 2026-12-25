package com.example

import com.atoncode.app.core.ui.theme.AtonThemeSeed
import com.atoncode.app.core.ui.theme.BuiltInThemes
import com.atoncode.app.core.ui.theme.Contrast
import com.atoncode.app.core.ui.theme.ThemeDerive
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the theme pipeline: the WCAG helpers, the two built-in themes and the
 * seed → token derivation. Runs on the JVM (no Android), so the Android Studio
 * "test" task can execute it without a device.
 *
 * If a future theme edit drops a body-text pair below AA this test fails before
 * it can reach the UI.
 */
class ThemeSystemTest {

    @Test
    fun `contrast ratio of black and white is 21`() {
        val ratio = Contrast.ratio(
            androidx.compose.ui.graphics.Color.Black,
            androidx.compose.ui.graphics.Color.White
        )
        assertEquals(21.0, ratio, 0.05)
    }

    @Test
    fun `identical colours have ratio 1`() {
        val c = androidx.compose.ui.graphics.Color(0xFF3B82F6)
        assertEquals(1.0, Contrast.ratio(c, c), 0.001)
    }

    @Test
    fun `built-in dark theme keeps body text and accents readable`() {
        val tokens = ThemeDerive.tokens(BuiltInThemes.Dark)
        val bg = tokens.surface.background
        val card = tokens.surface.card

        assertTrue("text.primary on background", Contrast.passes(tokens.text.primary, bg))
        assertTrue("text.secondary on background", Contrast.passes(tokens.text.secondary, bg))
        assertTrue("text.muted on background", Contrast.passes(tokens.text.muted, bg))
        assertTrue("text.primary on card", Contrast.passes(tokens.text.primary, card))

        // Accent colours used as small text/icons only need the large-text floor.
        assertTrue("accent.primary", Contrast.passes(tokens.accent.primary, bg, Contrast.AA_LARGE))
        assertTrue("accent.secondary", Contrast.passes(tokens.accent.secondary, bg, Contrast.AA_LARGE))
        assertTrue("accent.tertiary", Contrast.passes(tokens.accent.tertiary, bg, Contrast.AA_LARGE))

        // A filled primary button must keep its label readable.
        assertTrue(
            "onPrimary on primary",
            Contrast.passes(tokens.accent.onPrimary, tokens.accent.primary, Contrast.AA_TEXT)
        )
    }

    @Test
    fun `built-in light theme keeps body text and accents readable`() {
        val tokens = ThemeDerive.tokens(BuiltInThemes.Light)
        val bg = tokens.surface.background
        val card = tokens.surface.card

        assertTrue("text.primary on background", Contrast.passes(tokens.text.primary, bg))
        assertTrue("text.secondary on background", Contrast.passes(tokens.text.secondary, bg))
        assertTrue("text.muted on background", Contrast.passes(tokens.text.muted, bg))
        assertTrue("text.primary on card", Contrast.passes(tokens.text.primary, card))

        assertTrue("accent.primary", Contrast.passes(tokens.accent.primary, bg, Contrast.AA_LARGE))
        assertTrue("accent.secondary", Contrast.passes(tokens.accent.secondary, bg, Contrast.AA_LARGE))
        assertTrue(
            "onPrimary on primary",
            Contrast.passes(tokens.accent.onPrimary, tokens.accent.primary, Contrast.AA_TEXT)
        )
    }

    @Test
    fun `every syntax colour is readable on the code background`() {
        for (seed in listOf(BuiltInThemes.Dark, BuiltInThemes.Light)) {
            val tokens = ThemeDerive.tokens(seed)
            val codeBg = tokens.code.background
            val s = tokens.syntax
            val named = listOf(
                "keyword" to s.keyword,
                "type" to s.type,
                "string" to s.string,
                "number" to s.number,
                "comment" to s.comment,
                "function" to s.function,
                "property" to s.property,
                "annotation" to s.annotation,
                "tag" to s.tag,
                "attribute" to s.attribute,
                "defaultText" to s.defaultText
            )
            for ((name, color) in named) {
                assertTrue(
                    "${seed.name}: syntax $name on code bg",
                    Contrast.passes(color, codeBg, Contrast.AA_TEXT)
                )
            }
        }
    }

    @Test
    fun `status colours stay readable on the background`() {
        for (seed in listOf(BuiltInThemes.Dark, BuiltInThemes.Light)) {
            val tokens = ThemeDerive.tokens(seed)
            val bg = tokens.surface.background
            val status = tokens.status
            assertTrue("${seed.name} success", Contrast.passes(status.success, bg))
            assertTrue("${seed.name} warning", Contrast.passes(status.warning, bg))
            assertTrue("${seed.name} danger", Contrast.passes(status.danger, bg))
            assertTrue("${seed.name} info", Contrast.passes(status.info, bg))
        }
    }

    @Test
    fun `a low-contrast custom seed is auto-corrected`() {
        // Deliberately terrible: near-black text on a near-black background.
        val seed = BuiltInThemes.Dark.copy(
            name = "Broken",
            text = "#141414",
            textSecondary = "#1A1A1A"
        )
        val tokens = ThemeDerive.tokens(seed)
        assertTrue(
            "corrected text.primary",
            Contrast.passes(tokens.text.primary, tokens.surface.background)
        )
    }

    @Test
    fun `seed hex round-trips`() {
        val seed = BuiltInThemes.Dark
        assertEquals("#6366F1", AtonThemeSeed.toHex(seed.primaryColor))
        assertEquals("#818CF8", AtonThemeSeed.toHex(ThemeDerive.tokens(seed).accent.accentText))
    }

    /**
     * STEP 4 renamed the built-in themes from the old sparkle-names to the plain
     * "Aton Light" / "Aton Dark" pair. Guard that the names *and* the stored ids
     * are what the gallery and `ThemeManager` fallbacks expect.
     */
    @Test
    fun `built-in theme names and ids are the Aton pair`() {
        assertEquals("Aton Dark", BuiltInThemes.Dark.name)
        assertEquals("Aton Light", BuiltInThemes.Light.name)
        assertEquals("aton_dark", BuiltInThemes.idOf(BuiltInThemes.Dark))
        assertEquals("aton_light", BuiltInThemes.idOf(BuiltInThemes.Light))
        assertEquals(BuiltInThemes.ATON_DARK_ID, BuiltInThemes.idOf(BuiltInThemes.Dark))
        assertEquals(BuiltInThemes.ATON_LIGHT_ID, BuiltInThemes.idOf(BuiltInThemes.Light))
        assertEquals(BuiltInThemes.Dark, BuiltInThemes.byId("aton_dark"))
        assertEquals(BuiltInThemes.Light, BuiltInThemes.byId("aton_light"))
        assertEquals(BuiltInThemes.Dark, BuiltInThemes.default)
    }

    /**
     * 2026-12-25 colour guide (UI_UPDATE_PROMPT.md section B), replacing the
     * old gold-amber palette. Pin the exact light/dark values so a tidy-up
     * cannot quietly bring back the gold accent or an old surface.
     */
    @Test
    fun `theme palette follows the 2026-12-25 guide`() {
        assertEquals("#4F46E5", AtonThemeSeed.toHex(BuiltInThemes.Light.primaryColor))
        assertEquals("#6366F1", AtonThemeSeed.toHex(BuiltInThemes.Dark.primaryColor))
        assertEquals("#4F46E5", AtonThemeSeed.toHex(BuiltInThemes.Dark.fillPrimaryColor!!))
        assertEquals("#818CF8", AtonThemeSeed.toHex(BuiltInThemes.Dark.accentTextColor!!))
        // The guide's dark accent fill is #6366F1; seed holds it separately from
        // the #818CF8 text accent so dark accent FILLS can use #6366F1.
        assertEquals("#0B0F19", AtonThemeSeed.toHex(BuiltInThemes.Dark.backgroundColor))
        assertEquals("#111827", AtonThemeSeed.toHex(BuiltInThemes.Dark.surfaceColor))
        assertEquals("#1F2937", AtonThemeSeed.toHex(BuiltInThemes.Dark.elevatedColor!!))
        assertEquals("#334155", AtonThemeSeed.toHex(BuiltInThemes.Dark.surfaceVariantColor))
        assertEquals("#F8FAFC", AtonThemeSeed.toHex(BuiltInThemes.Dark.textColor))
        assertEquals("#94A3B8", AtonThemeSeed.toHex(BuiltInThemes.Dark.textSecondaryColor))
        assertEquals("#1E1B4B", AtonThemeSeed.toHex(BuiltInThemes.Dark.userBubbleColor!!))
        assertEquals("#0E131F", AtonThemeSeed.toHex(BuiltInThemes.Dark.codeBackgroundColor))

        assertEquals("#F8FAFC", AtonThemeSeed.toHex(BuiltInThemes.Light.backgroundColor))
        assertEquals("#FFFFFF", AtonThemeSeed.toHex(BuiltInThemes.Light.cardColor))
        assertEquals("#E2E8F0", AtonThemeSeed.toHex(BuiltInThemes.Light.surfaceVariantColor))
        assertEquals("#0F172A", AtonThemeSeed.toHex(BuiltInThemes.Light.textColor))
        assertEquals("#64748B", AtonThemeSeed.toHex(BuiltInThemes.Light.textSecondaryColor))
        assertEquals("#0EA5E9", AtonThemeSeed.toHex(BuiltInThemes.Light.secondaryColor))
        assertEquals("#10B981", AtonThemeSeed.toHex(BuiltInThemes.Light.successColor))
        assertEquals("#F59E0B", AtonThemeSeed.toHex(BuiltInThemes.Light.warningColor))
        assertEquals("#EF4444", AtonThemeSeed.toHex(BuiltInThemes.Light.dangerColor))
        assertEquals("#EEF2FF", AtonThemeSeed.toHex(BuiltInThemes.Light.userBubbleColor!!))
        assertEquals("#0E131F", AtonThemeSeed.toHex(BuiltInThemes.Light.codeBackgroundColor))
    }

    /**
     * "Aton Gold" is removed (UI_UPDATE_PROMPT.md section B): only the two
     * built-ins remain, no gold palette survives, and a stored selection of a
     * removed theme id falls back to the default without crashing.
     */
    @Test
    fun `aton gold theme is removed and unknown stored ids fall back to default`() {
        assertEquals(2, BuiltInThemes.all.size)
        assertTrue(BuiltInThemes.all.none { it.name.contains("gold", ignoreCase = true) })
        assertTrue(BuiltInThemes.all.none { it.primary.contains("F4C97A", ignoreCase = true) })
        assertTrue(BuiltInThemes.all.none { it.primary.contains("945E00", ignoreCase = true) })

        // A stored active id that no longer exists (e.g. the removed gold theme).
        val stored = com.atoncode.app.core.ui.theme.ThemeManager.State(
            themes = BuiltInThemes.all,
            activeId = "aton_gold"
        )
        assertEquals(BuiltInThemes.default, stored.active)
        val legacy = com.atoncode.app.core.ui.theme.ThemeManager.State(
            themes = BuiltInThemes.all,
            activeId = "ATON_GOLD"
        )
        assertEquals(BuiltInThemes.default, legacy.active)
    }

    /**
     * The four optional guide fields (elevated, userBubble, fillPrimary,
     * accentText) were added on 2026-12-25 with null defaults, so a custom theme
     * saved by an older build (16 JSON fields) must still decode and derive.
     */
    @Test
    fun `custom theme json saved before the guide still decodes`() {
        val legacyJson = "[{\"name\":\"My Theme\",\"isDark\":true," +
            "\"background\":\"#101010\",\"surface\":\"#181818\",\"card\":\"#202020\"," +
            "\"surfaceVariant\":\"#303030\",\"text\":\"#F0F0F0\",\"textSecondary\":\"#A0A0A0\"," +
            "\"primary\":\"#3B82F6\",\"secondary\":\"#22D3EE\",\"tertiary\":\"#A78BFA\"," +
            "\"success\":\"#34D399\",\"warning\":\"#FBBF24\",\"danger\":\"#F87171\"," +
            "\"info\":\"#60A5FA\",\"codeBackground\":\"#0E131F\"}]"
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val decoded = json.decodeFromString<List<AtonThemeSeed>>(legacyJson)
        assertEquals(1, decoded.size)
        val seed = decoded[0]
        assertEquals("My Theme", seed.name)
        assertNull(seed.elevated)
        assertNull(seed.userBubble)
        assertNull(seed.fillPrimary)
        assertNull(seed.accentText)
        val tokens = ThemeDerive.tokens(seed)
        assertTrue(
            "legacy custom theme text stays readable",
            Contrast.passes(tokens.text.primary, tokens.surface.background, Contrast.AA_TEXT)
        )
    }

    /**
     * 2026-12-25 guide readability rules (section B):
     *  - filled primary #4F46E5 with white in both themes;
     *  - dark accent TEXT/links/small icons #818CF8;
     *  - text on success/warning/GitHub blue fills #0F172A, not white;
     *  - filled destructive #DC2626 with white.
     */
    @Test
    fun `guide fill pairs clear AA in both themes`() {
        for (seed in listOf(BuiltInThemes.Dark, BuiltInThemes.Light)) {
            val tokens = ThemeDerive.tokens(seed)
            val fill = tokens.fill

            assertEquals("#4F46E5", AtonThemeSeed.toHex(fill.primary))
            assertEquals("#FFFFFF", AtonThemeSeed.toHex(fill.onPrimary))
            assertTrue(
                "${seed.name}: white on filled primary #4F46E5",
                Contrast.passes(fill.onPrimary, fill.primary, Contrast.AA_TEXT)
            )

            assertEquals("#DC2626", AtonThemeSeed.toHex(fill.destructive))
            assertEquals("#FFFFFF", AtonThemeSeed.toHex(fill.onDestructive))
            assertTrue(
                "${seed.name}: white on filled destructive #DC2626",
                Contrast.passes(fill.onDestructive, fill.destructive, Contrast.AA_TEXT)
            )

            // Success / warning / GitHub blue fills carry #0F172A text, never white.
            assertEquals("#0F172A", AtonThemeSeed.toHex(fill.onSuccess))
            assertEquals("#0F172A", AtonThemeSeed.toHex(fill.onWarning))
            assertEquals("#0F172A", AtonThemeSeed.toHex(fill.onInfo))
            assertTrue(
                "${seed.name}: #0F172A on success fill",
                Contrast.passes(fill.onSuccess, fill.success, Contrast.AA_TEXT)
            )
            assertTrue(
                "${seed.name}: #0F172A on warning fill",
                Contrast.passes(fill.onWarning, fill.warning, Contrast.AA_TEXT)
            )
            assertTrue(
                "${seed.name}: #0F172A on GitHub blue fill",
                Contrast.passes(fill.onInfo, fill.info, Contrast.AA_TEXT)
            )
        }
    }

    @Test
    fun `dark accent text and links use the readable indigo`() {
        val dark = ThemeDerive.tokens(BuiltInThemes.Dark)
        assertEquals("#6366F1", AtonThemeSeed.toHex(dark.accent.brand))
        assertEquals("#818CF8", AtonThemeSeed.toHex(dark.accent.accentText))
        assertEquals("#818CF8", AtonThemeSeed.toHex(dark.accent.primary))
        assertTrue(
            "dark accent text #818CF8 on background",
            Contrast.passes(dark.accent.accentText, dark.surface.background, Contrast.AA_TEXT)
        )
        val light = ThemeDerive.tokens(BuiltInThemes.Light)
        assertEquals("#4F46E5", AtonThemeSeed.toHex(light.accent.brand))
        assertEquals("#4F46E5", AtonThemeSeed.toHex(light.accent.accentText))
        assertTrue(
            "light accent text #4F46E5 on background",
            Contrast.passes(light.accent.accentText, light.surface.background, Contrast.AA_TEXT)
        )
    }

    @Test
    fun `github and agent state colours follow the guide`() {
        for (seed in listOf(BuiltInThemes.Dark, BuiltInThemes.Light)) {
            val tokens = ThemeDerive.tokens(seed)
            assertEquals("#10B981", AtonThemeSeed.toHex(tokens.github.pushOrOpen))
            assertEquals("#EF4444", AtonThemeSeed.toHex(tokens.github.conflict))
            assertEquals("#0EA5E9", AtonThemeSeed.toHex(tokens.github.branch))
            assertEquals("#8B5CF6", AtonThemeSeed.toHex(tokens.github.merged))
            assertEquals("#6366F1", AtonThemeSeed.toHex(tokens.agentState.thinking))
            assertEquals("#10B981", AtonThemeSeed.toHex(tokens.agentState.generating))
            assertEquals("#EF4444", AtonThemeSeed.toHex(tokens.agentState.errorReview))
            assertTrue(
                "${seed.name}: GitHub open badge text",
                Contrast.passes(tokens.github.onPushOrOpen, tokens.github.pushOrOpen, Contrast.AA_TEXT)
            )
            assertTrue(
                "${seed.name}: GitHub conflict badge text",
                Contrast.passes(tokens.github.onConflict, tokens.github.conflict, Contrast.AA_TEXT)
            )
            assertTrue(
                "${seed.name}: GitHub branch badge text",
                Contrast.passes(tokens.github.onBranch, tokens.github.branch, Contrast.AA_TEXT)
            )
        }
    }

    @Test
    fun `editor and syntax follow the guide in both themes`() {
        for (seed in listOf(BuiltInThemes.Dark, BuiltInThemes.Light)) {
            val tokens = ThemeDerive.tokens(seed)
            assertEquals("#0E131F", AtonThemeSeed.toHex(tokens.editor.background))
            assertEquals("#0E131F", AtonThemeSeed.toHex(tokens.code.background))
            assertEquals("#0E131F", AtonThemeSeed.toHex(tokens.terminal.background))
            assertEquals("#F43F5E", AtonThemeSeed.toHex(tokens.syntax.keyword))
            assertEquals("#38BDF8", AtonThemeSeed.toHex(tokens.syntax.function))
            assertEquals("#34D399", AtonThemeSeed.toHex(tokens.syntax.string))
            assertEquals("#F59E0B", AtonThemeSeed.toHex(tokens.syntax.number))
            assertEquals("#F59E0B", AtonThemeSeed.toHex(tokens.syntax.type))
            assertEquals("#F472B6", AtonThemeSeed.toHex(tokens.syntax.annotation))
            assertEquals("#F472B6", AtonThemeSeed.toHex(tokens.syntax.tag))
            assertTrue(
                "${seed.name}: editor text on #0E131F",
                Contrast.passes(tokens.editor.text, tokens.editor.background, Contrast.AA_TEXT)
            )
        }
    }

    /**
     * The accent must stay readable as text *and* as a fill, and `warning` must
     * not be mistakable for the accent — it sits at a clearly redder hue.
     */
    @Test
    fun `indigo accent and warning stay distinct and readable`() {
        for (seed in listOf(BuiltInThemes.Dark, BuiltInThemes.Light)) {
            val tokens = ThemeDerive.tokens(seed)
            val bg = tokens.surface.background
            val accent = tokens.accent.primary

            assertTrue(
                "${seed.name}: accent text on accent fill must clear AA",
                Contrast.passes(
                    tokens.accent.onPrimary,
                    accent,
                    Contrast.AA_TEXT
                )
            )
            assertTrue(
                "${seed.name}: accent must be visible on the background",
                Contrast.passes(accent, bg, Contrast.AA_TEXT)
            )
            assertTrue(
                "${seed.name}: accent container text must clear AA",
                Contrast.passes(
                    tokens.text.primary,
                    tokens.accent.primaryContainer,
                    Contrast.AA_TEXT
                )
            )
            assertTrue(
                "${seed.name}: warning must be readable on the background",
                Contrast.passes(tokens.status.warning, bg, Contrast.AA_TEXT)
            )

            // Warning and accent differ in hue; compare red-vs-green leaning.
            val accentRedBias = accent.red - accent.green
            val warningRedBias = tokens.status.warning.red - tokens.status.warning.green
            assertTrue(
                "${seed.name}: warning must lean redder than the indigo accent " +
                    "(accent=$accentRedBias warning=$warningRedBias)",
                warningRedBias > accentRedBias
            )
        }
    }

    /**
     * `text.muted` must look quieter than `text.secondary` in BOTH themes while
     * still clearing AA on the background — the old derivation made muted
     * *brighter* than secondary in dark mode.
     */
    @Test
    fun `muted text is quieter than secondary but still readable`() {
        for (seed in listOf(BuiltInThemes.Dark, BuiltInThemes.Light)) {
            val tokens = ThemeDerive.tokens(seed)
            val bg = tokens.surface.background
            val muted = Contrast.relativeLuminance(tokens.text.muted)
            val secondary = Contrast.relativeLuminance(tokens.text.secondary)
            val distanceMuted = kotlin.math.abs(muted - Contrast.relativeLuminance(bg))
            val distanceSecondary = kotlin.math.abs(secondary - Contrast.relativeLuminance(bg))
            assertTrue(
                "${seed.name}: muted must be closer to the background than secondary " +
                    "(muted=$distanceMuted secondary=$distanceSecondary)",
                distanceMuted < distanceSecondary
            )
            assertTrue(
                "${seed.name}: muted still clears AA",
                Contrast.passes(tokens.text.muted, bg, Contrast.AA_TEXT)
            )
        }
    }

    /**
     * Material You must stay OFF unless the user turns it on (v2 STEP 4, part 1b).
     * The default lives in three places and all three have to agree, otherwise the
     * app would either recolour itself on first launch or lose the setting.
     */
    @Test
    fun `material you defaults to off`() {
        val prefs = com.atoncode.app.data.preferences.UserPreferences()
        assertTrue("UserPreferences default must be false", !prefs.materialYouEnabled)
    }

    /**
     * The Material You branch only replaces the Material colour scheme, never the
     * Aton token tree — so the token contract must survive with the flag on. This
     * asserts the token side of that promise (the scheme side needs a device).
     */
    @Test
    fun `token tree is independent of the material you flag`() {
        val derived = ThemeDerive.tokens(BuiltInThemes.Light)
        assertTrue(Contrast.passes(derived.text.primary, derived.surface.background))
        assertTrue(Contrast.passes(derived.accent.primary, derived.surface.background, Contrast.AA_LARGE))
        assertEquals("aton_light", derived.id)
    }

    /**
     * v2 STEP 4, part 2: the chat surfaces moved onto the token tree, so the
     * bubble, thinking block and composer input must all stay readable in both
     * themes. The pairs are computed in ThemeDerive rather than hand-picked, so
     * this fails the moment a seed change makes a chat surface unreadable.
     */
    @Test
    fun `chat surfaces keep their text readable in both themes`() {
        for (seed in listOf(BuiltInThemes.Dark, BuiltInThemes.Light)) {
            val tokens = ThemeDerive.tokens(seed)
            val chat = tokens.chat
            assertTrue(
                "user bubble text must clear AA",
                Contrast.passes(chat.onUserBubble, chat.userBubble, Contrast.AA_TEXT)
            )
            assertTrue(
                "assistant bubble text must clear AA",
                Contrast.passes(chat.onAssistantBubble, chat.assistantBubble, Contrast.AA_TEXT)
            )
            assertTrue(
                "thinking block text must clear AA",
                Contrast.passes(chat.onThinking, chat.thinkingBackground, Contrast.AA_TEXT)
            )
            assertTrue(
                "composer input text must clear AA",
                Contrast.passes(tokens.text.primary, chat.inputBackground, Contrast.AA_TEXT)
            )
        }
    }

    @Test
    fun `terminal palette has sixteen ansi slots`() {
        val tokens = ThemeDerive.tokens(BuiltInThemes.Dark)
        assertEquals(16, tokens.terminal.ansi.size)
    }
}
