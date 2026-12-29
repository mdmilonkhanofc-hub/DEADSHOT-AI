# DEADSHOT AI

Single-owner, Bengali-first Android personal assistant.

Plan: docs/THREE_PHASE_EXECUTION_PLAN_BN.md  
Status: docs/THREE_PHASE_EXECUTION_STATUS.md  
Ledger: docs/PHASE_EXECUTION_LEDGER.md  
Phase 2 spec: docs/PHASE_2_CHARACTER_AND_BOARDROOM_SPEC_BN.md  
Branch: execution/three-phase-plan

## Product invariants

- Permanent navigation remains Chat, History and Settings. Debate and Board Room are contextual from Chat.
- One Master Brain, shared skill registry/worker orchestration, one Sentinel policy boundary.
- Bengali (Bangladesh) is the default owner language; English/Banglish remains supported.
- Normal and Dark differ in persona, voice and appearance. Dark has broader specialist capabilities, not greater authority or policy bypass.
- A profile/adapter/screen/test file is not completion evidence.
- Android 11/API 30 minimum; ARM64-first; no root-only guarantee.

## Source snapshot

Current source contains 22 specialist roles, 22 canonical role→skill→engine bindings, 26 professional skill profiles (23 engine-integrated but not device-verified; 3 model-assisted text-only) and six Board member profiles: three Normal and three Dark.

Each member owns multiple specific roles/skills according to responsibility. A member can dispatch up to eight assigned skills in one batch; existing worker concurrency remains at most three. Every skill has an individual output/status/receipt; grouped reporting preserves failures and evidence gaps.

Normal/Dark lead chat uses persisted mode, separate persona/voice identity and animated cyan/neutral versus near-black/crimson theme/Orb transition. The six specialist profiles have distinct speaker/voice IDs and eight preferred offline TTS slots including leads. Real voice availability/timbre depends on the installed device and is not verified yet.

Dark currently supports owner-supplied defensive indicator/advisory triage, bounded static source/config review, 19 offline defensive text-analysis modules, incident-log triage and scoped GitHub repository operations. This is not live penetration testing, full SAST or arbitrary local shell/build execution.

Board Meeting runtime is integrated into AppContainer/Chat at source level: roster resolver, lifecycle controller, encrypted AES-GCM store, worker coordinator, multi-skill reports and playback event synchronizer. Chat has a contextual Board Room panel with team selection, owner follow-up, three member cards, transcript/status, controls and procedural Canvas avatars. No separate permanent Board navigation is added.

Still incomplete: intent-aware skill selection; chair/agenda turn engine; host-trusted evidence resolver; independent Board verifier and dissent-aware synthesis; final minutes gate/UI; richer avatars and accessibility/reduced motion. Until real evidence/verifier receipts exist, Board finalization fails closed. Debate remains separate.

## Phase state

| Phase | State |
|---|---|
| 1 — Core intelligence, specialist agents, Normal/Dark and Debate | In progress — not accepted |
| 2 — Character teams, multi-skill agents, animated Chat and Board Meeting | Implementation active — not accepted |
| 3 — Hardening, device acceptance and release | Blocked |

Phase 1 closure and Phase 2 implementation proceed in parallel by owner instruction; neither phase can be marked accepted without its own checks/evidence. Phase 3 requires both accepted.

## Verification

Current snapshot JVM tests/build/instrumentation/physical-device checks have not been run. GitHub Actions remains locked until all three phases and pre-CI reviews are complete; only then is the consolidated final clean run eligible.
