# DECISIONS — AtonCode redesign

> প্রতিটি সিদ্ধান্ত তারিখসহ। নতুন সিদ্ধান্ত নিচে যোগ করো।

| তারিখ | সিদ্ধান্ত | কারণ / উৎস |
|---|---|---|
| 2026-12-10 | Master prompt মেমোরিতে রাখা হবে `memories/atoncode/` | memories folder = `/storage/emulated/0/ClosedCodeProject/memories/` |
| 2026-12-10 | applicationId `aton.codes` (১০ অক্ষর) ও `targetSdk = 28` অপরিবর্তিত থাকবে | Termux path relocation + exec অনুমতির জন্য বাধ্যতামূলক |
| 2026-12-10 | AntiGem থেকে কোনো কোড/স্ট্রিং/অ্যাসেট কপি করা হবে না; শুধু behaviour ও hex রঙ পুনরায় ব্যবহার | AntiGem GPLv3 |
| 2026-12-10 | Release build, git push/pull/commit/stash — কখনো নয় | Golden rule 6 |
| 2026-12-10 | পদক্ষেপ একটার পর একটা; প্রতিটির আগে analyze→plan→risks→STOP | Golden rule 1–3 |
| 2026-12-11 | **Step 2 gallery** = Settings → App → Appearance-এর ভেতরে নতুন full-screen sub-page | user: "1/সুপারিশ" |
| 2026-12-11 | **Migration** = পুরনো API compat রেখে ধীরে migrate (`LocalAtonColors`/`AtonSemanticColors` অটুট) | user: "2/সুপারিশ" |
| 2026-12-11 | **Dark primary** = `#6B76F5` (AntiGem-এর `#5865F2` contrast FAIL করত) | user: "3/সুপারিশ" |
| 2026-12-11 | **লাইসেন্স নোট (user-নির্দেশ):** সাধারণ/নজরে না-পড়া অংশ, স্ক্রিন layout, UI গঠন, theme মান কপি করা যাবে; পুরো ফাইল-দর-ফাইল কোড কপি বা অ্যাসেট কপি নয়। ব্যক্তিগত ব্যবহার, Play Store-এ publish নয়। **তবু GPLv3 দায় user-এর** — DECISIONS-এ লিখিত। | user message 2026-12-11 |
| 2026-12-11 | **Push workflow (user-নির্দেশ):** কাজ শেষ হলে/APK লাগলে `github.com/tufazzal513/Aton-code-2` (branch `main`)-এ push; APK GitHub Actions-এ বিল্ড হয় (`workflow_dispatch` + push→main)। MASTER_PROMPT §2.6-এর "never push" এই workflow-এর জন্য override। | user message 2026-12-11 |
| 2026-12-11 | **Edit tool-এর ~2 KB/line cap এড়াতে** push হয় base64 batch দিয়ে `github_put_files` ব্যবহার করে (b64 ফাইল একাধিক লাইনে রাখতে হবে, নইলে read কেটে যায়)। | এই সেশনের পরিবেশ-সীমা |
| 2026-12-11 | **Syntax palette theme-following** — seed-এর accent (primary/tertiary/success/warning/info) থেকে derive, hard-coded নয়; `ensureContrast` ≥ `AA_TEXT`। | bug #2/#3 (ERRORS.md) |
| 2026-12-11 | **ThemeGuard allow-list** = ১০ ফাইল (theme definitions + brand/legacy ANSI); বাকি কোডে `Color(0x…)` নিষিদ্ধ, test enforce করে। | STEP2_PLAN §C ঝুঁকি; `ThemeGuardTest.kt` |
| 2026-12-21 | **`gradle.properties` কখনো push করব না** — lokal কপি AndroidIDE-generated; remote-এর Gradle config ভিন্ন। | blob-SHA diff vs remote |

## Step 3 — App shell / navigation / main screens (2026-12-11, user-approved)

| তারিখ | সিদ্ধান্ত | কারণ / উৎস |
|---|---|---|
| 2026-12-11 | **Start destination = আসল Chat screen** (নতুন বা শেষ chat + input bar), sessions-তালিকা নয় | user decision #1 |
| 2026-12-11 | **ফোনের bottom bar = ৩টি tab: Chat · Projects · Settings** | user decision #1 |
| 2026-12-11 | **Terminal · Browser · Run শুধু drawer-এ** — bottom bar-এ duplicate নয় | user decision #1 |
| 2026-12-11 | **Step 3-এ functional-lite Browser + Run** (route + basic UI)। গভীর কাজ Step 5 (Browser) ও Step 7 (Run) | user decision #2 |
| 2026-12-11 | **`TerminalScreen.kt` route করা হবে, তবে আগে IDE bottom-panel terminal sessions/engine-এর সাথে conflict যাচাই করে user-কে জানাতে হবে** | user decision #3 |
| 2026-12-11 | **≥600dp-এ drawer বন্ধ ⇒ Rail-এ Terminal/Browser/Run-এর access দিতে হবে** (item বা "More" entry) | user decision #4 |
| 2026-12-11 | **GAP_REPORT.md সংশোধন:** Search আসলে **নেই-এমন নয়** — `SessionsScreen`-এ search+filter+FAB আছে (audit ভুল ছিল) | user decision #5 |
| 2026-12-11 | **Standalone Terminal = নিজের একক session** `id = "standalone"`, `projectId = null`, `makeActive = false` ⇒ global `activeSessionId` কখনো বদলায় না, IDE bottom panel অক্ষত | user decision #3 + #6; `TerminalSessionManager.STANDALONE_SESSION_ID` |
| 2026-12-11 | IDE-র default-session খোঁজায় `"standalone"` id বাদ (`getOrCreateDefaultSession` filter) ⇒ দুটো path কখনো একই session ভাগ করে না | E5b; দুটি আলাদা consumer-এর মধ্যে সংঘর্ষ প্রতিরোধ |
| 2026-12-11 | `TerminalViewModel`-এ `standalone: Boolean = false` (default = পুরনো behaviour) ⇒ IDE-র সব call-site অপরিবর্তিত | E5b; backward compatible |
| 2026-12-11 | **`activeSessionFlow` = `engine.sessions` list-driven** (আগে `activeSessionId.flatMapLatest`) ⇒ standalone-ও non-active session-এর snapshot পায় | E5b; `activeSessionId`-নির্ভরতা সরানো |
| 2026-12-11 | **Rail-extra ট্যাব = ৪টি** (Sessions · Terminal · Browser · Run); ফোনে bottom bar ৩টি ⇒ duplicate নেই | user decision #4, E4b |
| 2026-12-11 | **দুই-স্তরের কম্পাইল-**নিয়ম: প্রতিটি Phase E ভাগের শেষে CI চেক করে পরের ভাগে যাওয়া (user-নির্দেশ: "small parts, each must compile") | user message 2026-12-11 |

### Step 3 approval
| তারিখ | সিদ্ধান্ত | কারণ / উৎস |
|---|---|---|
| 2026-12-11 | **Step 3 অনুমোদিত — "Step 3 approved by user after device test"** | user message 2026-12-11 (ডিভাইসে APK চালিয়ে যাচাইয়ের পর) |

### Step 4 approval — Settings (structure + search), 2026-12-11

| # | সিদ্ধান্ত | উৎস |
|---|---|---|
| 1 | **৫টি section approved**: General · AI · Develop · Data · System + entry mapping হুবহু Phase B-এর মতো। **Auto-approve + Permission rules একসাথে Develop-এ থাকে।** | user answer #1 |
| 2 | **Home = (a) ৫টি section card** (collapsible group বাদ)। **`pendingScrollSection` status-strip ট্যাপ বাঁচাতে হবে** — এখন সেটি matching section/sub-page খুলবে। মানে: Phase E-র চেকলিস্টে বাধ্যতামূলক আইটেম। | user answer #2 |
| 3 | **Dead path সংযোগ E6-তে, একবারে একটি**; প্রতিটির পরে CI। wiring-এর আগে যাচাই করতে হবে ওটা অন্য পথে ইতিমধ্যে reachable নয় (একই সেটিং দুই জায়গায় নয়)। **কোনোটা wire না করে বাদ দিলে জানাতে হবে।** | user answer #3 |
| 4 | **Corrupt-prefs protection**: `dataStore.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }` — **শুধু IOException**, আর কিছু নয়। | user answer #4 |
| 5 | **Registry text = string resources**, যদি UI localized হয় (Phase E-তে যাচাই করে জানাতে হবে); registry resource `@StringRes id` রাখবে ⇒ JVM-টেস্টযোগ্য থাকে। | user answer #5 |
| 6 | **Search index = নাম + keyword only** (title, summary, keywords)। **সেটিং-এর VALUE কখনো index হবে না** — API key, token, path, URI, model-id কিছুই নয়। | user answer #6 |
| 7 | **E3/E4 = shell (sed/head/tail) দিয়ে line-range কেটে move**, হাতে retype নয়; কোনো logic/নাম বদল নয়। **E4 = ৪টি আলাদা push, প্রতি push-এ এক ফাইল।** | user answer #7 |
| 8 | **৬২টি key-ই index হবে + `focusKey`** (registry-তে entry ids ছাড়াও key-level focus target)। | user answer #8 (আমার প্রস্তাব অনুমোদিত) |

### Step 4 — E3 পরবর্তী সিদ্ধান্ত (2026-12-12)

| # | সিদ্ধান্ত | উৎস |
|---|---|---|
| 9 | **State-hoist refactor এখনই হবে না।** `AGENT`, `WEB_SEARCH`, `MCP`, `PERMISSIONS`, `BACKGROUND_TASKS` branch এবং provider/skill/command/fallback sheet-গুলো `SettingsScreen.kt`-এ **যেখানে আছে সেখানেই থাকবে**। E6-তে ওগুলো connect করার সময় **প্রতিটির state নিজের sub-page বা wrapper composable-এর ভিতরে** থাকবে — `SettingsScreen` থেকে বাইরে hoist করা হবে না। ফলে `SettingsScreen`-এর ১৬টি `remember` ফ্ল্যাগ ভাঙতে হবে না, এবং "no logic change" নিয়মও রক্ষা পায়। | user decision (E3 রিপোর্টের পর) |

## PIVOT v2 — MASTER_PROMPT v2 (2026-12-12, user-provided, authoritative)

> MASTER_PROMPT v2 পুরনো v1-কে **REPLACE** করেছে। v1 archival: `memories/atoncode/MASTER_PROMPT_v1_ARCHIVED.md`।
> নিচের ১১টি সিদ্ধান্ত v2 §1 থেকে হুবহু (final; user-এর)।

