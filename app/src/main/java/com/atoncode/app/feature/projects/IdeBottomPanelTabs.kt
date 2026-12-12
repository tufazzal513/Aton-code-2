package com.atoncode.app.feature.projects

/**
 * Pure, unit-testable parsing of the persisted IDE bottom-panel tab name.
 *
 * The preference `IDE_BOTTOM_PANEL_TAB` stores [IdeBottomToolTab.name], so a
 * value written by an older build may no longer exist in the enum (e.g. `RUN`,
 * removed in PIVOT v2 STEP 2). Parsing must never throw: unknown, blank or
 * missing values fall back to [fallback] (by default `null`, meaning the panel
 * stays closed).
 */
object IdeBottomPanelTabs {

    fun parse(raw: String?, fallback: IdeBottomToolTab? = null): IdeBottomToolTab? {
        val name = raw?.trim().orEmpty()
        if (name.isEmpty()) return fallback
        return runCatching { IdeBottomToolTab.valueOf(name) }.getOrNull() ?: fallback
    }
}
