# DEADSHOT AI — তিন-ফেজ বাস্তবায়ন অবস্থা

**Active branch:** execution/three-phase-plan  
**Snapshot commit:** 868084a2e79987ac264759874efd4318d1ea3af6  
**Canonical plan:** docs/THREE_PHASE_EXECUTION_PLAN_BN.md  
**Phase 2 specification:** docs/PHASE_2_CHARACTER_AND_BOARDROOM_SPEC_BN.md  
**Accepted phases:** 0/3

## Executive status

- **Phase 1 — IN_PROGRESS / NOT ACCEPTED.** Core source exists, but exact-head JVM tests, Gradle build, independent review and Android 11+ physical-device evidence remain.
- **Phase 2 — IMPLEMENTATION ACTIVE / NOT ACCEPTED.** The 3+3 working teams, eight preferred voice identities, multi-skill worker path, Board runtime persistence/synchronization, dynamic themes and basic contextual Board Room UI are present in source. Evidence/verifier/chair/finalization workflow, task-fit selector, visual/accessibility polish and end-to-end validation remain.
- **Phase 3 — BLOCKED.** It requires both Phase 1 and Phase 2 acceptance.
- **GitHub Actions — LOCKED / NOT DISPATCHED.** The consolidated run remains deferred until all three phases and their pre-CI reviews are complete.

User authorized Phase 1 closure and Phase 2 implementation in parallel. That authorization is reflected in the execution plan; it does not waive either phase's acceptance criteria.

## Source snapshot

| Area | Current source | Outstanding |
|---|---|---|
| Master Brain | One MasterBrain/ModelRouter, local and optional provider routes | device inference, failover, resource/thermal tests |
| Specialist roles | 22 role definitions, 22 role→skill→engine bindings, DI registrations | exact-head tests and real execution evidence |
| Skill catalog | 26 profiles: 23 INTEGRATED_NOT_DEVICE_VERIFIED, 3 MODEL_ASSISTED_TEXT_ONLY | 0 target-device verified |
| Worker runtime | max 3 concurrent workers; max 12 tasks/dispatch; timeout/cancellation/nonce/scope/receipt gates | integration regression tests have not run |
| Lead identities | persisted Normal/Dark mode, commands, persona, dynamic animated theme | audible Bangla distinction & accessibility testing |
| Board identities | 3 Normal + 3 Dark, unique member/speaker/voice-profile IDs, role/skill assignments | owner-source roster reconciliation and target-phone voice inventory |
| Voice | 8 distinct preferred offline slots, prosody; no cross-member alias fallback | 8 offline licensed Bangla identities not device-verified |
| Multi-skill | max 8 distinct assigned roles/skills/member batch; per-skill report and receipt; underlying max 3 workers | fixed task bundles not dynamic task-fit routing; tests not executed |
| Board runtime | BoardRosterResolver, Controller, worker coordinator, AES-GCM store, TTS playback synchronizer wired in AppContainer | chair/turn scheduler, trusted evidence resolver, independent verifier |
| Board UI | Chat contextual Board Room; Normal/Dark start; owner input; three member cards; transcript/status; pause/resume/stop; Canvas avatar fallback | visible agenda/minutes, immersive layout, richer animation/accessibility |
| Dark capabilities | defensive IOC/advisory triage, heuristic static source/config review, 19 offline defensive modules, incident-text triage, scoped GitHub repository actions | not live pentest/full SAST/arbitrary shell or local builds |
| Meeting finalization | fail-closed Controller.finish until evidence/verifier contract exists | no verified consensus/minutes finalization yet |

## Current 3+3 code-level roster

The historical Master Product Blueprint mandates registry-driven boards but does not provide an exact historic six-member ID/role table. These are current code-level working assignments—not recovered legacy IDs.

**Normal**
- N1 normal_n1 — Intelligence & Operations: research_evidence, documentary_architect, independent_qa, project_archivist, workflow_orchestrator.
- N2 normal_n2 — Engineering & Production: video_editor, timeline_materializer, timeline_editor, sound_designer, voice_director, visual_director, motion_graphics, documentary_scriptwriter.
- N3 normal_n3 — Communications & Publishing: youtube_strategist, thumbnail_metadata, copyright_auditor.

**Dark**
- D1 dark_d1 — Cyber Intelligence: cyber_intelligence.
- D2 dark_d2 — Security Engineering: security_engineering, security_module_analyst, dark_code_engineer.
- D3 dark_d3 — Forensics & Defense: forensics_defense.

