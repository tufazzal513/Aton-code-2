# PIVOT_AUDIT — v2 STEP 1 (audit only, NO code)

**Date:** 2026-12-12 · **Scope:** `AtonCode/` @ `0d3109ee` (CI: FAIL, `AiCards.kt` import — see ERRORS #11)
**Baseline commit:** `0d3109ee` (S4-E4a) · **Next commit prefix will be** `S2-E1` (v2 Step 2 naming)
**Rule:** this file is analysis only. Nothing was edited. Approval gate = user.

---

## 0. Headline numbers

| Metric | Value | Source of truth |
|---|---|---|
| APK size (last SUCCESSFUL build, S3-E5b, `d39c8cd8`) | **144.6 MB** | CI artifact `aton-code-debug-apk`, run `149980732526` |
| APK size (last pushed, `0d3109ee`) | ~same (native payload unchanged) | CI could not finish (compile failed before packaging) |
| APK payload estimated removable | **≈ 120–130 MB** (PRoot+rootfs+termux bootstrap per ABI) | `fetch-linux-runtime.sh` 324 lines, `fetch-termux-bootstrap.sh` 86 lines, workflow asserts 3 ABIs × (4 PRoot libs + libtermux.so) + 2 rootfs assets + 2 bootstrap assets |
| Estimated APK after Step 2 | **≈ 15–25 MB** | minus native payload, minus xz/commons-compress usage |
| Kotlin files in `main` | **244** | `find java -name '*.kt'` |
| Lines of Kotlin in `main` | **97,966** | same |
| Unit test files | **41** | `app/src/test/java/com/example/*.kt` |
| Unit tests (`@Test`) | **275** | `grep -c @Test` |
| Routes | **21** | `composable<…>` in `AtonNavHost.kt`; 22 `@Serializable` route classes in `Routes.kt` |
| Settings registry entries | **28** | `feature/settings/registry/SettingsRegistry.kt` |
| Settings sections | **5** (`GENERAL`, `AI`, `DEVELOP`, `DATA`, `SYSTEM`) | `SettingsSection.kt` |
| Settings sub-pages | **10** (`GENERAL, APP, AI, DEVELOP, DATA, SYSTEM, TERMINAL, WORKSPACE, GITHUB, STORAGE`) | `SettingsSection.kt` |
| DataStore preference keys | **62** | `UserPreferencesRepository.Keys` (source-parsed by `SettingsRegistryTest`) |
| Room DB version | **10**, 19 tables | `AtonDatabase.kt` |

---

## 1. REMOVAL TARGETS — the old environment (v2 Step 2)

Legend — **Effort:** S = <1 h, M = 1–3 h, L = half-day+ (in this sandbox: "hour" ≈ one push+CI cycle).
**Risk:** LOW = self-contained; MED = shared symbols/other features import it; HIGH = data/manifest/user-visible breakage.

### 1.1 Native runtime & bootstrapped Linux (the big size win)

| # | Item | Path(s) | Lines | Keep / Change / Remove | Effort | Risk |
|---|---|---|---|---|---|---|
| 1 | PRoot + Debian manager | `core/linux/{LinuxEnvironmentManager,LinuxEnvironmentRunner,ProotCommandBuilder,RootfsExtractor}.kt` | 1,022 | **REMOVE** | M | LOW — only 3 importers (`AtonCodeApplication`, `ProotTerminalBackend`, `LinuxEnvironmentSection`) |
| 2 | PRoot terminal backend | `core/terminal/ProotTerminalBackend.kt` | (in 4,438 total) | **REMOVE** | S | LOW |
| 3 | Termux bootstrap installer/resolver | `core/shell/{PrefixProvisioner,PrefixManager,BootstrapResolver,BootstrapAssetVerifier,ShellSetupPlanner}.kt` | (in 2,853) | **REMOVE** | M | MED — `PrefixManager` also feeds `NativePtyTerminalBackend` and `SettingsViewModel` |
| 4 | TermuxRelocation | `core/shell/TermuxRelocation.kt` | (in 2,853) | **REMOVE** | S | LOW — but **45 `aton.codes` string hits depend on it**, see §5 |
| 5 | Native PTY backend (libtermux) | `core/shell/{NativePtyTerminalBackend,PtyShell,LocalPtySession,NativePtyProbe,SelectingTerminalBackend}.kt` | (in 2,853) | **REMOVE** | M | MED — `AtonCodeApplication` wires it as preferred backend |
| 6 | PTY dependency | `gradle/libs.versions.toml` `termuxTerminal = "v0.118.3"` + `app/build.gradle.kts:168` `termux.terminal.emulator` + `settings.gradle.kts` JitPack repo block | — | **REMOVE** | S | LOW |
| 7 | Termux:API bridge + receiver | `core/shell/{AtonApiBridge,AtonApiReceiver}.kt` + **exported receiver in manifest** | (in 2,853) | **REMOVE** | S | MED — exported receiver is a security surface; must remove the manifest entry too |
| 8 | Rootfs archive libs | `app/build.gradle.kts:165-166` (`commons.compress`, `xz`) + `noCompress += "bin"` + `packaging { jniLibs { useLegacyPackaging = true } }` | — | **REMOVE** | S | MED — `useLegacyPackaging` and `extractNativeLibs="true"` exist *only* for exec-from-nativeLibraryDir; removing both is required, and `extractNativeLibs` is in the manifest |
| 9 | CI fetch steps | `.github/workflows/fetch-linux-runtime.sh` (324) + `fetch-termux-bootstrap.sh` (86) + workflow steps 93-112 and asserts 178-274 | 410 + ~100 | **REMOVE** | S | LOW |
| 10 | CI build profile | `BUILD_PROFILE` input (`full` / `arm32-slim`), `abiFilters` block `app/build.gradle.kts:43-48` | — | **REMOVE** (single profile again) | S | LOW — but the workflow `workflow_dispatch` input list must be updated in the same push |
| 11 | `.gitignore` native entries | `app/src/main/jniLibs/`, `app/src/main/assets/linux/` | — | **REMOVE** (comment + entries) | S | LOW |
| 12 | Rootfs/bootstrap assets | `app/src/main/assets/**` — **currently absent from the working tree** (0 files); staged only in CI | 0 local | **REMOVE from CI** (nothing to delete locally) | S | LOW |
| 13 | `targetSdk = 28` rationale | `app/build.gradle.kts:19-30` (long comment) | — | **CHANGE comment only** (value stays 28 until Step 11) | S | LOW — **do not raise targetSdk in Step 2** (v2 §5 Step 11) |

### 1.2 Terminal UI, routes, service

| # | Item | Path(s) | Lines | Keep / Change / Remove | Effort | Risk |
|---|---|---|---|---|---|---|
| 14 | Terminal feature (standalone session) | `feature/terminal/{TerminalScreen,TerminalViewModel,TerminalOutputView,TerminalCommandInput,TerminalHistorySheet,TerminalApprovalDialog}.kt` | 2,200 | **REMOVE** | M | MED — `TerminalApprovalDecision` from `core/terminal` is used by `SessionDetailViewModel`; and `TerminalRoute` is wired in `AtonNavHost.kt:585` |
| 15 | `TerminalForegroundService` | `core/terminal/TerminalForegroundService.kt` + manifest `<service>` (declared) | — | **REMOVE** | S | LOW — **only caller is `feature/terminal/TerminalScreen.kt:105`** (verified: 2 files total); `AgentBackgroundService` is separate and stays |
| 16 | `TerminalRoute` | `Routes.kt:78` + `AtonNavHost.kt:585-603` | — | **REMOVE** | S | LOW — but drawer (`AtonAppDrawer`) has a rail entry pointing at it → must remove that entry too |
| 17 | `RunRoute` + Run screen | `Routes.kt:87`, `AtonNavHost.kt:615-624`, `feature/run/{RunScreen,RunViewModel,RunConfigStore}.kt` | 633 | **REMOVE** | M | MED — `RunConfigStore` reads `.aton/run.json` via `IdeRunConfigManager`; `ProjectsViewModel` + `IdeBottomPanels` also use `IdeRunConfigManager` |
| 18 | `IdeRunConfigManager` | `core/files/IdeRunConfigManager.kt` | (in 4,757) | **CHANGE — decide**: keep the *file* (`.aton/run.json` parsing is harmless and cheap) or remove with the Run screen | S | MED — removing it breaks `ProjectsViewModel` (3,901 lines) + `IdeBottomPanels` + 2 test files (`IdePhase6Tests`, `IdeUpgradeTests`) |
| 19 | `IdeBottomToolTab.RUN` / `.TERMINAL` tabs | `feature/projects/IdeWorkspaceBars.kt:121` enum + 815-860 buttons + 1,322-1,340 switch | — | **REMOVE the two entries** (keep PROBLEMS/GIT/ATON for Step 7 to re-decide) | M | MED — enum is `enum class IdeBottomToolTab(val label: String)` and used in `IdeWorkspaceScreen.kt:177-474` with `IdeBottomToolTab.valueOf(...)` restore-from-prefs (`IDE_BOTTOM_PANEL_TAB`) → a stored value of `RUN`/`TERMINAL` must **fall back to null**, not crash |
| 20 | Terminal settings screens | `feature/settings/{LinuxEnvironmentSection,NativePrefixSection,TerminalBehaviourSection}.kt` + `SettingsTerminalScreen.kt` (129) | 943 | **REMOVE** the first three; **CHANGE** `SettingsTerminalScreen` (it becomes empty) | M | MED — all three are **already dead code** (0 call sites outside their own files — grep-verified), so deleting them is safe |
| 21 | `SettingsSubPage.TERMINAL` | `SettingsSection.kt` enum | — | **REMOVE** | S | MED — 2 registry entries point at it (`dev.terminal`, `dev.linux`); both entries also go |
| 22 | `SettingsTerminalRoute` | `Routes.kt:54`, `AtonNavHost.kt:497-512` | — | **REMOVE** (or repurpose for Step 6 shell settings) | S | LOW |
| 23 | Terminal/Linux settings registry entries | `SettingsRegistry.kt` `dev.terminal` (254-272), `dev.linux` (273-284) | ~30 | **REMOVE** | S | LOW — `SettingsRegistryTest` asserts ~20 legacy search terms; check it doesn't search "proot"/"termux" |
| 24 | Terminal preference keys (7) | `UserPreferencesRepository.Keys`: `TERMINAL_DEFAULT_DIR`, `TERMINAL_TIMEOUT_SEC`, `TERMINAL_LINE_LIMIT`, `TERMINAL_HISTORY_ENABLED`, `TERMINAL_APPROVAL_MODE`, `TERMINAL_AUTO_SCROLL`, `TERMINAL_FONT_SIZE` + `data class` fields 93-99 | ~14 | **KEEP (do not delete)** — v2 §5 Step 2 says never delete stored keys other features use; `command_timeout_seconds` / `auto_approve_commands` (Step 6) overlap. Decision needed. | S | HIGH if deleted (silent pref loss + `SettingsRegistryTest` key-coverage test fails) |
| 25 | Terminal/agent terminal tools | `core/agent/AgentTerminalTools.kt` (7 tools: `terminal_run_command`, `terminal_get_*`, `terminal_stop_process`, `terminal_list_directory`) | ~ | **REMOVE** | M | MED — `AgentToolRegistry` takes `terminalEngine: TerminalEngine?`; `AgentRunManager:68` passes it. `run_command` (Step 6, keep) lives in `WorkspaceAndShellTools.kt` and **does not** use `TerminalEngine` — it calls `ProcessBuilder("/system/bin/sh","-c")` directly (verified `WorkspaceAndShellTools.kt:357-360`) |
| 26 | `TerminalEngine` + core-terminal machinery | `core/terminal/*` except `AndroidShellBackend`, `OutputSanitizer` | ~3,000 | **CHANGE — keep the minimum** (see §2.3) | L | **HIGH** — 21 files import `core.terminal`; `AtonRepository` builds `TerminalEngine`/`TerminalSessionManager`; `TerminalApprovalRequest/Decision` are used by the **agent approval flow** (Step 5/9 core feature) |
| 27 | `terminal_history` Room table + DAO | `Entities.kt:258`, `Daos.kt`, `AtonDatabase.kt` | — | **KEEP table, stop writing** (drop needs migration) or **drop with migration 10→11** | M | MED — 9 files reference it incl. `IdeWorkspace*` |
| 28 | `initialTerminalDir` route arg | `Routes.kt:22`, `ProjectBrowserScreen.kt:14,24`, `IdeWorkspaceScreen.kt:138,211` | — | **REMOVE** | S | LOW |

### 1.3 Tests to delete with the above

| Test file | @Test | Covers | Fate |
|---|---|---|---|
| `LinuxEnvironmentTests.kt` | 14 | `core.linux.*` (ProotCommandBuilder, RootfsExtractor, BindMount, LinuxPaths) | **DELETE** |
| `TermuxRelocationTest.kt` | 7 | `core.shell.TermuxRelocation` | **DELETE** |
| `PrefixProvisionerSymlinkTest.kt` | 5 | `core.shell.PrefixProvisioner` | **DELETE** |
| `NativeShellCoreTest.kt` | 14 | `BootstrapAssetVerifier`, `BootstrapResolver` | **DELETE** |
| `ShellCoreTest.kt` | 24 | `AtonApiBridge`, `ShellSetupPlanner`, `PrefixProvisioner`, `TerminalExtraKeys` (mix of Termux + generic key handling) | **SPLIT** — delete Termux halves, keep generic key/sentinel tests if cheap |
| `Phase6TerminalEngineTest.kt` | 15 | `core.terminal.*` + agent loop + `java.io` shell backend | **KEEP MOST** — it is the only coverage of `AgentLoopController`, `AgentToolExecutor`, `AgentPermissionManager`, and `AndroidShellBackend`; only the `TerminalSessionManager`/`TerminalProcessManager`/`Proot` parts go |
| `IdePhase6Tests.kt` | 8 | `IdeRunConfigManager` (+ editor/theme) | **CHANGE** if `IdeRunConfigManager` is removed |
| `IdeUpgradeTests.kt` | 16 | `IdeRunConfigManager`, `ProjectFileOpsEngine`, tree | **CHANGE** same |
| **Subtotal removable** | **~64 of 275** | | 275 → **~211–230** |

---

## 2. KEEP / CHANGE — the parts v2 builds on

### 2.1 Providers, models, AI loop

| Item | Path | Lines | Verdict | Notes |
|---|---|---|---|---|
| Provider presets | `core/ai/ProviderCatalog.kt` | — | **KEEP** | **18 presets**, ids: `openai, anthropic, gemini, openrouter, groq, deepseek, mistral, xai, together, cerebras, fireworks, perplexity, huggingface, ollama, lmstudio` (+3 aliases) — covers v2 §5 Step 9 "many providers + local models" |
| Adapters | `core/ai/{OpenAiCompatible,Anthropic,Gemini,Ollama}Adapter.kt` + `ProviderAdapterRegistry` | 3,409 total | **KEEP** | streaming + tool calls |
| Key selection / fallback | `ApiKeySelectionManager.kt`, `preferences FALLBACK_ORDER_JSON`, `AUTO_KEY_FALLBACK` | — | **KEEP** | v2 Step 9 "fallback provider and key rotation" already exists |
| Errors | `ProviderErrorClassifier.kt`, `RemoteEndpointValidator.kt` | — | **KEEP** | maps 401/429/quota → v2 Step 9 requirement |
| Agent loop | `core/agent/{AgentLoopController,AgentRunManager,AgentToolExecutor,AgentPromptBuilder,StructuredToolCallParser,AgentModels}.kt` | 6,744 total | **KEEP** | Plan/Build enforced in `AgentToolRegistry.toolsForMode` (`PLAN` filters `isMutating`) — matches v2 Step 9 exactly |
| Plan/Build mode | `domain/model/DomainModels.kt:11-14` | — | **KEEP** | `AgentMode.BUILD` / `PLAN` |

### 2.2 Agent tools present today (33 built-in names, grep-verified)

Files: `AgentInspectionAndAnalysisTools.kt` (15), `AgentMutationTools.kt` (7), `WorkspaceAndShellTools.kt` (4), `AgentTerminalTools.kt` (7), `Phase7AgentTools.kt` (`web_search`, `mcp_*` factory).

| v2 Step | Needed tool | Exists? | Name(s) in code |
|---|---|---|---|
| 5 | list / read / write / create / edit / search / rename / mkdir / delete / stat | **YES (mostly)** | `list_directory`, `list_project_files`, `read_file`, `read_file_range`, `read_multiple_files`, `write_file`, `create_file`, `create_directory`, `replace_text`, `insert_text`, `rename_file`, `delete_file`, `find_text_in_files`, `search_project_files`, `get_file_metadata`, `get_project_structure`, `get_project_info`, `analyze_file`, `inspect_imports`, `find_references`, `detect_possible_errors`, `create_project`, `import_project`, `list_dir_external`, `question` |
| 5 | **move / copy** | **NO** | missing (rename exists, move/copy do not) |
| 5 | **trash (restorable delete)** | **NO** | `delete_file` deletes outright |
| 5 | **snapshot / undo per message** | **NO** | no `snapshot`, `checkpoint`, `revert`, `restore` anywhere (grep: 0 hits) |
| 6 | run command via `/system/bin/sh` | **YES** | `run_command` — direct `ProcessBuilder`, timeout 5..300 s, bounded capture, Plan-mode blocked (`WorkspaceAndShellTools.kt:284-360`) |
| 9 | web search | **YES (built, wired)** | `web_search` via `WebSearchAgentTool` added as a dynamic tool in `AgentRunManager.kt:276-283` when the provider is enabled |
| 9 | MCP tools | **YES (wired)** | `McpAgentTool` per registered remote tool, added in `AgentRunManager.kt:284-289`; 8 files in `core/mcp` |
| 8 | GitHub tools | **YES (63 tools)** | `GitHubToolRegistry.buildToolsForAgentSession(...)` — filtered by account/scope/capability/mode |
| — | terminal_* (7) | to remove | §1.2 #25 |

### 2.3 Permissions / approvals / approvals UI

| Item | Path | Verdict |
|---|---|---|
| Rule engine | `core/agent/AgentPermissionManager.kt` — `PermissionMode`, wildcard keys (`shell, edit, read, webfetch, websearch, mcp, external_directory`), sensitive-file names, MCP overrides, GitHub override | **KEEP** — this is the v2 Step 5/9 safety core |
| Approval UI | `feature/chat/ApprovalDiffDialog.kt`, `feature/github/GitHubApprovalDialog.kt`, `feature/terminal/TerminalApprovalDialog.kt` | **KEEP first two, REMOVE the third** |
| Permission settings | `dev.permissions` registry entry + `PermissionMode` pref | **KEEP** |
| Pending-approval state | `SessionDetailViewModel` + `TerminalApprovalRequest`/`Decision` (in `core/terminal`) | **KEEP symbols, move them** out of `core/terminal` so the package can shrink |

### 2.4 MCP / Skills / Web search / Images / Commands

| Feature | Files | Lines | Verdict |
|---|---|---|---|
| MCP | `core/mcp/*` (9 files), `ai.mcp` registry entry, `McpServersSectionCard` | 1,526 | **KEEP** |
| Skills | `core/skills/*` (7 files), `ai.skills`, `SkillsSectionCard` | 492 | **KEEP** (loads `.aton/skills` and `.claude/skills` — note: the *string* `.claude` appears in UI text at `AiCards.kt:560`; v2 §3 forbids the brand name → **CHANGE string** in Step 4/9) |
| Web search | `core/search/*` (4), `ai.websearch` | 437 | **KEEP** |
| Custom commands | `core/commands/*` (4), `dev.commands` | 245 | **KEEP** |
| Image attachments | `core/ai/ChatImageAttachmentHelper.kt` (5 MB × 4 images, jpeg/png/webp/gif) + `SessionDetailViewModel` state | — | **CHANGE** — helper exists but **no picker was found in `ChatComposer.kt`** (grep: 0 `PickVisualMedia`/`GetContent` in `feature/chat`); need to verify on device / add picker in Step 9 |
| Undo | — | — | **MISSING** → Step 5 |

### 2.5 GitHub integration (largest existing surface)

| Area | Files | Lines | State |
|---|---|---|---|
| Auth (PAT + device flow) | `GitHubAuthManager.kt` (device flow at line 261) | — | **KEEP** |
| Repos / branches / commits / files / PRs / issues / gists / releases | `GitHubRepositoryManager`, `BranchManager`, `CommitManager`, `FileManager`, `PullRequestManager` (13 funs), `IssuesManager`, `GistManager`, `ReleaseManager` | ~5,400 | **KEEP** |
| Actions | `GitHubActionsManager.kt` (221) — `listWorkflows`, `listWorkflowRuns`, `getWorkflowRun`, `listRunJobs`, `getWorkflowRunLogs` (zip→text), `triggerWorkflowDispatch`, `cancelWorkflowRun`, `rerunFailedJobs` | — | **KEEP**, **MISSING: download artifacts** (v2 Step 8 explicitly wants it; grep `artifact` in `core/github` = 0 hits) |
| UI | `feature/github/*` (8 files, 3,706) | — | **KEEP** |
| Agent tools | `GitHubToolRegistry` (63 tools) | — | **KEEP** |
| Secure token storage | `core/security/SecureKeyStore.kt` + `BiometricAuthPromptHelper` | 486 | **KEEP** — v2 Step 10 wants Keystore-backed; **verify** it uses Keystore, not deprecated `EncryptedSharedPreferences` |
| Permissions | `GitHubPermissionManager` + `github_permissions` table | — | **KEEP** |

### 2.6 Files / projects / tree

| Item | Files | Lines | Verdict |
|---|---|---|---|
| Project + file engine | `core/files/*` (10 files: `ProjectFileManager`, `ProjectFileOpsEngine`, `ProjectTreeEngine`, `ProjectSearchEngine`, `ProjectStorageBackend`, `ProjectPathResolver`, `ProjectWorkspaceManager`, `ProjectConfigLoader`, `PathSanitizer`, `GitLightInspector`, `IdeRunConfigManager`) | 4,757 | **KEEP** — but `ProjectStorageBackend` **has no `DocumentFile`/SAF implementation** (grep: 0) → v2 Step 5 requires a `FileSystemProvider` with a SAF implementation; today it is path-based + `custom_saf_workspace_uri` pref used by `ProjectFileManager`/`ProjectsViewModel` |
| Tree UI | `ProjectTreeComponents.kt` (1,732) | — | **KEEP — v2 §1.9/Step 7 explicitly keeps the tree structure as-is** |
| Projects screens | `ProjectsScreen` (893), `IdeWorkspaceScreen` (1,964), `IdeWorkspaceBars` (1,601), `ProjectIdeDialogs` (1,763), `ProjectOperationDialogs` (1,186), `ProjectEditorChrome` (662), `ProjectSubScreens` (400), `ProjectMediaPanes` (420), `IdeBottomPanels` (1,844) | 16,835 | **CHANGE — Step 7** removes the IDE panels (RUN/TERMINAL/PROBLEMS/ATON), keeps tree+editor |
| Storage screen | `feature/storage/*` (999) | — | **KEEP** — this is the All-files / SAF onboarding surface |

### 2.7 Editor / Browser / Settings / Theme

| Item | Files | Lines | Verdict |
|---|---|---|---|
| Editor | `feature/editor/*` (12 files) | 6,771 | **CHANGE in Step 7** — `CodeEditorView` 1,925 with `SyntaxHighlighter` (630), `CodeOutlineParser`, `EditorIntelligence` (1,020), `CodeDiffDialog` (already there for AI diff review) |
| Editor prefs | 10 keys `editor_*` + `project_editor_tabs_json` | — | **KEEP** |
| Browser | `feature/browser/*` (708) — WebView + console + device sizes; address bar still accepts `localhost:8000` and text at line 329 says "open http://127.0.0.1:<port>" | — | **CHANGE in Step 2** — keep the WebView, drop the localhost-dev-server wording/affordances → HTML/Markdown preview (v2 §8) |
| Settings registry + search | `registry/*` (5 files) + `SettingsRegistryTest` (8 tests) | — | **KEEP** — v2 Step 10 builds on it; remove only the terminal/linux entries |
| Theme system | `core/ui/theme/*` (10 files, 1,468) + gallery + `ThemeGuardTest` + `ThemeSystemTest` (9) | — | **KEEP** — v2 Step 4 restyles |
| Hard-coded colour debt | `Color(0x…` **242** occurrences; `Text("…")` **766** | — | **CHANGE in Step 4** (v2 §5 Step 4 "hard-coded colours left") |

---

## 3. Settings: registry vs keys vs screens (what Step 10 inherits)

| Facts | Value |
|---|---|
| Registry entries | 28, over 5 sections |
| **Entries that die with Step 2** | `dev.terminal` (`SettingsSubPage.TERMINAL`), `dev.linux` (`SettingsSubPage.TERMINAL`) → **28 → 26** |
| Sub-pages that die | `TERMINAL` → 10 → 9 |
| Dead-code settings files (0 call sites) | `LinuxEnvironmentSection.kt` (292), `NativePrefixSection.kt` (146), `TerminalBehaviourSection.kt` (231), `AdvancedToolsSectionCard` in `SettingsExtrasComponents.kt` |
| v2 Step 10 target sections | General / AI / **Files & Projects** / **GitHub** / Data & Privacy / System → current 5 sections **do not match**: `DEVELOP` must be split into "Files and Projects" + "GitHub", and a new *Storage access / permission mode / trash* group has no entries yet |
| Key coverage test | `SettingsRegistryTest` parses `UserPreferencesRepository.kt` and asserts 62/62 ownership → **removing any `Keys` entry breaks it** |

---

## 4. What v2 Step 2 must NOT touch (traps found)

1. **`TerminalApprovalRequest` / `TerminalApprovalDecision`** live in `core/terminal` but are used by the **agent approval pipeline** (`AgentModels`, `AgentToolExecutor`, `AgentTerminalTools`, `SessionDetailViewModel`). Move them to `core/agent` (or a neutral package) instead of deleting the package wholesale.
2. **`OutputSanitizer`** (`core/terminal`) is imported by `WorkspaceAndShellTools.kt` — the Step 6 `run_command` tool. Keep it.
3. **`AndroidShellBackend`** is the plain `ProcessBuilder` shell (no PTY) and is what `run_command` conceptually duplicates. Either keep it as the Step 6 engine or delete it after `run_command` absorbs it.
4. **`TerminalEngineConfig`** is built in `AtonCodeApplication:129-137` from 5 terminal prefs and passed into `AtonRepository` → the whole prefs→engine chain must be unwired in one step or the app will not start.
5. **`IDE_BOTTOM_PANEL_TAB`** stores `IdeBottomToolTab.name`; removing `RUN`/`TERMINAL` from the enum makes `valueOf` throw for stored values → must guard (`runCatching`) — today `IdeWorkspaceScreen:186` already uses `runCatching`, keep that pattern.
6. **`targetSdk = 28`** must stay until Step 11; the *comment* changes, not the value.
7. **`aton.codes`** appears 44× in 11 files; several are the Termux relocation targets. Do **not** rewrite them in Step 2 — that is Step 3, after the Termux code is gone (fewer sites).
8. **`phase 7` tools** (`WebSearchAgentTool`, `McpAgentTool`) are in `core/agent/Phase7AgentTools.kt` and wired via `AgentRunManager:276-289` — do **not** delete them under the "Phase 7" name; they are v2 Step 9 features.
9. **`terminal_history`** Room table: dropping it needs a DB migration (v10→v11) and 9 UI files reference it → prefer "keep table, stop writing".
10. **Workflow asserts** (lines 178-274) fail the build if PRoot/bootstrap/libtermux are absent — they must be deleted **in the same push** as the fetch steps, or CI fails with a misleading error.

---

## 5. Removal order proposed for Step 2 (one area per push, each compiles)

| Part | Content | Est. APK effect | Risk |
|---|---|---|---|
| **S2-E1** | Fix ERRORS #11 (`AiCards.kt` `getValue`/`setValue` imports) — restores a green baseline before deleting anything | 0 | LOW |
| **S2-E2** | CI only: delete both fetch scripts + their workflow steps + the 4 assert steps + `BUILD_PROFILE` input; delete `.gitignore` native lines | **−120 MB** (stops shipping runtime) | MED — must be one atomic push |
| **S2-E3** | Delete `feature/run/*`, `Routes.RunRoute`, nav entry, `initialTerminalDir`; decide `IdeRunConfigManager` | −small | MED |
| **S2-E4** | Delete `feature/terminal/*`, `TerminalRoute`, nav entry, `TerminalForegroundService` + manifest `<service>`, drawer rail entry | −2,200 LOC | MED |
| **S2-E5** | Delete dead settings files (`LinuxEnvironmentSection`, `NativePrefixSection`, `TerminalBehaviourSection`), `SettingsTerminalScreen` + route, registry `dev.terminal`/`dev.linux`, `SettingsSubPage.TERMINAL` | −800 LOC | LOW |
| **S2-E6** | Unwire the runtime: `AtonCodeApplication` (linuxEnvironment/prefixManager/backends), delete `core/linux/*`, `core/shell/*` (keep nothing), drop the 3 Gradle deps + JitPack repo + `useLegacyPackaging` + `extractNativeLibs` + `noCompress` | −2,900 LOC | HIGH |
| **S2-E7** | Extract `TerminalApproval{Request,Decision}` (+`OutputSanitizer`) to a neutral package, then delete `core/terminal/*` except what Step 6 keeps; drop `AgentTerminalTools` (7 tools) | −3,000 LOC | HIGH |
| **S2-E8** | Delete the 4 dead test files, trim `ShellCoreTest`, trim `Phase6TerminalEngineTest`; Browser → preview wording | −64 tests | MED |
| **S2-E9** | Report APK before/after + full grep proof | — | LOW |

**Effort total:** ~9 pushes ≈ 9–12 CI cycles. **Steps 2's "app opens and chat works" can only be verified by the user on a device.**

---

## 6. Test inventory per area (275 total)

| Area | Files | @Test | Fate |
|---|---|---|---|
| Termux / PRoot / native PTY / shell | 6 (`LinuxEnvironmentTests`, `TermuxRelocationTest`, `PrefixProvisionerSymlinkTest`, `NativeShellCoreTest`, `ShellCoreTest`, `Phase6TerminalEngineTest`) | **79** | 64 delete, 15 keep (agent loop + `AndroidShellBackend`) |
| Agent loop / tools / permissions | 2 (`Phase5AgentEngineTest`, `Phase6TerminalEngineTest`) + `ChatAgentUpgradeTest` | 44 | keep |
| Chat / sessions | 3 (`Phase4ChatEngineTest`, `ChatAgentUpgradeTest`, `SessionDetailSafetyAndCrashFixTest`) | 22 | keep |
| Providers / models / keys | 4 (`Phase3ProviderEngineTest`, `ModelSelectionHelperTest`, `AiResponseLanguageTest`, `ProviderBackupKeysTest`) | 22 | keep |
| Files / editor / IDE | 6 (`Phase2ProjectSystemTest`, `IdePhase6Tests`, `IdeUpgradeTests`, `ProjectConfigLoadingTest`, `ProjectPathResolverTest`, `WorkspaceImportAndChatGroupingTest`) | 46 | keep, 2 adapt |
| GitHub | 9 (`Phase8*`) | 38 | keep |
| Phase 7 runtimes (MCP, skills, web search, commands, background) | 5 | 19 | keep |
| Theme | 2 | 10 | keep |
| Settings registry | 1 | 8 | keep (must stay green after registry edits) |
| Core/example/hardening | 4 | 13 | keep |
| **Total** | **41** | **275** | **→ ~211 after Step 2** |

---

## 7. Honest limits of this audit

1. **No build, no test run** in this sandbox (no JDK/Gradle/SDK). Every "compiles" claim in §5 is a *plan*, not evidence; only CI proves it.
2. **APK-size numbers** are derived from the last successful artifact (144.6 MB) and the payload the workflow asserts; the exact post-removal size cannot be measured here.
3. **`assets/` and `jniLibs/` are not in the working tree** (gitignored, CI-staged) ⇒ nothing to delete locally; the deletion is purely in the workflow.
4. **Runtime behaviour (app opens, chat works, terminal gone without crash)** is **NOT TESTED** and must be checked by the user with the CI APK.
5. **Undo/checkpoint, move/copy tools, trash, SAF provider, artifact download** are confirmed **absent** by grep — but "absent" here means "no matching symbol/string", not a proof of no other implementation.

---

## 8. Open questions for the user (max 3)

1. **`IdeRunConfigManager`** — delete it with the Run screen (also edits `ProjectsViewModel`, `IdeBottomPanels`, 2 tests), or keep `.aton/run.json` support as a plain file feature?
2. **Terminal preference keys (7) + `terminal_history` table** — keep stored (safe, some keys overlap Step 6's shell settings) or migrate away with a DB bump?
3. **`core/terminal` scope** — approve splitting it into "keep for Step 6/agent" (`AndroidShellBackend`, `OutputSanitizer`, `TerminalApproval{Request,Decision}`) vs "delete now" (PTY, session manager, process manager, history repo)?

---

**Status: audit complete, awaiting approval. No code was changed.**
