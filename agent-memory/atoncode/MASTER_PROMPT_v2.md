# ATONCODE — MASTER PROMPT v2 (PIVOT)

This prompt REPLACES MASTER_PROMPT v1. Read all of it. Then do section 0. Then work step by step.

---

## 0. FIRST ACTION

1. Save this whole prompt, word for word, in your memories folder as `atoncode/MASTER_PROMPT_v2.md`. Rename the old prompt there to `MASTER_PROMPT_v1_ARCHIVED.md` (do not delete it).
2. Keep using the same memory files: `PROGRESS.md`, `DECISIONS.md`, `ERRORS.md`, `VERIFY.md`.
3. Add to `DECISIONS.md` a "PIVOT v2" section with every decision in section 1.
4. In `PROGRESS.md` write the migration table of section 8 (what old work is kept, changed, or removed).
5. Tell me the folder path and wait for my "continue". Do not touch code in this first action.

---

## 1. WHAT CHANGED (my decisions, final)

1. **No Termux-like environment inside the app.** Remove it.
2. **No APK build and no APK run/test/error-fix system inside the app.** The app targets low-end and mid-range phones. Remove the old plan (old Steps 6 and 7).
3. **No dependency on the Termux app.** The app works on its own.
4. **Package name changes to `com.atoncode.app`** (applicationId and namespace).
5. **New main focus:** a normal AI conversation + code writing app, similar in function to **Clozed Code** (Play Store app com.clozed.code): AI agent that works on real project files, bring-your-own API keys with many providers, Plan mode and Build mode, web search, MCP servers, skills, image attachments, permission prompts, undo.
6. **Plus strong GitHub integration:** connect, import/clone, push, pull/sync, download, and GitHub Actions.
7. **Plus full file power:** the AI can access folders and files across the phone's storage, create projects in any folder, manage projects, create/rename/move/delete files and folders, write code.
8. **Look:** clean, minimal, like Claude / AI Studio (see section 5, Step 4).
9. **Code editor:** rebuild it as a light, good editor (the Android-Studio-style editor is removed). The **file/folder tree on the side keeps its current organized structure.**
10. **Distribution:** no Play Store plan now, maybe later. So: direct APK sharing is the target now, but keep the design Play-ready (section 6).
11. **Shell commands:** the AI may run native shell commands with the phone's own `/system/bin/sh`, as an optional tool with approval. No bundled Linux, no apt, no downloaded binaries.

---

## 2. GOLDEN RULES (all still apply)

1. ONE step at a time. Never start the next step on your own.
2. For every step: analyze -> plan -> risks -> questions (max 3) -> STOP -> wait for my "continue" -> implement -> verify -> report -> STOP.
3. No code before my approval of the plan.
4. Only touch what the step needs. No mass reformatting.
5. Work in SMALL PARTS. Each part must end in a state that compiles. Max 2 parts per turn. Memory updates first in every turn. Max 2 CI checks per turn; if CI is still running, write "CI pending: <run id>" in PROGRESS.md and report.
6. Before using any existing enum value, constant, function or parameter name in new code, grep that it exists. Put "grep-verified names" in the pre-push self-review. Also self-review types, default parameters, imports, nullability and experimental opt-ins before every push.
7. Do not re-read files you already know. Do not re-explain plans I approved.
8. Follow the git/push workflow I already explained to you. Never force-push, never rewrite history, no secrets in commits.
9. If unsure what I want, ask. Reply in the language I write in (Bengali/Banglish is fine). Code, names and commands stay in English.
10. Be honest. If something failed or was not tested, say so. "Done" needs evidence (CI result, grep, test).
11. After the same error fails 3 times, stop and ask me. Log every error in `ERRORS.md`.

---

## 3. REFERENCE APPS AND LICENSES

References: Clozed Code (function), Claude and AI Studio (look), AntiGem (older reference).
- Take ONLY ideas, layout and behaviour.
- Never copy code, strings, translations, icons, images, logos, brand names or store text from any reference app.
- AntiGem is GPLv3: no code copied. (Already decided.)
- Never use the names "Claude", "AI Studio", "Google", "Clozed Code", "AntiGem" or their logos in the UI.
- Any new third-party library: check its license first and tell me. No GPL/AGPL library in the app. LGPL only if I approve.

