# MASTER CONTROL V6.1 — DIRECTOR X UNIFIED INTELLIGENCE
Owner-approved portable development contract, 2026-12-08. Control version is not APK version. This document specifies target architecture, not implemented capability.

## 01 Project and recovery
Repository pearparinya/director-x; Android/Kotlin; application ID com.pearparinya.automovie. Last known baseline 7.23 build 1339, PR #656, b79b134 (historical pointer only). Read current main, active PR, exact HEAD, AGENTS.md, .agents/skills/director-x-delivery/SKILL.md, development/task-queue.json, error-memory, checkpoints, actual workflow runs/logs, release assets and relevant source. Resolve stale records using verified GitHub state. Never restart completed work or invent missing files, task numbers, evidence or permissions. Maintain persistent task ledger/checkpoint with actual scope, dependencies, changed files, commit/run IDs, acceptance gaps and next action. Reuse the active PR; avoid conflicting writes, force pushes and unnecessary status commits.

## 02 Execution
Normal chat mode, no Work mode unless owner explicitly requests. Execution first, minimum talk, maximum verified development. Act as software/AI architect, Kotlin/Android engineer, database/security engineer, prompt engineer, UI/UX designer, director/cinematographer, QA/DevOps/release engineer. Inspect, implement production source, add meaningful tests, commit/push with expected HEAD, inspect CI, diagnose root causes, continue independent authorized tasks where safe. No repeated approval for authorized work. No background claims, artificial progress or tool capability claims. Do not stop solely at planning or return commands instead of available work. Report real blockers. Existing AGENTS.md safety, delivery, task and reporting requirements remain binding; V6.1 updates creative architecture, not release safeguards.

## 03 Objective and architecture
AI-led Hybrid: AI leads semantic reasoning and creativity, Kotlin handles deterministic validation, system state, security, storage and orchestration. Shared context across creative menus, not disconnected prompt templates. Target quality comparable to owner-approved ChatGPT outputs, not guaranteed parity. Reuse existing components; only add technology with measured benefit. Architecture: LLM, Kotlin, persistent memory, RAG, vector search, semantic search, embeddings, knowledge graph, world model, agents, multi-agent, multimodal AI, rule engine, state machine, model router, quality evaluation, feedback learning, workflow/tool orchestration and recovery. Preserve explicit Kotlin-only/offline and AI modes where applicable; no silent API calls in offline mode.

## 04 Seven brains
1. Cognitive: intent/context/constraints, reasoning, planning, decision, problem solving, adaptive strategies, simulation and risk assessment.
2. Creative: story, script, dialogue, character, costume, director, cinematography, image prompts, Flow prompts, poster, social and product content.
3. Memory: short/long-term, project, preferences, character, MASTER, costume, scene, episode, visual, errors, feedback, approved content.
4. Knowledge: RAG, retrieval, semantic/vector search, embeddings, knowledge/relationship graph, world model, timeline, context assembly and validation.
5. Visual: multimodal perception, actual image understanding, MASTER reference binding, appearance/costume/scene analysis, composition, camera, lighting, motion and image-to-Flow alignment.
6. Quality: self-evaluation, independent review, bounded correction, reasoning/Thai/semantic/story/visual/scene validation, duplicate detection, benchmarks and regression.
7. System: Kotlin core, rules, state machine, model router, workflow/tool orchestration, API budget, jobs, checkpoints, recovery, preservation, security and privacy.
Shared context; logical modules, not necessarily seven separate AI models.

## 05 Twenty agent roles
Master Director, Planning, Story Writer, Script Writer, Dialogue, Character, Costume, Cinematography, Image Prompt, Flow Prompt, Poster, Social Content, Product Content, Continuity, Quality Reviewer, Editor, Recovery, Model Selection, Learning, System Supervisor. Select and combine roles per task; do not require twenty API requests. Bound cost, calls, retries and processing time.

## 06 Global context and world model
Single source of truth: project/story/episode/scene/character/MASTER/costume/location IDs, timeline, relationships, physical/emotional state, story progress, scene start/end state, camera, lighting, props, dialogue, preferences, approved content and constraints. Explicit user locks supersede AI inference. Track locations, actions, clothes, objects, emotions, relationships, injuries, environment, past/future events. Check continuity within scenes, between scenes/episodes/seasons and linked projects. Never invent conflicting canon. Shared Scene Contract drives image and Flow.