| # | সিদ্ধান্ত (v2 §1) | প্রভাব |
|---|---|---|
| 1 | **No Termux-like environment inside the app.** Remove it. | Step 2-এ Termux bootstrap/native terminal সরানো |
| 2 | **No APK build and no APK run/test/error-fix system inside the app.** Low-end/mid-range ফোন টার্গেট। পুরনো Step 6 + 7 বাতিল। | old Step 6/7 CANCELLED |
| 3 | **No dependency on the Termux app.** অ্যাপ নিজে থেকেই কাজ করবে। | Termux app নির্ভরতা শেষ |
| 4 | **Package name → `com.atoncode.app`** (applicationId **ও** namespace)। | Step 3; নতুন install = আলাদা অ্যাপ, পুরনো data carry-over হবে না |
| 5 | **New main focus:** normal AI conversation + code writing app (Clozed Code-এর মতো function): real project files-এ কাজ করা agent, bring-your-own API keys + many providers, Plan mode ও Build mode, web search, MCP servers, skills, image attachments, permission prompts, undo। | পণ্যের মূল কেন্দ্রবিন্দু |
| 6 | **Strong GitHub integration:** connect, import/clone, push, pull/sync, download, এবং GitHub Actions। | Step 8 |
| 7 | **Full file power:** ফোনের storage জুড়ে folder/file access; যেকোনো folder-এ project; create/rename/move/delete file ও folder; code লেখা। | Step 5 |
| 8 | **Look:** clean, minimal, Claude / AI Studio-এর মতো (v2 §5 Step 4)। | Step 4 |
| 9 | **Code editor:** হালকা ও ভালো editor-এ rebuild (Android-Studio-style editor সরানো)। পাশের **file/folder tree আগের organised গঠন ঠিক রাখবে**। | Step 7; tree structure অপরিবর্তিত |
| 10 | **Distribution:** এখন Play Store plan নেই, পরে হতে পারে। এখন সরাসরি APK sharing, তবে design Play-ready রাখা (v2 §6)। | Build/distribution |
| 11 | **Shell commands:** AI ফোনের নিজের `/system/bin/sh` দিয়ে native shell command চালাতে পারবে — optional tool, approval-সহ। কোনো bundled Linux, apt বা downloaded binary নয়। | Step 6 |

### PIVOT v2 — golden rule / memory reminder (v2 §2–§4)

- একবারে একটি step; প্রতিটি step: analyze → plan → risks → questions (max 3) → STOP → "continue" → implement → verify → report → STOP। Plan approval-র আগে কোনো code নয়।
- SMALL PARTS (প্রতিটি compile হয়), max 2 parts/turn, memory update আগে, max 2 CI checks/turn (নাহলে `CI pending: <run id>`)।
- Existing enum/constant/function/parameter নাম ব্যবহারের আগে **grep-verified**; self-review-তে types, default params, imports, nullability, experimental opt-ins।
- Reference app: Clozed Code (function), Claude + AI Studio (look), AntiGem (old)। শুধু idea/layout/behavior; code/strings/icons/images/logos/brand নাম কপি নয়। AntiGem GPLv3 → কোনো কোড কপি নয়। UI-তে "Claude", "AI Studio", "Google", "Clozed Code", "AntiGem" নাম/লোগো নিষিদ্ধ। নতুন third-party library-র license আগে যাচাই; GPL/AGPL নয়; LGPL কেবল approval-সহ।

## PIVOT v2 STEP 1 approval + STEP 2 decisions (2026-12-12, user)

> **Audit (`PIVOT_AUDIT.md`) APPROVED.** STEP 2 (Cleanup) শুরু। user-এর ৩টি সিদ্ধান্ত + extra rules:

| # | সিদ্ধান্ত | প্রভাব |
|---|---|---|
| S2-1 | **`IdeRunConfigManager` = Run screen-সাথে REMOVE।** `ProjectsViewModel`, `IdeBottomPanels` এবং ২টি test (`IdePhase6Tests`, `IdeUpgradeTests`) update করতে হবে। **ব্যবহারকারীর project-এর `.aton/run.json` ফাইল কখনো disk থেকে মুছবেন না** — শুধু app-এর code path সরবে। | S2-E3 |
| S2-2 | **৭টি `terminal_*` pref key + `terminal_history` table = KEEP।** কোনো **DB version bump নয়**; Room entity ও DAO অপরিবর্তিত। শুধু **code comment-এ deprecated** mark। সত্যিকারের removal পরে **Step 10-এ migration-সহ**। | S2-E6/E7 টাচ করবে না |
| S2-3 | **`core/terminal` split:** KEEP `AndroidShellBackend`, `OutputSanitizer`, `TerminalApproval{Request,Decision}` → নতুন neutral package-এ সরাতে হবে (নাম report-এ প্রস্তাব করব, যেমন `core/command`) + import update। REMOVE: PTY, session/process manager, history repository। | S2-E7 (HIGH risk) |

### STEP 2 extra rules (user)

- CI artifact নাম **`aton-code-debug-apk`** এবং সব signing/upload step **অপরিবর্তিত**। শুধু removed runtime-এর **fetch** ও **assert** step মুছবে।
- `abiFilters` **তখনই মুছব যখন কোনো native lib থাকবে না** (dependencies আগে check)।
- `IDE_BOTTOM_PANEL_TAB` parsing safe থাকবে: stored `RUN`/`TERMINAL` মান **crash করবে না** (`runCatching` + fallback)।
- **`targetSdk` ছোঁব না** (Step 11)। **Package rename নয়** (Step 3)।
- Final Step 2 report-এ প্রতিটি deleted test file/class list করে confirm করব যে প্রতিটি শুধু removed code-ই cover করত (275 → প্রায় 211)।
- এই turn-এ শুধু **S2-E1 + S2-E2**।

## S2-E3 (2026-12-12, user) — Run screen removal

- **টার্গেট:** `feature/run/*` (RunScreen, RunViewModel, RunConfigStore), `RunRoute` + composable, drawer-এর "Run" quick link + `>=600dp` rail-এর "Run" entry (বাকি item-গুলোর `nav_*`/`rail_*` test tag **অপরিবর্তিত**), `IdeRunConfigManager` + `RunConfigurationsDialog` (শুধু Run ব্যবহার করে)।
- **Update:** `ProjectsViewModel`, `IdeBottomPanels`, এবং `IdeRunConfigManager` ব্যবহারকারী **২টি test** — প্রতিটির জন্য বলতে হবে delete না edit।
- **IDE bottom panel:** RUN tab যাবে; stored `RUN`/`TERMINAL` মান **crash করবে না** — `runCatching -> null` fallback **থাকবে**, এবং তার **unit test** থাকবে/যোগ হবে।
- **`.aton/run.json` কখনো disk থেকে মছব না** — শুধু পড়া বন্ধ।
- **Browser screen, Terminal screen/route (S2-E4), settings keys, Room DB — ছোঁব না।**
- Push-এর আগে প্রতিটি removed symbol-এর grep proof; একবার push; সর্বোচ্চ ২টি CI check।

## S2-E5 (2026-12-13) — decision S2-2 resolved: option (ঘ)

- **Context:** S2-2 রেখেছিল ৭টি `terminal_*` pref key KEEP করতে, কিন্তু সেগুলোর registry
  owner entry (`dev.terminal`) S2-E5-এ মুছে যাচ্ছিল, তাই `SettingsRegistryTest`-এর
  key-ownership গার্ড ভাঙত (62 declared vs 55 owned)।
- **সিদ্ধান্ত (ঘ):** hidden/deprecated registry entry **নয়** — বরং test deliberately adjust।
  `retiredPreferenceKeys` (৭টি key) যোগ, assertion = `declared.size == owned.size + retired.size`,
  plus (a) প্রতিটি retired key এখনও stored কি না, (b) কোনো retired key আবার owned হয়নি।
- **কারণ:** Settings search-এ Terminal/Linux-এর কোনো সারি থাকবে না (user requirement), অথচ
  drift-guard শক্ত থাকবে; ভবিষ্যতে একটি key remove করা explicit, reviewable পরিবর্তন হবে।
- **অতিরিক্ত (reportable):** `SettingsSection.DEVELOP` summary/icon neutral করা হয়েছে
  ("Terminal, Linux" বাদ; icon `terminal`→`code`) এবং `dev.commands` icon `terminal`→`code`,
  যাতে মৃত `terminal` icon mapping মুছে ফেলা যায়।

## S2-E7c2 answers (2026-12-15) — user-confirmed, applied in `36f3242e`
**প্রশ্ন ছিল ৩টি; উত্তর এসেছে এই ক্রমে:**

1. **AgentRunManager unwire কতটুকু?** → **(a) approved**: শুধু `AgentRunManager.terminalEngine`
   প্যারাম + `stopProcessesForAgentSession` কল বাদ; `AtonRepository.terminalEngine` **প্রপার্টি
   E7d পর্যন্ত থাকবে**।
   **শর্ত (standing):** `terminal_*` টুলগুলো এখনো **রেজিস্টার্ড কোডে আছে কিন্তু engine পায় না** —
   তাই **E7d অবশ্যই E7c2-এর ঠিক পরের part**; মাঝে অন্য কোনো part ঢোকানো যাবে না।
   PROGRESS.md NEXT ACTION-এ লিপিবদ্ধ।
2. **`rerunShellCommand` কী হবে?** → **(a)** re-run বাটন + `rerunShellCommand` **সম্পূর্ণ বাদ**।
   PROGRESS.md-এ **FUTURE / DEFERRED** তালিকা যোগ করে সেখানে লিখতে হবে:
   `"re-run button: restore in Step 6 using the safe shell path"`।
   **শর্ত:** পুরোনো chat session-এর DB-তে removed `terminal_*` টুলের tool call আছে — chat UI যেন
   unknown/removed নামে crash না করে (generic card)। টেস্ট না থাকলে **যোগ করতে হবে**।
   → E7c2-তে shell card-এর জন্য যোগ করা হয়েছে (`ChatUnknownToolNameTest`, ৪ টেস্ট); E7d-তে সব
   removed টুলের জন্য আবার যাচাই করতে হবে।
3. **GitHub push পথ কি সত্যিই API-only?** → **confirmed (verified first)**:
   `GitHubCommitManager.pushWorkspaceChangesToGitHub` → `commitAndPushMultiFile`, ১০০% REST
   (Git Database API)। `terminalEngine`/`executeCommand`/`sendInput`/`sessionManager`/
   `processManager`/`git add`/`git commit`/`git push`/`Runtime.getRuntime`/`ProcessBuilder`/`shell`
   — সবই **০ hit**। E7c2-তে এই ক্লাস **ছোঁয়া হয়নি**; রিপোর্টে ক্লাস+ফাংশনের নাম উল্লেখ করা হয়েছে।

