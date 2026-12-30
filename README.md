# DEADSHOT AI

Single-owner, Bengali-first Android personal assistant.

- **Working implementation branch:** `implementation/high-performance-unified-brain`
- **Canonical integration target:** `execution/three-phase-plan`
- **Current integration review:** [Draft PR #5](https://github.com/mdmilonkhanofc-hub/DEADSHOT-AI/pull/5) — open, not merged; build/test/device acceptance pending.
- **Three-phase plan:** `docs/THREE_PHASE_EXECUTION_PLAN_BN.md`
- **Status:** `docs/THREE_PHASE_EXECUTION_STATUS.md`
- **Execution ledger:** `docs/PHASE_EXECUTION_LEDGER.md`
- **Phase 2 specification:** `docs/PHASE_2_CHARACTER_AND_BOARDROOM_SPEC_BN.md`
- **Unified Brain v2:** `docs/UNIFIED_HIGH_PERFORMANCE_BRAIN_IMPLEMENTATION_BN_v2.md`
- **Latest implementation source snapshot:** `4b34f5d3c2042793bd16c8291172e9cd1756d2a3` (30 Dec 2026; includes high-performance Brain/provider work on this branch; build/device acceptance remains pending).

## Product invariants

- Permanent navigation remains Chat, History and Settings. Debate and Board Room are contextual from Chat.
- One Master Brain, shared skill registry/worker orchestration and one Sentinel policy boundary.
- Bengali (Bangladesh) is the default owner language; English/Banglish remains supported.
- Normal and Dark have distinct persona, voice-profile and visual identities. Dark has a broader specialist inventory, not broader permission or policy authority.
- Android 11/API 30 minimum and ARM64-first; no root-only capability is claimed.
- A profile, catalog entry, screen or test fixture is not completion evidence. Success needs verified postconditions or artifact receipts.

## Current source inventory

- 22 registered specialist roles and 22 canonical role→skill→engine bindings.
- 26 professional skill profiles: 23 engine-integrated but not device-verified, and 3 model-assisted text-only; target-device verified profiles remain zero.
- Shared worker limits: maximum 3 concurrent workers and 12 tasks per dispatch. A Board member bundle is capped at 8 assigned skills; per-skill results/statuses/receipts remain separate.
- Six Board members: Normal N1/N2/N3 and Dark D1/D2/D3, with distinct character, persona, speaker and voice-profile identifiers.
- Eight preferred offline TTS slots are configured. Installed Bangla voice availability and distinct audible timbres depend on the target phone and remain unverified.

## Unified High-Performance Brain v2 source implementation

The current working branch adds an online-first, offline-capable provider pool: five separate Gemini API slots, shared Groq and one on-device Qwen3.5-2B text Brain. Four functional Groups route general intelligence, deep reasoning/research, coding/engineering and multimodal/creative work. Group-aware routing, provider health/EWMA, streaming, bounded six-request cloud concurrency, same-request sibling-key quota protection and encrypted API-key storage are present in source.

Normal/Dark characters, the six-member Board Meeting, the 26-skill catalog and existing specialist orchestration are preserved. Dynamic Skill manifests and lifecycle checks provide the extension point for future Skills; new model-generated scripts are not executable.

This increment is **not accepted**. No owner API keys have been configured, no hard USD spend cap is enforced, and exact-head tests, Gradle build, APK, CI and Android device acceptance have not been run. Provider configuration and implementation gaps are documented in `docs/UNIFIED_HIGH_PERFORMANCE_BRAIN_IMPLEMENTATION_BN_v2.md`.

## Phase 1 source foundation

The source contains one MasterBrain/ModelRouter, specialist role/skill/engine wiring, bounded worker execution and timeout/cancellation/scope/nonce/receipt controls; persisted Normal/Dark character mode; bilingual owner command handling; Debate with owner-reviewed evidence and encrypted Android Keystore persistence; and character-aware TTS identity policy.

Phase 1 is **not accepted**. Exact-head test/build, independent review, Android 11+ Keystore recovery, real Bangla voice inventory and audible Normal/Dark distinction still require evidence.

## Phase 2 Board Room source implementation

The contextual Board Room is wired through Chat and AppContainer. Source includes conservative bilingual task-fit selection, canonical owner-chaired turn scheduling, explicit member targeting and cross-team fail-closed behavior; persisted agenda checkpoints; bounded per-member multi-skill execution; owner interruption and safe Pause/Stop cancellation/join; AES-GCM encrypted schema-v4 persistence with v2/v3 migration; and owner decision, dissent and unresolved-item controls.

Failed/blocked/timed-out or missing skill results keep the agenda checkpoint open and create unresolved/disagreement records. Oversized worker prompts are rejected rather than silently truncated. Active agenda restore consistency is validated without dropping terminal legacy sessions.

Board evidence is re-resolved from the Creator Research ledger. Only unambiguous owner-VERIFIED claims with valid reviewer identity and review timestamp are accepted; provenance is included in the evidence digest. Visible source excerpts are partial previews, not full external documents. Their stored-content hash does not prove the source is factually true.

A non-participant local-only verifier assesses evidence references, transcript, agenda, decisions, dissent, unresolved items and the exact draft minutes. Finalization fails closed if the agenda is incomplete, source/transcript/minutes change, evidence provenance is invalid or verification fails. The complete-review limit is 4,000 characters; oversized minutes are rejected rather than silently truncated.

The UI includes agenda state, attached evidence IDs, owner decisions/dissent/open items, six procedural role-emblem avatars, playback-bound speaking status, live captions with TalkBack semantics and a TTS status pulse. The pulse is a playback indicator, not measured audio amplitude. Reduced-motion amplitude/frame cadence respond to Android animator scale, Power Saver and thermal state.

Dark capabilities remain bounded to owner-supplied defensive indicator/advisory triage, heuristic static source/config review, 19 offline defensive text analyzers, supplied-log triage and scoped owner-approved GitHub operations. This is not full SAST, live penetration testing, arbitrary network scanning or arbitrary local shell/build execution.

## Phase state

| Phase | State |
|---|---|
| 1 — Core intelligence, specialist agents, Normal/Dark and Debate | Source foundation present — **NOT ACCEPTED** |
| 2 — Character teams, multi-skill agents, animated Chat and Board Meeting | Gap-closure source implementation on work branch — **NOT ACCEPTED** |
| 3 — Hardening, device acceptance and release | **BLOCKED** until Phases 1 and 2 are separately accepted |

## Verification boundary

JVM tests, Gradle compile, debug APK assembly, Android instrumentation and Android 11+ physical-device acceptance have **NOT RUN** on the current working branch. Offline Bangla voice timbres, Keystore process-death recovery, TalkBack order, caption timing, Power Saver/thermal behavior and sustained frame pacing remain **NOT VERIFIED** on the target phone.

GitHub Actions remains intentionally locked until all three phases and pre-CI reviews are complete. No phase is marked complete based on source changes alone.
