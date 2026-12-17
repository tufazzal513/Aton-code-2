# STEP 2 — Theme & colour system

> অবস্থা: **Phase A/B/C/D লেখা হয়েছে, কোড লেখা হয়নি।** user-এর "continue"-এর অপেক্ষায়।

---

## Phase A — Analyze (কী আছে, কী নেই)

### A1. বর্তমান theme আর্কিটেকচার (৪ ফাইল, `core/ui/theme/`)

| ফাইল | লাইন | ভূমিকা |
|---|---|---|
| `Color.kt` | 46 | ৩৪টি flat `val` — `AtonDarkBackground`, `AtonPrimaryBlue`, `AtonSuccess`… (ডার্ক + লাইট + semantic) |
| `Theme.kt` | 212 | `DarkColorScheme`/`LightColorScheme` (Material3), `AtonShapes`, `AtonSpacing` (৫ ধাপ), `AtonSemanticColors` (১৪ field) + `LocalAtonColors`, `AtonCodeTheme(themeMode)`, status-bar sync |
| `IdeColors.kt` | 209 | `IdePalette` (**২৫ field**), `IdeColors.Dark/Light/Darcula`, `IdeDimensions`, `IdeTypography` |
| `Type.kt` | 129 | Inter + JetBrainsMono, `AtonTypography` (১১ style), `AtonMonoTypography` (৩) |

Apply হয় `com/example/MainActivity.kt:31` → `AtonCodeTheme(themeMode = prefs.themeMode)`।
`Theme.kt:201-204` **দুটো** CompositionLocal একসাথে দেয়: `LocalAtonColors` + `LocalIdeColors`।

### A2. ব্লাস্ট রেডিয়াস (measure করা)

| জিনিস | সংখ্যা | মানে |
|---|---|---|
| `MaterialTheme.colorScheme.*` | **১১৫৬** | সবচেয়ে বড় ভোক্তা — বদলালে सब screen বদলায় |
| `LocalAtonColors.current` | ১২৪ | semantic (success/warning/plan/info/banner/codeSurface/subtleBorder/mutedText) |
| `IdeColors.current()` | ৬৫ | IDE panel/tree/terminal chrome |
| `LocalIdeColors.current` | ৫ | সরাসরি |
| `AtonMonoTypography` | ২৫৫ | টাইপোগ্রাফি ইতিমধ্যে ভালোভাবে ব্যবহৃত ✅ |
| `AtonSpacing` | **০** | declared কিন্তু **কেউ ব্যবহার করে না** |
| `Color(0x…)` মোট | ২৪৯ | theme-এ ১২৮, **বাইরে ১২১** |
| `Color(0x…)` **বাইরে — ফাইল-ভিত্তিক** | **৯টি ফাইল** | নিচে তালিকা |

**বাইরের ১২১টি রঙ ৯টি ফাইলে:**
`SyntaxHighlighter.kt` ৫৩ · `FileTypeIcon.kt` ১৬ · `AtonCards.kt` ১৬ · `TerminalAnsiParser.kt` ১৬ ·
`ProjectTreeComponents.kt` ১৩ · `EditorOverlays.kt` ৩ · `ProjectEditorChrome.kt` ২ ·
`ProjectIdeDialogs.kt` ১ · `IdeWorkspaceScreen.kt` ১

**গুরুত্বপূর্ণ:** এর মধ্যে **~৩২টি আসলে brand colour, theme token নয়** —
`FileTypeIcon` (HTML `#E34F26`, CSS `#264DE4`, Kotlin `#7F52FF`…) আর `AtonCards`-এর provider
badge (OpenAI `#10A37F`, Anthropic `#D97757`…)। এদের token-এ নেওয়া **ভুল হবে** (theme বদলালে
HTML-এর রঙ বদলানো উচিত নয়)। ⇒ **theme-able বাস্তব সংখ্যা ≈ ৮৯**, ১২১ নয়।

### A3. যেখানে theme এখনই ভাঙে (measured bug)

