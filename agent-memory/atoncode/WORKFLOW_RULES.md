# WORKFLOW_RULES.md — how every part is executed (authoritative)

Source: user's RESUME protocol, section C (2026-12-13). Supersedes any earlier
"golden rules" wording in PROGRESS.md where they conflict.

## 0. Language
- **সব রেসপন্স/রিপোর্ট বাংলায়** (user instruction, 2026-12-13)। Code, class/function
  names, commit messages, shell commands — English.

## 1. Rhythm
1. **1–2 parts per turn**, sized so they can be *finished* (compiling, pushed).
2. **Push is the LAST action of a part.** Do not wait for CI in the same turn; the
   next turn starts by checking CI (max 2 checks).
3. Never end a turn with half-finished local work that is not recorded in
   `PROGRESS.md` → "NEXT ACTION".
4. If the step limit is hit mid-part, the next turn first finishes what section
   "NEXT ACTION" describes.

## 2. Tool economy
- Batch edits: one `sed`/edit script per part, no whole-file views.
- **Bulk-edit safety (standing rule, 2026-12-13):** after ANY `sed`/regex/bulk
  edit, diff the result against the pre-edit copy (here: no `git`, so keep a
  `.bak`/scratch copy first and `diff` it, or re-read the changed region) and
  compare files + hunk counts with what you intended. Any file or hunk you did
  not intend ⇒ undo it first. Prefer exact old→new string replacement of one
  call site at a time. **Never regex generic syntax** (commas, parentheses,
  common argument names) — that is how E6a broke 9 unrelated factory calls.
- **One** plain-substring grep for all removed symbols.
- **One** `diagnostics` pass per push.
- **One** push per part.
- **No re-analysis:** read `PIVOT_AUDIT.md` (§1 removal map, §4 traps) and the
  impact files (`PIVOT_E3_IMPACT.md`, …) instead of exploring code again. Only
  grep *call sites* of what is being deleted.
- **Import pruning is not a text-count exercise (standing rule, 2026-12-14, ERRORS
  #22):** a `grep -c` per import line is a *hint*, not proof. Compose operator
  imports (`getValue`, `setValue`, `provideDelegate`) are used only via `by` and
  always score 1, so they look unused. Before deleting any import, check the file
  for `by remember` / `by mutableStateOf` / `by viewModels`. An unused import is a
  warning; a missing one is a red CI (the project has no `allWarningsAsErrors`).
- **Always verify the chunked base64 length** against `base64 -w0 … | wc -c`
  before creating a blob, and sample-check remote `contents` `size` after pushing
  (ERRORS #21 — truncated blob).

## 3. grep
- **Plain substring grep only** — `grep -rn "symbol" .` — **never `\b`**, never
  `-E` word boundaries. This device's toybox `grep` silently returns 0 hits for
  `\b` (ERRORS #14, caused a red CI on `ebb34ce9`).
- **One symbol per grep call.** `grep "A\|B"` (and `grep -E "A|B"` in some forms)
  also returns **false 0 hits** on this device (ERRORS #15). Never batch symbols
  into one alternation grep; loop one symbol at a time instead.

## 4. Pre-push proof checklist (this is what has caught every CI failure)
a. plain grep **every removed symbol** in main **and** test sources;
b. **every call site** + **every named argument** + **every `copy()`** of any
   changed class / function / state (this is the #1 compile-error source here:
   ERRORS #13 `launchSelectedRunConfig`, #14 `isRunActive` named arg);
c. XML / `AndroidManifest.xml` / route names / `testTag` strings / service
   declarations;
d. **one** `diagnostics` pass over the touched files;
e. grep-verify every *new* name you use (enum value, key, function, param)
   before using it — "grep-verified names" line in the self-review.

## 5. Failure protocol
- **Same CI error twice → stop and report** (annotations included). Never push
  a state that does not compile. **Never delete a failing test to get green.**
- After any CI failure: read `check-runs/{id}/annotations`, filter
  `annotation_level === "failure"`, fix, push one `S<n>-E<part> fix:` commit.

## 6. Memory duties (every part)
- `PROGRESS.md`: part row (commit id, CI run id, test count) **and** the
  "NEXT ACTION" state block (see RESUME_PROTOCOL §B).
- `VERIFY.md`: numbered check table for the part.
- `ERRORS.md`: every error + lesson.
- Memory updates go **first** in a turn when the turn starts with a decision.

## 7. Git / push
- GitHub Git Database API recipe (blobs → tree with real `base_tree` → commit →
  `PATCH refs/heads/main`), branch `main`, never force-push, never rewrite
  history, no secrets, never commit `gradle.properties`. `memories/` is
  local-only (never committed).
- Commit message convention: `S<n>-E<part>: <summary>` (fixes: `… fix: …`).

## 8. Design steps
Step 4 (look & UI), Step 7 (editor), Step 8 (GitHub) plans must include a short
description of each screen and what the user will see. Questions allowed there.

## 9. Still binding from MASTER_PROMPT_v2.md
License rules (no GPL/AGPL; LGPL needs approval; never copy Clozed Code /
AntiGem / Claude / AI Studio code, strings, icons, logos or names), no Termux,
no in-app APK build/run, no Play-only features, targetSdk stays 28 until Step 11,
honesty about anything untested on device.

## 10. Environment facts (do not rediscover)
- **No** JDK / Gradle / Android SDK / python3 / git on this device ⇒ cannot
  build, run tests or use `git status`. Verification = grep + `diagnostics`
  (syntax only) + GitHub Actions CI.
- Use `edit`/`patch` for memory appends (shell heredoc append fails).
- toybox: `cat -n` unsupported; no `/tmp`; use a project subdir for scratch.