## S2-E7 split (2026-12-14) — user-approved (a) + 5 rules
- **প্রশ্ন ছিল:** `core/terminal` split + `AgentTerminalTools` ডিলিট এক push-এ হবে, না টুকরো?
- **সিদ্ধান্ত (user approved):** option **(a)** — E7 ভাগ হবে **E7a · E7b · E7c1 · E7c2 · E7d**, প্রতিটি এক push,
  প্রতিটি নিজে-compile করে। ইতিমধ্যে E7a ✅ `ae404549`, E7b ✅ `79786cb0`, E7c1 ✅ `3fac39ce`+fix `37dccd96`।
- **user-এর ৫ শর্ত (standing):**
  1. E7a/E7b must **MOVE, not copy** — git mv semantics, main+test উভয়ে import আপডেট, টেস্ট ক্লাসের সাথে সরানো। ✅
  2. E7c1: TERMINAL tab + ১৪ callback **স্থায়ীভাবে** বাদ; `initialTerminalDir`, টার্মিনাল প্যানেল, stored-tab fallback **এন্ট্রি** বাদ — কিন্তু **`IdeBottomPanelTabs.parse` fallback রাখতে হবে** যাতে 저장된 `TERMINAL` crash না করে। ✅
  3. E7c2: engine-নির্ভর git add/commit/push পথ বাদ (`ProjectsViewModel`), `SessionDetailViewModel.rerunShellCommand`, `AgentRunManager`-এ `terminalEngine` unwire। **Agent-এর API-ভিত্তিক GitHub tools ছোঁয়া যাবে না।** Git Step 8-এ পুনর্নির্মিত হবে।
  4. E7d: `core/terminal/*` + `AgentTerminalTools.kt` ডিলিট; বাদ-পড়া টুলের প্রতিটি উল্লেখ আপডেট (registry counts, agent system prompt, tool descriptions, skills/custom-command text, string resources, tool-count/name asserting tests)। `run_command`, `OutputSanitizer`, `TerminalApproval*`, `CommandRiskLevel`/`PermissionDecision` থাকবে।
  5. `Phase6TerminalEngineTest` (−15 tests): টিকে-থাকা ক্লাস (`CommandRiskClassifier`, `WorkingDirectoryValidator`, `ShellCommandParser`, `OutputSanitizer`) কভার করা টেস্ট চিহ্নিত করে **রাখা/সরানো**, তারপর বাকি ডিলিট।
- **E7c1-এ করা reportable সিদ্ধান্ত:** (i) `feature/terminal/` (২ ফাইল) ডিলিট — `grep` ০ caller, প্যানেল/ডায়ালগ সরানোর পরে সম্পূর্ণ orphan। (ii) "Open in Terminal" মেনু/শীট এন্ট্রি **নতুন বাটন যোগ না করে** বিদ্যমান `onRevealInFilesApp`/`Browse Files`-এ ম্যাপ করা হয়েছে (ডুপ্লিকেট UI এড়াতে)। (iii) `ProjectTreeComponents`-এর `Icons.Rounded.Terminal` **রাখা** — ওটা `TreeFileCategory.SCRIPT`-এর ফাইল-টাইপ আইকন, ট্যাব নয়। (iv) `ProjectsViewModel`-এ local-git স্টাব (`stageAndCommitLocalGit`/`stageAndCommitSelectedGit`) **ইচ্ছাকৃতভাবে রাখা** — E7c2-তে বাদ হবে।

## S2-E6e (2026-12-13) — `abiFilters`/BUILD_PROFILE পুরোপুরি বাদ, JitPack বাদ
- **প্রশ্ন ছিল:** `abiFilters` + ওয়ার্কফ্লোর `BUILD_PROFILE` (`full` / `arm32-slim`) রাখা হবে কী?
  ওটা কেবল PRoot/Termux payload-এর আকার কমাতে ছিল; payload এখন নেই।
- **সিদ্ধান্ত:** দুটোই বাদ। প্রমাণ: রিপোতে `jniLibs/` ডিরেক্টরি নেই, কোনো `*.so` নেই, ক্যাটালগে
  আর কোনো native-lib dependency নেই (Realm/SQLCipher কিছুই না) ⇒ ABI filter-এর কোনো consumer নেই।
  ওয়ার্কফ্লোতে `build_profile` dispatch input + `BUILD_PROFILE` env সরানো হয়েছে, বাকি সব step অপরিবর্তিত।
- **ফল (reportable):** APK আর slim হবে না — তিন ABI-র ডিফল্ট আকারে ফিরবে (আগে slim ছিল শুধু
  ডাউনলোড-ট্রাঙ্কেশন এড়াতে)। CI artifact নাম `aton-code-debug-apk` অপরিবর্তিত।
- **JitPack বাদ:** `settings.gradle.kts`-এ ওটা একমাত্র `com.github.termux.*` গ্রুপের জন্য ছিল;
  `google()`/`mavenCentral()` যথেষ্ট।
- **Manifest:** `android:extractNativeLibs="true"` বাদ (legacy packaging-এর সঙ্গী ছিল);
  `.gitignore` থেকে `app/src/main/jniLibs/` + `app/src/main/assets/linux/` বাদ।
178:
## §S2-E7d — user-approved decisions + implementation choices (2026-12-15, `aa9dde40`)

**User answers (E7d):**
1. E7d এখনই শুরু; STEP 3 (`Apps/`) Step 2 শেষ হলে।
2. Hoisted test ফাইলের নাম `Phase6CommandSafetyTest.kt` — ঠিক আছে; এতে কেবল **টিকে-থাকা**
   ক্লাসের moved টেস্ট থাকবে, content **অপরিবর্তিত**, এবং পাস করতে হবে।
3. `terminal_run_command` history-card টেস্ট **রাখতে হবে** — টুল না থাকলেও পুরোনো row
   render হতে হবে; নামেই বোঝা যাবে "removed tool name still renders" (`stored terminal_run_command
   rows still render as command cards` — গৃহীত)।
4. `run_command` + `OutputSanitizer` **অস্পর্শিত** থাকবে, টেস্ট পাস করতে হবে; AI-কে removed
   tool সম্পর্কে কিছুই বলা যাবে না (main+test+res, এক নাম এক grep); permission rules/auto-approve
   পরিষ্কার; `terminal_*` preference keys ও `terminal_history` টেবিল **রাখতে হবে** (S2-2)।

**Implementation choices:**
- **`isAlwaysAllowPermitted` → `CommandRiskClassifier`** (option (a))। কারণ এটি কেবল
  `CommandClassification` পড়ে, কোনো manager state নয় — তাই hoisted test 06/06b হুবহু অপরিবর্তিত
  রাখা যায় (শুধু qualifier বদল)। বিকল্প (b) = assertion ফেলে দেওয়া, যা user-এর "content
  unchanged" শর্ত ভাঙত।
- **Tool counts (চূড়ান্ত):** inspection 15 + mutation 7 + workspace/shell 4 = **26** যখন
  `includeWorkspaceShellTools = true`; **22** যখন false (ডিফল্ট)। আগের কাগজে-লেখা "22/29" এর
  ২৯ এসেছিল ৭টি `terminal_*` টুল যোগ করে — সেগুলো এখন নেই। `Phase5AgentEngineTest` L221/230
  (22) ও L227 (15) **অপরিবর্তিত** এবং সঠিক; কোনো টেস্ট ২৯ assert করত না।
- **`AgentRunManager` L543-546 name set অপরিবর্তিত রাখা হয়েছে** (`terminal_run_command`,
  `run_terminal_command`, `run_shell_command`, `github_pull_sync`)। এটি শুধু live-event filter;
  AI-কে দেখানো হয় না, কোনো tool declare করে না, খরচ নেই — আর পুরোনো history event এলে
  ভেঙে যায় না। `ChatToolGrouping` + `AtonChatComponents`-ও একই কারণে keep।
- **`appFilesDir` / `appCacheDir` ctor params সরানো হয়েছে** `AtonRepository` থেকে (শুধু
  `TerminalEngine` ব্যবহার করত)। `java.io.File` import থাকে (২০+ অন্যান্য ব্যবহার)।
- **`terminalHistory` / `clearTerminalHistory` / `deleteTerminalSessionHistory` passthrough
  সরানো হয়েছে** — `TerminalHistoryRepository` ছাড়া অস্তিত্বহীন; কোনো UI caller ছিল না।
  DB টেবিল + DAO (S2-2) অটুট, তাই ভবিষ্যতে সরাসরি DAO দিয়ে ফেরা যাবে।
- **Test delta: 224 → 215** (−15 `Phase6TerminalEngineTest`, +6 `Phase6CommandSafetyTest`:
  ৩টি hoisted verbatim + ৩টি নতুন sanitizer/redactor)। প্রতিটি deleted টেস্টের কারণ: টেস্ট করা
  ক্লাস (`TerminalEngine`, `TerminalSessionManager`, `TerminalProcessManager`, `TerminalEvent`,
  `TerminalAnsiParser`, `TerminalHistoryRepository`, ANSI parser, realtime stream) আর নেই।
## §S2-E8 — v2 STEP 3: package rename `aton.codes` → `com.atoncode.app` (2026-12-15)

- **সিদ্ধান্ত: `applicationId` + `namespace` দুটোই `com.atoncode.app`।** `namespace` আগে ছিল
  `com.example` (কোডের প্রকৃত প্যাকেজের সঙ্গে মিলত না, কিন্তু `R`/`BuildConfig` ওখানেই তৈরি হত),
  `applicationId` ছিল `aton.codes`। একটি rename-এ নামকরণ একরকম করা হলো — ভবিষ্যতে নতুন কোনো
  ফাইল import ভুল প্যাকেজে যাওয়ার সুযোগ নেই।
- **কেন `MainActivity` নতুন ফাইলে লেখা হলো, `git mv`-এর বদলে:** এখানে git নেই (শুধু GitHub REST API)।
  তাই পুরনো path-এ `sha:` delete + নতুন path-এ normal blob add — Git নিজে rename শনাক্ত করে নেয়।
- **`R`/`BuildConfig` imports:** `android.nonTransitiveRClass=true` ও `buildConfig=true` থাকায় এরা
  এখন শুধু `com.atoncode.app`-এ journey generate হয়; তাই যে ৭টি main ফাইল ও ২টি টেস্ট `R.*`/
  `BuildConfig.*` ব্যবহার করে সেগুলোতে explicit import যোগ করা হয়েছে। `R` ব্যবহারকারী প্রতিটি ফাইল
  আলাদা grep-এ যাচাই করা হয়েছে (R.string/R.drawable/R.font/R.mipmap/R.xml/R.style/R.id/R.color/R.raw/R.anim)।
