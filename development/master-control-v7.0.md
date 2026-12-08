# MASTER CONTROL V7.0 — ULTRA FAST AUTONOMOUS DEVELOPMENT
Owner-approved execution policy, 2026-12-08. Inherit V6.2 and V6.1, seven brains, twenty roles, phases 00–12, security, data and all release gates. This changes development scheduling, not APK version or ChatGPT capabilities.

## Release freeze and parallel tracks
- RELEASE: PR #656, 7.23/1339. Freeze feature scope and exact HEAD; only fix demonstrated release blockers. Do not add control docs, new features or arbitrary new acceptance conditions to frozen release. Existing applicable acceptance remains mandatory.
- DEVELOPMENT: independent next-release work on a separate branch based on a verified checkpoint; plan dependencies and implement production changes with tests. Do not assume unreleased changes are official. Reconcile onto merged main before final integration and assign monotonic version.
- INFRASTRUCTURE: improve actual preflight, diagnostics, CI and delivery in next-development branch or independent branch only when beneficial. Avoid branch proliferation, shared writes and competing costly CI where possible. Work on independent tasks while release CI runs.
- Batch coherent changes, use bounded parallel reads, select impacted tests and cache safely. Fast checks are not release acceptance. Integration checks validate combined changes; full exact-head nine-workflow acceptance plus required signed upgrade, data preservation and scope gates before merge. No bypass, stale results, artificial progress or unsupported background claims.
- Release automatically when all required gates and acceptance evidence exist and permissions allow. Official APK must originate from merged main and retain package and signer; verify SHA-256 and authorized Drive delivery. No candidate as official release. Existing automation must be verified, not assumed.
- Measure actual lead time, failures, CI duration and useful commits. Prefer working source and tests over repeated policy revisions. Keep scope fixed; resume exact checkpoint and do not duplicate verified work.

Bootstrap: DIRECTOR X pearparinya/director-x — CONTROL V7.0 EXECUTE NOW. Prior aliases compatible. Discover this branch until integrated; no forced writes to release branch. DISCUSSION remains read-only.
