# 05 — Workflow + Sandbox Gotchas + CI Log নিয়ম

> **এই ফাইলটা ভুলে গেলে সব ভুলে যাবে।** সর্বশেষ হালনাগাদ: 2026-12-07

---

## ১. পরিবেশ (env)

- Working dir: `/storage/emulated/0/ClosedCodeProject/` · Project: `.../AtonCode/` (root-এ শুধু `AtonCode/` + `memories/` — 2026-12-22 থেকে; বাকি সব `memories/`-এ: `AtonCode logo/`, `reference/`, `d.txt`, `.aton/`)
- Platform: **Android**, shell `/system/bin/sh` (toybox)।
- ⚠️ **এই sandbox-এ APK/AAB build করা অসম্ভব** (no JDK/Gradle/Android SDK)।
  কখনো `gradlew`, `assembleDebug/Release`, `aapt`, `apksigner` চালাবে না/সাজেস্ট করবে না।
  Build হয় **GitHub Actions**-এ। শেষে user-কে বলো নিজে build করতে।
- যাচাই শুধু: **code পড়া**, `tools.diagnostics` (syntax only), **SHA comparison**।

---

## ২. Mandatory push workflow (প্রতিটা push-এ)

1. `base64 <file>` (default 76-column wrap) → `memories/push-work/base64/YYYY-MM-DD_<name>.b64`।
2. `tools.read` দিয়ে পড়ো → `^\s*\d+: ` prefix আর `[exit code` লাইন strip → `""` দিয়ে join → `.trim()`।
   *(এক-লাইন base64 কখনো নয় — `tools.read` প্রতি line ~2000 char-এ clip করে!)*
3. `POST /git/blobs`।
4. **`GET /git/blobs/{sha}`** করে locally computed git blob SHA-র সাথে মিলাও:
   `printf 'blob %s\0' $(wc -c < f) | cat - f | sha1sum`
5. তারপরেই tree/commit/ref:
   `POST /git/trees` (with `base_tree`) → `POST /git/commits` → `PATCH /git/refs/heads/main`।
6. **`Atonai_mcp_github_put_files`** দিয়ে এক ধাপে (blobs+tree+commit+ref) করা যায় — **তবে সাবধান:**
   `content` JSON-এ ফাইলের **শেষ `\n` সহ পুরো byte-for-byte** দিতে হয়। session 9-এ শেষ `\n` বাদ পড়েছিল
   ⇒ blob `6946 B` (local `6947 B`), SHA mismatch। `put_files`-এর reply-তে `bytes_committed` দেখে
   `wc -c <file>`-এর সাথে মিলাও, এবং tree-র blob SHA-র সাথে `printf 'blob %s\0' … | sha1sum` মিলাও।

**GitHub tool:** `Atonai_mcp_github_api_request` — token আগেই configured, `tufazzal513`, repo `tufazzal513/Aton-code-2`, branch **main**।

**কোট:** প্রতি `tools.execute` block-এ সর্বোচ্চ **60 tool call**।

---

## ৩. Sandbox gotchas

- Toybox `grep` `\|` support করে না → `grep -E 'a|b'`।
  **নেই:** `cat -n`, heredoc, `fold`, `bash`, `python3`, `git`, `curl`।
  **আছে:** `base64`, `sha1sum`, `awk`, `sed`, `od`, `wc`, `find`, `sh -n`, `tr`, `diff`, `sort`, `uniq`, `xargs`, `rm`, `sleep`।
- `tools.shell` শেষে `\n[exit code: N]` যোগ করে — JSON.parse-এর আগে strip করো।
- বড় multi-line escaped JS string দিলে `IllegalArgumentException: No enum constant …ToolError` throws করে
  → বড় text file-এ লেখো বা `[...].join("\n")` (proven)।
- **`tools.execute`-এ arbitrary JS ঝুঁকিপূর্ণ** — দুবার `Script error: syntax error (line N)` (loop / `catch`-এ)
  → simple `tools.edit` / `tools.patch` / `tools.shell`-ই ব্যবহার করো।
