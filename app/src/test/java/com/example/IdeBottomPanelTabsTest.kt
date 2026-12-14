package com.example

import com.atoncode.app.feature.projects.IdeBottomPanelTabs
import com.atoncode.app.feature.projects.IdeBottomToolTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The IDE bottom panel stores [IdeBottomToolTab.name] in preferences. After the
 * PIVOT v2 cleanup the stored names `RUN` and `TERMINAL` no longer map to enum
 * values, so parsing must degrade gracefully instead of throwing.
 */
class IdeBottomPanelTabsTest {

    @Test
    fun `removed RUN and TERMINAL values fall back without crashing`() {
        assertNull(IdeBottomPanelTabs.parse("RUN"))
        assertNull(IdeBottomPanelTabs.parse("TERMINAL"))
        assertNull(IdeBottomPanelTabs.parse("RUN", null))
        assertEquals(
            IdeBottomToolTab.PROBLEMS,
            IdeBottomPanelTabs.parse("RUN", IdeBottomToolTab.PROBLEMS)
        )
        // A user who left the app on the old Terminal tab lands on Problems.
        assertEquals(
            IdeBottomToolTab.GIT,
            IdeBottomPanelTabs.parse("TERMINAL", IdeBottomToolTab.GIT)
        )
    }

    @Test
    fun `known tab names still resolve`() {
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
        assertNull(IdeBottomPanelTabs.parse("problems"))
        assertEquals(
            IdeBottomToolTab.ATON,
            IdeBottomPanelTabs.parse("problems", IdeBottomToolTab.ATON)
        )
        // Exact names survive trimming of stray spaces.
        assertEquals(IdeBottomToolTab.PROBLEMS, IdeBottomPanelTabs.parse("  PROBLEMS  "))
        assertEquals(IdeBottomToolTab.GIT, IdeBottomPanelTabs.parse("\n GIT \t"))
    }
}