- **টেস্ট প্যাকেজ ইচ্ছাকৃতভাবে `com.example`-এ রাখা হয়েছে।** ৪০টি টেস্ট ফাইল `package com.example`
  বহন করে — এটি কেবল টেস্ট প্যাকেজের নাম, app-এর identity নয়। ৩৮টি টেস্ট namespace-agnostic (pure JVM);
  বাকি ২টিতে নতুন import যোগ করে সমস্যা মেটানো হয়েছে। ৪০টি ফাইল সরানো/rename করার ঝুঁকি (২১৫টি টেস্ট,
  large diff, প্রমাণ ছাড়া পরিবর্তন) নেওয়া হয়নি — v2 spec-এও টেস্ট প্যাকেজ rename চাওয়া হয়নি।
- **অপরিবর্তিত রাখা হয়েছে (ইচ্ছাকৃত):** Room DB ফাইল নাম `aton_code.db`, DataStore নাম
  `aton_preferences` (v2 STEP 3 spec স্পষ্টভাবে দুটোই ধরে রাখতে বলেছে); `signingConfigs`,
  `targetSdk = 28`, `minSdk = 26`, CI artifact `aton-code-debug-apk`। `schemas/com.atoncode.app.core.database.AtonDatabase/`
  আগে থেকেই সঠিক ছিল — তাই **কোনো DB migration লাগেনি**। ⚠️ তবুও **নতুন install-এ পুরোনো
  `aton.codes` ডেটা আসবে না** (দেখুন পরের বুলেট) — `aton_code.db` নাম রাখা শুধু নিজের APK-এর schema
  stability-এর জন্য, এটা `aton.codes` থেকে migration করে না।
- **⚠️ ব্যবহারকারীর জন্য গুরুত্বপূর্ণ:** `applicationId` বদলানো মানে ফোনে এটি **নতুন অ্যাপ**। আগের
  `aton.codes` install-এর সেটিংস, API key, প্রোভাইডার, চ্যাট, প্রজেক্ট — কিছুই স্বয়ংক্রিয়ভাবে আসবে না।
  **Migration path:** Settings → providers backup export/import ইতিমধ্যেই আছে
  (`SettingsViewModel.buildProvidersBackupJson` L723 / `importProvidersBackupJson` L733 →
  `AtonRepository.buildProvidersBackupJson` L1713 / `importProvidersBackupJsonWithSummary` L1736)।
  key সহ/ছাড়া দুটো mode আছে। চ্যাট ও প্রজেক্টের জন্য কোনো export নেই (ভবিষ্যতে দরকার হলে আলাদা part)।
- **`ProjectWorkspaceManager.kt` L500–516 ছোঁয়া হয়নি:** ওখানে `com.example.app` হলো ইউজারের জন্য
  generate করা sample scaffold template-এর ভেতরের টেক্সট — আমাদের package নয়।

## §S4-E1b — Material You optional রাখা (STEP 4 part 1b, `82aa459c`)

- **ডিফল্ট OFF, key `dynamic_theme_enabled`।** কারণ: v2 STEP 4 স্পষ্টভাবে বলেছে Material You
  ঐচ্ছিক; ব্যবহারকারী প্রথম চালু করলেই অ্যাপের নিজস্ব teal পরিচয় হারাবে — সেটি চাওয়া হয়নি।
- **শুধু Material `ColorScheme` বদলায়, `LocalAtonTokens` নয়।** কারণ: ১০৬টি `LocalAtonColors`
  কল-সাইট ও editor/code প্যালেট টোকেন-ভিত্তিক; wallpaper থেকে আসা রঙ syntax highlighting
  অপাঠযোগ্য করে দিতে পারে। টোকেন অপরিবর্তিত রাখলে ফিচারটি নিরাপদে ফেরানো যায়।
- **Android 12-এর নিচে row লুকানো (disable নয়)।** কারণ: যে কন্ট্রোল কাজই করতে পারে না তা দেখানো
  ব্যবহারকারীকে বিভ্রান্ত করে; `supportsMaterialYou()` একই সত্য `Theme.kt`-এ প্রকাশ করে।
- **API ভাঙা এড়াতে দুটি নতুন প্যারামিটারই trailing + default** (`AtonCodeTheme(materialYou=false)`,
  `AppearanceSectionCard(materialYouEnabled=false, onMaterialYouChange={})`)। ফলে ভবিষ্যতের প্রিভিউ/টেস্ট
  কল-সাইট ভাঙবে না।
- **`dynamicDarkColorScheme` Unit-test করা হয়নি** — real Android `Context` লাগে; তাই গার্ড হিসেবে
  শুধু ডিফল্ট-off ও টোকেন-স্বাধীনতা টেস্ট করা হয়েছে (220 `@Test`)।

## §S4-E1a — theme palette swap (STEP 4 part 1a, `e46b8a3d`)

- **থিমের `id` বদলানো হয়নি, শুধু `name` ও রঙ।** `aton_dark`/`aton_light` id অপরিবর্তিত রাখার কারণ:
  DataStore key `active_theme_id` এবং `ThemeManager.seedId()` beide id-ভিত্তিক; id বদলালে ব্যবহারকারীর
  সক্রিয় থিম নির্বাচন নিঃশব্দে `default`-এ পড়ে যেত এবং custom theme-এর `delete/duplicate` ম্যাচিং ভাঙত।
- **`text.muted` এখন secondary থেকে background-এর দিকে 18% মেশানো** (`hover()` বাদ)। কারণ: পুরনো
  `hover()` dark-এ টেক্সটকে *উজ্জ্বল* করত, ফলে muted (8.54) secondary (6.63)-এর চেয়ে বেশি কনট্রাস্ট পেত —
  নামের অর্থের বিপরীত। `ensureContrast` ফ্লোর এখনও AA (4.5), তাই খারাপ custom seed-ও পড়া যাবে।
- **`EditorColorScheme.ATON_DARK`-এর enum নাম অপরিবর্তিত**, শুধু লেবেল `"ATON Dark"` → `"Aton Dark"`।
  কারণ: enum নাম `IdeColors.forScheme`/`IdePhase6Tests`-এ ব্যবহৃত; লেবেল শুধু UI টেক্সট।
- **ফন্ট প্রতিস্থাপন করা হয়নি।** Inter ও JetBrains Mono দুটোই static Regular (weight 400) single file;
  `Type.kt` Medium/SemiBold/Bold চায় — Compose synthetic bold করবে। নতুন weight ফাইল যোগ করলে APK
  ~৫০–১০০ KB বাড়ত, কিন্তু v2 spec-এ তা চাওয়া নেই; তাই শুধু লাইসেন্স ক্রেডিট যোগ করা হয়েছে।
  **সিদ্ধান্ত:** ইচ্ছাকৃতভাবে synthetic bold মেনে নেওয়া (variable font নয়, তাই ওজন-নির্বাচন অসম্ভব)।
- **`AtonTypeScale` যোগ করা হয়েছে কিন্তু সব typography এখনো এর উপর পুরোপুরি নির্ভর নয়** — শুধু
  headlineLarge/bodyLarge/bodySmall পুনঃসংযোগ করা হয়েছে; বাকিগুলো (title/heading/label) এখনো
  শুধু `AtonTypeScale` ডিক্লেয়ার করা হয়েছে অংশ 5-এ প্রয়োগ হবে)।** এতে করে এই পার্টে diff ছোট থাকে
  এবং প্রতিটি intermediate State compile করে।
- **Bengali glyph fallback এখনো যাচাই করা হয়নি** — Inter-এ বাংলা নেই; পার্ট 2-এ chat টেক্সট ও
  input field-এ `FontFamily` fallback-যোগ্য কিনা যাচাই করে checklist পূরণ হবে।
- **Material You এখনো যোগ হয়নি** — পার্ট 1b-তে `dynamic_theme_enabled` (ডিফল্ট false) +
  `dynamicColorScheme`। এই পার্টে কোনো Material You কোড নেই, তাই `ThemeGuardTest` অপরিবর্তিত।

## §S4-E2 — chat screen on the token tree (STEP 4 part 2, `f9ef7bb9`)

- **`LocalAtonColors` (deprecated compat) কখনোই সরানো হয়নি** — চ্যাট স্ক্রিন শুধু *সেটির ব্যবহার*
  বাদ দিয়ে `LocalAtonTokens`-এ গেছে। কারণ: `LocalAtonColors`/`AtonSemanticColors` এখনো ৩০+ ফাইলে
  ব্যবহৃত; পুরো leap-টা পার্ট 6-এ (STEP4_PLAN §B4.6)। এই পার্টে `Theme.kt`-এর নেট পরিবর্তন প্রায় শূন্য।
- **`AtonLegibleMonoFontFamily` = `JetBrainsMonoFontFamily` (একই মান), শুধু নামকরণ।** কারণ: ভ্যালু
  বদলালে editor/syntax ইমেজ বদলে যেত এবং APK বাড়ত। অভিপ্রায় — Bengali/Devanagari গ্লিফ JetBrains
  Mono-তে নেই, Android নিজের fallback চেইন দিয়ে দেবে; alias নামটি সেটাকে ডকুমেন্টেড সিদ্ধান্ত করে
  (পরের কেউ যেন `FontFamily.Monospace` বসিয়ে সব কোড-ব্লক আমূল বদলে না দেয়)। **editor/IDE ফাইল
  ইচ্ছাকৃতভাবে `JetBrainsMonoFontFamily`-এই রাখা হয়েছে** (কোড strict mono থাকবে)।
- **`semanticColorsOf()` যোগ করে বাদ দেওয়া হয়েছে** — অন্তত প্রথমে ভাবা হয়েছিল token→semantic
  আ্যাডাপ্টার; কিন্তু ব্যবহারকারী-প্রান্ত আসলে সরাসরি টোকেন চায়, তাই dead code থাকবে না।
- **নতুন গার্ড টেস্ট চ্যাট সারফেসের জন্য (+1, deletion নয়)** — `userBubble/thinking/input` জোড়াগুলো
  `ThemeDerive`-এ computed, হাতে-নির্বাচিত নয়; তাই seed বদলালে অটোমেটিক ধরা পড়বে।