Each role resolves through the canonical role→skill→engine binding. A member may run several assigned skills in one bounded batch and receives a separate result/status for every skill. Another member's role or engine cannot be borrowed.

## Work landed during the latest source increment

Key source commits:
- e60f2fa48d5783fc0e932e11ffd1e5c692eb591d — multi-skill per-member execution contract and tests.
- 3f5b350408146bf09d6f7c3d6773eb942946bb47 — worker result/receipt persistence and coordinator multi-skill batch integration.
- 839405c27c9bf41a456ca45dd78b387b5a7fb951 — worker-backed Board Room activation and AppContainer wiring.
- ca2752efd0defb90813050ef87c7a263127454d2 — Chat/controller exposure fixes and voice/Board adjustments.
- 09b474c7f2cdd4fd73a6d12502ec8177184686aa — Chat path dispatches multiple assigned skills per member and uses procedural avatars.
- 868084a2e79987ac264759874efd4318d1ea3af6 — injects member persona/role purpose, cancels Board work on Pause/Stop, aggregates mixed skill status correctly and fail-closes unverified finalization.

The current Chat workflow uses fixed team-role bundles: Normal N1 research/QA, N2 timeline/video, N3 publishing/rights; Dark D1 threat indicators, D2 static security/defensive modules, D3 forensics. This demonstrates assigned multi-skill execution but is not yet an intent-aware dynamic skill selector. dark_code_engineer remains excluded from automatic generic requests because GitHub/network/write operations need explicit task-specific owner authorization.

## Phase 1 acceptance gaps

1. Execute targeted JVM tests on this exact commit and fix failures.
2. Run Gradle compile and debug APK assembly on this exact commit.
3. Complete independent source review across MasterBrain/DI, role/skill/engine bindings, concurrency, timeout/cancellation, receipt validation, permissions, Debate evidence and encrypted restore.
4. On Android 11+ physical device verify Keystore recovery after process death, voice lock, Bangla offline voice availability, audible Normal/Dark difference and interruption.
5. Record exact results and explicit Phase 1 acceptance. Until then Phase 1 is NOT ACCEPTED.

## Phase 2 implementation gaps

1. Add deterministic task-fit role/skill selection so only relevant member skills run for the owner's topic; retain per-role host allowlists.
2. Add Board chair/turn scheduler, agenda progression, challenge round, owner-directed member routing and robust interruption/stop.
3. Add host-trusted evidence resolver for source ID, excerpt/hash, claim mapping, provenance and freshness.
4. Add non-participant independent Board verifier and verifier-gated, dissent-aware synthesis. Model semantic assessment is not cryptographic truth proof.
5. Keep finalization blocked until the actual evidence/verifier receipt passes. Current finish() deliberately fails closed and there is no Finish/minutes UI.
6. Add visible agenda, evidence state, minutes/history, richer avatar/seat interaction and member-specific avatar design. Current Canvas avatar is a procedural fallback, not final artwork.
7. Add real caption/audio-event binding, waveform/viseme only where supported, and reduced-motion/TalkBack/font-scaling/low-resource behaviour.
8. Add multi-skill mixed-result, cancellation, timeout, duplicate dispatch, encrypted persistence and process-death integration tests; no tests have run yet.
9. Verify eight offline Bangla TTS slots on the real target phone; unavailable slot must remain unavailable, not be borrowed.
10. Review all 26 professional skills and Dark engines; label actual readiness honestly.

## Verification status

At snapshot 868084a2e79987ac264759874efd4318d1ea3af6:
- JVM tests: **NOT RUN**
- Gradle compile: **NOT RUN**
- Debug APK assembly: **NOT RUN**
- Android instrumentation: **NOT RUN**
- Android 11+ physical-device tests: **NOT RUN**
- Eight Bangla voice timbres: **NOT VERIFIED**
- GitHub Actions: **NOT DISPATCHED — intentionally locked**

Historical Actions run #25 on commit 93f97f8f67fbace402ce0da6ab5751094ca38c60 failed during Android instrumentation source compilation (assertExists unresolved). It is not evidence for the current commit and is not the current failure state.

## Phase gate

Phase 1 and Phase 2 implementation/validation lanes are active in parallel by owner instruction. Phase 1 and Phase 2 must each receive explicit acceptance evidence. Phase 3 remains blocked until both are accepted. The single consolidated CI/clean run remains deferred until Phase 3 implementation/pre-CI review is also complete.
