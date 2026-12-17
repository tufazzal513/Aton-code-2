# STEP 5 PLAN — Storage access and file tools

> উৎস: `MASTER_PROMPT_v2.md` §STEP 5। লেখা: 2026-12-15 (STEP 4 শেষের পর)।
> Status: **CODE COMPLETE — pushed and verified** — 5a+5b ✅ (`eeed0ec1`, CI #132 success), 5c ✅ (`faad9169` → fix `69d72282`, CI #134 success), 5d ✅ (`ea762968`, CI #135 success, artifact 24,516,858 B), 5e ✅ (`5c14ffda` → fix `3b08b34`; CI #136 `49745036437` failed at unit-test compilation, CI #137 `49745891698` success, artifact `aton-code-debug-apk`)। 5f → Step 9-এ সরানো (Step 5-এর ৫টি part-ই pushed; final report `VERIFY.md` §STEP 5 FINAL REPORT)।

## A. কোড-বেস অডিট (যা ইতিমধ্যেই আছে)

| চাহিদা (STEP 5) | বর্তমান অবস্থা | ফাইল |
|---|---|---|
| একটাই `FileSystemProvider` abstraction | **নেই** (নামটাই নেই) — কিন্তু কার্যত দুই implementation-সহ `ProjectStorageOperations` интерфейс আছে | `core/files/ProjectStorageBackend.kt:17` |
| দুটো implementation (path + SAF) | **আছে**: `LocalDirectoryFileStore(rootDir)` (৯৫) ও SAF delegating class (৩৮৫) | একই ফাইল |
| list/read/write/create/delete/rename/search/info/chunk | **আছে ১৭টির মধ্যে ১১টি** | একই интерфейс |
| path traversal / null-byte প্রতিরোধ | **আছে** — `PathSanitizer.sanitizeRelativePath` | `core/files/PathSanitizer.kt` |
| binary ফাইল refuse | **আছে** — `BINARY_EXTENSIONS` + magic-byte sample check | `ProjectStorageBackend.kt` |
| output size cap | **আছে** — `EDITABLE` 1 MB / `READ_ONLY_CHUNKED` 10 MB / `TOO_LARGE` | একই |
| permission modes (Ask / auto-in-project / auto-everywhere) | **আছে ৪ মোড** (`ASK_EVERY_TIME`, `ALLOW_READ_ONLY`, `ALLOW_FILE_EDITING`, `FULL_PROJECT_ACCESS`) | `DomainModels.kt:72` |
| approval engine + per-project rules + bulk detect | **আছে** (৭৭৮ লাইন, `PermissionEvaluation`) | `core/agent/AgentPermissionManager.kt` |
| Plan mode-এ mutation block | **আছে** (`toolsForMode`) | `AgentToolRegistry.kt` |
| Trash + restore + undo | **আছে** (`deleteWithTrashBackup`, `restoreFromTrash`, `UndoableFileAction.DeleteTrash`) | `ProjectFileOpsEngine.kt:494-655` |
| All-files access | **ঘোষিত** `MANAGE_EXTERNAL_STORAGE` | `AndroidManifest.xml:7-9` |
| SAF folder grant persist | **আছে** `takePersistableUriPermission` | `ProjectFileManager.kt` |

**অভাব (আসল কাজ):**

1. `move` / `copy` / `stat` সরাসরি টুল নেই (rename + write দিয়ে হলে unsafe)।
2. **Trash TTL ৩০ সেকেন্ড** (`maxAgeMs = 30_000L`) — spec চায় restorable Trash; ৩০ সেকেন্ড ব্যবহারিক নয়।
3. **Protected paths list নেই** — `Android/data`, `Android/obb`, অ্যাপের নিজের data, trash নিজে।
4. **`Android/data`/`Android/obb` সীমাবদ্ধতার honest message নেই** — নীরবে ব্যর্থ হয়।
5. **Undo/checkpoint per AI message নেই** — শুধু ফাইল-অপ-ভিত্তিক single undo।
6. **`FileSystemProvider` নামকরণ নেই** — step-এর ভাষায় একটাই নাম দরকার (alias/rename সিদ্ধান্ত)।
7. **permission revoke mid-task detection নেই** (SAF URI হারালে কী হয় অজানা/অপরীক্ষিত)।
8. **atomic write (temp + rename)** নেই — কম স্টোরেজে ফাইল কাটা পড়তে পারে।

## B. পার্ট তালিকা (প্রতিটি আলাদা push + CI)

| পার্ট | কাজ | ঝুঁকি | CI |
|---|---|---|---|
| **5a** ✅ `eeed0ec1` (fix of `c157a97c`) | `FileSystemProvider` = typealias + `ProtectedPaths` pure object (app data/db/keys/trash, `Android/data\|obb`, traversal/symlink/URI) — executor guard সব টুলে + `run_command` cwd | নাম বদলে ২০টি ফাইল ভাঙা | **#132 ✅** |
| **5b** ✅ `eeed0ec1` (fix of `c157a97c`) | Trash TTL ৩০s → ৭ দিন + ৫০ MB cap, oldest-first, cap-এর বড় entry = confirmation; `TrashPolicy` pure + ১৭ JVM টেস্ট | quota/ডিস্ক ভরার ঝুঁকি | **#132 ✅** |
| **5c** ✅ `faad9169` → fix `69d72282` | `move_file`, `copy_file`, `file_stat` — ৩টি নতুন টুল, registry + system prompt + tool-count টেস্ট (২৫/১৬/২৫), external approval + no silent overwrite, ১৩ নতুন JVM টেস্ট (মোট ২৬১) | bulk-op detection-এ পড়তে পারে | **#133 ❌ (test import) → #134 ✅** |
| **5d** ✅ `ea762968` | Honest limits: `Android/data\|obb` ও protected path-এ নির্দিষ্ট error message (what+why+no retry+SAF), permission manager-এ rule-proof DENY, system prompt rule 4c, `StorageScreen` honest limits কার্ড + SAF folder picker বাটন; +৩ test (মোট ২৬৪) | টেক্সট/লেবেল | **#135 ✅** |
| **5e** ✅ `5c14ffda` | `SafeWriteSupport` (same-folder temp → atomic rename + rollback), disk-full/mid-write/rename-exception cleanup, `expectedLastModifiedMs` concurrent-edit check (store + ৩ mutation tool), প্রতি overwrite-এর আগে ১টি TTL/50MB-managed backup entry, SAF atomic-rename limitation documented + backup/restore, +৮ test (মোট ২৭২) | ডেটা হারানোর ঝুঁকি (সতর্ক) | **#136 in progress** |
| **5f** | **→ Step 9** (per-message checkpoint/undo) | নতুন DB/মেমরি | deferred |

**পরামর্শ:** 5a+5b একসাথে (৫a টেস্ট-ভিত্তি, ৫b ছোট), তারপর 5c, 5d, 5e, 5f আলাদা।

## C. ঝুঁকি ও প্রশমন

| ঝুঁকি | প্রশমন |
|---|---|
| `FileSystemProvider` rename-এ ২০ ফাইল ভাঙা | **typealias/subinterface** — call site অপরিবর্তিত (STEP 4-এ PART 6-এর মতো) |
| Trash TTL বাড়ালে ডিস্ক ভরবে | ৭ দিন + মোট সাইজ cap (৫০ MB) + UI-তে "Trash: 12 MB" |
| `move`/`copy` bulk-op হিসেবে ভুলভাবে approval দাবি | skeleton: single-file হলে approval নয় (edit-এর মতো), >৫ ফাইল হলে bulk |
| atomic write Android-এ `renameTo` ব্যর্থ | `Files.move(ATOMIC_MOVE)` fallback + rollback |
| checkpoint মেমরি ফুলে যাওয়া | শুধু শেষ ২০ মেসেজ, প্রতি মেসেজে সর্বোচ্চ ৫ MB |
| SAF URI revoke | প্রতিটি অপারেশনে `SecurityException` catch → নির্দিষ্ট message + re-grant prompt |

## D. উত্তর (user-approved, 2026-12-15)

1. **`FileSystemProvider` = `typealias`** `ProjectStorageOperations`-এর দিকে — আসল rename নয়, ২০ call site অটুট।
2. **Trash: ৭ দিন + ৫০ MB cap**; cap ছাড়ালে **সবচেয়ে পুরনো আগে** ডিলিট; cap-এর চেয়ে **বড় আইটেম permanent-delete-এর আগে user confirmation** (silent নয়)।
3. **5f → Step 9**। **5e-তে শুধু foundation:** প্রতি write-এর আগে আগের version-এর **একটি backup** (same folder বা trash area), trash TTL-এ পরিচ্ছন্ন।

**অতিরিক্ত নিয়ম (user, 2026-12-15):**
- **5a `ProtectedPaths`**: অ্যাপের নিজের data dir, trash, key/token storage, অ্যাপের database protected; প্রতিটি file tool + `run_command`-এর working directory মানবে; টেস্ট: `../`, symlink, case-trick, SAF URI।
- **5c**: `move_file`/`copy_file`-এ source/destination project-এর বাইরে হলে permission; registry + system prompt + description-এ তিনটি টুল (`move_file`, `copy_file`, `file_stat`); **tool-count টেস্ট old/new আপডেট**; name clash = silent overwrite নয়।
- **5d**: `Android/data`/`obb` message = কী blocked + কেন; টুল-ফলাফলে AI-কে "অন্য path দিয়ে retry কোরো না"; UI-তে SAF folder picker suggestion; কখনো silent fail নয়।
- **5e**: temp ফাইল **একই folder**-এ → rename; disk-full/process-death হলেও original অটুট; SAF-এ atomic rename নেই — document + handle; টেস্ট: disk-full, mid-write exception, concurrent edit (version check)।
- **ক্রম:** 5a+5b → 5c → 5d → 5e; এক টার্নে সর্বোচ্চ ২ পার্ট; Step 5 শেষে STEP 5 report + STOP।

## E. Done when (STEP 5)

- প্রতিটি টুল temp ডিরেক্টরিতে টেস্টেড (edge case সহ) ✅
- approval + undo যাচাই ✅
- CI সবুজ ✅
- `Android/data`/`obb` honest limit প্রমাণিত (টেস্ট/মেসেজ) ✅
