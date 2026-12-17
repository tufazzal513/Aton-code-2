# STEP 4 — Look and UI shell — Phase A–D (analyze · plan · risks)

> অবস্থা: **PLAN_PENDING** — কোনো কোড লেখা হয়নি। `MASTER_PROMPT_v2.md` L91–101 = STEP 4।
> আগের ধাপ: STEP 2 (Cleanup) ✅ · STEP 3 (package rename `com.atoncode.app`) ✅।

---

## A. ANALYZE — এখন কী আছে (grep/read-verified)

| বিষয় | অবস্থা |
|---|---|
| টোকেন সিস্টেম | **আগেই শক্ত** — `AtonTokens` (`AtonTokens.kt`) ১০টি গ্রুপ: surface · text · line · accent · status · chat · code · editor · terminal · syntax। `ThemeDerive` একটি ১৪-স্লট `AtonThemeSeed` → পুরো ট্রি বানায়, প্রতিটি টেক্সট/স্ট্যাটাস রঙ `Contrast.ensureContrast` দিয়ে পুশ করা। |
| থিমড রঙ কোথা থেকে আসে | `LocalAtonTokens` (`staticCompositionLocalOf`) + `MaterialTheme.colorScheme` (একই ট্রি থেকে `materialColorScheme()`)। |
| পুরনো compat layer | `LocalAtonColors` / `AtonSemanticColors` (`Theme.kt`) — **১০৬টি use / ৩২টি ফাইল**; `@Deprecated AtonSpacing` (১টি use); `IdeColors` (২৫৯ লাইন, আলাদা)। সরাসরি `LocalAtonTokens` ব্যবহারকারী মাত্র **৩টি ফাইল**। |
| কালার-লিটারেল নিষেধ | `ThemeGuardTest` — `Color(0x…)` অ্যালাউ-লিস্টের বাইরে থাকলে টেস্ট ফেল। অ্যালাউ: `core/ui/theme/*`, `FileTypeIcon`, `AtonCards`, `ProjectTreeComponents`, `SyntaxHighlighter` — **এই ৫টি ছাড়া বাকি সব ফাইল ইতিমধ্যেই literal-free**। |
| টাইপোগ্রাফি | `Type.kt` (১২৯ লাইন): Inter (sans) + JetBrains Mono (কোড), `AtonTypography` + `AtonMonoTypography`। |
| radius/spacing | `AtonDimens` (xs4/sm8/md12/lg16/xl24; radiusSm8/Md12/Lg16/pill) — কিন্তু `RoundedCornerShape(` সরাসরি **৬৯৮ বার**, `AtonDimens` মাত্র ৮ বার। |
| স্ক্রিন | chat: `ChatHomeScreen`, `SessionDetailScreen` (1066), `ChatComposer` (579), `ChatMessageItem` (830), `AtonChatComponents` (1476, ১৬ fun)। drawer: `navigation/AtonAppDrawer.kt` (260)। settings: `SettingsScreen` (1522) + `SettingsAppScreen`/`SettingsExtrasComponents`/`ThemeGalleryScreen`/`ThemeEditorDialog`। |
| বিল্ট-ইন থিম | `BuiltInThemes`: `Dark` (নাম "ATON Dark", primary #6B76F5 নীল) ও `Light` ("ATON Light", primary #4752C4)। seed id `aton_dark`/`aton_light`। |
| theme mode | `ThemeMode { SYSTEM, LIGHT, DARK }`; `ThemeManager` DataStore-এ `active_theme_id`/`custom_themes_json`/`theme_mode` রাখে। |
| Material You | **নেই** — `dynamicColor`/`Material You` শব্দও কোথাও নেই। Settings > Appearance-এ এখন শুধু Theme segmented + "Theme gallery" + App language। |
| wallpaper clutter | **নেই** (`wallpaper` = 0 hit) — v2-এর "wallpaper clutter remove" শর্ত আগেই পূরণ। |
| পুরনো theme নাম | লেবেলে "ATON Dark"/"ATON Light" (হেডিং caps); `Color.kt`-এ "ATON CODE obsidian developer aesthetic" কমেন্ট; drawer subtitle **"mini Android Studio"**। |

**উপসংহার:** STEP 4 মূলত (১) nil-থেকে-নতুন তেল-রঙা প্যালেট + (২) স্ক্রিনে টোকেন প্রয়োগ + (৩) Material You অপশন + (৪) পুরনো compat/নাম পরিষ্কার। নতুন টোকেন *সিস্টেম* বানাতে হবে না — সেটা আগেই আছে।

---

## B. PLAN

### B1. স্ক্রিন — ব্যবহারকারী যা দেখবেন

- **Chat (হোম / session detail):** নরম background, অ্যাসিস্ট্যান্টের উত্তর **বাবল ছাড়া** সরাসরি background-এ প্লেইন টেক্সট; ব্যবহারকারীর মেসেজ হালকা গোলাকার bubble-এ। কোড ব্লকে উপরে-ডানে **Copy**। "Thinking" একটি **collapsible** সারি। tool-call (file read/write/command) ছোট **expandable row** + স্ট্যাটাস আইকন (✓ / ✗ / ⏳)। অনুমোদন দরকার হলে **approval card** — Allow / Deny। খালি অবস্থায় বন্ধুত্বপূর্ণ empty state ("Start a new chat"), লোডিংয়ের সময় skeleton, error হলে পরিচ্ছন্ন কার্ড (raw stack trace নয়)।
- **Input bar (composer):** নিচে বৃত্তাকার বার; বামে **+** (attach), ডানে **send/stop**; ভেতরে multiline টেক্সট; উপরে ছোট **model chip** ও **Plan/Act** টগল।
- **Drawer:** বাঁ দিকের সাইডবার — top-এ **New chat**, নিচে **সার্চ**, **তারিখ অনুযায়ী grগ করা chat তালিকা**, তারপর Projects · Browser/Preview · Settings; পুরনো কাঠামোই, শুধু restyle।
- **Settings home:** এখনকার ৫টি section (General · AI · Develop · Data · System) কার্ড-তালিকা; **Appearance** পেজে Theme segmented + Theme gallery + **Material You** (শুধু Android 12+)।
- **Theme gallery:** "Aton Light" · "Aton Dark" কার্ড, প্রতিটির mini preview; custom theme duplicate/edit/delete অটুট। (পুরনো themed নাম/ wallpaper নেই, যোগ করার দরকার নেই।)

### B2. প্যালেট (নির্বাচিত — কনট্রাস্ট JS দিয়ে যাচাই করা)

**Accent প্রার্থী (v2 part 4-ACCENT, 2026-12-15 — লোগোর সোনালি রঙের সাথে মেলাতে teal বাতিল):**

| প্রার্থী | Light | Dark | text-on-accent (L/D) | accent-vs-bg (L/D) | রায় |
|---|---|---|---|---|---|
| **GOLD (নির্বাচিত)** | `#945E00` | `#F4C97A` | **5.44 / 11.75 ✅** | 5.17 / 11.63 ✅ | লোগোর gold/black-এর সাথে মেলে |
| (পুরনো, বাতিল) TEAL | `#2F6F6A` | `#5FB8AE` | 5.83 / 8.33 ✅ | 5.54 / 7.72 ✅ | লোগোর সাথে সংঘাত — user-নির্দেশে বদলানো হয়েছে |

> ⚠️ **Accent-এর চূড়ান্ত সিদ্ধান্ত (4-ACCENT):** Light `#945E00` (onAccent `#FFFFFF`), Dark `#F4C97A`
> (onAccent `#1A1408`)। JS-গণনা (এই সেশনে পুনঃযাচাই): light onAccent **5.44**, accent/bg **5.17**,
> accent/card **4.87**, onAccentContainer **8.14**; dark onAccent **11.75**, accent/bg **11.63**,
> accent/surface **10.73**, accent/card **9.98**, onAccentContainer **8.53** — সব ≥ 4.5 ✅।
> `primaryContainer` ডেরাইভড: light `#EAE0CF` (text 13.18), dark `#383329` (10.57)।

**Status palette (4-ACCENT, লোগো-সামঞ্জস্যপূর্ণ):**

| role | Light | ratio vs bg | Dark | ratio vs bg |
|---|---|---|---|---|
| success | `#1F7A4D` | 5.05 | `#4ADE80` | 10.39 |
| **warning** | `#A83A00` (hue 21) | 6.10 | `#FF9A62` (hue 21) | 8.67 |
| danger | `#B3261E` | 6.21 | `#F87171` | 6.55 |
| info (পুরনো teal) | `#2F6F6A` | 5.54 | `#5FB8AE` | 7.72 |

> **warning ইচ্ছাকৃতভাবে accent (hue 38–39) থেকে আলাদা hue 21-এ** — danger (hue 0–3)-এর সাথেও মেশে না।
> রঙ একা কখনো অর্থ বহন করবে না: প্রতিটি status-এ আইকন + টেক্সট লেবেল থাকবে।

**"ATON Light" seed (১৪ স্লট):**

| slot | hex | slot | hex |
|---|---|---|---|
| background | `#FAF9F7` (warm off-white) | text | `#1C1B19` |
| surface | `#FFFFFF` (cards) | textSecondary | `#5C5953` |
| card | `#F4F2EE` | primary | `#945E00` |
| surfaceVariant | `#D2CCC2` (borderও) | secondary | `#7A5A2E` |
| | | tertiary | `#6E5468` |
| success | `#1F7A4D` | warning | `#8A5A00` |
| danger | `#B3261E` | info | `#1A6B8A` |
| codeBackground | `#F4F3F0` | | |

**"ATON Dark" seed:**

| slot | hex | slot | hex |
|---|---|---|---|
| background | `#14161A` | text | `#ECEBE8` |
| surface | `#1B1E23` | textSecondary | `#A8A9A6` |
| card | `#21242A` | primary | `#F4C97A` |
| surfaceVariant | `#343940` | secondary | `#BFA07A` |
| | | tertiary | `#C0A0B8` |
| success | `#4ADE80` | warning | `#E8B44A` |
| danger | `#F87171` | info | `#5CC8E8` |
| codeBackground | `#101216` | | |

**Derived টোকেন যাচাই (ThemeDerive-এর হুবহু অঙ্ক, গোলমাল ছাড়াই সব ✅):**

| টোকেন | Light | ratio | Dark | ratio |
|---|---|---|---|---|
| text/bg | `#1C1B19` | 16.36 | `#ECEBE8` | 15.19 |
| textSecondary/bg | `#5C5953` | 6.63 | `#A8A9A6` | 7.67 |
| text.muted/bg | (derived) | 4.95 | (derived) | 5.54 |
| onAccent | `#FFFFFF` on `#945E00` | 5.44 | `#0B0C10` on `#F4C97A` | 11.75 |
| accent/bg | `#945E00` | 5.17 | `#F4C97A` | 11.63 |
| line.border/bg | `#D2CCC2` | 1.52 | `#343940` | 1.56 |
| status.success/bg | `#1F7A4D` | 5.05 | `#4ADE80` | 10.39 |
| status.warning/bg | `#A83A00` | 6.10 | `#FF9A62` | 8.67 |
| status.danger/bg | `#B3261E` | 6.21 | `#F87171` | 6.55 |
| chat.userBubble text-on | `#1C1B19` on `#F3EEE5` | 14.91 | `#ECEBE8` on `#4B4436` | 8.12 |
| code.onBackground/code | `#1C1B19` | 15.51 | `#ECEBE8` | 15.73 |

আরও: `primaryContainer`, `surfaceHigh`, `infoContainer`, `thinkingBackground`, `code.inlineBackground` — সবই ডেরাইভ হবে এবং ≥4.5 (বা border-এ ≥1.4) পাস করবে। **প্রতিটি জোড়া যাচাই করা হয়েছে।**

### B3. Typography / spacing / radius টোকেন

- **Font family অপরিবর্তিত:** Inter (UI) + JetBrains Mono (কোড/পাথ/model id/token count)। শুধু scale-টা টোকেন আকারে ঘোষণা করা হবে: `display 28/34`, `title 20/26`, `body 15/22`, `bodySmall 13/19`, `label 12/16`, `mono 13/19`। (Inter-এ বাংলা glyph নেই; `app_language=bn` আজও fallback-নির্ভর — অপরিবর্তিত, ফলে নতুন কাজ নয়।)
- **Spacing:** `AtonDimens` অটুট (`xs 4 · sm 8 · md 12 · lg 16 · xl 24`, + প্রস্তাবিত `xxl 32`); নতুন স্ক্রিন `AtonDimens` ব্যবহার করবে (পুরনো `AtonSpacing` deprecated alias রেখে দেওয়া)।
- **Radius:** `AtonShapes` অটুট + `AtonDimens.radiusSm/Md/Lg/Pill` (8/12/16/999); ধীরে ধীরে literal `RoundedCornerShape(n)` → টোকেন (ছোট ছোট, ভাঙবে না)।

### B4. পার্ট তালিকা (প্রতিটি আলাদা compile করে)

1. **Tokens + themes** — `BuiltInThemes.Light/Dark` seed swap (নতুন teal প্যালেট, নাম ঠিক "Aton Light"/"Aton Dark"), `Theme.kt` bootstrap/fallback seed, `ThemeManager` অপরিবর্তিত; **Material You** `dynamic_theme_enabled` প্রেফ-কী + Settings > Appearance টগল (শুধু `SDK_INT>=31`) + `Theme.kt`-এ API-31 dynamicColorScheme ব্রাঞ্চ (ডিফল্ট **off**); `ThemeSystemTest`-এর সংখ্যা ইচ্ছাকৃতভাবে আপডেট; `ThemeGuardTest` অ্যালাউ-লিস্ট অপরিবর্তিত।
2. **Chat screen** — `ChatMessageItem.kt` · `AtonChatComponents.kt` · `SessionDetailScreen.kt`: plain-text assistant, soft user bubble, collapsible thinking, compact tool rows + status icon, Allow/Deny approval card, empty/loading/error state টোকেনে।
2b. **4-LOGO-a (logo resources)** — `AtonCode logo/`-এর `res/` → `app/src/main/res` (launcher icon mdpi–xxxhdpi + adaptive XML + monochrome + `ic_stat_aton` + `aton_logo_tile`/`_transparent` + `splash_icon` + `values/ic_launcher_background=#000000`)। পুরনো `drawable/ic_launcher_*.xml` + `mipmap-anydpi-v26/ic_launcher*.xml` সরানো; `setSmallIcon` → `R.drawable.ic_stat_aton` (2 জায়গা); splash-এ `splash_icon`। **`targetSdk`/থিম-রঙ অপরিবর্তিত।**
2c. **4-LOGO-b (in-app logo)** — ✅ `a5e8fe01` (CI #120)। drawer header-এ ছোট `aton_logo_tile` (32dp, shared `AtonLogoImage`) + About কার্ডে Info আইকনের বদলে 56dp tile + chat empty state-এ 64dp (পুরনো drawn badge সরানো); light-এ tile, dark-এ transparent; tint নেই; `contentDescription = "AtonCode logo"`। `store/` → `store-assets/` (`app/src`-এর বাইরে)। README নেই → তৈরি হয়নি।
2d. **4-ACCENT (teal → gold-amber)** — 4-LOGO-a-র পরে, 4-LOGO-b-র আগে (user নির্দেশ 2026-12-15)। শুধু accent family: Light accent `#945E00` / onAccent `#FFFFFF` / container `#F5E8CB` / onContainer `#5C3D00`; Dark accent `#F4C97A` / onAccent `#1A1408` / container `#3A2E14` / onContainer `#F4C97A`। neutral সিড অপরিবর্তিত। `warning`-কে accent থেকে আলাদা (অরেঞ্জ-লাল অ্যাম্বার) + আইকন/লেবেল; পুরনো teal → `info`। `ThemeSystemTest`/`ThemeGuardTest` ইচ্ছাকৃত আপডেট + নতুন accent-pair গার্ড টেস্ট। **লোগো ফাইল অপরিবর্তিত।**
3. **Input bar** — `ChatComposer.kt`: গোলাকার বার, multiline, + attach, model chip, Plan/Act টগল, send/stop; `imePadding()` যোগ (কীবোর্ড যেন বার ঢাকতে না পারে)। ✅ **3a `f669138c` (CI #121)** টোকেন মাইগ্রেশন + pill-এ `chat.input*`; **3b `c9a5fd6f` (CI #122)** model chip top bar → composer (tag `model_selector_pill` অটুট, 128dp cap ≈ 39% bar, `minimumInteractiveComponentSize` ≥48dp, এক-লাইন Row ⇒ send/stop চাপা পড়ে না)।
4. **Drawer** — `navigation/AtonAppDrawer.kt` (+ `ChatHomeScreen` top bar): restyle, **তারিখ-ভিত্তিক chat গ্রুপিং**, branding subtitle বদল। ✅ **4a `fdcb5d18` (CI #123)** pure `core/time/RelativeDayBucket.kt` (`java.util.Calendar`+`TimeZone`, Hinnant `days_from_civil`; Today/Yesterday/Previous 7 days/Older; 8 JVM টেস্ট, 223→231) — **4b `427fae34` (CI #124)** drawer `LocalAtonTokens` restyle, `remember(filtered)`-এ গ্রুপিং, header keys `header_today/header_yesterday/header_7d/header_older`, selected = accent bar + bold (শুধু রঙে নয়), row ≥48dp, subtitle **"Code with AI"**; সব testTag অটুট।
5. **অন্য স্ক্রিন** — `SessionsScreen`, `ProjectsScreen`, Settings home + subscreens, Browser/Preview; empty/loading/error টোকেনে। ✅ **5a+5b `84d2e6af` (CI #125 `49554802289`)** — shared `AtonFeedback.kt` (`EmptyState`/`LoadingIndicator`/`AtonCardSkeleton`, ২০+ call site) + `SessionsScreen`/`ProjectsScreen`; **5c `e0119dcc` (CI #126)** — `SettingsScreen` + `BrowserScreen` (console WARNING `tertiary`→`status.warning`) + `SettingsAppScreen`। পাঁচ স্ক্রিনে `Color(0x…)` আগেই **০** ছিল ⇒ কাজটি ছিল `LocalAtonColors` compat সরানো + টোকেন সরাসরি পড়া; টেস্ট 231 অটুট।
6. **পুরনো নাম/সাপোর্ট পরিষ্কার** — ✅ **6a `618348aa` (CI #127)** `AtonCards.kt` + `SettingsExtrasComponents.kt` + `cards/AiCards.kt`; **6b `4f5e9bd1` (CI #128)** `feature/github/*` (৫) + `feature/providers/*` (৫); **6c `d140cc91` (CI #129)** chat ডায়ালগ (৫) + `BackgroundWorkDialog` + `StorageScreen`; **6d `383788f0` (CI #130)** `AtonSpacing` deprecated alias সরানো + `Color.kt` (৩৪ legacy const, zero-ref) ডিলিট + `ThemeGuardTest` allow-list 10→9 + `decl.tmp` ডিলিট।
   **⚠️ DEFERRED TO STEP 7 (user নির্দেশ 2026-12-15):** editor/* ও IDE ফাইল (`CodeEditorView.kt`, `ProjectEditorChrome.kt`, `ProjectSubScreens.kt`, `IdeColors.kt`, `IdeWorkspace*`, `IdeBottomPanel*`, `IdeStartPage.kt`, `IdeWorkspaceBars.kt`) এখনো `LocalAtonColors` compat পড়ে — Step 7-এর editor rebuild সেগুলো প্রতিস্থাপন/মুছবে, তাই **এই পার্টে ছোঁয়া হয়নি**। **`LocalAtonColors`/`AtonSemanticColors`/`semanticFrom`-এর চূড়ান্ত ডিলিট = Step 7-এর শেষ ধাপ** (Step 7 checklist-এ লিখিত)।

---

## C. RISKS

| ঝুঁকি | সম্ভাবনা | প্রশমন |
|---|---|---|
| `ThemeGuardTest` ফেল (নতুন literal cosmetic) | মাঝারি | শুধু টোকেন ব্যবহার; প্রতিটি পার্টে আপলোডের আগে `grep 'Color(0x'`. |
| `ThemeSystemTest`-এর সংখ্যা সরে যাওয়া | উচ্চ (নিশ্চিত) | ইচ্ছাকৃতভাবে নতুন প্যালেটে আপডেট + রিপোর্টে উল্লেখ। |
| `LocalAtonColors` সরানোয় ৩২টি ফাইল ভাঙা | মাঝারি | compat পার্ট 6-এ, সব call site আগে `LocalAtonTokens`-এ নেওয়ার পর; প্রতিটি symbol আলাদা grep। |
| Material You `dynamicColorScheme` কো মিন/ম্যাক্স SDK | কম | `minSdk 26` ⇒ `SDK_INT>=31` গার্ড; ডিফল্ট off; কোনো টেস্টই MY-নির্ভর নয়। |
| `surfaceVariant` একইসাথে variant-surface ও border | কম | নির্বাচিত light/dark value 1.5+ কনট্রাস্ট দেয় (1.4 থ্রেশহোল্ড)। |
| `text.muted` ডেরাইভে `hover()` একে secondary-র চেয়ে *বেশি* উঁচু করে ফেলে (pre-existing quirk) | কম | পার্ট 1-এ `ThemeDerive`-এর muted গণনা ঠিক করার প্রস্তাব (secondary বনাম background-এর মাঝে), ≥4.5 রেখে; নাহলে আগের মতোই রাখা। |
| ব্যানার/status-bar আইকন রঙ | কম | `Theme.kt`-এ `isAppearanceLightStatusBars` আগেই পাবলেট-নির্ভর; টোকেন বদলালে স্বয়ংক্রিয়। |
| কীবোর্ড input bar ঢাকা | মাঝারি | পার্ট 3-এ `imePadding()` + `navigationBarsPadding()`। |
| লম্বা চ্যাটে recomposition | কম | `LazyColumn` `key` অটুট (আগেই আছে); নতুন কিছু ইচ্ছাকৃত নয়। |
| ট্যাবলেট/বড় স্ক্রিন | কম | এখন phone-first; বড়-স্ক্রিন refactor STEP 4-এর বাইরে (নোট রাখা)। |

---

## D. QUESTIONS (বাংলা ব্লক — max 3, সুপারিশ সহ)

নিচের চ্যাট রিপোর্টের `📨 CLAUDE-কে পাঠান:` ব্লক দেখুন। সুপারিশ: (১) প্রার্থী **A** অনুমোদন; (২) পার্ট 1-কে **1a (প্যালেট/টোকেন) + 1b (Material You)** ভাঙা; (৩) পার্ট 6-এ compat ঠিক **ডিলিট** করা (rewire-এর পরে)।

**STOP — PLAN_PENDING।** "continue" বললে সুপারিশগুলো approved ধরে পার্ট 1a থেকে শুরু করব।
