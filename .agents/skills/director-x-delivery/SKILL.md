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
