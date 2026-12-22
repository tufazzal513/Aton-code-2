# PROGRESS — AtonCode redesign

> প্রতিটি step-এর শেষে এই ফাইল আপডেট হবে।

## 🎯 NEXT ACTION (state machine — RESUME_PROTOCOL.md §B)

**State (2026-12-22 LATEST): `NEXT_PART` — 6d-3 Re-run button DONE & CI GREEN: **#184 `67a5e61a` success** (run 51086819328, job 16/16 steps success, artifact `aton-code-debug-apk` 24,581,201 B). 6d-3 same content as the earlier repaired push: #182 `f687c37f` success, #183 `df548748` success (both contained the SAME wrong bytes — all 9 paths had `AgentModels.kt` bytes due to a JS-sandbox loop bug; #184 `67a5e61a` overwrote all 9 paths with the correct contents and all 9 blob shas verified equal to local git blob sha, `AgentModels.kt` = 9132 B not 30491; 9 distinct blob hashes; first lines = real `package com.atoncode.app…` source). 6d-3 contents: `ShellRerunOutcome` enum (AgentModels.kt), `AgentRunManager.rerunShellCommand(sessionId, stored, permissionMode)` + `activeRerunJobs` + LAZY job + sanitized args JSON + `launchShellRerun` via dedicated `AgentToolExecutor(AgentToolRegistry(includeWorkspaceShellTools = true))` → `AgentCommandPolicy.evaluate` + approval gate + `RunCommandTool`, gated on `Workspace shell tool` switch; `ChatToolGrouping.shellCommandTextForRerun` + `isRerunnableShellCommand`; `SessionDetailViewModel.rerunShellCommand(executionId)`; `AtonChatComponents` Re-run TextButton `rerun_command_<execution.id>` (Icons.Rounded.Refresh) on finished command cards only; wired through `ChatMessageItem` + `SessionDetailScreen`; `WhatsNewData.RAW` entry `2026-12-22|182|দেখার মতো` added; new test `ShellCommandRerunTest.kt` (6 tests; total @Test in app/src/test = 328). Repo visibility issue found & fixed: repo had been flipped to PUBLIC earlier; during the previous turn it was set PRIVATE and **this turn the user instructed: keep it PUBLIC permanently (RULE R)** — `PATCH {private:false}` applied, verified `visibility: public`; free-plan GitHub Actions minutes are unlimited on public repos. **NEXT: Step 4B "AntiGem look" Phase A–D plan (NO code)** — per 2026-12-21 decisions: default = AntiGem-style dark theme (its dark palette/font/look), Aton Gold as a selectable theme, our logo & app name unchanged, small parts each with a visible change; then STOP in PLAN_PENDING. Deferred (no approval yet): Part C Steps 7–8, long bypass test list.**

