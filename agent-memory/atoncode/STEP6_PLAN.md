# STEP 6 — Optional native shell tool — Phase A–D plan

> লেখা: 2026-12-17। উৎস: `MASTER_PROMPT_v2.md` §STEP 6, `PROGRESS.md` FUTURE/DEFERRED।
> অবস্থা: **PLAN_PENDING** — এই plan লেখার আগে/সময়ে কোনো STEP 6 code লেখা হয়নি।
> Scope: শুধু ফোনের `/system/bin/sh`; কোনো Termux, bundled Linux, `apt`, downloaded binary, in-app APK build/run বা নতুন third-party library নয়।

## Phase A — Analyze: বর্তমান code কী করছে

### A1. `run_command`-এর বর্তমান পথ

- `app/src/main/java/com/atoncode/app/core/agent/WorkspaceAndShellTools.kt`-এর private `RunCommandTool` registry-তে `run_command` নামে আছে; `AgentToolRegistry(includeWorkspaceShellTools = true)` হলে `AgentRunManager` এটি agent-কে দেয়।
- schema-তে `command` required; `workingDirectory` active project-এর ভিতরের relative subdirectory; `timeoutSeconds` 5–300 এবং default user preference।
- `ProjectPathResolver.resolveLocalWorkingDirectory` local directory resolve করে; `../`, project-এর বাইরে এবং `content://` SAF project-এ failure দেয়। SAF-এ native shell চালানো যায় না — এটি সঠিক honest limit।
- tool `ProcessBuilder(shellBin, "-c", command)` দিয়ে process চালায়; product path হিসেবে `/system/bin/sh` আছে, JVM test-এর জন্য বর্তমানে `/bin/sh` fallback আছে। stdin বন্ধ করা হয়।
- stdout/stderr আলাদা reader coroutine-এ পড়ে, shared total 64 KiB budget-এ capture করে, output truncation flag রাখে এবং UI-তে `[stdout]`/`[stderr]`-সহ result দেয়। partial output `onToolPartialOutput`-এ যায় এবং `OutputSanitizer.redactSecrets` প্রয়োগ হয়।
- `timeoutSeconds` শেষ হলে `destroyProcessTree` `/proc` parent-child map, Android `Process.sendSignal`/`kill -9`, `destroyForcibly` এবং short `waitFor` ব্যবহার করে। coroutine cancellation/exception-এও একই cleanup হয়।
- result-এ exit code, working directory, timeout/truncation notice, stdout/stderr এবং non-zero error ফেরে।

### A2. বর্তমান permission/approval পথ

- `AgentToolExecutor` command-এর জন্য আলাদা branch চালায়। Plan Mode এবং Read-Only mode block হয়; permission rule-এর explicit DENY block হয়।
- `run_command`-এর জন্য executor নিজের approval request বানায়; default-এ user approval আসে, কিন্তু `autoApproveCommands`, session approval, wildcard `shell:*` ALWAYS_ALLOW বা execute-category ALWAYS_ALLOW command-টিকে risk classification ছাড়াই চালাতে পারে।
- command request-এ `PendingApprovalRequest.actionSummary`-তে `Run: <প্রথম 80 অক্ষর>` থাকে; exact full command, risk level, classifier reason এবং warning আলাদা field-এ নেই। `allowAlwaysOption` বর্তমানে command-এর ঝুঁকি না জেনেই `true`।
- সাধারণ non-command tool-এর মতো `AgentPermissionManager.evaluate(commandText = ...)` এই `run_command` branch-এ ব্যবহার হচ্ছে না; তাই manager-এর shell evaluation এবং `run_command` approval logic দুটো আলাদা policy path।
- `ProtectedPaths` guard executor-এ tool execution-এর আগে target path এবং `workingDirectory`-তে প্রযোজ্য। এটি Step 5-এর protected app data/database/key/trash/path traversal safety বজায় রাখে।

### A3. বর্তমান parser/classifier ও test coverage