---

## 4. MEMORY SYSTEM (unchanged)

- Start of every session: read the memory files; tell me in 3 lines the current step, last thing done, what is unfinished; run a quick regression check (compiles, unit tests pass).
- End of every step: update PROGRESS, DECISIONS, ERRORS, and VERIFY (checklist with evidence, PASS/FAIL/NOT TESTED).
- When I say "verify": re-run all earlier checks, compare with the real code, report what is correct, broken or missing. Fix only after telling me.
- Always save: new routes, new settings keys, new tool names, permissions, libraries added (with license), known device limits, anything that took more than 2 attempts.

---

## 5. THE STEPS

### STEP 1 — Audit for the pivot (NO code)
**Goal:** a precise map of what to remove, keep, change.
**Work:** list every part of the app related to: Termux bootstrap, PRoot/Debian runtime, native PTY/terminal backend, TermuxRelocation, Run screen, Terminal screen/route, standalone terminal session, TerminalForegroundService, Linux/terminal settings and registry entries, CI scripts (fetch-termux-bootstrap, fetch-linux-runtime), native libs, assets, tests that cover them. Also list what exists for: providers/models, agent tools, permissions/approvals, checkpoints/undo, MCP, skills, web search, image attachments, GitHub (auth, repos, PR, issues, Actions), file tree, editor, Browser/preview, settings registry, theme system.
**Report:** table: item / keep / change / remove / effort / risk, current APK size, number of tests per area.
**Save:** `PIVOT_AUDIT.md` in memory folder.
**Done when:** I approve the audit.

### STEP 2 — Cleanup (remove the old environment)
**Goal:** a smaller, simpler app that still compiles and passes tests.
**Work (small parts, one area per push):** remove Termux/PRoot/bootstrap/relocation/native-terminal code, Linux runtime and bootstrap assets, native libs, related CI download scripts and workflow steps, Run screen, Terminal screen and route, standalone-terminal session code, terminal foreground service (only if nothing else uses it), terminal/Linux/toolchain settings and their registry entries, dead tests. Keep the Browser screen but make it an **HTML/Markdown preview** (WebView, no localhost server needed).
**Possible errors:** dangling references (grep before deleting each symbol), manifest entries for deleted services/permissions, ProGuard/R8 rules for removed libs, settings keys: do NOT rename or delete stored preference keys that other features still use, tests that referenced removed classes, CI script paths.
**Done when:** CI green, unit tests green, APK size reported before/after, no references to removed classes (grep), app opens and chat works.

### STEP 3 — Package rename to com.atoncode.app
**Goal:** new applicationId and namespace.
**Work:** analyze first: where `aton.codes` appears (applicationId, namespace, manifest, FileProvider authorities, intent actions, deep links, ProGuard, CI workflow, signing config, tests, docs). Then change in small parts. Source packages that are already `com.atoncode.app` stay.
**Important to tell me before starting:** the new package is a NEW app on the phone. The old `aton.codes` install is a different app; its data (settings, API keys, chats) will NOT carry over. Propose a simple export/import of settings if cheap, otherwise just warn me.
**Possible errors:** FileProvider authority mismatch crashes, stale `aton.codes` strings, Room/DataStore file names (keep), signing/keystore alias unchanged, CI artifact names.
**Done when:** CI green; grep finds no `aton.codes` outside historical docs; the app installs fresh and opens.

