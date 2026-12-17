# GAP REPORT — AtonCode বনাম AntiGem reference (Step 1, no code)

> তারিখ: 2026-12-10 (rev2: AntiGem structure verified) · audited tree: `ClosedCodeProject/AtonCode` (220 `.kt`, 93,224 LOC)
> সূত্র: সরাসরি AtonCode সোর্স পড়া + **AntiGem structure** (`antigem/antigem`, branch `standalone`,
> tree API দিয়ে path-তালিকা) + `memories/02-antigem-analysis.md` + master prompt §4।
> **AntiGem-এর সোর্স কোড (file contents) পড়া হয়নি** — শুধু directory/path structure ও
> documented behaviour। GPLv3 ⇒ কোনো কোড/স্ট্রিং/অ্যাসেট কপি করা হয়নি।
> AntiGem baseline: **৭০৫ main `.kt`** — `ui/` ৩৬২ (components ১০০, settings ৫৫, browser ২২,
> netcap ১৭, ide ১৪, chat ১৩, agents ১১, drawer ৩, checkpoint ২, run ১), `data/` ৩০০,
> `theme/` ১১ (Color, Theme, ThemeManager, ThemeTerminal, ThemeMcp, ThemeArt, ThemeExtras, AppFontScale, ChatWallpaper, AppTheme, Type)।

Legend: **Exists** = কাজ করে · **Partial** = আছে কিন্তু অসম্পূর্ণ · **Missing** = নেই
Effort: **S** ≤১ দিন · **M** ২–৪ দিন · **L** ≥১ সপ্তাহ

---

## ১. সংখ্যায় AtonCode (baseline)

| মেট্রিক | মান |
|---|---|
| Kotlin ফাইল | 220 (`main`) + 39 টেস্ট ফাইল |
| কোড LOC | 93,224 (`main`) · 12,173 (unit test) |
| `applicationId` | `aton.codes` (10 ✅) · `namespace com.example` · `minSdk 26` · `targetSdk 28` ✅ |
| Navigation route | ১৬টি `@Serializable` route (Routes.kt-এ ১৩ declared, কয়েকটি inline) |
| Preferences key | ~৫৫টি (`UserPreferencesRepository.DataStore`) |
| Hard-coded রঙ | **২৪৯** `Color(0x…)` — এর মধ্যে theme-এ ১২৮, বাইরে **১২১** |
| Named `Color.White/Black` ইত্যাদি theme-এর বাইরে | **০** ✅ |
| WebView | **০ import** — in-app preview নেই |
| Checkpoint feature | **০** (শুধু editor-level undo + local history) |
| Agent memory feature | **০** |
| টেস্ট | ৩৮ unit-test ফাইল আছে; **চালানো যায়নি** (sandbox-এ JDK/Gradle নেই) |

---

## ২. Theme & colour — **Partial** · Effort **M** · Risk **মাঝারি**

**যা আছে:**
- `core/ui/theme/` ৪ ফাইল: `Color.kt` (34 hex, ডার্ক+লাইট+semantic), `Theme.kt`
  (Material3 `darkColorScheme`/`lightColorScheme` + `AtonSemanticColors` CompositionLocal +
  status-bar icon sync), `Type.kt` (Inter + JetBrainsMono, ১১টি text style), `IdeColors.kt`
  (IDE palette: `IdePalette` data class ২৫ token; **৪টি built-in scheme** — Dark, Light,
  Darcula, Intelli Light) + `IdeDimensions`, `IdeTypography`।
- `ThemeMode` (DARK/LIGHT/SYSTEM) preference আছে (`theme_mode`)।
- Editor-এর জন্য আলাদা `EditorColorScheme` (AUTO/ATON_DARK/DARCULA/INTELLI_LIGHT) প্রেফ আছে।
- ✅ `AtonCodeTheme` সত্যিই apply করা: `com/example/MainActivity.kt:31` →
  `AtonCodeTheme(themeMode = prefs.themeMode) { AtonNavHost(...) }`।
- ✅ `Theme.kt:201-204` দুটো palette **একসাথে** provides করে — `LocalAtonColors` +
  `LocalIdeColors provides IdeColors.forDarkMode(isDark)` (তাই দুটো আলাদা বসানো মডেল)।
- লাইভ switch শুধু হলুদ/লাল হলে ইতিমধ্যেই re-theme হয়; problem শুধু hard-coded অংশে।
- Usage: `MaterialTheme.colorScheme` ১১৫৬ · `LocalAtonColors.current` ১২৪ ·
  `IdeColors.current()` ৬৫ · `LocalIdeColors.current` ৫।

