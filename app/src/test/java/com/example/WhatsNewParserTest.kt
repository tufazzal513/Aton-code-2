package com.example

import com.atoncode.app.feature.settings.WhatsNewData
import com.atoncode.app.feature.settings.WhatsNewEntry
import com.atoncode.app.feature.settings.WhatsNewParser
import com.atoncode.app.feature.settings.WhatsNewTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VIS-1: guards the bundled "What's new" data parser.
 *
 * The About screen must never crash on a malformed bundle line, must show the
 * newest build first, and must only use the two Bengali tags the user asked
 * for (দেখার মতো / ভেতরের কাজ).
 */
class WhatsNewParserTest {

    @Test
    fun `parses a well formed line into an entry`() {
        val entries = WhatsNewParser.parse("2026-12-22|174|দেখার মতো|নতুন স্ক্রিন এসেছে")
        assertEquals(1, entries.size)
        val e = entries[0]
        assertEquals("2026-12-22", e.date)
        assertEquals("174", e.buildNumber)
        assertEquals(WhatsNewTag.VISIBLE, e.tag)
        assertEquals("নতুন স্ক্রিন এসেছে", e.text)
    }

    @Test
    fun `english tag aliases are accepted`() {
        val entries = WhatsNewParser.parse("2026-12-22|10|INTERNAL|ভেতরের কাজের বিবরণ")
        assertEquals(1, entries.size)
        assertEquals(WhatsNewTag.INTERNAL, entries[0].tag)
    }

    @Test
    fun `comments blank lines and malformed lines are skipped`() {
        val raw = listOf(
            "# comment",
            "",
            "   ",
            "only|three|fields",
            "2026-12-22|10|অজানা-ট্যাগ|skip me",
            "|10|দেখার মতো|no date",
            "2026-12-22||দেখার মতো|no build",
            "2026-12-22|10|দেখার মতো|",
            "2026-12-22|10|দেখার মতো|ভালো লাইন"
        ).joinToString("\n")
        val entries = WhatsNewParser.parse(raw)
        assertEquals(1, entries.size)
        assertEquals("ভালো লাইন", entries[0].text)
    }

    @Test
    fun `text containing pipes is kept because split limit is four`() {
        val entries = WhatsNewParser.parse("2026-12-22|10|দেখার মতো|a | b | c")
        assertEquals(1, entries.size)
        assertEquals("a | b | c", entries[0].text)
    }

    @Test
    fun `entries are sorted by build number descending`() {
        val raw = listOf(
            "2026-12-20|100|ভেতরের কাজ|পুরনো",
            "2026-12-22|174|দেখার মতো|নতুন",
            "2026-12-21|143|দেখার মতো|মাঝারি"
        ).joinToString("\n")
        val builds = WhatsNewParser.parse(raw).map { it.buildNumber }
        assertEquals(listOf("174", "143", "100"), builds)
    }

    @Test
    fun `non numeric build numbers do not crash and sort last`() {
        val raw = listOf(
            "2026-12-22|dev|ভেতরের কাজ|লোকাল বিল্ড",
            "2026-12-22|5|দেখার মতো|নাম্বার বিল্ড"
        ).joinToString("\n")
        val builds = WhatsNewParser.parse(raw).map { it.buildNumber }
        assertEquals(listOf("5", "dev"), builds)
    }

    @Test
    fun `bundled data holds exactly one entry for the current build`() {
        // User rule 2026-12-24: What's new shows ONLY the current build's
        // changes. Every push REPLACES this single entry; old notes stay in
        // git history. The parser itself still supports many lines (tests above),
        // so only the bundled data is pinned to one entry here.
        val entries: List<WhatsNewEntry> = WhatsNewData.entries()
        assertEquals("bundled What's new data must hold exactly one entry", 1, entries.size)
        val e = entries[0]
        assertTrue("build number must be numeric", e.buildNumber.toIntOrNull() != null)
        assertTrue("date must be present", e.date.isNotBlank())
        assertTrue("text must be present", e.text.isNotBlank())
        assertFalse("tag label must not be blank", e.tag.label.isBlank())
        assertTrue(
            "tag must be one of the two Bengali tags",
            e.tag == WhatsNewTag.VISIBLE || e.tag == WhatsNewTag.INTERNAL
        )
    }

    @Test
    fun `tag labels are the two Bengali labels the user asked for`() {
        assertEquals("দেখার মতো", WhatsNewTag.VISIBLE.label)
        assertEquals("ভেতরের কাজ", WhatsNewTag.INTERNAL.label)
    }

    @Test
    fun `parser returns empty list for blank input`() {
        assertTrue(WhatsNewParser.parse("").isEmpty())
        assertTrue(WhatsNewParser.parse("   \n# only comments\n").isEmpty())
    }
}
