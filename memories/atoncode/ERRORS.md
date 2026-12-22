# ERRORS — AtonCode redesign

> প্রতিটি error: symptom · root cause · fix · file(s) · status।
> একই error ৩ বার fix-এর পরও থাকলে থামো ও user-কে জিজ্ঞাসা করো।

| # | তারিখ | Symptom | Root cause | Fix | File(s) | Status |
|---|---|---|---|---|---|---|
| 1 | 2026-12-11 | theme switch-এ slot table corrupt হওয়ার ঝুঁকি (branch-বদলে ভিন্ন `remember` ক্রম) | `remember` `when`-branch-এর ভেতরে ছিল | একটাই `remember(tokens, themeMode, systemDark) { when {…} }` | `core/ui/theme/Theme.kt` | ✅ fixed (কোড-পড়া; CI compile pass) |
| 2 | 2026-12-11 | দুটি dark theme-এর মধ্যে সুইচ করলে editor-এর syntax রঙ পুরনো/একই থাকে | palette key শুধু `ideColors.isDark` ছিল | `themeTokens` (LocalAtonTokens) key + `SyntaxThemePalette.forScheme(scheme, themeTokens.isDark)` | `feature/editor/CodeEditorView.kt` | ✅ fixed |
| 3 | 2026-12-11 | theme বদলালেও syntax রঙ নড়ে না + contrast-এ ব্যর্থ হতে পারে | `ThemeDerive.syntax()` hard-coded ১১ hex; `defaultText` floor AA_TEXT নয় | seed accent থেকে derive + `onBg=ensureContrast(c,codeBg,AA_TEXT)`, `defaultText`=AA_TEXT | `core/ui/theme/ThemeDerive.kt` | ✅ fixed (২৪/২৪ pair PASS) |
| 4 | 2026-12-11 | CI **run #74** `@Composable invocations can only happen from the context of a @Composable function` (`TerminalOutputView.kt:199`) | `LocalAtonTokens.current` (composable read) `remember{}`-এর calculation lambda-তে ছিল | palette hoist: `val terminalColors = LocalAtonTokens.current.terminal` + `remember(line.text, textColor, terminalColors)` | `feature/terminal/TerminalOutputView.kt` | ✅ fixed (`a56ca20`; run #75 pass) |
| 5 | 2026-12-11 | CI **run #74** `No value passed for parameter 'value'` (`ThemeGalleryScreen.kt:76`) | `mutableStateOf<T?>()`-এ no-arg overload নেই | `var editorTarget: ThemeEditorTarget? by remember { mutableStateOf(null) }` | `feature/settings/ThemeGalleryScreen.kt` | ✅ fixed (`a56ca20`; run #75 pass) |
| 6 | 2026-12-11 | CI **E1** `No value passed for parameter 'selected'` (`AtonAppDrawer.kt`) + `Surface(onClick=…)` experimental API | `DrawerNavItem(icon, label, selected: Boolean, …)`-এ `selected`-এর default ছিল না; `Surface(onClick)` experimental opt-in ছাড়া ব্যবহার | `selected: Boolean = false`; `Surface(onClick=…)` → `Modifier.clip(shape).clickable(…)` | `navigation/AtonAppDrawer.kt` | ✅ fixed (E2 push-এ একসাথে; CI pass) |
| 7 | 2026-12-11 | CI **E2** `Type mismatch: inferred type is Nothing? but WebView? was expected` | `mutableStateOf<WebView?>()` — generic nullable-এ no-arg overload নেই | `mutableStateOf(null as WebView?)` | `feature/browser/BrowserScreen.kt` | ✅ fixed (CI pass) |
| 8 | 2026-12-11 | Terminal screen `startForegroundService`-এ `ForegroundServiceStartNotAllowedException`/manifest merge-এ service না পাওয়ার ঝুঁকি | `TerminalForegroundService` manifest-এ declare-ই ছিল না (কোডে ছিল) | `<service android:name="…TerminalForegroundService" android:exported="false" android:foregroundServiceType="dataSync"/>` | `app/src/main/AndroidManifest.xml` | ✅ fixed (কোড-পড়া থেকে ধরা, CI নয়; E4a-তে push) |
| 9 | 2026-12-11 | CI **E4b** (`149921015054`) ৫টি error: `Unresolved reference 'launch'` ×৩ + `Suspend function 'open()/close()' can only be called from a coroutine` ×২ | `AtonNavHost.kt`-এ `scope.launch { … }` ব্যবহার করা হয়েছে কিন্তু `kotlinx.coroutines.launch` import ছিল না | `import kotlinx.coroutines.launch` (এক লাইন) | `navigation/AtonNavHost.kt` | ✅ fixed (`5d71f3d7`; run `149923500030` pass) |
| 10 | 2026-12-12 | CI **S4-E1** (`5786ad9b`) — ৩টি `Unresolved reference 'GENERAL'` (`SettingsRegistry.kt:104,118`, `SettingEntry.kt:41`) | নতুন `enum class SettingsSubPage`-তে `GENERAL` entry দেওয়া হয়নি, অথচ registry ও `SettingEntry`-এর default তাতে ইশারা করছিল | `SettingsSubPage`-এর প্রথম entry `GENERAL` যোগ (E1b `7f6922c0`) | `feature/settings/registry/SettingsSection.kt` | ✅ fixed (E1b) |
| 11 | 2026-12-12 | CI **S4-E4a** (`0d3109ee`, job `150501855157`) — 12 annotations; মূলত `AiCards.kt:463/462/461` `Type 'MutableState<String>' has no method 'setValue(...)' so it cannot serve as a delegate for var` + `:474/484 Unresolved reference 'it'` + `:475/485 @Composable invocations can only happen...` | line-range move-এ `AiCards.kt`-এর import ব্লকের **`androidx.compose.runtime.getValue` ও `androidx.compose.runtime.setValue` বাদ পড়েছিল** ⇒ `var x by remember { mutableStateOf("") }` delegate operator resolve করে না | `import androidx.compose.runtime.getValue` + `import androidx.compose.runtime.setValue` যোগ করা হবে (E4a-fix) | `feature/settings/cards/AiCards.kt` | ✅ fixed (S2-E1 `c8f9dfe5`, CI `48977497388` pass) |

