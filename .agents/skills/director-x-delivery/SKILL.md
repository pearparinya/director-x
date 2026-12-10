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


## CONTROL V6.1 portable bootstrap
Read `development/master-control-v6.1.md` alongside AGENTS.md. Recover actual current phase and acceptance evidence. Preserve phase 00 release scope; implement new intelligence phases separately after current release acceptance. The seven brains and twenty roles are target logical capabilities, not proof of installed modules. Use shared context and Scene Contract, measured quality, and applicable gates; report actual implementation versus documentation.


## CONTROL V6.2 fast execution
Read `development/master-control-v6.2.md` and inherited V6.1. Apply dependency-aware batching, exact-diff preflight, runner-specific shell validation, isolated fixtures and cooldowns, and targeted development tests before full exact-head acceptance. Never claim local execution when unavailable. Preserve all mandatory gates, original signer, user data and explicit offline behavior. Prefer one coherent commit and no redundant polling; existing CI/CD only within verified capabilities.


## CONTROL V7.0
Follow development/master-control-v7.0.md. Separate frozen release and next-development work; batch independent implementation and preflight. Verify exact-head nine workflows plus acceptance before merge. Do not modify a frozen release merely to update control policy.


## CONTROL V7.5 — permanent owner-approved master control
Read `development/master-control-v7.5.md` first as the current execution policy. V7.5 remains fixed across every app upgrade; older CONTROL aliases resolve to V7.5 and historical policy pointers are superseded. Preserve all existing applicable safety, acceptance and release gates. Do not issue new CONTROL versions or require the owner to repeat the full command. App version/build remain independent.