- **danger: চ্যাট ফাইলে `MaterialTheme.colorScheme.*` কিছু ঘর এখনো রয়ে গেছে** (যেমন assistant
  বাবল/কার্ডের `surface`) — সেগুলো `materialColorScheme()` থেকে টোকেন-থেকেই আসে, তাই ইচ্ছাকৃত রাখা
  হয়েছে (ভাঙবে না); সম্পূর্ণ রূপান্তর পার্ট 5–6-এ।

## §S4-LOGO-a — logo resources (2026-12-15, `0a63f2a9`)

| তারিখ | সিদ্ধান্ত | কারণ / উৎস |
|---|---|---|
| 2026-12-15 | **লোগো সোর্স = `AtonCode logo/res/` ও `store/`, সরাসরি** (wrapper `aton_logo_assets/` নেই) | user নিশ্চিত করেছেন 2026-12-15 |
| 2026-12-15 | **`atoncode-glow-512.svg` ও `Download/aton_logo_assets.zip` ব্যবহার করা হবে না** | SVG আসলে raster PNG + solid black bg (vector নয়), ZIP অপ্রয়োজনীয় |
| 2026-12-15 | **পুরনো vector launcher drawable ডিলিট, monochrome-সহ adaptive icon গ্রহণ** | পুরনো `#0B0E13`+নীল `</>` vector; নতুনটি ব্র্যান্ড লোগো, Android 13 themed icon-ও পাবে |
| 2026-12-15 | **নোটিফিকেশন আইকন = `ic_stat_aton` (সাদা-স্বচ্ছ), রঙিন লোগো নয়** | Android status bar-এ রঙিন আইকন সাদা silhouette-এ কাটা পড়ে; সাদা-স্বচ্ছ স্পেক-সম্মত |
| 2026-12-15 | **`values-v31` আলাদা করা হয়নি** — `Theme.SplashScreen` attribute `values/`-এই কাজ করে | `androidx.core:core-splashscreen` library নিজেই pre-31 compat করে; `targetSdk` বাড়াতে হবে না |
| 2026-12-15 | **splash background `#FF000000` (নতুন key `aton_splash_background`), পুরনো `aton_background_dark` ছোঁয়া হয়নি** | লোগো আর্ট কালো; অন্য স্ক্রিনের রঙ অপরিবর্তিত রাখতে আলাদা colour key |
| 2026-12-15 | **থিম রঙ/accent এই পার্টে বদলানো হয়নি** (গোল্ড-ব্ল্যাক লোগো বনাম teal accent সংঘাত প্রশ্ন হিসেবে user-কে) | user-নির্দেশ: রঙ বদলানো নিষেধ |

## §4-ACCENT — teal → gold-amber (2026-12-15, `68701cf4`)

**সিদ্ধান্ত: accent teal থেকে gold-amber-এ বদলানো হয়েছে, কারণ ব্যবহারকারীর লোগো সোনালি-কালো।**
ইউজার নিজেই 2026-12-15-এ এই সিদ্ধান্ত দিয়েছেন (4-LOGO-a-র পরেই, 4-LOGO-b-র আগে)।

| তারিখ | সিদ্ধান্ত | কারণ / উৎস |
|---|---|---|
| 2026-12-15 | **Light accent `#945E00`**, onAccent `#FFFFFF` | JS-গণনা: 5.44 (AA ✅); accent/bg 5.17 |
| 2026-12-15 | **Dark accent `#F4C97A`**, onAccent `#1A1408` | JS-গণনা: 11.75; accent/bg 11.63 |
| 2026-12-15 | **Neutral সিড (bg/surface/card/variant/text) অপরিবর্তিত** | শুধু accent family বদলানোর নির্দেশ |
| 2026-12-15 | **`warning` → light `#A83A00` / dark `#FF9A62` (hue 21)** | পুরনো warning (`#8A5A00` hue 39 / `#E8B44A` hue 40) নতুন gold accent-এর (hue 38–39) সাথে প্রায় একই hue — বিভ্রান্তিকর। hue 21 accent-ও নয়, danger (hue 0–3)-ও নয় |
| 2026-12-15 | **পুরনো teal → `info`** (light `#2F6F6A`, dark `#5FB8AE`) | teal সরিয়ে ফেলা নয়, re-role; আগের info (`#1A6B8A`/`#5CC8E8`) নীল ছিল — লোগোর সাথে বেমানান |
| 2026-12-15 | **`secondary` টোন accent-পরিবারের দিকে টানা**: light `#7A5A2E`, dark `#BFA07A` | teal-যুগের secondary (`#3F5A56`/`#7BA9A0`) এখন একমাত্র teal অবশিষ্ট থাকত; 5.99 / 7.35 ratio ✅ |
| 2026-12-15 | **status কখনো শুধু রঙে নয় — আইকন + টেক্সট লেবেল** | WCAG 1.4.1 (colour alone নয়) |
| 2026-12-15 | **`ThemeSystemTest` ইচ্ছাকৃত আপডেট + নতুন গার্ড** (221→223 নয়, 222→223) | দেখুন VERIFY §4-ACCENT |
| 2026-12-15 | **লোগো ফাইল এই পার্টে ছোঁয়া হয়নি** | user-নির্দেশ |
| 2026-12-15 | **`Color.kt`-এর ৩৪টি legacy const অপরিবর্তিত** (AtonPrimaryBlue, AtonTealBanner* সহ), ব্যবহার শূন্য | পার্ট 6-এ পরিষ্কার হবে (STEP4_PLAN §B4.6); এই পার্টের diff ছোট রাখতে |

### §S4-LOGO-b — in-app logo placement (2026-12-15, commit `a5e8fe01`)

| তারিখ | সিদ্ধান্ত | কারণ |
|---|---|---|
| 2026-12-15 | **drawer header-এ 32dp, About কার্ডে 56dp, empty state-এ 64dp** | user-নির্দেশ; 32dp আইকন-সাইজ, 56dp tile-সাইজ, 64dp hero-সাইজ |
| 2026-12-15 | **একটি shared `AtonLogoImage(size)` helper** (`core/ui/components/AtonButtons.kt`) | তিন call site-এ light/dark বাছ ও `contentDescription` একই রাখতে; ভবিষ্যতে এক জায়গায় বদলানো যাবে |
| 2026-12-15 | **light→`aton_logo_tile`, dark→`aton_logo_transparent`**, helper-এ সিদ্ধান্ত | silver master হালকা surface-এ মিলিয়ে যায় (প্রায় সাদা); tile সব surface-এ পড়া যায় — user-এর নিয়ম |
| 2026-12-15 | **`LocalAtonTokens.current.isDark`** দিয়ে থিম বাছা (Material `contentColor` নয়) | call site-গুলো প্লেইন surface-এ; token-ই source of truth (4-ACCENT-এর পর এটি gold-পরিবারে) |
| 2026-12-15 | **`ContentScale.Fit`, কোনো tint/colour-filter নয়** | user-এর স্পষ্ট নিষেধ; aspect ratio অটুট |
| 2026-12-15 | **chat empty state-এর পুরনো drawn `AtonLogoBadge(88dp)` বাদ, 64dp আসল লোগো** | empty state সত্যিই ছিল (inventory "নেই" বলেছিল — ভুল); আসল ব্র্যান্ড-মার্ক দেখানোই উদ্দেশ্য |
| 2026-12-15 | **`AtonLogoBadge` fun মুছে ফেলা হয়নি** | কোনো call site নেই, কিন্তু ভবিষ্যতের কাজে লাগতে পারে; মোছা scope-এর বাইরে |
| 2026-12-15 | **`store-assets/` repo রুটে, `app/src`-এর বাইরে** | compile হবে না; Play Store asset-এর জন্য আলাদা ফোল্ডার |
| 2026-12-15 | **কোনো নতুন টেস্ট নেই (223 অপরিবর্তিত)** | এই composable-গুলোর কোনো টেস্ট নেই; নতুন টেস্ট বানানো scope-বহির্ভূত |
| 2026-12-15 | **লোগো ফাইল/থিম-রঙ/`targetSdk`/DB/DataStore অপরিবর্তিত** | 4-LOGO-a-র নিয়ম অটুট |

### §S4-E3 — input bar: token migration + model chip (2026-12-15, `f669138c`, `c9a5fd6f`)

| তারিখ | সিদ্ধান্ত | কারণ |
|---|---|---|
| 2026-12-15 | **`ChatComposer` `LocalAtonColors` → `LocalAtonTokens`** (var `themeTokens`) | S4-E2-র বাকি চ্যাট ফাইল ইতিমধ্যে টোকেনে; composer ছিল শেষ ব্যতিক্রম |
| 2026-12-15 | **pill-এ `chat.inputBackground`/`chat.inputBorder`** | টোকেন দুটো ডেরাইভ হলেও কোনো call site ছিল না; composer-ই তাদের একমাত্র স্বাভাবিক ঠিকানা |
| 2026-12-15 | **model chip top bar → composer** (user পছন্দ B) | placeholder-এর সাথে ইনপুট-সংক্রান্ত নিয়ন্ত্রণ এক জায়গায়; চিরাচরিত chat-app লেআউট |
| 2026-12-15 | **নতুন chip-এর tag পুরনো `model_selector_pill`-ই** | পুরনো tag হারালে ভবিষ্যতের UI-টেস্ট/ডক ভাঙবে; user নির্দেশ |
| 2026-12-15 | **`onOpenModelPicker` nullable ডিফল্ট `null`** | signature বদলেও অন্য কোনো call site ভাঙে না; chip শুধু callback থাকলে দেখায় |
| 2026-12-15 | **chip `widthIn(max = 128.dp)` fixed cap, `BoxWithConstraints` নয়** | 360dp-এ 39% (লক্ষ্য ~40%); `BoxWithConstraints` দিয়ে খাটো `Row`-এর ভেতরে `maxWidth` নিলে অপ্রত্যাশিত আচরণ হতে পারে — fixed cap-এ আচরণ পূর্বানুমেয় |
| 2026-12-15 | **`minimumInteractiveComponentSize()` chip-এ** | দৃশ্যমান pill ৩৬dp, কিন্তু স্পর্শ-ক্ষেত্র ≥48dp (Material 3 গ্যারান্টি) |
| 2026-12-15 | **top bar থেকে শুধু chip সরল, বাকি সব অটুট** | user: "no button may be lost"; title + token count + back + overflow অপরিবর্তিত |

### §S4-E4 — drawer: pure grouping + token restyle (2026-12-15, `fdcb5d18`, `427fae34`)