- `core/command/ShellCommandParser.kt`, `CommandRiskClassifier.kt`, `WorkingDirectoryValidator.kt`, `TerminalSecretRedactor.kt` আগে থেকেই আছে। Parser quote, chaining/pipe, redirection, newline, null, command substitution ও malformed input শনাক্ত করে। Classifier privileged command, nested shell, network/package/build/system/destructive command, sensitive path এবং read-only command আলাদা করে।
- `CommandRiskClassifier.isAlwaysAllowPermitted` high-risk/blocked, network, package, destructive, system এবং sensitive command-এ blanket allow নিষেধ করে। কিন্তু classifier-টি বর্তমান agent `run_command` executor branch-এ wired নয়।
- `Phase6CommandSafetyTest.kt` parser/classifier এবং sanitizer/redactor-এর ৬টি test রাখে। `ChatAgentUpgradeTest.kt`/`ProjectPathResolverTest.kt` direct `run_command` test-এ Plan block, SAF rejection, working-directory escape, cwd এবং timeout cover করে।
- বর্তমানে আলাদা integration proof নেই যে agent-এর `run_command` call classifier-এ parse হয়ে dangerous command আগে block হয়, safe allow-list-এ auto-allow হয়, বা approval UI-তে full command/risk দেখা যায়। output cap, non-zero exit, cancellation এবং process-tree cleanup-এর পূর্ণ test-ও নেই।

## Phase B — Plan: ছোট, compile-safe parts

প্রতিটি part আলাদা commit/push হবে; এক turn-এ সর্বোচ্চ ১–২ part। Code শুরু করার আগে `PROGRESS.md`-এর `NEXT ACTION`-এ exact part লেখা হবে। প্রতিটি part-এর শেষে plain-substring grep, changed files-এর diagnostics, JVM test count, CI check এবং memory update হবে। Workflow file ছোঁয়া হবে না।

### 6a — একক command policy ও classifier wiring

- `run_command`-এর agent path-এ parser/classifier/working-directory validation-এর একটিমাত্র policy boundary তৈরি করা; `AgentPermissionManager`/`AgentToolExecutor`-এর duplicate approval logic না রেখে decision source এক করা।
- production-এ shell executable `/system/bin/sh` নির্দিষ্ট থাকবে; `/bin/sh` কেবল injectable JVM-test fixture হলে ব্যবহার করা যাবে, product fallback হিসেবে নয়।
- safe auto-allow কেবল ছোট, explicit, read-only allow-list এবং project-contained path-এ: `pwd`, `ls`, `cat`, `grep`, `find`, `wc`, `head`, `tail`, `stat`, `echo`-র মতো commands; pipe/redirection/chaining, sensitive path বা unrecognized argument safe allow হবে না।
- Plan Mode, Read-Only permission mode, protected path, parser failure, privileged/nested shell, command substitution, system escape এবং broad destructive target hard deny থাকবে।
- network/download, package manager, `su`/root, arbitrary absolute executable, interpreter/script execution এবং binary install/run agent-এর জন্য unsupported/block হবে; file modification বা build-like command-ও auto-allow হবে না এবং explicit approval ছাড়া চলবে না।
- existing `CommandRiskClassifier`-এর pure JVM tests বাড়বে: safe allow-list, `curl`/`wget`, `apt`/`pip`, `su`, `sh -c`, `$(...)`, redirection, `rm`, unknown executable, sensitive file এবং project escape। কোনো test delete করে green করা যাবে না।

### 6b — testable native shell runner hardening

- বর্তমান private process code-কে ছোট testable runner boundary-তে নেওয়া হবে; tool শুধু arguments/context/result mapping করবে। নতুন library নয়, `ProcessBuilder`, coroutines এবং existing sanitizer ব্যবহার হবে।
- runner contract: exact `/system/bin/sh -c`, resolved local cwd, stdin closed, merged total output budget 64 KiB (UI readability-এর জন্য stdout/stderr labels রাখা যেতে পারে), UTF-8 decoding, truncation notice, exit code, timeout এবং cancellation result।
- timeout default preference এবং max 300s থাকবে; timeout/cancel/exception-এ descendant-first process-tree termination best-effort হবে, cleanup failure silent নয় — result-এ honest termination state থাকবে।
- injectable shell executable/process factory শুধু JVM tests-এর portability-এর জন্য; phone path কখনো Termux/`/bin/sh`/downloaded executable-এর উপর নির্ভর করবে না।
- pure/JVM tests: exit 0, non-zero exit, empty output, total output cap, separate stderr, timeout, cancellation, child process cleanup, cwd with spaces, missing cwd, SAF rejection এবং secret redaction। Android device process-tree আচরণ CI দিয়ে পুরো প্রমাণিত হবে না — report-এ NOT TESTED থাকবে।

