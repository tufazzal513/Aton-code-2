# 00-INDEX — memories/atoncode/ (move, never delete)

**READ 00-READ-FIRST.md FIRST**

| File | Purpose |
|---|---|
| `00-READ-FIRST.md` | সেশন শুরুতে পড় — Bengali reply rule, read RESUME_PROTOCOL.md + PROGRESS.md NEXT ACTION, no-guess CI rule, max 2 parts/push |
| `RESUME_PROTOCOL.md` | Saved word for word from user (2026-12-13) — authoritative "what does continue mean" contract |
| `MASTER_PROMPT_v2.md` | v2 MASTER_PROMPT, authoritative design (step order, risks, license rules) |
| `WORKFLOW_RULES.md` | Working rules (section C copied from RESUME_PROTOCOL §C) |
| `STEP6_PLAN.md` | 6a–6d STEP 6 plan (referenced but not present locally — see PROGRESS.md) |
| `PIVOT_AUDIT.md` | PIVOT v2 audit approval |
| `PIVOT_E3_IMPACT.md` | E3 impact analysis |
| `STEP4_SETTINGS_KEYMAP.md` | Step 4 settings keymap |
| `STEP5_PLAN.md` | STEP 5 plan (DONE + CI-green) |
| `STEP2_PLAN.md` | STEP 2 Cleanup plan |
| `STEP4_PLAN.md` | Step 4 plan |
| `LOGO_INVENTORY.md` | Logo inventory |
| `GAP_REPORT.md` | Gap report (search exists — SessionsScreen) |
| `VERIFY_ARCHIVE_1.md` | ARCHIVE: VERIFY.md lines 1–1097 |
| `VERIFY_ARCHIVE_2.md` | ARCHIVE: VERIFY.md lines 1098–1256 |
| `DECISIONS_ARCHIVE_1.md` | ARCHIVE: DECISIONS.md lines 1–455 |
| `ERRORS_ARCHIVE_1.md` | ARCHIVE: ERRORS.md lines 1–23 |
| `ERRORS_ARCHIVE_2.md` | ARCHIVE: ERRORS.md lines 24–386 |
| `PROGRESS_ARCHIVE_1.md` | ARCHIVE: PROGRESS.md lines 1–51 |
| `ERRORS.md` | Error log (#42 TerminalCommandCategory package fix; later 6d compile errors) |
| `DECISIONS.md` | All decisions incl. 2026-12-21 deferred-items entry |
| `MASTER_PROMPT_v1_ARCHIVED.md` | Archived v1 |
| `PIVOT_AUDIT.md` | PIVOT v2 audit |

**Current contents (main, post-archive):**

| File | Lines |
|---|---|
| `PROGRESS.md` | 52–64 (Status table #135–#164 incl. CI #164, NEXT ACTION; line 7 now holds the 2026-12-22 #180 green state + 6d-3 plan) |
| `VERIFY.md` | 1098–1255 (§S4-E6 .. STEP 5 FINAL REPORT) |
| `DECISIONS.md` | 456–476 (2026-12-21 rules + Step 6d deferred items) |
| `ERRORS.md` | 24–386 (#42 TerminalCommandCategory wrong package + environment limits) |

**NEXT ACTION (2026-12-22 LATEST):** `NEXT_PART` — VIS-1 rename green: **#180 `08861dab` success** ("New Features" row + TopAppBar, entry 180; #178/#179 success). **Now doing 6d-3 Re-run button**: `rerun_command_<id>` button on completed `run_command` cards → `SessionDetailViewModel.rerunShellCommand(executionId)` → `AgentRunManager.rerunShellCommand` (dedicated `AgentToolExecutor` over `AgentToolRegistry(includeWorkspaceShellTools = true)`, policy + approval gate, shell-tool switch gate) → `WhatsNewData.RAW` entry 181 দেখার মতো + `ShellCommandRerunTest.kt`. **Every push adds ONE new entry to `WhatsNewData.RAW`** (newest first: date|build|tag|Bengali text; tag `দেখার মতো` or `ভেতরের কাজ`) per RULE V. **Permanent rules 2026-12-22:** RULE V (visible progress + "ফোনে কী দেখবেন" report section) and RULE P (never base64 text in `content`; verify blob sha + first 3 lines after every push) — see `00-READ-FIRST.md` #6–#7, `ERRORS.md` #43. Deferred: Part C Steps 7–8, long bypass list (do NOT start without approval).