**যা নেই (AntiGem-এর তুলনায়):**
| Gap | বিস্তারিত |
|---|---|
| Seed→derive | AntiGem ১১টি seed থেকে পুরো palette derive করে; AtonCode-এ প্রতিটি রঙ হাতে লেখা |
| Token groups সম্পূর্ণ নয় | chat bubble / thinking block / terminal 16 ANSI — token হিসেবে নেই |
| Custom theme | ইউজার নিজের theme বানাতে/duplicate করতে পারে না |
| Theme gallery | নেই |
| Contrast check | নেই (৪.৫:১ যাচাই) |
| Terminal রঙ theme-ভিত্তিক নয় | `TerminalAnsiParser.kt`-এ ১৬ ANSI **hard-coded** |
| Syntax রঙ theme-ভিত্তিক নয় | `SyntaxHighlighter.kt`-এ **৫৩ hard-coded** hex |
| বাইরে hard-coded রঙ | `FileTypeIcon` ১৬, `AtonCards` ১৬, `ProjectTreeComponents` ১৩, `EditorOverlays` ৩, ইত্যাদি |
| দুটি সমান্তরাল system | Material `AtonSemanticColors` + IDE `IdeColors` — **একই CompositionLocal tree-তে দুটো** provides হয় (Theme.kt:201-204); একটাই token model দরকার |
| `ThemeManager` নেই | built-in list / custom theme / active-theme persistence নেই |
| AppFontScale / chat wallpaper | AntiGem-এ `AppFontScale.kt` + `ChatWallpaper.kt`; AtonCode-এ নেই |

**ঝুঁকি:** দুটো system একত্র করা মানে ১২১টি hard-coded রঙের জায়গা বদলানো ⇒ অনেক ফাইল
touch হবে (Step 2-এ ধাপে ধাপে, grep-list দিয়ে)। Terminal/syntax রঙ live update না হলে
theme switch-এ অমিল দেখাবে। পুরনো `EditorColorScheme` প্রেফ (AUTO/DARCULA/…) আর নতুন
theme-gallery — এই দুটোর সম্পর্ক Step 2-এ স্পষ্ট করতে হবে (নাহলে editor অন্য দিকে যাবে)।

---

## ৩. App shell / navigation / main screens — **Partial** · Effort **L** · Risk **উচ্চ**

**যা আছে:** `AtonNavHost.kt` (601 লাইন) — Material3 `Scaffold` + **bottom NavigationBar**
(ফোনে) / **NavigationRail** (≥600dp)
৩টি top-level tab: **Sessions · Projects · Settings** (`TopLevelTabs`)। ৫টি screen বড় করে আছে:
`SessionsScreen` (1188), `ProjectsScreen` (878), `SessionDetailScreen` (1068),
`IdeWorkspaceScreen` (1957 — আসল IDE), `SettingsScreen` (1723)।

**যা নেই:**
| Gap | বিস্তারিত |
|---|---|
| **Drawer নেই** | AntiGem-এ আলাদা `ui/drawer/` (৩ ফাইল) — new chat, session list, projects, quick links। AtonCode-এ bottom-bar |
| Chat মূল স্ক্রিন নয় | AtonCode-এর start destination `SessionsRoute` (তালিকা); AntiGem-এ `ui/chat/` ১৩ ফাইল, chat = main |
| Quick links নেই | Terminal / Browser / Run-এ drawer/shortcut নেই |
| **Browser/Preview screen নেই** | AntiGem-এ `ui/browser/` **২২ ফাইল** (WebView + CDP + console); AtonCode-এ `ProjectMediaPanes` শুধু image/binary viewer; HTML **external browser**-এ খোলে |
| **Run screen নেই** | AntiGem-এ `ui/run/` + `data/run/` (RunManager, RunTemplates); AtonCode-এ `Run` শুধু IDE bottom panel-এর একটা tab |
| Terminal route নেই | `feature/terminal/TerminalScreen.kt` (559 লাইন) **কোথাও route করা নেই** → dead code |
| Design token (spacing/radius/type) | `AtonSpacing` আছে কিন্তু সব জায়গায় ব্যবহৃত নয় |
| Screen ফাইল-ভাগ | AntiGem `ui/` ৩৬২ ফাইল (components ১০০); AtonCode-এ সব বড় monolith ফাইলে (`ProjectsViewModel` ৩৯০১ লাইন!) |

**ঝুঁকি:** bottom-bar → drawer বদলালে `nav_sessions_running_badge`, `testTag`, back-stack
আচরণ ভাঙতে পারে; UI test (39 ফাইল) আছে যেগুলো `composable` route ধরে চলে — route নাম
বদলালে টেস্ট ভাঙবে। তাই Step 3-এ route signature হুবহু রাখতে হবে।

