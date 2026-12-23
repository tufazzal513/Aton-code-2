package com.example

import com.atoncode.app.feature.settings.registry.SettingsDestination
import com.atoncode.app.feature.settings.registry.SettingsDialogTarget
import com.atoncode.app.feature.settings.registry.SettingsRegistry
import com.atoncode.app.feature.settings.registry.SettingsSubPage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The search registry may only send the user to something that really exists.
 *
 * Every [SettingsDestination] is checked against the real screens by scanning
 * their source on every `testDebugUnitTest`:
 *  * `SubPage.APP`      -> SettingsAppScreen hosts every APP focusKey.
 *  * `SubPage.WORKSPACE`-> SettingsWorkspaceScreen hosts every WORKSPACE focusKey.
 *  * `SubPage.AI` / `SubPage.AGENT` -> SettingsScreen has that group header and
 *    an item with the entry's focusKey.
 *  * `Dialog(x)`        -> SettingsScreen maps x to a real ActiveSettingsDialog
 *    branch and renders that dialog.
 *
 * `focusKey` must be an actual LazyColumn item key (`item(key = "...")`) in
 * the target screen, so the scroll-to-result can never land on nothing.
 */
class SettingsDestinationRealityTest {

    @Test
    fun `every sub page destination is hosted by a real screen`() {
        SettingsRegistry.entries.forEach { entry ->
            val destination = entry.destination as? SettingsDestination.SubPage ?: return@forEach
            val screen = when (destination.page) {
                SettingsSubPage.APP -> "SettingsAppScreen.kt"
                SettingsSubPage.WORKSPACE -> "SettingsWorkspaceScreen.kt"
                SettingsSubPage.AI, SettingsSubPage.AGENT -> "SettingsScreen.kt"
            }
            val source = settingsSource(screen)
            val focus = entry.focusKey
            assertTrue(
                "Entry " + entry.id + " has no focusKey, so its result cannot scroll anywhere",
                !focus.isNullOrBlank()
            )
            assertTrue(
                "Entry " + entry.id + " points at " + screen + " but no item has key \"" + focus + "\"",
                source.contains("item(key = \"" + focus + "\")")
            )
            if (destination.page == SettingsSubPage.AI || destination.page == SettingsSubPage.AGENT) {
                val group = if (destination.page == SettingsSubPage.AI) "AI" else "Agent"
                assertTrue(
                    "Entry " + entry.id + " targets the " + group + " group, which SettingsScreen does not render",
                    source.contains("title = \"" + group + "\"")
                )
            }
        }
    }

    @Test
    fun `every dialog destination is mapped and rendered by SettingsScreen`() {
        val source = settingsSource("SettingsScreen.kt")
        SettingsRegistry.entries.forEach { entry ->
            val destination = entry.destination as? SettingsDestination.Dialog ?: return@forEach
            val target = destination.dialog
            assertTrue(
                "Entry " + entry.id + " opens dialog " + target + " but SettingsScreen never maps it",
                source.contains("SettingsDialogTarget." + target.name + " -> ActiveSettingsDialog." + target.name)
            )
            assertTrue(
                "Entry " + entry.id + " opens dialog " + target + " but ActiveSettingsDialog has no branch",
                source.contains("ActiveSettingsDialog." + target.name + " ->")
            )
            assertTrue(
                "Dialog target " + target + " is not in SettingsDialogTarget",
                SettingsDialogTarget.entries.contains(target)
            )
        }
    }

    @Test
    fun `every registry entry has a destination this app can open`() {
        SettingsRegistry.entries.forEach { entry ->
            when (val destination = entry.destination) {
                is SettingsDestination.SubPage ->
                    assertTrue(
                        "Entry " + entry.id + " uses unknown sub page " + destination.page,
                        SettingsSubPage.entries.contains(destination.page)
                    )
                is SettingsDestination.Dialog ->
                    assertTrue(
                        "Entry " + entry.id + " uses unknown dialog " + destination.dialog,
                        SettingsDialogTarget.entries.contains(destination.dialog)
                    )
                is SettingsDestination.External ->
                    assertTrue("Entry " + entry.id + " uses an unresolved external route", false)
            }
        }
    }

    @Test
    fun `every sub page value is actually used by an entry`() {
        // A leftover enum value would silently promise a screen nobody opens.
        val used = SettingsRegistry.entries
            .mapNotNull { (it.destination as? SettingsDestination.SubPage)?.page }
            .toSet()
        val unused = SettingsSubPage.entries.filterNot { it in used }
        assertTrue(
            "SettingsSubPage values with no entry (remove them or wire them): $unused",
            unused.isEmpty()
        )
    }

    @Test
    fun `settings screen wires every sub page branch`() {
        val source = settingsSource("SettingsScreen.kt")
        SettingsSubPage.entries.forEach { page ->
            assertTrue(
                "SettingsScreen.openResult does not handle SettingsSubPage." + page.name,
                source.contains("SettingsSubPage." + page.name + " ->")
            )
        }
    }

    @Test
    fun `entries with no real screen are gone`() {
        // "system.diagnostics" pointed at a diagnostics page that does not
        // exist in the app; it was dropped rather than sent somewhere fake.
        assertTrue(
            "system.diagnostics has no page; it must not be searchable again",
            SettingsRegistry.byId("system.diagnostics") == null
        )
        val source = settingsSource("SettingsScreen.kt")
        val workspace = settingsSource("SettingsWorkspaceScreen.kt")
        val app = settingsSource("SettingsAppScreen.kt")
        SettingsRegistry.entries.forEach { entry ->
            val focus = entry.focusKey ?: return@forEach
            assertTrue(
                "Entry " + entry.id + " focuses \"" + focus + "\" but no settings screen has that item key",
                source.contains("item(key = \"" + focus + "\")") ||
                    workspace.contains("item(key = \"" + focus + "\")") ||
                    app.contains("item(key = \"" + focus + "\")")
            )
        }
    }

    @Test
    fun `group entries can scroll to their own card`() {
        // focusKey is also the scroll-map key in SettingsScreen.sectionIndices.
        // A short name there (e.g. "providers") would silently scroll nowhere.
        val source = settingsSource("SettingsScreen.kt")
        SettingsRegistry.entries.forEach { entry ->
            val page = (entry.destination as? SettingsDestination.SubPage)?.page
            if (page != SettingsSubPage.AI && page != SettingsSubPage.AGENT) return@forEach
            val focus = entry.focusKey ?: return@forEach
            assertTrue(
                "Entry " + entry.id + " scrolls to \"" + focus + "\" but SettingsScreen.sectionIndices has no index for it",
                source.contains("map[\"" + focus + "\"] =")
            )
        }
    }

    private fun settingsSource(fileName: String): String {
        val candidates = listOf(
            "src/main/java/com/atoncode/app/feature/settings/",
            "app/src/main/java/com/atoncode/app/feature/settings/"
        ).map { File(it, fileName) }.firstOrNull { it.isFile }
        assertTrue(
            "Cannot locate " + fileName + " from " + File(".").absolutePath +
                "; the destination guard would silently pass, so this is a failure.",
            candidates != null
        )
        return candidates!!.readText()
    }
}