| তারিখ | সিদ্ধান্ত | কারণ |
|---|---|---|
| 2026-12-15 | **bucket লজিক pure function-এ আলাদা ফাইল** (`core/time/RelativeDayBucket.kt`) | user নির্দেশ; Composable থেকে আলাদা রাখলে JVM-টেস্ট সম্ভব |
| 2026-12-15 | **`java.util.Calendar`+`TimeZone`, `DateUtils` নয়** | `android.text.format.DateUtils` plain JVM টেস্টে নেই; Calendar দিন-ফিল্ড দেয় ⇒ DST-প্রুফ |
| 2026-12-15 | **দিন-সংখ্যা Hinnant-এর `days_from_civil` integer গাণিতিক** | `(now-ts)/86400000` DST-দিনে ভুল দিত (23h ⇒ "Today"); integer দিন-ফিল্ড নিরাপদ |
| 2026-12-15 | **`days<=0` ⇒ TODAY (ভবিষ্যৎ/clock-skew clamp)** | user: "future timestamps → Today" |
| 2026-12-15 | **সীমানা: 1=Yesterday, 2–7=Previous 7 days, ≥8=Older** | user-নির্বাচিত ৪-বাকেট; "exactly 7 days" inclusive |
| 2026-12-15 | **`remember(filtered)`-এ group** | user: recomposition-এ প্রতি-বার গণনা নয়; filtered বদলালেই পুনঃগণনা |
| 2026-12-15 | **empty bucket ⇒ header নেই; search ⇒ same grouping restricted** | user-নিয়ম |
| 2026-12-15 | **header key আলাদা, item key = session id** | LazyColumn key ইউনিকতা; আগের `item(header_...)`-এর সাথে সঙ্গতিপূর্ণ |
| 2026-12-15 | **selected chat = accent bar + bold title** | user: "not colour alone"; WCAG 1.4.1 |
| 2026-12-15 | **row `heightIn(min = 48.dp)`** | user: min touch height 48dp |
| 2026-12-15 | **subtitle = `"Code with AI"`** | user-নির্বাচিত |
| 2026-12-15 | **drawer `LocalAtonTokens`-এ** | STEP 4-এর বাকি স্ক্রিনের রীতি; `MaterialTheme.colorScheme` compat-শেষ করার পথ |
| 2026-12-15 | **টেস্ট 223 → 231 (+8)** | pure bucket fn-এর JVM টেস্ট; drawer composable-এর কোনো UI-টেস্ট নেই |
| 2026-12-15 | **`AtonAppDrawerContent` signature অপরিবর্তিত** | call site (AtonNavHost) ছুঁতে না হয়; preview নেই ⇒ preview আপডেট লাগে না |

### §S5 — STEP 5 answers (2026-12-15, user-approved) — file tools