| সমস্যা | প্রমাণ |
|---|---|
| Editor রঙ app theme মানে **না** | `IdeWorkspaceScreen.kt:143-144` + `CodeEditorView.kt:343-344` → `IdeColors.forScheme(EditorColorScheme, systemIsDark)`। `settings.editorColorScheme = ATON_DARK` ⇒ app theme Light হলেও editor dark-ই থাকে ⇒ **split-brain** |
| Light + DARCULA editor | `IdeColors.forScheme(DARCULA) → Darcula` (dark) কিন্তু app `MaterialTheme` light ⇒ IDE chrome আর body আলাদা রঙ |
| Terminal ANSI fixed | `TerminalAnsiParser.kt:13-33` — ১৬ রঙ hard-coded, theme শোনে না |
| **সাদা লেখা নীল বাটনে contrast FAIL** | current dark: `onPrimary = Color.White` on `AtonPrimaryBlue #3B82F6` = **৩.৬৮:১** (৪.৫ দরকার) — বাস্তব a11y বাগ |
| AntiGem primary-ও ৪.৫ ছোঁয় না | `#5865F2` on `#121214` = **৪.০৬:১** — তাই হুবহু কপি করলে সেটাও FAIL করবে |
| `AtonSpacing` অব্যবহৃত | `grep AtonSpacing\.` = ০ |
| gallery/manager/custom theme/contrast helper | **নেই** |

### A4. master prompt Step 2 যা দাবি করে (চেকলিস্ট)

| দাবি | এখন |
|---|---|
| ৯টি token group (surface, text, chat, code, status, accent, line, editor, terminal) | আংশিক — Material + semantic + IDE-এ ছড়ানো, chat/terminal group নেই |
| seed → derive (on-colour সহ) | নেই |
| `ThemeManager` (built-in + custom + active saved) | নেই (শুধু `theme_mode` enum) |
| built-in dark = §4 palette + matching light | নেই |
| theme gallery (preview, select, duplicate, edit seeds) | নেই |
| contrast helper (≥৪.৫ warn) | নেই |
| Material + editor + terminal-এ apply | Material ✅ / editor আংশিক / terminal ❌ |
| no hard-coded colour outside theme (বা তালিকা অনুমোদিত) | ১২১টি আছে (≈৩২টি brand, সাদা রাখা উচিত) |
| tests pass | চালানো যাবে না এখানে |

---

## Phase B — Plan

### B1. লক্ষ্য
একটাই **token model** (`AtonTokens`) হবে source of truth; Material scheme, IDE palette,
chat, editor syntax আর terminal ANSI — সব ওখান থেকেই আসবে। theme বদলালে **পুরো app**
(editor ও terminal সহ) বদলাবে। seed থেকে বাকি রঙ derive হবে, contrast যাচাই হবে,
আর একটা **theme gallery** থাকবে।

### B2. নতুন ফাইল (৭টি, সব `core/ui/theme/`-এ)

| ফাইল | কী থাকবে | আকার (আনুমানিক) |
|---|---|---|
| `AtonTokens.kt` | `@Immutable data class AtonTokens` — ৯ group, ~৭০ field; `AtonChatColors`, `AtonStatusColors`, `AtonEditorColors`, `AtonTerminalColors`, `AtonSyntaxColors`, `AtonLineColors` nested | ~২৪০ লাইন |
| `AtonTokenGroups.kt` | ছোট nested data class গুলো আলাদা করে | ~১২০ লাইন |
| `ThemeSeed.kt` | `data class AtonThemeSeed` (১৪ seed) + `@Serializable` | ~৮০ লাইন |
| `ThemeDerive.kt` | `deriveTokens(seed): AtonTokens` — lightness/alpha মিশিয়ে on-colour, container, hover, disabled বানায় | ~২২০ লাইন |
| `Contrast.kt` | `relativeLuminance`, `contrastRatio`, `ensureContrast(fg,bg,min)` (WCAG 2.1) | ~৯০ লাইন |
| `ThemeManager.kt` | built-in list (Aton Dark, Aton Light, + AntiGem-seed dark/light), custom theme CRUD, active theme persist, migration from `theme_mode` | ~২৪০ লাইন |
| `BuiltInThemes.kt` | ২টি ডিফল্ট seed সেট (dark §4 hex + light নিচের টেবিল) | ~১১০ লাইন |

**পরিবর্তিত ফাইল (কম, ইচ্ছাকৃতভাবে):**