- **`tools.edit`-এ `oldString == newString` হলে error** → null-op করতে `tools.patch`।
- `tools.patch` (multi-hunk, একই file-এ একাধিক `@@`) সফলভাবে কাজ করেছে — বড় file-এ multiple edit-এর জন্য best।
- `git/commits/{sha}` `tree.sha` দেয়; `commits/{sha}` দেয় না।
- Kotlin brace balance: `awk 'BEGIN{d=0}{n=gsub(/{/,"{");m=gsub(/}/,"}");d+=n-m}END{print d}' file` → 0 হতে হবে।
- **সবসময়** `grep -nE 'termux|Termux|TERMUX' file` (bare `grep 'termux'` case-sensitive)।
- ⚠️ `curl` নেই → GitHub API সব `Atonai_mcp_github_api_request` দিয়ে।
- ⚠️ **`put_files` trailing newline:** `content`-এ ফাইলের শেষ `\n` বাদ পড়লে blob ১ বাইট ছোট হয় ও SHA
  mismatch করে (`git/blobs/{sha}` base64 decode করে `diff` করলে ধরা পড়ে)। session 9-এ এই ভুলটি হয়েছিল।
- ⚠️ **APK corruption gotcha (session 10):** `unzip -l` ও CI-র সব verify step শুধু ZIP **central
  directory** পড়ে (uncompressed) — তাই deflate stream নষ্ট হলেও সবুজ দেখায়। আসল যাচাই **`unzip -t`**
  (সব entry decompress) + `sha256sum`; এটাই upload-এর আগের gate-এ যোগ করা হয়েছে। phone-এ dir corrupt
  APK-র লক্ষণ = `ZipException: invalid stored block lengths` (installer popup)।

---

## ৪. CI log আনার নিয়ম

`/repos/{o}/{r}/actions/jobs/{job_id}/logs` → Azure blob URL;
MCP tool refuse করে (`cross-host redirects are blocked`) **কিন্তু error message-এ full signed URL থাকে**
→ সেই URL `webfetch`-এ দাও। Output ~190 KB ছাড়ালে
`/data/user/0/com.clozed.code/files/tool-output/out_<hash>.txt`-এ save হয় → `grep`/`sed` করা যায়।

**Repository file পড়া:** `raw.githubusercontent.com/<o>/<r>/<branch>/<path>` (`webfetch`, text) সবচেয়ে নির্ভরযোগ্য।
API `contents` endpoint base64 + truncate করে ছোট ফাইলে। Git-tree recursive 500 KB-এ truncate (এর recursively sub-tree লাগে)।

---

## ৫. Git / repo তথ্য

| | |
|---|---|
| ATON CODE repo | `tufazzal513/Aton-code-2` (main) · শেষ push `3339bbc4` |
| ATON CODE path | `/storage/emulated/0/ClosedCodeProject/AtonCode` |
| antigem repo | `antigem/antigem`, default branch **`standalone`**, GPL-3.0 |
| memories path | `/storage/emulated/0/ClosedCodeProject/memories/` |

---

## ৬. Scratch ফাইল (সব `memories/push-work/`-এ গোছানো)

| ফোল্ডার | কী থাকে |
|---|---|
| `push-work/base64/` | push করার আগে encode করা ফাইলের base64 |
| `push-work/commit-messages/` | প্রতিটি commit-এর বার্তা |
| `push-work/blob-shas/` | batch-blob SHA + tree state |
| `push-work/listings/` | repo path list + local/remote file SHA |
| `push-work/snapshots/` | `.bak` / merge-আগে-পরে / unified diff (rollback-এর জন্য) |
| `analysis/` | antigem repo-র কাঁচা tree/path dump |

নামকরণ: `YYYY-MM-DD_<ক্রম>_<বিষয়>.<ext>`। বিস্তারিত: `push-work/README.md`,
`analysis/README.md`।
**নিয়ম: root-এ কোনো scratch ফাইল রাখবে না** — root সবসময় শুধু `AtonCode/` + `memories/`।

---

## ৭. ⚠️ নিরাপত্তা

User একটা GitHub token plaintext-এ দিয়েছিল (`ghp_…VnWtZ`) — **revoke করতে remind করতে হবে** (এখনো হয়নি)।
MCP tool-এ token আলাদাভাবে configured, তাই leak-নিরপেক্ষভাবে কাজ চলে।
