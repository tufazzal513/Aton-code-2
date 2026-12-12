package com.example

import com.atoncode.app.feature.projects.IdeBottomPanelTabs
import com.atoncode.app.feature.projects.IdeBottomToolTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The IDE bottom panel stores [IdeBottomToolTab.name] in preferences. After the
 * PIVOT v2 cleanup a stored `RUN` no longer maps to an enum value, so parsing
 * must degrade gracefully instead of throwing (it previously crashed the IDE).
 */
class IdeBottomPanelTabsTest {

    @Test
    fun `stored RUN value no longer exists and falls back without crashing`() {
        assertNull(IdeBottomPanelTabs.parse("RUN"))
        assertNull(IdeBottomPanelTabs.parse("RUN", null))
        assertEquals(
            IdeBottomToolTab.TERMINAL,
            IdeBottomPanelTabs.parse("RUN", IdeBottomToolTab.TERMINAL)
        )
    }

    @Test
    fun `known tab names still resolve`() {
        assertEquals(IdeBottomToolTab.TERMINAL, IdeBottomPanelTabs.parse("TERMINAL"))
        assertEquals(IdeBottomToolTab.PROBLEMS, IdeBottomPanelTabs.parse("PROBLEMS"))
        assertEquals(IdeBottomToolTab.GIT, IdeBottomPanelTabs.parse("GIT"))
        assertEquals(IdeBottomToolTab.ATON, IdeBottomPanelTabs.parse("ATON"))
    }

    @Test
    fun `garbage blank and missing values fall back`() {
        assertNull(IdeBottomPanelTabs.parse("SOMETHING_ELSE"))
        assertNull(IdeBottomPanelTabs.parse(""))
        assertNull(IdeBottomPanelTabs.parse(null))
        assertNull(IdeBottomPanelTabs.parse("   "))
        assertEquals(
            IdeBottomToolTab.GIT,
            IdeBottomPanelTabs.parse("SOMETHING_ELSE", IdeBottomToolTab.GIT)
        )
    }

    @Test
    fun `parsing is case sensitive to the stored enum names and never throws`() {
        // Lowercase names are not enum names, so they degrade to the fallback.
        assertNull(IdeBottomPanelTabs.parse("terminal"))
        assertEquals(
            IdeBottomToolTab.ATON,
            IdeBottomPanelTabs.parse("terminal", IdeBottomToolTab.ATON)
        )
        // Exact names survive trimming of stray spaces.
        assertEquals(IdeBottomToolTab.TERMINAL, IdeBottomPanelTabs.parse("  TERMINAL  "))
        assertEquals(IdeBottomToolTab.GIT, IdeBottomPanelTabs.parse("\n GIT \t"))
    }
}