| ফাইল | কী বদলাবে |
|---|---|
| `Theme.kt` | `AtonCodeTheme` ভেতরে `ThemeManager` থেকে token নিয়ে Material scheme + `LocalAtonTokens` provide করবে; `AtonSemanticColors`/`LocalAtonColors` compat শিম থাকবে |
| `Color.kt` | flat val গুলো `@Deprecated` + token-এ delegate (call-site ভাঙবে না) |
| `IdeColors.kt` | `IdePalette` → `AtonTokens.editor/terminal` থেকে map করা compat constructor |
| `SyntaxHighlighter.kt` | `SyntaxThemePalette` → `AtonSyntaxColors` থেকে তৈরি (hard-coded ৫৩ সরবে) |
| `TerminalAnsiParser.kt` | `parse(raw, default, palette: AtonTerminalColors)` — ১৬ ANSI token থেকে |
| `UserPreferencesRepository.kt` | নতুন key: `active_theme_id`, `custom_themes_json`, `theme_mode` (legacy রাখা) |

**নতুন screen (২টি):** `feature/settings/ThemeGalleryScreen.kt` (~৩০০), `ThemeEditorDialog.kt` (~২২০)।

### B3. Light theme (design — master prompt চেয়েছে দেখাতে)

AntiGem dark-এর জোড়া, কিন্তু **contrast দিয়ে যাচাই করা** (আমি হিসাব করেছি, নিচে evidence):

| token | hex | যাচাই |
|---|---|---|
| background | `#F5F6F8` | — |
| surface | `#FFFFFF` | text ১৯.১৭ ✅ |
| card | `#F1F2F5` | — |
| surface_variant | `#E8EAEE` | — |
| text | `#0E0F12` | ১৭.৭২ ✅ |
| text_secondary | `#51545C` | ৭.০০ ✅ |
| primary | `#4752C4` | text হিসেবে ৫.৯৪ ✅ · white-on-it ৬.৪২ ✅ |
| secondary | `#3B44B0` | white-on-it ৭.৯৬ ✅ |
| tertiary | `#0B7A66` | ৪.৮৭ ✅ (প্রথমে `#0E8C74` নিয়েছিলাম → ৩.৮৭ FAIL → বদলেছি) |
| success | `#1A7F45` | ৪.৬৬ ✅ |
| warning | `#8A5A00` | ৫.৪৮ ✅ |
| danger | `#C4282D` | ৫.২৬ ✅ |
| info | `#0B6FA8` | ৫.০৪ ✅ |
| border / outline | `#DCDFE4` / `#A8ADB6` | — |
| code_bg / code_text | `#F4F5F7` / `#14151A` | ১৬.৭১ ✅ |
| syntax (keyword/type/string/number/comment/function/annotation) | `#3B45C4` `#0B7A66` `#1A6E3C` `#8A5A00` `#6B6F76` `#0B6FA8` `#A4237E` | সব ≥৪.৫ ✅ (`type` ঠিক করে ৪.৮২) |

**Dark theme:** master prompt §4-এর hex হুবহু নেব, কিন্তু `primary` **`#5865F2` রাখব না** —
`#121214`-এর উপর ৪.০৬:১ (FAIL)। ⇒ **`#6B76F5`** (on-bg ৪.৯৩ ✅; তাতে white লেখা ৩.৭৯ ⇒
primary বাটনে **on-primary = `#0B0C10`** dark text দেব ⇒ ৫.৬+ ✅)। বাকি §4 hex অপরিবর্তিত।

### B4. ধাপে ধাপে কাজ (Phase E-তে এই ক্রমে)

1. `Contrast.kt` — pure fn + unit test (Kotlin/JVM, no Android) → ভিত্তি
2. `AtonTokenGroups.kt` + `AtonTokens.kt` — model only, কেউ ব্যবহার করছে না
3. `ThemeSeed.kt` + `BuiltInThemes.kt` + `ThemeDerive.kt` — seed→token, contrast test সহ
4. `ThemeManager.kt` + prefs key + `theme_mode` migration
5. `Theme.kt` — token → Material scheme + `LocalAtonTokens`; পুরনো API কম্প্যাট
6. `IdeColors.kt` + `SyntaxHighlighter.kt` + `TerminalAnsiParser.kt` — token থেকে
7. ৮টি call-site ফাইল (EditorOverlays, ProjectTreeComponents, ProjectEditorChrome,
   ProjectIdeDialogs, IdeWorkspaceScreen) — token-এ; `FileTypeIcon`+`AtonCards` brand রঙ **রাখা**
