# VERIFY — per-step checklist with evidence

> প্রতিটি item: `PASS` / `FAIL` / `NOT TESTED` + evidence (file path, command, result)।

## Step 0 — FIRST ACTION (2026-12-10)

| চেক | ফল | Evidence |
|---|---|---|
| `MASTER_PROMPT.md` word-for-word সেভ | PASS | `memories/atoncode/MASTER_PROMPT.md` (231 লাইন) |
| `PROGRESS/DECISIONS/ERRORS/VERIFY` টেমপ্লেট | PASS | একই ফোল্ডারে ৪টি ফাইল |
| Folder path user-কে বলা | PASS | `/storage/emulated/0/ClosedCodeProject/memories/atoncode/` |

## Step 1 — Audit (no code)

### ১. কোড-বেস আকার
| চেক | ফল | Evidence |
|---|---|---|
| `.kt` ফাইল / LOC | PASS | `find java -name '*.kt'` → 220 · `wc -l` → 93,224 |
| টেস্ট ফাইল | PASS | `find test androidTest -name '*.kt'` → 39 (12,173 LOC) |
| applicationId / targetSdk | PASS | `app/build.gradle.kts`: `aton.codes` (10), `targetSdk = 28` |

### ২. Theme
| চেক | ফল | Evidence |
|---|---|---|
| theme ফাইল | PASS | `core/ui/theme/{Color,IdeColors,Theme,Type}.kt` (46/209/212/129 লাইন) |
| `AtonCodeTheme` সত্যিই apply | PASS | `com/example/MainActivity.kt:31` |
| দুটো CompositionLocal একসাথে | PASS | `Theme.kt:201-204` |
| hard-coded `Color(0x…)` মোট | PASS | `grep -rn 'Color(0x'` → **২৪৯** |
| বাইরে hard-coded — ফাইল সংখ্যা | PASS | **৯ ফাইল**: SyntaxHighlighter ৫৩, FileTypeIcon ১৬, AtonCards ১৬, TerminalAnsiParser ১৬, ProjectTreeComponents ১৩, EditorOverlays ৩, ProjectEditorChrome ২, ProjectIdeDialogs ১, IdeWorkspaceScreen ১ |
| brand রঙ আলাদা করা | PASS | FileTypeIcon ১৬ + AtonCards ১৬ = ৩২টি flavor/brand ⇒ token নয় |
| theme-এর বাইরে `Color.White/Black` | PASS | `grep` → **০** |
| seed→derive / gallery / contrast / manager | FAIL (missing) | কোনো ফাইলে নেই |
| terminal + syntax theme-ভিত্তিক | FAIL | `TerminalAnsiParser.kt:13-33` fixed · `SyntaxHighlighter.kt` fixed |
| editor app-theme মানে | FAIL | `IdeWorkspaceScreen.kt:143` + `CodeEditorView.kt:343` → `IdeColors.forScheme(editorColorScheme, …)` |
| `AtonSpacing` ব্যবহৃত | FAIL | `grep AtonSpacing\.` → **০** |
| `onPrimary` contrast (current dark) | FAIL | `Color.White` on `#3B82F6` = **৩.৬৮:১** (<৪.৫) |

### ৩. Navigation / shell
| চেক | ফল | Evidence |
|---|---|---|
| route সংখ্যা | PASS | `Routes.kt` ১৩ `@Serializable` + ১৬ `composable<>` |
| shell প্যাটার্ন | PASS | `AtonNavHost.kt:140` Scaffold + `NavigationBar`/`NavigationRail`, ৩ tab |
| drawer | FAIL (missing) | `Drawer` import/usage নেই |
| Browser/Preview screen | FAIL (missing) | `android.webkit` import = ০ (AntiGem-এ `ui/browser/` ২২ ফাইল) |
| Terminal screen route | FAIL | `feature/terminal/TerminalScreen.kt` (559) route করা নেই |

### ৪. Settings
| চেক | ফল | Evidence |
|---|---|---|
| search bar | PASS | `SettingsScreen.kt:453` `settings_search_input` |
| group গঠন | PASS | AI / Agent / Workspace / App (`:574`) |
| registry / deep-link | FAIL | হাতে-লেখা `matches(...)`; registry নেই |
| preference key সংখ্যা | PASS | `UserPreferencesRepository.kt:145-205` → ~৫৫ key |

### ৫–৭. Run / Toolchain / Checkpoint
| চেক | ফল | Evidence |
|---|---|---|
| run config load/detect/execute | PASS | `IdeRunConfigManager` (`.aton/run.json`) + `ProjectsViewModel.runSelectedConfiguration` |
| APK install / `am start` / logcat | FAIL (missing) | grep → ০ (AntiGem-এ `data/adb/` ৬ ফাইল) |
| Linux rootfs install | PASS | `LinuxEnvironmentSection.kt` + `core/linux/` ৪ ফাইল |
| component-wise toolchain | FAIL (missing) | — |
| checkpoint / agent memory / crash handler | FAIL (missing) | grep → ০ |

### ৮. Build / test execution
| চেক | ফল | Evidence |
|---|---|---|
| `./gradlew test` | **NOT TESTED** | sandbox-এ JDK/Gradle/Android SDK/python3 নেই |
| unit test ফাইল বিদ্যমান | PASS | ৩৮টি `test/java/com/example/*.kt` |

### ৯. AntiGem structure (rev2, tree API)
| চেক | ফল | Evidence |
|---|---|---|
| repo সত্যি + license | PASS | `api.github.com/repos/antigem/antigem` → GPL-3.0, `standalone`, Kotlin |
| main `.kt` / `ui` / `theme` | PASS | ৭০৫ / ৩৬২ / ১১ |
| সোর্স কোড পড়া | **ইচ্ছাকৃতভাবে হয়নি** | GPLv3 — শুধু path/structure |

## Step 2 — Theme & colour system (Phases A–F) — COMPLETE 2026-12-11

> **প্রধান প্রমাণ:** GitHub Actions **run #75 = success** — `:app:testDebugUnitTest`
> (৪৬ JVM test, নতুন ৮টি সহ) + `:app:assembleDebug` + ৬টি APK-content assertion সব পাস;
> artifact `aton-code-debug-apk` (১৩৭.৮ MB)।
> ⚠️ এই sandbox-এ JDK/Gradle/SDK নেই ⇒ lokal build/run হয়নি; নিচের item-গুলো কোড-পড়া,
> `grep`, `diagnostics` (syntax only) ও CI-এর সমন্বিত ফল।

### ২.১ Plan phase (done আগেই)
| চেক | ফল | Evidence |
|---|---|---|
| Phase A–D | PASS | `STEP2_PLAN.md` §A–D; ৩টি প্রশ্নের উত্তর "সুপারিশ" |

### ২.২ নতুন theme core
| চেক | ফল | Evidence |
|---|---|---|
| `Contrast.kt` (WCAG helper) | PASS | `AA_TEXT=4.5`, `AA_LARGE=3.0`, `ratio/relativeLuminance/passes/ensureContrast/bestOn` |
| `AtonTokens.kt` + ৯ token group | PASS | `AtonSurface/Text/Line/Accent/Status/Chat/Code/Editor/Terminal/Syntax`; `Color(0x…)` — **০** |
| `ThemeSeed.kt` (১৬ hex) | PASS | `@Serializable`, `parse/toHex`; gallery/dialog-এর সব accessor বিদ্যমান |
| `BuiltInThemes.kt` | PASS | `aton_dark`/`aton_light` + `byId/idOf/all/default` |
| `ThemeDerive.kt` | PASS | সব pair `ensureContrast` হয়ে যায়; syntax seed-এর accent থেকে derive |
| `ThemeManager.kt` | PASS | shared DataStore; `stateFlow/tokensFlow/setActiveTheme/upsert/delete/duplicate` |

### ২.৩ নতুন UI + navigation
| চেক | ফল | Evidence |
|---|---|---|
| `ThemeGalleryScreen.kt` | PASS | gallery + `theme_card_<id>`; CI compile OK |
| `ThemeEditorDialog.kt` | PASS | ১৪ hex field + name + dark switch; signature gallery-র সাথে মেলে |
| Route + wiring | PASS | `Routes.ThemeGalleryRoute`; `AtonNavHost.kt:441,446-456`; `SettingsAppScreen`/`AppearanceSectionCard(onOpenThemeGallery)` |
| `SettingsViewModel` theme API | PASS | আলাদা `themeState` StateFlow — ৫-source `uiState` combine অপরিবর্তিত |

### ২.৪ Migration / compat
| চেক | ফল | Evidence |
|---|---|---|
| পুরনো call-site অটুট | PASS | `LocalAtonColors`/`AtonSemanticColors` shim (1300+ site অপরিবর্তিত); CI pass |
| শুধু theme files hard-coded | PASS | `ThemeGuardTest` allow-list (১০ ফাইল) — CI-তে পাস |
| Slot-table safety | PASS | `Theme.kt`-এ `remember` একটাই, `when`-এর বাইরে |

### ২.৫ Contrast (WCAG 2.1) — JS numeric check
| চেক | ফল | Evidence |
|---|---|---|
| Syntax ২৪/২৪ pair | PASS | Dark ৪.৭৫–১৯.১৫ : Light ৪.৬২–১৭.৫৭ (সবই ≥৪.৫) |
| Text/accent/status পুনঃযাচাই | PASS | **০ failure**; dark primary `#6B76F5` on `#121214` = ৪.৯৩; onPrimary = ৫.১৫ |
| Low-contrast seed auto-correct | PASS | `#141414` text → ৪.৮৭৬:১ |
| hex round-trip | PASS | `toHex(parse("#6B76F5")) == "#6B76F5"` |
| CI-তে contrast test | PASS | `ThemeSystemTest` ৮টি — CI run #75 success |

### ২.৬ Build / test (CI, sandbox-এর বাইরে)
| চেক | ফল | Evidence |
|---|---|---|
| `:app:compileDebugKotlin` | PASS | run #75 step 9–10 success (run #74-এ ২টি error ছিল → fix `a56ca20`) |
| `:app:testDebugUnitTest` | PASS | CI step 9 "Run unit tests : success" |
| `:app:assembleDebug` | PASS | CI step 10 success |
| APK content assertions (৬টি) | PASS | PRoot + rootfs + Termux bootstrap + `libtermux.so` + `unzip -t` |
| Debug APK artifact | PASS | `aton-code-debug-apk`, ১৩৭.৮ MB, 2026-12-25 পর্যন্ত |
| Lokal build/run | **NOT TESTED** | sandbox-এ JDK/Gradle/Android SDK নেই ⇒ অসম্ভব |
| Runtime visual QA (theme switch, gallery) | **NOT TESTED** | ডিভাইসে চালানো হয়নি ⇒ user-কে নিজে যাচাই করতে হবে |

## Step 3 — App shell / navigation / main screens (Phase E) — COMPLETE 2026-12-11

> ⚠️ sandbox-এ build হয় না ⇒ একমাত্র যাচাই = কোড-পড়া + `diagnostics` (syntax only) + **GitHub Actions CI**।

### ৩.1 Phase E অংশগুলো (commit + CI)
| Part | Commit | কী | CI |
|---|---|---|---|
| E1 | `9b8bc38` | Routes +4, `AtonAppDrawer.kt`, `BrowserConsole.kt`, `BrowserViewModel.kt` | FAIL → `DrawerNavItem.selected` default fix |
| E2 | `b715eb3` | `BrowserScreen.kt`, `network_security_config.xml`, manifest wiring | FAIL → `mutableStateOf<WebView?>()` fix |
| E3 | `6b65e22` | `feature/run/{RunConfigStore,RunViewModel,RunScreen}.kt` | **SUCCESS** (run `149891975758`) |
| E4a | `72f3198` | `ChatHomeScreen.kt`, 4 route register, `TerminalForegroundService` manifest | **SUCCESS** (run `149899466403`) |
| E4b | `9140e705` (fix `5d71f3d7`) | shell drawer + start=Chat + rail extras | **SUCCESS** (run `149923500030`) |
| E5a | `71b782e7` | optional `onOpenDrawer` hamburger (Sessions/Projects/Settings) | **SUCCESS** (run `149930656191`) |
| E5b | `d39c8cd8` | standalone terminal session (`makeActive=false`, `STANDALONE_SESSION_ID`) | **SUCCESS** (run `149980732526`) |

### ৩.2 Manifest / service
| চেক | ফল | Evidence |
|---|---|---|
| `TerminalForegroundService` declar | PASS | `AndroidManifest.xml` — `foregroundServiceType="dataSync"`, `exported="false"` |
| permissions (FOREGROUND_SERVICE/DATA_SYNC/POST_NOTIFICATIONS/WAKE_LOCK) | PASS | manifest-এ আগেই ছিল |
| `android:networkSecurityConfig` | PASS | `res/xml/network_security_config.xml` — cleartext শুধু localhost/127.0.0.1/10.0.2.2 |

### ৩.3 E4b self-review
| চেক | ফল | Evidence |
|---|---|---|
| Back press ChatHome → app exit (tab loop নেই) | PASS | start = `ChatHomeRoute` (`AtonNavHost.kt:350`); `openSession` `popUpTo(ChatHomeRoute)` (:180-185) |
| Tab switch saveState/restoreState + launchSingleTop | PASS | `navigateTopLevel` (:187-195) |
| Drawer state survive rotation | PASS | `rememberDrawerState` (Saveable) (:156) |
| Keyboard input bar covered নয় | PASS | `ChatComposer.kt:101-102` `.navigationBarsPadding().imePadding()` — উভয় path-এ; manifest `adjustResize`; `enableEdgeToEdge()` |
| Scaffold + drawer double inset | PASS | `Scaffold(contentWindowInsets = WindowInsets(0,0,0,0))` (:244) |
| "New chat" → latest session | PASS | `createDefaultSession` → `createSession`; DAO `ORDER BY updatedAt DESC`, ChatHome `maxByOrNull{updatedAt}` |
| Lokal compile/run | **NOT TESTED** | JDK/Gradle/SDK নেই |

### ৩.৪ E5b self-review (standalone terminal session)
| চেক | ফল | Evidence |
|---|---|---|
| Standalone route নিজের session পায়, `_activeSessionId` বদলায় না | PASS | `TerminalSessionManager.getOrCreateStandaloneSession()` — `createSession`-এ `makeActive=false` পথ; `_activeSessionId.value` কেবল `makeActive` হলে সেট হয় |
| IDE-র default session standalone-কে adopt করে না | PASS | `getOrCreateDefaultSession()`-এ `if (id == STANDALONE_SESSION_ID) return@firstNotNullOfOrNull null` |
| IDE bottom panel-এ বাড়তি tab দেখায় না | PASS | IDE terminal `listSessionSnapshots()`-এ projectId-ভিত্তিক single session; standalone = `projectId = null` |
| `TerminalViewModel` non-active session-এও কাজ করে | PASS | `activeSessionFlow` এখন `engine.sessions` (published list) থেকে `targetActiveId()` বেছে নেয় — `activeSessionId`-এর উপর নির্ভরশীল নয় |
| `createNewSession` IDE path অপরিবর্তিত | PASS | `makeActive = !standalone` → IDE-তে আগের মতোই active হয় |
| session বন্ধ করলে standalone আবার তৈরি হয় | PASS | `closeSession()` → `getOrCreateStandaloneSession()` (standalone branch) |
| `TerminalForegroundService` ভাঙে না | PASS | `startOrUpdate()` কখনো throw করে না; stop path app-এ কোথাও নেই ⇒ শুধু notification text-এ session count বদলায় |
| ৫টি ফাইলের syntax | PASS | `diagnostics` → OK (`TerminalSessionManager`, `TerminalEngine`, `TerminalViewModel`, `TerminalScreen`, `AtonNavHost`) |
| CI compile | PASS | run `149980732526` = success |
| ডিভাইসে হাতে-কলমে যাচাই | **NOT TESTED** | user-কে APK চালিয়ে দেখতে হবে |

### ৩.৫ Step 3 সামগ্রিক ফল
| চেক | ফল | Evidence |
|---|---|---|
| ৭টি ভাগ (E1–E5b) সব CI-তে পাস | PASS | সর্বশেষ run `149980732526` success |
| APK artifact | PASS | `aton-code-debug-apk`, ১৪৪.৬ MB, 2026-12-25 পর্যন্ত |
| `:app:testDebugUnitTest` | PASS | CI step success (`ThemeSystemTest`/`ThemeGuardTest` সহ) |
| nav/shell পরিবর্তনে বিদ্যমান টেস্ট ভাঙে না | PASS | `grep` → `nav_*`/`AtonNavHost`/`*Route` রেফারেন্স test-এ **০** |
| Drawer/Browser/Preview runtime QA ডিভাইসে | **NOT TESTED** | sandbox-এ APK ইনস্টল/চালানো অসম্ভব |
| Browser-এ সত্যিকারের WebView লোড হচ্ছে কি না | **NOT TESTED** | runtime নয়; শুধু compile যাচাই |
| Terminal standalone-এ কমান্ড রান | **NOT TESTED** | runtime নয়; শুধু compile যাচাই |
## Step 4 — Settings (structure + search) — Phase E চলছে

### ৪.১ অংশভিত্তিক commit + CI

