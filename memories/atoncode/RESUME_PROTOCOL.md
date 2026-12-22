# RESUME_PROTOCOL — saved verbatim from the user (2026-12-13)

> This file is the authoritative "what does continue mean" contract.
> Saved word for word. Do not paraphrase.

---

ONE-TIME SETUP: RESUME PROTOCOL. Save this whole message word for word as memories/atoncode/RESUME_PROTOCOL.md. Also merge/replace WORKFLOW_RULES.md with section C below. Then do the "NOW" part at the end of this message.

## A. WHAT "continue" MEANS
When I write only "continue" (in this session or in a brand-new session with no chat history), do this, without asking me to repeat anything:
1. Read, in this order: memories/atoncode/RESUME_PROTOCOL.md, MASTER_PROMPT_v2.md, WORKFLOW_RULES.md, PROGRESS.md (especially the section "NEXT ACTION"), then ERRORS.md. Read other files only if the current part needs them.
2. Run `git status` and `git diff --stat` once. Local uncommitted work always comes first: finish it, then push.
3. Check CI of the previous pushes (max 2 checks). If red, fix first.
4. Do what "NEXT ACTION" says, following MASTER_PROMPT_v2.md exactly as designed (step order, risks, error protocol, license rules, memory rules). If NEXT ACTION is empty or unclear, work it out from PROGRESS.md and PIVOT_AUDIT.md and write it down before starting.

## B. THE STATE MACHINE (keep "NEXT ACTION" in PROGRESS.md always true)
NEXT ACTION has one of these states:
- PART_IN_PROGRESS: describe the part, which edits are done locally, which remain. "continue" = finish the part, verify, push.
- NEXT_PART: the previous part is pushed. "continue" = do the next 1-2 parts of the current step (sized so you can finish them).
- STEP_FINISHED: all parts of the step are pushed and CI is green. "continue" = write the step report (VERIFY.md and a short Bengali summary), then start the NEXT step with its Phase A-D plan (analyze from the code, plan, risks) and put the plan in PLAN_PENDING.
- PLAN_PENDING: a plan was shown. "continue" = I approve the plan with YOUR recommended answers to your own questions, unless I wrote different answers. Then implement in small parts.
- WAITING_FOR_CLAUDE: you wrote a question for me (see section D). Do not guess. "continue" without an answer = use your recommended option only if it is safe and reversible; otherwise stay stopped and repeat the question in Bengali.

UPDATE NEXT ACTION: (1) BEFORE starting every part (state PART_IN_PROGRESS with the exact plan), (2) after every push (commit id, CI run id, state NEXT_PART), (3) when a step finishes. The step limit can end a turn at any moment, so the file must always tell the next session exactly where to resume. Never leave half-finished local work unrecorded.

