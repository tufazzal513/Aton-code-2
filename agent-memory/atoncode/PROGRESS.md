# PROGRESS — AtonCode redesign

> প্রতিটি step-এর শেষে এই ফাইল আপডেট হবে।

## 🎯 NEXT ACTION (state machine — RESUME_PROTOCOL.md §B)

**State: `PART_IN_PROGRESS` — item 1 (CI workflow trigger) শুরু হচ্ছে; STEP 6 Phase A–D plan অনুমোদিত, কিন্তু 6a code এখনো শুরু হয়নি।**
**Latest code: branch `arena/59ab4f64-aton-code-2`, commit `0f31c60`, PR: none yet.**
**Current verification (2026-12-17): working repo HEAD `0f31c602097b365374c8b7108899b729fa5c8d5b` (`S6-plan: add native shell Phase A-D plan`); it contains `3b08b34` plus memory commits `060f780` and `0f31c60`. Last green code CI remains #137 `49745891698`; মোট JVM `@Test` = **272**।
**5e ✅ pushed `5c14ffda` (2026-12-16) — CI #136 `49745036437` completed **failure** at `:app:compileDebugUnitTestKotlin` (JUnit `assertTrue` argument order); fix `3b08b34` → CI #137 `49745891698` completed **success**, artifact `aton-code-debug-apk`:**
`core/files/SafeWriteSupport.kt` (NEW, pure JVM): `writeAtomically` — same-folder temp file (`File.createTempFile(".aton_tmp_", ".tmp", parent)`) → fsync → `Files.move(ATOMIC_MOVE\|REPLACE_EXISTING)` (অসমর্থিত হলে non-atomic fallback); disk-full/mid-write/rename exception-এ temp মুছে original intact; injectable `Hooks` (disk-full/mid-write simulation); `expectedLastModifiedMs` version check (start + temp-write-এর পরে + beforeCommit-এর পরে, mismatch = "changed on disk… nothing was written"); backup: প্রতি overwrite-এর আগে `write_backup_<uuid>` entry trash-এ (TrashPolicy 7 দিন TTL + 50MB cap-এ swept), backup ব্যর্থ হলে write বাতিল; `friendlyWriteError` (Disk full message + original untouched)।
Wiring: `ProjectStorageOperations.writeFile(relativePath, content, expectedLastModifiedMs: Long? = null)`; `LocalDirectoryFileStore(rootDir, writeBackupRootDir = null)` + `SafProjectStorageBackend(fileManager, treeUri, writeBackupRootDir = null)`; `AtonRepository.resolveProjectStorage` দুই store-কেই `File(fileManager.getAppCacheDir(), ".aton_trash")` দেয়; `AgentMutationTools` (write_file/replace_text/insert_text) পঠিত version pass করে; SAF-এ atomic rename নেই — documented + backup/restore best-effort + honest message; টেস্ট **২৬৪ → ২৭২** (`Step5SafeWriteTest` — ৮টি JVM টেস্ট)।
**5d ✅ pushed `ea762968` — CI #135 `49741028208` ✅ 15/15, artifact `aton-code-debug-apk` 24,516,858 B:**
`ProtectedPaths.androidPrivateStorageMessage`/`isAndroidPrivateStoragePath` (কী blocked + কেন + `Android 11+`/`All-files` + "Do not retry with another path" + SAF folder picker suggestion) — `AgentPermissionManager`-এর hasUnsafePath branch-এ সবার আগে (rules দিয়ে bypass হয় না) সব transfer/file tool + `list_dir_external`/`import_project`-এ প্রযোজ্য; protected-path generic message-এও no-retry যোগ; `ProjectFileTransfer.classify` এখন `primary:` path-কে DevicePath ধরে; `AgentPromptBuilder` rule `4c`; `StorageScreen`-এ "Android storage limits" কার্ড + "Choose folder with SAF" বাটন (`storage_honest_limits_card`, `storage_honest_limits_saf_button`); টেস্ট **২৬১ → ২৬৪** (`Step5FileToolSafetyTest` +৩)।
**5c ✅ pushed `faad9169` → test-import fix `69d72282` — CI #133 `49737525287` ❌ then CI #134 `49739394186` ✅ 15/15, artifact `aton-code-debug-apk` 24,514,126 B:**
`move_file` (`RENAME`), `copy_file` (`CREATE`), `file_stat` (`READ`) — built-in tools ২২ → **২৫**, PLAN ১৫ → **১৬**;
project-internal move/copy `ProjectFileOpsEngine.transferEntry` (no silent overwrite, `overwrite=true` inside project rejected,
folder-into-self + missing parent rejected); external device paths via `ExternalFileOps` (approval required unless
`external_directory` rule; source/destination outside project permission-gated, traversal DENY, read-only DENY;
`overwrite=true` device-only with backup/rollback staging); absolute paths inside local project normalized to
project-relative (`ProjectFileTransfer.resolveForProject`) in tools AND permission manager; SAF cross-boundary
ops return clear unsupported message; UI labels/chat grouping/AgentRunManager mutating set/system prompt updated;
টেস্ট **২৪৮ → ২৬১** (`Step5FileTransferToolsTest` — ১৩টি নতুন JVM টেস্ট + `Phase5AgentEngineTest` counts 25/16/25)।
**NEXT ACTION = item 1: edit only `.github/workflows/android-debug-build.yml` trigger (`workflow_dispatch` unchanged; `push` branches `main` + `arena/**`; exact `paths-ignore`). Then commit/push once and confirm branch CI starts.**
6d ✅ `383788f0` CI #130 `49565246105` (**success**); 6c ✅ `d140cc91` CI #129 `49562823416` (**success**);
6b ✅ `4f5e9bd1` CI #128 `49562465672` (**success** — প্রথমে Robolectric flake ❌, rerun-এ সবুজ, ERRORS #36);
6a ✅ `618348aa` CI #127 `49561949139` (**success**);
5c ✅ `e0119dcc` CI `49555512208` (#126, **success**, 15/15 steps, artifact
`aton-code-debug-apk` 24,476,184 B);
5a+5b ✅ `84d2e6af` CI `49554802289` (#125, **success**);
4b ✅ `427fae34` CI `49548286029` (#124, success, 15/15 steps, artifact
`aton-code-debug-apk` 24,475,556 B), 4a ✅ `fdcb5d18` CI `49547771987` (#123, success);
3b ✅ `c9a5fd6f` CI `49526622802` (#122, success, artifact `aton-code-debug-apk`
24,470,007 B), 3a ✅ `f669138c` CI #121 (success); 4-LOGO-b ✅ `a5e8fe01`
CI `49524679851` (#120, success, artifact `aton-code-debug-apk` 24,470,961 B) — fix of `f0b60f4c` (#119 ❌)/
`b71e59b8` (#118 ❌, stray `<n>:` line, ERRORS #32); 4-ACCENT ✅ `68701cf4` CI `49520482135` (#117, success);
4-LOGO-a ✅ `0a63f2a9` CI `49513899318` (#116, artifact 24,468,679 B); S4-E2 ✅ `f9ef7bb9` CI `49507557317` (#115, 23,955,046 B)।**
S4-E1b fix ✅ `3c557fd4` CI `49491863395` (#114, 23,954,932 B); S4-E1b ❌ `82aa459c` → fix;
S4-E1a ✅ `e46b8a3d` CI `49482641150` (#112, 23,953,463 B)।
**পরবর্তী কাজ:** **STEP 5 ✅ সম্পূর্ণ** — final report `VERIFY.md` §STEP 5 FINAL REPORT; পরের কাজ STEP 6 (user-এর অনুমোদনের পরে); 5f → Step 9।
**5a+5b ✅ pushed `c157a97c` (2026-12-16) — CI #131 ❌ (nested-comment bug), fix `eeed0ec1` CI #132 `49705967572` ✅ 15/15, artifact 24,488,584 B:**
`FileSystemProvider` = `typealias` `ProjectStorageOperations` (আসল rename নয়, ২০ call site অটুট);
`ProtectedPaths` pure object (app data/dir, `databases/`, `shared_prefs/` = key vault, `.aton_trash`,
`Android/data|obb`, `../` traversal, symlink, `content://`) — guard `AgentToolExecutor`-এ প্রতিটি টুলের
target path + `run_command`-এর `workingDirectory`-তে প্রযোজ্য; active project path-ই জেতে;
`TrashPolicy` TTL ৩০s → **৭ দিন + ৫০ MB cap**, **oldest-first**, cap-এর বড় entry কখনো silent delete নয়
(`overSizeCapNeedingConfirmation`); `ProjectsViewModel` snackbar-শেষে আর trash মুছবে না (৭ দিন থাকে);
টেস্ট **২৩১ → ২৪৮** (`Step5FileToolSafetyTest` — ১৭টি নতুন JVM টেস্ট).
5c pushed `faad9169` → fix `69d72282` (CI #134 success); 5d pushed `ea762968` (CI #135 success); 5e pushed `5c14ffda` → fix `3b08b34` (CI #136 failed, CI #137 success) — STEP 5 সম্পূর্ণ।
**Part 6d (`383788f0`) যা করল:** `AtonSpacing` deprecated alias সরানো (`Theme.kt`, ২২৪ লাইন),
`core/ui/theme/Color.kt` **ডিলিট** (৩৪টি legacy const — প্রতিটির external reference grep-proof = ০),
`ThemeGuardTest` allow-list থেকে `Color.kt` entry সরানো (১০→৯ entry), `decl.tmp` ডিলিট।
**DEFERRED TO STEP 7:** editor/* ও IDE ফাইলগুলো (`CodeEditorView.kt`, `IdeWorkspace*`, `IdeBottomPanel*`,
`ProjectEditorChrome.kt`, `ProjectSubScreens.kt`, `IdeStartPage.kt`, `IdeWorkspaceBars.kt`, `IdeColors.kt`)
**Step 7-এর editor rebuild পর্যন্ত compat ভিউ (`LocalAtonColors`) ব্যবহার করবে** — এই পার্টগুলোতে ছোঁয়া হবে না।
`LocalAtonColors`/`AtonSemanticColors`-এর চূড়ান্ত ডিলিট **Step 7-এর শেষে** (user নির্দেশ, 2026-12-15)।
**সমাপ্ত পার্ট 4 নির্দেশ (user, 2026-12-15):** subtitle = `"Code with AI"`; buckets = Today / Yesterday /
Previous 7 days / Older; drawer `LocalAtonTokens`-এ। bucket লজিক pure (`core/time/RelativeDayBucket.kt`,
`java.util.Calendar` + `TimeZone`, `DateUtils` নয়) ও `remember(filtered)`-এ computed; header keys
`header_today/header_yesterday/header_7d/header_older`; empty bucket = no header; selected chat = accent bar +
bold title (শুধু রঙে নয়); row ≥48dp; সব testTag অটুট।
**সমাপ্ত পার্ট 3 নির্দেশ (user, 2026-12-15):** 3a = tokens-only migration (`ChatComposer.kt`),
3b = model chip top-bar → composer (`modelLabel`+`onOpenModelPicker`; tag `model_selector_pill` অটুট)।
দুটোই ✅ পুশড, CI যাচাই হয়েছে (3a #121 success; 3b #122 শুরুতে পরের টার্নে)।
**State (পুরনো, STEP 3 অবধি): S2-E8 ✅ `6f037ded` CI `49474548745` (run #111, **conclusion=success**, 11/11 steps green, artifact `aton-code-debug-apk` 23,952,060 B)**;
S2-E7d ✅ `aa9dde40` CI `49466045049` (#110, 11/11 green, artifact 23,952,283 B);
S2-E7c2 ✅ `36f3242e` CI `49456293797` (#109, 24,081,337 B);
S2-E7a ✅ `ae404549` (CI `49195742083`); S2-E7b ✅ `79786cb0` (CI `49197799062`, fix of `ccda5009`);
S2-E7c1 ✅ `3fac39ce` ❌ → `37dccd96` ✅ CI `49306916473`।
**S2-E6 সম্পূর্ণ। S2-E7 সম্পূর্ণ। STEP 3 (package rename) সম্পূর্ণ — `S2-E8`।**
**S2-E9 ✅ (STEP 2 final report — doc-only, §VERIFY; নিট −60 test, APK 144.6 MB → 22.8 MiB)।
এর সাথে ERRORS #28: E6d-র টেস্ট-কাউন্ট +15 mis-add সংশোধিত (220/224/215)।**

### S4-E1a ✅ pushed `e46b8a3d` — theme palette + tokens refresh

- `BuiltInThemes.kt` পুরো নতুন: calm teal accent (light `#2F6F6A` / dark `#5FB8AE`),
  নতুন light seed (warm off-white `#FAF9F7`) + dark seed (`#14161A`), নাম `Aton Dark`/`Aton Light`
  (পুরনো `ATON` বড়-হাতের নয়)। **থিম id অপরিবর্তিত** (`aton_dark`/`aton_light`) → DataStore-এ
  সংরক্ষিত `active_theme_id` ভাঙবে না, কোনো migration দরকার নেই।
- `ThemeDerive.kt`: `text.muted` এখন `mix(secondary, bg, 0.18f)` → secondary-র চেয়ে সত্যিই
  quieter (আগে `hover()` একে উজ্জ্বল করে দিত); অব্যবহৃত `hover()` ডিলিট।
  JS-রেপ্লিকা: light muted/bg **4.93** (sec 6.63), dark **5.56** (sec 7.67) — দুটোতেই AA পাস।
- `Theme.kt`: `AtonDimens.xxl = 32.dp` যোগ। `Type.kt`: `AtonTypeScale` টোকেন (display/title/
  heading/body/bodySmall/label/mono) থেকে `AtonTypography` তৈরি।
- `DomainModels.kt`: `EditorColorScheme.ATON_DARK` লেবেল `"ATON Dark"` → `"Aton Dark"` (শুধু লেবেল, enum নাম অপরিবর্তিত)।
- `SettingsDialogsHost.kt` লাইসেন্স ডায়ালগে Inter + JetBrains Mono (SIL OFL 1.1) যোগ।
  **ফন্ট যাচাই:** দুটো `.ttf`-ই static single-instance Regular (OS/2 usWeightClass = 400),
  variable নয় → Compose-এর `FontWeight.Medium/SemiBold/Bold` ম্যাপিং-এ synthetic bold হবে,
  কিন্তু বান্ডল ইতিমধ্যেই ন্যূনতম (66 KB + 57 KB)। APK সাইজ অপরিবর্তিত থাকবে।
- `ThemeSystemTest.kt` ইচ্ছাকৃতভাবে আপডেট: `seed hex round-trips` expected `#6B76F5` → `#5FB8AE`
  (কারণ: থিমের প্রাইমারি বদলেছে)। **+3 নতুন `@Test`** (নাম/id, প্যালেট pinning, muted<secondary)।
  **215 → 218** `@Test`। `ThemeGuardTest` **অপরিবর্তিত** — নতুন কোনো `Color(0x…)` নেই।

**CI #112 `49482641150` (`e46b8a3d`) = ✅ success, 15/15 steps, artifact `aton-code-debug-apk`
23,953,463 B** (আগের 23,952,060 → **+1.4 KB**; ফন্ট অপরিবর্তিত, প্রত্যাশামতো)।

### S4-E1b ✅ pushed `82aa459c` — Material You (ঐচ্ছিক, ডিফল্ট OFF)

- `UserPreferencesRepository`: নতুন key `dynamic_theme_enabled` (`booleanPreferencesKey`),
  `UserPreferences.materialYouEnabled = false`, `setMaterialYouEnabled(Boolean)`।
- `Theme.kt`: `supportsMaterialYou()` = `SDK_INT >= 31`; `AtonCodeTheme(..., materialYou: Boolean = false)`।
  `dynamicScheme` true হলে **শুধু Material `colorScheme`** wallpaper থেকে আসে
  (`dynamicDarkColorScheme`/`dynamicLightColorScheme`) — `LocalAtonTokens`, `LocalAtonColors`,
  `LocalIdeColors` **অপরিবর্তিত** থাকেন (কোড/IDE সারফেস নিজের প্যালেট ধরে রাখে)।
- `MainActivity`: `materialYou = prefs.materialYouEnabled` পাস।
- Settings > Appearance: `settings_material_you_toggle` — **`SDK_INT >= S` হলেই দেখায়**, নিচে লুকানো
  (disable নয়), বিদ্যমান `EditorPreferenceToggleRow` পুনঃব্যবহার।
- `ThemeSystemTest`: **+2 টেস্ট** (ডিফল্ট off; token tree Material You-নিরপেক্ষ) → **220 `@Test`**।
  `ThemeGuardTest` অপরিবর্তিত (নতুন `Color(0x…)` নেই — wallpaper colours লাইব্রেরি থেকে আসে)।

**CI #113 `49489092602` (`82aa459c`) = ❌ failure** — step 7 `Run unit tests`;
`SettingsRegistryTest`: `Stored preference keys with no search entry (add them to SettingsRegistry):
dynamic_theme_enabled`। কারণ: registry-তে প্রতিটি stored key-এর মালিক থাকতে হয় (ERRORS #31)।

### S4-E1b fix ✅ pushed `3c557fd4` — key registry-তে যোগ

- `SettingsRegistry`: `general.appearance` এখন `dynamic_theme_enabled`-এর মালিক;
  keyword যোগ: `material you`, `dynamic color`, `dynamic colour`, `wallpaper`, `monet`;
  summary → "Theme mode, theme gallery, custom themes, Material You"।
- `SettingsRegistryTest`: **+1 গার্ড-টেস্ট** (`material you setting is searchable and owns its key`)
  → **221 `@Test`**। এই টেস্টই ভবিষ্যতে key/registry ড্রিফট ধরবে।

**CI #114 `49491863395` (`3c557fd4`) = ✅ success**, artifact `aton-code-debug-apk` **23,954,932 B**
(+1.5 KB বনাম #112)। **পার্ট 1a + 1b সম্পূর্ণ ও সবুজ।**

### S4-E2 ✅ pushed `f9ef7bb9` — chat screen on the token tree

- `ChatMessageItem.kt` / `SessionDetailScreen.kt` / `core/ui/components/AtonChatComponents.kt`:
  `LocalAtonColors`/`AtonSemanticColors` সরিয়ে `LocalAtonTokens` (`themeTokens`) — ব্যবহারকারীর
  বাবল `chat.userBubble`/`onUserBubble` + `AtonDimens.radiusLg`, thinking ব্লক
  `chat.thinkingBackground`/`onThinking` + `AtonDimens.radiusMd`; `atonColors.mutedText` →
  `text.muted`, `.warning`/`.success` → `status.warning`/`status.success`। `atonColors` val ও
  `semanticColorsOf` import মুছে ফেলা হয়েছে (সম্পাদিত ৩ ফাইলে `atonColors` = **0**)।
  `AtonDimens` import সঠিকভাবে যোগ করা হয়েছে (`AtonChatComponents.kt` + `ChatMessageItem.kt` —
  পূর্বে `ChatMessageItem.kt`-এ import **ছিল না**, সেটাই ছিল একমাত্র push-ব্লকার)।
- **বাংলা glyph fallback:** `Type.kt`-এ নতুন `AtonLegibleMonoFontFamily = JetBrainsMonoFontFamily`
  (রিলায়েন্স বদলায়নি; শুধু অভিপ্রায় ডকুমেন্টেড — গ্লিফ না থাকলে Android-এর fallback চেইন)
  এবং `AtonChatComponents.kt`-এর ৬টি mono ব্যবহার (command stdout/stderr, diff, `code`) +
  `MarkdownRenderer.kt`/`ApprovalDiffDialog.kt` সেটিতে বদলানো; `CodeBlockRenderer.kt`-এর অব্যবহৃত
  mono import মুছে ফেলা। **editor/IDE ফাইল ইচ্ছাকৃতভাবে অপরিবর্তিত** (কোড strict mono থাকবে)।
- `Theme.kt`-এ একটি বাড়তি খালি লাইন সরানো ছাড়া নেট পরিবর্তন নেই (`semanticColorsOf()` যোগ-বিয়োগ
  করে শেষে বাদ — dead code রাখা হয়নি)।
- `ThemeSystemTest.kt`: **+1 guard টেস্ট** `chat surfaces keep their text readable in both themes`
  (userBubble/onUserBubble, assistantBubble/onAssistantBubble, thinkingBackground/onThinking,
  text.primary/inputBackground) — JS-যাচাই: dark 9.24 / 6.58 / 13.04, light 14.88 / 6.24 / 17.21,
  সব AA পাস। `ThemeSystemTest` **14 → 15** `@Test`, মোট **221 → 222**।
- `diagnostics` (syntax-only): ৯/৯ ফাইল OK। টেস্ট/রিসোর্সে পুরনো প্রতীকের রেফারেন্স নেই।

**CI #115 `49507557317` (`f9ef7bb9`) = ✅ success**, 15/15 steps, artifact `aton-code-debug-apk`
**23,955,046 B** (+114 B বনাম #114; ফন্ট অপরিবর্তিত, প্রত্যাশা অনুযায়ী শূন্য-প্রায়)।

### S4-ACCENT ✅ pushed `68701cf4` — accent teal → gold-amber (লোগোর সাথে মিল)

- **সিড (শুধু accent family):** Light `primary #945E00`, onAccent `#FFFFFF`, container `#F5E8CB`,
  onContainer `#5C3D00`; Dark `primary #F4C97A`, onAccent `#1A1408`, container `#3A2E14`,
  onContainer `#F4C97A`। Neutral (bg/surface/card/variant/text) **অপরিবর্তিত**।
- **JS-গণনা (নিজে, কপি নয়):** light onAccent/accent **5.44**, accent/bg **5.17**, accent/card **4.87**,
  container text **8.14**; dark onAccent **11.75**, accent/bg **11.63**, accent/surface **10.73**,
  accent/card **9.98**, container text **8.53** — সব ≥ 4.5 ✅ (কোনো fallback লাগেনি)।
- **Status:** success `#1F7A4D`/`#4ADE80`; **warning → `#A83A00`/`#FF9A62`** (hue 21 — accent hue 38–39
  থেকে আলাদা, danger hue 0–3 থেকেও আলাদা); danger অপরিবর্তিত; **পুরনো teal → `info`**
  (`#2F6F6A`/`#5FB8AE`)। `secondary` accent-পরিবারে টানা (`#7A5A2E`/`#BFA07A`, 5.99/7.35)।
  প্রতিটি status-এ আইকন + লেবেল থাকবে — রঙ একা নয়।
- **টেস্ট:** `seed hex round-trips` expected `#5FB8AE` → `#F4C97A`; `step 4 palette uses the calm teal
  accent…` → `…uses the gold accent…` (`#2F6F6A`/`#5FB8AE` → `#945E00`/`#F4C97A`); **+1 নতুন গার্ড**
  `gold accent and warning stay distinct and readable`। `ThemeSystemTest` 15 → **16**, মোট
  **222 → 223**। `ThemeGuardTest` অপরিবর্তিত (নতুন literal নেই)।
- **`Color(0x`**: থিম ফাইলের বাইরে নতুন কিছু নেই — ১০ ফাইলই allow-list-এ। `Switch`/`Checkbox`/`Slider`
  ব্যবহার শূন্য, hard-coded `checked*Color` নেই; সব selection/link/progress/send-button
  `MaterialTheme.colorScheme.primary` (= `tokens.accent.primary`) দিয়ে যায়।
- **লোগো ফাইল ছোঁয়া হয়নি**; `targetSdk` 28; কোনো DB/DataStore key পরিবর্তন নেই।

**CI:** পরের টার্নে যাচাই হবে (ক্রম: CI `0a63f2a9` ✅ #116 → এই পুশ)।

### S4-LOGO-b ✅ pushed `a5e8fe01` (fix of `f0b60f4c`) — in-app logo (drawer + About + chat empty state) + store-assets

**CI:** #120 `49524679851` = **success** (15/15 steps), artifact `aton-code-debug-apk` **24,470,961 B**
(+2,282 B vs 4-LOGO-a)। #118 `b71e59b8` ❌ ও #119 `f0b60f4c` ❌ — দুটোই এক কারণ
(ERRORS #32: `read`-prefix strip ফাইল-শেষের খালি লাইনে ব্যর্থ হয়ে stray `234:`/`1898:` লাইন
Kotlin EOF-এ parse error); `a5e8fe01`-তে চারটি ফাইল নিরাপদ reader দিয়ে re-push।

- **নতুন shared composable:** `AtonLogoImage(size)` — `core/ui/components/AtonButtons.kt`-এ।
  `LocalAtonTokens.current.isDark` পড়ে dark-এ `aton_logo_transparent`, light-এ `aton_logo_tile` বাছে।
  `ContentScale.Fit` (aspect ratio অটুট), কোনো tint/colour-filter নেই,
  `contentDescription = "AtonCode logo"`।
- **Drawer header** (`navigation/AtonAppDrawer.kt`): text-only `Column` → `Row` + 32dp `AtonLogoImage`
  + 10dp gap + বর্তমান দুই `Text`। `AtonLogoBadge`-এর `painterResource` inline কোড বাদ (helper-এ গেছে);
  `Image`/`ContentScale`/`painterResource`/`R` import সরানো, `AtonLogoImage` import যোগ।
- **About কার্ড** (`feature/settings/SettingsExtrasComponents.kt` `AboutSectionCard`):
  `TintedIconTile(Icons.Rounded.Info, NEUTRAL)` → **56dp `AtonLogoImage`**। `Icons.Rounded.Info` import
  থাকে (L1186 licences row এখনো ব্যবহার করে), `TintedIconTile`/`AtonTileTint` অন্য ১০ জায়গায় আছে।
- **Chat empty state** (`feature/chat/SessionDetailScreen.kt` L589): drawn `AtonLogoBadge(88dp)` →
  **64dp `AtonLogoImage`** (প্যাকে কোনো আলাদা empty-state লোগো নেই, তবু আগে একটি drawn badge ছিল →
  "empty state আছে" পড়েছে)। import `AtonLogoBadge` → `AtonLogoImage` (badge-এর আর কোনো call site নেই,
  `AtonLogoBadge` fun রাখা হলো ভবিষ্যতের জন্য — মুছিনি)।
- **`store-assets/`** (নতুন, রিপো রুটে, `app/src`-এর বাইরে, compile হয় না):
  `play_store_icon_512.png` (82,919 B) + `aton_logo_master_1254.png` (642,356 B)।
- **বেনামি base64 byte-exact প্রমাণ:** `read`-পুনর্গঠিত master ↔ `sha256sum` মূল ফাইল =
  `a6645d0b…5ca58b` (দুই দিকেই মিল); small icon `base64 -w0` দৈর্ঘ্য = 110,560 অক্ষর হুবহু।
- **টেস্ট:** 223 অপরিবর্তিত (কোনো `AtonLogoBadge`/`AtonAppDrawerContent`/`AboutSectionCard` টেস্ট নেই;
  `grep` test → 0 hit)। কোনো নতুন `Color(0x…)` নেই ⇒ `ThemeGuardTest` অপরিবর্তিত।
- **লোগো ফাইল/থিম-রঙ ছোঁয়া হয়নি; `targetSdk` 28; DB/DataStore অপরিবর্তিত।** README নেই → তৈরি করিনি।

### S4-LOGO-a ✅ pushed `0a63f2a9` — logo resources (launcher + notification + splash)

- **সোর্স:** `AtonCode logo/res/` (৩১ ফাইল, ৫২৩,১১৯ B)। `aton_logo_assets/` wrapper নেই, SVG/ZIP ব্যবহার
  হয়নি — user নিশ্চিত করেছেন (2026-12-15)। পূর্ণ ইনভেন্টরি: `memories/atoncode/LOGO_INVENTORY.md`।
- **মুছে ফেলা:** `drawable/ic_launcher_background.xml` (vector, `#0B0E13`) ও
  `drawable/ic_launcher_foreground.xml` (vector, নীল `#3B82F6`) — পুরনো `mipmap-anydpi-v26/ic_launcher*.xml`
  replace হয়েছে প্যাকের monochrome-সহ adaptive version দিয়ে। `drawable-v24/` কখনো ছিল না।
- **নতুন:** launcher PNG mdpi–xxxhdpi (`ic_launcher`, `_round`), adaptive XML ×২, `ic_launcher_foreground`
  ও `ic_launcher_monochrome` ×৫ density, `ic_stat_aton` ×৫, `aton_logo_tile`/`aton_logo_transparent  /
  `splash_icon` (nodpi), `values/ic_launcher_background.xml` (`#000000`)।
- **Manifest অপরিবর্তিত** — `android:icon="@mipmap/ic_launcher"` + `android:roundIcon="@mipmap/ic_launcher_round"`
  আগেই সঠিক ছিল।
- **নোটিফিকেশন:** `AgentBackgroundNotificationHelper.kt` L100 ও L138 —
  `R.drawable.ic_launcher_foreground` → **`R.drawable.ic_stat_aton`** (সাদা-স্বচ্ছ; রঙিন লোগো নয়)।
- **Splash:** `themes.xml`-এ `windowSplashScreenAnimatedIcon` = `@drawable/splash_icon` এবং
  `windowSplashScreenBackground` = নতুন `@color/aton_splash_background` (`#FF000000`)।
  `androidx.core:core-splashscreen` আগেই ব্যবহৃত ⇒ `values-v31` আলাদা করার দরকার হয়নি,
  **`targetSdk = 28` অপরিবর্তিত**।
- **থিম-রঙ অপরিবর্তিত** (`colors.xml`-এ শুধু নতুন `aton_splash_background` যোগ; `aton_background_dark`/
  `aton_primary_blue` অটুট)।
- **duplicate-resource যাচাই:** প্রতি density ফোল্ডারে একই basename একবারই (JS check → "none ✅");
  `ic_launcher` ৬ (৫ density + anydpi), `ic_launcher_foreground`/`_monochrome`/`ic_stat_aton` ৫টি করে —
  প্রত্যাশামতো।
- **APK আকার:** res +522,280 B (≈ 510 KB) → নতুন APK প্রায় **24.4 MB** প্রত্যাশিত (সীমা ≤ 1 MB ✅)।
  প্রকৃত সংখ্যা পরের টার্নে CI থেকে।

### S4-E3a ✅ `f669138c` (CI #121 success) + S4-E3b ✅ `c9a5fd6f` (CI #122 success, artifact 24,470,007 B) — input bar

**3a (tokens-only):** `ChatComposer.kt`-এ `LocalAtonColors` → `LocalAtonTokens`, var নাম `themeTokens`
(S4-E2-র সাথে একই)। ৮টি ব্যবহার মাইগ্রেট: `warningContainer`→`status.warningContainer`,
`warning`→`status.warning` (২), `mutedText`→`text.muted` (২), `planContainer`→`status.planContainer`,
`planAccent`→`status.plan` (২)। ছোট পলিশ: pill-এর পটভূমি/বর্ডার এখন `chat.inputBackground` /
`chat.inputBorder` টোকেন (আগে `surfaceContainer` + `outline@55%`)। `Color(0x…)` = 0।

**3b (model chip top bar → composer):**
- composer signature: `modelLabel: String = ""`, `onOpenModelPicker: (() -> Unit)? = null`
  (nullable ⇒ পুরনো call site ভাঙে না; শুধু একটি call site আছে)।
- chip: `Surface` + `widthIn(max = 128.dp)`, `minimumInteractiveComponentSize()`, `clickable(enabled = !isStreaming)`,
  tag **`model_selector_pill`** (পুরনো tag অটুট), `Icons.Rounded.KeyboardArrowDown` 14dp,
  `Text` `maxLines=1` + `TextOverflow.Ellipsis` + `Modifier.weight(1f)`; label খালি হলে "choose model"।
- top bar থেকে chip সরানো; `modelPillLabel` এখন composer-এ pass হয় (`modelLabel = modelPillLabel`);
  title + overflow menu অপরিবর্তিত; token count টেক্সট top bar-এ থাকে (title-এর নিচে একক লাইন)।
- top bar-এর অব্যবহৃত `KeyboardArrowDown` import সরানো (grep: S-এ 0 hit); `clip`/`Arrangement`/`Alignment`/
  `AtonMonoTypography`/`formatTokenCount`/`totalTokensUsed` — সবই এখনো ব্যবহৃত (grep-verified)।
- **লেআউট গণনা (360dp, keyboard open, font scale 1.3):** bar 328dp (16dp বাইরের padding ×2) → Row 316dp
  (6dp ×2) → fixed = add 44 + 2 + chip ≤128 + 6 + 6 + send/stop 44 = 230dp → text field ≥86dp।
  chip ≤ বার-এর ৩৯%; chip-এর `weight(1f)` কমে, চিপ `widthIn(max)`-এ আটকে থাকে ⇒ send/stop কখনো চাপা পড়ে না,
  বাড়তি লাইনে wrap হয় না (একটাই `Row`)। font scale বাড়লে শুধু label ellipsis হয়।

### S4-E4a ✅ `fdcb5d18` (CI #123 `49547771987`) + S4-E4b ✅ `427fae34` (CI #124 `49548286029`, artifact 24,475,556 B) — drawer

**4a (pure bucket fn + tests):** নতুন `core/time/RelativeDayBucket.kt` (123 line) —
`enum RelativeDayBucket { TODAY, YESTERDAY, PREVIOUS_7_DAYS, OLDER }`, `data class BucketGroup<T>`,
`object RelativeDayBuckets { ordered, bucketFor(ts, now, zone), daysBetween(ts, now, zone),
group(items, now, zone, updatedAtOf) }`। **শুধু `java.util.Calendar` + `java.util.TimeZone`** (কোনো
`android.*` নয় — plain JVM টেস্টে চলে)। দিন-সংখ্যা Howard Hinnant-এর `days_from_civil` integer অ্যালগরিদমে
(`epochDay`) — DST-প্রুফ (JS-রেপ্লিকা: 1970-01-01=0, 2026-12-15−2026-12-08=7 ✓)। নিয়ম: `days<=0`→TODAY
(ভবিষ্যৎ/clock skew সহ), `=1`→YESTERDAY, `2..7`→PREVIOUS_7_DAYS, `>=8`→OLDER।
`RelativeDayBucketTest.kt` — **৮টি `@Test`**: midnight boundary, same-day diff hours, future/clock-skew,
exactly 7 vs 8 days, DST spring-forward (23h), DST fall-back (25h), empty list, ordering+drop-empty+input order।
টেস্ট কাউন্ট **223 → 231**।

**4b (drawer restyle + ChatHomeScreen tokens):**
- `navigation/AtonAppDrawer.kt` — পুরো ফাইল `MaterialTheme.colorScheme.*` → `LocalAtonTokens.current`
  (`val themeTokens`; `surface.surface`, `text.primary/secondary`, `accent.primary/primaryContainer`,
  `line.border`)। literal radius/spacing → `AtonDimens` (`radiusMd/radiusPill`, `sm/md/lg`)।
- **তারিখ-গ্রুপিং:** `remember(filtered) { RelativeDayBuckets.group(filtered, System.currentTimeMillis(),
  { it.updatedAt }) }` — recomposition-এ পুনঃগণনা নয়। header keys `header_today/header_yesterday/
  header_7d/header_older` (ইউনিক), items key = `session.id`। **Empty bucket ⇒ header নেই**; search active ⇒
  same grouping filtered ফলাফলের উপর; ০ ফলাফল ⇒ আগেরই `drawer_chats_empty` item।
- **Row:** `heightIn(min = 48.dp)`; selected chat = বাঁয়ে 3dp accent bar (shape) **+** bold title — শুধু রঙে নয়;
  title `maxLines=1` + `TextOverflow.Ellipsis`।
- **subtitle** `"mini Android Studio"` → **`"Code with AI"`**।
- সব testTag অটুট (`app_drawer`, `drawer_new_chat`, `drawer_chat_search`, `drawer_chat_${id}`,
  `drawer_all_chats`, `drawer_projects`, `drawer_browser`, `drawer_settings`, `drawer_chats_empty`,
  `drawer_chats_label`)। call site (`AtonNavHost.kt:201`) ও signature অপরিবর্তিত — preview নেই।
- `feature/chat/ChatHomeScreen.kt` — `Scaffold`/`TopAppBar` container `MaterialTheme.colorScheme.background`
  → `themeTokens.surface.background` (`val themeTokens`), import `LocalAtonTokens` যোগ।
- `Color(0x…)` = 0 (দুই ফাইলেই); `ThemeGuardTest` অপরিবর্তিত।

### S4-E5a+5b ✅ `84d2e6af` (CI #125 `49554802289`) + S4-E5c ✅ `e0119dcc` (CI #126) — অন্যান্য স্ক্রিন

**সত্যকার অবস্থা (গুরুত্বপূর্ণ):** এই পাঁচ স্ক্রিনে **কোনো hard-coded `Color(0x…)` ছিল না** (৫ ফাইলেই ০,
`ThemeGuardTest` allow-list-এর বাইরে কিছু নেই) — STEP 4-এর "every screen uses tokens" মূলত **ইতিমধ্যেই পূরণ**,
কারণ `MaterialTheme.colorScheme` টোকেন-ট্রি থেকেই তৈরি (`Theme.kt:materialColorScheme` — `primary`→`accent.primary`,
`surface`→`surface.surface`, `outlineVariant`→`line.border`, `error`→`status.danger` ইত্যাদি)। তাই পার্ট 5 =
**compat ভিউ (`LocalAtonColors`) থেকে সরাসরি টোকেন-পাঠে নামা** + shared feedback কম্পোনেন্ট এক জায়গায় ঠিক করা।

**5a — `core/ui/components/AtonFeedback.kt` (shared, ২০+ call site):**
- `EmptyState`: `surfaceContainer`→`surface.card`, `primary`→`accent.primary`,
  `onSurface`/`onSurfaceVariant`→`text.primary`/`text.secondary`, literal 24/16/8dp → `AtonDimens.xl/lg/sm`,
  radius 16 → `radiusLg`। **signature/`testTag` অপরিবর্তিত** (`sessions_empty_state`-জাতীয় tag অটুট)।
- `LoadingIndicator`: spinner `accent.primary`, label `text.secondary`, padding → `AtonDimens`।
- `AtonCardSkeleton`: `surface`, `surfaceContainerHigh`→`surface.surfaceHigh`, `surfaceVariant`→
  `surface.surfaceVariant`, padding/gap → `AtonDimens.lg/sm`।

**5b — `SessionsScreen.kt` + `ProjectsScreen.kt`:** `LocalAtonColors` import → `LocalAtonTokens`;
৭টি `atonColors.*` সরাসরি token-এ: `success`→`status.success` (৪), `warningContainer`→`status.warningContainer`,
`warning`→`status.warning` (3), `bannerTealContainer`→`status.infoContainer`, `bannerTealContent`→
`status.onInfoContainer` (3), `mutedText`→`text.muted` (4), `isDark`→`isDark`। 두 개 `val themeTokens`
(`SessionsScreen` L123 main + L1015 `SessionCard`; `ProjectsScreen` L638 `WorkspaceSummaryCard` + L699
`RecentProjectChipCard`)।

**5c — `SettingsScreen.kt` + `BrowserScreen.kt` + `SettingsAppScreen.kt`:** `subtleBorder`→`line.border` (2),
`mutedText`→`text.muted` (2); `BrowserScreen` console `WARNING` রঙ `tertiary` → **`status.warning`**
(accent-এর gold-amber থেকে আলাদা অরেঞ্জ-লাল — STEP4_PLAN §B2 ও 4-ACCENT-এর সিদ্ধান্তের সাথে সামঞ্জস্যপূর্ণ),
console panel background `surfaceVariant`→`surface.surfaceVariant`; `SettingsAppScreen` top bar/Scaffold
`background`→`surface.background`।

**যাচাই:** ৬ ফাইলেই `grep -c 'Color(0x'` = **0**; `grep -c atonColors` = **0** সবগুলিতে;
`diagnostics` ৬ ফাইলেই OK; টেস্ট **231 অটুট** (এই ফাইলগুলোর কোনো টেস্ট নেই — `SettingsRegistryTest` শুধু
registry ডেটা পড়ে, UI নয়)। **বাগ ধরা পড়েছে স্বয়ং:** `BrowserScreen`-এ প্রথমে `BrowserScreen()`-এ একটা
অব্যবহৃত `val themeTokens` যোগ হয়েছিল ও import ভুল জায়গায় (androidx-এর মাঝে) ছিল → দুটোই ঠিক করা হয়েছে
(সেই `themeTokens` সরানো, import `com.atoncode` ব্লকে)।

### S4-E6a ✅ `618348aa` (CI পরের টার্নে) — cards + settings on tokens

- `core/ui/components/AtonCards.kt` (31,509 B), `feature/settings/SettingsExtrasComponents.kt` (81,962 B),
  `feature/settings/cards/AiCards.kt` (32,936 B) — `LocalAtonColors` import → `LocalAtonTokens`,
  `val atonColors = LocalAtonColors.current` → `val themeTokens = LocalAtonTokens.current`।
- identity map (দৃশ্যমান রঙ অপরিবর্তিত): `success`→`status.success` (+`Container`), `warning`→`status.warning`
  (+`Container`), `infoContainer`/`infoAccent`→`status.infoContainer`/`status.info` (+`bannerTeal*`),
  `planContainer`/`planAccent`→`status.planContainer`/`status.plan`, `mutedText`→`text.muted`,
  `codeSurface`→`code.background`, `subtleBorder`→`line.border`, `isDark`→`isDark`।
- `AtonCards.kt`-এর ১৬টি `Color(0x…)` (প্রোভাইডার ব্র্যান্ড ব্র্যান্ড-কালার) **অপরিবর্তিত** — allow-listed।
- **যাচাই:** তিন ফাইলেই `grep -c LocalAtonColors` = **0**, `atonColors` = **0**, `AtonSemanticColors` = **0**;
  `LocalAtonTokens` import ঠিক লাইনে; `diagnostics` তিনটিতেই OK; `Color(0x` কেবল `AtonCards`-এ (16)।
  টেস্ট **231 অটুট**। push: `put_files` 3 ফাইল, `bytes_committed` 146,543।
- **পরের পার্ট:** 6b — `feature/github/*` (৫) + `feature/providers/*` (৫)।

### S4-E6b ✅ `4f5e9bd1` (CI পরের টার্নে) — github + providers on tokens

- ১০ ফাইল, `bytes_committed` 227,158, tree `e7fdf880`। `feature/github/` (৫) + `feature/providers/` (৫)।
- `LocalAtonColors.current.X` inline → `LocalAtonTokens.current.<token>`; `val atonColors`/`val semantic` →
  `val themeTokens = LocalAtonTokens.current` (ApprovalDialog, ProviderKeyComponents)।
- identity map: `codeSurface`→`code.background`, `subtleBorder`→`line.border`, `success`/`+Container`→
  `status.success`/`+Container`, `warning`/`+Container`→`status.warning`/`+Container`।
- `ProviderSettingsComponents.kt`-এর import শুধু ব্যবহারহীন ছিল → লাইনটি সরানো (`LocalAtonTokens.current`
  ব্যবহার নেই)।
- **যাচাই:** ১০ ফাইলেই `LocalAtonColors`/`atonColors`/`semantic.`/`AtonSemanticColors` = 0;
  double-replacement guard (`status.status` ইত্যাদি) = 0; `Color(0x` = 0; `diagnostics` ১০/১০ OK।
  টেস্ট **231 অটুট**।
- **পরের পার্ট:** 6c — chat ডায়ালগ ও বাকি নন-এডিটর: `MarkdownRenderer`, `ChooseModelBottomSheet`,
  `ApprovalDiffDialog`, `SessionDialogs`, `CodeBlockRenderer`, `BackgroundWorkDialog`, `StorageScreen`।

**CI পাওয়া (এই টার্নে):** 6a `618348aa` → CI **#127 success** `49561949139`;
6b `4f5e9bd1` → CI **#128 `failure`** `49562465672` — কারণ **পরিবেশগত flake**, কোড নয়:
`ExampleRobolectricTest > classMethod FAILED` → `AssertionError: Failed to fetch maven artifact
org.robolectric:android-all-instrumented:16-robolectric-13921718-i7` (Robolectric runtime jar
ডাউনলোড ব্যর্থ, `.github` annotations #452–#461)। `:app:testDebugUnitTest` FAILED → বাকি ধাপ skipped।
**প্রমাণ কোড অক্ষত:** remote `main` (HEAD `d140cc91`) থেকে 6b-র ফাইল blob decode করে byte-diff = **০**
(`GitHubFileScreens.kt` 17,828 B, `LocalAtonColors`=0, `LocalAtonTokens`=3, double-replace=0;
`AddProviderScreen.kt` 29,057 B / `LocalAtonTokens`=8; `GitHubApprovalDialog.kt` 6,532 B / 2)।
**ব্যবস্থা:** failed job **rerun-failed-jobs** (201) চালু করা হয়েছে; ফাইল অপরিবর্তিত — কোনো fix push নয়
(এটি 6a-তে #127-এ একই কোড দিয়েই সবুজ হয়েছিল)।

### S4-E6c ✅ `d140cc91` (CI #129 `49562823416`, push-কালে in_progress) — chat ডায়ালগ + বাকি নন-এডিটর

- ৭ ফাইল, `bytes_committed` 149,816, tree `f4370ff1`।
- `MarkdownRenderer` (subtleBorder→line.border, ৩), `ChooseModelBottomSheet`
  (+infoContainer→status.infoContainer), `ApprovalDiffDialog` (warning/-Container→status.*, success,
  planAccent→status.plan, codeSurface→code.background, subtleBorder→line.border),
  `SessionDialogs` (infoContainer→status.infoContainer, ৪), `CodeBlockRenderer` (isDark/codeSurface/
  subtleBorder/success), `BackgroundWorkDialog` (success, ২), `StorageScreen` (warningContainer, codeSurface)।
- **যাচাই:** ৭ ফাইলেই `LocalAtonColors`=0, `atonColors`=0, double-replace=0, `Color(0x`=0;
  `val themeTokens = LocalAtonTokens.current` decl (ApprovalDiffDialog 3, SessionDialogs 4, MarkdownRenderer 2
  — সবেই আলাদা ফাংশন); `diagnostics` ৭/৭ OK। টেস্ট **231 অটুট**।
- **CI:** #129 `49562823416` **success**।

### S4-E6d ✅ `383788f0` (CI #130 `49565246105`) — cleanup: alias + legacy consts + temp file

- `core/ui/theme/Theme.kt` (`AtonSpacing` deprecated alias + doc-comment সরানো; ২৩৭ → ২২৪ লাইন)।
- `core/ui/theme/Color.kt` **ডিলিট** — ৩৪টি legacy const (`AtonDarkBackground`, `AtonPrimaryBlue`,
  `AtonTealBanner*`, `AtonSuccess`, ইত্যাদি)। **প্রমাণ:** `grep -rho 'Aton[A-Za-z0-9_]*'` করে
  identifier-level count নিয়ে প্রতিটির `total=1` (শুধু নিজের declaration) ⇒ external = **0**;
  `grep -rn 'Color\.kt'` → শুধু `ThemeGuardTest`-এর allow-list (সেটাও সরানো)।
- `app/src/test/java/com/example/ThemeGuardTest.kt` — `"core/ui/theme/Color.kt" to "legacy palette constants"`
  entry সরানো (allow-list **১০ → ৯**)। বাকি ৯টি অপরিবর্তিত (`IdeColors`, `ThemeSeed`, `ThemeDerive`,
  `Contrast`, `FileTypeIcon`, `AtonCards`, `ProjectTreeComponents`, `SyntaxHighlighter`)।
  **`ThemeGuardTest` কখনো ডিলিট করা হবে না** (user নিয়ম) — শুধু entry কমানো।
- `app/src/main/java/com/atoncode/app/decl.tmp` ডিলিট — লক্ষ্য: **repo-তে tracked ছিলই না** (`.gitignore`),
  তাই Git Database tree-তে entry নেই; lokal থেকে মুছে ফেলা হয়েছে।
- **যাচাই:** `AtonSpacing`/`Color.kt`/`Aton*` const refs = ০ (৮টি আলাদা grep); `Theme.kt` AtonDimens
  অটুট; `ThemeGuardTest` ৯ entry; `diagnostics` ২/২ OK। টেস্ট **231 অটুট** (Color.kt-র কোনো টেস্ট ছিল না)।
- **push:** Git Database API (blob ×২ + tree with `sha:` delete → commit `383788f0` → refs PATCH 200)।

### DEFERRED TO STEP 7 — `LocalAtonColors` compat-এর শেষ ব্যবহারকারী

Step 7-এর editor rebuild **প্রতিস্থাপন** করবে বলে এই ফাইলগুলো এখনই token-এ নামানো হয়নি
(compat view অটুট থাকবে, `LocalAtonColors`/`AtonSemanticColors` ডিলিট **Step 7-এর শেষে**):
`feature/editor/CodeEditorView.kt`, `ProjectEditorChrome.kt`, `ProjectSubScreens.kt`,
`core/ui/theme/IdeColors.kt`, এবং যেকোনো `IdeWorkspace*` / `IdeBottomPanel*` / `IdeStartPage.kt` /
`IdeWorkspaceBars.kt` (STEP 7 লিখবে/মুছবে)। **Step 7 checklist-এ যোগ করো:** editor rebuild শেষ হলে
`LocalAtonColors`/`AtonSemanticColors`/`semanticFrom` সরানো এবং `Theme.kt`-এর doc-comment হালনাগাদ।


**ক্রম:** ① CI check `f0b60f4c` (4-LOGO-b, #119) → ② **Part 3** (`feature/chat/ChatComposer.kt`, 579 líne)।
**প্রত্যাশা:** pill আকারের input bar, multiline, `+` attach, model chip, Plan/Act toggle,
send/stop, `imePadding()` — STEP4_PLAN.md §B4 part 3 অনুযায়ী।

### পার্ট 2-এর জন্য প্রস্তুত checklist (এখনো করা হয়নি)

1. **বাংলা fallback:** `InterFontFamily` ও `JetBrainsMonoFontFamily` (Type.kt) শুধু নিজের `.ttf` দেয়;
   Compose-এ bundled font-এ গ্লিফ না থাকলে **সিস্টেম fallback** হয় — তবে `MarkdownRenderer.kt:343` ও
   `ApprovalDiffDialog.kt:452` সরাসরি `JetBrainsMonoFontFamily` দেয়, তাই কোড ব্লকে বাংলা এলে
   খালি বক্স দেখাতে পারে। যাচাই + প্রয়োজনে fallback chain।
2. **dark theme + font scale 1.3:** চ্যাট স্ক্রিনে লাইন-হাইট/ট্রাঙ্কেশন যাচাই (ডিভাইসে দেখতে হবে;
   কোডে `maxLines`/`TextOverflow` কোথায় কী আছে তা পড়ে যাচাই করা যাবে)।

## (পুরনো) STEP 4 part 1a নোট

### (পুরনো) STEP 4 plan — **`PLAN_PENDING` থেকে approve হয়েছে**
Phase A–D লেখা হয়েছে: **`memories/atoncode/STEP4_PLAN.md`** (analyze · plan · risks · 3 প্রশ্ন)।
সংক্ষেপ: টোকেন *সিস্টেম* আগেই শক্ত (`AtonTokens`/`ThemeDerive`, ১০ গ্রুপ); দরকার শুধু
(১) নতুন calm teal প্যালেট (প্রার্থী **A**: light `#2F6F6A` / dark `#5FB8AE`, text-on-accent
5.83 / 8.33 — JS-যাচাইকৃত), (২) স্ক্রিনে টোকেন প্রয়োগ, (৩) Material You (ডিফল্ট **off**,
শুধু Android 12+), (৪) পুরনো নাম/compat পরিষ্কার।
**৬টি পার্ট, প্রতিটি আলাদা compile করে:** 1a tokens+themes · 1b Material You · 2 chat ·
3 input bar · 4 drawer · 5 অন্য স্ক্রিন · 6 leftovers।
**বর্তমানে থামা — ব্যবহারকারীর "continue"-র অপেক্ষায়; approve হলে পার্ট 1a থেকে শুরু হবে।**
⚠️ STEP 4-এর "Done when": প্রতিটি স্ক্রিন টোকেন ব্যবহার করবে, দুই থিমে কনট্রাস্ট পাস,
প্রতিটি স্ক্রিনের বর্ণনা মেমোরিতে সংরক্ষিত, CI green।
Do **not** touch `targetSdk` (28), settings `Keys` entries, the Room DB version, the
Browser, or the `aton-code-debug-apk` artifact name। `ThemeGuardTest` green থাকবে
(allow-list-এর বাইরে নতুন `Color(0x…)` নয়)।

## FUTURE / DEFERRED (do not lose these)
- **re-run button: restore in Step 6 using the safe shell path** — the per-command
  "Re-run" button (`rerun_command_*` testTags, `onRerunCommand` chain,
  `SessionDetailViewModel.rerunShellCommand`) was deleted in S2-E7c2 together with its
  only implementation (`TerminalEngine.executeCommand`). Step 6 must bring it back on top
  of the surviving `run_command` path (`core/agent/WorkspaceAndShellTools.kt`,
  `/system/bin/sh -c` via `ProcessBuilder`, 64 KB cap, 5–300 s timeout, Plan-mode block).
  **Never** re-introduce `core/terminal` for it.
- **local git commit/stage** (phone shell has no `git`): `stageAndCommitLocalGit` /
  `stageAndCommitSelectedGit` were stubs and are gone as of S2-E7c2. Restore only in
  STEP 8 with the rebuilt Git panel. GitHub commit+push is already live and API-only
  (`GitHubCommitManager.pushWorkspaceChangesToGitHub` → `commitAndPushMultiFile`).

## S2-E8 details (2026-12-15) — `6f037ded`, CI `49474548745` ✅ (run #111, 11/11 green, APK 23.95 MB)

**v2 STEP 3 complete: the app is now `com.atoncode.app` end to end.**

| # | File | Change |
|---|---|---|
| 1 | `app/build.gradle.kts` | `namespace` `com.example` → `com.atoncode.app` (L13); `applicationId` `aton.codes` → `com.atoncode.app` (L17). Nothing else touched (targetSdk stays 28, signing configs unchanged). |
| 2 | `app/src/main/java/com/example/MainActivity.kt` | **Deleted** (old package). |
| 3 | `app/src/main/java/com/atoncode/app/MainActivity.kt` | **New** — same behaviour, `package com.atoncode.app`; the redundant self-imports (`com.atoncode.app.AtonCodeApplication`) dropped; `com.atoncode.app.AppContainer` used unqualified. |
| 4 | `app/src/main/AndroidManifest.xml` | `android:name="com.example.MainActivity"` → `com.atoncode.app.MainActivity`. FileProvider authority is still `${applicationId}.fileprovider`, so it follows automatically. |
| 5 | 5 main files | `import com.example.R` → `com.atoncode.app.R` in `BackgroundWorkDialog`, `NewSessionDialog`, `SessionsScreen`, `Type.kt`, `AgentBackgroundNotificationHelper` (which also got `com.example.MainActivity` → `com.atoncode.app.MainActivity`). |
| 6 | `ChatMessageItem.kt` | `import com.example.BuildConfig` → `com.atoncode.app.BuildConfig`. |
| 7 | `test/.../ExampleRobolectricTest.kt` | added `import com.atoncode.app.R` (uses `R.string.app_name`). |
| 8 | `androidTest/.../ExampleInstrumentedTest.kt` | added `import com.atoncode.app.BuildConfig` (asserts `BuildConfig.APPLICATION_ID == packageName`). |

**Verification:** `grep -rn 'aton.codes'` over `AtonCode/` (excluding `build/`, `.git`) = **0 hits**;
`com.example` survives only as `package com.example` in the 40 test declarations (they are just
test package names, unrelated to the app id) and in `ProjectWorkspaceManager`'s generated
scaffold template (`com.example.app`) which is intentionally generic sample text.

**Deliberately unchanged:** Room DB file `aton_code.db`, DataStore `aton_preferences`,
`schemas/com.atoncode.app.core.database.AtonDatabase/` (already correct), signing configs,
CI artifact `aton-code-debug-apk`, `targetSdk` 28.

⚠️ **User-facing consequence (recorded in DECISIONS §S2-E8):** the new `applicationId` is a
**new app** on the phone. An existing `aton.codes` install keeps its own settings, API keys and
chats — nothing migrates. Providers/keys can be carried over with the **already-shipped**
Settings → providers backup export/import (`buildProvidersBackupJson` /
`importProvidersBackupJsonWithSummary`, with or without keys); chats and projects do not.

## S2-E7d details (2026-12-15) — `aa9dde40`, CI `49466045049` ✅ (run #110, 11/11 green, APK 23.95 MB)

`core/terminal` (13 files) and the 7 `terminal_*` agent tools are **gone**. `run_command` +
`core/command` survive untouched.

| # | File | Change |
|---|---|---|
| 1 | `core/command/CommandRiskClassifier.kt` | **Gain:** `isAlwaysAllowPermitted(classification)` moved here from the deleted `TerminalPermissionManager` (it only reads `CommandClassification`). |
| 2 | `test/.../Phase6CommandSafetyTest.kt` | **New**, 6 `@Test`: hoisted *verbatim* test 03 / 06 / 06b (only `TerminalPermissionManager.` → `CommandRiskClassifier.`) + 3 new for `OutputSanitizer` (ANSI strip, CR/CRLF normalise, secret redaction) and `TerminalSecretRedactor`. |
| 3 | `core/agent/AgentToolRegistry.kt` | `TerminalEngine` import, `terminalEngine` ctor param and `createTerminalTools` branch removed; KDoc rewritten. **Counts: 15 inspection + 7 mutation + 4 workspace/shell = 26** with `includeWorkspaceShellTools = true`, **22** without (was 29 with an engine). |
| 4 | `core/agent/AgentToolExecutor.kt` | Dead `terminalApprovalRequester` bridge branch removed; `TerminalApprovalRequest` / `TerminalApprovalDecision` / `CommandRiskLevel` imports dropped; `var effectiveContext` → `val`; KDoc mentions of `TerminalPermissionManager` dropped. |
| 5 | `core/agent/AgentModels.kt` | `terminalApprovalRequester` field + both `core.command.TerminalApproval*` imports removed. |
| 6 | `core/agent/AgentPromptBuilder.kt` | 4 AI-facing lines said `run_command` **or** `terminal_run_command` → now `run_command` only. |
| 7 | `data/repository/AtonRepository.kt` | 9 `core.terminal` imports, `TerminalHistoryEntity` import, ctor params `appFilesDir` / `appCacheDir` / `terminalBackend` / `terminalConfigProvider`, the whole `terminalHistoryStore … terminalEngine` block and the `terminalHistory` / `clearTerminalHistory` / `deleteTerminalSessionHistory` passthroughs removed (`java.io.File` kept — still used 20×). |
| 8 | `AtonCodeApplication.kt` | `TerminalEngineConfig` import, `terminalConfigProvider` prefs block, `appFilesDir`/`appCacheDir` args, `kotlinx.coroutines.flow.first` import removed. |
| 9 | `feature/chat/ChatToolGrouping.kt` | `terminal_run_command` **kept** in `isCommandExecutionTool` + comment: old rows must still render as command cards. |
| 10 | `core/ui/theme/AtonTokens.kt` | KDoc no longer links the deleted `TerminalAnsiParser`; `AtonTerminalColors` unchanged. |
| 11 | `feature/settings/SettingsViewModel.kt` | Comment only — the 6 `setTerminal*` setters stay (decision S2-2). |
| 12 | `test/.../ThemeGuardTest.kt` | `core/terminal/TerminalAnsiParser.kt` allow-list entry removed. |
| 13 | `test/.../SessionDetailSafetyAndCrashFixTest.kt` | `appFilesDir` / `appCacheDir` named args dropped from the `AtonRepository(...)` call. |
| — | **Deleted** | `core/terminal/` 13 files, `core/agent/AgentTerminalTools.kt` (7 tools), `test/.../Phase6TerminalEngineTest.kt` (15 `@Test`). |

**Test delta: 224 → 215** (−15 deleted `Phase6TerminalEngineTest`, +6 new `Phase6CommandSafetyTest`).
CI running total: **215** (#111 green). *(The earlier note said “239 → 230”, a +15 mis-add
from S2-E6d; the true chain is 275 → 281 (E3) → 267 (E6c) → 220 (E6d) → 224 (E7c2) → 215 (E7d).
See ERRORS #28.)*

**Kept on purpose:** `terminal_*` preference keys + `UiPreferences` fields + setters (S2-2);
`terminal_history` table, `TerminalHistoryEntity`, `TerminalExecutionStatus`, `TerminalHistoryDao`,
`SessionDetailSafetyAndCrashFixTest`'s DAO stub (Room version unchanged);
`AgentRunManager`'s history-tolerance name set (only filters live events, never shown to the AI);
`AtonChatComponents` L1216 `terminal_run_command -> Ran command`; `WorkspaceAndShellTools.kt`
and `OutputSanitizer` untouched.

## S2-E7c2 details (2026-12-15) — `36f3242e`, CI `49456293797` ✅ (run #109, 11/11 green, APK 24.1 MB)

| # | File | Change |
|---|---|---|
| 1 | `core/agent/AgentRunManager.kt` | `terminalEngine: TerminalEngine? = null` param removed; registry now `AgentToolRegistry(includeWorkspaceShellTools = true)`; `terminalEngine?.stopProcessesForAgentSession(sessionId)` removed from `stopAgent`; `TerminalEngine` import dropped. |
| 2 | `data/repository/AtonRepository.kt` | `terminalEngine = terminalEngine,` named arg removed from the `AgentRunManager(...)` call. **L136 `val terminalEngine: TerminalEngine` intentionally kept until E7d.** |
| 3 | `feature/chat/SessionDetailViewModel.kt` | `rerunShellCommand()` (KDoc + body) deleted — the last `repository.terminalEngine.executeCommand` caller; `TerminalApprovalDecision` import dropped; `CancellationException` kept (13 other uses). |
| 4 | `feature/chat/SessionDetailScreen.kt` | two `onRerunShellCommand = viewModel::rerunShellCommand,` args removed (message row + orphaned-tools group). |
| 5 | `feature/chat/ChatMessageItem.kt` | `onRerunShellCommand` param + 2 pass-throughs removed. |
| 6 | `core/ui/components/AtonChatComponents.kt` | `onRerunShellCommand` + every `onRerunCommand` param/pass removed from `GroupedToolExecutionsBlock`, `ToolGroupSegmentView`, `CommandExecutionCard`, `ToolExecutionCard`; **both "Re-run" buttons deleted** (`testTag("rerun_command_…")`, `Icons.Rounded.Refresh` block); unused `val workingDir` dropped. **Kept:** `isCommandExecutionTool` (still used at L735 for `shellCommandInfo`) and `parseShellCommandArguments` (L422). |
| 7 | `feature/projects/ProjectsViewModel.kt` | `stageAndCommitLocalGit` + `stageAndCommitSelectedGit` deleted (both were stubs printing "Local git commit is unavailable…"). `commitAndPushGit` / `pushGitHubSyncChanges` untouched. |
| 8 | `feature/projects/IdeWorkspaceScreen.kt` | 2 named args removed. |
| 9 | `feature/projects/IdeWorkspaceBars.kt` | 2 params + 2 named args removed (`onStageAndCommitLocal`, `onStageAndCommitSelected`). |
| 10 | `feature/projects/IdeBottomPanels.kt` | 2 params removed from `GitToolWindowContent`; hint text "Install git in the device shell to commit locally, or use Commit & Push for GitHub." → "Connect this project to GitHub to commit and push."; comment updated. |
| 11 | **test** `ChatUnknownToolNameTest.kt` (new) | 4 `@Test`, pure JVM: removed `terminal_*` rows still partition into a `ToolGroupSegment` with stored names intact; stored `terminal_run_command` rows keep their `CommandSegment`; unknown names are neither command nor question; malformed/blank JSON + control chars never throw. |

**Test count: 220 → 224 (+4; 0 tests deleted).**
UI buttons/actions that disappear in E7c2: **only the per-command "Re-run" button**
(compact `CommandExecutionCard` + full `ToolExecutionCard` variants). The local
"Stage & Commit" button was already gone in S2-E6; this part only removed its dead
backing functions. No other button, tab, dialog or menu changed.

Verified locally: `diagnostics` OK on all 10 main files + the new test; 0 hits for
`stageAndCommit*`, `onStageAndCommit*`, `rerunShellCommand`, `onRerunShellCommand`,
`onRerunCommand`, `rerun_command`, `onRerun`, `Local git commit is unavailable`,
`Install git in the device shell`; `terminalEngine` left only at `AtonRepository.kt:136`.
All 11 pushed blobs sample-verified byte-identical (remote `size` == local bytes).

## S2-E7c1 details (2026-12-14) — `3fac39ce` ❌ CI `49298770174` → fix `37dccd96` ✅ CI `49306916473`

IDE bottom-panel **TERMINAL** tab permanently removed (Step 7 will remove these panels anyway).
`IdeBottomPanelTabs.parse` fallback **kept** so a stored `TERMINAL` cannot crash.

| file | change |
|---|---|
| `IdeWorkspaceBars.kt` | enum `TERMINAL` removed, `tool_bar_terminal` item, `TerminalToolWindowContent` branch (13 params), `onOpenInTerminal` param + named arg, unused `Icons.Rounded.Terminal`/`Stop` imports |
| `IdeBottomPanels.kt` | 1235→752: `TerminalToolWindowContent` + `IdeTerminalApprovalDialog` deleted; `GitToolWindowContent` lost `onOpenInTerminal` + local-commit button; 32 dead imports removed; **missing final `}` restored twice** |
| `IdeWorkspaceScreen.kt` | `initialTerminalDir`, `rail_terminal_button`, 13 callbacks, approval dialog; `openTerminalIn`→`openInFilesApp`; action id `open_terminal`→`open_project_files` |
| `ProjectsViewModel.kt` | 3625→~3400: terminal UiState/job/cursor/deferred + 10 actions + dead `requestTerminalApprovalFromUser` (rejected-only bridge) + **2 stale `initializeIdeTerminalSession` calls** + `TerminalEvent`/`ShellQuoting`/`TerminalApproval*` imports |
| `ProjectTreeComponents.kt` | duplicate "Open in Terminal" menu item + `TreeNodeMenuActions.onOpenInTerminal` |
| `ProjectOperationDialogs.kt` | `EntryContextBottomSheet` "Open in terminal" row + param |
| `ProjectSubScreens.kt` | "Open in terminal here" → `onOpenExplorer` (drop-in duplicate of "Browse Files"; the added duplicate button was removed again) |
| `Routes.kt`, `AtonNavHost.kt`, `ProjectBrowserScreen.kt`, `ProjectsScreen.kt` | `initialTerminalDir` gone; `onOpenTerminal`→`onOpenProjectFiles(projectId)` |
| **deleted** | `feature/terminal/TerminalCommandInput.kt`, `feature/terminal/TerminalApprovalDialog.kt` — both fully orphaned (`grep` 0 callers) |
| `IdeBottomPanelTabsTest.kt` | rewritten (4 tests): `parse("TERMINAL")==null`, fallback, trim, case-sensitivity |

Proof greps (main+test = 0): `IdeBottomToolTab.TERMINAL`, `tool_bar_terminal`, `TerminalToolWindowContent`,
`IdeTerminalApprovalDialog`, `terminalSnapshot`, `ideTerminal`, `initialTerminalDir`, `openTerminalIn`,
`onOpenTerminal`, `rail_terminal_button`, `hasPosixGitBinary`, `project_info_open_terminal`.
Kept: `ProjectTreeComponents.kt` `Icons.Rounded.Terminal` (file-type icon for `SCRIPT`), `core/terminal/*` (E7d),
`ThemeGuardTest` allow-list path `core/terminal/TerminalAnsiParser.kt`.
`diagnostics`: 12 files OK. `grep -oE '^import …'` unused-import sweep: no new dead imports left.

**CI ❌ `49298770174`** — my import sweep deleted `androidx.compose.runtime.getValue`/`setValue` from
`IdeBottomPanels.kt` (they only appear as `by` delegate operators, so a text-count grep scored them "unused").
9 compile errors followed: `Property delegate must have a 'getValue(...)' method` ×2 pairs, `Type
'MutableState<…>' has no method 'setValue(...)'`, plus cascades `'when' must be exhaustive` (L108/L112) and
`Function invocation 'size(...)' expected` (L496). **Fix `37dccd96`** re-added the two imports; CI green.
See ERRORS #22. Standing rule: never prune `getValue`/`setValue`/`provideDelegate`/Compose-runtime
operator imports on a text-count basis.

### E6a done (2026-12-13) — pushed `ff678728`, fix `a08e6e65` ✅ CI `49102919745`
- First attempt `ff678728` ❌ CI `49095719291`: `AtonNavHost.kt` compile error — my sed also stripped
  the comma after `container.preferencesRepository,` in 9 unrelated factory calls (`ProjectsViewModel`,
  `ProjectInfoViewModel`, `StorageViewModel`, `SessionDetailViewModel`, `ModelsViewModel`, …) →
  `Syntax error: Expecting an element` / `Unresolved reference 'container'`.
- Fix `a08e6e65`: restored `AtonNavHost.kt` to HEAD and removed only the 3 Linux/prefix/nativeLibDir
  args in the 4 `SettingsViewModel.Factory(...)` calls; `diagnostics` OK; CI `49102919745` **SUCCESS**.
- **Lessons:** (1) never bulk-edit commas with sed in a file of shared factory calls — restore the file
  and re-apply a precise regex; (2) prefer `edit` tool exact-string for such surgical removals.- `SettingsScreen.kt`: removed `DisposableEffect`/`Lifecycle`/`LifecycleEventObserver`/`LocalLifecycleOwner`
  imports + `lifecycleOwner`; removed `LaunchedEffect(Unit){refreshLinuxEnvironment()}` +
  `DisposableEffect(lifecycleOwner){ ON_RESUME }` block; removed the Linux status strip tile
  (`settings_strip_linux`) from the status strip (GitHub/providers tiles + `atonColors` remain);
  empty-search subtitle → "Try another keyword like providers, GitHub, or language."
- `SettingsViewModel.kt`: removed `SettingsUiState.linuxEnvironment`; constructor → `(repository, preferencesRepository)`;
  removed `linuxDiagnostics`/`linuxStateFlow` + the nested combine wrapper (outer combine keeps
  `configFlows, toolFlows, phase7RuntimeFlows, extraMetaFlow, repository.workspaceStorageStatus`);
  deleted the whole "Bundled Linux environment" + "Native Termux prefix" blocks (9 functions);
  deleted imports `NativePtyProbe`, `PrefixManager`, `PtyEnvironment`; `Factory` → `(repository, preferencesRepository)` + its `create`.
- `AtonNavHost.kt`: the 4 `SettingsViewModel.Factory(...)` calls now pass only
  `container.repository, container.preferencesRepository` (Linux/prefix/nativeLibDir args removed).
- Proof greps (main=0 test=0): `nativePrefixInstalled`, `refreshLinuxEnvironment`, `linuxDiagnostics`,
  `nativePtyAvailable`, `runNativePtyProbe`, `installNativePrefix`, `settings_strip_linux`.
  Remaining hits (main only, deleted in later parts): `linuxEnvironment`/`prefixManager`/`nativeLibDir`
  (AtonCodeApplication unless E6b), `PtyEnvironment`/`NativePtyProbe` (core/shell, E6d).
- `diagnostics` OK on the 3 edited files.
- Push tooling notes: the sandboxed `execute` JS parser rejects `for...of`, arrow functions and `let`
  (use `var` + indexed `for`); shell chunks must end with a sentinel because the shell tool appends
  `[exit code: 0]` to output without a trailing newline (it corrupts base64) — see ERRORS.

### E6b done (2026-12-13) — pushed `dd5eff71`
- `AtonCodeApplication.kt` (`AppContainer`, 92 lines, was 167): removed `linuxEnvironment`
  (`LinuxEnvironmentManager` + assets/caBundle openers), `prefixManager`, `resolveNativeLibDir()`,
  `nativeLibDirPath`, `nativePtyBackend`, `prootBackend`, `SelectingTerminalBackend` getter;
  `AtonRepository(...)` no longer passes `terminalBackend`; `onCreate` no longer calls
  `container.linuxEnvironment.refresh()`.
- **What runs at app start now (the list requested):**
  1. `AppContainer` init — `voiceCompletionFlag` collector on `preferencesFlow` (**kept**).
  2. `AtonDatabase.getInstance` / `SecureKeyStore` / `ProjectFileManager` / `UserPreferencesRepository`
     (**kept** — DB + prefs are needed by every screen).
  3. `StreamingHttpClient`, `ProviderAdapterRegistry`, `ApiKeySelectionManager`,
     `AndroidBackgroundPlatformBridge` (**kept** — chat + background runs).
  4. `AtonRepository(...)` construction: Room stores, chat repo, terminal engine
     (`AndroidShellBackend` default), skills/commands/MCP/web-search, background coordinator (**kept**).
  5. `onCreate` coroutine: `AtonDatabase.seedDefaults`, `refreshWorkspaceStorageStatus`,
     `reconcileInterruptedOnStartup`, `mcpServerManager.refreshToolIndex` (**kept**).
  - **Removed from start-up:** the `LinuxEnvironmentManager` construction (rootfs stage/disk-usage
    probe over `applicationInfo.nativeLibraryDir` + asset openers) and
    `container.linuxEnvironment.refresh()` — both belong to the retired PRoot runtime.
    `PrefixManager`/`NativePtyTerminalBackend` were also constructed eagerly at start; they are now
    gone too (E6d deletes the classes themselves).
- `AtonRepository.kt`: no changes to its signature — `terminalBackend: TerminalBackend =
  AndroidShellBackend()` and `terminalConfigProvider` stay (the test injects `FakeTerminalBackend`,
  and `TerminalEngine` keeps the injectable `backend` param for the same reason).
- `TerminalEngine.kt`: backend-selection logic was never inside the engine (it lived in
  `AppContainer.terminalBackend`); only the KDoc was clarified — the engine builds on
  `AndroidShellBackend` by default and does no selection. `TerminalEngine`/`TerminalEngineConfig`
  **kept** per the user rule.
- Proof greps (main=0, test=0): `linuxEnvironment`, `prootBackend`, `nativePtyBackend`,
  `container.prefixManager`, `container.nativeLibDirPath`, `container.terminalBackend`.
  Remaining hits are only the classes themselves (`core/linux/*`, `core/terminal/ProotTerminalBackend.kt`,
  `core/shell/*`) → E6c/E6d.
- `diagnostics` OK on all 3 files. All `container.*` / `appContainer.*` member accesses enumerated and
  verified (`repository`, `preferencesRepository`, `database`, `projectFileManager`,
  `backgroundExecutionCoordinator`).

### E6c done (2026-12-13) — pushed `c2b498a4`
- **Deleted (6 files):** `core/linux/LinuxEnvironmentManager.kt`, `LinuxEnvironmentRunner.kt`,
  `ProotCommandBuilder.kt`, `RootfsExtractor.kt` (the whole `core/linux` package),
  `core/terminal/ProotTerminalBackend.kt`, and `test/java/com/example/LinuxEnvironmentTests.kt`.
- **Deleted test file rationale (user rule e):** `LinuxEnvironmentTests.kt` (14 tests) covers **only
  removed code** — `RootfsExtractor`, `ProotCommandBuilder`, `LinuxPaths`, `BindMount`,
  `RootfsProgress`. No surviving class was tested there, so nothing had to be moved.
- **Text/comment fixes (all were now-false claims):** `core/shell/Contracts.kt` KDoc (no more
  "PRoot one"), `core/shell/PrefixProvisioner.kt` ("Same reasoning as RootfsExtractor"),
  `ProjectsViewModel.kt` ×2 status strings ("built-in Debian shell" → "device shell"),
  `IdeBottomPanels.kt` git hint text, `AgentPromptBuilder.kt` system-prompt line (Debian/PRoot/apt →
  platform `/system/bin/sh` via `ProcessBuilder`), `SettingsRegistry.kt` `system.diagnostics` summary.
- Proof greps all 0 in main+test: `core.linux`, `LinuxEnvironmentManager`, `LinuxEnvironmentRunner`,
  `ProotCommandBuilder`, `RootfsExtractor`, `ProotTerminalBackend`, `BindMount`, `ProotInvocation`,
  `LinuxPaths`, `LinuxBootstrap`, `LinuxEnvironmentState`, `LinuxInstallStage`, `LinuxExecResult`,
  `RootfsProgress`, `LinuxEnvironmentTests`, `Debian`.
- `commons-compress` is still needed (`PrefixProvisioner`, `BootstrapAssetVerifier`, `ShellCoreTest`)
  → Gradle dep removal stays in **E6e**.
- `diagnostics` OK on all 6 edited files.

### E6d done (2026-12-13) — pushed `2de5b3dd`
- **Deleted 15 main files in `core/shell`** (all Termux/PTY runtime): `AtonApiBridge`, `AtonApiReceiver`,
  `BootstrapAssetVerifier`, `BootstrapResolver`, `Contracts`, `LocalPtySession`, `NativePtyProbe`,
  `NativePtyTerminalBackend`, `PrefixManager`, `PrefixProvisioner`, `PtyShell`,
  `SelectingTerminalBackend`, `ShellSessionCommands`, `ShellSetupPlanner`, `TermuxRelocation`.
  `core/shell` now contains **only** `TerminalExtraKeys.kt` (+ `TerminalKey`, `KeyModifier`, which it
  declares) — exactly per the user rule "TerminalExtraKeys stays in core/shell until E7".
- **Deleted 4 test files** with their coverage stated (user rule e):
  - `ShellCoreTest.kt` — 24 tests covering `ShellSetupPlanner`, `AtonApiBridge`, `ShellSessionCommands`,
    `PrefixProvisioner` (all removed) **and** 3 `TerminalExtraKeys`/`TerminalKey`/`KeyModifier` tests
    (kept) → the 3 surviving tests were **moved** to the new `TerminalExtraKeysTest.kt`.
  - `NativeShellCoreTest.kt` — 14 tests, covered only removed code: `BootstrapAssetVerifier`,
    `BootstrapResolver`, `NativePtyProbe`.
  - `TermuxRelocationTest.kt` — 7 tests, covered only removed code: `TermuxRelocation`.
  - `PrefixProvisionerSymlinkTest.kt` — 5 tests, covered only removed code: `PrefixProvisioner`.
- **`AndroidManifest.xml`**: removed the exported `<receiver com.atoncode.app.core.shell.AtonApiReceiver>`
  (+ its comment) for the `${applicationId}.api` bridge — nothing can serve that intent any more, and a
  dangling exported receiver would fail the build.
- Proof greps all 0 in main+test: `AtonApiBridge`, `AtonApiReceiver`, `BootstrapAssetVerifier`,
  `BootstrapResolver`, `LocalPtySession`, `NativePtyProbe`, `NativePtyTerminalBackend`, `PrefixManager`,
  `PrefixProvisioner`, `PtyShell`, `SelectingTerminalBackend`, `ShellSessionCommands`,
  `ShellSetupPlanner`, `TermuxRelocation`, `SentinelMarker`, `PtyCommandOutput`, `com.termux`,
  `commons.compress`. (`ShellBackend` hits are the unrelated `TerminalBackend` type name.)
- `diagnostics` OK on the manifest, `TerminalExtraKeys.kt`, `TerminalExtraKeysTest.kt`.
- **Both Gradle deps are now provably unused in Kotlin** (`com.termux`, `commons.compress` = 0 hits) →
  E6e can drop them safely.

### E6e done (2026-12-13) — pushed `20ad928b`
- **Deleted 6 files' worth of PRoot/Termux build plumbing:**
  - `gradle/libs.versions.toml`: `commonsCompress`, `xz`, `termuxTerminal` versions + the
    `commons-compress`, `xz`, `termux-terminal-emulator` libraries (+ their comment).
  - `app/build.gradle.kts`: the three `implementation(...)` lines; the whole
    `packaging { jniLibs { useLegacyPackaging = true } }` + `androidResources { noCompress += "bin" }`
    block; the `BUILD_PROFILE` → `abiFilters` block.
  - `settings.gradle.kts`: the JitPack `maven("https://jitpack.io")` repository (+ comment).
  - `app/src/main/AndroidManifest.xml`: `android:extractNativeLibs="true"`.
  - `.gitignore`: `app/src/main/jniLibs/` + `app/src/main/assets/linux/` (the fetch-script output).
- **`abiFilters` safety check (user rule g):** no `jniLibs/` directory, no `*.so` in the repo, and no
  remaining native-library dependency (no Realm/SQLCipher/etc. in `libs.versions.toml` or
  `build.gradle.kts`) ⇒ nothing else needs ABI filtering. APK size will grow back to the three-ABI
  default; the CI artifact name `aton-code-debug-apk` and all signing/upload steps are unchanged.
- `.github/workflows/android-debug-build.yml`: removed the now-dead `build_profile` workflow_dispatch
  input and the `BUILD_PROFILE` env var (its only consumer, `abiFilters`, is gone). `workflow_dispatch`
  is still enabled, and every build/verify/upload step is untouched.
- Proof greps all 0: `commonsCompress`, `termuxTerminal`, `libs.xz`, `libs.commons.compress`,
  `libs.termux`, `abiFilters`, `buildProfile`, `noCompress`, `useLegacyPackaging`,
  `extractNativeLibs`, `jitpack`.
- `diagnostics` OK on the workflow YAML, manifest, `settings.gradle.kts`, `app/build.gradle.kts`.
- **Not verified (environment limit):** the TOML/Gradle/Kotlin DSL cannot be evaluated here — no
  JDK/Gradle. CI is the only real check; run `20ad928b` is the next turn's first action.

### S2-E6 plan (v2) — why the audit plan is wrong
`PIVOT_AUDIT.md` §5 lists E6 as one push: "unwire `AtonCodeApplication`, delete `core/linux/*`,
`core/shell/*` (keep nothing), drop 3 Gradle deps + JitPack + `useLegacyPackaging` +
`extractNativeLibs` + `noCompress`". **Verified false:**
- `core/shell/TerminalExtraKeys.kt` (`KeyModifier`) is used by `feature/projects/IdeBottomPanels.kt`
  (IDE terminal tab kept until E6/E7) → core/shell is NOT "keep nothing".
- `TerminalEngine` / `TerminalEngineConfig` are used by `data/repository/AtonRepository.kt` +
  `AtonCodeApplication.kt` + `core/agent/{AgentToolRegistry,AgentRunManager,AgentTerminalTools}`.
- `TerminalApproval{Request,Decision}` used by `SessionDetailViewModel` + `AgentModels` +
  `AgentToolExecutor` (KEEP core, per audit §2.3) — the "split" is E7.
- `feature/settings/SettingsScreen.kt` (L239-245, 486-528) still has a live **Linux status strip**
  (`uiState.linuxEnvironment`, `viewModel.nativePrefixInstalled()`) and `SettingsViewModel` has
  live Linux/prefix members → the settings side is a real E6 dependency, not just the registry.
- Gradle deps can only be dropped **after** the Kotlin imports are gone (else compile fails).

### Proposed split (each sub-part compiles + pushes alone) — my recommendation (খ)
- **E6a** settings unwire: delete the Linux status strip from `SettingsScreen.kt` + the Linux/prefix
  members & constructor params from `SettingsViewModel.kt` + the 2 AtonNavHost arg passes
  (AppContainer still supplies them; unused = warning only). LOW risk, self-contained.
- **E6b** AppContainer/AtonRepository unwire the **PRoot** path only: drop `linuxEnvironment`,
  `prootBackend`; keep `AndroidShellBackend` as the terminal backend; stop `container.linuxEnvironment.refresh()`.
- **E6c** delete `core/linux/*` + `core/terminal/ProotTerminalBackend.kt` (now unreferenced). LOW–MED.
- **E6d** delete the Termux/PTY half of `core/shell/*` (`Prefix*`, `Bootstrap*`, `ShellSetupPlanner`,
  `TermuxRelocation`, `NativePty*`, `LocalPtySession`, `PtyShell`, `SelectingTerminalBackend`,
  `AtonApiBridge`, `AtonApiReceiver` + exported manifest receiver); **move** `TerminalExtraKeys.kt`
  into the E7 kept package. MED.
- **E6e** Gradle/toolchain: drop `commons.compress` + `xz` + `termuxTerminal`, the JitPack repo in
  `settings.gradle.kts`, `useLegacyPackaging`, `extractNativeLibs` (manifest), `noCompress += "bin"`;
  then `abiFilters`/`BUILD_PROFILE` may go; `.gitignore` native lines. LOW (one atomic push).

Questions for approval: (1) OK to split E6 into **E6a–E6e** (my rec) vs one big push? (2) For E6d,
move `TerminalExtraKeys.kt` to the new neutral package now (with E7's name) or leave it in
`core/shell` until E7? (3) Confirm we keep `AndroidShellBackend` as the only terminal backend for
the IDE terminal tab until Step 7. (See chat report.)

**After S2-E6 → S2-E7** (`core/terminal` split: extract `TerminalApproval{Request,Decision}` +
`OutputSanitizer` + `AndroidShellBackend` + `TerminalExtraKeys` into a neutral package — propose the
name first; delete PTY/session/process/history + `AgentTerminalTools` 7 tools) → **S2-E8** (dead tests
+ Browser wording) → **S2-E9** (Step 2 report) → Step 3 (package rename) per MASTER_PROMPT_v2.md.

**ERRORS lesson this turn:** toybox `grep` with `\|` alternation gives **false 0 hits** (same class as
ERRORS #14). During E4 the E5-symbol proof greps returned empty *correctly for E4*, but alternation
greps later returned empty **incorrectly**. Rule reinforced: run **one symbol per grep call**, no
`\|`, no `\b`.

**S2-E5 pushed content (verified against GitHub):**
- Deleted: `feature/settings/{LinuxEnvironmentSection,NativePrefixSection,TerminalBehaviourSection}.kt`.
- Edited: `registry/SettingsSection.kt` (`SettingsSubPage.TERMINAL` removed → 9 values;
  `DEVELOP` summary/iconKey de-terminalled → `"Editor, permissions, commands, project tree, GitHub"` /
  `"code"`), `registry/SettingsRegistry.kt` (`dev.terminal` + `dev.linux` entries removed → **26**;
  `dev.commands` iconKey `terminal`→`code`), `registry/SettingsEntryIcons.kt` (dead `"terminal"` icon
  + `Terminal` import removed), `test/.../SettingsRegistryTest.kt` (removed the two retired legacy
  terms `proot→dev.linux`, `output lines→dev.terminal`).
- **Decision S2-2 resolved — chose option (ঘ):** adjusted the test deliberately with an explicit
  `retiredPreferenceKeys` set (the 7 `terminal_*` keys) instead of adding a hidden registry entry.
  The key-owner guard now asserts `declared.size == owned.size + retired.size` (62 = 55 + 7), plus
  assertions that retired keys are still stored and never re-owned. **No hidden Terminal/Linux
  entry exists, so Settings search no longer shows Terminal/Linux.**
- Verified: 62 declared keys = 55 owned + 7 retired (only `terminal_*`); all removed symbols
  0 hits (main+test+res); `diagnostics` OK on 4 files.

**Now → S2-E6** (unwire the Termux/PTY runtime): `AtonCodeApplication`, delete `core/linux/*` (1,022
lines), `core/shell/*` (2,853 lines incl. `TermuxRelocation`, `AtonApiBridge`, `AtonApiReceiver` +
its exported manifest receiver), drop 3 Gradle deps + JitPack repo + `useLegacyPackaging` +
`extractNativeLibs` + `noCompress`; **then** `abiFilters` / `BUILD_PROFILE` may go. Then S2-E7
(`core/terminal` split into the kept command package — propose the package name first), S2-E8 (dead
tests + Browser wording), S2-E9 (Step 2 report), then Step 3 (package rename) per MASTER_PROMPT_v2.md.

## ⚠️ PIVOT v2 (2026-12-12) — নতুন authoritative prompt

**MASTER_PROMPT v2** (`memories/atoncode/MASTER_PROMPT_v2.md`) পুরনো v1-কে replace করেছে
(v1 archived: `MASTER_PROMPT_v1_ARCHIVED.md`)। নিচের Status টেবিল পুরনো v1 step নাম ধরে রাখা
ঐতিহাসিক; **v2-এর STEP 1–11 নতুন ভিত্তি** (v2 §5)। Step 1 (audit) সম্পন্ন ও approved; Step 2 (Cleanup) চলছে।

### Migration table (v2 §8) — পুরনো কাজের কী হবে

| Old work | Decision |
|---|---|
| Theme token system, theme gallery | KEEP, restyle in Step 4 |
| Drawer, Chat as start screen, 3-tab navigation, hamburger hooks | KEEP, restyle |
| Browser screen (lite) | KEEP as HTML/Markdown preview |
| Run screen, Terminal route and standalone terminal session, Terminal foreground service | REMOVE in Step 2 (check the service usage first) |
| Settings registry and search, safeData IOException protection | KEEP, adapt in Step 10 |
| Settings cards file split (old Step 4 E4b-d) | STOP unless needed |
| Old Step 6 (toolchain installer) and Step 7 (run/preview/test loop) | CANCELLED |
| Old Step 8 (checkpoints, agent memory) | merged into Steps 5 and 9 |

## Status

| Step | নাম | অবস্থা |
|---|---|---|
| 0 | FIRST ACTION (memory setup) | ✅ done — 2026-12-10 |
| 1 | Audit (no code) | ✅ done — 2026-12-10 · **user approval pending** |
| 2 | Theme & colour system | ✅ done — 2026-12-11 · CI build **PASS** (run #75) |
| 3 | App shell, navigation, main screens | ✅ done + **user-approved** 2026-12-11 (ডিভাইসে টেস্টের পর) · CI **PASS** (E5b run `149980732526`) |
| 4 | Settings (structure + search) | 🔄 Phase A–D অনুমোদিত · E1❌→E1b✅ · E2 ✅ · E3 ✅ · **E4a pushed** `0d3109ee` · E4b next |
| 5 | Editor, Terminal, Preview UI polish | ⬜ pending |
| 6 | Toolchain installer (terminal-driven) | ⬜ pending |
| 7 | Run → Preview → Test → Fix loop | ⬜ pending |
| 8 | Checkpoints, agent memory, error handling, final test | ⬜ pending |

## Current step

**PIVOT v2 STEP 1 — Audit: ✅ সম্পন্ন + ✅ APPROVED (2026-12-12)** → `memories/atoncode/PIVOT_AUDIT.md`।

**PIVOT v2 STEP 2 (Cleanup) — 🔄 চলছে (2026-12-12)।** এই turn-এ S2-E1 + S2-E2।

User-এর ৩টি সিদ্ধান্ত (DECISIONS.md §"STEP 2 decisions"):
1. `IdeRunConfigManager` = Run screen-সাথে REMOVE (ProjectsViewModel/IdeBottomPanels/২ test update; **disk-এর `.aton/run.json` মছব না**)।
2. `terminal_*` pref key + `terminal_history` table **KEEP** — DB bump নয়, শুধু comment-এ deprecated; removal Step 10-এ।
3. `core/terminal` split — KEEP `AndroidShellBackend`/`OutputSanitizer`/`TerminalApproval{Request,Decision}` (নতুন neutral package, নাম পরের part-এ), REMOVE PTY/session/process/history।

| Part | কী | Commit | CI |
|---|---|---|---|
| S2-E1 | ERRORS #11 fix — `AiCards.kt`-এ `getValue`/`setValue` import | **`c8f9dfe5`** | ✅ **SUCCESS** (run `48977497388`, check `150642241272`) |
| S2-E2 | CI cleanup — fetch scripts (2) + fetch step + ৪টি runtime assert step; workflow 305 → 161 লাইন; `BUILD_PROFILE`/`abiFilters`/artifact/signing/upload অটুট | **`e141933e`** | ✅ **SUCCESS** (attempt 2, run `48978898870`)। প্রথম attempt ❌ robolectric artifact flake (ERRORS #12) → re-run-এ green। **Artifact `aton-code-debug-apk` = 24.8 MB** (আগে 144.6 MB) |
| S2-E3a | Navigation layer — `feature/run/*` (৩ ফাইল, 633 লাইন) delete; `RunRoute` + composable + `nav_run` + `onOpenRun` + `drawer_run` সরানো; নতুন `core/files/ShellQuoting.kt` + git-commit ৫ call site switch; `ShellQuotingTest` (৪ test) | **`8c7be98d`** | ✅ **SUCCESS** (run `48985563071`, job `150668105265`) — শুধু ২টি Node-20/setup-java deprecation **warning**, failure নেই। Test **275 → 279** |
| S2-E3b1 | UI layer — `IdeBottomToolTab.RUN`, `tool_bar_run`, tab-loop/content RUN branch, toolbar run chip, bottom-panel Run params, `RunToolWindowContent`, `RunConfigurationsDialog`, `TargetBadgeChip`, `annotateRunLineUrls`, `runOutputUrlRegex`, `rail_run_button`, Shift+F10 run shortcut সরানো; নতুন pure `IdeBottomPanelTabs.parse()` + `IdeBottomPanelTabsTest` (৪ test) | **`d8bcdf5f`** → fix **`c6435b7d`** | ⚠️ প্রথম attempt ❌ `compileDebugKotlin` (ERRORS #13, unresolved `launchSelectedRunConfig`) → fix-এ **✅ SUCCESS** (run `48993252887`, job `150692430294`)। Test **279 → 283** |
| S2-E3b2 | `ProjectsViewModel` run state/functions (277 লাইন), `IdeRunConfigManager.kt` (387 লাইন) delete; ২টি পুরনো Run-config test delete; terminal `cd` → `ShellQuoting`; ২টি orphan `isRunActive` fix (`IdeWorkspaceScreen`) | **`ebb34ce9`** → fix **`5d54eab2`** | ⚠️ প্রথম attempt ❌ `compileDebugKotlin` (ERRORS #14, false-0 `\b` grep → leftover `isRunActive`) → fix-এ **✅ SUCCESS** (run `49066179847`, job `150928919569` — শুধু ৩টি deprecation warning)। Test **283 → 281** |

**S2-E1 + S2-E2 সম্পন্ন, CI green।** **S2-E3a সম্পন্ন (`8c7be98d`, CI green)।**

**E3b1 সম্পন্ন (2026-12-12) — ✅ CI green।** Commit `d8bcdf5f` → CI ❌ (ERRORS #13) → fix commit **`c6435b7d`** → **CI ✅ SUCCESS** (run `48993252887`, job `150692430294`)। Test **279 → 283** (+4 `IdeBottomPanelTabsTest`)।

**E3b2 in progress (2026-12-12)** — ProjectsViewModel run state/functions, IdeRunConfigManager, ২ পুরনো test delete।

**(2026-12-13) E3b2 code সম্পন্ন, pushed:** commit **`ebb34ce9`** (VM 277 + manager 387 লাইন delete, ২ test, test 283→281) → CI ❌ (ERRORS #14, false-0 `\b` grep → leftover `isRunActive`) → fix commit **`5d54eab2`** (`IdeWorkspaceScreen`-এর ২টি orphan `isRunActive` সরানো)। **CI pending: run `49066179847`, job `150928919569`** (২ check খরচ, তাই এই turn-এ আর পোল করা হয়নি)। Green হলে → **S2-E3 DONE** (মোট ≈1,411 + 24 net লাইন removed)।

**(2026-12-13) checking CI 49066179847 for 5d54eab2** — এই turn শুধু CI check + step close।

## ✅ S2-E3 DONE (2026-12-13)

**S2-E3 = সম্পূর্ণ, CI green।** শেষ commit **`5d54eab2`** (parent `ebb34ce9`), CI run **`49066179847`** (job `150928919569`) → **✅ SUCCESS**, শুধু ৩টি deprecation warning, failure annotation নেই।

- **মোট removed (exact, remote থেকে মাপা):** E3a **747** লাইন (`feature/run/*` 633 + nav 114) + E3b1 **net 0** (+১০১ / −১০১, pure parser + test-এ net +24) + E3b2 **664** (`ProjectsViewModel` 277 + `IdeRunConfigManager` 387) ⇒ **≈1,411 লাইন removed** (+ শূন্য-নেট E3b1, −২ test)।
- **Test:** 275 → **281** (E3a +4, E3b1 +4, E3b2 −2)।
- Commit চেইন: `e141933e` → `8c7be98d` (E3a) → `d8bcdf5f` (E3b1) → `c6435b7d` (E3b1 fix) → `ebb34ce9` (E3b2) → **`5d54eab2`** (E3b2 fix)।
- পরের step: **S2-E4** (Terminal remove) — এই turn-এ শুরু করব না।

### Work rule (2026-12-13, from ERRORS #14)

**সব grep proof plain substring** হবে: `grep -rn 'symbol' .`। কখনো `\b` বা `-E` word-boundary নয় — এই ডিভাইসের toybox `grep` `\b` support করে না, তাই `grep -rE "\b$sym\b"` **silent false 0** দেয় (S2-E3b2-তে `isRunActive` দুবার এভাবেই বাদ পড়েছিল → CI fail `ebb34ce9`)। Symbol মোছার আগে function **signature** ও large composable-এর **named-arg call site** আলাদা করে দেখতে হবে।

**E3b = ২ ভাগে:**
- **E3b1 (এই turn, approved)** — শুধু UI layer: `IdeWorkspaceBars` (enum `RUN`, `tool_bar_run`, tab-loop RUN branch, `IdeBottomToolTab.RUN -> RunToolWindowContent`, toolbar run chip, bottom-panel Run params), `IdeBottomPanels` (`RunToolWindowContent`, `annotateRunLineUrls`, `TargetBadgeChip`, `RunConfigurationsDialog`, `runOutputUrlRegex`, unused imports; `ide.runChipBg` **থাকবে**), `IdeWorkspaceScreen` (`rail_run_button` + Run-only feeds)। Fallback টেক্সট **pure function**-এ তুলে unit test।
- **E3b2 (পরের turn)** — `ProjectsViewModel` run state/functions, `IdeRunConfigManager` (আগে `shellQuoteArg` caller grep), ২টি পুরনো test delete; তারপর S2-E3 শেষ।

**S2-E3 = ২ ভাগে ভাগ (approved, 2026-12-12):**
- **E3a (এই turn)** — navigation layer: `core/files/ShellQuoting.kt` তৈরি + git-commit call sites switch; `feature/run/*` (৩ ফাইল, 633 লাইন) delete; `RunRoute` + composable, `nav_run` rail item, `onOpenRun`, `isTabSelected`/`isTopLevel` Run branch, `drawer_run` item সরানো। **`IdeRunConfigManager` ও IDE bottom panel অটুট** — app compile করবে। + `ShellQuotingTest`।
- **E3b (পরের turn)** — IDE bottom-panel RUN tab + toolbar run chip, `RunToolWindowContent`/`annotateRunLineUrls`/`TargetBadgeChip`/`RunConfigurationsDialog`, `ProjectsViewModel` run state/functions, `IdeRunConfigManager`, `rail_run_button`; ২টি test delete; stored-RUN/TERMINAL fallback অটুট + তার unit test যোগ। (Impact map: `memories/atoncode/PIVOT_E3_IMPACT.md`)।

Audit-এর baseline: APK 144.6 MB → target ≈15–25 MB; test 275 → ≈211; route 21 → 19; registry 28 → 26।
v1-এর Step 4 (Settings) **E4b-তে frozen** (v2 §8)। E4a CI fail → ঠিক হচ্ছে S2-E1-এ (ERRORS #11)।

## Last thing done (2026-12-11)

- **E1** ✅ pushed `9b8bc38` — Routes, AtonAppDrawer, BrowserConsole, BrowserViewModel. CI failed → fixed `DrawerNavItem` missing `selected` default.
- **E2** ✅ pushed `b715eb3` — `BrowserScreen.kt` (WebView/address bar/devices/console), `network_security_config.xml` (cleartext only localhost/127.0.0.1/10.0.2.2), manifest wiring.
- **E3** ✅ pushed `6b65e22` — `feature/run/{RunConfigStore,RunViewModel,RunScreen}.kt`। **CI = SUCCESS** (run id 149891975758)।
- **E4a** ✅ pushed `72f3198` — manifest-এ `TerminalForegroundService` (foregroundServiceType=dataSync); `feature/chat/ChatHomeScreen.kt` (latest session by `updatedAt` inline + empty-state new-chat); `AtonNavHost.kt`-এ ChatHomeRoute/TerminalRoute/BrowserRoute/RunRoute register। **CI = SUCCESS** (run id 149899466403)।
- **E4b** ✅ pushed `9140e705` — `AtonNavHost.kt` shell: `ModalNavigationDrawer` + `AtonAppDrawerContent`, start = `ChatHomeRoute`, phone bottom bar Chat · Projects · Settings (tags `nav_chat`/`nav_projects`/`nav_settings`), rail ≥600dp-এ `RailExtraTabs` (Chat history/Terminal/Browser/Run), `gesturesEnabled=false` on IDE/terminal/browser। `ChatHomeScreen.kt` helper `createDefaultSession`. CI FAIL (`149921015054`) → missing `import kotlinx.coroutines.launch` → fix `5d71f3d7` → **CI = SUCCESS** (run id 149923500030)।
- **E5a** ✅ pushed `71b782e7` — `onOpenDrawer: (() -> Unit)? = null` + hamburger on `SessionsScreen`/`ProjectsScreen`/`SettingsScreen` (existing params অপরিবর্তিত; Settings-এ back slot-ই Menu হয়ে যায়), `AtonNavHost.kt` থেকে `{ scope.launch { drawerState.open() } }` pass। **CI = SUCCESS** (run id 149930656191)।
- **E5b** ✅ pushed `d39c8cd8` — standalone terminal session: `TerminalSessionManager.STANDALONE_SESSION_ID = "standalone"`; `createSession(..., sessionId, makeActive = true)`; নতুন `getOrCreateStandaloneSession()` (কখনো `_activeSessionId` ছোঁয় না); `getOrCreateDefaultSession()` এখন `"standalone"` id বাদ দেয় (IDE ওটা adopt করতে পারবে না)। `TerminalEngine.createNewSession(..., sessionId, makeActive)` + নতুন `suspend getOrCreateStandaloneSession()`। `TerminalViewModel(standalone: Boolean = false)` + `targetActiveId()` + list-driven `activeSessionFlow`; ৬টি `engine.activeSessionId.value` → `targetActiveId()`; `createNewSession`-এ `makeActive = !standalone`; `closeSession`-এ standalone re-create। `TerminalScreen(onOpenDrawer)` + `terminal_app_drawer_button`। `AtonNavHost.kt`: `TerminalRoute` → `standalone = true`. **CI = SUCCESS** (run id 149980732526, artifact 144.6 MB)।
- **E6 (Phase F)** ✅ VERIFY/ERRORS/DECISIONS/PROGRESS আপডেট + রিপোর্ট।
- **Step 3 user-অনুমোদিত** ✅ — "Step 3 approved by user after device test" (2026-12-11)।
- **Step 4 Phase A–D** ✅ অনুমোদিত — ৫টি section (General/AI/Develop/Data/System), registry ডিজাইন, ৭-ভাগের ক্রম, corrupt-prefs guard; ৮টি সিদ্ধান্ত DECISIONS.md-এ।
- **E1** ❌ CI fail `5786ad9b` → কারণ `SettingsSubPage.GENERAL` অনুপস্থিত ছিল (৩টি `Unresolved reference 'GENERAL'`)। `E1b`-তে ঠিক করা হয়েছে।
- **E1b** ✅ pushed `7f6922c0` — ফিক্স + **E2 একসাথে**: `SettingsEntryIcons.kt` (iconKey→ImageVector) ও `SettingsSearchUi.kt` (`SettingsSearchField` / `SettingsSectionCard` / `SettingsResultRow` / `SettingsResultsHeader` / `SettingsNoResults`, সেকশন tint ম্যাপ)। **কোনো call-site ছোঁয়া হয়নি** ⇒ compile-safe; E5-তে wire হবে। **CI = SUCCESS** (job `150446762712`)।
- **E3** ✅ pushed `6e248e8f` — `SettingsDialogsHost.kt` (নতুন) + `SettingsScreen.kt`: ৬টি self-contained dialog সরানো। **CI = SUCCESS** (job `150456687529`)। যাচাই: ৬টিরই সংজ্ঞা Screen-এ ০, host-এ ১, call ১; dead copy নেই। `SettingsScreen.kt` **1733 → 1613** (−120)। **move করা হয়নি (user সিদ্ধান্ত #9):** AGENT/WEB_SEARCH/MCP/PERMISSIONS/BACKGROUND_TASKS branch + sheets — ওখানেই থাকবে; E6-তে connect করার সময় state নিজের sub-page/wrapper-এর ভিতরে থাকবে, hoist নয়।
- **E4a** ✅ pushed `0d3109ee` — `cards/SettingsCardShared.kt` (নতুন, ২টি shared helper **`internal`**: `SegmentedPillSelector`, `ProjectSourceBadge`) + `cards/AiCards.kt` (নতুন, ৭২৮ লাইন: `ReasoningEffortCard`, `McpServersSectionCard`, `AddMcpServerSimpleDialog`, `SkillsSectionCard`, `SkillSimpleDialog`) — line-range move, লজিক/নাম/default/testTag অপরিবর্তিত। `SettingsExtrasComponents.kt` **2621 → 1887**। **CI FAIL** (`0d3109ee`, job `150501855157`) → `AiCards.kt`-এ `getValue`/`setValue` import বাদ পড়েছিল (**ERRORS.md #11**) → **E4a-fix বাকি**।
- **E4b next** — Agent কার্ড গ্রুপ (`AutoApprovePermissionsCard`, `BackgroundWorkAndVoiceCard`, `SettingsPermissionRow`, `PermissionRulesSectionCard`, `AddPermissionRuleDialog`, `CustomCommandsSectionCard`, `CustomCommandSimpleDialog`) → `cards/AgentCards.kt`।
- Step 2 সম্পূর্ণ + CI **run #75 = success**।
- Step 3 Phase A–D অনুমোদিত; Phase E (E1–E5b) সম্পূর্ণ + সব CI পাস।
- **পরের ধাপ = Step 4 Phase E** — user "continue" বললে, ছোট ভাগে (প্রতিটি আলাদাভাবে compile)।

## Unfinished / ব্লকড

- **Lokal build/unit-test অসম্ভব** এই sandbox-এ (JDK/Gradle/SDK নেই) ⇒ যাচাই = কোড-পড়া +
  `grep` + `diagnostics` (syntax only) + WCAG হিসাব + **GitHub Actions CI**।
- **Runtime visual QA (theme gallery/switch) ডিভাইসে হয়নি** — user-কে APK চালিয়ে দেখতে হবে।
- Step 1-এর formal approval বাকি (তবু Step 2 সম্পন্ন হয়েছে user-নির্দেশে)।
- Step 1 থেকে বাকি প্রশ্ন (drawer, checkpoint scope, in-app browser) — Step 3/8-এ লাগবে।
- AntiGem workspace-এ নেই ⇒ শুধু documented behaviour + tree/path ব্যবহার (কোড পড়িনি, GPLv3)।
