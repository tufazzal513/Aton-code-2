# MIX_LIST.md — AntiGem → AtonCode per-area porting map

> User decision (2026-12-21): for every ported AntiGem area, record
> "AntiGem path → our file" and "which parts are Aton-original (logo, Aton Gold theme, app name)".

## 1. Theme / colour system (STEP 4A + 4ACCENT)
| AntiGem source | Our file / decision |
|---|---|
| `app/src/main/res/values/themes.xml` — base app theme `Theme.Gemini` (parent `android:Theme.Material.Light.NoActionBar`, splash with centered "Prism mark" on graphite) | Aton tokens: `AtonTokens.kt`, `Theme.kt`, `ThemeDerive.kt`, `IdeColors.kt`; AntiGem's `Theme.Gemini`/Prism graphite → Aton Dark/Prism mark concept, replaced with Aton **gold accent** selectable theme |
| `app/src/main/res/values-night/themes.xml` — `Theme.AntiGem.FloatingTranslucent` (Messenger-style floating translucent window) | Aton original: `ide_light`/`ide_dark` themes; floating window concept adapted to Aton `FloatingWindow`-less design (no Translucent floating window) |
| `app/src/main/res/values/styles.xml` (base Theme.Gemini splash: `splash_colors.xml`, `splash_background.xml`, `splash_prism_animated`, `splash_wordmark`, `splash_ease.xml`) | Aton original splash: centered Aton Prism mark, background `#FF000000` (`aton_splash_background`), no branding image |
| `app/src/main/res/values/miniapp_colors.xml`, `app/src/main/res/values/miniapp_theme.xml`, `miniapp_theme.xml` | Mini-app dark theme — Aton original: mini apps use Aton dark tokens |
| `AtonTokens.kt` | `planAccent`, `status.*`, `code.*`, `line.*`, `text.*`, `status.*` — Aton original (gold selectable theme named "Aton Gold"; AntiGem gold stays "Aton Gold" selectable per decision) |
| **Aton-original**: theme ids `aton_dark`/`aton_light`; app name "Aton Code"; logo assets (`aton_logo_tile`, `aton_logo_transparent`); AntiGem "Prism mark" replaced |

## 2. Logo / launcher / splash / notification
| AntiGem source | Our file / decision |
|---|---|
| `app/src/main/res/drawable/ic_launcher_foreground.xml` (vector `<>` logo) | AntiGem's logo replaced — **Aton original: monochrome-adaptive icon + notification icon `ic_stat_aton` (white transparent) + splash background `#FF000000` (key `aton_splash_background`)** |
| `docs/readme/icon.svg`, `hero.webp`, `docs/readme/` | AntiGem assets — NOT copied wholesale |
| `values-v31/themes.xml`, SplashScreen background | Aton original (`android:icon`, `ic_stat_aton`, `aton_splash_background`) |
| **Aton-original**: logo = AtonCode logo/res, store assets; app name unchanged |

## 3. Strings / app identity
| AntiGem source | Our file / decision |
|---|---|
| `app/src/main/res/values/strings.xml` (AntiGem app strings, links, badges) | **Aton original: app name "Aton Code", our own strings; AntiGem's Discord/WhatsApp/buymemomo badges removed** |
| `strings.xml` badge URLs (git/gh/kotlin/go badges) | Replaced with Aton badge set (`Kotlin-Jetpack Compose`, License, Releases, Download) |
| `AndroidManifest.xml` package/application name | Aton: `com.atoncode.app` (was `com.example`, package rename `aton.codes → com.atoncode.app`) |

## 4. Chat / agents UI (6a–6c — native shell + policy)
| AntiGem source | Our file / decision |
|---|---|
| `app/src/main/java/ai/antigem/.../AgentChatInputBar.kt` etc. | Ported concept (chat composer, model chip, agent controls) adapted to Aton packages `com.atoncode.app.feature/...`; 50 → 231+ tests; Aton original: `SettingsExtrasComponents`, `RunCommandTool`, `AgentCommandPolicy`, `CommandRiskClassifier` |
| Tool registry built-ins | AntiGem ~built-ins → Aton built-ins 16 → 25 with move_file/copy_file/file_stat, storage guards, trash policy, safe writes |
| `AGENTS.md` settings-tagging pattern (`L.a.b.*`, `SearchableSetting(SettingsSection...)`) | Adopted verbatim pattern in Aton SettingsRegistry entries (`CommandsExecutionSectionCard` with `settings_shell_tool_switch`) — Aton original section/keys |

