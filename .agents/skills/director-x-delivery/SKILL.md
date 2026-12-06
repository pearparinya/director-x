---
name: director-x-delivery
description: Resume, implement, test, diagnose, merge and verify DIRECTOR X Android/Kotlin releases within owner authorization.
---

# DIRECTOR X delivery

Read AGENTS.md first. Recover main, active PR, exact head, version, CI, acceptance gaps and release state. Reuse existing work.

## Execution
1. Identify the highest-priority unfinished acceptance criterion and affected files.
2. Inspect production code and tests. Implement minimal coherent fixes, Kotlin first, preserving explicit mode and project data.
3. Add meaningful regression tests; distinguish added tests from executed tests. Inspect diff and actual logs; repair root causes and retest.
4. For UI, check 320dp/130% and normal width/font, measured tile bounds, wrapping, accessibility and actual menu destinations. Verify status colors against real state, missing versus zero metrics, and duplicate-start prevention.
5. Verify all required exact-head gates and functional acceptance before ready/merge. Never weaken tests or use stale CI.
6. Verify official signed release from merged main, version, package, original signer, upgrade preservation and official APK SHA-256. Candidate and certificate hashes are separate. Deliver to authorized Drive only when verified.
7. Report in Thai: actual actions, evidence, unresolved gaps and next action. No estimated completion percentages. If waiting alone is sufficient, say so; never imply background execution without a configured mechanism.

Use supported tools only. Repository instructions do not install tools or grant permissions. Keep secrets out of reports and commits.


## v8.6 — Continuous learning checklist

Before implementation, consult the following verified lessons and apply only those relevant to the agreed scope.

| Lesson | Evidence | Reusable practice |
| --- | --- | --- |
| ActivityScenario reuse across configuration changes can fail with DESTROYED instead of RESUMED | PR 614, 33c72a5 failed; f809457 Studio validation passed | Close scenarios before changing configuration; launch fresh scenarios per configuration and menu; restore device settings in finally. Keep destination assertions. |
| Story service idle/cleanup ordering can race with immediate project switching | PR 614, f809457 Episode validation failed; 0cb8247 all seven workflows passed | Serialize terminal cleanup on main looper, clear worker before publishing idle, use start-ID-aware stop. Test start/cancel/resume/switch and persisted HTTP counters. This is a verified regression outcome, not proof that every possible race is eliminated. |
| Maven HTTP 429 is a dependency retrieval failure, distinct from application assertions | PR 614, run 46572481334 | Inspect exact failure, use bounded retry for transient dependency failures; do not bypass gates or change dependencies without evidence. |
| UI and local generation observations on installed 6.84 Build 1300 | Owner screenshots show 15 saved scenes, displayed 302 ms, API 0, HTTP POST 0, MASTER 2/2 and aligned menu rows | Preserve visual hierarchy, data and Kotlin-first performance; distinguish displayed values from independently measured latency and verify actual menu destinations. |
| 6.85 dashboard polish | PR 615, 7a3cc7a; acceptance pending at time of recording | Shorten labels, show tap affordances, derive Flow counts from verified project files. Check exact-head CI, UI wrapping, status semantics and upgrade before claiming success. |

### Round closure
Record the symptom, exact commit/run, diagnosis, implementation, regression result and remaining uncertainty for material lessons. Keep proven results separate from pending hypotheses. Inspect screenshots and shared UI impact without inventing measurements. Reuse stable fixes; avoid scope creep and needless commits. Verify official APK provenance independently of candidate hashes or screenshots. Follow AGENTS.md v8.6 and retain all earlier gates.


## Development Control Center 1.0
Read `development/task-queue.json` and `development/error-memory.json` at session start. Use the latest Development Control Center Actions artifact as read-only evidence; verify its exact HEAD against GitHub before acting. Update task status only with concrete acceptance evidence. Reports never replace the production release gate or authorize a merge. Continue application development alongside reporting; do not stop at status narration when a safe implementation step remains.


## CONTROL V3 execution checklist
1. Recover exact HEAD and active checkpoint; inspect only relevant source and outstanding evidence.
2. Classify failed, skipped, pending and absent workflows separately. Inspect actual branch/path/event filters and job conditions before editing. Release branch candidate eligibility must preserve same-repository trust; do not weaken signing or upgrade checks.
3. Check supported execution alternatives and bounded transient retries; avoid duplicate commits and unnecessary polling. Never claim an unsupported dispatch or unattended execution.
4. Verify required exact-head gates, official main provenance, monotonic version, original signer, retained data, APK SHA-256 and authorized Drive upload. Keep candidate and official evidence separate.
5. Persist concise checkpoint with actual SHA, run links, unresolved blocker and next action. Documentation-only changes do not require an APK bump. Follow AGENTS.md CONTROL V3 and all existing gates.


## Owner policy — real-device acceptance after official APK installation (2026-12-06)
This explicit owner scope change supersedes earlier instructions that require live API, real destination apps, or physical-device functional acceptance before merge/release. Keep all mandatory exact-head CI, compilation, automated regression, security, signing, version, package, upgrade/data-retention and checksum gates; never bypass failures. Automated emulator/mock tests are engineering regression evidence only, never physical-device acceptance. Once implementation and mandatory pre-release gates pass, automatically merge and publish the official signed APK and deliver verified assets without waiting for physical-device acceptance or asking again. Record physical-device acceptance as POST_INSTALL_PENDING, not PASS, until the owner or an authorized actual device test supplies evidence. Test real API calls, all relevant categories, original MASTER attachments in actual destination apps, navigation, recovery and upgrade behavior after installation; record actual device/version, observed outcomes and defects. Fix confirmed defects in the next version with monotonic versionCode. Never claim simulated tests are real-device tests. Known release-blocking defects and mandatory CI failures remain blockers. Documentation-only policy changes do not require a new APK.
