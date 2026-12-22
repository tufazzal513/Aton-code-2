# ATON CODE — MEMORY INDEX

> এই ফোল্ডার = **কোড-বহির্ভূত সব মেমোরি**। প্রজেক্টের main code কখনো এখানে নয় — সবসময়
> `/storage/emulated/0/ClosedCodeProject/AtonCode/`-এ থাকবে।
> মডেল/চ্যাট/কনটেক্সট হারালে এই ফোল্ডার পড়লেই সব ফিরে পাওয়া যাবে।
> **সর্বশেষ হালনাগাদ: 2026-12-10**

---

## 📁 ফোল্ডার স্ট্রাকচার

```
ClosedCodeProject/
├── AtonCode/                     ← ❗ শুধু সোর্স কোড (main project)
└── memories/                     ← ❗ সব মেমোরি/নোট/scratch
    ├── 00-INDEX.md               ← তুমি এখানে আছ
    ├── 01-project-status.md
    ├── 02-antigem-analysis.md
    ├── 03-antigem-vs-atoncode.md
    ├── 04-decisions-open-questions.md
    ├── 05-workflow-and-gotchas.md
    ├── 06-plan-partd.md
    ├── 07-file-map.md
    ├── 08-session-log.md
    ├── 09-response-format.md     ← ❗ উত্তরের বাধ্যতামূলক কাঠামো
    ├── 10-settings-restructure.md ← Settings পুনর্গঠনের প্ল্যান (AntiGem রেফারেন্স)
    ├── Skills/                   ← Anthropic Agent Skills (রেফারেন্স লাইব্রেরি)
    │   ├── SKILLS-README.md      ← কী রাখা/মুছা হয়েছে + কারণ
    │   ├── anthropics-skills.manifest.tsv
    │   └── anthropics skills/    ← ডাউনলোড করা repo (১৫ স্কিল, SHA-verified)
    ├── analysis/                 ← বাইরের repo-র কাঁচা dump
    │   ├── README.md
    │   └── 2026-12-07_antigem-*.txt
    ├── push-work/                ← push/CI-র scratch ফাইল
    │   ├── README.md
    │   ├── base64/
    │   ├── commit-messages/
    │   ├── blob-shas/
    │   ├── listings/
    │   └── snapshots/
    ├── attachments/              ← ছবি/PDF/স্ক্রিনশট
    │   └── README.md
    ├── AtonCode logo/            ← লোগো সোর্স (ছবি; 2026-12-22 memories/-এ সরানো)
    ├── reference/                ← AntiGem রেফারেন্স ক্লোন (রিপোর বাইরে; 2026-12-22 সরানো)
    ├── d.txt                     ← পুরনো diff ফাইল (2026-12-22 সরানো)
    └── .aton/                    ← bangla-response skill (2026-12-22 সরানো)
```

**মূল নিয়ম:** `AtonCode/`-এ শুধু কোড। বাকি সব কিছু — নোট, লগ, base64, diff,
snapshot, bug_report.txt — `memories/`-এ। Root ফোল্ডার সবসময় পরিষ্কার থাকবে:
শুধু `AtonCode/` আর `memories/`।

---

## 📄 ফাইল তালিকা

### সিদ্ধান্ত ও অবস্থা
| ফাইল | কী আছে |
|---|---|
| `00-INDEX.md` | এই ইনডেক্স + স্ট্রাকচার |
| `01-project-status.md` | Part A–D কী অবস্থায়, কী committed, কী uncommitted |
| `04-decisions-open-questions.md` | নেওয়া সিদ্ধান্ত (D1–D10) + open question (a)–(m) + ঝুঁকি R1–R7 |
| `06-plan-partd.md` | Part D-এর রিভাইজড রোডম্যাপ (Stage 1 / Stage 2) |

### AntiGem বিশ্লেষণ
| ফাইল | কী আছে |
|---|---|
| `02-antigem-analysis.md` | **মূল deliverable** — AntiGem-এর পূর্ণ tech analysis |
| `03-antigem-vs-atoncode.md` | AntiGem বনাম ATON CODE তুলনা + G1–G12 gap |
| `analysis/2026-12-07_antigem-1666-paths.txt` | antigem repo-র সব path (grep-able) |
| `analysis/2026-12-07_antigem-git-tree.json.txt` | পূর্ণ git tree (raw API) |

