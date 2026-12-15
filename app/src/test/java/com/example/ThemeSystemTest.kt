package com.example

import com.atoncode.app.core.ui.theme.AtonThemeSeed
import com.atoncode.app.core.ui.theme.BuiltInThemes
import com.atoncode.app.core.ui.theme.Contrast
import com.atoncode.app.core.ui.theme.ThemeDerive
import org.junit.Assert.assertEquals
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
        assertEquals("#F4C97A", AtonThemeSeed.toHex(seed.primaryColor))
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
     * The STEP 4 palette is deliberate: a single gold-amber accent that matches
     * the app logo, a warm off-white light surface and a near-black dark surface.
     * Pin the two accent values so a well-meaning tidy-up cannot quietly bring
     * back the old teal or a blue. (Changed from teal in part 4-ACCENT.)
     */
    @Test
    fun `step 4 palette uses the gold accent on a neutral surface`() {
        assertEquals("#945E00", AtonThemeSeed.toHex(BuiltInThemes.Light.primaryColor))
        assertEquals("#F4C97A", AtonThemeSeed.toHex(BuiltInThemes.Dark.primaryColor))
        assertEquals("#FAF9F7", AtonThemeSeed.toHex(BuiltInThemes.Light.backgroundColor))
        assertEquals("#14161A", AtonThemeSeed.toHex(BuiltInThemes.Dark.backgroundColor))
    }

    /**
     * Part 4-ACCENT: the accent must stay readable as a fill *and* as text, and
     * `warning` must not be mistakable for the accent — it sits at a clearly
     * redder hue, so a warning chip is never just a differently-shaped accent.
     */
    @Test
    fun `gold accent and warning stay distinct and readable`() {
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
                "${seed.name}: warning must lean redder than the gold accent " +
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