> মনে রাখো: bug #1–#3 কোড-পড়া থেকে ধরা, CI compile error নয় (#4,#5-ই CI-তে ধরা পড়েছে)।
> কোনো error ৩ বার fix-এর পরও থাকলে থামো ও user-কে জিজ্ঞাসা করো।
> **নতুন নিয়ম (S4 থেকে):** নতুন কোডে কোনো existing enum value / constant / function / parameter নাম ব্যবহারের আগে `grep` করে অস্তিত্ব যাচাই করতে হবে; pre-push self-review-তে "grep-verified names" লাইন থাকবে। (#10 এই নিয়মের অভাবে ঘটেছে।)

## Environment limits (known, not bugs)

- এই sandbox-এ **JDK/Gradle/Android SDK নেই** ⇒ build/unit test চালানো অসম্ভব।
  যাচাই = কোড পড়া, `grep`, brace/সিনট্যাক্স চেক (`diagnostics`)। "কাজ করে" দাবি করা যাবে না।
- `raw.githubusercontent.com` DNS-blocked; `cdn.jsdelivr.net` + `api.github.com` কাজ করে।

## Push recipe update (2026-12-13, S2-E4/E5) — avoid the `execute` JS parser trap

- **সমস্যা:** `execute`-এ `d.sha = null;` সহ একশ-লাইনের push স্ক্রিপ্ট সরাসরি লেখলে
  parser `syntax error (line 33)` দেয়; `sed`দিয়ে `d.sha=;` → `= null;` করতে গেলে
  কখনো প্রথম `f` হারিয়ে `for` → `or` হয়। দুইবার ব্যয় হয়েছে।
- **নিরাপদ পদ্ধতি (এখন ব্যবহার করছি):** (১) `write` tool দিয়ে push স্ক্রিপ্ট `.js` ফাইল
  বানাও (placeholder `XTOKENX` রেখে), (২) `sed -i 's/XTOKENX/null/'`, (৩) `grep -n d.sha` +
  `sed -n` দিয়ে লাইন যাচাই, (৪) `execute`-এ:
  `var src=tools.read({path:...}); src=src.replace(/^\d+: /gm,""); new Function("tools","console",src)(tools,console);`
  — এতে parser trap এড়ানো যায়। (৫) শেষে `rm -f` scratch ফাইল।
- **b64 verify:** `wc -c` output-এর সাথে `[exit code: 0]` মিশে যেত (`Math.ceil(bytes/3)*4` ভুল),
  কিন্তু প্রকৃত base64 length আসলে ঠিকই ছিল ⇒ "ok=false" false alarm। সঠিক তুলনা: committed
  blob-কে GitHub API থেকে ফিরিয়ে content echo করে যাচাই করা (push #1-এ করেছি, সব মিলেছে)।

## ERRORS #15 — toybox `grep` `\|` alternation → false 0 hits (S2-E6 analysis)

- **Symptom:** S2-E6 বিশ্লেষণে `grep -n "A\|B" file` চালিয়ে ফাঁকা output পেয়েছি, অথচ পরে
  `grep -n "core.linux" AtonCodeApplication.kt` চালালে লাইন পাওয়া যায়। `grep -rn "import ...\|..." .`
  একইভাবে ভুয়া শূন্য দিয়েছে।
- **কারণ:** এই ডিভাইসের toybox `grep` BRE-তে `\|` alternation নির্ভরযোগ্যভাবে handle করে না
  (ERRORS #14-এর `\b` সমস্যার সমগোত্র)। ফলে একটি symbol-ও match না হয়ে **false 0** আসে।
- **ঝুঁকি:** এটা ঠিক সেই ক্লাসের ভুল যেটা #14-এ CI লাল করেছিল — "grep proof 0 দেখাল, কিন্তু কোডে
  আসলে আছে"।
- **Fix / নিয়ম:** **প্রতিটি symbol-এর জন্য আলাদা grep call** — একসাথে `A\|B` নয়। E4-এর LOCKED
  proof ইতিমধ্যেই plain-substring ও এক-symbol-per-call ছিল, তাই E4 আসলে ঠিক ছিল; শুধু পরের
  alternation-greps ভুয়া শূন্য দিয়েছিল।
- **Status:** নিয়ম হিসেবে WORKFLOW_RULES §3-এ যোগ করা হয়েছে (plain substring, এক call এক symbol,
  না `\b` না `\|`)।

## #12 — S2-E2 CI fail: Robolectric artifact fetch flake (সত্যিকারের bug নয়)

- **Symptom:** commit `e141933e` (S2-E2, শুধু CI fetch/assert step removed) → run `48978898870` FAIL। Annotation: `ExampleRobolectricTest > classMethod FAILED`, `java.lang.AssertionError: Failed to fetch maven artifact org.robolectric:android-all-instrumented:16-robolectric-13921718-i7`, `Unable to resolve host`/Maven download failure, `BUILD FAILED in 43s`।
- **বিচার:** এটা **compile error নয়** — Robolectric টেস্ট-ই-না-চালানো অবস্থায় তার android-all jar Maven Maven Central থেকে নামাতে পারেনি (CI network flake)। ঠিক আগের commit `c8f9dfe5` (একই test suite) run `48977497388`-এ **SUCCESS**। S2-E2 শুধু YAML/script মছেছে; কোনো Kotlin/toolchain dependency ছোঁয়া হয়নি। 43s-এ build শেষ = dependency resolution-এই আটকেছে।
- **Fix:** re-run the failed job (কোনো কোড পরিবর্তন নয়)। **Status: pending re-run.**
- **Learned:** CI failure isolations — committed Kotlin বদলায়নি এমন পুশে fail মানে infra flake, কোড bug নয়; একই test suite-এর আগের green run দিয়েই প্রমাণ করা যায়।

## ERRORS #13 — S2-E3b1: unresolved reference after removing the Run UI

- **Symptom:** commit `d8bcdf5f` → run `48992319989` FAIL। Annotation সবচেয়ে গুরুত্বপূর্ণটি: `IdeWorkspaceScreen.kt:590:29 Unresolved reference 'launchSelectedRunConfig'` → `Task :app:compileDebugKotlin FAILED` → `unit tests failed` → `BUILD FAILED in 1m 1s`। (বাকি ৮ annotation = এই error-এর stack/preview লাইন।)
- **কারণ:** Run UI সরানোর সময় `launchSelectedRunConfig()` ফাংশন মোছা হয়েছিল, কিন্তু **Shift+F10 keyboard shortcut**-এর `when` block-এ তার একটি call রয়ে গিয়েছিল (grep-এ ধরা পড়েনি কারণ তখন `launchSelectedRunConfig` symbol-টা grep list-এ ছিল না)।
- **Fix:** ঐ `keyEvent.isShiftPressed && keyEvent.key == Key.F10 -> { launchSelectedRunConfig(); true }` branch মুছে দেওয়া → commit **`c6435b7d`** → run `48993252887` **SUCCESS**।
- **Learned:** কোনো ফাংশন delete করার আগে grep করা উচিত ফাংশনের **নাম ধরে** (শুধু UI-symbol ধরে নয়); keyboard-shortcut/`when`-block লুকানো call site হতে পারে। ভবিষ্যতে E3b2-তে `runSelectedConfiguration`/`stopActiveRun` ইত্যাদি মোছার আগে নাম ধরে grep করব।

## ERRORS #14 — toybox `grep` supports no `\b` → a "proof" grep gave false 0 hits

- **Symptom:** S2-E3b2-এর push `ebb34ce9` → run `49063726368` FAIL। Annotation: `IdeWorkspaceScreen.kt:781:55 Unresolved reference 'isRunActive' on receiver of type 'ProjectBrowserUiState'` → `compileDebugKotlin` FAILED।
- **কারণ:** Combined proof-grep-এ pattern ছিল `grep -rE "\b$s\b"`। এই ডিভাইসের toybox `grep` ESC `\b` (word boundary) support করে না ⇒ pattern কোনো Match-ই দেয়নি ⇒ ২২টি symbol-ই ভুলভাবে **0** দেখিয়েছে। ফলে `IdeWorkspaceScreen`-এর ২টি সত্যিকারের leftover (`isRunActive = uiState.isRunActive` named arg @781 + `IdeTabletToolRail`-এর `isRunActive: Boolean` param @1623) ধরা পড়েনি।
- **Fix:** দুটোই সরানো → fix commit (parent `ebb34ce9`)। দ্বিতীয়বার plain-substring `grep -r "$s"` দিয়ে proof-এ ২২টি symbol সত্যিই 0।
- **Learned (নিয়ম):** **সব grep proof plain substring** (`grep -rn 'symbol' .`) হবে — কখনো `\b`, কখনো `-E` word-boundary নয়। toybox `grep -E '\b'` silent false-0 দেয়। এছাড়া large composable-এর **named-arg call site** ও **function signature** আলাদা করে দেখতে হবে (signature-এ param থাকলে call-এ arg না-থাকলেও default নাও থাকতে পারে → unresolved reference)।

## ERRORS #16 — `execute` JS sandbox rejects modern syntax (no `for...of`, arrow, `let`)

- **Symptom:** push script `new Function(..., src)` → `SyntaxError: syntax error (line 17)` যেখানে ছিল `for (const f of files) {`। ছোট টেস্টে প্রমাণিত: `var` + indexed `for` OK, কিন্তু `for (const x of a)`, arrow function, `let` — সবই SyntaxError।
- **কারণ:** `execute` টুলের JS ইন্টারপ্রেটার সীমিত (ES5-ধাঁচের সাবসেট)।
- **Fix:** push/utility স্ক্রিপ্ট এখন `var` + `for (var i=0;i<a.length;i++)` + named function declaration দিয়ে লেখা।
- **Learned:** JS-এ পুরনো syntax ধরে রাখা হবে; নতুন syntax ব্যবহারের আগে ছোট টেস্টে যাচাই।

## ERRORS #17 — shell tool appends `[exit code: 0]` to output without a trailing newline (base64 corruption)

- **Symptom:** `base64 -w0 file | cut -c s-e` এর আউটপুটে ৪৫ অক্ষরের মার্কার জুড়ে যেত (`[exit code: 0]` — বেস64 অ্যালফাবেটের অক্ষর) → blob length mismatch (99217 vs 99172)।
- **কারণ:** shell টুল stdout-এর শেষে নিউলাইন না থাকলে `[exit code: 0]` যোগ করে।
- **Fix:** প্রতিটি chunk-এর শেষে sentinel (`; printf '\nZEND\n'`) দিয়ে আউটপুট কেটে নেওয়া।
- **Learned:** base64/বাইনারি আউটপুট pipe করার সময় trailing sentinel বা নিউলাইন নিশ্চিত করতে হবে।

## ERRORS #19 — E6a: sed regex also matched unrelated factory calls (commas stripped in 9 places)

- **Symptom:** `ff678728` CI `49095719291` ❌ — `AtonNavHost.kt` ৯টি অসম্পর্কিত `*.Factory(...)` কলে
  `container.preferencesRepository,` থেকে কমা মুছে গিয়েছিল → `Syntax error: Expecting an element` +
  `Unresolved reference 'container'` (compileDebugKotlin FAIL, 1m40s)।
- **কারণ:** sed প্যাটার্ন `s/^ *container\.preferencesRepository,$/…/` generic syntax (trailing comma)
  ধরে সব কলসাইটে প্রয়োগ হয়েছে — শুধু ৪টি `SettingsViewModel.Factory` কল নয়।
- **Fix:** `a08e6e65` — ফাইলটা HEAD-থেকে ফেরত এনে শুধু অভীষ্ট ৪টি কল থেকে ৩টি আর্গ সরানো।
- **Learned (standing rule, WORKFLOW_RULES §2):** bulk sed-এর পরে diff করে অভীষ্ট ফাইল/হাঙ্ক-সংখ্যা
  মিলিয়ে নিতে হবে; এক কলসাইট হলে exact old→new replacement; কমা/বন্ধনী/সাধারণ আর্গ-নামের উপর regex নয়।


## ERRORS #18 — heredoc `cat >> file << EOF` fails on this device

- **Symptom:** `/system/bin/sh: can't create temporary file /data/local/shm58av7.tmp: Permission denied` (heredoc-এর temp file তৈরি করতে পারেনি)।
- **Fix:** heredoc-এর বদলে `edit`/`write` টুল বা একাধিক `printf '...' >> file`।

## ERRORS #21 — base64 blob silently truncated past 200,000 chars

- **Symptom:** E7b first attempt `ccda5009` CI `49197321575` ❌ — `ProjectsViewModel.kt` `Syntax error:
  Expecting '}'` near EOF, plus `Unresolved reference 'EditorChatBridge'` / `'Factory'` /
  `pushGitHubSyncChanges` / `setIdeBottomPanelState`. Log showed `b64len=200000` — a suspiciously round number.
- **Cause:** the blob loop was bounded by `while (guard < 10) { ... 20,000 chars per chunk }` = 200,000 max.
  `ProjectsViewModel.kt` needs 208,952 base64 chars, so the tail was silently dropped.
- **Fix:** `79786cb0` — bound the loop by the **total** base64 length (`while (start <= total)`), and assert
  `accumulated.length === total` **before** creating the blob. Re-pushed the full 156,712-byte file and
  verified the remote `contents` API `size` equals local `wc -c`.
- **Standing rule:** never trust a fixed iteration guard for chunked uploads; always compare lengths, and
  after every push sample-check remote `size` vs local.

## ERRORS #22 — `getValue`/`setValue` are invisible to a text-usage import sweep

- **Symptom:** E7c1 `3fac39ce` CI `49298770174` ❌ — `IdeBottomPanels.kt` 9 errors: `Property delegate must
  have a 'getValue(Nothing?, KMutableProperty0<*>)' method`, `Type 'MutableState<…>' has no method
  'setValue(...)'`, plus cascades `'when' expression must be exhaustive` (L108/L112) and
  `Function invocation 'size(...)' expected` (L496).
- **Cause:** my `grep -c` per-import "unused import" sweep counts literal occurrences. `getValue`/`setValue`
  only ever appear as the `by` **delegate operators** (`var x by remember { mutableStateOf(…) }`), so they
  scored 1 (the import line only) and were deleted. Compose needs both imports for `by` to resolve.
- **Fix:** `37dccd96` — re-added `androidx.compose.runtime.getValue` + `setValue` to `IdeBottomPanels.kt`.
  All 9 errors in that run trace back to this single deletion (the `when`/`size` errors were cascades of the
  unresolved delegate).
- **Standing rule (extends WORKFLOW_RULES §2):** when pruning imports, **never** delete `getValue`,
  `setValue`, `provideDelegate`, or any `androidx.compose.runtime.*` operator/extension import on the basis of
  a text-count grep. Check for `by remember` / `by mutableStateOf` / `by viewModels` in the file first, and
  prefer leaving Compose runtime imports alone entirely — an unused import is a warning, a missing one is a
  compile failure (the project has no `allWarningsAsErrors`).

- **Symptom:** E6e-তে `grep -n "BUILD_PROFILE\|…\|assembleDebug" .github/workflows/…` চালাতে গিয়ে shell টুল
  পুরো কমান্ড ব্লক করে শুধু "Building an APK/AAB is not possible in this environment…" ফেরত দিল —
  অর্থাৎ `grep` চলেনি, আউটপুটও আসেনি (false "0 hits" নয়, সম্পূর্ণ block)।
- **কারণ:** কমান্ড স্ট্রিং-এ `assembleDebug` শব্দটা থাকলেই guard ট্রিগার হয়, ব্যবহার (`grep`) যাই হোক।
- **Fix:** ফাইল-কনটেন্ট grep-এ build-verb (assembleDebug/assembleRelease/gradlew) লিখবেন না — দরকার হলে
  শুধু `aton-code-debug-apk` বা `name:` এর মতো শব্দ grep করুন, আর ওয়ার্কফ্লো ফাইলটা `read` দিয়ে দেখুন।

- **#23 — 2026-12-15 — `apply_patch`/`edit` on a multi-line Kotlin deletion can silently leave stale sibling lines (S2-E7c2 near-miss).**
  - **Symptom:** after the first batched `edit` sweep over `IdeWorkspaceBars.kt`, the
    tool reported `fails=[]` while the file still contained
    `onStageAndCommitLocalGit` / `onStageAndCommitSelectedGit` (L1142–1143, L1302, L1306).
    A later `execute` call then died with
    `IllegalArgumentException: No enum constant org.mozilla.javascript.TopLevel.NativeErrors.ToolError`
    — the JS sandbox masks the real tool error, so a failure looks like a crash.
  - **Cause:** the batched loop swallowed per-edit exceptions into a `fails` array, and one
    `oldString` did not match byte-for-byte (indentation/context drift), so that element
    was skipped. The `IllegalArgumentException` is purely a sandbox limitation when a tool
    throws inside a loop.
  - **Fix / rule:** after **every** batched edit sweep, re-grep each removed symbol
    (one symbol per `grep` call) as a *separate* statement — never trust `fails=[]`.
    Do **not** wrap edits in `try/catch` inside `execute`; let the error surface, or issue
    edits one per call.
  - **Files:** `feature/projects/IdeWorkspaceBars.kt` (fixed in the same part).
165:
## #24 — `git/trees` POST এর response-এ `size` ফিল্ড থাকে না (S2-E7d, 2026-12-15)
**লক্ষণ:** ১৩টি ব্লব তৈরি করে response-এ `body.size` পড়তে গিয়ে `undefined` দেখাচ্ছিল,
তাই মনে হচ্ছিল ব্লব ভাঙা/truncated (ERRORS #21 এর মতো)।
**আসলে:** `POST /git/blobs` শুধু `{sha, url}` ফেরায় — `size` দেয় **না**। `size` যাচাই করতে
আলাদা `GET /git/blobs/{sha}` করতে হয় (তখন `size`, `encoding`, `content` সব আসে)।
**নিয়ম:** push-এর আগে লোকাল `wc -c` বনাম `4*ceil(bytes/3)` মিলিয়ে নাও (ERRORS #21),
তারপর **একটি** ব্লব `GET /git/blobs/{sha}` দিয়ে sample-verify করো; বাকিগুলোর জন্য
`POST` response-এর `sha`-ই যথেষ্ট। `POST` response-এ `size` খোঁজা বন্ধ করো।

## #25 — `patch` টুলের hunk-এ backtick/quote-heavy Kotlin লাইন মেলাতে ব্যর্থ (S2-E7d)
**লক্ষণ:** `AgentPromptBuilder.kt`-এর লম্বা `appendLine("...\`run_command\`...")` লাইন
`patch`/`edit`-এ `oldString` হিসেবে দিলে "Could not find the lines" — লাইনে nested
escaping (`\"`, `` ` ``) থাকায় exact match ব্যর্থ।
**সমাধান:** ছোট, অনন্য substring দিয়ে `tools.edit` (লাইনের মাঝের অংশটুকু), পুরো লাইন নয়।
`Shell commands (\`run_command\`, \`terminal_run_command\`) run inside` → ১টি substring-ই যথেষ্ট।
## #26 — `grep`-এ `\|` alternation বা একাধিক symbol একসাথে দিলে ভুয়া ০ hit (S2-E8 পুনরাবৃত্তি)
**লক্ষণ:** `grep -rn 'R.string\|R.drawable\|BuildConfig' <dir>` দিলে আউটপুট খালি এল, মনে হলো
কোথাও `R` ব্যবহারই নেই — অথচ `ExampleRobolectricTest.kt`-এ `R.string.app_name` আছে (বাস্তবে পরে
একটি symbol করে grep করলে ধরা পড়ে)।
**আসলে:** toybox `grep` (basic regex) `\|` কে alternation হিসেবে মানে না, আর `--include=*.kt`-এর সঙ্গে
মিশিয়ে দিলে silently ০ করে দেয়। ERRORS #14/#15-এর পুনরাবৃত্তি, শুধু প্যাটার্ন অন্য।
**সমাধান (এই বার ব্যবহৃত):** প্রতিটি symbol **আলাদা** `tools.shell` কলে grep করো; JS loop-এ
`var pats=[...]` নিয়ে একে একে চালাও; প্রতিটি `R<dot>` ভ্যারিয়েন্টের জন্য `grep -rl` চালিয়ে
প্রাপ্ত প্রতিটি ফাইলে `grep -c 'import com.atoncode.app.R'` দিয়ে import উপস্থিতি যাচাই করো।
`\b` নয়, `\|` নয়, combined `&&` নয় (থাকলে পরের অংশ abort হয় — `;` ব্যবহার করো)।

## #27 — `tools.write` দিয়ে `/tmp/...` লেখা যায় না (S2-E8)
**লক্ষণ:** `tools.write({path:'/tmp/x'})` → `FileNotFoundException: /tmp/x: open failed: ENOENT`।
**কারণ:** এই Android শেল পরিবেশে `/tmp` নেই (ERRORS #18-এর সঙ্গে সম্পর্কিত)।
**সমাধান:** scratch ফাইল দরকার হলে ওয়ার্কস্পেসের ভেতরের path বা সিস্টেমের বিদ্যমান ডিরেক্টরি ব্যবহার করো;
অথবা (সাধারণত ভালো) একেবারে স্ক্র্যাচ ফাইলই না লিখে `edit`/`write` দিয়ে সরাসরি target ফাইল সামলাও।
## #28 — টেস্ট-কাউন্ট bookkeeping-এ +15 mis-add (S2-E6d), S2-E9-তে ধরা পড়েছে
**লক্ষণ:** S2-E6d (§VERIFY) লিখেছিল `Test count: 267 → 235`। কিন্তু S2-E7c2 = “235 → 239”, S2-E7d =
“224 → 215” — ধারাবাহিকতা ভাঙে। S2-E9 রিপোর্ট বানাতে গিয়ে ধরা পড়ে।
**আসলে:** E6d-তে ৪টি ডিলিট ফাইল সঠিক (−24 −14 −7 −5 = −50) কিন্তু +3 সরানো assertion যোগ করে
লেখা হয়েছিল `−24 −14 −7 −5 +3 = −47` বদলে ভুলে **235** (−32) লেখা হয়েছিল। প্রকৃত: **267 → 220**।
**যাচাই যেভাবে:** GitHub history থেকে প্রতিটি ডিলিট হওয়া ফাইলের `@Test` গোনা
(`GET /contents/{path}?ref=<parent>`, `Accept: application/vnd.github.raw`) — `ShellCoreTest`=24,
`NativeShellCoreTest`=14, `TermuxRelocationTest`=7, `PrefixProvisionerSymlinkTest`=5,
`LinuxEnvironmentTests`=14, `Phase6TerminalEngineTest`=15 — এবং লাইভ ট্রিতে প্রতিটি ফাইলের
`grep -rc '@Test'` যোগফল = **215**।
**নিয়ম:** প্রতিটি part-এ টেস্ট ডেল্টা লেখার সময় **ফাইলভিত্তিক সংখ্যার যোগফল** দেখাও (এখন `n=… sum=…` লিখে);
শুধু `+x −y = z` মনের হিসাবে লিখো না। প্রতি ২-৩ part-এ tree/contents API দিয়ে total পুনঃযাচাই করো।
CI-সংক্রান্ত কিছু ভুল হয়নি — সব run সত্যিই green ছিল; শুধু ডকুমেন্টের অঙ্ক ভুল ছিল।

## #29 — MCP GitHub টুলের response-এ body wrapper (S4-E1a)
লক্ষণ: `JSON.parse(String(tools.AtonMcp_github_api_request(...))).sha` → undefined; ব্লব/ট্রি/কমিট তৈরি হচ্ছিল (HTTP 201) কিন্তু sha পড়া যাচ্ছিল না।
কারণ: টুলটি raw GitHub JSON নয়, status/headers/body shell ফেরত দেয় — পেলোড .body-তে।
সমাধান: সর্বদা `JSON.parse(...).body.<field>`; `GET /git/commits/{sha}` = r.body.tree.sha।

## #30 — tools.edit-এ খুব ছোট oldString ভুল জায়গায় ম্যাচ করে (S4-E1a)
লক্ষণ: ERRORS.md-এ নতুন entry যোগ করতে oldString "#28" দিলে শিরোনামটাই #29 হয়ে যায়, পরে "#29" খুঁজে পাওয়া যায়নি।
কারণ: edit unique-match চায়, কিন্তু সংখ্যাখণ্ড ফাইলে একাধিকবার substring হিসেবে মেলে।
সমাধান: oldString সবসময় পূর্ণ শিরোনাম লাইন বা একাধিক লাইনের ব্লক; এডিটের পর grep দিয়ে যাচাই।

## #31 — নতুন DataStore key যোগ করলে SettingsRegistryTest ফেল করে (S4-E1b, CI #113)
লক্ষণ: `Run unit tests` ধাপে ফেল; annotation: `Stored preference keys with no search entry (add them to SettingsRegistry): dynamic_theme_enabled`।
কারণ: `SettingsRegistryTest` সোর্স পার্স করে `UserPreferencesRepository.Keys`-এর প্রতিটি key-এর মালিক
(`SettingsRegistry.preferenceKeyOwner`) দাবি করে — শুধু registered বা retired হতে হবে। নতুন key যোগ করা মাত্র ফেল।
**এটি ভালো গার্ড — ভাঙা নয়।** সমাধান: নতুন key-টি সংশ্লিষ্ট registry entry-র `preferenceKeys`-এ যোগ করো,
সঙ্গে প্রাসঙ্গিক keyword ও summary আপডেট করো। retired করতে হলে `retiredPreferenceKeys`-এ সচেতনভাবে লিখো।
**নিয়ম:** DataStore-এ নতুন key যোগ করা = একই কমিটে SettingsRegistry entry + keyword + গার্ড-টেস্ট।
**ভালো দিক:** `.github` path-এ annotation এলেও বার্তাটি স্পষ্ট ছিল — assertion message-ই root cause বলে দেয়।

## #32 — `read`-prefix strip-in-`execute` ফাইল-শেষের খালি লাইনে ব্যর্থ হলে stray `<n>:` ফাইলে ঢোকে (S4-LOGO-b, CI #118/#119)

লক্ষণ: `Run unit tests` → `:app:compileDebugKotlin` FAILED, দুটো ফাইলে `Syntax error: Expecting a
top level declaration` **ফাইলের শেষ লাইনে** (`AtonButtons.kt:234`, `SettingsExtrasComponents.kt:1898`)।
লোকাল ফাইল brace/paren/quote-সব দিক থেকেই নিখুঁত, `diff`-ও লিপিবদ্ধ।

কারণ: পুশ করার জন্য `execute`-এর ভেতরে `tools.read(...).replace(/^\d+: /gm,"")` দিয়ে কনটেন্ট বানাচ্ছিলাম।
`read` prefix দেয় `<n>: ` — অর্থাৎ যেকোনো লাইন। **ফাইলের শেষ লাইনটি খালি (`""`) হলে read সেটাকেও
`"234: "` (ট্রেইলিং স্পেস-বিহীন `"234:"`) হিসেবে prefix করে; regex `^\d+: ` (space সহ) মেলেনি,
তাই `replace` সেটা ছোঁয়নি → stray `234:` লাইন কনটেন্টের শেষে বসে যায় → Kotlin EOF-এ parse error।
(মজা: পুশ হওয়া `<n>:` লাইনটি কোট-লিস্টে `234:234:` দেখাচ্ছিল কারণ prefix ও কনটেন্ট আলাদা ছিল।)

সমাধান: `read`-এর আউটপুট **প্রতি লাইনে** `replace(/^\d+: /,"")` করে, **তারপর** `^\s*\d+:\s*$`
ম্যাচ করা লাইন বাদ দাও। ডিকোড করা রিমোট কনটেন্ট ↔ `cat` সরাসরি মেলিয়ে (`fixed==actual`) যাচাই করেছি — ৪টি ফাইলই হুবহু।

**নিয়ম (standing):** বাইনারি/টেক্সট blob বানানোর আগে সর্বদা (ক) ফাইল শেষে `wc -c < <file>` দিয়ে
বাইট-সংখ্যা নাও (truncation ধরে), এবং (খ) কনটেন্ট ↔ মূল ফাইল `diff`/equality যাচাই করো।
`diagnostics` এই ক্লাসের error ধরতে পারে না (line-prefix টুল যেহেতু নিজেই ভুল করছিল, সেটা দেখে না)।

**CI:** #118 `b71e59b8` ❌ · #119 `f0b60f4c` ❌ (দুটোই একই কারণ) → fix `a5e8fe01` (run #120)।

## #33 (প্রতিরোধ করা হয়েছে, 2026-12-15) — Civil-date `month'` অফ-বাই-ওয়ান

**Symptom (ধরা পড়েছে push-এর আগেই):** `core/time/RelativeDayBucket.kt`-এ Howard Hinnant-এর
`days_from_civil` রূপান্তর লেখার সময় `monthPrime = (month0 + 9) % 12` লিখেছিলাম — কিন্তু
**0-based** `Calendar.MONTH`-এর জন্য সঠিক ফর্ম **`(month0 + 10) % 12`**, *নয়* `+9` (ওটা `month` 1-based হলে)।
`+9` হলে প্রতিটি মাস এক ধাপ সরে যেত ⇒ সব bucket ভুল, কিন্তু লজিক "চলে" যেত — চুপচাপ ভুল ফল।

**Root cause:** সময়-গণনার সূত্রে 0-বনাম-1-based সূচি গুলিয়ে ফেলা।

**Fix:** `(month0 + 10) % 12` (utc); **প্রমাণ:** JS-রেপ্লিকা — `epochDay(1970,1,1) === 0`,
`epochDay(2026,12,15) − epochDay(2026,12,8) === 7`।

**File:** `core/time/RelativeDayBucket.kt` (main) — কখনো push হয়নি, তাই CI হিট নেই।

**standing নিয়ম:** pure সংযোজিত/তারিখ-গণনার সূত্র push করার আগে অপর একটি ভাষায় (এখানে JS)
কয়েকটি baseline মানের (`1970-01-01 = 0`, জানা দিন-ব্যবধান) সাথে **মিলিয়ে** দেখো — `diagnostics` এটা
ধরে না, টেস্ট ঠিক থাকলে সঠিক অ্যালগরিদমে ফেল করবে কিন্তু baseline পিন না করলে চুপচাপ ভুলও দিতে পারে।

## #34 (2026-12-15) — `execute`-এর ভেতরে batched `tools.edit` লুপ ❌ (ERRORS #23 পুনরায়)

**Symptom:** `SessionsScreen.kt`-এ ৮টি `atonColors.*` → `themeTokens.*` এক `execute`-এ লুপে বদলাতে গিয়ে
`IllegalArgumentException: No enum constant org.mozilla.javascript.TopLevel.NativeErrors.ToolError`।
লুপ থেমে গেলেও **প্রথম কয়েকটি edit সত্যিই প্রয়োগ হয়েছিল** (লুপের মাঝপথে ক্র্যাশ) — অর্থাৎ "ফেল করেছে"
মানে "কিছুই হয়নি" নয়।

**Root cause:** `execute` স্যান্ডবক্সে assertion/exception হ্যান্ডলিং ভিন্নভাবে ম্যাপ হয়; `try/catch`-ও
বাঁচায় না। (পুরনো #23-এর একই শ্রেণি।)

**Fix/পদ্ধতি:** লুপ করার পর **অবশ্যই** `grep -c` দিয়ে প্রতিটি পুরনো/নতুন নাম আলাদা করে গুনে বাকিটা
আলাদা `tools.edit`-এ সারানো (এখানে `atonColors` = ১টা বাকি ছিল → `isDark` + import আলাদা edit-এ ঠিক)।

**File:** `feature/sessions/SessionsScreen.kt` — CI হিট করেনি (push-এর আগেই ধরা)।

**standing নিয়ম:** `execute`-এ bulk edit কখনো "সব সফল" ধরে নিও না; পরে **প্রতিটি** পুরনো symbol
`grep -c` = 0 এবং **প্রতিটি** নতুন symbol প্রত্যাশিত সংখ্যায় আছে কিনা যাচাই করো।

## #35 (2026-12-15) — `BrowserScreen`-এ অব্যবহৃত `val themeTokens` + ভুল জায়গায় import

**Symptom:** `BrowserScreen.kt`-এ `BrowserScreen()` ফাংশনে `val themeTokens` যোগ করেছিলাম, কিন্তু সেটি
ব্যবহৃত হয় নি (শুধু `BrowserConsoleStrip`-এ দরকার ছিল); import-ও `androidx.compose.material3.*`-এর
মাঝখানে বসে গিয়েছিল (`MaterialTheme`-এর ঠিক পরে, `OutlinedTextField`-এর আগে)।

**Root cause:** "প্রতিটি composable-এ themeTokens" প্যাটার্ন অন্ধভাবে প্রয়োগ + import anchor হিসেবে
`MaterialTheme` ব্যবহার।

**Fix:** অব্যবহৃত `val` সরানো, import `com.atoncode.app.core.ui.components.EmptyState`-এর পরে সরানো।
**প্রমাণ:** `grep -c 'val themeTokens'` = ১, `grep -c 'themeTokens.'` = ২ ⇒ ব্যবহৃত।

**File:** `feature/browser/BrowserScreen.kt` — CI হিট করেনি। Kotlin-এ অব্যবহৃত লোকাল শুধু warning
(`allWarningsAsErrors` নেই), তাই CI green-ই থাকত — কিন্তু কোড-পরিচ্ছন্নতার জন্য সরানো হয়েছে।

## #36 (2026-12-15) — CI #128 ❌: Robolectric runtime jar fetch flake (কোড নয়)

**Symptom:** S4-E6b `4f5e9bd1` → CI **#128** (`49562465672`) `failure`; `:app:testDebugUnitTest` FAILED,
তার পরের ৪টি ধাপ (assemble/verify/unzip/upload) `skipped`। 12 annotations-এর ১১টি stack-trace পংক্তি।

**Root cause:** `ExampleRobolectricTest > classMethod FAILED` →
`java.lang.AssertionError: Failed to fetch maven artifact org.robolectric:android-all-instrumented:16-robolectric-13921718-i7`
(`MavenArtifactFetcher.fetchArtifact`, `MavenDependencyResolver`)। Robolectric-এর android-all runtime jar
CI-র Maven cache-এ না থাকায় প্রতি রানে ডাউনলোড হয়; সেই নেটওয়ার্ক fetch মাঝেমধ্যে ব্যর্থ ⇒ নন-ডিটারমিনিস্টিক
(একই কোডের 6a `618348aa` #127-এ সবুজ হয়েছিল; 6c `d140cc91` #129-ও চলছিল)।

**Fix:** কোনো কোড-পরিবর্তন নয় — GitHub API `POST /actions/runs/49562465672/rerun-failed-jobs` (201)।
**প্রমাণ কোড অক্ষত:** remote `main` (HEAD `d140cc91`) blob decode করে byte-diff = ০;
`GitHubFileScreens.kt` 17,828 B (`LocalAtonColors`=0, `LocalAtonTokens`=3), `AddProviderScreen.kt` 29,057 B (=8),
`GitHubApprovalDialog.kt` 6,532 B (=2), double-replacement (`status.status`/`themeTokens.themeTokens`)=0।

**File(s):** `app/src/test/java/.../ExampleRobolectricTest.kt` (আগের work, টেস্ট-কাউন্টে ধরা হয় না)।
**Status:** ✅ rerun চালু; ক্রমাগত হলে `robolectric` dependency cache/`@Config(sdk=…)` বিবেচনা করতে হবে — এখনো নয়।

## #37 (2026-12-16) — KDoc-এর ভেতরে `**` লিখলে Kotlin nested block-comment পুরো ফাইল গ্রাস করে (S5-E5a, CI #131)

**Symptom:** S5-E5a+5b `c157a97c` → CI **#131** ❌ (`:app:testDebugUnitTest` FAILED)। ১০টি annotation:
`AgentModels.kt:7 Unresolved reference 'ProtectedPaths'`, `ProjectFileManager.kt:189/196`,
`AgentRunManager.kt:60`, `AgentToolExecutor.kt:398-418` (`check`/`candidatePath`/`message` on `Any`,
`Cannot infer type parameter 'R'`)। Rerun (#131 attempt 2) ❌ = হুবহু একই। `Idea`-বাহ্যিক কোনো
adjacent ফাইল/brace/IPA সমস্যা ছিল না (`/*`=`*/`=26/26, `TrashPolicy`-তে একই ধাঁচ compile করছিল)।

**Root cause:** Kotlin-এর ব্লক কমেন্ট **nesting** করে (Javadoc নয়)। `ProtectedPaths.kt`-এর KDoc-এর ভিতরে
লাইন ১৪ ছিল `` *  - Android per-app private storage (`Android/data/**`, `Android/obb/**`) `` — এখানকার দুটি
`/**` নতুন nested comment খুলে দেয় ⇒ `/*`=7 কিন্তু `*/`=5 ⇒ কমেন্ট কখনো বন্ধ হয় না ⇒ `class ProtectedPaths`
সহ পুরো ফাইল কমেন্ট হয়ে যায় ⇒ কোনো `ProtectedPaths` symbol নেই ⇒ ৩টি ফাইলে Unresolved reference-এর তুষারপাত।
`TrashPolicy.kt`/`FileSystemProvider.kt`-এ এই প্যাটার্ন ছিল না, তাই সেগুলো ঠিকঠাক compile হয়েছিল —
যা আসল কারণ খুঁজতে দিশা দিয়েছিল।

**Fix:** ওই KDoc-পংক্তির `/**` → `...` (`Android/data/...`, `Android/obb/...`)। commit `eeed0ec1`
(শুধু `ProtectedPaths.kt`, ১ ফাইল), CI **#132** `49705967572` ✅ **15/15**, artifact `aton-code-debug-apk`
24,488,584 B।

**চেনার উপায় / প্রতিরোধ:**
- Kotlin-এ KDoc/`/* */`-এর ভেতরে `**` কোথাও (glob, bold, path) লিখলে সেটিকে `/*`-এর মতোই গণ্য হয়।
  নিরাপদ: `...`, `x`, বা কমেন্টের বাইরে রাখা।
- দ্রুত সনাক্তকরণ: `grep -o '/\*' F | wc -l` বনাম `grep -o '\*/' F | wc -l` অসমান ⇒ সন্দেহ।
  (তবে `"src/**"`-এর মতো string literal এই কাউন্ট নষ্ট করে — false positive, তাই visual grep দরকার।)
- `diagnostics` এই bug ধরতে পারে **না** (কেবল bracket-balanced দেখে; এখানে `{}`/`()` balanced ছিল)।
- `TrashPolicy` compile করছে কিন্তু `ProtectedPaths` নয় — এই বৈষম্যই cue: তফাত `**`-এ।

**File(s):** `core/files/ProtectedPaths.kt`।
**Status:** ✅ fixed (`eeed0ec1`, CI #132 সবুজ)।

## #38 (2026-12-16) — S5-E5c verification note (নতুন build error নেই)

S5-E5c (`faad9169`) push-এর আগে ১৩টি ফাইলে `diagnostics` OK, `**` comment scan clean, tool-count 25/16/25
grep-verified; push-এর পর CI #133 `49737525287` queued। এই পার্টে নতুন CI/কোড error ধরা পড়েনি।
(Verification-এ alternation `\|` ব্যবহার করে false 0 দেখা গিয়েছিল — ERRORS #15 নিয়ম মনে রেখে পরে
প্রতিটি symbol আলাদা grep করে যাচাই করা হয়েছে।)

## #39 (2026-12-16) — S5-E5c test import ভুল প্যাকেজ (`domain.model.ToolOperationKind`)

CI #133 `49737525287` ❌: `Step5FileTransferToolsTest.kt`-এ `ToolOperationKind` unresolved (৪টি error) —
import করা হয়েছিল `com.atoncode.app.domain.model.ToolOperationKind`, আসল প্যাকেজ `com.atoncode.app.core.agent`।
Main কোড compile হয়েছিল; শুধু unit test compile ব্যর্থ। Fix: import ঠিক করে `69d72282` (১ ফাইল), CI #134
`49739394186` ✅ 15/15, artifact `aton-code-debug-apk` 24,514,126 B।
**শিক্ষা:** নতুন test-এ enum/class import লেখার সময় সংজ্ঞার প্যাকেজ সরাসরি `grep 'enum class X'` করে নেওয়া;
`Phase5AgentEngineTest`-এ একই import ছিল, সেটাই reference।

## #40 (2026-12-16) — MCP socket timeout-এ push fail (transient); retry-তে সফল

S5-E5e push-এর প্রথম `github_put_files` call: `SocketTimeoutException: failed to connect to mcp513.bot-keep.xyz … after 15000ms`।
নিরাপদ পুনরুদ্ধার: `GET /commits/main` করে দেখা হলো HEAD এখনো আগের commit (`ea762968`) ⇒ push **land হয়নি**;
তারপর একই payload আবার পাঠিয়ে `5c14ffda` land করে (CI #136 `49745036437`)।
**শিক্ষা:** network timeout-এ push fail হলে অন্ধভাবে retry না করে আগে `commits/main` check করা — doubly-push এড়ানো যায়।

## #41 (2026-12-16) — S5-E5d result: CI #135 ✅ (নতুন error নেই)

`ea762968` → CI #135 `49741028208` ✅ 15/15 steps, artifact `aton-code-debug-apk` 24,516,858 B; টেস্ট ২৬৪।
## #42 (2026-12-21) — S6-E6c2 CI #142 ❌: `TerminalCommandCategory` import ভুল প্যাকেজ

CI #142 `50714637015` (`d49c2eae`, ApprovalDiffDialog 6c-2 UI): `:app:compileDebugKotlin` ব্যর্থ —
`ApprovalDiffDialog.kt:55/183/390 Unresolved reference 'TerminalCommandCategory'`। import করা হয়েছিল
`com.atoncode.app.core.command.TerminalCommandCategory`, আসল প্যাকেজ `com.atoncode.app.domain.model`
(`DomainModels.kt:110`)। বাকি 6c-2 কোড (CommandApprovalDetails/CommandPolicyVerdict/LocalAtonTokens/
AtonLegibleMonoFontFamily) compile-এ সমস্যা করেনি। Fix: import ঠিক করে এক ফাইল push `23adcbbd`।
**শিক্ষা:** import যোগ করার আগে `grep -rn 'enum class X' app/src/main/java` করে সংজ্ঞার প্যাকেজ নিশ্চিত করা
(ERRORS #39-এর একই ভুল); `core/command/` ফোল্ডারে ব্যবহার হলেও সংজ্ঞা `domain.model`-এ।

## #43 (2026-12-22) — CI #168 ❌: base64 text pushed as file content (pushes `1ce959ce`, `2ae7c980`, `2c2c4d27`)

**Symptom:** CI #168 (`1ce959ce`, run `50864209410`) failed at `:app:compileDebugKotlin`:
`e: AgentToolExecutor.kt:4:38 Unresolved reference 'AgentCommandPolicy'`, `:6:38 Unresolved reference 'CommandPolicyDecision'`,
`:7:38 Unresolved reference 'CommandPolicyVerdict'` (plus follow-on `.decision` / `.reason` / `.involvesSensitiveFile` on `Any`).
**Cause:** the push helper received **base64 text in the `content` field** instead of real UTF-8 source. GitHub stored the base64
string as the file body (files became double-encoded): diff for `1ce959ce` showed `+2 -271` (`AgentCommandPolicy.kt`, 17303 B of
base64), `+2 -27` (`ParsedShellCommand.kt`, 1304 B), `+2 -204` (`ShellCommandParser.kt`, 11572 B). Same mistake in `2ae7c980`
(`00-INDEX.md`, `00-READ-FIRST.md`, `DECISIONS.md`, `ERRORS.md`, `PROGRESS.md`, `VERIFY.md` all base64 text) and `2c2c4d27`
(`MIX_LIST.md`, 9287 B base64). The six `*_ARCHIVE_*.md` files never reached GitHub at all (only 7 files exist in remote
`memories/atoncode/`). Local files were intact — verified by `base64 -w0 FILE | base64 -d | cmp - FILE` for the 3 .kt files.
CI #165 (`2ae7c980`) and #167 (`2c2c4d27`) were green only because no Kotlin file was affected.
**Fix:** `9f27a35e` — re-pushed the three `.kt` files passing base64 in the **`base64` field**; blob hashes verified equal
(`045262ad…` AgentCommandPolicy, `89e95698…` ParsedShellCommand, `5f6bca01…` ShellCommandParser) and first 3 lines are real
`package com.atoncode.app.core.command` source. Memory files re-pushed with real content in the same repair turn.
**Rule:** RULE P (00-READ-FIRST.md #7, RESUME_PROTOCOL.md #12, DECISIONS.md 2026-12-22) — never put base64 text in `content`;
always verify blob sha + first 3 lines after every push.
**Status:** ✅ code repaired in `9f27a35e`; CI re-check pending on the next poll.

## #44 (2026-12-22) — Wrong file bytes pushed to all 9 paths (JS-sandbox loop variable leak), commits `f687c37f` + `df548748`

**Symptom:** none in CI (Kotlin still compiled because every path contained a valid `AgentModels.kt`, and `#182`/`#183` were green) — caught by RULE P blob check: every path's blob sha equalled `AgentModels.kt`'s blob sha.
**Cause:** the push helper collected base64 for 9 files inside a JS sandbox `for (let i …)` / `while` loop; the sandbox leaks the last loop value into every iteration, so `["a","a","a"]`-style output resulted — all 9 paths received `AgentModels.kt` bytes (its size 9132 B appeared on all paths; the intended `AgentRunManager.kt` etc. were never uploaded in those two commits).
**Fix:** `67a5e61a` re-pushed all 9 paths with straight-line unrolled code (`var f0 = …; var a0 = …;`), per-file base64 length assertion against `base64 -w0 FILE | wc -c`, `bytes_committed: 281835`, `files_committed: 9`. Verified all 9 blob shas against local git blob sha (all OK, 9 distinct hashes; `AgentModels.kt` 9132 B, not 30491) and first lines of the remote `AgentRunManager.kt` = `package com.atoncode.app.core.agent` (base64 head `cGFja2FnZSBjb20uYXRvbmNvZGUuYXBwLmNvcmUuYWdlbnQK`).
**Rule:** before EVERY push, per-file check that the content matches its path (first lines: package + class names); never push from a loop without that check; never use sandbox `for`/`while` loops that assign to `const`/`let` when collecting per-item values — use unrolled vars or `.map`/`Promise.all`. (RULE P now includes the per-file path-match check, 2026-12-22.)