### STEP 4 — Look and UI shell (minimal, Claude/AI Studio-like)
**Goal:** new clean visual design on top of the existing theme token system.
**Design (describe, show me, then build):**
- Colours: calm neutral palette. Light theme: warm off-white background, white cards, soft grey borders, one muted accent colour. Dark theme: near-black/dark grey, same accent. Your own palette (do not copy another app's exact colours or logo). Contrast >= 4.5:1 for text.
- Typography: clean sans-serif, comfortable sizes, generous spacing, consistent radii. Define spacing/radius/typography tokens once.
- Chat: assistant messages as plain text on the background (no heavy bubble); user messages in a soft rounded bubble; code blocks with copy button; collapsible "thinking" block; tool-call cards (file read/write/command) as compact expandable rows with status icon; approval card with Allow / Deny; bottom input bar: rounded, multiline, attach (+), model chip, Plan/Build mode toggle, send/stop.
- Drawer (sidebar): new chat, search, chat list grouped by date, projects, settings. Keep the existing drawer structure; restyle.
- Built-in themes: "Aton Light", "Aton Dark", plus Material You (dynamic colour) option where supported. Keep the theme gallery but remove old themed names/wallpaper clutter if not useful.
- Empty states, loading skeletons, error cards: friendly text, no raw stack traces.
**Possible errors:** hard-coded colours left (grep `Color(0x`), unreadable text in some theme, status-bar icon colour, keyboard covering the input bar, recomposition lag in long chats (stable keys, lazy lists), wide screens/tablets.
**Done when:** every screen uses tokens, both themes pass contrast checks, screenshots-style description of each screen is saved in memory, CI green.

### STEP 5 — Storage access and file tools
**Goal:** the AI can safely work with files anywhere the user allows.
**Design:**
- A single `FileSystemProvider` abstraction. Two implementations: (a) direct paths with All-files access (`MANAGE_EXTERNAL_STORAGE`, via the system settings screen), (b) folder grant via Storage Access Framework (user picks a folder, permission persisted). All tools use the abstraction, so they work with either.
- Tools: list, read (with line ranges), write, create, edit/patch (search-and-replace with exact match), search (text and filename, with limits), rename, move, copy, mkdir, delete, stat. Output size caps. Binary files: detect and refuse to dump.
- Honest limit to show the user: Android blocks other apps' private folders (`Android/data`, `Android/obb`) and system folders, even with All-files access. The app must say this clearly instead of failing silently.
- Safety model (important, the AI can touch the whole phone): permission modes: "Ask every time" / "Auto inside the project folder" / "Auto everywhere (with warning)". Deleting moves to an in-app **Trash** (restorable) instead of erasing. Writing outside the project folder always asks unless "Auto everywhere" is on. Protected paths list (for example the app's own data, the trash) that tools refuse. **Undo/checkpoint**: snapshot of each file before the agent changes it; one-tap undo per message.
- Project management: create project in any folder, open existing folder as project, recents, rename, remove from list (without deleting files), project info file/notes the AI reads.
**Possible errors:** permission revoked while a task runs (detect, stop, explain); SAF URI vs path differences; very large files/folders (stream, cap, paginate); symlink loops; name clashes on rename/move; non-UTF-8 files (detect encoding, never corrupt); simultaneous edits by user and AI (version check before write); low storage during write (atomic write via temp file, then rename).
**Done when:** unit tests for every tool on a temp directory (including edge cases above), approval and undo verified, CI green.

### STEP 6 — Optional native shell tool
**Goal:** "run command" tool with the phone's own shell, safely.
**Design:** run `/system/bin/sh -c <command>` with `ProcessBuilder`, working directory inside the project, background thread, timeout (default 60 s, max configurable), output cap (for example 64 KB, truncated notice), kill the whole process tree on cancel/timeout, merge stderr, return exit code. Always ask for approval unless the command is on a small read-only allow-list (ls, cat, pwd, grep, find, wc, head, tail, stat, echo). Warn on dangerous patterns (`rm -rf` outside project, writing to system paths, `su`, piping downloads into `sh`). Never run as root. No downloading or running binaries. Show the exact command before approval.
**Honest limit to show the user:** only what the phone's system provides (basic toolbox commands). No `git`, `python`, `node`, `apt`. Say so in the tool description for the AI too, so it does not try them.
**Possible errors:** command hangs (timeout), huge output (cap), zombie processes (destroy tree), wrong working dir, vendor differences in toolbox commands (handle "not found" gracefully and tell the AI which commands failed).
**Done when:** tests for timeout, output cap, cancel, exit codes; approval flow verified; CI green.

### STEP 7 — Code editor rebuild
**Goal:** a light, good editor for reviewing and editing code. Not an IDE.
**Keep:** the side file/folder tree and its current organized structure (expand/collapse, icons, long-press actions, create/rename/delete via the new file tools).
**Remove/replace:** the Android-Studio-style panels (RUN, TERMINAL, PROBLEMS, ATON bottom tabs). Keep Git status only if it is cheap.
**Editor features:** tabs, line numbers, syntax highlighting (themed tokens), find/replace, go to line, word wrap toggle, undo/redo, pinch zoom, soft-keyboard-friendly, smooth with large files (virtualized, size cap with "open read-only" for huge files). **AI change review:** when the agent edits a file, show an inline diff with Accept / Reject per change or per file.
**Library:** prefer an open-source editor component or a light Compose implementation. Check the license first (no GPL/AGPL); tell me before adding.
**Possible errors:** huge files freezing the UI, wrong encoding, scroll jank, selection handles with keyboard, theme colours not applied, diff of very large changes (cap and fall back to file-level accept/reject), conflict when the file changed on disk while open.
**Done when:** a 5,000-line file scrolls smoothly on a mid-range device profile, diff accept/reject tested, CI green.

### STEP 8 — GitHub integration
**Goal:** easy GitHub connection with import, push, sync, download and Actions.
**Auth:** Personal Access Token (fine-grained) as default, optional OAuth device flow. Store tokens encrypted with Android Keystore-backed encryption (check that the library is not deprecated). Never log tokens; never show them in search/settings index; "Disconnect and delete token" button.
**Repo features:** list repos, search, create repo, import/clone, create branch, commit (select files, message), push, pull/sync with clear status (ahead/behind/changed), conflict handling (never overwrite silently: show both, ask), download repo as ZIP, .gitignore support, large file warning (GitHub 100 MB limit).
**Git engine:** analyze and propose, with reasons: a JGit-based local git (pick a version known to work on Android; verify) for clone/commit/push/pull, with shallow clone and memory limits for low-end phones; and/or GitHub REST API (git data API) for push without a full local clone, and ZIP download for import. Ask me before choosing.
**GitHub Actions:** list workflows and runs, trigger a workflow (dispatch), show run status with polling and backoff, read failure details (check-run annotations and job logs, trimmed), download artifacts (for example a built APK) to a chosen folder, create a workflow file from templates (Android debug build, tests, GitHub Pages). Respect API rate limits and show clear messages.
**AI loop on top (Actions as the verifier):** the agent can: push -> wait for the run -> read errors -> propose fix -> ask approval -> push again. Limits: max 5 automatic rounds per task, approval before each push, never push to protected/main branches without asking.
**Possible errors:** token missing scopes (detect and explain exactly which scope), 401/403/404/422 responses, rate limit, network drop mid-push (resume/retry safe), non-fast-forward push (pull first), large repos out of memory (shallow clone, size warning), submodules/LFS (detect and say unsupported), CRLF issues, private repo access, expired token.
**Done when:** with a test repo I can: connect, import, edit with the AI, commit, push, see the Actions run result in the app, download an artifact. Tests with mocked HTTP for each API call and error code. CI green.

### STEP 9 — AI agent features (Clozed Code-like)
**Goal:** the chat agent is the product. Verify and polish.
**Check and complete (only what is missing):** providers with my own API keys (many providers, custom base URL, local models like Ollama/LM Studio), model list and selection, fallback provider and key rotation, Plan mode (reads/thinks, proposes a plan, no edits) and Build mode (edits with approval rules), agent loop with tool calls, streaming responses, stop button, retry, context management and long-chat summarising, token/cost hint if available, web search and web fetch, MCP servers (add/test/enable per tool), skills (create/edit/import), custom commands, image attachments, undo, session history with search and rename/delete, export chat.
**Possible errors:** provider-specific API differences, streaming parse errors, rate limits/quota (clear message with "add key or fallback"), context overflow, tool-call loops (max iterations), malformed tool JSON (repair or report), timeouts, network switch during streaming, MCP server down (show status, do not block chat).
**Done when:** a checklist of every feature above is PASS/FAIL/NOT TESTED with evidence; unit tests for provider parsing and the agent loop where feasible.

### STEP 10 — Settings, security, data
**Goal:** finish the settings structure from the earlier plan, adapted to the new app.
**Work:** use the existing settings registry/search work. New sections: General (appearance, language), AI (providers, models, modes, MCP, skills, web search), Files and Projects (storage access, permission mode, trash, protected paths), GitHub, Data and Privacy (backup/export, clear history, delete all data and keys), System (diagnostics, about, licenses). Remove entries for removed features. Stop the earlier "split the big settings file into cards" refactor unless a part is needed for this step. Connect the unreachable settings dialogs (providers route, web search, background work) one at a time with CI after each.
**Security:** API keys/tokens encrypted at rest, excluded from backups unless I choose, never logged, never in crash reports; "delete all my data" really deletes; crash handler saves a report without secrets; network security config (HTTPS only; no cleartext).
**Possible errors:** settings lost on update (never rename stored keys without migration), wrong defaults on fresh install, corrupt preferences (handle IOException only), search showing values (never index values).
**Done when:** every setting reachable by section and search; fresh install and upgrade tested; CI green.

### STEP 11 — Professional polish and tests
**Work:** performance on low-end phones (cold start time, memory, no ANR, lazy loading, cap chat rendering), onboarding (first-run: add API key, choose storage access, optional GitHub), accessibility (content descriptions, font scale, touch targets), error messages in plain language, offline behaviour, rotation/process death, app size report, crash handling, lint/warnings cleanup, final test matrix (fresh install, upgrade, no network, low storage, revoked permission, large repo, long chat, theme switch).
**Play-ready checklist (for later, no submission now):** target a current targetSdk (analyze behaviour changes before raising it; one small part at a time), no downloading of executable code, All-files access justification vs SAF-only build flavour, privacy policy text draft, data-safety answers draft, permissions list with reasons, 64-bit support, app bundle build.
**Done when:** the matrix is PASS or each FAIL has a reason; `VERIFY.md` complete.

---

## 6. DESIGN RULES THAT KEEP THE APP PLAY-READY

No downloaded executables. No hidden background services. Permissions requested only when needed, with a short explanation. All-files access isolated behind the `FileSystemProvider` so a SAF-only flavour is possible later. Keys encrypted and deletable.

---

## 7. ERROR-FIX PROTOCOL

1. Read the full error. 2. Find the root cause in one sentence. 3. Smallest fix. 4. Re-run. 5. After 3 failed tries, stop and ask me. 6. Log it in `ERRORS.md` (symptom, cause, fix, files, status). 7. Never hide errors, never delete a failing test to pass. 8. If a fix could lose my data, ask first. Common causes to check first: missing import, wrong package, nullable misuse, main-thread work, coroutine scope leak, missing manifest entry, stale references after deleting or renaming.

---

## 8. WHAT HAPPENS TO OLD WORK (write this table in PROGRESS.md)

| Old work | Decision |
|---|---|
| Theme token system, theme gallery | KEEP, restyle in Step 4 |
| Drawer, Chat as start screen, 3-tab navigation, hamburger hooks | KEEP, restyle |
| Browser screen (lite) | KEEP as HTML/Markdown preview |
| Run screen, Terminal route and standalone terminal session, Terminal foreground service | REMOVE in Step 2 (check the service usage first) |
| Settings registry and search, safeData IOException protection | KEEP, adapt in Step 10 |
| Settings cards file split (old Step 4 E4b-d) | STOP unless needed |
| Old Step 6 (toolchain installer) and Step 7 (run/preview/test loop) | CANCELLED |
| Old Step 8 (checkpoints, agent memory) | merged into Steps 5 and 9 |

---

## 9. START NOW

Do only section 0 (FIRST ACTION). Then say you are ready for STEP 1 and wait for my "continue".