## C. WORKING RULES (also copy into WORKFLOW_RULES.md)
1. 1-2 parts per turn, sized to finish. Push is the LAST action of a part; do not wait for CI inside the same turn; the next turn starts by checking it.
2. Use few tool calls: batch edits with one sed/python script per part, one plain-substring grep for all symbols, one diagnostics pass, one push. No whole-file views. No re-analysis: use PIVOT_AUDIT.md and the impact files.
3. Plain substring grep only (never \b).
4. Before every push: (a) grep every removed symbol in main AND test sources, (b) every call site, named argument and copy() of any changed class/function/state, (c) XML, manifest, route names, test tags, (d) one diagnostics pass, (e) grep-verify every name you use.
5. The same CI error twice: stop and report. Never delete a failing test to get green. Never push a state that does not compile.
6. Update PROGRESS.md, VERIFY.md and ERRORS.md every part (commit id, CI run id, test count).
7. Follow the git/push workflow I already explained. No secrets in commits.
8. Design steps (Step 4 look and UI, Step 7 editor, Step 8 GitHub): the plan must include a short description of each screen and what I will see. Questions are allowed there.
9. All rules in MASTER_PROMPT_v2.md still apply (license rules, no Termux, no APK build/run, no Play-only features, honesty about untested things).
10. 2026-12-21 NEW MEMORY RULE: first read `memories/atoncode/00-READ-FIRST.md`; all user-facing reports in BENGALI, max 10 lines; same CI error twice → stop and report; max 2 parts/turn, each ends with a push.
11. 2026-12-22 RULE V (visible progress, permanent, any model): I must be able to SEE progress on my phone. Every push that builds an APK must (a) carry a visible change in the app, OR (b) at least a "What's new" entry plus the build number shown in About. Every report must contain a section "ফোনে কী দেখবেন" with: CI run number, commit, which APK (artifact), the exact place in the app to look (screen, item), and what changed there. Internal work is also listed there, marked "ভেতরের কাজ", with the single visible proof (the What's new line or a Diagnostics line). Prefer real UI changes when a part can have one.
12. 2026-12-22 RULE P (push safety, permanent): never put base64 text into the content field. Use the base64 field for base64, or the decoded real text for the content field. After EVERY push verify each pushed file: compute the local git blob hash (`printf "blob %s\0" $(wc -c < FILE) | cat - FILE | sha1sum`) and compare it with the blob sha that GitHub returns for that path; any mismatch = the push is broken, repair before anything else. Also fetch the first 3 lines of one pushed .kt file and check that it looks like source code.

## D. WHEN YOU HAVE A QUESTION OR NEED ME
Write it in BENGALI. Put it in a block I can copy and send to Claude AI, exactly like this:

📨 CLAUDE-কে পাঠান:
প্রজেক্ট: AtonCode · ধাপ: <step/part> 
সমস্যা/প্রশ্ন: <এক-দুই বাক্য>
অপশন: (ক) ... (খ) ...
আমার সুপারিশ: <কোনটা ও কেন>
প্রভাব: <কী বদলাবে, ঝুঁকি কী>

Ask at most 3 questions at once. Do not ask what MASTER_PROMPT_v2.md or the memory files already answer. Your normal reports to me are in Bengali, 10 lines maximum: done, CI status, errors, next.

## E. CURRENT STATE (write this into PROGRESS.md "NEXT ACTION" now)
State: PART_IN_PROGRESS. Step 2 (cleanup), part S2-E4 (Terminal UI layer). Remote main is green at 5d54eab2. Local uncommitted edits exist (deleted: TerminalScreen, TerminalViewModel, TerminalOutputView, TerminalHistorySheet, TerminalForegroundService, SettingsTerminalScreen; edited: Routes.kt, AtonNavHost.kt, AtonAppDrawer.kt, partly SettingsScreen.kt). Remaining for S2-E4: SettingsScreen.kt leftovers (showLinux/showTerminalBehaviour in the showAgentHeader expression ~318-320, the `if (showLinux || showTerminalBehaviour) {...}` block ~354-361, onOpenTerminal param ~121, Terminal icon import ~40), remove the TerminalForegroundService <service> block from the manifest (keep FOREGROUND_SERVICE* permissions), proof grep, diagnostics, ONE push. Kept for S2-E6: TerminalApprovalDialog.kt, TerminalCommandInput.kt, core/terminal/*, core/shell/*, core/linux/*.
Then: S2-E5 (dead settings: LinuxEnvironmentSection, NativePrefixSection, TerminalBehaviourSection, SettingsSubPage.TERMINAL, registry entries dev.terminal and dev.linux; keep the 7 terminal_* preference keys, decision S2-2; adjust registry tests deliberately, report counts), S2-E6 (Termux/PTY runtime unwire, risky, alone), S2-E7 (core/terminal split into the kept command package), S2-E8 (tests + Browser wording), S2-E9 (Step 2 report), then Step 3 (package rename), and so on per MASTER_PROMPT_v2.md.

## NOW
Save the files above, set NEXT ACTION as in section E, then start working as if I had just written "continue": finish S2-E4 and push it. Report in Bengali, 10 lines.

আমার সাথে সব সময় বাংলাতে রেসপন্স করবে এটা মেমোরিতে আপডেট কর

---

## Resolution log

- **2026-12-13:** Saved verbatim. `WORKFLOW_RULES.md` created from section C + the Bengali-reply rule.
- **Bengali rule:** every report/answer to the user is in Bengali (code, names, commands stay English).
- **2026-12-22 — RULE R (visibility):** `tufazzal513/Aton-code-2` **PUBLIC থাকবে permanently** (free-plan GitHub Actions minutes unlimited on public repos; private = 2,000/month). If the user asks to make it private, ask for an explicit confirmation ("আপনি কি নিশ্চিত private করতে চান?") first — without a clear confirmation do nothing and it stays PUBLIC (2026-12-22 user rule). Never set it private on your own; only an explicit user instruction can change visibility. Public = anyone can read the code, so real secrets/keys/keystores must never be committed. (Supersedes the 2026-12-21 "both repos PRIVATE" visibility note.)