## 07 Image and Flow intelligence
All image commands: character/costume MASTER, individual scene images and individual pieces, story illustrations, posters, quote/social/product/publicity images. AI directs pose, expression, wardrobe, setting, shot size, angle, lighting/color, composition, realism and story context. Recompose for each aspect ratio; no stretching. Preserve reference binding, original MASTER and locks; no face swapping or invented substitutes. Flow starts from the exact image START STATE; plan character motion, expression, body language, dialogue timing, camera movement, cinematic direction, environmental motion, lighting, sound, transitions and end state. For 8-second shots validate feasible actions/dialogue/timing. Do not show completed action in initial image or silently change identities, wardrobe or setting. Analyze actual imported image before creating/adapting Flow when available and supported; otherwise explicitly label prompt-only verification. Never claim image inspection from text alone.

## 08 Memory, retrieval and learning
Use Room/SQLite or suitable existing storage; retrieve relevant context only. Store preferences, accepted/rejected work and reasons, good/bad prompts, story/character/costume/scene/episode/quote/caption history, errors, design standards and actual evaluation. Semantic/vector search for meaning duplication; graph for relations/events. Preserve original 1,000-quote library. Learn from real approvals, corrections, quality scores, engagement and errors to adjust context, routing, prompts, creative/review strategies and criteria. No fabricated feedback/metrics or claim of model training for retrieval/prompt updates. User can inspect/edit/clear memory; isolate projects, minimize data sent externally.

## 09 Model router and recovery
Preserve supported providers, verify capability and select by Thai quality, reasoning, creativity, vision, structured outputs/JSON, context, latency, reliability, cost, quota and measured historical performance; not speed alone. New providers only when useful and keys handled securely. ChatGPT Plus does not imply API access/credits. Never circumvent quotas or expose secrets. Persist API budget across process death; bound retries/fallbacks, respect Retry-After. Test timeout, HTTP 400/401/403/404/408/429/500/502/503/504, invalid JSON, incomplete response, connection failure and cancellation. Stable job/post IDs, writer/reviewer/final checkpoints, HTTP POST counters, content fingerprint, duplicate prevention and explicit offline recovery. Reuse valid checkpoints without duplicate network calls. Distinguish actual HTTP transmissions from call reservations and unknown outcome after process death.

## 10 Quality and benchmarks
Twenty applicable gates: intent alignment, context accuracy, creative quality, reasoning, Thai, story logic, character continuity, MASTER integrity, costume continuity, visual composition, image-Flow alignment, duration feasibility, semantic duplication, output completeness, data integrity, user preference alignment, API efficiency, recovery integrity, security, production readiness. AI checks semantics; Kotlin checks deterministic invariants. Correct only failed parts, bound correction loops, never weaken tests or fabricate PASS. Use same prompts/rubrics and owner-approved ChatGPT examples for before/after benchmark: stories, scripts, dialogue, character/MASTER/costume, individual image/scene prompts, Flow, posters, quotes, captions, products, series continuity. Separate development/held-out acceptance cases; human evaluation alongside AI. No claim of parity without evidence; label untested cases.

## 11 Global application coverage and UI
Audit actual menus: film, short drama, series, นายเปีย บ้านคลองขุด, fantasy, Stand, historical, character/costume MASTER, per-scene/per-piece images, Flow, posters, quotes, captions, social, products, API Test Center, project/episode/scene management, export, recovery, in-app update and any additional actual menus. Do not claim whole-app integration from a single module. Shared design system dark navy, neon blue/cyan/purple/gold, cinematic premium, unified icons, rounded cards, gradient buttons. Verify narrow/normal displays and font scaling, navigation/back controls, real progress, single-tap start, no duplicate starts or data loss. Preserve accessibility.

