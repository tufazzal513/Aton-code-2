# LOGO_INVENTORY — every place the app icon / logo is referenced

> 4-LOGO-a (resources) ও 4-LOGO-b (in-app) পার্টের আগে করা ইনভেন্টরি।
> **পদ্ধতি:** এক সিম্বল প্রতি এক `grep` (plain substring; `\b`/`\|` কখনো নয়, ERRORS #14/#15/#26)।
> **স্কোপ:** `app/src/main` (sources + manifest + res), `app/src/test`, repo docs/CI।

## SOURCE — `/storage/emulated/0/ClosedCodeProject/memories/AtonCode logo/` (2026-12-22-এ `ClosedCodeProject/AtonCode logo/` থেকে সরানো)

⚠️ তালিকা করে পাওয়া গেছে: **`aton_logo_assets/` wrapper ফোল্ডার নেই** এবং **`atoncode-glow-512.svg` নেই**।
`res/` ও `store/` **সরাসরি** এই ফোল্ডারে। মূল SVG = `/storage/emulated/0/Download/atoncode-glow-512.svg`
(ব্যবহার **নিষিদ্ধ** — README-অনুযায়ী raster PNG + solid black background), ZIP =
`/storage/emulated/0/Download/aton_logo_assets.zip` (ব্যবহার নিষিদ্ধ)। **user 2026-12-15-এ নিশ্চিত করেছেন:
`res/` ও `store/` সরাসরি ব্যবহার করতে হবে, SVG/ZIP নয়।**

| ফাইল | বাইট |
|---|---|
| `res/drawable-mdpi/ic_launcher_foreground.png` | (mdpi) |
| `res/drawable-mdpi/ic_launcher_monochrome.png` | (mdpi) |
| `res/drawable-mdpi/ic_stat_aton.png` | (mdpi) |
| `res/drawable-hdpi/…` (foreground/monochrome/stat) | |
| `res/drawable-xhdpi/…` | |
| `res/drawable-xxhdpi/…` | |
| `res/drawable-xxxhdpi/…` | |
| `res/drawable-nodpi/aton_logo_tile.png` | 82,727 |
| `res/drawable-nodpi/aton_logo_transparent.png` | 94,762 |
| `res/drawable-nodpi/splash_icon.png` | 122,415 |
| `res/mipmap-mdpi/ic_launcher.png` + `ic_launcher_round.png` | |
| `res/mipmap-hdpi/…` `xhdpi/…` `xxhdpi/…` `xxxhdpi/…` | 17,101 / 18,968 (xxxhdpi) |
| `res/mipmap-anydpi-v26/ic_launcher.xml` + `ic_launcher_round.xml` | 338 each |
| `res/values/ic_launcher_background.xml` (`#000000`) | 121 |
| `store/play_store_icon_512.png` | 82,919 |
| `store/aton_logo_master_1254.png` | 642,356 |

`res/` মোট ≈ **637 KB** · `store/` মোট ≈ **712 KB** · ফোল্ডার+misc ≈ 1.47 MB।

## A. বর্তমান app-এর launcher/icon রিসোর্স (`app/src/main/res`)

| path | কী | 4-LOGO-a-তে করণীয় |
|---|---|---|
| `drawable/ic_launcher_background.xml` | shape rectangle, `#0B0E13` | **DELETE** (প্যাকে এ নামের PNG-bg/цвет আলাদা) |
| `drawable/ic_launcher_foreground.xml` | vector, নীল `#3B82F6` `</>` | **DELETE** (প্যাকে PNG foreground আসবে) |
| `mipmap-anydpi-v26/ic_launcher.xml` | adaptive: bg+fg (monochrome **নেই**) | **REPLACE** (প্যাকে monochrome সহ) |
| `mipmap-anydpi-v26/ic_launcher_round.xml` | adaptive: bg+fg | **REPLACE** |
| `values/colors.xml` | `aton_background_dark`, `aton_primary_blue` | **রাখা** (থিম-রঙ; ছোঁয়া যাবে না) |
| `values/themes.xml` | `Theme.AtonCode` + `Theme.AtonCode.Splash` | splash আইকন বদলাবে (§D) |
| `drawable-v24/…` | **নেই** (grep = 0) | — |
| `values/ic_launcher_background.xml` | **নেই** (grep = 0) | প্যাক থেকে আসবে (#000000) |

## B. Manifest (`app/src/main/AndroidManifest.xml`)

| line | content | করণীয় |
|---|---|---|
| 37 | `android:icon="@mipmap/ic_launcher"` | **সঠিক — অপরিবর্তিত** |
| 40 | `android:roundIcon="@mipmap/ic_launcher_round"` | **সঠিক — অপরিবর্তিত** |
| 48 | `android:theme="@style/Theme.AtonCode.Splash"` | splash থিম (আইকন §D) |

## C. Notification small icons

| file:line | content | করণীয় |
|---|---|---|
| `core/background/AgentBackgroundNotificationHelper.kt:100` | `.setSmallIcon(R.drawable.ic_launcher_foreground)` | **→ `R.drawable.ic_stat_aton`** |
| `core/background/AgentBackgroundNotificationHelper.kt:138` | `.setSmallIcon(R.drawable.ic_launcher_foreground)` | **→ `R.drawable.ic_stat_aton`** |

`setLargeIcon` = **0 hit**। `ic_stat` নামে বর্তমান app-এ কিছু নেই।

## D. Splash

| file:line | content |
|---|---|
| `res/values/themes.xml:7` | `<style name="Theme.AtonCode.Splash" parent="Theme.SplashScreen">` |
| `res/values/themes.xml:8` | `windowSplashScreenBackground = @color/aton_background_dark` |
| `res/values/themes.xml:9` | `windowSplashScreenAnimatedIcon = @mipmap/ic_launcher` |
| `res/values/themes.xml:10` | `postSplashScreenTheme = @style/Theme.AtonCode` |
| `MainActivity.kt:9` | `import androidx.core.splashscreen...installSplashScreen` |
| `MainActivity.kt:19` | `installSplashScreen()` |
| `AndroidManifest.xml:48` | `android:theme="@style/Theme.AtonCode.Splash"` |

`androidx.core:core-splashscreen` লাইব্রেরি ইতিমধ্যেই ব্যবহৃত ⇒ `Theme.SplashScreen` attribute
(`windowSplashScreenBackground`/`AnimatedIcon`/`postSplashScreenTheme`) আগেই কাজ করছে; **`values-v31`
আলাদা করার দরকার নেই** (library নিজেই compat করে)। ⇒ `splash_icon` + কালো background এখানেই সেট করা যাবে,
**`targetSdk` না বাড়িয়েই**।

## E. কোডে logo/icon ব্যবহার (grep)

| symbol | hits |
|---|---|
| `@mipmap` | themes.xml:9 · Manifest:37,40 (মোট ৩) |
| `R.mipmap` | **0** |
| `R.drawable.ic_` | AgentBackgroundNotificationHelper.kt:100,138 (২) |
| `painterResource` | **0** |
| `setSmallIcon` | AgentBackgroundNotificationHelper.kt:100,138 (২) |
| `setLargeIcon` | **0** |
| `Image(` | `ChatComposer.kt:429` (pick-image ক্লিক), `SettingsExtrasComponents.kt:1402` (`AsyncImage`, provider icon), `ProjectMediaPanes.kt:219` (media preview) — **লোগো-সম্পর্কিত নয়** |
| `"logo"` | **0** |

## F. In-app logo-এর সম্ভাব্য জায়গা

| place | file:line | বর্তমান অবস্থা | 4-LOGO-b-তে |
|---|---|---|---|
| Drawer header | `navigation/AtonAppDrawer.kt:88–100` | শুধু টেক্সট "AtonCode" + subtitle "mini Android Studio" | ✅ 32dp `AtonLogoImage` (helper, light/dark) |
| About কার্ড | `feature/settings/SettingsExtrasComponents.kt:1042–1081` (`AboutSectionCard`) | `TintedIconTile(Icons.Rounded.Info)` | ✅ 56dp `AtonLogoImage` |
| Settings app header | `feature/settings/SettingsAppScreen.kt:87` → `AboutSectionCard()` | উপরের কার্ডই | ✅ একই |
| Chat empty state | `feature/chat/SessionDetailScreen.kt:589` | **ছিল** — drawn `AtonLogoBadge(88.dp)` (inventory ভুলবশত "নেই" বলেছিল) | ✅ 64dp `AtonLogoImage` |
| Onboarding | `feature/sessions/SessionsScreen.kt` | টেক্সট-ভিত্তিক; লোগো নেই | নেই |
| Licences dialog | `feature/settings/SettingsDialogsHost.kt` | ফন্ট ক্রেডিট টেক্সট | লোগো দরকার নেই |

## G. Repo docs / CI

| item | status |
|---|---|
| `README.md` | **নেই** (repo root-এ কোনো README নেই) |
| `store-assets/` | **নেই** — 4-LOGO-b-তে তৈরি হবে (`app/src`-এর বাইরে, compile হবে না) |
| `.github/workflows/android-debug-build.yml` | লোগো-রেফারেন্স নেই; artifact নাম `aton-code-debug-apk` অপরিবর্তিত থাকবে |
| tests | `ic_launcher`/`logo` রেফারেন্স **০** (কোনো টেস্ট ভাঙবে না) |

## পুশ-পূর্ব চেক (4-LOGO-a)

- [ ] `drawable/ic_launcher_background.xml` + `drawable/ic_launcher_foreground.xml` ডিলিট হয়েছে
- [ ] প্রতি density-তে `ic_launcher`/`ic_launcher_round`/`ic_launcher_foreground`/`ic_launcher_monochrome`/`ic_stat_aton` **ঠিক একবার** (duplicate-resource trap)
- [ ] Manifest `@mipmap/ic_launcher` + `@mipmap/ic_launcher_round` অপরিবর্তিত
- [ ] `setSmallIcon` দুটোই `R.drawable.ic_stat_aton`
- [ ] `splash_icon` সেট, background কালো, `targetSdk` = 28 (অপরিবর্তিত)
- [ ] `themes.xml`/`colors.xml`-এ থিম-রঙ অপরিবর্তিত
- [ ] APK আকার পরিবর্তন ≤ ~1 MB (আগে 23,955,046 B)
