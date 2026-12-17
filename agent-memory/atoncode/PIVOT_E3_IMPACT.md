# PIVOT v2 — STEP 2 / S2-E3 impact map (Run removal)

Recorded so later turns never re-analyse. All paths relative to
`AtonCode/app/src/` unless stated. Verified 2026-12-12 on commit `e141933e`.

## Split (approved)

- **E3a (done marker below)** — navigation layer only: `ShellQuoting.kt` +
  git-commit call sites, delete `feature/run/*`, remove `RunRoute` + composable +
  `nav_run` rail item + `onOpenRun` + drawer item. `IdeRunConfigManager` stays.
- **E3b (next)** — IDE bottom panel RUN tab + toolbar run chip,
  `RunToolWindowContent` / `annotateRunLineUrls` / `TargetBadgeChip` /
  `RunConfigurationsDialog`, run state+functions in `ProjectsViewModel`,
  `IdeRunConfigManager`, `rail_run_button`, delete 2 tests (275 → 273),
  keep stored-RUN/TERMINAL fallback + ADD its unit test.

## Files / line ranges (as of e141933e)

### Feature files (Run-only, delete in E3a)
- `main/java/com/atoncode/app/feature/run/RunScreen.kt` — 311 lines (`RunScreen`, `RunLog`).
- `main/java/com/atoncode/app/feature/run/RunViewModel.kt` — 249 lines (`RunViewModel`, `Factory`).
- `main/java/com/atoncode/app/feature/run/RunConfigStore.kt` — 73 lines (`RunConfiguration`, `RunConfigStore`).
- Total 633 lines. All three referenced only from `AtonNavHost.kt:76-77,616-620`.

### core/files/IdeRunConfigManager.kt (387+ lines) — KEEP in E3a
- `IdeRunTargetType` 15-18, `IdeRunConfig` 20-29, `IdeRunLogLine` 31-37,
  `SavedRunConfigDto` 39-47, `SavedRunConfigsFileDto` 49-52, `object IdeRunConfigManager` 59+,
  `RUN_CONFIG_PATH = ".aton/run.json"` 61, `shellQuoteArg` 383-386.
- **`shellQuoteArg` is also used by git-commit paths** → must be replicated in
  `core/files/ShellQuoting.kt` before E3b deletes the manager.
- Manager call sites in `ProjectsViewModel`: 729, 957 (load), 2939 (terminal `cd`),
  3189/3193/3213/3215 (save/reload), 3257 (`buildCommandWithEnv`),
  3691/3695/3738/3741/3743 (`shellQuoteArg` in git commit).

### Navigation — remove in E3a
- `main/.../navigation/Routes.kt`: `RunRoute` 86-87 (after `BrowserRoute` 83-84).
  `initialTerminalDir` in `ProjectBrowserRoute` 18-23 — keep (Terminal is E4).
- `main/.../navigation/AtonNavHost.kt`: import `PlayArrow` 15;
  `feature.run` imports 76-77; rail entry 118 (`nav_run`); `isTabSelected` 140;
  `isTopLevel` 178; `onOpenRun` arg 236; `composable<RunRoute>` 615-623.
- `main/.../navigation/AtonAppDrawer.kt`: import `PlayArrow` 23;
  `onOpenRun` param 68; `drawer_run` item 200-205.

### IDE bottom panel — E3b only (do NOT touch in E3a)
- `feature/projects/IdeWorkspaceBars.kt`:
  - `runConfigLabel` 141, `isRunActive` 142, `onRunClick` 148, `onStopRunClick` 149,
    `onRunConfigChipClick` 150.
  - toolbar run chip Surface 370-425 (`ide_run_config_chip`).
  - `IdeToolWindowBar` RUN item 812-819 (`tool_bar_run`).
  - `IdeBottomToolTab` enum 121-127 (RUN, TERMINAL, PROBLEMS, GIT, ATON).
  - `IdeBottomToolPanel` run params 1226-1238.
  - tab loop RUN label 1333.
  - `IdeBottomToolTab.RUN -> RunToolWindowContent(...)` 1445-1463.