### 6c — approval contract, exact command UI এবং honest prompt

- existing `PendingApprovalRequest` ও `ApprovalDiffDialog`/inline approval card পুনঃব্যবহার করা হবে; নতুন database table/schema বা standalone legacy terminal session ফিরবে না। Request-এ redacted full command, working directory, risk/category এবং classifier reason দেখানোর minimal in-memory fields যোগ করা হবে, অথবা existing safe fields-এর পরিষ্কার mapping হবে।
- approval card/dialog-তে user দেখবেন: পুরো command, project-relative working directory, risk badge, কী কারণে warning এসেছে, network/privilege/write/delete হলে স্পষ্ট কারণ, এবং `Deny`/`Allow once`; `Always allow` শুধু classifier ও policy অনুমোদিত safe read-only command-এ।
- command-এর raw secret UI/log/Room result-এ যাবে না; display/log-এর জন্য `TerminalSecretRedactor`/`OutputSanitizer` ব্যবহার হবে, কিন্তু redaction-কে execution safety হিসেবে গণ্য করা হবে না।
- `AgentPromptBuilder` ও tool description-এ honest limit থাকবে: `/system/bin/sh`, basic toolbox only; `git`, `python`, `node`, `apt`, network download বা binary install/run ধরে নেওয়া যাবে না; real command result ছাড়া build/test claim করা যাবে না।
- existing `autoApproveCommands` preference key migration ছাড়া রাখা হবে; এর UI text/semantics নিরাপদ allow-list-এ narrow করার প্রস্তাব আছে। `terminal_*` preference keys/Room table Step 10-এর আগে delete করা হবে না।

### 6d — command result/re-run path

- existing command execution card-এর status, exit code, timeout, truncated output, cwd এবং redacted output একই card-এ honestভাবে দেখানো হবে। raw stack trace বা hidden failure নয়।
- PROGRESS-এর deferred requirement অনুযায়ী per-command `Re-run` ফিরলে সেটি stored `run_command` arguments নিয়ে **একই** executor/permission/classifier/approval path-এ যাবে; সরাসরি `tool.execute` বা approval bypass হবে না।
- re-run-এর আগে active project, current cwd, protected path, stale/deleted file এবং permission rules আবার evaluate হবে; old approval কখনো reuse হবে না। Re-run UI-র existing test tags/callback chain পুনর্নির্মাণের আগে সব call site grep করা হবে।
- tests: re-run preserves exact command/cwd, fresh approval required, denied command never starts, missing project/SAF/path escape fails honestly, old `terminal_*` history row generic card হিসেবে crash ছাড়া render হয়।

## Phase C — Risks, safeguards ও অসম্পূর্ণ প্রমাণ

| ঝুঁকি | Safeguard / প্রমাণ |
|---|---|
| `-c` shell string-এ hidden command বা quoting bypass | parser + classifier আগে; nested shell/command substitution/newline/privilege hard block; malformed input test |
| `autoApproveCommands` বা wildcard rule classifier bypass করে | policy decision এক boundary-তে; auto-allow allow-list-এর বাইরে নয়; explicit DENY সর্বদা জেতে; integration tests |
| project-এর বাইরে write/delete বা protected app data touch | `ProjectPathResolver` + `ProtectedPaths` দুটো guard; cwd ও command path redirection check; traversal/symlink tests |
| timeout-এ process বা child zombie থেকে যায় | descendant-first kill + `destroyForcibly` + bounded wait; timeout/cancel tests; device limitation report |
| stdout/stderr pipe block বা 64 KiB cap ভুল | দুই reader, shared byte budget, truncation marker; huge-output test |
| command-এ API key/environment leak | ATON secret command-এ inject না করা, output/log redaction, sensitive path warning; environment policy আলাদা test; redaction-কে full protection বলা যাবে না |
| `/system/bin/sh` vendor differences | unsupported command-এর actual exit/error AI-কে ফেরত; no bundled tools; CI JVM runner fixture এবং device-only limitation note |
| UI-তে command truncate হয়ে approval অন্ধ হয় | full redacted command + cwd + risk কারণ দেখানো; long-command scroll/cap test |
| re-run stale command বা old approval ব্যবহার করে | fresh executor call এবং fresh approval; active project/path পুনরায় resolve |
| build/test feature creep | Step 6-এ APK build/run loop নয়; no Termux/Linux/apt/downloaded binary; targetSdk 28 অপরিবর্তিত |
| নতুন dependency license/size risk | নতুন dependency না নেওয়া; দরকার হলে আগে license দেখিয়ে user approval |