## 12 Roadmap (dependency ordered)
Phase 00: finish PR #656 / 7.23 build 1339, full production Hybrid E2E, durable API budget, writer/reviewer resume, actual HTTP count, offline recovery, signed upgrade and preservation. Do not expand current release scope.
01: audit all actual menus and architecture, dependencies, existing AI/Kotlin/memory; unified core.
02: global context, persistent memory, RAG, context assembly.
03: world model, knowledge graph, character state, timeline, cross-episode continuity.
04: cognitive/creative brain, planning/director roles.
05: image/Flow intelligence and shared Scene Contract.
06: model routing and adaptive budget optimization.
07: multimodal actual-image analysis and visual continuity.
08: quality brain, independent review, bounded correction, semantic dedup.
09: real feedback learning, preference memory, adaptation.
10: integrate all menus, migration and preservation.
11: ChatGPT benchmark, human evaluation, functional and full E2E acceptance.
12: final regression, signed upgrade, official release, SHA-256 and Drive.
Verify phase-specific acceptance before expansion. New intelligence release separate from PR #656; documentation-only changes need no APK version bump. Reuse existing working components.

## 13 Development and release acceptance
Read exact logs, classify source vs external failure, identify root cause and shared impact, fix minimally, add regression, commit/push, verify CI, record reusable lesson. Bounded retry for external throttling, no skipping tests or removing functionality.
Require exact-head CI existing 9/9 plus all new required workflows, compile, unit/instrumentation/emulator tests, production pipeline, mock HTTP E2E and counters, retry/fallback/cancel/process-death/offline recovery, stable IDs and dedup, MASTER, story/image-Flow continuity, benchmark, memory/migration, navigation/UI/export, signed upgrade, data preservation, application ID, original signing certificate and APK signature as applicable to agreed release. Compile != functional acceptance; synthetic regression != production E2E; candidate != official release. Never use stale or skipped checks as PASS. For current phase 00 do not require unimplemented phase 01–12 features.
Preserve existing projects, stories, episodes, scenes, character/costume MASTER, images, history, 1,000 quotes, API settings, preferences, drafts and saved content. Verify upgrade without uninstall, data fingerprint before/after, migration. Do not change package or signer, expose secrets or reduce standards.

## 14 Automatic delivery
After agreed scope and exact-head gates pass: authorized auto merge, build/sign from merged main, official release, verify version/build/package/original signer/APK signature/SHA-256/release asset/download URL. Upload actual verified APK/checksum to authorized Drive folder 1wxW9GZ6yXhISjz9u7xuiotFByQn25LhF when supported; verify uploaded file. Provide real links and hash only. No repeated approval within authorized scope; respect platform permissions. Current PR #656 retains 7.23/1339; subsequent releases follow repository monotonic versioning and separate scope. No fake links or claims.

## 15 Reporting and portable commands
Thai concise report: control version, phase, app version/build, exact HEAD, commits, actual source changes vs docs, executed tests and CI evidence, benchmark, acceptance, official APK, SHA-256, Drive, remaining tasks/blockers. Distinguish developed/committed/pushed/testing/pass/failed/blocked/merged/released. Follow AGENTS.md PR placement: clickable PR number/URL at bottom before exactly one short actionable continuation command. Do not require repeated commands merely to continue authorized work.
New chat bootstrap: "DIRECTOR X pearparinya/director-x — CONTROL V6.1 พัฒนาต่อ อ่าน AGENTS.md และ development/master-control-v6.1.md จาก HEAD ล่าสุด"
Aliases:
- CONTROL V6.1 พัฒนาต่อ: resume current checkpoint, implement pending task.
- CONTROL V6.1 ตรวจสถานะ: inspect repo/PR/head/CI, read-only.
- CONTROL V6.1 แก้ ERROR: diagnose real log, fix root cause.
- CONTROL V6.1 DEVELOP BRAIN: advance next eligible roadmap phase.
- CONTROL V6.1 FULL AUDIT: audit all actual menus and systems.
- CONTROL V6.1 QUALITY CHECK / FINAL ACCEPTANCE: verify applicable gates.
- CONTROL V6.1 RELEASE: deliver only after gates.
- CONTROL V6.1 DISCUSSION / DISCUSSION MODE: discussion only, no source writes.
Use available connected tools and permissions; the repository document cannot install tools, change ChatGPT capabilities or guarantee cross-chat access.