8. `ThemeGalleryScreen` + `ThemeEditorDialog` + Settings → App-এ entry
9. `AtonSpacing` → `AtonDimens` token + আসল ব্যবহার (কমপক্ষে নতুন screen-এ)

### B5. নতুন settings key

| key | ধরন | ডিফল্ট |
|---|---|---|
| `active_theme_id` | string | `"aton_dark"` |
| `custom_themes_json` | string (JSON array) | `"[]"` |
| `theme_mode` | legacy string | `"DARK"` → migrate হয়ে `active_theme_id` হবে |

---

## Phase C — Risks (কী ভাঙতে পারে, কী করব)

| # | ঝুঁকি | সম্ভাবনা | ব্যবস্থা |
|---|---|---|---|
| R1 | ১১৫৬টি `MaterialTheme.colorScheme` call-site-এ কোনো visual regression | মাঝারি | Material scheme নাম **একই** রাখব (`primary`, `surface`…) ⇒ call-site অপরিবর্তিত; শুধু মান বদলাবে |
| R2 | `AtonSemanticColors` (১২৪ ব্যবহার) সরালে compile ভাঙবে | উচ্চ যদি সরাই | **সরাব না** — deprecated alias হিসেবে রাখব, `LocalAtonTokens.status`-এ delegate |
| R3 | Editor scheme পুরনো প্রেফের সাথে দ্বন্দ্ব | উচ্চ | `editorColorScheme == AUTO` ⇒ app theme মানবে; অন্য মান ⇒ gallery-তে "editor override" হিসেবে দেখাব |
| R4 | Theme switch-এ প্রথম frame-এ flicker | মাঝারি | `MainActivity`-তে `runBlocking { prefs.first() }` **নয়** (ANR ঝুঁকি) — বরং splashscreen-এ প্রথম মান ধরে রাখব (SplashScreen API আগেই আছে) |
| R5 | Terminal/syntax রঙ live না বদলানো | মাঝারি | token `CompositionLocal` ⇒ recompose হবে; `SyntaxVisualTransformation`-এ `remember(palette)` key আছে কিনা যাচাই করে ঠিক করব |
| R6 | dark text on primary বাটনে ভুল রঙ | মাঝারি | `Contrast.ensureContrast()` দিয়ে derive, + unit test |
| R7 | Custom theme JSON ভেঙে গেলে app crash | মাঝারি | `runCatching` + corrupt হলে `aton_dark`-এ fallback (silent, log সহ) |
| R8 | brand রঙ (HTML/Kotlin/OpenAI) ভুলবশত token-এ গিয়ে theme-এ বদলে যাওয়া | মাঝারি | **allow-list**: ওই ৩২টি রঙ token-এ নেব না; `ThemeGuard` test দিয়ে assert |
| R9 | build/test এখানে চালানো যাবে না | **নিশ্চিত** | প্রতি ধাপে `diagnostics` + grep audit; user CI-তে build করবেন |
| R10 | ৩৯টি UI test ভাঙা (testTag/text) | কম | কোনো `testTag` বা user-visible string বদলাব না |

---

## Phase D — Questions (সর্বোচ্চ ৩)

1. **Theme gallery কোথায়?** (a) Settings → App → Appearance → নতুন full-screen sub-page
   【আমার সুপারিশ】, (b) Appearance কার্ডেই expandable, (c) আলাদা top-level route।
2. **দুই-স্তরের migration:** `Theme.kt`-এর API (`LocalAtonColors`, `AtonSemanticColors`) **compat
   রেখে** ধীরে migrate করব (নিরাপদ, পুরনো ১২৪ call-site অটুট), নাকি একবারে নতুন
   `LocalAtonTokens`-এ বদলে ফেলব (পরিষ্কার, কিন্তু বড় diff)?
3. **AntiGem primary `#5865F2`** contrast FAIL করে (৪.০৬)। আমি **`#6B76F5`** + dark on-primary
   প্রস্তাব করছি। ঠিক আছে, নাকি হুবহু `#5865F2` চান (a11y warning দেখিয়ে)?

**STOP** — এই ৩টির উত্তর পেলে Phase E (implement) শুরু করব।