**Device-only / NOT TESTED:** phone-এর real `/system/bin/sh` command inventory, Android API 28 Compose approval rendering, process-tree kill under vendor shell, revoked permission mid-run এবং actual low-storage behavior। CI proof এগুলো replace করবে না।

## Phase D — Questions (recommended answers)

📨 CLAUDE-কে পাঠান:
প্রজেক্ট: AtonCode · ধাপ: STEP 6 / 6a
সমস্যা/প্রশ্ন: `autoApproveCommands` এখন সব command-কে approval ছাড়া চালাতে পারে। এটিকে কি কেবল classifier-approved, project-contained read-only allow-list-এ সীমাবদ্ধ করব?
অপশন: (ক) বর্তমান সব-command auto-approve রাখা (খ) শুধু ছোট read-only allow-list auto-approve; বাকিতে approval (গ) সব command-এ সবসময় approval
আমার সুপারিশ: (খ) — Step 6-এর safe-shell লক্ষ্য ও least privilege বজায় থাকবে, existing preference key রেখে migration ছাড়াই semantics নিরাপদ করা যাবে।
প্রভাব: safe inspection দ্রুত হবে; write/build/network/destructive command-এ approval থাকবে; settings-এর explanatory text বদলাবে।

📨 CLAUDE-কে পাঠান:
প্রজেক্ট: AtonCode · ধাপ: STEP 6 / 6a
সমস্যা/প্রশ্ন: network/download, package manager, root/privilege, interpreter এবং arbitrary binary execution-এ explicit approval দিলেও কি block থাকবে?
অপশন: (ক) approval পেলে চালানো (খ) agent path-এ hard block; শুধু local project-এর supported file commands approval-এ চলবে (গ) শুধু warning দিয়ে চালানো
আমার সুপারিশ: (খ) — MASTER_PROMPT-এর “no downloading or running binaries”, no root এবং basic phone toolbox সীমা সরাসরি মানে।
প্রভাব: `curl`, `wget`, `apt`, `pip`, `su`, nested shell, script/runtime ও unknown executable চলবে না; user-কে clear unsupported message দেখাতে হবে।

📨 CLAUDE-কে পাঠান:
প্রজেক্ট: AtonCode · ধাপ: STEP 6 / 6c
সমস্যা/প্রশ্ন: নতুন terminal dialog বানাব, নাকি বর্তমান approval flow-তেই exact command/risk যোগ করব?
অপশন: (ক) নতুন standalone terminal UI (খ) existing `PendingApprovalRequest` + `ApprovalDiffDialog`/inline card পুনঃব্যবহার; কোনো DB/schema নয় (গ) approval বাদ দিয়ে tool description-এ ভরসা করা
আমার সুপারিশ: (খ) — বর্তমান agent approval state/event path অটুট থাকবে, UI duplication ও migration ঝুঁকি কমবে, এবং user approval বাস্তবে দেখা যাবে।
প্রভাব: minimal in-memory model/UI পরিবর্তন; existing approval test tags ও permission decisions অটুট থাকবে।

**STOP — `PLAN_PENDING`।** User `continue` দিলে উপরের সুপারিশগুলো অনুমোদিত ধরে 6a থেকে implementation শুরু হবে; ভিন্ন উত্তর দিলে plan/parts আগে সংশোধন করা হবে।