> **সংশোধনী (2026-12-11, user decision #5):** আগের একটি audit-note-এ দাবি ছিল
> "Session search ফিল্টার নেই" — **এটি ভুল ছিল**। যাচাই করে দেখা গেছে
> `SessionsScreen.kt`-এ **আগেই আছে**: search bar (`showSearchBar`,
> `sessions_search_input`, `sessions_search_toggle_button`), filter chips
> (`SessionFilter.All/Running/Project`), Today/Earlier grouping, এবং
> `New Session` FAB (`new_session_fab`)। Step 3-এ এগুলো নতুন করে বানাতে হবে না —
> শুধু drawer-এ inline-search হিসেবেও ব্যবহার হবে। বিস্তারিত: `DECISIONS.md` Step 3 table।

---

## ৪. Settings — **Partial (ভালো অগ্রগতি)** · Effort **M** · Risk **মাঝারি**

**যা আছে:** `SettingsScreen.kt` (1723 লাইন) — search bar (`settings_search_input`) +
৪টি collapsible group: **AI / Agent / Workspace / App**। Terminal/Workspace/App group
আলাদা screen-এ সরানো হয়েছে (`SettingsTerminalScreen`, `SettingsWorkspaceScreen`,
`SettingsAppScreen`)। `SettingsViewModel` 1217 লাইন।

**যা নেই:**
| Gap | বিস্তারিত |
|---|---|
| AI group এখনো inline | providers (~450 লাইন), auto-switch, reasoning, skills — home-এ |
| **Registry নেই** | search হাতে-লেখা `matches(...)` predicate; কোনো id/title/keywords registry নেই |
| Deep-link নেই | "open setting X" from anywhere কাজ করে না (শুধু `pendingScrollSection`) |
| AntiGem section গঠন | General / AI / Develop / Data / System — AtonCode-এ AI/Agent/Workspace/App |
| Sub-page সংখ্যা কম | AntiGem-এ ৫৯টি `ui/settings/` ফাইল; AtonCode-এ ১১টি |

**ঝুঁকি:** AI block সরানো = ৩টি launcher + ৬টি dialog state একসাথে সরানো (migration doc
ইতিমধ্যে "কঠিন" বলেছে)। Registry বানাতে ~৫৫ preference key-এর id map লাগবে — ভুল হলে
search miss করবে (test দিয়ে ধরতে হবে)।

---

## ৫. Editor / Terminal / Preview — **Partial** · Effort **L** · Risk **মাঝারি**

| উপাদান | অবস্থা | প্রমাণ |
|---|---|---|
| Editor | **Exists (শক্ত)** | `feature/editor/` ১২ ফাইল — tab manager, outline, formatter, diff, undo/redo history, recovery store, local history (২০ snapshot/ফাইল); **minimap নেই** (`grep minimap` = ০) |
| Line numbers / wrap / font / tab size | **Exists** | prefs `EDITOR_SHOW_LINE_NUMBERS`, `EDITOR_WORD_WRAP`, `EDITOR_FONT_SIZE_SP`, `EDITOR_TAB_SIZE` |
| Syntax highlight | **Partial** | `SyntaxHighlighter.kt` ৫৩ hard-coded রঙ, theme token নয় |
| Terminal engine | **Exists (শক্ত)** | `NativePtyTerminalBackend` (libtermux.so, persistent bash, marker-based output) + `ProotTerminalBackend` fallback + `SelectingTerminalBackend` |
| Terminal UI | **Partial** | IDE bottom panel-এ আছে; আলাদা `TerminalScreen` **dead code**; extra-keys আছে (`TerminalExtraKeys.kt`) কিন্তু UI-তে wired কিনা যাচাই বাকি |
| Terminal ANSI | **Partial** | ১৬ রঙ hard-coded; ২৫৬ রঙ? আছে কিনা দেখতে হবে |
| **WebView preview** | **Missing** | `android.webkit` import = ০ |
| HTML preview | **Partial** | শুধু external browser intent-এ খোলে (`onOpenHtmlPreview`) |
| Device-size toggle / console capture | **Missing** | — |

**ঝুঁকি:** WebView যোগ করা Step 5-এ নতুন dependency/কনফিগ (`cleartext` localhost) আনে;
`usesCleartextTraffic` বা `network_security_config` ছাড়া `http://localhost` ব্লক হবে।
Huge file freeze: editor virtualization আছে কিনা যাচাই করা বাকি।

---

## ৬. Run pipeline (build → install → launch → logcat) — **Missing** · Effort **L** · Risk **উচ্চ**

**যা আছে (ভিত্তি):**
- `IdeRunConfigManager` — `.aton/run.json` + `aton.json` `run` block + `package.json` scripts
  পড়ে; **auto-detect** করে HTML, npm, python, gradle (`./gradlew assembleDebug`),
  shell script, active-file অনুযায়ী। `SHELL_COMMAND` / `HTML_PREVIEW` দুই target।
- `ProjectsViewModel.runSelectedConfiguration()` — config চালায় `terminalEngine`-এ,
  run-log সংরক্ষণ (৬০০ লাইন), busy guard (`isRunActive`)।
- `IdeBottomToolTab`: RUN / TERMINAL / PROBLEMS / GIT / ATON।

**যা নেই:**
| Gap | বিস্তারিত |
|---|---|
| Project type detection | gradle/flutter/rn/web/python — আলাদা structured model নেই (শুধু config string) |
| **APK install** | `pm install` / `PackageInstaller` / `REQUEST_INSTALL_PACKAGES` flow = **০ hit** (পারমিশন manifest-এ আছে, কোড নেই) |
| **Launch by intent** | `am start` / `ACTION_VIEW` for own app = ০ |
| **logcat capture** | `ProcessBuilder("logcat")` = ০ (AntiGem-এ `data/adb/` ৬ ফাইল আছে) |
| Build-error parsing | `IdeProjectDiagnostics` শুধু **ফাইল-স্ক্যান ভিত্তিক** diagnostic; Gradle output parse নেই |
| Problems → click → jump to line | আংশিক (diagnostic click আছে, build error নেই) |
| Fix loop (agent ← errors) | নেই |
| Structured run config model | AntiGem-এ `data/run/{RunManager,RunTemplates}.kt`; AtonCode-এ শুধু `String command` |

**ঝুঁকি:** APK install এ signature mismatch (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`), version
downgrade, এবং **logcat** পড়তে adb pairing লাগবে — এগুলো Step 7-এর সবচেয়ে বড় অজানা।
৩২-বিট ডিভাইসে aapt2 (x86_64-only) সমস্যা Step 6/7-এ ফুটে উঠবে।

---

## ৭. Toolchain installer (Java/SDK/Gradle/Node/Flutter/Python) — **Missing** · Effort **L** · Risk **উচ্চ**

**যা আছে:** `LinuxEnvironmentSectionCard` — PRoot/Debian rootfs install / repair / remove /
self-check (apt, git, python, node, gcc পাওয়া যায়)। `core/linux/` ৪ ফাইল
(`LinuxEnvironmentManager`, `ProotCommandBuilder`, `LinuxEnvironmentRunner`, `RootfsExtractor`)।
`ProjectWorkspaceManager` template: EMPTY / PYTHON / NODEJS / STATIC_WEB / ANDROID_COMPOSE।

**যা নেই:** কোনো **component-wise toolchain UI** (Java 21, Android SDK, platform 36,
build-tools, Gradle, Node, Flutter, NDK, adb) — version/verify/progress/retry নেই।
Agent tool `run_command` / `run_python` / `install_package` — এগুলো
`WorkspaceAndShellTools`/`AgentTerminalTools`-এ আংশিক আছে কিনা যাচাই বাকি (Step 6-এর কাজ)।

**ঝুঁকি:** আকার (SDK ~২GB, Flutter ~১.৫GB) low-end ফোনে ডিস্ক সমস্যা; `sdkmanager`
licence prompt hang; PRoot ধীরতা; ব্যাকগ্রাউন্ডে kill। এগুলো master prompt §6-Step6-এ
আগেই তালিকাবদ্ধ।

---

## ৮. Checkpoints / agent memory / error handling — **Missing** · Effort **M** · Risk **কম-মাঝারি**

| Gap | প্রমাণ |
|---|---|
| Project checkpoint (agent message-এর আগে snapshot) | `checkpoint` grep = **০** |
| Restore / Compare UI | নেই |
| Agent memory (per-project + global note) | `agent_memory` grep = **০** |
| Global crash handler + crash report file | নেই (শুধু default) |
| Troubleshoot page | নেই |
| Chat-এ friendly error card | আংশিক (tool error text আছে, structured card নেই) |

**ঝুঁকি:** restore ভুল করলে user-এর manual edit হারাতে পারে ⇒ warn+diff বাধ্যতামূলক।

---

**থিম ও পরিকল্পনা সংক্রান্ত গুরুত্বপূর্ণ সিদ্ধান্ত (Step 2-এর আগে):**
- AntiGem-এ theme ১১ ফাইলে ভাগ (ThemeTerminal আলাদা, ThemeMcp আলাদা, ThemeArt/ThemeExtras/Alarm) —
  AtonCode-এ **এক `AtonTokens` + এক `ThemeManager`** রাখাই ভালো, নাহলে maintain করা কঠিন।
- AntiGem-এর `AppFontScale` + `ChatWallpaper` Step 2-এর scope-এ না রাখলে Step 3-এ করতে হবে;
  master prompt Step 2-তে এদের উল্লেখ নেই ⇒ **Step 2-এর বাইরে** রাখছি, শুধু token-এ hook রাখব।

## ৯. যে ফিচারগুলো **ইতিমধ্যে শক্ত** (রক্ষা করতে হবে)

| ক্ষেত্র | ফাইল/প্রমাণ |
|---|---|
| Agent engine | `core/agent/` ১৭ ফাইল — tool registry, loop controller, approval, diff |
| Terminal | native PTY + PRoot fallback + permission manager + approval dialog |
| GitHub | `core/github/` ১৬ ফাইল (auth, repos, files, PR, issues, actions, releases) |
| MCP | `core/mcp/` ৯ ফাইল |
| Skills | `core/skills/` ৭ ফাইল (`.aton/skills/` লোডার) |
| Providers | `core/ai/` ১৩ ফাইল + ৪ screen |
| Projects/storage | SAF + POSIX dual backend, `ProjectWorkspaceManager` |
| Editor | ১২ ফাইল, undo/redo + local history |
| Test | ৩৮ unit-test ফাইল (চালানো যায়নি, তবে বিদ্যমান) |

---

## ১০. অগ্রাধিকার-ক্রম (প্রস্তাবিত, আপনার অনুমোদনের জন্য)

| ধাপ | কাজ | Effort | কেন এই ক্রমে |
|---|---|---|---|
| 2 | Theme token + seed→derive + gallery | M | সব screen-এ প্রভাব ফেলে ⇒ আগে |
| 3 | Drawer + chat-কেন্দ্রিক shell + design token | L | theme-এর উপর দাঁড়ায় |
| 4 | Settings registry + search + deep-link | M | shell-এর drawer থেকে link |
| 5 | WebView preview + terminal/extras-keys polish | L | Step 7-এর Preview নির্ভর করে এটার উপর |
| 6 | Toolchain installer | L | Step 7-এর build নির্ভর করে এটার উপর |
| 7 | Run → install → launch → logcat → fix loop | L | সবকিছুর শেষ ধাপ |
| 8 | Checkpoint + memory + crash handler | M | শেষ safety layer |

---

## ১১. খোলা প্রশ্ন (Step 2-এর জন্য ৩টি)

1. **Theme gallery কোথায় থাকবে?** — (a) Settings → App → Appearance-এ নতুন sub-page,
   (b) Settings → App-এর ভেতরেই expandable list, নাকি (c) আলাদা top-level screen?
2. **দুই palette system:** `MaterialTheme.colorScheme` (১১৫৬ ব্যবহার) + `AtonSemanticColors`
   (১২৪) + `IdeColors` (৬৫) — **এক `AtonTokens` ছাতার নিচে** এনে `MaterialTheme.colorScheme`
   ও `IdeColors.current()`-কে thin-compat রাখব (নিরাপদ, ধীরে migrate)? নাকি সব call-site
   একবারে বদলে ফেলব (দ্রুত, কিন্তু ১৩০০+ জায়গা)?
3. **পুরনো `EditorColorScheme` প্রেফ** (AUTO/DARCULA/INTELLI_LIGHT) কী হবে? — (a) নতুন
   theme gallery-র ভেতরে merge করব, (b) legacy হিসেবে রেখে দেব (editor আলাদা রঙ পাবে), নাকি
   (c) gallery-তে "Editor scheme override" নামে একটা আলাদা row রাখব?

## ১২. Step 1 শেষে সংযোজন (rev2)

| আইটেম | অবস্থা |
|---|---|
| AntiGem structure যাচাই | ✅ ৭০৫ main `.kt`, `ui/` ৩৬২, `theme/` ১১ — tree API দিয়ে |
| AtonCode theme apply যাচাই | ✅ `MainActivity.kt:31`-এ `AtonCodeTheme` সত্যিই ব্যবহৃত |
| দুটো CompositionLocal একসাথে | ✅ `Theme.kt:201-204` |
| AntiGem সোর্স পড়া | ❌ হয়নি (ইচ্ছাকৃত — GPLv3; শুধু path/structure) |
| Build / test চালানো | ❌ অসম্ভব (sandbox-এ JDK/Gradle নেই) |

<!-- GAP_REPORT_PART_1_END -->