## 5. Editor / IDE chrome
| AntiGem source | Our file / decision |
|---|---|
| `CodeEditorView.kt`, `SyntaxHighlighter.kt`, `EditorColorScheme`, `IdeWorkspaceScreen.kt` | Ported look (~70–80% same), adapted to Aton tokens (`LocalAtonTokens` instead of deprecated `LocalAtonColors`); JetBrains Mono editor kept; Bengali/Devanagari glyph fallback per font |
| `EditorColorScheme.ATON_DARK` → `Aton Dark` (label only) | Aton original enum id/name |

## 6. Terminal / command safety
| AntiGem source | Our file / decision |
|---|---|
| AntiGem command handling (if any — AntiGem wraps agy/opencode/codex harnesses, not a shell product) | Aton original: `AgentCommandPolicy` (AUTO_ALLOW / REQUIRE_APPROVAL / BLOCK), `CommandRiskClassifier`, `ShellCommandParser`, `RunCommandTool`, `ApprovalDiffDialog` |
| **6d-2 (b)**: app-private paths hard-blocked best-effort (`com.atoncode.app`, `/data/data`, `/data/user`, `/data/user_de`, `databases`, `shared_prefs`, `no_backup`, `code_cache`, `lib`, `oat`, `aton_trash`, `write_backup_`, `/proc/self`) with honest wording | Aton original (best-effort text block, NOT a real sandbox) |
| **6d-2 (d)**: minimal child-process env (`buildChildProcessEnvironment`): PATH=/system/bin:/system/xbin, HOME=<project dir>, env cleared; guarded by `isAndroidRuntime` | Aton original; CI container unaffected |
| **Step 11/FUTURE**: 6d-3 Re-run button (`rerun_command_*`), metacharacters `* ? bare $ parens`, long bypass test list | Deferred — Aton original design |

## 7. Storage / file tools (STEP 5)
| AntiGem source | Our file / decision |
|---|---|
| External-file move/copy semantics (cross-platform SAF patterns) | Aton original: `ProtectedPaths` (app data/db/keys/trash, `Android/data\|obb`, traversal, symlink, content URI), `TrashPolicy` (7d/50MB), `SafeWriteSupport` (same-folder temp + atomic rename + rollback), `StorageScreen` honest Android limits |
| `ProtectedPaths.appPrivateStorageMessage` message wording | Aton original; no `targetSdk` bump, no DataStore/Room keys renamed |

## 8. Step 7–8 (editor / GitHub integration)
| AntiGem source | Our file / decision |
|---|---|
| AntiGem GitHub client, git UI | Ported to `AtonCode`-original components when reached; disclosure of any new third-party library names to the user required |
| `docs/`, `extension_docs/`, plugin SDK docs | Reference docs only; Aton keeps its own docs folder; never commit AntiGem wholesale |

---
**Notes:**
- AntiGem repo itself is **GPL-3.0** (`api.github.com/repos/antigem/antigem` → GPL-3.0) — attribution retained in ported docs.
- Reference is fetched outside the repo at `/storage/emulated/0/ClosedCodeProject/memories/reference/antigem` (moved into `memories/` on 2026-12-22; still outside the git repo — only `memories/atoncode/` is mirrored); the whole reference is never committed wholesale.
- Private-repo gate confirmed at first port (2026-12-21): target `tufazzal513/Aton-code-2` was PRIVATE at that moment — first AntiGem-ported commit permitted. **2026-12-22 permanent (RULE R): repo is PUBLIC by user decision** (free-plan GitHub Actions minutes are unlimited on public repos; private = 2,000 min/month). Never flip visibility without an explicit user instruction; never commit real secrets (public visibility).
- No new third-party library names disclosed yet (AntiGem uses its own deps: Kotlin, Jetpack Compose, Go Bridge, etc. — only added ones would be disclosed per rule #3).