| অংশ | Commit | কী | CI |
|---|---|---|---|
| E1 | `5786ad9b` | `registry/{SettingsSection,SettingEntry,SettingsRegistry}.kt` (২৫ entry) + `SettingsRegistryTest.kt` (৮ টেস্ট) + `UserPreferencesRepository.safeData` (IOException-only catch) | ❌ **FAIL** — `Unresolved reference 'GENERAL'` ×৩ (bug #10) |
| E1b+E2 | `7f6922c0` | ফিক্স `SettingsSubPage.GENERAL` + `registry/SettingsEntryIcons.kt` + `registry/SettingsSearchUi.kt` | ✅ **SUCCESS** (job `150446762712`, 2 annotations — failure নয়) |
| E3 | `6e248e8f` | `SettingsDialogsHost.kt` — ৬টি self-contained dialog (ClearHistory/Privacy/Licenses/DeleteProvider/ExportWithKeys/PasteBackup), body হুবহু | ✅ **SUCCESS** (job `150456687529`) |
| E4a | `0d3109ee` | `cards/SettingsCardShared.kt` + `cards/AiCards.kt` — AI কার্ড ৫টি সরানো, ২টি shared helper `internal` | ⏳ pending |

### ৪.২ E1 লোকাল যাচাই (কোড-পড়া + JS)

| যাচাই | ফল | প্রমাণ |
|---|---|---|
| ৬২টি DataStore key ↔ registry মালিকানা | PASS | JS regex তুলনা: `declared=62, claimed=62, missing=0, unknown=0, duplicate=0` |
| `SettingsRegistryTest` ফাইল সিনট্যাক্স | PASS | `diagnostics` OK |
| registry ফাইলগুলোর সিনট্যাক্স | PASS | `diagnostics` OK |
| symbol resolution (enum value অস্তিত্ব) | **FAIL → ধরা পড়েছে CI-তে** | `SettingsSubPage.GENERAL` ছিল না ⇒ bug #10; নতুন নিয়ম: নাম ব্যবহারের আগে `grep` |
| corrupt-prefs guard | PASS (কোড-পড়া) | `safeData` = `dataStore.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }`; `preferencesFlow` + `aiResponseLanguageFlow` দুটোই এর উপর |

### ৪.৩ E2 নতুন ফাইল (call-site নেই ⇒ compile-safe)

| আইটেম | অবস্থা |
|---|---|
| `SettingsEntryIcons.kt` — ২১টি `iconKey` → `ImageVector`, অজানা key → `Icons.Rounded.Settings` fallback | PASS (কোড-পড়া) |
| `SettingsSearchUi.kt` — `SettingsSearchField` / `SettingsSectionCard` / `SettingsResultRow` / `SettingsResultsHeader` / `SettingsNoResults` / `SettingsSection.tileTint()` | PASS (কোড-পড়া) |
| পুরোনো testTag অপরিবর্তিত (`settings_search_input`, `settings_search_clear`, `settings_search_empty`) | PASS (`grep`) |
| `Surface(onClick=…)` experimental ঝুঁকি এড়ানো | PASS | `Modifier.clickable(onClick=…)` ব্যবহার (bug #6-এর শিক্ষা) |
| ব্যবহৃত icon নামের অস্তিত্ব | PASS | `grep`: ChevronRight, Close, Search, Palette, Language, AutoAwesome, Key, SwapHoriz, Hub, Shield, Security, Terminal, Code, Folder, UploadFile, Storage, History, Notifications, BugReport, Info, Settings — সব `Icons.Rounded` তালিকায় আছে |
| `surfaceContainerHigh` টোকেন | PASS | `grep`: অন্য ফাইলেও ব্যবহৃত |
| ডিভাইসে search UI দেখা | **NOT TESTED** | E5-তে wire হওয়ার পরেই সম্ভব |

### ৪.৪ Phase #5 প্রশ্নের উত্তর — localization

| যাচাই | ফল |
|---|---|
| `res/values-bn` আছে? | **নেই** (শুধু `values/`) |
| `strings.xml`-এ string সংখ্যা | ২৬ |
| `stringResource(`/`R.string` call-site | ১৩ |
| hardcoded `Text("…")` | ৭৬৬ |
| `appLanguage` কোথায় যায় | শুধু chat/AI config — UI locale নয় |
| ⇒ সিদ্ধান্ত | UI localized **নয়** ⇒ registry-তে hardcoded English (future-এ `@StringRes`-এ বদলানো সহজ) |
234:
### ৪.৫ E3 self-review (pre-push)

| যাচাই | ফল |
|---|---|
| grep-verified names | `SettingsUiState` (SettingsViewModel.kt:56), `ActiveSettingsDialog` (SettingsScreen.kt:107, private কিন্তু ব্যবহার শুধু একই ফাইলে), `AtonMonoTypography` (core/ui/theme/Type.kt:27), `clearSessionHistory`/`deleteOrDisconnectProvider`/`importProvidersBackupJson` (viewModel) — সব অস্তিত্বমান |
| নতুন ফাইলে import পূর্ণতা | `AlertDialog, Button, ButtonDefaults, MaterialTheme, OutlinedTextField, Text, TextButton` + `remember/mutableStateOf/getValue/setValue` + `testTag/fillMaxWidth/dp/RoundedCornerShape` + `AtonMonoTypography` — `diagnostics` OK |
| testTag অপরিবর্তিত | `export_with_keys_confirm_btn`, `settings_paste_json_input`, `settings_paste_json_confirm_btn` — হুবহু |
| আচরণ অপরিবর্তিত | confirm callback-এ আগের মতোই state clear + কাজ; `PasteBackupJsonDialog` নিজের `pastedJson` state রাখে |
| private → internal পরিবর্তন | **৬টি ফাংশন**: `ClearHistoryConfirmDialog`, `PrivacyDialog`, `LicensesDialog`, `DeleteProviderConfirmDialog`, `ExportWithKeysConfirmDialog`, `PasteBackupJsonDialog` (নতুন ফাইলে top-level, same package ⇒ `internal` যথেষ্ট) |
| `SettingsScreen.kt` সিনট্যাক্স | `diagnostics` OK (প্রথম patch-এ extra `)`/`}` ছিল → ঠিক করা হয়েছে) |
| বাদ পড়া ব্লক | `AGENT/WEB_SEARCH/MCP/PERMISSIONS/BACKGROUND_TASKS` + provider/skill/command সheets — এরা screen-এর ১৬টি `remember` flag ধরে রাখে ⇒ E3-এ move করা হয়নি (পরের অংশে state-hoist দরকার) |
### ৪.৬ E3 যাচাই (user প্রশ্ন ২)

| যাচাই | ফল |
|---|---|
| (a) ৬টি dialog `SettingsScreen.kt` থেকে সরানো? | **TRUE** — প্রতিটির `fun X(` সংখ্যা Screen-এ **০**, `SettingsDialogsHost.kt`-এ **১**; প্রতিটির mention Screen-এ ঠিক **১** (অর্থাৎ শুধু call)। পুরোনো body-লিটারেল ("Clear session history?", "Privacy & security", "Open-source licenses", "Export with keys?", "Paste providers JSON", "Removes its saved API keys") Screen-এ **০** — কোনো dead copy নেই। |
| (b) `SettingsScreen.kt` লাইন | **1733 → 1613** (−120); `SettingsDialogsHost.kt` = 215 |

### ৪.৭ E4a self-review (pre-push)

| যাচাই | ফল |
|---|---|
| শীর্ষ-স্তরের declaration তালিকা + range | `SectionHeadingText` 130–136 · `SegmentedPillSelector` 138–211 · `AutoApprovePermissionsCard` 213–255 · `BackgroundWorkAndVoiceCard` 258–439 · `SettingsPermissionRow`(private) 441–500 · **`ReasoningEffortCard` 502–724** · **`McpServersSectionCard` 726–878** · **`AddMcpServerSimpleDialog` 880–951** · `PermissionRulesSectionCard` 953–1088 · `AddPermissionRuleDialog` 1106–1191 · `CustomCommandsSectionCard` 1193–1314 · `CustomCommandSimpleDialog` 1316–1399 · **`SkillsSectionCard` 1401–1522** · **`SkillSimpleDialog` 1524–1600** · `AppearanceSectionCard` 1602–1675 · `ConnectionSectionCard` 1677–1749 · `AboutSectionCard` 1751–1791 · `ProjectSourceBadge`(private) 1794–1800 · `AdvancedToolsSectionCard` 1803–1916 · `StorageWorkspaceSectionCard` 1918–1953 · `CommandsExecutionSectionCard` 1955–2040 · `GitHubSettingsSectionCard` 2040–2401 · `EditorAndFilesSectionCard` 2403–2585 · `EditorPreferenceToggleRow`(private) 2587–2621 |
| একাধিক ভবিষ্যৎ ফাইলে ব্যবহৃত helper | `SegmentedPillSelector` (৫ গ্রুপে ১০টি call) · `ProjectSourceBadge` (permission/commands/skills — ৩ গ্রুপ) ⇒ `cards/SettingsCardShared.kt`-এ **`internal`** |
| শুধু এক গ্রুপে ব্যবহৃত helper | `SettingsPermissionRow` (Agent) · `EditorPreferenceToggleRow` (App) · `SectionHeadingText` (মাত্র ১ hit — কেউ ডাকে না, তাই সরানো হয়নি) |
| `private → internal` পরিবর্তন | **২টি**: `SegmentedPillSelector`, `ProjectSourceBadge` (উভয়ই একই package, `internal` যথেষ্ট) |
| moved ব্লক non-moved declaration ব্যবহার করে? | **না** — যাচাইয়ে violation শুধু নিজের `fun X(` লাইনগুলোই ছিল, কোনো বাহ্যিক কল নয় |
| grep-verified names | `ReasoningEffortCard`/`McpServersSectionCard`/`AddMcpServerSimpleDialog`/`SkillsSectionCard`/`SkillSimpleDialog` — প্রতিটির সংজ্ঞা **ঠিক ১**, call-site `SettingsScreen.kt`-এ **১ করে**; `ContextStrategy`, `ReasoningEffort`, `AiResponseLanguage`, `ProjectConfigLoader`, `McpConnectionState`, `McpRuntimeSnapshot`, `AtonTileTint`, `StatusChip(Tone)`, `TintedIconTile`, `AtonMonoTypography`, `LocalAtonColors` — সব import বিদ্যমান |
| ডুপ্লিকেট সংজ্ঞা | `grep` চেক: `SegmentedPillSelector`/`ProjectSourceBadge` এখন শুধু shared ফাইলে (মূল কপি `1144–1151` ও `138–212` range মুছে ফেলা হয়েছে) |
| import পূর্ণতা | ৬৩টি import ব্যবহৃত-হিসাবে যাচাই করে যোগ; `diagnostics` → তিন ফাইলেই OK |
| লাইন সংখ্যা | `SettingsExtrasComponents.kt` **2621 → 1887** · `cards/AiCards.kt` 728 · `cards/SettingsCardShared.kt` 119 |

---

## PIVOT v2 — STEP 1 (Audit, no code)

**Date:** 2026-12-12 · **Baseline commit:** `0d3109ee` · **Code changes:** **NONE** (audit only)

### §P1.1 Checklist with evidence

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | Prompt v2 saved word-for-word + v1 archived (not deleted) | **PASS** | `MASTER_PROMPT_v2.md` = 189 lines; `MASTER_PROMPT_v1_ARCHIVED.md` = 231 lines, intact |
| 2 | `DECISIONS.md` has all 11 PIVOT decisions | **PASS** | `## PIVOT v2` at line 64, table rows 1–11 from v2 §1 |
| 3 | `PROGRESS.md` has the §8 migration table | **PASS** | `### Migration table (v2 §8)` — 8 rows |
| 4 | Audit lists every removal category named in v2 §5 Step 1 | **PASS** | `PIVOT_AUDIT.md` §1.1–§1.3 |
| 5 | Audit inventories every feature area named in v2 §5 Step 1 | **PASS** | §2.1–§2.7 (undo = MISSING; GitHub Actions artifacts = MISSING) |
| 6 | Table has item / keep / change / remove / effort / risk | **PASS** | §1.1 (13 rows) + §1.2 (15 rows) |
| 7 | Current APK size reported | **PASS** | §0 — 144.6 MB (run `149980732526`, `d39c8cd8`) |
| 8 | Tests per area counted | **PASS** | §6 — 275 `@Test` / 41 files; §1.3 ~64 to delete |
| 9 | Every claimed path/symbol exists | **PASS** | grep/read: `core/linux` 1,022 L; `core/terminal` 4,438 L; `core/shell` 2,853 L; `feature/terminal` 2,200 L; `feature/run` 633 L; scripts 324+86 L |
| 10 | `TerminalForegroundService` usage checked first | **PASS** | only `feature/terminal/TerminalScreen.kt:105` → safe to remove; `AgentBackgroundService` stays |
| 11 | `aton.codes` surface counted before Step 3 | **PASS** | 44 hits in 11 files (§4.7) |
| 12 | Trap list written | **PASS** | §4 — 10 traps |
| 13 | Code untouched | **PASS** | only `memories/atoncode/` written |
| 14 | Baseline CI state known | **FAIL (known)** | `0d3109ee` — ERRORS #11 → S2-E1 fixes first |
| 15 | App opens / chat works / post-removal APK size | **NOT TESTED** | no JDK/Gradle/SDK here; needs user + CI APK |

### §P1.2 Locations checked (grep-verified)

`core/linux/*` · `core/terminal/*` · `core/shell/*` · `feature/terminal/*` · `feature/run/*` · `LinuxEnvironmentSection`/`NativePrefixSection`/`TerminalBehaviourSection`/`SettingsTerminalScreen` · `SettingsSubPage.TERMINAL` · `SettingsSection` (5) · `IdeBottomToolTab` (5) · `AgentMode{BUILD,PLAN}` · 33 `AgentTool.name` · `GitHubActionsManager` (9 funs) · 28 registry ids · 62 `Keys` · Room v10 / 19 tables.

### §P1.3 Baseline numbers to quote after Step 2

APK **144.6 MB** → **≈15–25 MB**; Kotlin **97,966** lines / **244** files; tests **275** → **≈211**; routes **21** → **19**; registry **28** → **26**; sub-pages **10** → **9**.

---

## PIVOT v2 — STEP 2 (Cleanup)

### §S2-E1 — fix ERRORS #11 (green baseline)

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | `AiCards.kt`-এ `getValue`/`setValue` import | **PASS** | লাইন 53 ও 56, alphabetical location |
| 2 | সব `by remember` delegate পায় | **PASS** | ৬টি call-site: 461/462/463, 658/659/660 |
| 3 | শুধু ২ লাইন যোগ, body অপরিবর্তিত | **PASS** | ফাইল 728 → 730 লাইন |
| 4 | `diagnostics` | **PASS** | `No syntax problems found` |
| 5 | Commit pushed (non-force) | **PASS** | `c8f9dfe5` |
| 6 | **CI green => baseline restored** | **PASS** | run `48977497388` / check `150642241272` = success |

### §S2-E2 — CI cleanup (one atomic push)

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | দুটো fetch script local + remote মুছে | **PASS** | `.github/workflows/`-এ শুধু `android-debug-build.yml`; tree entry sha=null (delete) |
| 2 | workflow-এ fetch step নেই | **PASS** | `grep fetch` → 0 hit (আগে 96/97/111/112) |
| 3 | ৪টি runtime assert step নেই | **PASS** | PRoot / Debian rootfs / Termux bootstrap / libtermux — চারটাই অনুপস্থিত (আগে 178–274) |
| 4 | `BUILD_PROFILE` রাখা | **PASS** | workflow `env: BUILD_PROFILE`; `build.gradle.kts:43` `abiFilters` অটুট |
| 5 | `abiFilters` **অপসারণ করা হয়নি** | **PASS** | একমাত্র `.so` সোর্স = `termux-terminal-emulator` (JitPack AAR) + CI fetch → dep এখনো আছে, যাবে S2-E6-এ |
| 6 | Artifact নাম `aton-code-debug-apk` অটুট | **PASS** | upload-artifact step |
| 7 | signing / keystore / integrity / upload অপরিবর্তিত | **PASS** | চারটি step হুবহু |
| 8 | job name অটুট | **PASS** | `Test & Build Debug APK` |
| 9 | এক পুশে script delete + workflow edit | **PASS** | Trees API, base_tree `d2cef1dd…`, ১ blob + ২ delete |
| 10 | Commit pushed | **PASS** | `e141933e` (parent `c8f9dfe5`) |
| 11 | CI (S2-E2) | **PASS after re-run** | attempt 1 ❌ robolectric artifact flake (ERRORS #12); **attempt 2 ✅ success** (run `48978898870`, run_number 89) |
| 12 | Artifact size proof | **PASS** | `aton-code-debug-apk` = **24.8 MB** (25,990,571 bytes) vs আগের 144.6 MB → **−119.8 MB** |
| 13 | Artifact name unchanged | **PASS** | `aton-code-debug-apk` |

**Verified:** read-back + `diagnostics` + GitHub API (commits / check-runs / annotations). **Not verified:** local build/run (অসম্ভব এখানে), S2-E2-পরবর্তী APK size.

## PIVOT v2 — STEP 2 / §S2-E3a (navigation layer, Run page removed)

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | `feature/run/*` deleted (৩ ফাইল, 633 লাইন) | **PASS** | local `ls feature/` — `run` নেই; remote `contents/.../feature` sha `8c7be98d`-এ `run` dir অনুপস্থিত |
| 2 | `feature/run` imports সরানো | **PASS** | `grep "feature.run"` = **0** |
| 3 | `RunScreen` | **PASS** | `grep -rn RunScreen` = **0** |
| 4 | `RunViewModel` | **PASS** | `grep -rn RunViewModel` = **0** |
| 5 | `RunConfigStore` | **PASS** | `grep -rn RunConfigStore` = **0** |
| 6 | `RunRoute` (+ composable) | **PASS** | `grep -rn RunRoute` = **0** |
| 7 | `onOpenRun` | **PASS** | non-config hit = **0** (শুধু `onOpenRunConfigDialog` বাকি, E3b) |
| 8 | `nav_run` / `drawer_run` tag | **PASS** | `grep` = **0**; বাকি সব `nav_*` (chat/projects/settings/sessions/terminal/browser) ও `drawer_*` অপরিবর্তিত |
| 9 | `PlayArrow` unused import নেই | **PASS** | `AtonNavHost.kt` ও `AtonAppDrawer.kt` উভয়ে `PlayArrow` = **0** |
| 10 | `ShellQuoting.shellQuoteArg` signature/behaviour | **PASS** | `IdeRunConfigManager.shellQuoteArg` (383-386)-এর হুবহু কপি; `IdeRunConfigManager` অটুট (E3b) |
| 11 | git-commit ৫ call site switch | **PASS** | lines 3691, 3695, 3738, 3741, 3743 → `ShellQuoting.shellQuoteArg`; import যোগ করা |
| 12 | `ShellQuotingTest` | **PASS** | ৪টি `@Test`: plain/spaced, embedded quote + `'''`, empty, unicode/metachar |
| 13 | Syntax check | **PASS** | `diagnostics` — ৬টি টাচড ফাইল OK |
| 14 | Test count | **PASS** | **275 → 279** (+4), E3b-তে ২টি Run-config test delete হলে **277** |
| 15 | Commit pushed | **PASS** | **`8c7be98d`** (parent `e141933e`) |
| 16 | CI (S2-E3a) | **PASS** | run `48985563071`, job `150668105265` → **success**; annotations ২টি শুধু **warning** (Node 20 / setup-java v4 deprecation), failure = 0 |
| 17 | Untouched as required | **PASS** | IDE bottom panel RUN tab, `ProjectsViewModel` run state, `IdeRunConfigManager`, `rail_run_button`, Browser, Terminal, settings keys, Room DB |

**Verified:** local `grep`/`diagnostics` + GitHub API (tree contents, check-runs, annotations). **Not verified:** local build/unit-test run (এই ডিভাইসে JDK/Gradle নেই) — CI-ই একমাত্র প্রমাণ।

## PIVOT v2 — STEP 2 / §S2-E3b1 (IDE Run UI removed)

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | `RunToolWindowContent` | **PASS** | main sources = **0** |
| 2 | `RunConfigurationsDialog` | **PASS** | main = **0** |
| 3 | `TargetBadgeChip` | **PASS** | main = **0** |
| 4 | `annotateRunLineUrls` | **PASS** | main = **0** |
| 5 | `rail_run_button` | **PASS** | main = **0** |
| 6 | `tool_bar_run` | **PASS** | main = **0** |
| 7 | `IdeBottomToolTab.RUN` | **PASS** | main = **0**; enum এখন ৪টি (TERMINAL, PROBLEMS, GIT, ATON) |
| 8 | `runOutputUrlRegex` | **PASS** | main = **0** |
| 9 | `runConfigLabel` / `isRunActive` | **PASS** | UI ফাইলে **0**; শুধু `ProjectsViewModel`-এ বাকি (E3b2, অনুমোদিত) |
| 10 | Fallback parse | **PASS** | নতুন pure `IdeBottomPanelTabs.parse(raw, fallback)`; Screen-এ `runCatching` সরানো, এই object ব্যবহৃত |
| 11 | Fallback test | **PASS** | `IdeBottomPanelTabsTest` ৪ `@Test` — stored `RUN`(enum-এ নেই), `TERMINAL`/known, garbage/`""`/``/whitespace, case-sensitivity/trim — সব no-crash + সঠিক fallback |
| 12 | Diagnostics | **PASS** | ৫টি টাচড ফাইল OK (`IdeWorkspaceScreen`, `IdeWorkspaceBars`, `IdeBottomPanels`, `IdeBottomPanelTabs`, test) |
| 13 | Test count | **PASS** | **279 → 283** (+4)। E3b2-তে ২টি পুরনো Run-config test গেলে **281** |
| 14 | Commit pushed | **PASS** | **`d8bcdf5f`** (parent `8c7be98d`) → fix **`c6435b7d`** (parent `d8bcdf5f`) |
| 15 | CI (S2-E3b1) | **PASS after fix** | প্রথম attempt ❌ `compileDebugKotlin` — `IdeWorkspaceScreen.kt:590 Unresolved reference 'launchSelectedRunConfig'` (ERRORS #13, বাদ-পড়া Shift+F10 shortcut) → fix commit-এ **✅ success** (run `48993252887`, job `150692430294`) |
| 16 | Untouched as required | **PASS** | `ProjectsViewModel` run state/functions, `IdeRunConfigManager`, ২টি পুরনো test, Browser, Terminal, settings keys, Room DB |
| 17 | `ide.runChipBg` token | **PASS** | সরানো হয়নি (নির্দেশনা অনুযায়ী, পরে cleanup) |

**Verified:** local `grep`/`diagnostics` + GitHub API (blobs/trees/commits, check-runs, annotations)। **Not verified:** local build/unit-test (এই ডিভাইসে JDK/Gradle নেই)। Note: success run-এ একটি `ksp...Application.getService` লাইন annotation হিসেবে এসেছে কিন্তু build/test conclusion **success** — flaky KSP log, failure নয় (নির্দেশনা: শুধু `annotation_level == "failure"` গুরুত্বপূর্ণ)।

## PIVOT v2 — STEP 2 / §S2-E3b2 (ViewModel + manager Run removal)

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | `ProjectsViewModel` Run code | **PASS** | plain `grep -rn` (main+test) — `runConfigs`/`selectedRunConfigId`/`runOutputLines`/`isRunActive`/`runStartedAtMs`/`runExitCode`/`runDurationMs`/`runExecutionJob`/`runTerminalSessionId`/`selectRunConfig`/`addCustomRunConfig`/`deleteCustomRunConfig`/`runSelectedConfiguration`/`resolvePosixRunWorkingDir`/`appendRunLogLine`/`stopActiveRun`/`clearRunOutput` = সব **0** |
| 2 | `IdeRunConfigManager.kt` deleted | **PASS** | ফাইল নেই (`ls` = No such file); symbol `IdeRunConfigManager` = **0**; সাথে `IdeRunConfig`/`IdeRunLogLine`/`IdeRunTargetType`/`RUN_CONFIG_PATH`/`SavedRunConfigDto`/`SavedRunConfigsFileDto` সব **0** |
| 3 | Terminal `cd` helper | **PASS** | `ProjectsViewModel.kt:2891` → `ShellQuoting.shellQuoteArg(dir)`; `openDirectoryInTerminal` (2877) ও caller `IdeWorkspaceScreen.kt:201` অটুট (E4-এ যাবে) |
| 4 | ২টি পুরনো Run-config test | **PASS** | `IdePhase6Tests.kt` 210-242 (test + import) deleted; `IdeUpgradeTests.kt` 797-842 (test + import) deleted; উভয় ফাইলে `IdeRun*` = **0**। ফাইল খালি হয়নি (258 ও 821 লাইন) |
| 5 | Test count | **PASS** | `grep -c "@Test"` main+test = **281** (প্রত্যাশিত); CI log-এও 281 আশা |
| 6 | ShellQuoting KDoc | **PASS** | dangling `[IdeRunConfigManager]` link সরানো (plain text) |
| 7 | `.aton/run.json` | **PASS** | main sources-এ `run.json`/`.aton/run`/`RUN_CONFIG_PATH` = **0** (writer/reader কেউ নেই); disk-এর user file ছোঁয়া হয়নি |
| 8 | Plain-substring proof (E3a/E3b1/E3b2 symbols) | **PASS** | ২৩টি symbol plain `grep -rn` (NO `\b`) = সব **0**। **ERRORS #14:** `\b`/`-E` word-boundary এই toybox `grep`-এ silent false-0 দেয় ⇒ সব proof এখন plain substring |
| 9 | Diagnostics | **PASS** | `IdeWorkspaceScreen.kt` OK |
| 10 | Commit pushed | **PASS** | **`ebb34ce9`** (parent `c6435b7d`) → fix **`5d54eab2`** (parent `ebb34ce9`, শুধু `IdeWorkspaceScreen.kt`) |
| 11 | CI (S2-E3b2) | **PASS after fix** | attempt 1 ❌ `compileDebugKotlin` — `IdeWorkspaceScreen.kt:781 Unresolved reference 'isRunActive'` (ERRORS #14) → fix `5d54eab2` → **✅ SUCCESS** (run `49066179847`, job `150928919569`; ৩টি deprecation warning, failure annotation 0) |
| 12 | Removed lines (exact, remote থেকে) | **PASS** | ProjectsViewModel **277** (3902→3625), `IdeRunConfigManager.kt` **387** → E3b2 = **664 lines**। E3a 747 + E3b1 (net 0, +101/-101) ⇒ **S2-E3 মোট ≈ 1,411 লাইন removed** |

**Verified:** local `grep`/`diagnostics` + GitHub API (blobs/trees/commits, check-runs, annotations, exact line counts)। **Not verified:** local build/unit-test (JDK/Gradle নেই)।

## ✅ PIVOT v2 — STEP 2 / S2-E3 DONE (2026-12-13)

CI run `49066179847` (job `150928919569`) → **✅ SUCCESS** (৩টি deprecation warning, failure annotation 0)। শেষ commit **`5d54eab2`**।

| | Commit | CI |
|---|---|---|
| E3a | `8c7be98d` | ✅ run `48985563071` |
| E3b1 | `d8bcdf5f` → fix `c6435b7d` | ✅ run `48993252887` (first ❌, ERRORS #13) |
| E3b2 | `ebb34ce9` → fix `5d54eab2` | ✅ run `49066179847` (first ❌, ERRORS #14) |

- **Test count:** 275 → **281** (E3a +4, E3b1 +4, E3b2 −2)।
- **Total lines removed:** E3a 747 + E3b1 net 0 + E3b2 664 ⇒ **≈1,411 lines** (plus 24 net new lines in E3b1's pure parser + test)।
- **S2-E3 COMPLETE.** Next = S2-E4 (Terminal removal) — not started.

---

## §S2-E4 — standalone Terminal layer removed (2026-12-13)

**Commit:** `7c6a86bad409f7c21b540d32b1a8d076e768e4a6` (parent `5d54eab2`), CI run
`49070122748`. **Test count: 281 (unchanged — UI removal only, no test coverage).**

### 12-check table
| # | Check | Result |
|---|---|---|
| 1 | `TerminalRoute` / `SettingsTerminalRoute` gone (main+test) | ✅ 0 hits |
| 2 | `TerminalScreen` / `TerminalViewModel` / `TerminalOutputView` / `TerminalHistorySheet` | ✅ 0 |
| 3 | `TerminalForegroundService` (code + manifest) | ✅ 0 hits, blob 404 |
| 4 | `SettingsTerminalScreen` (+ orphan import in AtonNavHost) | ✅ 0 hits, blob 404 |
| 5 | `nav_terminal` / `drawer_terminal` (kt + res) | ✅ 0 hits |
| 6 | `onOpenTerminal` / `onOpenTerminalSettings` | ✅ standalone callers gone; IDE-tab path kept intentionally |
| 7 | `TerminalEnvironmentDialog`, `showLinux`, `showTerminalBehaviour`, `terminal_link_section`, `settings_terminal_row`, `settings_open_terminal` | ✅ 0 hits |
| 8 | `SettingsScreen` composable params vs its single call site (AtonNavHost L435) | ✅ `onOpenTerminal` removed from both |
| 9 | `AndroidManifest.xml` service block + `FOREGROUND_SERVICE*` kept | ✅ (AgentBackgroundService intact) |
| 10 | `diagnostics` pass on 6 touched files | ✅ No syntax problems |
| 11 | Pushed blob content re-read from GitHub API | ✅ all 6 match, 6 deletes 404 |
| 12 | `Icons.Rounded.Terminal` import removed from SettingsScreen | ✅ (ProjectsScreen keeps its own) |

### Kept deliberately (documented deviation from PIVOT_AUDIT §1 #28)
`ProjectsScreen` context menu **"Open in Terminal"** → `onOpenTerminal(projectId, workDir)` →
`ProjectBrowserRoute.initialTerminalDir` → `ProjectBrowserScreen.initialTerminalDir` →
`IdeWorkspaceScreen.initialTerminalDir` (LaunchedEffect selects the bottom **TERMINAL** tab). The
audit listed `initialTerminalDir` as REMOVE, but it feeds the **IDE bottom-panel TERMINAL tab**, which
is kept until **E6**. Removing it now would break the kept tab ⇒ deferred to E6 with
`ProjectBrowserScreen`/`IdeWorkspaceScreen`/`Routes.kt`/`ProjectsScreen`.

### Kept for E6/E7
`feature/terminal/TerminalApprovalDialog.kt` + `TerminalCommandInput.kt`; `core/terminal/*`,
`core/shell/*`, `core/linux/*` (untouched).

---

## §S2-E5 — dead terminal/Linux settings surface removed (2026-12-13)

**Commit:** `72b7627a5a4d2ee3a07454b4d0b1ad11affcea26` (parent `7c6a86ba`), CI run
`49072020580`. **Test count: 281 (unchanged). Registry entries: 28 → 26.**

### 9-check table
| # | Check | Result |
|---|---|---|
| 1 | `LinuxEnvironmentSection` / `NativePrefixSection` / `TerminalBehaviourSection` (card fns) | ✅ 0 hits, blobs 404 |
| 2 | `SettingsSubPage.TERMINAL` | ✅ 0 hits; enum 10 → 9 values |
| 3 | registry `dev.terminal` / `dev.linux` ids | ✅ 0 hits; entry count 26 (was 28) |
| 4 | `terminal_behaviour_section` / `linux_section` focusKeys | ✅ 0 hits |
| 5 | `iconKey = "terminal"` / `"terminal"` icon mapping | ✅ 0 hits (DEVELOP + dev.commands → `code`) |
| 6 | `Icons.Rounded.Terminal` in settings package | ✅ 0 hits |
| 7 | Settings search no longer surfaces Terminal/Linux | ✅ no `terminal/linux/proot/debian/rootfs/termux` literal anywhere in registry |
| 8 | key-owner guard still meaningful | ✅ 62 declared = 55 owned + 7 retired (`terminal_*`) |
| 9 | `diagnostics` on 4 touched files | ✅ No syntax problems |

### Decision S2-2 (reported)
The 7 `terminal_*` `Keys` entries are **kept** (never rename/delete). `SettingsRegistryTest` was
**deliberately adjusted** (option ঘ): added `retiredPreferenceKeys` (the 7 keys) and changed the
ownership assertion to `declared.size == owned.size + retired.size`, plus assertions that (a) every
retired key is still declared in the repository and (b) no retired key is re-owned by an entry.
No hidden/deprecated registry entry was added, so the Terminal/Linux rows stay out of Settings search.

### Scope notes (reportable deviations)
- `SettingsSection.DEVELOP` summary/iconKey were de-terminalled (they named "Terminal, Linux" and used
  the Terminal icon) → `"Editor, permissions, commands, project tree, GitHub"` / `"code"`.
- `dev.commands` iconKey `terminal` → `code` so the last `terminal` icon mapping could be deleted
  (`SettingsEntryIcons.kt` + its `Icons.Rounded.Terminal` import).

## §S2-E6a — settings unwired from the Linux/prefix surface (2026-12-13)

**Commit:** `a08e6e657749810094f0feb5f3ed52893a8f8da0` (parent `ff678728`, which is parent `72b7627a`),
CI run `49102919745` **SUCCESS** (first attempt `ff678728` / run `49095719291` failed: my over-broad
sed also removed commas in 9 unrelated factory calls in `AtonNavHost.kt`; fixed by restoring the file
from HEAD and re-applying only the 3-arg removal in the 4 `SettingsViewModel.Factory` calls).
**Test count: 281 (untouched).**

### 8-check table
| # | Check | Result |
|---|---|---|
| 1 | `SettingsUiState` has no `linuxEnvironment` field | ✅ 0 hits in `SettingsViewModel.kt` |
| 2 | `SettingsViewModel.Factory` = `(repository, preferencesRepository)` | ✅ 4/4 callsites in `AtonNavHost.kt` pass only those 2 args |
| 3 | Linux/prefix member functions deleted | ✅ 0 hits: `refreshLinuxEnvironment`, `linuxDiagnostics`, `nativePtyAvailable`, `nativePrefixInstalled`, `runNativePtyProbe`, `installNativePrefix` |
| 4 | UI no longer references the Linux strip tile | ✅ 0 hits: `settings_strip_linux` |
| 5 | `PtyEnvironment` / `NativePtyProbe` / `PrefixManager` imports gone from `SettingsViewModel.kt` | ✅ 0 hits in that file |
| 6 | settings package free of Linux/prefix/pty symbols | ✅ `feature/settings/` dir: 0 hits for every symbol above |
| 7 | `diagnostics` on the 3 touched files | ✅ No syntax problems |
| 8 | remaining `linuxEnvironment`/`prefixManager`/`nativeLibDir` hits live only outside settings/navigation | ✅ `AtonCodeApplication.kt`, `core/shell/*`, `core/linux/*`, `LinuxEnvironmentTests.kt` — E6b–E6d targets |

### Note
Test count unchanged (281): the part removed UI plumbing only, and `SettingsRegistryTest`'s
`retiredPreferenceKeys` coverage of the 7 `terminal_*` keys is untouched.

## §S2-E6b — PRoot/Linux backend unwired from AppContainer (2026-12-13)

**Commit:** `dd5eff719d877b302d7001ebd66b1e7b6ccbff49` (parent `a08e6e65`).
**Test count: 281 (untouched).** CI: checked at the start of the next turn.

### 9-check table
| # | Check | Result |
|---|---|---|
| 1 | `linuxEnvironment` gone from main+test | ✅ 0 hits everywhere; `LinuxEnvironmentManager` remains only in its own file + `ProotTerminalBackend.kt` (E6c) |
| 2 | `prootBackend` / `ProotTerminalBackend` gone from `AppContainer` | ✅ 0 hits in `AtonCodeApplication.kt`; class file still present (E6c) |
| 3 | `SelectingTerminalBackend` / `NativePtyTerminalBackend` / `PrefixManager` gone from `AppContainer` | ✅ 0 hits in `AtonCodeApplication.kt`; classes stay in `core/shell` (E6d) |
| 4 | `nativeLibDirPath` / `resolveNativeLibDir` / `nativePtyBackend` gone | ✅ 0 hits outside `core/shell/NativePtyTerminalBackend.kt` (its own param) |
| 5 | no `container.*` access to a removed member | ✅ all accesses enumerated: `repository`, `preferencesRepository`, `database`, `projectFileManager`, `backgroundExecutionCoordinator` |
| 6 | `TerminalEngine` / `TerminalEngineConfig` still exist and compile-shape unchanged | ✅ both kept; engine still takes an injectable `backend` defaulting to `AndroidShellBackend()` |
| 7 | all `TerminalEngine(...)` / `AtonRepository(...)` / `TerminalEngineConfig(...)` call sites incl. tests | ✅ `Phase6TerminalEngineTest.buildEngine` uses named args `backend`, `config` — both still exist; `SessionDetailSafetyAndCrashFixTest` uses `AtonRepository` named args that all still exist |
| 8 | start-up work audit | ✅ kept: DB seed, storage-status refresh, interrupted-run reconcile, MCP tool index, prefs collector, all singletons. Removed: `LinuxEnvironmentManager` construction (rootfs probe) + `linuxEnvironment.refresh()` |
| 9 | `diagnostics` on the 3 touched files | ✅ No syntax problems |

## §S2-E6c — `core/linux` + `ProotTerminalBackend` deleted (2026-12-13)

**Commit:** `c2b498a430c03afbd8ebaee18dc44e9de3b6ba0b` (parent `dd5eff71`).
**Test count: 281 → 267** (−14: the whole `LinuxEnvironmentTests` suite).

### 8-check table
| # | Check | Result |
|---|---|---|
| 1 | every symbol of the 4 `core/linux` files has 0 hits | ✅ `LinuxEnvironmentManager`, `LinuxEnvironmentRunner`, `ProotCommandBuilder`, `RootfsExtractor`, `LinuxPaths`, `LinuxBootstrap`, `BindMount`, `ProotInvocation`, `LinuxEnvironmentState`, `LinuxInstallStage`, `LinuxExecResult`, `RootfsProgress` — all 0 in main+test |
| 2 | `ProotTerminalBackend` 0 hits | ✅ 0 (only KDoc mention in `Contracts.kt`, now removed) |
| 3 | `core.linux` import 0 hits | ✅ 0 |
| 4 | deleted test covers only removed code | ✅ `LinuxEnvironmentTests` (14 tests) → `RootfsExtractor`/`ProotCommandBuilder`/`LinuxPaths`/`BindMount`/`RootfsProgress` only |
| 5 | surviving classes that had tests there still have them | ✅ n/a — no surviving class was covered by that file |
| 6 | no false "Debian"/"PRoot" user-facing text left | ✅ `Debian` 0 hits in main+test; remaining `PRoot` mentions are in `core/shell` classes deleted in E6d, plus one accurate historical note in `AtonCodeApplication.kt` |
| 7 | `commons-compress` still has users (so dep stays) | ✅ `PrefixProvisioner.kt`, `BootstrapAssetVerifier.kt`, `ShellCoreTest.kt` |
| 8 | `diagnostics` on the 6 edited text files | ✅ No syntax problems |

## §S2-E6d — `core/shell` Termux/PTY half deleted, `TerminalExtraKeys` kept (2026-12-13)

**Commit:** `2de5b3dd280969abc8ebe94cf276247b62a7b75e` (parent `c2b498a4`).
**Test count: 267 → 220** (−24 `ShellCoreTest`, −14 `NativeShellCoreTest`, −7 `TermuxRelocationTest`,
−5 `PrefixProvisionerSymlinkTest`; +3 moved into the new `TerminalExtraKeysTest`).
*(corrected 2026-12-15 — the earlier note had this as 235, a +15 mis-add; see ERRORS #28)*
**CI:** `49111874002` ✅ success.

### 8-check table
| # | Check | Result |
|---|---|---|
| 1 | all 15 deleted `core/shell` classes have 0 hits in main+test | ✅ greps 0 (one symbol per call, plain substring) |
| 2 | `com.atoncode.app.core.shell` imports rewritten | ✅ only `IdeBottomPanels.kt` L93–94, still pointing at the surviving `TerminalExtraKeys`/`KeyModifier` |
| 3 | 4 deleted test files cover only removed code | ✅ `ShellCoreTest` → `ShellCore`/`ShellSession`/`PrefixProvisioner`/`BootstrapAssetVerifier`; `NativeShellCoreTest` → `NativeShellCore`; `TermuxRelocationTest` → `TermuxRelocation`; `PrefixProvisionerSymlinkTest` → `PrefixProvisioner` |
| 4 | tests of surviving classes kept/moved | ✅ 3 `TerminalExtraKeys`/`KeyModifier` assertions moved into `app/src/test/java/com/example/TerminalExtraKeysTest.kt` |
| 5 | manifest `AtonApiReceiver` `<receiver>` removed with its class | ✅ 0 hits for `AtonApiReceiver` in manifest + main + test |
| 6 | `terminal_*` prefs keys and `terminal_history` Room table untouched | ✅ 7 keys + entity/DAO remain; DB version bump not needed |
| 7 | `TerminalEngine`/`TerminalEngineConfig` still present, `AndroidShellBackend` the only backend | ✅ both kept; no backend-selection logic left |
| 8 | `diagnostics` on every edited file | ✅ No syntax problems |

## §S2-E6e — Termux/PRoot Gradle + packaging plumbing deleted (2026-12-13)

**Commit:** `20ad928b6a2c15a7a8ba1f7147994dae6c8782a1` (parent `2de5b3dd`).
**Test count: 235 (untouched — build-config only).** CI: run at the start of the next turn.

### 8-check table
| # | Check | Result |
|---|---|---|
| 1 | `com.termux.*` / `org.apache.commons.compress` / `org.tukaani.xz` have no Kotlin importer left | ✅ 0 hits in `app/src/main` + `app/src/test` for `com.termux`, `commons.compress`, `org.tukaani` |
| 2 | `gradle/libs.versions.toml` free of the three versions + three libraries | ✅ 0 hits for `commonsCompress`, `xz =`, `termuxTerminal`; catalog now 116 lines |
| 3 | `app/build.gradle.kts` free of the three `implementation(...)` lines | ✅ 0 hits for `libs.commons.compress`, `libs.xz`, `libs.termux` |
| 4 | native packaging flags removed | ✅ 0 hits for `packaging`, `useLegacyPackaging`, `noCompress`, `androidResources` |
| 5 | `abiFilters` / `BUILD_PROFILE` removed and no other native lib needs them | ✅ no `jniLibs/` dir, no `*.so` in repo, no other native dependency in the catalog ⇒ safe |
| 6 | JitPack repo gone, `google()`/`mavenCentral()` intact | ✅ 0 hits for `jitpack` in `settings.gradle.kts` |
| 7 | manifest `extractNativeLibs` gone; CI artifact name + signing/upload unchanged | ✅ 0 hits for `extractNativeLibs`; `aton-code-debug-apk` still the artifact name; keystore + verify steps byte-identical |
| 8 | `diagnostics` on workflow YAML, manifest, `settings.gradle.kts`, `app/build.gradle.kts` | ✅ No syntax problems |

### Note
Gradle/TOML cannot be evaluated on this device (no JDK/Gradle); CI is the only real compile check.
APK size returns to the default three-ABI build (no `abiFilters`); the removed `arm32-slim` profile
only ever existed to shrink the PRoot/Termux payload that is now gone.

## §S2-E7c2 — last `TerminalEngine` UI callers removed (2026-12-15)

**Commit:** `36f3242e` (parent `37dccd96`), CI run `49456293797`.
**Test count: 220 → 224** (+4 new in `ChatUnknownToolNameTest.kt`, **0 tests deleted**).

### 12-check table
| # | Check | Result |
|---|---|---|
| 1 | `stageAndCommitLocalGit` / `stageAndCommitSelectedGit` gone from main **and** test | ✅ `grep -rn 'stageAndCommit'` app/src = **0** |
| 2 | `onStageAndCommitLocal(Git)` / `onStageAndCommitSelected(Git)` gone (4 symbols) | ✅ each grepped separately = **0** |
| 3 | re-run chain gone (`rerunShellCommand`, `onRerunShellCommand`, `onRerunCommand`, `rerun_command`, `onRerun`) | ✅ 5 separate greps = **0**; both `TextButton` blocks + `testTag("rerun_command_…")` removed |
| 4 | `AgentRunManager` clean | ✅ `terminalEngine`/`TerminalEngine` = 0 in the file; `stopProcessesForAgentSession` = 0 |
| 5 | `AtonRepository` only keeps the property | ✅ `terminalEngine` = 1 hit (L136) — E7d target |
| 6 | `SessionDetailViewModel` has no engine caller | ✅ `grep 'terminalEngine'` = 0; `TerminalApprovalDecision` import dropped; `CancellationException` kept (13 other uses, verified) |
| 7 | live symbols deliberately kept (pruning them would break compile) | ✅ `isCommandExecutionTool` (used L735 via `shellCommandInfo`), `parseShellCommandArguments` (declared L1317, called L422), `ChatToolGrouping.kt` untouched |
| 8 | GitHub commit/push untouched and API-only | ✅ 0 hits for `terminalEngine`/`executeCommand`/`ProcessBuilder`/`Runtime.getRuntime` in `GitHubCommitManager.kt`; push = `pushWorkspaceChangesToGitHub` → `commitAndPushMultiFile` (Git Database API) |
| 9 | `commitAndPushGit` / `pushGitHubSyncChanges` still wired | ✅ `onCommitAndPush` → `onCommitAndPushGit` → `viewModel::commitAndPushGit`; testTags `git_commit_message_input` + `git_github_push_button` unchanged |
| 10 | unknown/removed tool names render safely | ✅ new `ChatUnknownToolNameTest` — 4 `@Test`, pure JVM, no Compose: `ToolGroupSegment` fallback, `terminal_run_command` → `CommandSegment`, unknown ≠ question/command, malformed JSON + `\u0000` output never throw; `formatToolDisplayName` `else -> toolName` verified by reading |
| 11 | no dead import/variable left behind | ✅ unused `val workingDir` dropped from `CommandExecutionCard`; no import removed on a text-count basis (ERRORS #22 rule) |
| 12 | `diagnostics` + remote byte check | ✅ `diagnostics` OK on 10 main files + new test; **all 11** blobs checked: remote `contents.size` == local `wc -c` |

### UI surface removed in E7c2
- **Only the per-command "Re-run" button** — both variants: the compact `CommandExecutionCard`
  header button and the full `ToolExecutionCard` button (`Icons.Rounded.Refresh` + `Text("Re-run")`).
- No tab, dialog, menu entry, rail button or toolbar action changed.
- The local "Stage & Commit" **button** was already removed in S2-E6; E7c2 removed only its dead
  backing functions and rewrote the leftover hint text in `GitToolWindowContent`.

### Deferred (recorded in PROGRESS.md "FUTURE / DEFERRED")
- `re-run button: restore in Step 6 using the safe shell path` (`RunCommandTool`,
  `/system/bin/sh -c`, 64 KB cap, 5–300 s, Plan-mode block) — never via `core/terminal`.
- local git stage/commit → STEP 8 with the rebuilt Git panel.

## §S2-E7a/E7b/E7c1 — `core/command` package + IDE TERMINAL panel removal (2026-12-14)

**Commits:** E7a `ae404549` (CI `49195742083` ✅), E7b `79786cb0` (CI `49197799062` ✅, fix of truncated
`ccda5009`), E7c1 `3fac39ce` (parent `79786cb0`, CI `49298770174`).
**Test count: 220** (E7a/E7b pure moves; E7c1 rewrote the 4 tests in `IdeBottomPanelTabsTest` → still 220).

### E7c1 12-check table
| # | Check | Result |
|---|---|---|
| 1 | `IdeBottomToolTab.TERMINAL` gone from main **and** test | ✅ 0 hits; enum is now `PROBLEMS`/`GIT`/`ATON` |
| 2 | `IdeBottomPanelTabs.parse` fallback kept | ✅ object untouched (19 lines, `runCatching{valueOf}.getOrNull() ?: fallback`); rewritten test asserts `parse("TERMINAL")==null` |
| 3 | terminal panel + approval dialog deleted | ✅ 0 hits for `TerminalToolWindowContent`, `IdeTerminalApprovalDialog` |
| 4 | terminal callbacks/params gone | ✅ 0 hits for `terminalSnapshot`, `ideTerminal`, `hasPosixGitBinary`, `rail_terminal_button`, `tool_bar_terminal` |
| 5 | route/param rename complete | ✅ 0 hits for `initialTerminalDir`, `openTerminalIn`, `onOpenTerminal`; `ProjectBrowserRoute(projectId, initialFilePath, initialLine)` |
| 6 | orphaned files deleted, no dangling importer | ✅ `feature/terminal/` removed; `grep -rn "feature/terminal"` = 0; `TerminalCommandInput`/`TerminalApprovalDialog` = 0 hits |
| 7 | duplicate menu entries resolved, no feature silently dropped | ✅ tree menu + context sheet keep `onRevealInFilesApp`; project info keeps `Browse Files`; action id `open_terminal`→`open_project_files` |
| 8 | kept on purpose | ✅ `ProjectTreeComponents` `Icons.Rounded.Terminal` (SCRIPT file-type icon), `core/terminal/*` (E7d), `ThemeGuardTest` allow-list path `core/terminal/TerminalAnsiParser.kt` |
| 9 | local-git stubs still declared (E7c2 target) | ✅ `stageAndCommitLocalGit`, `stageAndCommitSelectedGit`, `commitAndPushGit`, `pushGitHubSyncChanges` present and wired |
| 10 | dead code removed at the producer | ✅ `requestTerminalApprovalFromUser` (reject-only bridge) + the **2 stale `initializeIdeTerminalSession(...)` calls** that would not compile |
| 11 | unused imports | ✅ 32 truly-dead imports dropped from `IdeBottomPanels`; pre-existing dead imports elsewhere left untouched (no `allWarningsAsErrors`) |
| 12 | `diagnostics` + remote size check | ✅ No syntax problems on 12 files; `contents` API `size` matches local `wc -c` on 6 sampled files (guards ERRORS #21) |

### CI history for E7c1
- **`3fac39ce` → CI `49298770174` ❌** — `IdeBottomPanels.kt` 9 compile errors, all from ONE cause: the import
  sweep had deleted `androidx.compose.runtime.getValue` + `setValue` (invisible to a text-count grep because
  they are `by`-delegate operators only) ⇒ `Property delegate must have a 'getValue(...)' method`,
  `Type 'MutableState<…>' has no method 'setValue(...)'`, and the cascades `'when' must be exhaustive`
  (L108/L112) + `Function invocation 'size(...)' expected` (L496). See ERRORS #22.
- **`37dccd96` → CI `49306916473` ✅ SUCCESS** — all 11 steps green (unit tests + debug APK build + archive
  verify + artifact upload). Only `IdeBottomPanels.kt` changed (+2 import lines, 34,518 → 34,600 bytes).


651:
## §S2-E7d — `core/terminal` deleted + command-safety tests hoisted (2026-12-15) — `aa9dde40`, CI `49466045049` (#110)

| চেক | ফল | Evidence |
|---|---|---|
| `core/terminal/` পুরো ডিলিট | PASS | `ls .../core` → `terminal` নেই; নতুন tree-তে `core/terminal/*` = 0 entry (recursive tree verify, `truncated=false`, 341 entries) |
| `AgentTerminalTools.kt` ডিলিট | PASS | tree scan: `AgentTerminalTools` = 0; `grep -rn AgentTerminalTools app/src` = 0 |
| ৭টি `terminal_*` tool নাম (একটি করে grep) | PASS | ৭টি নামই main+test+res-এ শুধু ইচ্ছাকৃত ৩ জায়গায় (`ChatToolGrouping` keep, `AtonChatComponents` keep, `ChatUnknownToolNameTest` keep); AI-facing prompt-এ ০ |
| ২১টি মৃত symbol main-এ | PASS | `TerminalEngine`, `TerminalEngineConfig`, `TerminalSessionManager`, `TerminalProcessManager`, `TerminalHistoryRepository`, `RoomTerminalHistoryStore`, `TerminalHistoryStore`, `TerminalBackend`, `AndroidShellBackend`, `TerminalEvent`, `TerminalOutputCollector`, `TerminalAnsiParser`, `TerminalResult`, `TerminalPermissionManager`, `TerminalPermissionEvaluation`, `TerminalPermissionOutcome`, `DetectedExecutable`, `TerminalEnvironmentInfo`, `TerminalProcessHandle`, `createTerminalTools`, `TerminalSession` — প্রতিটি আলাদা grep-এ main-এ 0 hit |
| `core.terminal` import/residue | PASS | `grep -rn 'core.terminal' app/src` = 0 |
| `isAlwaysAllowPermitted` নতুন ঠিকানা | PASS | `core/command/CommandRiskClassifier.kt` L346-368; hoisted test 06/06b এটাই কল করে, পাস-যোগ্য |
| `run_command` + `OutputSanitizer` untouched | PASS | `WorkspaceAndShellTools.kt` এ কোনো edit হয়নি; `OutputSanitizer.kt` অপরিবর্তিত (43 লাইন), এখন ২টি টেস্ট আছে |
| Tool count পুনর্গণনা | PASS | inspection 15 + mutation 7 + workspace/shell 4 = **26** (with) / **22** (without); `Phase5AgentEngineTest` 22/15 assertion অপরিবর্তিত ও সঠিক; কোনো টেস্ট 29 assert করত না |
| syntax check (১৩ ফাইল) | PASS | `diagnostics` → `No syntax problems found.` |
| `@Test` মোট | 215 | আগে 224 (−15 `Phase6TerminalEngineTest`, +6 `Phase6CommandSafetyTest`) |
| CI বিল্ড + টেস্ট | PASS | run #110 `49466045049` **conclusion=success**, 11/11 ধাপ green; artifact `aton-code-debug-apk` **23,952,283 B** (−129 KB from 24,081,337 B as `core/terminal` left) |
## §S2-E8 — v2 STEP 3 package rename (2026-12-15) — `6f037ded`, CI `49474548745` (#111)

| চেক | ফল | Evidence |
|---|---|---|
| `applicationId` | PASS | `app/build.gradle.kts:17` = `com.atoncode.app` (আগে `aton.codes`) |
| `namespace` | PASS | `app/build.gradle.kts:13` = `com.atoncode.app` (আগে `com.example`) |
| সোর্স প্যাকেজ | PASS | `src/main/java/com/atoncode/app/**` অপরিবর্তিত ছিল; শুধু `MainActivity` সরানো হয়েছে |
| `aton.codes` উচ্ছেদ | PASS | `grep -rn 'aton.codes' AtonCode/ --exclude-dir=build --exclude-dir=.git` = **0 hit** |
| `com.example` main-এ | PASS | শুধু `ProjectWorkspaceManager`-এর generated scaffold template (`com.example.app`, ৩ লাইন) — ইচ্ছাকৃত sample text |
| Manifest activity | PASS | `android:name="com.atoncode.app.MainActivity"`; manifests-এ আর `com.example` নেই |
| FileProvider authority | PASS | `${applicationId}.fileprovider` প্লেসহোল্ডার → স্বয়ংক্রিয়ভাবে `com.atoncode.app.fileprovider`; কোডে hardcode নেই (`ProjectFileManager` `context.packageName` ব্যবহার করে) |
| `R` resolve | PASS | `R.string`/`R.drawable`/`R.font` ব্যবহারকারী ৫টি ফাইলেই `import com.atoncode.app.R` আছে (প্রতিটি আলাদা grep-এ যাচাই) |
| `BuildConfig` resolve | PASS | `ChatMessageItem.kt` + `ExampleInstrumentedTest.kt` দুটোতেই `import com.atoncode.app.BuildConfig` |
| টেস্ট প্যাকেজ | PASS | ৪০টি টেস্ট ফাইলে `package com.example` — শুধু টেস্ট প্যাকেজের নাম, app id-র সঙ্গে সম্পর্কহীন; কম্পাইল ও পাস করেছে |
| Room DB / DataStore নাম | PASS (রাখা হয়েছে) | `aton_code.db` + `aton_preferences` অপরিবর্তিত; `schemas/com.atoncode.app.core.database.AtonDatabase/` আগেই সঠিক ছিল → **কোনো DB migration দরকার হয়নি** |
| signing / targetSdk | PASS | `signingConfigs` ও `targetSdk = 28` অপরিবর্তিত |
| CI artifact নাম | PASS | `aton-code-debug-apk` অপরিবর্তিত (23,952,060 B) |
| syntax check (১০ ফাইল) | PASS | `diagnostics` → `No syntax problems found.` |
| CI বিল্ড + টেস্ট | PASS | run #111 `49474548745` conclusion=success, 11/11 green, artifact `aton-code-debug-apk` 23,952,060 B |
| টেস্ট সংখ্যা | 215 (অপরিবর্তিত) | rename-এ কোনো টেস্ট যোগ/বাদ হয়নি |
## §4-ACCENT — teal → gold-amber accent (commit `68701cf4`)

### Scope
`BuiltInThemes.kt` (10 seed values + KDoc), `Theme.kt` (1 KDoc line), `ThemeSystemTest.kt`.

### JS-computed ratios (this session, not copied)
| pair | Light | Dark |
|---|---|---|
| onAccent / accent | **5.44** (`#FFFFFF` on `#945E00`) | **11.75** (`#1A1408` on `#F4C97A`) |
| accent / background | **5.17** | **11.63** |
| accent / surface | 5.44 | 10.73 |
| accent / card | 4.87 | 9.98 |
| onAccentContainer / accentContainer | 8.14 (`#5C3D00` on `#F5E8CB`) | 8.53 (`#F4C97A` on `#3A2E14`) |
| derived primaryContainer text | 13.18 (`#EAE0CF`) | 10.57 (`#383329`) |
| text.muted / bg | 4.95 | 5.54 |
| warning / bg | 6.10 (`#A83A00`) | 8.67 (`#FF9A62`) |

### Final status palette
| role | Light | Dark |
|---|---|---|
| success | `#1F7A4D` (5.05) | `#4ADE80` (10.39) |
| warning | `#A83A00` (6.10, hue 21) | `#FF9A62` (8.67, hue 21) |
| danger | `#B3261E` (6.21) | `#F87171` (6.55) |
| info (old teal) | `#2F6F6A` (5.54) | `#5FB8AE` (7.72) |

### Test changes (deliberate, nothing deleted)
| test | old expectation | new expectation | reason |
|---|---|---|---|
| `seed hex round-trips` | `#5FB8AE` | `#F4C97A` | dark primary seed changed with the accent |
| `step 4 palette uses the calm teal accent…` → `…uses the gold accent…` | `#2F6F6A` / `#5FB8AE` | `#945E00` / `#F4C97A` | accent role is now gold-amber; neutrals (`#FAF9F7`, `#14161A`) still pinned |
| **NEW** `gold accent and warning stay distinct and readable` | — | 4 assertions × 2 themes | guards onAccent/accent, accent/bg, container text, warning/bg **and** that warning leans redder than the accent |

Tests: **222 → 223** (`ThemeSystemTest` 15 → 16). `ThemeGuardTest` untouched — no new `Color(0x…)` literals.

### Checks
| চেক | ফল | Evidence |
|---|---|---|
| old teal accent values gone from code | PASS | `grep -rn 2F6F6A` / `5FB8AE` in `app/src` → only `ThemeSystemTest` expectations updated; seed files now gold |
| teal still present where intended | PASS | `2F6F6A`/`5FB8AE` only as `info` seed values (`BuiltInThemes.kt:44,69`) |
| `Color(0x` outside theme files | PASS (none new) | 10 files, all on the `ThemeGuardTest` allow-list (theme definitions + 3 brand/icon files) |
| selection / links / switches / focus / progress / send button | PASS | `MaterialTheme.colorScheme.primary` ← `tokens.accent.primary` (`Theme.kt:121`); `Switch`/`Checkbox`/`Slider` usage = 0 in the app, no hard-coded `checked*Color` |
| `ThemeGuardTest` unchanged | PASS | no new literals introduced |
| syntax check (3 files) | PASS | `diagnostics` → `No syntax problems found.` |
| logo files untouched | PASS | commit touches only the 3 Kotlin files |
| CI build | PENDING | checked at the start of the next turn |

## §S4-LOGO-a — launcher / notification / splash logo resources (commit `0a63f2a9`)

### Scope
31 binary PNGs from `AtonCode logo/res/` (523,119 B) + 3 text files + 2 deletions.

| চেক | ফল | Evidence |
|---|---|---|
| source used | PASS | `AtonCode logo/res/` directly (user confirmed 2026-12-15); **no** SVG, **no** ZIP |
| old vector resources removed | PASS | `drawable/ic_launcher_background.xml`, `drawable/ic_launcher_foreground.xml` → tree entries `sha:null`; remote tree of `0a63f2a9` has no `res/drawable/ic_launcher_*.xml` |
| `drawable-v24` variants | PASS (never existed) | `find res -name 'ic_launcher_background.xml' -o -name 'ic_launcher_foreground.xml'` → only `values/ic_launcher_background.xml` (colour, intended) |
| duplicate resource names | PASS | JS per-directory basename count → **none**; cross-density counts expected (5 densities / 6 with anydpi) |
| `ic_launcher` in each density | PASS | `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png` + `_round` + `mipmap-anydpi-v26/*.xml` |
| adaptive icon has monochrome | PASS | pack XML has `<monochrome android:drawable="@drawable/ic_launcher_monochrome"/>`; monochrome PNG in all 5 drawable densities |
| Manifest icon / roundIcon | PASS (unchanged) | `AndroidManifest.xml:37/40` already `@mipmap/ic_launcher` / `@mipmap/ic_launcher_round` |
| notification small icon | PASS | `AgentBackgroundNotificationHelper.kt:100,138` → `R.drawable.ic_stat_aton`; `grep R.drawable.ic_launcher_foreground` main = **0** |
| splash icon + black background | PASS | `themes.xml:9` `@drawable/splash_icon`, `:8` `@color/aton_splash_background` = `#FF000000`; `core-splashscreen` already a dependency, so no `values-v31` split needed |
| `targetSdk` untouched | PASS | `app/build.gradle.kts` not in the commit (still 28) |
| theme colours untouched | PASS | `colors.xml` only gained `aton_splash_background`; `aton_background_dark`/`aton_primary_blue` unchanged |
| every referenced name exists | PASS | `@drawable/ic_launcher_foreground`, `@drawable/ic_launcher_monochrome`, `@drawable/splash_icon`, `@color/ic_launcher_background`, `@color/aton_splash_background`, `@mipmap/ic_launcher*` — all present in the new tree |
| tests referencing old drawables | PASS | `grep -rn ic_launcher app/src/test` = 0 hits |
| syntax check (7 files) | PASS | `diagnostics` → `No syntax problems found.` |
| APK size delta | EXPECTED ≈ +510 KB | res +523,119 B, vectors −839 B ⇒ net **+522,280 B** (limit ≤ 1 MB) |
| CI build | PENDING | run for `0a63f2a9` is checked at the start of the next turn |
| notification icon legibility at 24dp | NOT TESTED | needs a device; `ic_stat_aton.png` (mdpi 521 B … xxxhdpi 2,697 B) is white-on-transparent per the pack |

## §S4-E3a / 3b — input bar: token migration + model chip into composer (commits `f669138c`, `c9a5fd6f`)

### 3a — tokens only (`f669138c`, CI #121 ✅)
| চেক | ফল | Evidence |
|---|---|---|
| `LocalAtonColors` removed from `ChatComposer.kt` | PASS | `grep -c atonColors` → **0**, `grep -c LocalAtonColors` → **0**; import swapped to `LocalAtonTokens` |
| token var name matches S4-E2 convention | PASS | `val themeTokens = LocalAtonTokens.current` (same as `ChatMessageItem.kt:167`, `SessionDetailScreen.kt:151`) |
| all 8 old field reads migrated | PASS | `warningContainer`→`status.warningContainer` (1), `warning`→`status.warning` (2), `mutedText`→`text.muted` (2), `planContainer`→`status.planContainer` (1), `planAccent`→`status.plan` (2) |
| new `Color(0x…)` literals | PASS (none) | `grep -c 'Color(0x'` → 0; `ThemeGuardTest` untouched |
| small polish | PASS | pill `color`/`border` now `chat.inputBackground` / `chat.inputBorder` (previously unused tokens); text contrast already guarded by `chat surfaces keep their text readable in both themes` |
| unused imports after migration | PASS | `androidx.compose.ui.graphics.Color` still needed (`NoticeBanner` params); nothing dangling |

### 3b — model chip moved from the top bar into the composer (`c9a5fd6f`)
| চেক | ফল | Evidence |
|---|---|---|
| composer signature | PASS | `modelLabel: String = ""`, `onOpenModelPicker: (() -> Unit)? = null` (nullable ⇒ no other call site could break) |
| single call site updated | PASS | `SessionDetailScreen.kt` composer call passes `modelLabel = modelPillLabel`, `onOpenModelPicker = { showModelPicker = true }` (named args, grep-verified) |
| top-bar chip removed | PASS | `grep -rn model_selector_pill app/src/main` → only `ChatComposer.kt:465`; `grep` in `app/src/test` → 0 |
| tag preserved | PASS | new chip keeps `testTag("model_selector_pill")` |
| now-unused imports/params in the top bar | PASS | `KeyboardArrowDown` import removed (grep: 0 hits in `SessionDetailScreen.kt`); `clip`/`Arrangement`/`Alignment`/`AtonMonoTypography`/`formatTokenCount`/`totalTokensUsed`/`showModelPicker` all still used (counted individually) |
| nothing lost from the top bar | PASS | title `Text` + token-count `Text` + back button + overflow menu unchanged; `showModelPicker` sheet still opened from the new chip |
| label truncation | PASS (code) | `maxLines = 1`, `overflow = TextOverflow.Ellipsis`, `Modifier.weight(1f)` inside a `widthIn(max = 128.dp)` Surface |
| touch target ≥ 48dp | PASS (code) | `Modifier.minimumInteractiveComponentSize()` applied before `clickable` (Material 3 guarantees ≥48×48dp touch area even though the visible pill is 36dp tall) |
| width ≈ 40 % of the bar | PASS (computed) | bar 328dp at a 360dp screen (16dp outer padding ×2) → chip cap **128dp = 39.0 %** |
| bar stays one line at 360dp / keyboard open / font scale 1.3 | PASS (code + arithmetic) | single `Row`: add 44 + 2 + chip ≤128 + 6 + 6 + send 44 = 230dp fixed → text field ≥86dp; chip label shrinks with ellipsis, chip never exceeds its cap, so send/stop are never pushed out; no `FlowRow`/wrap, `maxLines = 1` on the label |
| Plan/Act, permission chip, attach menu, send/stop behaviour | PASS (unchanged) | no edit to those blocks in either commit |
| syntax check | PASS | `diagnostics` on `ChatComposer.kt` + `SessionDetailScreen.kt` → no problems |
| CI | 3a #121 ✅ · 3b #122 ✅ (artifact `aton-code-debug-apk` 24,470,007 B) | 15/15 steps green |



### Scope
`core/ui/components/AtonButtons.kt` (new `AtonLogoImage`), `navigation/AtonAppDrawer.kt`
(header), `feature/settings/SettingsExtrasComponents.kt` (`AboutSectionCard`),
`feature/chat/SessionDetailScreen.kt` (empty-state badge), plus `store-assets/` (2 PNGs).

| চেক | ফল | Evidence |
|---|---|---|
| new shared composable | PASS | `AtonLogoImage(size: Dp = 32.dp)` in `AtonButtons.kt`; `LocalAtonTokens.current.isDark` → dark `aton_logo_transparent`, light `aton_logo_tile` |
| no tint / no colour filter | PASS | `Image(painter = painterResource(...), contentScale = ContentScale.Fit)` — no `colorFilter`, no `tint` |
| aspect ratio kept | PASS | `ContentScale.Fit` |
| `contentDescription = "AtonCode logo"` | PASS | all three call sites go through the helper (single literal) |
| drawer header 32dp | PASS | `AtonAppDrawer.kt` `Row` + `AtonLogoImage(size = 32.dp)` + 10dp gap + the two existing `Text`s |
| About card 56dp instead of the Info icon | PASS | `SettingsExtrasComponents.kt` `TintedIconTile(Icons.Rounded.Info…)` → `AtonLogoImage(size = 56.dp)`; `Icons.Rounded.Info` import kept (licences row L~1186 still uses it), `TintedIconTile`/`AtonTileTint` still used elsewhere (10 sites) |
| chat empty state exists → logo added | PASS | `SessionDetailScreen.kt` L589 `AtonLogoBadge(88.dp)` → `AtonLogoImage(size = 64.dp)`; import swapped `AtonLogoBadge` → `AtonLogoImage` |
| `AtonLogoBadge` still declared | PASS (kept on purpose) | no call sites left; fun retained in `AtonButtons.kt` for future use (nothing deleted) |
| `AtonLogoBadge`/`AtonAppDrawerContent`/`AboutSectionCard` in tests | PASS (0 hits) | `grep` over `app/src/test` → 0 → test count unchanged **223** |
| every drawable name exists once | PASS | `aton_logo_tile.png` (82,727 B) + `aton_logo_transparent.png` (94,762 B) in `drawable-nodpi/`; no duplicates |
| store-assets copied | PASS | `store-assets/play_store_icon_512.png` (82,919 B) + `store-assets/aton_logo_master_1254.png` (642,356 B) — repo root, outside `app/src` (not compiled) |
| README | PASS (absent) | no `README.md` anywhere → none created |
| binary byte-exactness | PASS | master PNG read-reconstructed ↔ `sha256sum` both `a6645d0b…5ca58b`; small icon `base64 -w0` length `110560` exact |
| remote content == local | PASS (after fix) | decoded remote blobs of all 4 Kotlin files == `cat` local (`fixed==actual: true`, 233/269/1898/1067 lines) |
| syntax check (4 files) | PASS | `diagnostics` → `No syntax problems found.` |
| `Color(0x…)` new literals | PASS (none) | `ThemeGuardTest` untouched |
| theme colours / logo files / targetSdk / DB / DataStore | PASS (unchanged) | no palette edit, no `mipmap`/`drawable` edit, `targetSdk = 28`, no DB/DataStore change |
| CI build #118 `b71e59b8` | **FAIL** | `:app:compileDebugKotlin` → `Syntax error: Expecting a top level declaration` at `AtonButtons.kt:234` & `SettingsExtrasComponents.kt:1898` — stray `<n>:` line at EOF from a `read`-prefix strip bug (ERRORS #32) |
| CI build #119 `f0b60f4c` | **FAIL** | same root cause |
| CI build #120 `a5e8fe01` | PENDING | fix removes the stray line-numbers; checked next turn |



### Scope
`ChatMessageItem.kt`, `SessionDetailScreen.kt`, `core/ui/components/AtonChatComponents.kt`,
`MarkdownRenderer.kt`, `ApprovalDiffDialog.kt`, `CodeBlockRenderer.kt`, `core/ui/theme/Type.kt`,
`core/ui/theme/Theme.kt`, `app/src/test/.../ThemeSystemTest.kt` — 9 files, 229,518 bytes.

| চেক | ফল | Evidence |
|---|---|---|
| `atonColors` removed from the 3 edited chat files | PASS | `grep -c atonColors` = 0 (exit 1) in `ChatMessageItem.kt`, `SessionDetailScreen.kt`, `AtonChatComponents.kt` |
| `semanticColorsOf` removed everywhere | PASS | `grep -rn semanticColorsOf` over main = 0 hits |
| `LocalAtonColors` declaraction kept (other files still use it in part 3) | PASS | `Theme.kt:96 val LocalAtonColors = staticCompositionLocalOf` |
| Removed symbol `JetBrainsMonoFontFamily` references remaining | EXPECTED | only editor/IDE files + the `Type.kt` declaration/alias — chat files now use `AtonLegibleMonoFontFamily` (6 uses swapped) |
| `AtonDimens` import present where used | PASS (fixed this part) | `ChatMessageItem.kt` (30 uses) + `AtonChatComponents.kt` — the missing import in `ChatMessageItem.kt` was the only pre-push blocker |
| New name `AtonLegibleMonoFontFamily` exists before use | PASS | declared in `Type.kt`, used in `AtonChatComponents.kt`, `MarkdownRenderer.kt`, `ApprovalDiffDialog.kt`; `CodeBlockRenderer.kt`'s unused import dropped |
| Test/resource references to old symbols | PASS | tests: no hits for `tonColors`/`semanticColorsOf`/`JetBrainsMonoFontFamily`/`LocalAtonColors` |
| syntax check (9 files incl. test) | PASS | `diagnostics` → `No syntax problems found.` |
| new chat-token contrast guard | PASS | `chat surfaces keep their text readable in both themes`; JS-verified ratios — dark 9.24 (bubble) / 6.58 (thinking) / 13.04 (input), light 14.88 / 6.24 / 17.21 — all ≥ AA_TEXT |
| test count | 221 → **222** | `ThemeSystemTest` 14 → **15** `@Test`; `grep -rn @Test` over test tree = 222 |
| CI build + tests | PASS | run #115 `49507557317` conclusion=success, 15/15 green, artifact `aton-code-debug-apk` **23,955,046 B** (+114 B vs #114) |
| theme colours / targetSdk | PASS (unchanged) | no palette, `targetSdk = 28` or accent edits |
| Bengali glyph fallback | PARTIAL | `AtonLegibleMonoFontFamily` is the same `JetBrainsMonoFontFamily` value — the alias documents intent; whether code blocks actually fall back for Bengali is **NOT TESTED** (needs a device) |
| dark theme on chat at font scale 1.3 | NOT TESTED | needs a device/emulator |

## §S4-E1b fix — CI #113 failure and its fix (commit `3c557fd4`)

### What failed
`Run unit tests` (step 7 of 15) — `SettingsRegistryTest.every stored preference key is owned by exactly one entry`:

```
java.lang.AssertionError: Stored preference keys with no search entry (add them to SettingsRegistry):
dynamic_theme_enabled
```

### Why it failed
The registry test parses `UserPreferencesRepository.Keys` from source and requires every stored key to be
either **owned by exactly one** `SettingsRegistry` entry or **explicitly retired**. Adding
`booleanPreferencesKey("dynamic_theme_enabled")` in part 1b made the count mismatch (owned 25 + retired 7
vs declared 33).

**This is the guard working as designed, not a flaky test.** The alternative — adding the key to
`retiredPreferenceKeys` — would have been wrong: the key is live and drives a visible toggle.

### The fix (2 files, not the test)
| File | Change |
|---|---|
| `SettingsRegistry.kt` | `general.appearance` now lists `dynamic_theme_enabled` in `preferenceKeys`; keywords += `material you`, `dynamic color`, `dynamic colour`, `wallpaper`, `monet`; summary += ", Material You" |
| `SettingsRegistryTest.kt` | **+1 test** (not a deletion): `material you setting is searchable and owns its key` — asserts owner id AND that both search terms resolve |

Tests: 220 → **221**. Nothing was deleted or disabled to get green.

### Lesson recorded as ERRORS #31
Adding a DataStore key now has a checklist: *key + registry entry + keywords + guard test in the same commit*.

### NOT verified
CI #114 (`49491863395`) was still running when this was written; its conclusion is the evidence for this fix.

## §S4-E1b — optional Material You (STEP 4 part 1b, commit `82aa459c`)

**Scope:** 7 files. `UserPreferencesRepository.kt`, `Theme.kt`, `MainActivity.kt`,
`SettingsViewModel.kt`, `SettingsAppScreen.kt`, `SettingsExtrasComponents.kt`, `ThemeSystemTest.kt`.

### Decision: Material You is opt-in, default OFF
| Question | Answer |
|---|---|
| Default value | `false` — app keeps its own calm teal identity on first launch |
| Where stored | DataStore key `dynamic_theme_enabled` (`booleanPreferencesKey`) |
| Where offered | Settings > Appearance, row tag `settings_material_you_toggle` |
| Visibility | **hidden** below API 31 (not disabled) — no control that cannot work |
| What it recolours | **only** the Material 3 `ColorScheme` (buttons, switches, dialogs) |
| What it does NOT recolour | `LocalAtonTokens`, `LocalAtonColors`, `LocalIdeColors` — chat/code/IDE surfaces keep the Aton palette |

**Why the split matters:** the app has 106 `LocalAtonColors` call sites and a code/editor palette
that must stay readable. Recolouring only the Material scheme keeps the feature reversible and
prevents a wallpaper from making syntax highlighting unreadable.

**Why the guard is a pure-JVM test:** `dynamicDarkColorScheme(context)` needs a real Android
context, so it cannot run in `testDebugUnitTest`. The two new tests assert the parts that *can*
be checked off-device — the default is off, and the token tree is unaffected.

### Tests: 218 → **220** `@Test`
| File | Before | After | Change |
|---|---|---|---|
| `ThemeSystemTest.kt` | 12 | 14 | +`material you defaults to off`, +`token tree is independent of the material you flag` |
| other 39 files | 206 | 206 | unchanged |

`grep -rc '@Test'` summed over `app/src/test` = **220** (per-file sum, not mental arithmetic).

### Risks checked before pushing
- `UserPreferences(` is constructed only with defaults (`MainActivity`, `SettingsViewModel`,
  `SessionsViewModel`) — adding a defaulted field cannot break a call site. No test constructs it.
- New params on `AppearanceSectionCard` and `AtonCodeTheme` are trailing **with defaults**, and each
  has exactly one call site (verified by separate greps).
- `ThemeGuardTest` untouched: the only new colours come from the `material3` library, so no new
  `Color(0x…)` literal exists in app code.

### NOT verified
- Not built or run here (no JDK/Gradle/Android SDK); `diagnostics` = syntax only.
- The actual wallpaper colours cannot be observed on this device — needs an Android 12+ phone.

## §S4-E1a — theme palette + tokens refresh (STEP 4 part 1a, commit `e46b8a3d`)

**Scope:** 7 files. `BuiltInThemes.kt` (rewritten), `ThemeDerive.kt`, `Theme.kt`, `Type.kt`,
`DomainModels.kt` (1 label), `SettingsDialogsHost.kt` (licences text),
`ThemeSystemTest.kt` (+3 tests, 1 changed expectation).

### Old vs new values (why)

| Slot | Old (dark / light) | New (dark / light) | Reason |
|---|---|---|---|
| `primary` | `#6B76F5` / `#4752C4` (indigo/blue) | `#5FB8AE` / `#2F6F6A` (muted teal) | STEP 4 wants a calm accent, explicitly not Claude-orange / Google-blue |
| `background` | `#121214` / `#F5F6F8` | `#14161A` / `#FAF9F7` | neutral slate dark, warm off-white light |
| `surface` / `card` | `#1A1B1F` etc. | `#1B1E23` / `#21242A`, `#FFFFFF` / `#F4F2EE` | lifted cards, warm paper |
| theme `name` | `ATON Dark` / `ATON Light` | `Aton Dark` / `Aton Light` | plain casing; **ids unchanged** |
| `text.muted` derivation | `hover(secondary)` → brighter than secondary | `mix(secondary, bg, 0.18f)` → quieter, then AA floor | old muted was *higher* contrast than secondary (8.54 vs 6.63) |

### Contrast verification (replicated `ThemeDerive` math in JS, same constants)

| Pair | Light | Dark | Floor |
|---|---|---|---|
| text.primary / bg | 16.36 | 15.19 | 4.5 |
| text.secondary / bg | 6.63 | 7.67 | 4.5 |
| text.muted / bg | **4.93** | **5.56** | 4.5 |
| text.primary / card | 15.39 | 13.04 | 4.5 |
| accent.primary / bg | 5.54 | 7.72 | 3.0 |
| accent.secondary / bg | 7.11 | 6.92 | 3.0 |
| accent.tertiary / bg | 6.37 | 7.73 | 3.0 |
| onPrimary / primary | **5.83** | **8.33** | 4.5 |
| status success/warning/danger/info | 5.05 / 5.63 / 6.21 / 5.68 | 10.39 / 9.54 / 6.55 / 9.39 | 4.5 |
| border / bg | 1.52 | 1.56 | 1.4 |
| onPrimaryContainer / primaryContainer | 5.05 (`#DAE3E0`) | 5.85 (`#203032`) | 4.5 |
| **all 11 syntax colours / code bg** | all ≥ 4.5 | all ≥ 4.5 | 4.5 |

### Tests

- `ThemeSystemTest`: 9 → **12** `@Test` (repo total 215 → **218**).
  - *Changed deliberately:* `seed hex round-trips` expected `#6B76F5` → `#5FB8AE` (palette changed).
  - *Added:* `built-in theme names and ids are the Aton pair`, `step 4 palette uses the calm teal accent on a neutral surface`, `muted text is quieter than secondary but still readable`.
  - *Not deleted, not disabled.*
- `ThemeGuardTest`: untouched, no new `Color(0x…)` outside the allow-list (checked by grep: `Color(0x` in the 7 changed files → only pre-existing `Contrast.kt`/`ThemeDerive.kt` entries).

### Fonts (user's extra check)

| File | Size | OS/2 usWeightClass | Variable? |
|---|---|---|---|
| `res/font/inter.ttf` | 66,592 B | 400 | no (`fvar` absent) |
| `res/font/jetbrains_mono.ttf` | 57,404 B | 400 | no (`fvar` absent) |

Both are **static single-instance Regular** files; `Type.kt` maps Medium/SemiBold/Bold onto them,
so Compose synthesises those weights. Nothing to subset further, so the APK size should be
**unchanged** (~23.95 MB); CI artifact size on the next run is the evidence.
Both are SIL OFL 1.1 and are now credited in the in-app licences dialog.

### NOT verified
- Not built or run on this device (no JDK/Gradle/Android SDK). `diagnostics` = syntax only.
- Bengali glyph rendering + font-scale 1.3 dark-theme check are **deferred to part 2** (chat screen),
  as agreed in the plan checklist.

## §S2-E9 — v2 STEP 2 final report (2026-12-15, doc-only)

STEP 2-এর "Done when" শর্ত পূরণের পূর্ণ প্রমাণ। সব সংখ্যা এই মুহূর্তে রেপো/CI থেকে পুনঃযাচাই করা
(কোনো ফাইল বদলানো হয়নি — শুধু এই রিপোর্ট + তিনটি bookkeeping সংশোধন)।

### APK আকার (আগে → পরে)
| ধাপ | artifact `aton-code-debug-apk` | CI |
|---|---|---|
| আগে (v2 STEP 1 baseline, `d39c8cd8`) | **144.6 MB** (run `149980732526`) | pre-cleanup |
| প্রথম cleanup proof (§S2-E2 শেষ) | **24.8 MB** (25,990,571 B) → **−119.8 MB** | — |
| এখন (STEP 3 শেষ, `6f037ded`) | **23,952,060 B ≈ 22.8 MiB** (run #111 `49474548745`) | ✅ 11/11 |

**মোট হ্রাস ≈ 121 MB (−84%)** — মূলত ১৪০ MB-এর PRoot/Termux rootfs payload + native libs বাদ যাওয়ায়।

### টেস্ট: 275 → 215 (নিট −60), এবং প্রতিটি ডিলিট কেন
| ধাপ | commit | Δ | কারণ |
|---|---|---|---|
| বেসলাইন | `e141933e` | **275** | (৪১ ফাইল, GitHub history থেকে গোনা) |
| S2-E3a/b1/b2 | `8c7be98d`,`d8bcdf5f`,`ebb34ce9` | **+6 → 281** | +4 `ShellQuotingTest`, +4 `IdeBottomPanelTabsTest`, −2 পুরনো Run-config test (যে ক্লাসগুলো আর নেই) |
| S2-E4, E5, E6a, E6b | — | 281 (অপরিবর্তিত) | শুধু UI/plumbing, কোনো টেস্ট-কাভারেজ ছিল না |
| S2-E6c | `c2b498a4` | **−14 → 267** | `LinuxEnvironmentTests` (14) কেবল ডিলিট হওয়া `RootfsExtractor`/`ProotCommandBuilder`/`LinuxPaths`/`BindMount`/`RootfsProgress` পরীক্ষা করত |
| S2-E6d | `2de5b3dd` | **−47 → 220** | `ShellCoreTest` (24) → `ShellCore`/`ShellSession`/`PrefixProvisioner`/`BootstrapAssetVerifier`; `NativeShellCoreTest` (14) → `NativeShellCore`; `TermuxRelocationTest` (7) → `TermuxRelocation`; `PrefixProvisionerSymlinkTest` (5) → `PrefixProvisioner` — সবই ডিলিট হওয়া ক্লাস; +3 `TerminalExtraKeys` assertion নতুন ফাইলে সরানো |
| S2-E6e | `20ad928b` | 220 (অপরিবর্তিত) | build-config only |
| S2-E7c2 | `36f3242e` | **+4 → 224** | নতুন `ChatUnknownToolNameTest` (অজানা/সরানো tool-name নিরাপদে render হয়) |
| S2-E7d | `aa9dde40` | **−9 → 215** | `Phase6TerminalEngineTest` (15) কেবল ডিলিট হওয়া `TerminalEngine`/`TerminalSessionManager`/`TerminalProcessManager`/`TerminalEvent`/`TerminalAnsiParser`/`TerminalHistoryRepository` পরীক্ষা করত; +6 নতুন `Phase6CommandSafetyTest` (৩টি verbatim hoisted + ৩টি sanitizer/redactor) |

**কোনো passing test কখনও “green পেতে” ডিলিট করা হয়নি** — প্রতিটি ডিলিট হওয়া টেস্ট শুধুই ডিলিট হওয়া
কোড টেস্ট করত, এবং প্রতিটি ধাপে বেঁচে থাকা ক্লাসের নিজস্ব টেস্ট অটুট/সরানো হয়েছে (§S2-E6c #4, §S2-E6d #4, §S2-E7d)।

### অপসারিত লাইন (v2 STEP 2, `e141933e` → `6f037ded`)
GitHub compare API: **121 ফাইল পরিবর্তিত, +1,338 / −16,819 লাইন** (Kotlin: +1,328 / −16,720)।
মূল ভর: `core/linux` 1,022 + `core/shell` 2,853 + `core/terminal` 4,438 + `feature/terminal` 2,200 +
`feature/run` 633 + script/CI setup 324+86 + `ProjectsViewModel` Run 277 + `IdeRunConfigManager` 387।

### grep প্রমাণ (removed-class reference-free)
- `com.termux`, `commons.compress`, `org.tukaani` → main+test-এ **0** (§S2-E6e #1)।
- `ProotTerminalBackend`, `LinuxEnvironmentManager`, `RootfsExtractor`, `TermuxRelocation`, `AtonApiReceiver`, `ShellCore`, `TerminalEngine`, `AgentTerminalTools` — প্রতিটি প্রতিটি ধাপে আলাদা grep-এ **0**।
- `IdeRunConfigManager`/`RunConfigStore`/`RunRoute`/`TerminalRoute`/`TerminalForegroundService` → **0**।
- `aton.codes` → পুরো রেপোতে **0** (§S2-E8)।

### ⚠️ ডকুমেন্টেশন-সংশোধন (এই রিপোর্টে ধরা পড়েছে)
S2-E6d-তে টেস্ট কাউন্ট ভুল যোগ হয়েছিল: লেখা ছিল `267 → 235`, প্রকৃত `267 → 220` (২টি সংখ্যা
পরস্পর সোয়াপ হয়ে গিয়েছিল)। ফলে S2-E7c2/E7d-এর “235/239/230” রেকর্ডও +15 বেশি ছিল।
সংশোধন করা হয়েছে: S2-E6d = 220, S2-E7c2 = 224→, S2-E7d = 215 (নিট −60)। দেখুন ERRORS #28।
CI-সংশ্লিষ্ট কিছু বদলায় না — সব CI সত্যিই **green** ছিল।

### “app opens and chat works”
**NOT TESTED** — এই ডিভাইসে JDK/Gradle/SDK নেই, তাই কেউ বিল্ড/ইনস্টল/চালাতে পারেনি। বিল্ড প্রমাণ =
CI artifact `aton-code-debug-apk` (§S2-E8); ইনস্টল+চালানোর প্রমাণ ব্যবহারকারীর `aton-code-debug-apk`
(run #111) নিজে ফোনে চালিয়ে দিতে হবে।

## §S4-FINAL — STEP 4 (theme + UI restyle) চূড়ান্ত রিপোর্ট (2026-12-15)

**লক্ষ্য (MASTER_PROMPT_v2 §STEP 4):** একটাই টোকেন-ট্রি থেকে পুরো অ্যাপের রঙ — কোনো স্ক্রিনে
hard-coded রঙ নয়; নতুন গোল্ড-অ্যাম্বার accent; লোগো ইন-অ্যাপ; প্রতিটি স্ক্রিন টোকেনে।

### পার্ট → commit → CI

| পার্ট | commit | CI run | ফল | artifact |
|---|---|---|---|---|
| 1a টোকেন+থিম প্যালেট | `e46b8a3d` | #112 `49482641150` | ✅ | 23,953,463 B |
| 1b Material You (ডিফল্ট off) | `82aa459c` ❌ → `3c557fd4` | #113 `49489092602` ❌ → #114 `49491863395` | ✅ (fix) | 23,954,932 B |
| 2 chat screen | `f9ef7bb9` | #115 `49507557317` | ✅ | 23,955,046 B |
| 2b LOGO-a (launcher/notif/splash) | `0a63f2a9` | #116 `49513899318` | ✅ | 24,468,679 B |
| 2d ACCENT (teal → gold-amber) | `68701cf4` | #117 `49520482135` | ✅ | — |
| 2c LOGO-b (in-app logo) | `a5e8fe01` | #118/#119 ❌ → #120 `49524679851` | ✅ | 24,470,961 B |
| 3a input bar টোকেন | `f669138c` | #121 `49532734048` | ✅ | — |
| 3b model chip → composer | `c9a5fd6f` | #122 `49542817157` | ✅ | 24,470,007 B |
| 4a pure date buckets(+৮ টেস্ট) | `fdcb5d18` | #123 `49547771987` | ✅ | — |
| 4b drawer restyle | `427fae34` | #124 `49548286029` | ✅ | 24,475,556 B |
| 5a+5b feedback + sessions/projects | `84d2e6af` | #125 `49554802289` | ✅ | — |
| 5c settings + browser + app shell | `e0119dcc` | #126 `49555512208` | ✅ 15/15 | 24,476,184 B |
| 6a cards + settings | `618348aa` | #127 `49561949139` | ✅ | — |
| 6b github + providers | `4f5e9bd1` | #128 `49562465672` | ✅ (rerun) | — |
| 6c chat dialogs + বাকি নন-এডিটর | `d140cc91` | #129 `49562823416` | ✅ | — |
| 6d cleanup (alias/Color.kt/decl.tmp) | `383788f0` | #130 `49565246105` | ✅ | — |

**সর্বশেষ সবুজ run:** #130, 15/15 step (JDK 21 → SDK → Gradle 9.3.1 → `testDebugUnitTest` → `assembleDebug` →
APK non-empty → `unzip -t` → upload `aton-code-debug-apk`)।

### টেস্ট

| মেট্রিক | মান |
|---|---|
| মোট `@Test` | **231** (৪a-তে ২২৩ → ২৩১, +৮ `RelativeDayBucketTest`) |
| `ThemeSystemTest` | 16 (১a-তে প্যালেট আপডেট, ইচ্ছাকৃত) |
| `ThemeGuardTest` | allow-list ১০ → **৯** (6d-তে `Color.kt` entry সরানো; টেস্ট ডিলিট নয়) |
| `SettingsRegistryTest` | 10 |
| নতুন টেস্ট | `core/time/RelativeDayBucket.kt`-এর ৮টি (midnight boundary, clock-skew, 7 vs 8 দিন, DST spring/fall, empty, ordering) |

### ডেলিভারেবল যা প্রমাণিত

- পুরো অ্যাপের রঙ এক টোকেন-ট্রি (`AtonTokens`) থেকে; `ThemeGuardTest` প্রতি `testDebugUnitTest`-এ
  allow-list-এর বাইরে `Color(0x…)` খুঁজে ফেলে (এখন ৯-File allow-list, নতুন literal শূন্য)।
- Gold-amber accent (Light `#945E00`/Dark `#F4C97A`), `warning` ইচ্ছাকৃতভাবে আলাদা (hue 21 বনাম 38–39),
  `info` = retired teal; status রঙ কখনো একা অর্থ বোঝায় না (icon + label)।
- লোগো: launcher (৫ density + adaptive + monochrome), `ic_stat_aton` নোটিফিকেশন, ডার্ক-অনলি transparent,
  drawer/About/chat-empty-এ সঠিক আকার (32/56/64dp), tint নেই, `contentDescription="AtonCode logo"`।
- Drawer-এ তারিখ-ভিত্তিক গ্রুপিং (pure `RelativeDayBuckets`, `DateUtils` নয়), subtitle **"Code with AI"**,
  selected row = accent bar **ও** bold (শুধু রঙে নয়), row ≥48dp।
- 6d-তে ৩৪টি legacy `Color.kt` const + `AtonSpacing` alias সরানো (সব zero-ref, প্রমাণসহ)।

### Step 7-এ deferred (ইচ্ছাকৃত, user নির্দেশ 2026-12-15)

`LocalAtonColors`/`AtonSemanticColors` compat **এখনো টিকে আছে** — যেহেতু Step 7-এর editor rebuild
(`CodeEditorView.kt`, `ProjectEditorChrome.kt`, `ProjectSubScreens.kt`, `IdeColors.kt`, `IdeWorkspace*`,
`IdeBottomPanel*`, `IdeStartPage.kt`, `IdeWorkspaceBars.kt`) সেগুলো প্রতিস্থাপন/মুছবে।
**Step 7 checklist-এ যোগ করতে হবে:** rebuild শেষে `LocalAtonColors`/`AtonSemanticColors`/`semanticFrom`
ডিলিট + `Theme.kt` doc-comment হালনাগাদ।

### device-এ যাচাই বাকি (এখানে অসম্ভব)

| item | কেন বাকি |
|---|---|
| 24dp নোটিফিকেশন আইকন legibility | ডিভাইস নেই |
| বাংলা glyph fallback (mono কোড ব্লকে) | ডিভাইস নেই |
| drawer/empty-state API 28 visuals | ডিভাইস নেই |
| APK সাইজ/টেস্ট সংখ্যা | **PASS** (CI artifact 24,476,184 B, ২৩১ টেস্ট) |

**সিদ্ধান্ত:** STEP 4 **সম্পূর্ণ** — সব পার্ট committed, প্রতিটি commit-এর CI সবুজ (৬b-র একমাত্র ব্যর্থতা
পরিবেশগত Robolectric flake, ERRORS #36; rerun-এ সবুজ)। পরবর্তী: **STEP 5 plan**।

## §S4-E6 — compat removal + cleanup (6a `618348aa`, 6b `4f5e9bd1`, 6c `d140cc91`, 6d `383788f0`)

| যাচাই | পদ্ধতি | ফল |
|---|---|---|
| migrated ফাইলে compat নেই | `grep -c LocalAtonColors` ২০ ফাইলে (6a ৩ + 6b ১০ + 6c ৭) | **0** প্রতিটিতে ✅ |
| `atonColors` var নেই | `grep -c atonColors` একই ২০ ফাইলে | **0** প্রতিটিতে ✅ |
| double-replacement হয়নি | `grep -c 'status.status'` + `'themeTokens.themeTokens'` | **0** প্রতিটিতে ✅ |
| নতুন রঙ যোগ হয়নি | `grep -c 'Color(0x'` | 6b/6c-তে **0**; `AtonCards`-এ **16** (আগেরই, allow-listed) ✅ |
| identity map (দৃশ্যমান রঙ অভিন্ন) | `Theme.kt:semanticFrom` মিলিয়ে | `success→status.success`, `warning→status.warning`, `codeSurface→code.background`, `subtleBorder→line.border`, `mutedText→text.muted`, `planAccent→status.plan`, `infoAccent→status.info`, `infoContainer→status.infoContainer`, `isDark→isDark` ✅ |
| import ঠিক জায়গায় | `grep -n 'core.ui.theme.LocalAtonTokens'` | প্রতিটি ফাইলে ১টি, `com.atoncode` ব্লকে ✅ |
| `ProviderSettingsComponents` import | `grep -c LocalAtonTokens` | **0** ব্যবহার ⇒ অব্যবহৃত import লাইনটি সরানো ✅ |
| `AtonSpacing` ref zero (6d) | লুপে ৮ symbol-এর প্রতিটি আলাদা grep | **0** ✅ |
| `Color.kt` const zero-ref (6d) | `grep -rho 'Aton[A-Za-z0-9_]*'` + identifier-count | ৩৪× `total=1` (শুধু declaration) ⇒ external **0** ✅ |
| `ThemeGuardTest` allow-list | `grep -c ' to "'` | 10 → **9** (`Color.kt` entry সরানো); বাকি ৯ অপরিবর্তিত ✅ |
| `ThemeGuardTest` সততা | `grep -c 'Color.kt'` | **0** — entry মরে-পড়া নয়, কমানো ✅ |
| টেস্ট কাউন্ট | `grep -rc '@Test'` যোগ | **231** (অপরিবর্তিত) ✅ |
| diagnostics | `diagnostics` | 6a ৩/৩, 6b ১০/১০, 6c ৭/৭, 6d ২/২ OK |
| **লোকাল টেস্ট চালানো** | — | **চালানো যায়নি** (JDK/Gradle নেই); CI #127 `49561949139` **success**, #128 `49562465672` **success** (rerun-এর পর), #129 `49562823416` **success**, #130 `49565246105` push-কালে in_progress |

## §S4-E5 — other screens on tokens (5a+5b `84d2e6af`, 5c `e0119dcc`)

| যাচাই | পদ্ধতি | ফল |
|---|---|---|
| কোনো hard-coded রঙ নেই | `grep -c 'Color(0x'` ৬ ফাইলে | **0** প্রতিটিতে ✅ |
| `LocalAtonColors` compat সরেছে | `grep -c atonColors` ৫ স্ক্রিনে | **0** প্রতিটিতে ✅ |
| `LocalAtonTokens` import ঠিক আছে | `grep -n 'import com.atoncode'` | দুই ফাইলে সঠিক ব্লকে (একবার `androidx`-এর মাঝে ভুল জায়গায় ছিল → ঠিক করা) |
| অব্যবহৃত var নেই | `BrowserScreen`-এ ২য় `val themeTokens` | সরানো হয়েছে (১টি `val`, ২টি ব্যবহার) |
| `EmptyState` signature অটুট | কোড-পড়া | `icon/title/subtitle/actionLabel/onAction/modifier/testTag` অপরিবর্তিত ✅ |
| `testTag` অটুট | ২০+ call site-এর `testTag = "..."` প্যারামিটার | প্যারামিটার নিজেই অপরিবর্তিত ⇒ সব tag অটুট ✅ |
| `bannerTeal*` identity map | `Theme.kt:semanticFrom` | `bannerTealContainer = status.infoContainer`, `bannerTealContent = status.onInfoContainer` — রঙ অভিন্ন |
| টেস্ট কাউন্ট | `grep -rc '@Test'` যোগ | **231** (অপরিবর্তিত) ✅ |
| diagnostics | `diagnostics` | ৬ ফাইলেই OK |
| **লোকাল টেস্ট চালানো** | — | **চালানো যায়নি** (JDK/Gradle নেই); CI #125 **success**, CI #126 `49555512208` **success** (15/15 steps, artifact 24,476,184 B) |

## §S4-E4 — drawer (4a `fdcb5d18`, 4b `427fae34`)

| যাচাই | পদ্ধতি | ফল |
|---|---|---|
| pure function-এ কোনো `android.*` import নেই | `grep -c 'import android'` | **0** — শুধু `java.util.Calendar`, `java.util.TimeZone` |
| দিন-সংখ্যা অ্যালগরিদম সঠিক | JS-রেপ্লিকা `epochDay` | 1970-01-01 = **0**; 15−8 ডিসে = **7**; 15−7 = **8**; 3-09 − 3-08 = **1**; 11-02 − 11-01 = **1** |
| ডেট বাকেট নিয়ম | ৮টি JVM টেস্ট (CI-তে চলে) | midnight boundary, same-day, future/skew→TODAY, exact 7 vs 8, DST 23h/25h, empty, order |
| টেস্ট কাউন্ট | `grep -rc '@Test'` যোগ | **223 → 231** (নতুন ৮টি) |
| drawer-এ inline bucket গণনা নেই | `remember(filtered) { RelativeDayBuckets.group(...) }` পড়া | ✅ recomposition-এ নয় |
| header keys ইউনিক | `grep` | `header_today`, `header_yesterday`, `header_7d`, `header_older` ✅ |
| item keys = session id | কোড | `items(group.items, key = { it.id })` ✅ |
| সব testTag অটুট | প্রতিটি আলাদা `grep -c` | app_drawer / drawer_new_chat / drawer_chat_search / drawer_all_chats / drawer_projects / drawer_browser / drawer_settings / drawer_chats_empty / drawer_chats_label সব **১** (all_chats = 2, key+tag) |
| selected = শুধু রঙে নয় | কোড | 3dp accent bar **+** `FontWeight.Bold` ✅ |
| row উচ্চতা ≥48dp | কোড | `heightIn(min = 48.dp)` ✅ |
| title এক লাইন ellipsis | কোড | `maxLines = 1` + `TextOverflow.Ellipsis` ✅ |
| কোনো নতুন `Color(0x…)` নেই | `grep -c` দুই ফাইল | **0 / 0** ✅ |
| subtitle বদল | `grep` | `"mini Android Studio"` = 0, `"Code with AI"` = 1 ✅ |
| call site/signature অপরিবর্তিত | `AtonNavHost.kt:201` পড়া | ✅ (preview নেই) |
| diagnostics | `diagnostics` | ৪ ফাইলেই `OK`, no syntax problems |

## §S5-E5a+5b — FileSystemProvider alias, ProtectedPaths guard, TrashPolicy (commit `c157a97c` → fix `eeed0ec1`)

Push: `c157a97c` (11 ফাইল, 397,292 B) · CI #131 ❌ (nested-comment bug, ERRORS #37) → fix `eeed0ec1`
(১ ফাইল) · **CI #132 `49705967572` ✅ 15/15**, artifact `aton-code-debug-apk` **24,488,584 B** · টেস্ট: **231 → 248**।

| যাচাই | পদ্ধতি | ফল |
|---|---|---|
| `FileSystemProvider` typealias | `grep -rln FileSystemProvider` | `FileSystemProvider.kt` (ঘোষণা) + টেস্ট = **rename নয়** |
| `ProtectedPaths` pure (no android) | `sed` পড়া | only `java.io.File` — JDK-তে চলে ✅ |
| app data/files/cache block | JVM টেস্ট | `APP_PRIVATE_DATA` hit ✅ |
| `databases/` block | JVM টেস্ট | `APP_DATABASE` hit ✅ |
| `shared_prefs/` key-vault block | JVM টেস্ট | `KEY_STORAGE` hit ✅ |
| `.aton_trash` block | JVM টেস্ট | `TRASH` hit ✅ |
| `../` traversal → protected dir | JVM টেস্ট | canonicalize করে `APP_DATABASE` ✅ |
| symlink → app data | JVM টেস্ট | block ✅ (symlink অসমর্থ হলে skip) |
| `Android/data` + `Android/obb` | JVM টেস্ট | `ANDROID_PRIVATE_STORAGE` + message-এ "Android/data" ✅ |
| `Android/database` | JVM টেস্ট | **allow** (false-positive নেই) ✅ |
| `content://` URI | JVM টেস্ট | `INVALID_URI` ✅ |
| project inside protected root | JVM টেস্ট | **allow** (project-ই জেতে) ✅ |
| guard প্রতিটি টুলে | `AgentToolExecutor.kt:392-421` পড়া | target paths + `run_command` cwd; approval-এর পরে, execute-এর আগে ✅ |
| guard wiring | `grep` | `AgentExecutionContext.protectedPaths`, `AgentRunManager:60/316`, `AtonRepository:219`, `ProjectFileManager.protectedPaths()` ✅ |
| TTL 30s অপসারিত | `grep 30_000 ProjectFileOpsEngine.kt` | **0** ✅ |
| Trash TTL 7d + 50MB cap | JVM টেস্ট | age expire + oldest-first + `keptBytes ≤ cap` ✅ |
| cap-এর বড় entry silent delete নয় | JVM টেস্ট | `overSizeCapNeedingConfirmation`-এ গেল, `deletable` খালি ✅ |
| timestamp=0 entry | JVM টেস্ট | expire হয় না ✅ |
| snackbar শেষে trash মোছে না | `ProjectsViewModel.scheduleUndoAction/dismissUndoAction` পড়া | শুধু UI state clearing + opportunistic `purgeExpiredTrash` ✅ |
| diagnostics | `diagnostics` | 11/11 `OK`, no syntax problems ✅ |
| локal বিল্ড/টেস্ট | — | **চালানো যায়নি** (JDK/Gradle নেই); CI #132 `49705967572` **success** (15/15 steps, artifact 24,488,584 B) — এটাই একমাত্র প্রমাণ |
| KDoc-এ `**` bug | CI #131 → fix `eeed0ec1` | `/*`=`*/`=5 balance ✅; ERRORS #37 |

## §S5-E5c — move_file, copy_file, file_stat (commit `faad9169`)

Push: `faad9169` (12 ফাইল, 289,615 B) · CI #133 `49737525287` queued at push time · টেস্ট: **248 → 261** (+13 `Step5FileTransferToolsTest`)।

| যাচাই | পদ্ধতি | ফল |
|---|---|---|
| নতুন টুল ৩টি registry-তে | `AgentToolRegistry` built-in | `move_file`, `copy_file`, `file_stat`; total **25**, PLAN **16**, BUILD **25** ✅ |
| kind সঠিক | code + test | move=RENAME (mutating), copy=CREATE (mutating), stat=READ ✅ |
| project-internal move/copy | `ProjectFileOpsEngine.transferEntry` | destination clash fail (silent overwrite নেই); folder-into-self fail; missing parent fail; `overwrite=true` inside project reject ✅ |
| external device ops | `ExternalFileOps` + tests | copy/move/stat; folder into existing folder keeps name; overwrite backup/rollback staging ✅ |
| absolute path inside project | `ProjectFileTransfer.resolveForProject` | DevicePath → ProjectRelative; tools + permission manager normalize; root path reject ✅ |
| permission gate | `AgentPermissionManager` 3A + tests | external source/dest → REQUIRE_APPROVAL (EXTERNAL_FILES); traversal → DENY; ALLOW_READ_ONLY mutating → DENY; `external_directory` DENY/ALWAYS_ALLOW rules honored ✅ |
| SAF cross-boundary | `ProjectFileTransfer.toFile` | non-local project → clear unsupported message (no silent fail) ✅ |
| UI/chat labels | `AtonChatComponents`, `ChatToolGrouping`, `AgentRunManager` | move=“Moved”, copy=“Copied”, stat=“Inspected”; `file_stat` merges with meta; mutating set includes move/copy ✅ |
| system prompt | `AgentPromptBuilder` rule 4b + Plan wording | three tools + approval/no-overwrite/SAF guidance present ✅ |
| tool-count tests | `Phase5AgentEngineTest` | expectedNames includes 3 new tools; assertEquals 25/16/25 ✅ |
| `**` comment scan | `grep -n '\*\*'` changed files | no new comment `**` (only string literals in `AgentPermissionManager`/test) ✅ |
| diagnostics | `diagnostics` 13 files (main + tests) | 13/13 OK, no syntax problems ✅ |
| local build/test | — | **চালানো যায়নি** (JDK/Gradle নেই); CI #133 `49737525287` ❌ (test import `ToolOperationKind`) → fix `69d72282` CI #134 `49739394186` ✅ 15/15, artifact `aton-code-debug-apk` 24,514,126 B — এটাই একমাত্র প্রমাণ |

## §S5-E5d — honest Android storage limits (commit `ea762968`)

Push: `ea762968` (6 ফাইল, 122,164 B) · CI #135 `49741028208` in progress at push time · টেস্ট: **261 → 264** (+3 `Step5FileToolSafetyTest`)।

| যাচাই | পদ্ধতি | ফল |
|---|---|---|
| Android/data ও Android/obb block message | `ProtectedPaths.androidPrivateStorageMessage` + test | কী blocked, কেন (`Android 11+`, `All-files`), "Do not retry with another path", `folder picker`, `SAF` সব আছে ✅ |
| protected path generic message | `ProtectedPaths.buildMessage` | "Do not retry with another path inside this protected area" যোগ ✅ |
| permission manager rule-proof DENY | `AgentPermissionManager` hasUnsafePath + test | `copy_file`/`move_file`/`file_stat`/`read_file`/`list_dir_external`/`import_project` সবাই DENY (EXTERNAL_FILES) এমনকি `external_directory` ALWAYS_ALLOW rule থাকলেও; message-এ `import_project` নেই ✅ |
| case-trick / `primary:` | test | `/storage/emulated/0/android/DATA/...` ও `primary:Android/obb/...` honest DENY ✅ |
| `primary:` classification | `ProjectFileTransfer.classify` | `primary:` DevicePath হিসেবে resolve হয় ✅ |
| system prompt | `AgentPromptBuilder` rule 4c | AI retry না করতে + SAF suggest করতে বলা আছে ✅ |
| Storage UI | `StorageScreen` | "Android storage limits" কার্ড + "Choose folder with SAF" বাটন (`storage_honest_limits_card`, `storage_honest_limits_saf_button`); নতুন Color নেই, token-only ✅ |
| `**` comment scan | `grep -n '\*\*'` changed files | ProtectedPaths-এর পুরোনো `**pure**` KDoc পরিষ্কার করা হয়েছে; নতুন comment `**` নেই ✅ |
| diagnostics | `diagnostics` 6 files | 6/6 OK, no syntax problems ✅ |
| local build/test | — | **চালানো যায়নি** (JDK/Gradle নেই); CI #135 `49741028208` ✅ 15/15, artifact `aton-code-debug-apk` 24,516,858 B — এটাই একমাত্র প্রমাণ |

## §S5-E5e — crash-safe writes (commit `5c14ffda`)

Push: `5c14ffda` (5 ফাইল, 176,845 B) · CI #136 `49745036437` in progress at push time · টেস্ট: **264 → 272** (+8 `Step5SafeWriteTest`)।

| যাচাই | পদ্ধতি | ফল |
|---|---|---|
| temp file target-এর same folder-এ | `SafeWriteSupport.writeAtomically` + test (`tempParent.canonicalFile == nested.canonicalFile`) | ✅ |
| atomic rename + fallback | `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)`; `AtomicMoveNotSupportedException`/`UnsupportedOperationException` → non-atomic move | ✅ |
| disk full mid-write | test inject করে `ENOSPC` throw → message "Disk full … original file is untouched", target content অটুট, temp নেই | ✅ |
| exception mid-write | partial temp লিখে `RuntimeException` → original অটুট, temp নেই | ✅ |
| rename-এর আগে exception | `beforeCommit` hook throw → original অটুট, temp নেই | ✅ |
| concurrent edit (stale version) | `store.writeFile(..., expectedLastModifiedMs = old)` → fail "changed on disk", newer content থাকে; fresh version দিলে success | ✅ |
| concurrent edit during write | `beforeCommit` hook target বদলায় → commit abort, concurrent content থাকে, temp নেই | ✅ |
| প্রতি overwrite-এ ১টি backup | test: নতুন ফাইলে backup নেই; second write-এ `write_backup_<uuid>/notes.txt` = "v1" | ✅ |
| backup TTL sweep | test: entry mtime ৮ দিন পুরোনো → পরের write-এ deleted, নতুন entry "v2" | ✅ |
| backup ব্যর্থ হলে write বাতিল | test: trash path file → fail "safety backup", original অটুট, temp নেই | ✅ |
| wiring | `grep`: `expectedLastModifiedMs` — interface + ২ override + ৩ tool call; `writeBackupRootDir` — AtonRepository ২ store-এ; `ProjectStorageOperations`-এর অন্য implementation নেই | ✅ |
| SAF limitation | `SafProjectStorageBackend.writeFile` — documented comment + version check + text backup + restore-best-effort + honest message | ✅ (JVM unit test নেই; document-level SAF) |
| `**` comment scan | `grep -n '\*\*'` ৫ changed/new ফাইল | শুধু `/**` opening; comment-এ নতুন `**` নেই ✅ |
| diagnostics | `diagnostics` ৫ ফাইল | ৫/৫ OK, no syntax problems ✅ |
| local build/test | — | **চালানো যায়নি** (JDK/Gradle নেই); CI #136 `49745036437` ফলাফল পরে দেখা হবে — এটাই একমাত্র প্রমাণ |

## STEP 5 FINAL REPORT — Storage access and file tools (5a → 5e)

| Part | Commit | CI | মূল কাজ |
|---|---|---|---|
| 5a | `c157a97c` → fix `eeed0ec1` | #131 ❌ (`**` KDoc) → **#132 ✅** `49705967572` | `FileSystemProvider` typealias; `ProtectedPaths` guard (app data/db/keys/trash, `Android/data\|obb`, traversal, symlink, content URI); executor guard সব টুল + `run_command` cwd-তে |
| 5b | `eeed0ec1` | **#132 ✅** | `TrashPolicy` — TTL ৩০s → ৭ দিন + ৫০ MB cap, oldest-first, cap-এর বড় entry = confirmation; snackbar-শেষে trash মোছা বন্ধ |
| 5c | `faad9169` → fix `69d72282` | #133 ❌ (test import) → **#134 ✅** `49739394186` | `move_file`/`copy_file`/`file_stat` (built-in ২৫, PLAN ১৬), external approval, no silent overwrite, SAF cross-boundary honest message |
| 5d | `ea762968` | **#135 ✅** `49741028208` | honest `Android/data`/`obb` message (what + why + no retry + SAF), rule-proof DENY, `primary:` handling, system prompt rule 4c, `StorageScreen` honest-limits কার্ড + SAF picker বাটন |
| 5e | `5c14ffda` | **#136 `49745036437`** (in progress at push time) | `SafeWriteSupport`: same-folder temp → atomic rename + rollback; disk-full/mid-write/exception-এ original intact; `expectedLastModifiedMs` concurrent-edit check; প্রতি overwrite-এ TTL-managed backup; SAF limitation documented + handled |
| 5f | — | — | **Step 9-এ deferred** (user-approved: per-message checkpoint/undo) |

**টেস্ট:** ২৩১ (Step 4 শেষে) → ২৪৮ (5a+5b) → ২৬১ (5c) → ২৬৪ (5d) → **২৭২** (5e) — মোট +৪১ JVM টেস্ট; `ThemeGuardTest`/`ThemeSystemTest`/`SettingsRegistryTest` অটুট।
**সবুজ CI-র শেষ প্রমাণ:** #135 (15/15, artifact `aton-code-debug-apk` 24,516,858 B); **#136 pending — পরের turn-এ প্রথমে verify।**
**Forbidden areas:** `targetSdk` 28, settings `Keys`, Room DB version (12)/`aton_code.db`, DataStore `aton_preferences`, signing/keystore, artifact name, theme colours/logo — সব অপরিবর্তিত; নতুন `Color(0x…)` নেই; protected/new DB নেই (5e backup বিদ্যমান `.aton_trash`-এ)।
**অমীমাংসিত/সীমাবদ্ধতা:** (১) SAF-এ atomic rename নেই — backup+restore best-effort (documented, honest error); (২) version check `lastModified`-ভিত্তিক (same-ms + same-size পরিবর্তন ধরতে নাও পারে); (৩) 5f per-message undo → Step 9; (৪) device-only visual checks (notification icon 24dp, Bengali mono glyph, API 28 UI) এখনো unverified।

## VIS-1 (2026-12-22) — Build identity + What's new screen

| Check | Result | Evidence |
|---|---|---|
| `build.gradle.kts` buildConfigField | PASS | `BUILD_NUMBER`/`COMMIT_SHA` from `GITHUB_RUN_NUMBER`/`GITHUB_SHA` (`take(7)`), fallback `"dev"`; `targetSdk` 28, versionCode/Name unchanged; workflow untouched |
| About shows build | PASS | `SettingsExtrasComponents.kt` `AboutSectionCard(onOpenWhatsNew)` → `Build #N (sha)` with testTag `about_build_number`; `about_section` tag on card |
| What's new screen | PASS | new `WhatsNewScreen.kt` (`whats_new_screen`, `whats_new_back`, `whats_new_build_<n>`), LazyColumn cards with `#build`, date, tag chip, Bengali text |
| Bundled data | PASS | new `WhatsNew.kt`: `WhatsNewEntry`, `WhatsNewTag` (`দেখার মতো`, `ভেতরের কাজ`), `WhatsNewParser.parse` (skip blank/`#`/malformed, split limit 4, numeric build desc, non-numeric last), 7 entries (174 দেখার মতো, 169/167/164 ভেতরের কাজ, 153/143/139 দেখার মতো) |
| Navigation | PASS | `Routes.kt` `WhatsNewRoute`; `AtonNavHost.kt` import `WhatsNewScreen`, `isTabSelected` Settings branch, `onOpenWhatsNew`, `composable<WhatsNewRoute>` |
| Tests | PASS (static) | new `WhatsNewParserTest.kt` (10 tests: parse, English tag alias, malformed skip, pipe-in-text, sort, non-numeric, bundled data, labels, blank) — not executed locally (no JDK) |
| Diagnostics | PASS | 8 files OK |
| Bypass grep | PASS | `grep -rln 'bypass\|Bypass' app/src/test/` = 0 |
| Push safety (RULE P) | PASS | `59c4af04` 8 files + `8468cc9d` fix; all 9 blob shas equal to local git blob sha; first 3 lines of remote `WhatsNew.kt` = real source |
| CI | PASS | **#174 `59c4af04` success** (job `Test & Build Debug APK` success; artifact `aton-code-debug-apk` 24,569,343 B), **#175 `8468cc9d` success**; #176 `079fc280` memory push |

## VIS-1 wording rename (2026-12-22) — "New Futures" → "New Features"

| Check | Result | Evidence |
|---|---|---|
| Visible label | PASS | `SettingsExtrasComponents.kt` About row `title = "New Features"`; `WhatsNewScreen.kt` TopAppBar title `"New Features"`; grep "New Futures" in `app/src` = only the entry-180 explanatory text |
| Bundled entry | PASS | `WhatsNew.kt` entries: `2026-12-22|180|দেখার মতো` added newest-first; 178/174 reworded to the final name |
| Internal names kept | PASS | `WhatsNew*` classes, `WhatsNewRoute`, testTags `whats_new_*`, `about_whats_new_row`, `about_build_number` unchanged |
| Diagnostics | PASS | 3 files OK |
| Push safety (RULE P) | PASS | commit `08861dab`; blob shas equal to GitHub (`WhatsNew.kt` `fc2dee8…`, `WhatsNewScreen.kt` `8318975…`, `SettingsExtrasComponents.kt` `c444830…`); remote first lines are real Kotlin source |
| CI | PASS | **#180 `08861dab` success**; #178 `141f6d2f` success; #179 `ed6c7847` (memory) success |

## 6d-3 Re-run button (2026-12-22) — DONE, CI #184 `67a5e61a` success

| Check | Result | Evidence |
|---|---|---|
| Re-run UI | PASS | `AtonChatComponents.kt` `CommandExecutionCard(execution, onCopied, onRerunCommand: (() -> Unit)? = null)` — bottom Row `TextButton` with `Icons.Rounded.Refresh` 14.dp + `Text("Re-run", labelSmall)`, testTag `rerun_command_${execution.id}`, shown only when `onRerunCommand != null && isRerunnableShellCommand(execution)`; `GroupedToolExecutionsBlock(..., onRerunCommand: ((executionId: String) -> Unit)? = null)` maps `rerun(commandExecution.id)`; `ChatMessageItem` param `onRerunCommand` forwarded at both GroupedToolExecutionsBlock call sites; `SessionDetailScreen.kt` passes `{ execId -> viewModel.rerunShellCommand(execId) }` for messages + orphaned tools |
| Rerun gate | PASS | `ChatToolGrouping.isRerunnableShellCommand(execution)`: `toolName.lowercase() == "run_command"`, status not RUNNING_COMMAND/WAITING_APPROVAL/THINKING, args JSON yields non-blank string `command` (`shellCommandTextForRerun` uses `(json["command"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()`) |
| ViewModel | PASS | `SessionDetailViewModel.rerunShellCommand(executionId)` looks up `uiState.value.toolExecutions`, rejects unknown/non-rerunnable with `postFeedback("This command cannot be re-run.")`, calls `repository.agentRunManager.rerunShellCommand(sessionId, execution, uiState.value.permissionMode)`; STARTED → "Re-running command…", BUSY → "Agent is busy — wait for it to finish.", SHELL_TOOL_OFF → "Workspace shell tool is off — turn it on in Settings > Agent > Commands to re-run.", NOT_RERUNNABLE → "This command cannot be re-run." |
| Manager | PASS | `AgentRunManager.rerunShellCommand(sessionId, stored, permissionMode = PermissionMode.ASK_EVERY_TIME): ShellRerunOutcome` — gates: shell switch off → SHELL_TOOL_OFF; tool not `run_command` or `stored.sessionId != sessionId` → NOT_RERUNNABLE; malformed/blank args or non-string/blank command → NOT_RERUNNABLE; active agent job or existing rerun job → BUSY. Rebuilds **sanitized** args JSON (`command`, optional non-blank `workingDirectory`, `timeoutSeconds` int coerced 5..300). `scope.launch(start = CoroutineStart.LAZY)` stored in `activeRerunJobs[sessionId]` before `job.start()`, `invokeOnCompletion` cleanup; `stopAgent` cancels+removes; `startAgentPrompt` early-returns while a rerun job is active. `launchShellRerun` → dedicated `AgentToolExecutor(AgentToolRegistry(includeWorkspaceShellTools = true), store, permissionManager)` → `AgentCommandPolicy.evaluate` + approval gate (`pendingApprovals`, WAITING_APPROVAL state, cancel removes + rethrows) + `RunCommandTool`; `finally` clears streaming id/approvals/activeSessionProjectIds and resets state |
| Enum / model | PASS | `AgentModels.kt` `enum class ShellRerunOutcome { STARTED, BUSY, SHELL_TOOL_OFF, NOT_RERUNNABLE }` after `AgentRunStatus`; imported in `SessionDetailViewModel.kt` |
| Tests | PASS (static) | new `app/src/test/java/com/example/ShellCommandRerunTest.kt` (6 tests: trim valid args; blank/malformed/`[]`/empty/`{"command":42}`/missing → null; COMPLETED/FAILED/DENIED/CANCELLED + `" Run_Command "` rerunnable; `terminal_run_command`/`run_terminal_command`/`run_shell_command` not; RUNNING_COMMAND/WAITING_APPROVAL/THINKING not; blank args/malformed/blank toolName not). Not executed locally (no JDK) — CI #184 passed unit tests |
| What's new (RULE V) | PASS | `WhatsNew.kt` newest entry `2026-12-22|182|দেখার মতো|চ্যাটে শেষ হওয়া শেল কমান্ড কার্ডে "Re-run" বাটন …` before the 180 entry; build number 182 shown in About via VIS-1 |
| Diagnostics / bypass | PASS | diagnostics OK on all 9 files; `grep -rln 'bypass\|Bypass' app/src/test/` = 0 |
| Push safety (RULE P) | PASS | **three commits:** `f687c37f` (WRONG — all 9 paths received `AgentModels.kt` bytes, JS-sandbox loop bug), `df548748` (WRONG — same bug via `while`), **`67a5e61a` (CORRECT — 9 files, 281,835 B, tree `8fc31eb42bacd16454c1b5f9174de07eadbfd2c5`)**. Verifications on `67a5e61a`: all 9 local git blob shas == GitHub contents API shas — `AgentModels.kt` `54864a25…` 9132 B (not 30491), `AgentRunManager.kt` `fb09d488…` 38380 B, `ChatToolGrouping.kt` `f91e69a3…` 7356 B, `SessionDetailViewModel.kt` `45c03e61…` 55189 B, `SessionDetailScreen.kt` `3df1e700…` 51075 B, `ChatMessageItem.kt` `7634463a…` 41729 B, `AtonChatComponents.kt` `ce50d63a…` 69292 B, `WhatsNew.kt` `453324cf…` 5553 B, `ShellCommandRerunTest.kt` `ed6a9666…` 4129 B — 9 distinct blobs; remote first lines = real Kotlin source (`package com.atoncode.app…`) |
| CI | PASS | **#184 `67a5e61a` success** (run 51086819328, attempt 1, job `Test & Build Debug APK` 16/16 steps success, artifact `aton-code-debug-apk` 24,581,201 B; no Robolectric rerun needed). #182 `f687c37f` success, #183 `df548748` success (wrong bytes on all 9 paths but Kotlin still compiled because every path had valid `AgentModels.kt`; repaired by `67a5e61a`). #181 `6ccf7553` success on attempt 2 after the known Robolectric artifact-fetch flake rerun |

## RULE R — repo visibility (2026-12-22)

| Check | Result | Evidence |
|---|---|---|
| User instruction | PASS | "repo public takby taholy GitHub action basi use korty parbo free plan a" → permanent memory rule (00-READ-FIRST #8, DECISIONS RULE R, RESUME_PROTOCOL resolution log, MIX_LIST note, PROGRESS) |
| Private-request confirmation rule (added 2026-12-22) | PASS | user: "amiu jodi repo private korar kota boli taholy amer kasa aber confirmation chiby confirm na holy public oi takby" → saved in 00-READ-FIRST #8, DECISIONS RULE R (first bullet), RESUME_PROTOCOL resolution log, PROGRESS, 00-INDEX: if the user asks to make the repo private, first ask for explicit confirmation; without a clear yes, do nothing — repo stays PUBLIC |
| Action | PASS | `PATCH /repos/tufazzal513/Aton-code-2 {private:false}` → GET repo returns `"private": false, "visibility": "public"` |
| Safety | PASS | `grep -rlnE` for key patterns in the local repo: only dummy tokens inside unit tests (`Phase8GitHubAuthTest`, `Phase5AgentEngineTest`, `Step6cCommandApprovalContractTest`) — no real secrets |

## Folder layout cleanup (2026-12-22, user) — root now only `AtonCode/` + `memories/`

| Check | Result | Evidence |
|---|---|---|
| Moved into `memories/` | PASS | `mv` on same disk: `AtonCode logo/` → `memories/AtonCode logo/` (34 files), `reference/` → `memories/reference/` (18 files; AntiGem at `memories/reference/antigem/`), `d.txt` → `memories/d.txt` (4546 B), `.aton/` → `memories/.aton/` (bangla-response SKILL.md) |
| Root listing | PASS | `ls -A /storage/emulated/0/ClosedCodeProject/` → only `AtonCode` and `memories` (2 entries) |
| Code untouched | PASS | `AtonCode/` file count 326 before = 326 after; no code file references `ClosedCodeProject` (`grep -rln ClosedCodeProject AtonCode` = 0) |
| Path references updated | PASS | `memories/00-INDEX.md` (tree + attachments branch), `memories/05-workflow-and-gotchas.md` (root note), `memories/Skills/SKILLS-README.md` (`.aton` path), `memories/atoncode/00-READ-FIRST.md` (#9 Folder layout), `memories/atoncode/DECISIONS.md` (reference path + new "Folder layout" section), `memories/atoncode/LOGO_INVENTORY.md` (source path), `memories/atoncode/MIX_LIST.md` (reference note), `memories/atoncode/PROGRESS.md` (rule line + reference path). Left as-is on purpose: `memories/push-work/scratch/*.sh` + `mkpush.sh` (old one-off scripts, historical), `memories/atoncode/*_ARCHIVE_*.md`, `memories/atoncode/DECISIONS.md` 2026-12-10 row (`memories folder = .../memories/`, still true) |
| Memory mirrors pushed | PASS | commit `bce3f61e` (memory push: `memories/atoncode/{00-READ-FIRST,MIX_LIST,LOGO_INVENTORY,DECISIONS,PROGRESS,VERIFY}.md` + `memories/{00-INDEX,05-workflow-and-gotchas}.md`) — blob shas verified equal to local git blob sha for all 8 |

