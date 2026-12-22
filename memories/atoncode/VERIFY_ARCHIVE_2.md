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