| # | সিদ্ধান্ত | কারণ/শর্ত |
|---|---|---|
| 5-1 | **`FileSystemProvider` = `typealias`** `ProjectStorageOperations`-এর দিকে; **আসল rename নয়** | ২০টি call site অপরিবর্তিত; একটাই canonical নাম step-এর ভাষায় |
| 5-2 | **Trash TTL = ৭ দিন + ৫০ MB cap**, cap ছাড়ালে **সবচেয়ে পুরনো আগে** ডিলিট | ব্যবহারিক undo; cap বাড়লে ডিস্ক ভরে না |
| 5-3 | **cap-এর চেয়ে বড় আইটেম চুপচাপ ডিলিট নয়** — permanent delete-এর আগে user confirmation | "Never fail silently" + ডেটা হারানোর ঝুঁকি |
| 5-4 | **5f (per-message checkpoint/undo) → Step 9** | ওখানেই `AgentRunManager`-এ message-id ট্র্যাকিং হবে |
| 5-5 | **5e-তে শুধু foundation:** প্রতি write-এর আগে আগের version-এর **একটি backup** (same folder বা trash area), trash TTL-এ পরিচ্ছন্ন | per-message undo ছাড়াই version safety |
| 5-6 | **5a ProtectedPaths:** অ্যাপের নিজের data dir, trash, key/token storage, অ্যাপের database protected; **প্রতিটি file tool + `run_command`-এর working directory** মানবে; টেস্ট: `../`, symlink, case-trick, SAF URI | AI যেন নিজের/গোপন ফাইল ছুঁতে না পারে |
| 5-7 | **5c `move_file`/`copy_file`:** source/destination project-এর বাইরে হলে permission চাই; **তিনটি টুল** (move/copy/file_stat) registry + system prompt + description-এ; **tool-count টেস্টের old/new সংখ্যা আপডেট**; name clash = কখনো silent overwrite নয় (ask বা clear error) | AI-কে টুলগুলো জানাতে হবে |
| 5-8 | **5d `Android/data`/`obb` message:** কী blocked ও কেন বলবে + টুল-ফলাফলে AI-কে বলবে **অন্য path দিয়ে retry কোরো না** + UI-তে SAF folder picker suggestion; কখনো silent fail নয় | scoped-storage সীমা সৎভাবে জানানো |
| 5-9 | **5e:** temp ফাইল **একই folder**-এ → rename; disk-full/process-death হলেও original অটুট; **SAF-এ atomic rename নেই** — পার্থক্য document + handle; টেস্ট: disk-full simulation, mid-write exception, concurrent edit (version check) | ডেটা অখণ্ডতা |
| 5-10 | **ক্রম:** 5a+5b → 5c → 5d → 5e (প্রতিটি আলাদা push, পরের টার্নে সবার আগে CI, প্রতি push-এ একবার grep + একবার diagnostics, টেস্ট একই push-এ); এক টার্নে সর্বোচ্চ ২ পার্ট; Step 5 শেষে `VERIFY.md`-এ Step 5 report + STOP | — |
| 5-11 | **কোড-স্টাইল নিষেধ (নতুন, 2026-12-16):** Kotlin-এর যেকোনো `/* */` বা KDoc-এর **ভিতরে `**` লেখা যাবে না** (glob/bold/path) — Kotlin nested comment করে, ফলে comment বন্ধ হয় না ও পুরো ফাইল comment হয়ে যায় (CI #131, ERRORS #37, fix `eeed0ec1`)। জায়গায় `...` বা শব্দ ব্যবহার করো; string literal-এ `"src/**"` নিরাপদ | CI-তে build/টেস্ট ভাঙতে না দিতে |

### §S4-E6 — compat removal + cleanup (2026-12-15, `618348aa`, `4f5e9bd1`, `d140cc91`, `383788f0`)

| তারিখ | সিদ্ধান্ত | কারণ |
|---|---|---|
| 2026-12-15 | **SCOPE CHANGE: editor/* ও IDE ফাইল ছোঁয়া হবে না; `LocalAtonColors` compat Step 7-এর শেষ পর্যন্ত টিকে থাকবে** | Step 7-এর editor rebuild (MASTER_PROMPT §STEP 7: "Remove/replace: the Android-Studio-style panels") ওই ফাইলগুলো প্রতিস্থাপন/মুছবে ⇒ এখন migrate করলে কাজ নষ্ট + দ্বিগুণ পরিশ্রম |
| 2026-12-15 | **`LocalAtonColors`/`AtonSemanticColors`/`semanticFrom`-এর চূড়ান্ত ডিলিট = Step 7-এর শেষ ধাপ** | user নির্দেশ (2026-12-15); Step 7 checklist-এ লিখিত যোগ করতে হবে |
| 2026-12-15 | **মাইগ্রেশনে identity map — দৃশ্যমান রঙে কোনো পরিবর্তন নয়** | `Theme.kt:semanticFrom` ইতিমধ্যেই টোকেন-ট্রির ১-১ ম্যাপ (`subtleBorder=line.border`, `codeSurface=code.background`, `mutedText=text.muted` ইত্যাদি) ⇒ শুধু নাম পরিষ্কার, রিভিউযোগ্য |
| 2026-12-15 | **var-নাম `atonColors` → `themeTokens` (`val themeTokens = LocalAtonTokens.current`)** | S4-E2/E3-র প্রজেক্ট কনভেনশন (ChatMessageItem, SessionDetailPageBase, ChatComposer) সঙ্গে সামঞ্জস্য |
| 2026-12-15 | **পার্ট ভাগ: 6a cards+settings, 6b github+providers, 6c chat ডায়ালগ+বাকি নন-এডিটর, 6d cleanup** | ৬b/৬c-র github/providers একই প্যাটার্ন (inline `.current.X` + tailwind `successContainer`/`warning` triads) ⇒ একসাথে নিরাপদ; ৪ push ⇒ দ্রুত CI ফিডব্যাক |
| 2026-12-15 | **`ProviderSettingsComponents.kt`-এর অব্যবহৃত `LocalAtonColors` import লাইনটি সরানো** | মাইগ্রেশনের পরে `LocalAtonTokens` ব্যবহার নেই ⇒ Kotlin শুধু warning দিত, কিন্তু পরিষ্কারতা প্রয়োজন (ERRORS #35) |
| 2026-12-15 | **`Color.kt` শুধু তখনই ডিলিট যখন প্রতিটি const-এর external ref = ০** | identifier-level count (`grep -rho 'Aton[A-Za-z0-9_]*'`) দিয়ে ৩৪× `total=1` (শুধু নিজের declaration) ⇒ external 0, প্রমাণসহ |
| 2026-12-15 | **`ThemeGuardTest` allow-list এন্ট্রি কমানো হয়েছে (10→9), টেস্ট ডিলিট করা হয়নি** | user নিয়ম: "Never delete a test to get green"; entry শুধু `Color.kt` ফাইলের অস্তিত্ব-সাপেক্ষ, ফাইল গেলে entry অর্থহীন |
| 2026-12-15 | **6b-র CI #128 ফেল → কোড-ফিক্স নয়, `rerun-failed-jobs`** | কারণ `ExampleRobolectricTest`-এর Robolectric `android-all-instrumented` jar fetch flake (নেটওয়ার্ক), 6a-তে একই কোড #127-এ সবুজ ⇒ পরিবেশগত (ERRORS #36) |

### §S4-E5 — other screens on tokens (2026-12-15, `84d2e6af`, `e0119dcc`)

| তারিখ | সিদ্ধান্ত | কারণ |
|---|---|---|
| 2026-12-15 | **এই স্ক্রিনগুলোতে "token মাইগ্রেশন" = `LocalAtonColors` compat সরানো**, নতুন রঙ-বের করা নয় | পাঁচ স্ক্রিনে `Color(0x…)` আগেই **০** ছিল; `MaterialTheme.colorScheme` টোকেন-ট্রি থেকেই আসে ⇒ চাক্ষুষ ফল অপরিবর্তিত |
| 2026-12-15 | **shared feedback কম্পোনেন্ট (5a) আগে, স্ক্রিন (5b/5c) পরে** | `EmptyState`/`LoadingIndicator`/`AtonCardSkeleton` ২০+ call site-এ ব্যবহৃত ⇒ এক জায়গায় ঠিক করলে সব স্ক্রিন একসাথে উপকৃত, ঝুঁকি কম |
| 2026-12-15 | **`EmptyState`-এর signature/`testTag` প্যারামিটার অপরিবর্তিত** | ২০টি call site + UI-টেস্টের tag ভাঙা যাবে না |
| 2026-12-15 | **`bannerTeal*` → `status.infoContainer`/`onInfoContainer`** | `Theme.kt:semanticFrom`-এ এরা ইতিমধ্যেই identity map ⇒ রঙ হুবহু একই, শুধু নাম পরিষ্কার (আসল ডিলিট Part 6-এ) |
| 2026-12-15 | **`BrowserScreen` console WARNING `tertiary` → `status.warning`** (user-অনুমোদিত) | `tertiary` gold-amber accent-এর কাছাকাছি ⇒ warning-এর সাথে বিভ্রান্তি; `status.warning` (hue 21) accent (hue 38–39) থেকে স্পষ্ট আলাদা |
| 2026-12-15 | **`SettingsAppScreen` top bar/Scaffold → `surface.background`** | বাকি স্ক্রিনের সাথে সামঞ্জস্য; `MaterialTheme.colorScheme.background`-ও একই মান দিত, কিন্তু টোকেন সরাসরি পড়া ভবিষ্যতের জন্য নিরাপদ |
| 2026-12-15 | **নতুন টেস্ট নেই (231 অটুট)** | এই ফাইলগুলোর কোনো টেস্ট নেই; `SettingsRegistryTest` শুধু registry ডেটা পড়ে |
| 2026-12-15 | **`LocalAtonColors` কম্পোনেন্ট-সংজ্ঞা এখনো আছে** | ২৬টি ফাইল এখনো এটি পড়ে (github/*, providers/*, AtonCards, editor...) ⇒ পুরো সরানো Part 6 |

### §S5-E5c — transfer/stat tools (2026-12-16, `faad9169`)

| তারিখ | সিদ্ধান্ত | কারণ |
|---|---|---|
| 2026-12-16 | **`move_file` = `RENAME`, `copy_file` = `CREATE`, `file_stat` = `READ`** | নতুন `ToolOperationKind` না বানিয়ে 기존 exhaustive when অটুট রাখা; move/copy mutating, stat read-only |
| 2026-12-16 | **project-internal transfer `ProjectFileOpsEngine.transferEntry`** | destination clash কখনো silent overwrite নয়; folder-into-self + missing parent পরিষ্কার error; `overwrite=true` project-এর ভেতরে reject |
| 2026-12-16 | **external device transfer `ExternalFileOps`** | copy/move/stat pure JVM; existing destination overwrite=true হলে same-folder backup-এ সরিয়ে success-এ delete, failure-এ restore (data-loss ঝুঁকি কমানো) |
| 2026-12-16 | **absolute path inside local project → project-relative normalize** (`ProjectFileTransfer.resolveForProject` tools + permission manager) | user rule: শুধু project-এর বাইরে হলে permission; project root নিজে reject |
| 2026-12-16 | **external transfer permission branch `AgentPermissionManager` 3A** | traversal DENY; READ_ONLY mutating DENY; `external_directory` rule DENY/ALWAYS_ALLOW honored; নইলে REQUIRE_APPROVAL (EXTERNAL_FILES); `file_stat` external-ও approval চায় |
| 2026-12-16 | **SAF cross-boundary move/copy = clear unsupported message** | SAF tree-র বাইরে `java.io.File` transfer নিরাপদ নয়; silently fail নয় |
| 2026-12-16 | **system prompt + UI wiring:** rule `4b`, Plan wording move/copy; labels Moved/Copied/Inspected; `file_stat` meta bucket; AgentRunManager mutating set-এ move/copy | AI + চ্যাট UI + workspace mutation refresh সবখানে নতুন টুল দৃশ্যমান |
| 2026-12-16 | **টেস্ট 248 → 261 (+13 `Step5FileTransferToolsTest`)** + `Phase5AgentEngineTest` counts 25/16/25 | tool-count contract + pure JVM transfer/permission tests |

### §S5-E5d — honest storage limits (2026-12-16, `ea762968`; 5c test fix `69d72282`)

| তারিখ | সিদ্ধান্ত | কারণ |
|---|---|---|
| 2026-12-16 | **এক shared message: `ProtectedPaths.androidPrivateStorageMessage`** | guard ও permission manager একই honest message দেয়: কী blocked (`Android/data`, `Android/obb`), কেন (`Android 11+`, even with All-files), "Do not retry with another path", SAF folder picker suggestion |
| 2026-12-16 | **permission manager-এ Android-private DENY সবার আগে (hasUnsafePath branch)** | Android-এর OS-level block কোনো `external_directory` ALLOW rule দিয়ে bypass হয় না; `read_file`/transfer/`list_dir_external`/`import_project` সবাই একই honesty পায়, `import_project` suggestion দেয় না |
| 2026-12-16 | **`ProjectFileTransfer.classify` এখন `primary:` path-কে DevicePath ধরে** | `primary:Android/obb/...` যেন ভুলভাবে project-relative না হয়ে honest denial পায় |
| 2026-12-16 | **System prompt rule `4c`** | AI-কে স্পষ্ট বলা: blocked message পেলে অন্য path দিয়ে retry করবে না, SAF folder picker suggest করবে |
| 2026-12-16 | **`StorageScreen` honest limits কার্ড + "Choose folder with SAF" বাটন** | Settings > Storage-এ limits ব্যাখ্যা ও সরাসরি SAF picker launch (`storage_honest_limits_card`, `storage_honest_limits_saf_button`); কোনো নতুন Color/settings key নেই |
| 2026-12-16 | **টেস্ট ২৬১ → ২৬৪ (+৩ `Step5FileToolSafetyTest`)** | message-এর what/why/no-retry/SAF, rule-proof DENY সব tool-এ, case-trick ও `primary:` prefix |

### §S5-E5e — crash-safe writes (2026-12-16, `5c14ffda`)

| তারিখ | সিদ্ধান্ত | কারণ |
|---|---|---|
| 2026-12-16 | **নতুন pure-JVM `core/files/SafeWriteSupport.kt`** — temp file target-এর SAME folder-এ, fsync, তারপর `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)`; `AtomicMoveNotSupportedException`/`UnsupportedOperationException` হলে non-atomic `Files.move` fallback; যেকোনো exception-এ temp `finally`-তে deleted, original intact | disk full / process death / rename ব্যর্থতায় original ফাইল কখনো ভাঙে না; Android FUSE-এ atomic rename না থাকলেও কাজ করে |
| 2026-12-16 | **disk-full detection** (`ENOSPC`/`No space left`/`disk full`/`not enough space`, cause chain ধরে) → honest message: "Disk full while writing … original file is untouched. Free up space and retry." | AI/user যেন বুঝতে পারে কী হয়েছে ও কী করতে হবে |
| 2026-12-16 | **concurrent-edit version check = optional `expectedLastModifiedMs`** (interface `writeFile(..., expectedLastModifiedMs: Long? = null)`); write-এর start + temp লেখার পরে + commit-এর ঠিক আগে তিনবার যাচাই; mismatch → "changed on disk since it was read: nothing was written and the newer content is kept" | silent overwrite নয়; `write_file`/`replace_text`/`insert_text` পড়া version pass করে; অন্য call site (GitHub sync, editor, BOM fix) default null-এ আগের মতোই |
| 2026-12-16 | **প্রতি overwrite-এর আগে ১টি safety backup** — trash root-এ `write_backup_<uuid>/<relative path>` entry; backup root `cacheDir/.aton_trash` (`AtonRepository.resolveProjectStorage` দুই store-কে দেয়); `TrashPolicy`-র 7 দিন TTL + 50MB cap-এ swept; backup ব্যর্থ হলে write বাতিল (original untouched) | 5f-এর foundation (per-message undo → Step 9); নতুন DB/মেমরি নেই; নতুন protected path নেই (trash আগেই protected) |
| 2026-12-16 | **SAF-এ atomic rename নেই — documented + handled**: document-এর lastModified দিয়ে version check, আগের টেক্সট (≤1MB editor cap) backup, `"wt"` stream ব্যর্থ হলে backup থেকে best-effort restore + honest message ("SAF storage cannot replace a document atomically…") | SAF-এ single document URI-তে sibling rename primitive নেই; silently fail নয় |
| 2026-12-16 | **টেস্ট ২৬৪ → ২৭২ (+৮ `Step5SafeWriteTest`)** — same-folder temp, disk-full mid-write, mid-write exception, before-rename exception, stale version reject, during-write race abort, backup content + TTL sweep, backup failure cancels write | injectable `Hooks(writeTemp, beforeCommit)` দিয়ে deterministic failure simulation |

## 2026-12-21 — স্থায়ী নিয়ম (আগের reference-app/লাইসেন্স/provenance/spec-first নিয়ম বাতিল)

| তারিখ | সিদ্ধান্ত | কারণ / উৎস |
|---|---|---|
| 2026-12-21 | **শুধু এই agent-এ কাজ চলবে; Arena branch/মেমোরি সম্পূর্ণ বাদ** | user decision #1 |
| 2026-12-21 | ~~**দুই রিপো এখন PRIVATE; অ্যাপ শুধু user-এর নিজের ব্যবহারের জন্য**~~ — **বাতিল 2026-12-22: রিপো PUBLIC (নিচে RULE R)**; অ্যাপ শুধু user-এর নিজের ব্যবহারের জন্য | user decision (2026-12-21 update; visibility part superseded 2026-12-22) |
| 2026-12-21 | **AntiGem port: সরাসরি copy+adapt করা যাবে** — AntiGem-এর code, ফাইল, screen, component, theme, asset কপি/port করে AtonCode-র data class, view model, package-এ adapt করা হবে; spec-first ধাপ বাদ — reference পড়ে সরাসরি port। লক্ষ্য ~৭০–৮০% একই look/layout/behaviour, বাকিটা নিজস্ব মিশ্রণ | user decision #3 (2026-12-21 update) |
| 2026-12-21 | **`MIX_LIST.md` মেমোরি ফোল্ডারে** — প্রতিটি ported অংশের জন্য: AntiGem path → আমাদের ফাইল; এবং কোন অংশ নিজস্ব (logo, gold theme, নাম) | user decision #3 |
| 2026-12-21 | **Reference ফোল্ডার** `/storage/emulated/0/ClosedCodeProject/memories/reference/antigem` (না থাকলে `https://github.com/antigem/antigem` fetch) রিপোর বাইরে থাকবে; পুরো reference কখনো কমিট নয় | user decision #3 |
| 2026-12-21 | **Safety net (প্রয়োগ হয়ে গেছে 2026-12-21-এ; এখন RULE R-এর অধীনে PUBLIC):** ported AntiGem কোড-সহ FIRST commit-এর আগে GitHub API দিয়ে এক call-এ যাচাই করতে হবে push target রিপো private কিনা; private না হলে commit নয় — বাংলায় জানাতে হবে | user decision #3; 2026-12-22 থেকে রিপো PUBLIC (RULE R) |
| 2026-12-21 | **Default theme = AntiGem-style dark theme** (তার dark palette, font, look)। আমাদের gold accent একটি selectable theme হিসেবে থাকবে, নাম **"Aton Gold"**। আমাদের logo ও app name অপরিবর্তিত | user decision #3 |
| 2026-12-21 | **প্রতিটি নতুন third-party library-র নাম user-কে জানানো হবে** | user decision #3 |
| 2026-12-21 | **সাধারণ hygiene অপরিবর্তিত:** commits-এ কোনো secret/token/keystore/private ফাইল নয় | user decision |

## Step 6d deferred items (2026-12-21)
- 6d-3 Re-run button (`rerun_command_*` testTags, `SessionDetailViewModel.rerunShellCommand`) → wire through `AgentCommandPolicy.evaluate` + approval gate (KDoc lines 12–13; `WorkspaceAndShellTools.kt:346` re-approval gate); never re-introduce `core/terminal`.
- Full bypass-list text blocks: `com.atoncode.app`, `/data/data`, `/data/user`, `/data/user_de`, `databases`, `shared_prefs`, `no_backup`, `code_cache`, `lib`, `oat`, `aton_trash`, `write_backup_`, `/proc/self` (plus `databases/shared_prefs/no_backup/code_cache/lib/oat`) in `CommandRiskClassifier.classify`/`AgentCommandPolicy.evaluate`.
- ShellParser metacharacters `*`, `?`, bare `$` (e.g. `$HOME`, `$1`), `(`, `)` → non-auto-approved (single-segment `ls $HOME`/`cat *` fall-through fixed).
- `AgentCommandRunner` ctor: `pb.environment(); env.clear(); PATH=/system/bin:/system/xbin; HOME=<project dir>` — no `.environment(emptyMap())` (it does not compile); minimal child-process env (no PATH → `ls` won't be found).
- Long bypass test list deferred to Step 11; bypass tests kept: `grep -rln 'bypass|Bypass' app/src/test/` = 0 hits (tests written, not deleted).
- `RunCommandTool.execute` unredacted summary `"Exit 0: ..."` (`sanitizeTextForLog` applied elsewhere) could be tightened in 6d-2 but not a gate.

## 2026-12-22 permanent rules (user)
- **RULE V — visible progress (permanent, any model):** user must SEE progress on the phone. Every push that builds an APK must (a) carry a visible change in the app, OR (b) at least a "What's new" entry plus the build number shown in About. Every report must contain a section **"ফোনে কী দেখবেন"** with: CI run number, commit, which APK (artifact), the exact place in the app to look (screen, item), and what changed there. Internal work is also listed there, marked **"ভেতরের কাজ"**, with the single visible proof (What's new line or a Diagnostics line). Prefer real UI changes when a part can have one.
- **RULE P — push safety (permanent):** never put base64 text into the `content` field. Use the `base64` field for base64, or the decoded real text for `content`. After EVERY push verify each pushed file: local git blob hash `printf "blob %s\0" $(wc -c < FILE) | cat - FILE | sha1sum` vs the blob sha GitHub returns for that path; mismatch = broken push → repair before anything else. Also fetch first 3 lines of one pushed `.kt` file and check it looks like source code. (Triggered by ERRORS #43.)
- **VIS-1 (done 2026-12-22, commits `59c4af04` + `8468cc9d`):** (1) `buildConfigField` build number + short commit sha from `GITHUB_RUN_NUMBER` / `GITHUB_SHA` env inside `build.gradle.kts` (no workflow change; fallback `"dev"`), shown as `Build #N (sha)` in Settings > About (`about_build_number` testTag); (2) "What's new" screen (`WhatsNewRoute`, `WhatsNewScreen.kt`, `whats_new_screen`) under Settings > About (`about_whats_new_row` in `AboutSectionCard(onOpenWhatsNew)`), bundled data in `WhatsNew.kt` (`WhatsNewData.RAW`, pipe-separated `date|build|tag|text`, newest build first, tags `দেখার মতো` / `ভেতরের কাজ`), 7 seed entries (174 দেখার মতো; 169/167/164 ভেতরের কাজ; 153/143/139 দেখার মতো); (3) **standing rule: every future push adds ONE new entry to `WhatsNewData.RAW`**; (4) tests for data parsing in `WhatsNewParserTest.kt` (10 tests).
- **DEFERRED (do not start without user approval):** Part C Steps 7–8; long bypass test list. All sit under Step 11 / FUTURE per user SCOPE.
- **VIS-1 wording final (2026-12-22):** visible label is **"New Features"** (commit `08861dab`, CI #180 success): row `about_whats_new_row` in `SettingsExtrasComponents.kt` + TopAppBar in `WhatsNewScreen.kt`; internal names (`WhatsNew*`, `whats_new_*`, `about_whats_new_row`) unchanged; entry 180 added to `WhatsNewData.RAW`, entries 178/174 reworded.
- **6d-3 Re-run button (approved by user "continue", 2026-12-22):** button `rerun_command_<execution.id>` on finished `run_command` cards only (not legacy `terminal_run_command`, never `core/terminal`); `SessionDetailViewModel.rerunShellCommand(executionId)` → `AgentRunManager.rerunShellCommand` uses a dedicated `AgentToolExecutor` over `AgentToolRegistry(includeWorkspaceShellTools = true)` so the existing `AgentCommandPolicy.evaluate` + approval gate + `RunCommandTool` re-check all apply unchanged; requires the `Workspace shell tool` switch ON (`ShellRerunOutcome.SHELL_TOOL_OFF` otherwise); re-run executes the stored (already redacted) arguments JSON and writes a new `ToolExecutionEntity` on the same `messageId`; busy agent → `ShellRerunOutcome.BUSY`. **DONE & CI GREEN 2026-12-22: #184 `67a5e61a` success (16/16 steps, artifact 24,581,201 B).**
  - Implementation decisions: `rerunShellCommand` rebuilds a **sanitized** arguments JSON (`command` string only + optional non-blank `workingDirectory` + `timeoutSeconds` int coerced 5..300) instead of trusting stored JSON; the rerun job is launched with `CoroutineStart.LAZY`, stored in `activeRerunJobs[sessionId]` before `job.start()` (with `invokeOnCompletion` cleanup); `stopAgent()` and `startAgentPrompt` both respect/clear `activeRerunJobs`; `launchShellRerun` catches `CancellationException` (rethrow) and `Throwable` without `android.util.Log` (keeps unit tests JVM-safe); `finally` clears streaming-message-id, pending approvals, `activeSessionProjectIds`, resets state (`isRunning=false`, phase CANCELLED/COMPLETED, statusText `Agent stopped`/`Command finished`, `pendingApproval=`, `activeToolName=`).
  - Push-safety lesson (ERRORS #44): two pushes (`f687c37f`, `df548748`) wrote `AgentModels.kt` bytes to all 9 paths because of a JS-sandbox loop variable leak; repaired by `67a5e61a` with straight-line unrolled push + per-file base64 length assertions + blob-sha verification of all 9 files (all OK, 9 distinct hashes; `AgentModels.kt` 9132 B). New standing rule: before every push, per-file check that content matches its path (first lines: package + class names); never push from a loop without that check.
  - CI note: the known Robolectric artifact-fetch flake (`ExampleRobolectricTest`, `android-all-instrumented:16-robolectric-13921718-i7`) requires `POST /actions/runs/<id>/rerun-failed-jobs` (`#181` needed it); `#184` was green on the first attempt.

## 2026-12-22 — Folder layout (user): root-এ শুধু ২টি ফোল্ডার

- `/storage/emulated/0/ClosedCodeProject/`-এ এখন **শুধু `AtonCode/` (কোড) আর `memories/` (বাকি সব)**। সরানো হয়েছে (একই ডিস্কে `mv`): `AtonCode logo/` → `memories/AtonCode logo/`, `reference/` → `memories/reference/` (AntiGem clone এখন `memories/reference/antigem/`), `d.txt` → `memories/d.txt`, `.aton/` → `memories/.aton/`। পাথ-রেফারেন্স আপডেট: `memories/atoncode/DECISIONS.md` (reference path), `memories/atoncode/MIX_LIST.md`, `memories/atoncode/LOGO_INVENTORY.md`, `memories/Skills/SKILLS-README.md`, `memories/00-INDEX.md` (tree), `memories/05-workflow-and-gotchas.md`। **নিয়ম:** নতুন নোট/লোগো/রেফারেন্স/scratch সব `memories/`-এর ভেতরে; `reference` ও লোগো এখনো রিপোর বাইরে (রিপো mirror শুধু `memories/atoncode/`), তাই ওগুলো কখনো কমিট হবে না।

## 2026-12-22 — RULE R (repo visibility, permanent, user)
- **Private করার অনুরোধ এলেও আগে কনফার্মেশন (2026-12-22, user):** user যদি repo private করতে বলে, প্রথমে user-এর কাছে কনফার্মেশন চাইতে হবে ("আপনি কি নিশ্চিত private করতে চান?") — স্পষ্ট হ্যাঁ/confirm না পেলে কিছুই করা হবে না, রিপো **PUBLIC-ই থাকবে**। কনফার্মেশন ছাড়া visibility PATCH করা যাবে না।
- **`tufazzal513/Aton-code-2` stays PUBLIC permanently.** Reason (user): on the free GitHub plan, public repos get unlimited GitHub Actions minutes (private = 2,000 min/month). Never flip visibility to private on your own; only an explicit user instruction may change it. The 2026-12-21 "both repos PRIVATE" visibility note is superseded (the AntiGem first-port private-repo gate was satisfied on 2026-12-21; the repo was later accidentally flipped to public and briefly back to private on 2026-12-22). Consequence: anyone can read the code — real API keys/tokens/keystores must never be committed. Action taken 2026-12-22: `PATCH /repos/tufazzal513/Aton-code-2 {private:false}` → verified `"private": false, "visibility": "public"`.