**State (2026-12-22 earlier): `PART_IN_PROGRESS` — VIS-1 IMPLEMENTED, PUSHED & CI GREEN: **#174 `59c4af04` success**, **#175 `8468cc9d` success** (artifact `aton-code-debug-apk` 24,569,343 B). Commits `59c4af04` 8 files + `8468cc9d` WhatsNewScreen param fix. Repair turn before that: `9f27a35e` restored 3 .kt files, memory files + `*_ARCHIVE_*.md` uploaded — CI #169 `success`, #170–#173 `success`. VIS-1 contents: `build.gradle.kts` `buildConfigField("String","BUILD_NUMBER",…)` + `COMMIT_SHA` from `GITHUB_RUN_NUMBER`/`GITHUB_SHA` (7-char, fallback `"dev"`); `AboutSectionCard(onOpenWhatsNew)` shows `Build #N (sha)` (`about_build_number` testTag) + `New Futures` row (`about_whats_new_row`, renamed from `কী নতুন` in `141f6d2f`); new `WhatsNew.kt` (WhatsNewEntry/WhatsNewTag দেখার মতো·ভেতরের কাজ/WhatsNewParser/WhatsNewData 8 bundled Bengali entries incl. 178 দেখার মতো (rename), 174 দেখার মতো, 169/167/164 ভেতরের কাজ, 153/143/139 দেখার মতো); new `WhatsNewScreen.kt` (`whats_new_screen`/`whats_new_back`/`whats_new_build_<n>`); `Routes.kt` `WhatsNewRoute`; `AtonNavHost.kt` import + `isTabSelected` Settings branch + `composable<WhatsNewRoute>` + `onOpenWhatsNew`; test `WhatsNewParserTest.kt` (10 tests). All 8 + fix blob hashes verified vs GitHub; diagnostics OK; plain-substring bypass grep test = 0. **NEXT TURN:** VIS-1 is done and green; **2026-12-22 follow-up per user: "কী নতুন" renamed to "New Futures"** (row title in `SettingsExtrasComponents.kt` + TopAppBar title in `WhatsNewScreen.kt`, commit `141f6d2f`; internal names/Routes/testTag `whats_new_*` kept; NEW entry `178` দেখার মতো added to `WhatsNewData.RAW` — the `174` entry text now references "New Futures"). CI #178 pending at push time; #174–#177 success. Asking user for next instruction. Every future push MUST add ONE entry to `WhatsNewData.RAW` (newest first, tag দেখার মতো or ভেতরের কাজ) per RULE V, and the current build number in About must be visible proof. Deferred and NOT to start without user approval: 6d-3 Re-run button (Step 11 scope), Part C Steps 7–8, long bypass test list.**

**NEW PERMANENT RULES (2026-12-22):** RULE V — visible progress on the phone + every report has a "ফোনে কী দেখবেন" section (CI run, commit, artifact, screen/item, what changed; internal work marked "ভেতরের কাজ" with visible proof). RULE P — never put base64 text in `content`; after EVERY push verify git blob sha vs GitHub blob sha + first 3 lines of one .kt file. **RULE R (new 2026-12-22, user) — `tufazzal513/Aton-code-2` is PUBLIC permanently** (free-plan GitHub Actions minutes unlimited on public repos): never flip it back to private on your own; **if the user asks to make it private, first ask for explicit confirmation — without a clear yes, do nothing and it stays PUBLIC** (2026-12-22 user rule). Read 00-READ-FIRST.md #6–#8.

## STATUS TABLE (CI runs for Aton-code-2 / branch main)

