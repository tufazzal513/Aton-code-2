package com.example

import com.atoncode.app.core.ui.theme.AtonThemeSeed
import com.atoncode.app.core.ui.theme.BuiltInThemes
import com.atoncode.app.feature.settings.ThemeColorMath
import com.atoncode.app.feature.settings.ThemeHsv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Pure-JVM tests for the custom theme colour picker helpers
 * (UI_UPDATE_PROMPT.md section C): hex validation, hex ↔ HSV conversion,
 * ready palette and low-contrast warnings.
 */
class ThemeColorPickerTest {

    @Test
    fun `normalizeHex accepts six digit hex with or without hash`() {
        assertEquals("#4F46E5", ThemeColorMath.normalizeHex("#4F46E5"))
        assertEquals("#4F46E5", ThemeColorMath.normalizeHex("4f46e5"))
        assertEquals("#0E131F", ThemeColorMath.normalizeHex("  #0e131f  "))
        assertEquals("#AABBCC", ThemeColorMath.normalizeHex("aAbBcC"))
    }

    @Test
    fun `normalizeHex rejects malformed values`() {
        assertNull(ThemeColorMath.normalizeHex(""))
        assertNull(ThemeColorMath.normalizeHex("#"))
        assertNull(ThemeColorMath.normalizeHex("#4F4"))
        assertNull(ThemeColorMath.normalizeHex("#4F46E"))
        assertNull(ThemeColorMath.normalizeHex("#4F46E5A")) // 8-digit alpha form not accepted
        assertNull(ThemeColorMath.normalizeHex("#GGGGGG"))
        assertNull(ThemeColorMath.normalizeHex("4F 46E5"))
        assertNull(ThemeColorMath.normalizeHex("blue"))
    }

    @Test
    fun `hexToHsv converts primary hues`() {
        val red = ThemeColorMath.hexToHsv("#FF0000")
        assertNotNull(red)
        assertEquals(0f, red!!.hue, 0.01f)
        assertEquals(1f, red.saturation, 0.001f)
        assertEquals(1f, red.value, 0.001f)

        val green = ThemeColorMath.hexToHsv("#00FF00")!!
        assertEquals(120f, green.hue, 0.01f)
        assertEquals(1f, green.saturation, 0.001f)
        assertEquals(1f, green.value, 0.001f)

        val blue = ThemeColorMath.hexToHsv("#0000FF")!!
        assertEquals(240f, blue.hue, 0.01f)
        assertEquals(1f, blue.saturation, 0.001f)
        assertEquals(1f, blue.value, 0.001f)
    }

    @Test
    fun `hexToHsv handles greys and black`() {
        val white = ThemeColorMath.hexToHsv("#FFFFFF")!!
        assertEquals(0f, white.saturation, 0.001f)
        assertEquals(1f, white.value, 0.001f)

        val black = ThemeColorMath.hexToHsv("#000000")!!
        assertEquals(0f, black.saturation, 0.001f)
        assertEquals(0f, black.value, 0.001f)

        // Neutral greys keep the fallback hue so the slider does not jump.
        val grey = ThemeColorMath.hexToHsv("#808080", fallbackHue = 200f)!!
        assertEquals(200f, grey.hue, 0.01f)
        assertTrue(abs(grey.saturation) < 0.001f)
    }

    @Test
    fun `hexToHsv returns null for invalid input`() {
        assertNull(ThemeColorMath.hexToHsv("nope"))
        assertNull(ThemeColorMath.hexToHsv("#12"))
    }

    @Test
    fun `indigo accent hue and brightness match the guide value`() {
        val indigo = ThemeColorMath.hexToHsv("#4F46E5")!!
        // #4F46E5 is blue-violet: hue near 243, saturation about 0.69.
        assertEquals(243.4f, indigo.hue, 0.5f)
        assertEquals(0.694f, indigo.saturation, 0.01f)
        assertEquals(0.898f, indigo.value, 0.01f)
    }

    @Test
    fun `hsvToHex produces known values`() {
        assertEquals("#FF0000", ThemeColorMath.hsvToHex(ThemeHsv(0f, 1f, 1f)))
        assertEquals("#00FF00", ThemeColorMath.hsvToHex(ThemeHsv(120f, 1f, 1f)))
        assertEquals("#0000FF", ThemeColorMath.hsvToHex(ThemeHsv(240f, 1f, 1f)))
        assertEquals("#FFFFFF", ThemeColorMath.hsvToHex(ThemeHsv(0f, 0f, 1f)))
        assertEquals("#000000", ThemeColorMath.hsvToHex(ThemeHsv(0f, 0f, 0f)))
        assertEquals("#808080", ThemeColorMath.hsvToHex(ThemeHsv(0f, 0f, 0.50196f)))
    }

    @Test
    fun `hsvToHex clamps out of range components and wraps hue`() {
        assertEquals("#FF0000", ThemeColorMath.hsvToHex(ThemeHsv(360f, 2f, 2f)))
        assertEquals("#0000FF", ThemeColorMath.hsvToHex(ThemeHsv(-120f, 1f, 1f)))
        assertEquals(0f, ThemeColorMath.normalizeHue(-360f), 0.001f)
        assertEquals(350f, ThemeColorMath.normalizeHue(710f), 0.001f)
    }

