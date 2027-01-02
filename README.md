# DEADSHOT AI

Single-owner, Bengali-first Android personal assistant.

- **Current unified-upgrade implementation branch:** `work/unified-final-upgrade-2027-01`
- **Current source review:** Draft PR #29 targets `execution/three-phase-plan`
- **Unified upgrade implementation status:** `docs/UNIFIED_UPGRADE_IMPLEMENTATION_STATUS_BN.md`
- **Previous consolidated integration branch:** `integration/phase-1-3-unified`
- **Canonical integration target:** `execution/three-phase-plan`
- **Three-phase plan:** `docs/THREE_PHASE_EXECUTION_PLAN_BN.md`
- **Execution status:** `docs/THREE_PHASE_EXECUTION_STATUS.md`
- **Execution ledger:** `docs/PHASE_EXECUTION_LEDGER.md`
- **Phase 2 specification:** `docs/PHASE_2_CHARACTER_AND_BOARDROOM_SPEC_BN.md`
- **Third-party inventory / SBOM / release gates:** `docs/THIRD_PARTY_COMPONENTS_AND_RELEASE_GATES.md`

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
- Shared Skill execution uses a three-worker runtime back-pressure budget; provider DAG planning has no fixed task-count ceiling. A Board member bundle is capped at 8 assigned skills; per-skill results/statuses/receipts remain separate.
- Six Board members: Normal N1/N2/N3 and Dark D1/D2/D3, with distinct character, persona, speaker and voice-profile identifiers.
- Eight preferred offline TTS slots are configured. Installed Bangla voice availability and distinct audible timbres depend on the target phone and remain unverified.

## Unified Brain and online provider integration

The consolidated draft includes five separately configured Gemini slots, one shared Groq slot and the on-device Local Brain. Four provider Groups route tasks online-first when an enabled provider supports the required modality; Local remains available when requested or when cloud is unavailable. Owner-authorized conversation, PERSONAL/CONFIDENTIAL task context, project memory and supported image inputs may be sent to enabled online providers without separate app-side per-provider privacy or paid-use acknowledgement gates.

Provider-owned safety policies, terms, account permissions, rate limits, quotas, billing and model context/modality limits remain effective. DEADSHOT AI does not evade a quota or billing rejection by rotating sibling Gemini keys. API keys, Keystore keys and authentication material remain in secure local storage and are never inserted into model prompts.

The Brain removes fixed app-side prompt/output, dependency text, provider DAG task-count and workflow context-size ceilings. Response and image buffering use current Android heap headroom. Concurrent provider/Skill execution retains runtime back-pressure to protect the device; this is not a file-size limit.

Creator trusted-media import streams media through fixed-size buffers and uses available storage, integrity checks and atomic finalization instead of fixed byte caps. The delivery archive helper is hardened but production callsite wiring has not yet been verified. Office document parsing and structured timeline metadata remain separately bounded.

## Phase 1 source foundation

The source contains one MasterBrain/ModelRouter, specialist role/skill/engine wiring, bounded worker execution and timeout/cancellation/scope/nonce/receipt controls; persisted Normal/Dark character mode; bilingual owner command handling; Debate with owner-reviewed evidence and encrypted Android Keystore persistence; and character-aware TTS identity policy.

Phase 1 is **NOT ACCEPTED**. Exact-head test/build, independent review, Android 11+ Keystore recovery, real Bangla voice inventory and audible Normal/Dark distinction still require evidence.

## Phase 2 Board Room source implementation

The contextual Board Room is wired through Chat and AppContainer. Source includes conservative bilingual task-fit selection, canonical owner-chaired turn scheduling, explicit member targeting and cross-team fail-closed behavior; persisted agenda checkpoints; bounded per-member multi-skill execution; owner interruption and safe Pause/Stop cancellation/join; AES-GCM encrypted schema-v4 persistence with v2/v3 migration; and owner decision, dissent and unresolved-item controls.

Failed/blocked/timed-out or missing skill results keep the agenda checkpoint open and create unresolved/disagreement records. Owner context and workflow dependency output are passed without fixed character truncation; device memory and provider context windows remain authoritative. Active agenda restore consistency is validated without dropping terminal legacy sessions.

Board evidence is re-resolved from the Creator Research ledger. Only unambiguous owner-VERIFIED claims with valid reviewer identity and review timestamp are accepted; provenance is included in the evidence digest. Visible source excerpts are partial previews, not full external documents. Their stored-content hash does not prove the source is factually true.

A non-participant local-only verifier assesses evidence references, transcript, agenda, decisions, dissent, unresolved items and the exact draft minutes. Finalization fails closed if the agenda is incomplete, source/transcript/minutes change, evidence provenance is invalid or verification fails. The complete-review limit is 4,000 characters; oversized minutes are rejected rather than silently truncated.

The UI includes agenda state, attached evidence IDs, owner decisions/dissent/open items, six procedural role-emblem avatars, playback-bound speaking status, live captions with TalkBack semantics and a TTS status pulse. The pulse is a playback indicator, not measured audio amplitude. Reduced-motion amplitude/frame cadence respond to Android animator scale, Power Saver and thermal state.