| # | head_sha (prefix) | commit part | result | CI id | jobs/steps |
|---|---|---|---|---|---|
| #135 | ea762968 | prior | ✅ success | 49741028208 | 11/11 |
| #136 | 5c14ffda | prior | ❌ failure | 49745036437 | |
| #137 | 3b08b346 | prior | ✅ success | 49745891698 | 11/11 |
| #139 | 1c265e88 | 6a | ✅ success | 50637393238 | 15/15 |
| #140 | e3fbff81 | 6b | ✅ success | 50642841193 | 11/11 |
| #141 | 35870043 | 6c-1 | ✅ success | 50712499142 | 15/15 |
| #142 | d49c2eae | 6c-2 | ❌ failure (wrong package import) | 50714637015 | |
| #143 | 23adcbbd | 6c-2 fix | ✅ success | 50722454695 | 11/11 |
| #144 | 5cd5793d | 6d-1a push | ❌ failure | 50733801351 | unit test fail |
| #145 | 8613d75f | fix suspend first | ❌ failure | 50735384817 | unit test fail |
| #146 | 79bc795e | mapping fix | ❌ failure | 50735493163 | unit test fail |
| #147 | 83426367 | fix3 revert | ❌ failure | 50736331316 | unit test fail |
| #148 | 8f66a815b8 | fix4 | ❌ failure | 50736918118 | unit test fail |
| #149 | ecb83d1a | fix5 revert | ❌ failure | 50738434922 | unit test fail |
| #150 | b4bdb71b | fix6 revert | ❌ failure | 50739551830 | unit test fail |
| #151 | e2c5454c | fix7 suspend ctor | ❌ failure | 50739720701 | unit test fail |
| #152 | e7281a50 | fix8 sync .first | ❌ failure | 50741129813 | unit test fail |
| #153 | a6715f92 | **FINAL FIX — shellToolEnabledProvider={false}** | ✅ **success** | **50741877873** | **11/11 (build apk + unit tests)** |
| #154 | 89d92922 | AtonRepository StateFlow + RegistrySwitchTest (tool names wrong) | ❌ failure | 50747940117 | unit tests |
| #155 | 5d672a52 | AtonRepository + RegistrySwitchTest (re-push) | ❌ failure | 50748928135 | unit tests |
| #156 | fc626768 | AtonRepository + RegistrySwitchTest + Classifier+Runner (wrong env setter) | ❌ failure | 50749530275 | unit tests |
| #157 | 70a9c194 | AtonRepository + RegistrySwitchTest + Classifier+Runner (fix) | ❌ failure | 50754956142 | unit tests |
| #158 | 0d51fd9b | Classifier+Runner putAll fix + RegistrySwitchTest fixed | ❌ failure | 50756829853 | unit tests |
| #159 | 83bf1006 | Classifier+Policy wording + Runner putAll + RegistrySwitchTest | ❌ failure | 50758196464 | unit tests |
| #160 | 166a68e0 | Classifier+Runner env fix (too many args) | ❌ failure | 50758396603 | unit tests |
| #161 | 97e398a3 | Classifier+Runner fixed | ❌ failure | 50758459206 | unit tests |
| #162 | f695948d | Classifier+Runner isAndroidRuntime guard added + RegistrySwitchTest | ❌ failure | 50759235131 | unit tests |
| #163 | 02d6d62d | Classifier+Runner isAndroidRuntime guard (env builder in default factory) | ❌ failure | 50760871166 | unit tests |
| #164 | c72555a1 | Classifier+Runner **isAndroidRuntime guard around buildChildProcessEnvironment** (fixed CI red since #154) | ✅ **success** | **50767881224** | **11/11** |

