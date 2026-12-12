package com.example

import com.atoncode.app.feature.settings.registry.SettingEntry
import com.atoncode.app.feature.settings.registry.SettingsDestination
import com.atoncode.app.feature.settings.registry.SettingsRegistry
import com.atoncode.app.feature.settings.registry.SettingsSection
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards Step 4's search index.
 *
 * Two promises are checked on every `testDebugUnitTest`:
 *  1. Every DataStore key in `UserPreferencesRepository.Keys` is owned by
 *     exactly one registry entry, so no setting can fall out of search when a
 *     key is added or renamed. Parsed from source on purpose — the `Keys`
 *     object is private and this must fail loudly if it drifts.
 *  2. Search never indexes stored values: an entry may only expose names and
 *     keywords, and the search text is built from those alone.
 */
class SettingsRegistryTest {

    private val preferenceKey = Regex("""(?:string|boolean|int|float)PreferencesKey\("([a-z0-9_]+)"\)""")

    @Test
    fun `every stored preference key is owned by exactly one entry`() {
        val declared = declaredPreferenceKeys()
        assertTrue(
            "Could not parse any preference keys from the repository; the guard would " +
                "silently pass, so this is a failure.",
            declared.isNotEmpty()
        )

        val owned = SettingsRegistry.preferenceKeyOwner
        val missing = declared.filterNot { owned.containsKey(it) }.sorted()
        val unknown = owned.keys.filterNot { it in declared }.sorted()

        assertTrue(
            "Stored preference keys with no search entry (add them to SettingsRegistry):\n" +
                missing.joinToString("\n"),
            missing.isEmpty()
        )
        assertTrue(
            "Search entries claim keys that are not stored any more (stale ids):\n" +
                unknown.joinToString("\n"),
            unknown.isEmpty()
        )
        assertEquals(
            "A key must belong to exactly one entry, otherwise a deep link is ambiguous.",
            declared.size,
            owned.size
        )
    }

    @Test
    fun `entry ids are unique and resolvable`() {
        val ids = SettingsRegistry.entries.map { it.id }
        val duplicates = ids.groupBy { it }.filterValues { it.size > 1 }
        assertEquals("Duplicate setting ids: $duplicates", ids.size, ids.toSet().size)
        SettingsRegistry.entries.forEach { entry ->
            assertNotNull("byId failed for " + entry.id, SettingsRegistry.byId(entry.id))
            assertEquals(
                "byId must be whitespace tolerant so deep links can be pasted.",
                entry.id,
                SettingsRegistry.byId("  " + entry.id + " ")?.id
            )
        }
        assertNull(SettingsRegistry.byId("no.such.setting"))
    }

    @Test
    fun `every key owned lookup returns the owning entry`() {
        SettingsRegistry.preferenceKeyOwner.forEach { (key, id) ->
            val owner = SettingsRegistry.ownerOfPreferenceKey(key)
            assertNotNull("No owner entry for key " + key, owner)
            assertEquals(id, owner?.id)
        }
    }

    @Test
    fun `search ranks title above keyword above summary`() {
        val titleHit = SettingsRegistry.search("appearance").firstOrNull()
        assertEquals("general.appearance", titleHit?.id)

        val keyHit = SettingsRegistry.search("tavily").first()
        assertEquals("ai.websearch", keyHit.id)

        assertTrue("mcp must find the MCP servers entry", SettingsRegistry.search("mcp").any { it.id == "ai.mcp" })
        assertTrue("blank query returns everything", SettingsRegistry.search("   ").size == SettingsRegistry.entries.size)
        assertTrue("no-result query returns nothing", SettingsRegistry.search("zzzznotasetting").isEmpty())
    }

    @Test
    fun `search results cover the keywords the old hard coded filter used`() {
        // These are the literals SettingsScreen.matches() used before Step 4.
        // Search must not become narrower than what already worked.
        val legacyTerms = mapOf(
            "providers" to "ai.providers",
            "api keys" to "ai.providers",
            "fallback" to "ai.autoswitch",
            "temperature" to "ai.reasoning",
            "sliding" to "ai.reasoning",
            "skills" to "ai.skills",
            "auto-approve" to "dev.permissions",
            "permission rules" to "dev.permissions",
            "proot" to "dev.linux",
            "output lines" to "dev.terminal",
            "mcp" to "ai.mcp",
            "slash commands" to "dev.commands",
            "voice" to "general.background",
            "auto-approve commands" to "dev.commands",
            "saf" to "data.storage",
            "word wrap" to "dev.editor",
            "device flow" to "dev.github",
            "disconnect" to "data.storage",
            "appearance" to "general.appearance",
            "keystore" to "system.privacy"
        )
        legacyTerms.forEach { (term, expectedId) ->
            val hits = SettingsRegistry.search(term).map { it.id }
            assertTrue(
                "Search for \"" + term + "\" lost its result " + expectedId + " (got " + hits + ")",
                hits.contains(expectedId)
            )
        }
    }

    @Test
    fun `entries never carry stored values only names`() {
        // A value leak would look like a long token, a path or a URL in the text.
        val suspicious = Regex(
            """(?i)(sk-[a-z0-9]{8,}|ghp_[a-z0-9]{8,}|/storage/|/data/|https?://\S+@)"""
        )
        SettingsRegistry.entries.forEach { entry ->
            assertTrue(
                "Entry " + entry.id + " looks like it leaks a stored value: " + entry.searchableText,
                !suspicious.containsMatchIn(entry.searchableText)
            )
        }
    }

    @Test
    fun `all five sections are present and non empty`() {
        assertEquals(5, SettingsRegistry.sections.size)
        SettingsSection.entries.forEach { section ->
            assertTrue(
                "Section " + section + " has no entries, so it would open an empty page.",
                SettingsRegistry.sectionOf(section).isNotEmpty()
            )
        }
        // Titles shown on the home screen must be unique else the cards are ambiguous.
        val titles = SettingsRegistry.sections.map { it.title }
        assertEquals(titles.size, titles.toSet().size)
    }

    @Test
    fun `every entry has a destination and a non blank title`() {
        SettingsRegistry.entries.forEach { entry: SettingEntry ->
            assertTrue("Blank title in " + entry.id, entry.title.isNotBlank())
            assertTrue("Blank summary in " + entry.id, entry.summary.isNotBlank())
            assertTrue(
                "Entry " + entry.id + " must declare where it goes",
                when (val d = entry.destination) {
                    is SettingsDestination.SubPage -> d.page.name.isNotBlank()
                    is SettingsDestination.Dialog -> d.dialog.name.isNotBlank()
                    is SettingsDestination.External -> d.routeKey.isNotBlank()
                }
            )
        }
    }

    private fun declaredPreferenceKeys(): List<String> {
        val source = findRepository() ?: error(
            "Cannot locate UserPreferencesRepository.kt from " + File(".").absolutePath +
                "; the key-coverage guard would silently pass, so this is a failure."
        )
        return preferenceKey.findAll(source.readText())
            .map { it.groupValues[1] }
            .distinct()
            .sorted()
            .toList()
    }

    private fun findRepository(): File? {
        val candidate = listOf(
            "src/main/java/com/atoncode/app/data/preferences/UserPreferencesRepository.kt",
            "app/src/main/java/com/atoncode/app/data/preferences/UserPreferencesRepository.kt"
        ).map { File(it) }.firstOrNull { it.isFile }
        return candidate
    }
}
