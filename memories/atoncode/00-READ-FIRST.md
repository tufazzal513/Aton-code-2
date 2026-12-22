# 00-READ-FIRST — AtonCode (read first every session)

1. আমার বাংলায়, max 10 লাইনেই রিপোর্ট কর। কোড ও কমান্ড ইংরেজিতে।
2. সেশন শুরু করার সময় `RESUME_PROTOCOL.md` আর `PROGRESS.md`-এর NEXT ACTION দেখে কীভাবে resume করবে নির্ধারণ কর।
3. Never push a guess: real CI error (annotation/job log) প্রথমে পড়; same error twice হলে stop করে report।
4. Max 2 small parts per turn; a part ends with a push.
5. "READ 00-READ-FIRST.md FIRST" at the top of every memory file creation/edit session.
6. **RULE V (visible progress, permanent, any model):** user must SEE progress on the phone. Every push that builds an APK must (a) carry a visible app change, OR (b) at least a "What's new" entry plus the build number shown in About. Every report must contain a section **"ফোনে কী দেখবেন"** with: CI run number, commit, which APK (artifact), the exact place in the app (screen, item), and what changed there. Internal work is also listed there, marked **"ভেতরের কাজ"**, with the single visible proof (What's new line or a Diagnostics line). Prefer real UI changes when a part can have one.
7. **RULE P (push safety, permanent):** never put base64 text into the `content` field. Use the `base64` field for base64, or the decoded real text for `content`. After EVERY push verify each pushed file: compute local git blob hash `printf "blob %s\0" $(wc -c < FILE) | cat - FILE | sha1sum` and compare with the blob sha GitHub returns for that path; any mismatch = broken push, repair before anything else. Also fetch the first 3 lines of one pushed .kt file and check it looks like source code. (See ERRORS #43.)