    @Test
    fun `hex to hsv and back round trips every guide palette colour`() {
        val all = ThemeColorMath.guidePalette + ThemeColorMath.guideExtras
        assertTrue("palette should be reasonably sized", all.size >= 20)
        all.forEach { hex ->
            val normalized = ThemeColorMath.normalizeHex(hex)
            assertNotNull("palette entry must be valid hex: $hex", normalized)
            val hsv = ThemeColorMath.hexToHsv(normalized!!)
            assertNotNull(hsv)
            val back = ThemeColorMath.hsvToHex(hsv!!)
            assertEquals("round trip failed for $hex", normalized, back)
        }
    }

    @Test
    fun `guide palette includes the indigo accent and guide status colours`() {
        val palette = ThemeColorMath.guidePalette
        assertTrue("#4F46E5 must be ready to pick", "#4F46E5" in palette)
        assertTrue("#6366F1" in palette)
        assertTrue("#818CF8" in palette)
        assertTrue("#10B981" in palette)
        assertTrue("#F59E0B" in palette)
        assertTrue("#EF4444" in palette)
        assertTrue("#0EA5E9" in palette)
        // No duplicates (each swatch must be a distinct pick).
        assertEquals(palette.size, palette.toSet().size)
        palette.forEach { assertNotNull(ThemeColorMath.normalizeHex(it)) }
    }

    @Test
    fun `editor exposes every colour box including the four optional ones`() {
        val fields = ThemeColorMath.colorFields()
        assertEquals(18, fields.size)
        assertEquals(18, fields.map { it.key }.toSet().size)
        val keys = fields.map { it.key }
        assertTrue(keys.containsAll(listOf(
            "background", "surface", "card", "surfaceVariant", "text", "textSecondary",
            "primary", "secondary", "tertiary", "success", "warning", "danger", "info",
            "codeBackground", "elevated", "userBubble", "fillPrimary", "accentText"
        )))
        // Dark/Light set the four optional guide overrides; a legacy custom
        // theme (all four null) must show empty boxes and accept a write.
        val legacy = BuiltInThemes.Dark.copy(
            elevated = null,
            userBubble = null,
            fillPrimary = null,
            accentText = null
        )
        fields.filter { it.key in setOf("elevated", "userBubble", "fillPrimary", "accentText") }
            .forEach { field ->
                assertEquals("", field.read(legacy))
                val written = field.write(legacy, "#123456")
                assertEquals("#123456", field.read(written))
                // Clearing writes null back to the optional field.
                assertEquals("", field.read(field.write(written, "")))
            }
        // The built-in Dark seed carries the guide optional values.
        fields.first { it.key == "accentText" }.let { field ->
            assertEquals("#818CF8", field.read(BuiltInThemes.Dark))
        }
        val primary = fields.first { it.key == "primary" }
        assertEquals("#6366F1", primary.read(BuiltInThemes.Dark))
        assertEquals("#112233", primary.read(primary.write(BuiltInThemes.Dark, "#112233")))
    }

    @Test
    fun `optional fallback always returns a valid hex`() {
        listOf("elevated", "userBubble", "fillPrimary", "accentText").forEach { key ->
            listOf(true, false).forEach { dark ->
                val hex = ThemeColorMath.optionalFallback(key, dark)
                assertNotNull("$key dark=$dark", ThemeColorMath.normalizeHex(hex))
            }
        }
    }

    @Test
    fun `contrast warnings flag unreadable text and stay quiet for guide themes`() {
        assertTrue(ThemeColorMath.contrastWarnings(BuiltInThemes.Dark).isEmpty())
        assertTrue(ThemeColorMath.contrastWarnings(BuiltInThemes.Light).isEmpty())

        val unreadable = BuiltInThemes.Dark.copy(
            background = "#101010",
            text = "#111111",
            textSecondary = "#121212"
        )
        val warnings = ThemeColorMath.contrastWarnings(unreadable)
        assertTrue("expected a text warning, got $warnings",
            warnings.any { it.startsWith("Text ") })
        assertTrue("expected a secondary text warning, got $warnings",
            warnings.any { it.startsWith("Secondary text ") })
    }

    @Test
    fun `contrast warning flags low contrast accent text at body AA`() {
        // Accent text/links are checked at 4.5:1; a pale accent is flagged
        // while the light theme's normal text stays fine.
        val seed = BuiltInThemes.Light.copy(primary = "#B0B8C5", accentText = "#B0B8C5")
        val warnings = ThemeColorMath.contrastWarnings(seed)
        assertTrue("expected an accent warning, got $warnings",
            warnings.any { it.startsWith("Accent text ") })
        assertFalse("text should not be flagged in the light theme", warnings.any { it.startsWith("Text ") })
    }

    @Test
    fun `bright status fills are not flagged as low contrast on light background`() {
        // Guide status colours are fills with #0F172A text, not text on the
        // background, so the light built-in must have no warnings at all.
        val light = BuiltInThemes.Light
        assertTrue(light.success == "#10B981")
        assertTrue("built-in light theme must be warning free: ${ThemeColorMath.contrastWarnings(light)}",
            ThemeColorMath.contrastWarnings(light).isEmpty())
    }

    @Test
    fun `low contrast user bubble text is flagged`() {
        val seed = BuiltInThemes.Dark.copy(userBubble = "#F8FAFC")
        val warnings = ThemeColorMath.contrastWarnings(seed)
        assertTrue("expected a bubble warning, got $warnings",
            warnings.any { it.startsWith("Text on user bubble ") })
    }

    @Test
    fun `toHex and parse agree for guide colours`() {
        ThemeColorMath.guidePalette.forEach { hex ->
            assertEquals(hex, AtonThemeSeed.toHex(AtonThemeSeed.parse(hex)))
        }
    }
}