Dark capabilities remain bounded to owner-supplied defensive indicator/advisory triage, heuristic static source/config review, 19 offline defensive text analyzers, supplied-log triage and scoped owner-approved GitHub operations. This is not full SAST, live penetration testing, arbitrary network scanning or arbitrary local shell/build execution.

Phase 2 is **NOT ACCEPTED** until exact-head tests/build, complete Board review, accessibility checks and Android 11+ physical-device evidence are recorded.

## Phase 3 hardening implementation

The owner explicitly authorized Phase 3 implementation to begin before Phase 1 and Phase 2 acceptance. Current source hardening includes:

- Creator project decryption fails closed when its existing Keystore key is missing; it does not generate a replacement key while reading old ciphertext.
- API-key vault operations are serialized across instances and use unique temporary files plus atomic replacement.
- Encrypted memory, Board, Debate, workflow-approval, scheduled-task, MCP configuration and owner-authority persistence now share process-wide locks across instances. Existing encrypted records are not overwritten by a replacement Keystore key after key loss; temporary files are unique and cleaned up.
- Owner context, task instructions and workflow dependency output no longer use fixed character caps; full context is passed to the selected Skill/provider subject to Android runtime memory and provider context-window limits.
- Google Identity Services OAuth dependency is declared for the existing YouTube authorization client; tokens remain memory-only.
- Release signing reads owner-supplied environment variables and refuses release signing without an external keystore and all required values. No signing secret is stored in source control.
- Final manual-only CI is configured to generate a CycloneDX aggregate dependency SBOM and checksum it with the build artifact.

Phase 3 source hardening is **INTEGRATED IN DRAFT — NOT ACCEPTED**. These are source changes and configured checks, not proof of a successful build, executed test, resolved SBOM review or device acceptance.

## Phase state

| Phase | State |
|---|---|
| 1 — Core intelligence, specialist agents, Normal/Dark and Debate | Source foundation present — **NOT ACCEPTED** |
| 2 — Character teams, multi-skill agents, animated Chat and Board Meeting | Gap-closure source implementation — **NOT ACCEPTED** |
| 3 — Hardening, device acceptance and release | **IN PROGRESS — NOT ACCEPTED** under owner-approved sequencing amendment |

## Verification boundary and release gate

- Targeted JVM tests: **NOT RUN** on the current Phase 3 HEAD.
- Gradle compile: **NOT RUN**.
- Debug APK assembly: **NOT RUN**.
- Android instrumentation: **NOT RUN**.
- Android 11/API 30 physical-device acceptance: **NOT RUN**.
- Eight distinct offline Bangla TTS voices, Keystore hardware properties/recovery, TalkBack order, caption timing, Power Saver/thermal behaviour, low-memory recovery and sustained frame pacing: **NOT VERIFIED**.
- CycloneDX SBOM task and artifact checksums are configured in the manual workflow, but have not been generated or reviewed.
- Release signing credentials/keystore, signature verification, install/upgrade and rollback evidence are not present.
- GitHub Actions remains intentionally locked until all three phases and pre-CI reviews are complete and frozen. The final workflow is manual-only; no Actions run is claimed.

Phase 1 and Phase 2 remain independently unaccepted. Phase 3 implementation does not waive their acceptance gates. See `docs/THREE_PHASE_EXECUTION_STATUS.md`, `docs/PHASE_EXECUTION_LEDGER.md` and `docs/THIRD_PARTY_COMPONENTS_AND_RELEASE_GATES.md` for current blockers.


## Consolidated validation status

Draft PR #6 targets `execution/three-phase-plan`. Phase 1/2 motion and theme corrections, Phase 3 hardening and Unified Brain/provider changes are consolidated for review. No exact-head JVM tests, Gradle compile, APK assembly, instrumentation or Android 11+ physical-device acceptance have run. Accepted phases remain **0/3**. Do not merge until those checks and independent review pass.


## MCP, command-workflow and live Creator wiring audit — 30 December 2026

Owner-authorized conversation, PERSONAL/CONFIDENTIAL task/project context may be sent to connected/enabled MCP servers only through their exact owner-approved tool allowlist. The former per-server personal-data consent UI and gateway block are removed. MCP response/request/tool-result buffering, tool descriptions, tool count, server count, tool-allowlist count and encrypted registry storage no longer have the former fixed byte/character/count ceilings; payload buffering and encrypted registry file size use current Android heap headroom. Tool schema validation, safe server setup, credential isolation, remote-result untrusted-data handling and exact owner approval for high-risk side effects remain.

Command-driven workflow command, character/screen context, planner prompt and step-status output no longer use fixed character truncation. Local KnowledgeAugmentingProvider no longer shortens its context. The inactive legacy OpenRouter free-only adapter is not part of the current Unified Brain provider pool; current online model adapters are the configured Gemini slots and Groq.

Creator source import and ZIP packaging helpers have no fixed default media-byte cap, but their wiring into the live Creator Studio production import/export path has not yet been verified. Treat end-to-end unlimited Creator file handling as NOT VERIFIED until those callsites are proven and large-file device tests pass. Office XML import (12 MB compressed / 10 MB expanded) remains a separate bounded parser needing a streaming redesign.

MCP/command/workflow/Creator test source has been added or updated but **has not been executed**. No exact-head JVM test, Gradle build, APK assembly, instrumentation or Android 11+ physical-device acceptance has run. Accepted phases remain **0/3**.