### কাজের নিয়ম ও ম্যাপ
| ফাইল | কী আছে |
|---|---|
| `05-workflow-and-gotchas.md` | Push workflow, sandbox gotchas, CI log আনার নিয়ম |
| `07-file-map.md` | ATON CODE-এর ফাইল/লাইন ম্যাপ (Part C টেবিল সহ) |
| `08-session-log.md` | প্রতিটা সেশনের সারমর্ম |
| **`09-response-format.md`** | **❗ উত্তরের বাধ্যতামূলক কাঠামো — প্রতিটি টার্নে পড়বে** |

---

## এক নজরে প্রকল্প

**ATON CODE** = on-device AI coding agent (Kotlin + Jetpack Compose)।
- Package: `com.atoncode.app` (১৬ ❌ — **`aton.codes`** করতে হবে, ১০ ✅)
- namespace `com.example` · minSdk 26 · targetSdk 28
- Repo: `tufazzal513/Aton-code-2` (branch **main**) · শেষ push: `05577a9d` (S2-10 ধাপ ৪ —
  App screen; CI `48343377039` ✅ ২১/২১)। আগে: `7267979b` (ধাপ ৩ — Workspace),
  `ed1e10c3` (ধাপ ২ — Terminal), `21e49e83` (ধাপ ১), `40fbaed3` (S2-9),
  `87615aaf` (`build_profile` slim) · `4411a0ea` (মানুষ `bash` চালাতে পারবে ফিক্স)
- Build: GitHub Actions-only (user-এর PC নেই; ফোনে APK build অসম্ভব) — debug APK ১৪৬ MB ⇒ **`arm32-slim` profile (~৪৫ MB) ব্যবহার করো**, full APK truncate হয়
- User-এর ডিভাইস: **32-bit OS, `armeabi-v7a`, CPU `armv8l`** (low-end)
- User-এর ভাষা: **বাংলা** — সব উত্তর বাংলায়, technical term English-এ

## এখনকার লক্ষ্য

> Termux app-কে আর একেবারেই দরকার নেই। কিন্তু **Termux যে প্যাকেজ ম্যানেজারের মাধ্যমে
> (apt/deb) তার প্রায় সব ফিচার ব্যবহার করতে পারছে**, ATON CODE-কেও তাই করতে হবে —
> লো-এন্ড ডিভাইসে। "১০ বাইটের ফাঁক" কৌশলটা বুঝতে হবে → সেটার জন্য antigem প্রজেক্ট এনালাইসিস।

**User-এর চূড়ান্ত নির্দেশ (2026-12-07):**
> `aton.codes` — "এটা দিয়ে যদি হয় তাহলে এটা ব্যবহার কর।
> আর যেভাবে করলে সবচেয়ে বেশি শক্তিশালী হবে সেভাবেই করতে হবে, কঠিন হলেও।"
→ অর্থাৎ **Path B (native Termux prefix, proot বাদ) চূড়ান্তভাবে গৃহীত**।

## তাৎক্ষণিক অবস্থান

| বিষয় | অবস্থা |
|---|---|
| `applicationId` সিদ্ধান্ত | ✅ `aton.codes` গৃহীত, byte-verified, **pushed** |
| `AtonChatComponents.kt` (build breaker) | ✅ Termux-free, brace 0, grep 0 |
| বাকি ৯ ফাইলে Termux reference | ✅ সম্পূর্ণ (৫৩ পরিবর্তন pushed) |
| Part D কোড | 🟡 Stage 1 (prefix core) pushed `20ba694a`; runtime wiring ❌ বাকি |
| Commit/push | ✅ `95adc069` → `c9a5c027` → fixups `20ba694a` → `4668398d` → `1a3307b0` → `ec87ca93`; শেষে CI **green**, artifact ~137.6 MB |
| ⚠️ GitHub token `ghp_…VnWtZ` | ❌ এখনো revoke করা হয়নি — remind করতে হবে |