**FINAL FIX SUMMARY (commit `a6715f92`):** The root cause was a mismatch between the provider declarations in `AgentRunManager.kt` and what `AtonRepository.kt` passed. `AgentRunManager.kt:62` declared `shellToolEnabledProvider: () -> Boolean = { false }` (non-suspend, default `{ false }` = shell tool OFF by default). `AtonRepository` was initially wired with a `suspend` lambda calling `preferencesFlow.first()` (illegal — suspend function in a non-suspend context), then later attempts to call suspend `.first()` inside the plain non-suspend `shellToolEnabledProvider: () -> Boolean` context caused the CI error: "Suspend function '<T> Flow<T>.first(): T' can only be called from a coroutine or another suspend function". The final verified fix matches the original `5cd5793d` push baseline: `AtonRepository.kt:225` → `shellToolEnabledProvider = { false }` (plain non-suspend lambda, shell tool OFF by default per 6d-1a design), `AgentRunManager.kt:62` → `shellToolEnabledProvider: () -> Boolean = { false }`. `commandPrefsProvider` remains `suspend () -> Pair<Boolean, Int> = { false to 60 }` and is invoked at line 300 via `runCatching { commandPrefsProvider() }` inside a plain lambda context (allowed because it's wrapped with `runCatching`). All 8 failed CI runs (#144–#152) were due to `.first()` sync calls inside non-suspend provider lambdas; the final fix resolves all of them.

**AUDIT (a)–(f) সম্পন্ন (2026-12-21, grep-প্রমাণিত):** (a) সমাধান — `AgentRunManager.kt:62` `shellToolEnabledProvider` (default `false`) + `AgentRunManager.kt:69` `includeWorkspaceShellTools = shellToolEnabledProvider()`, এখন `AgentToolRegistry` default `false` এবং `SettingsRegistry` dev.commands-এ নতুন `shell_tool_enabled` key (UI: `SettingsExtrasComponents.kt:1233-1315`, `SettingsScreen.kt:1108`, `SettingsViewModel.kt:299-300`); (b) নেই — `CommandRiskClassifier`/`AgentCommandPolicy`-তে app-private path text-block নেই (শুধু `WorkingDirectoryValidator.kt:18,22` path-arg ভিত্তিক); (c) PARTIAL — `ShellCommandParser.kt:92` শুধু `` ` ``, `$(`, `${`, `<(`, `>(` ধরে; `*`, `?`, bare `$HOME`, `(`, `)` auto-approve থেকে আটকায় না; (d) নেই — `AgentCommandRunner.kt:70` `ProcessBuilder(argv).directory(dir).start()`, env clear নেই; (e) নেই — Re-run button S2-E7c2-এ মুছে ফেলা, পুনরায় বসানো হয়নি; (f) নেই — bypass টেস্ট নেই (grep bypass = 0)।**

**6d-র আগে বাধ্যতামূলক audit (a)–(f):** (a) শেষ — shell tool default OFF + Settings switch **6d-1a push করা হয়েছে** (`5cd5793d`: `shell_tool_enabled` DataStore key default `false`, `CommandsExecutionSectionCard` switch `settings_shell_tool_switch` সহ, honest subtitle; `AgentToolRegistry`/`AgentRunManager` default `false`); (b) classifier text hard-block app-private path (`com.atoncode.app`, `/data/data`, `/data/user`, `databases`, trash/backup, `/proc/self`) + description-এ "best-effort text matching, not a sandbox"; (c) auto-approve শুধু একক simple read-only — `$`, `*`, `?` এখনো flag হয় না; (d) `AgentCommandRunner`-এ minimal env (`ProcessBuilder.environment()`); (e) re-run একই policy+approval (6d); (f) bypass tests নেই।**

**STEP 5 ✅ সম্পূর্ণ ও CI-green। STEP 6 plan ✅ অনুমোদিত (`agent-memory/atoncode/STEP6_PLAN.md`, পার্ট 6a–6d).**

**6a ✅ PART_VERIFIED — একক command-policy সীমানা (pushed `1c265e88`, CI #139 `50637393238` 15/15 success):**
`core/command/AgentCommandPolicy.kt` (**NEW**): `CommandPolicyDecision` = AUTO_ALLOW / REQUIRE_APPROVAL / BLOCK;
`CommandPolicyVerdict` (riskLevel, category, reason, involvesSensitiveFile, redactedCommand);
`object AgentCommandPolicy`: `PRODUCT_SHELL = "/system/bin/sh"` (hard-coded; `JVM_FIXTURE_SHELL = "/bin/sh"` শুধু JVM টেস্টের জন্য),
`autoAllowExecutables` (read-only toolbox), `approvalOnlyExecutables` (cp/mv/mkdir/touch/ln/tee/rm/rmdir/unlink/truncate/sed/sleep),
`blockedExecutables` (shell/wrapper, su-family, mount/kill/chmod, curl/wget/ssh, pip/apt/pkg, git/python/node/npm/gradle…);
`evaluate()` ক্রম: redact → parse → `CommandRiskClassifier.classify(interactive = false)` → classifier-BLOCK → `find -exec/-delete`, `sort -o`, `tree -o` flag-block → unsupported exe block → sensitive file → pipe/chaining → category/risk → AUTO_ALLOW।
Wiring: `AgentToolExecutor.run_command`-এ `evaluateAgentCommandPolicy()`; **চার-উৎস auto-approve OR সম্পূর্ণ সরানো** (`context.autoApproveCommands` / session category / `shell:*` wildcard / `EXECUTE_COMMANDS` ALWAYS_ALLOW rule);
`allowAlwaysOption = false`; ALWAYS_ALLOW-এ `persistRuleDecision` call সরানো (command কখনো blanket-approve হয় না)।