- `feature/projects/IdeBottomPanels.kt`:
  - imports 86-100 (`AnnotatedString`, `SpanStyle`, `LinkAnnotation`, `TextLinkStyles`,
    `buildAnnotatedString`, `TextDecoration`, `IdeRunConfig`, `IdeRunLogLine`, `IdeRunTargetType`).
  - `runOutputUrlRegex` 124.
  - `RunToolWindowContent` 126-450.
  - `annotateRunLineUrls` 452-477 (only used at 425).
  - `TargetBadgeChip` 479-496 (used at 211, 1680 — both inside Run UI).
  - `RunConfigurationsDialog` 1524-1747 (only caller `IdeWorkspaceScreen.kt:1650`).
  - `IdeTerminalApprovalDialog` 1749+ — keep.
- `feature/projects/IdeWorkspaceScreen.kt`:
  - `showRunConfigDialog` 180; `runConfigLabel` 379; `launchSelectedRunConfig` 380-385;
    toolbar args 678-679, 697-699; `IdeBottomToolPanel` args 1160-1175;
    dialog block 1649-1666; quick actions 1513-1520; `IdeTabletToolRail` call 802,
    `rail_run_button` 1739-1747; `isRunActive` param 1685.
  - **Safe fallback already present** 182-192: `runCatching { IdeBottomToolTab.valueOf(raw) }.getOrNull()`.
- `feature/projects/ProjectsViewModel.kt`:
  - state `runConfigs` 500, `selectedRunConfigId` 501, `runOutputLines` 502,
    `isRunActive` 503, `runStartedAtMs` 504, `runExitCode` 505, `runDurationMs` 506;
    `selectedRunConfig` getter 524-525.
  - reset 690-695; loads 729-744, 957-967.
  - jobs: `runExecutionJob` 556, `runTerminalSessionId` 559; cancels 662-665, 3861-3863.
  - funcs: `selectRunConfig` 3163, `addCustomRunConfig` 3166-3205,
    `deleteCustomRunConfig` 3207-3228, `runSelectedConfiguration` 3230-3355,
    `resolvePosixRunWorkingDir` 3358-3363, `appendRunLogLine` 3365-3375,
    `stopActiveRun` 3377-3380, `clearRunOutput` 3382-3384.
- Unused-after-E3b tokens (harmless, clean later): `IdeColors.runChipBg`
  (`IdeWorkspaceBars.kt:373`, `IdeBottomPanels.kt:184`).

### Tests
- `test/java/com/example/IdePhase6Tests.kt:210-241` — `run config manager handles env
  round trip posix quoting and gradle auto configs` → covers only `IdeRunConfigManager` → DELETE in E3b.
- `test/java/com/example/IdeUpgradeTests.kt:797-841` — `run config manager loads saves
  merges auto-detected targets and quotes paths safely` → only `IdeRunConfigManager` → DELETE in E3b.
- Test totals: 275 `@Test` counted 2026-12-12; after E3a +1 (`ShellQuotingTest`) = 276;
  after E3b −2 = 274? No — the 2 Run-config tests were already counted inside the 275,
  so E3b gives **275+1−2 = 274**. Re-count at E3b time before reporting.
- No test references `IdeBottomToolTab`, `ideBottomPanelTab`, `RunRoute`,
  `drawer_run`, `rail_run`, `tool_bar_run`, `ide_run_config_chip` (grep = 0 hits).

## Rules that must survive
- `.aton/run.json` is never deleted from user projects (E3b drops reading only).
- `IdeBottomPanelTab` stored value parsing stays `runCatching` + fallback.
- Do not touch `targetSdk`, `abiFilters`, settings keys, Room DB, Browser, Terminal (E4).
