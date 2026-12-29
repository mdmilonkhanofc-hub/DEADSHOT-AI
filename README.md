# DEADSHOT AI

Single-owner, Bengali-first Android personal assistant.

**Active execution plan:** `docs/THREE_PHASE_EXECUTION_PLAN_BN.md`  
**Execution status:** `docs/THREE_PHASE_EXECUTION_STATUS.md`  
**Phase ledger:** `docs/PHASE_EXECUTION_LEDGER.md`  
**Phase 2 character/Board Room spec:** `docs/PHASE_2_CHARACTER_AND_BOARDROOM_SPEC_BN.md`  
**Active implementation branch:** `execution/three-phase-plan`

## Product invariants

- Permanent navigation stays Chat, History and Settings. Debate and the future Board Room open contextually from Chat.
- Bengali (Bangladesh) is the default owner-facing language; English/Banglish input remains supported.
- One Master Brain coordinates registered skills and specialist workers. Agent roles are backend execution identities, not separate user accounts or permanent navigation destinations.
- Paid provider routing stays disabled unless explicitly configured and approved. No silent paid fallback.
- External account access, sensitive data transfer and consequential writes remain owner-approved.
- A registered profile, adapter or UI card is not proof that a complete capability works. Completion requires real execution and verification evidence.
- Android 11 / API 30 minimum; ARM64-first; no root-only guarantees.

## Current implementation snapshot

The active execution branch contains one Master Brain, 16 specialist role-to-skill-to-engine mappings, 16 SkillBacked worker registrations, 21 professional skill profiles and 12 registered character profiles.

The skill catalog reports 18 source-integrated capabilities as `INTEGRATED_NOT_DEVICE_VERIFIED` and three text-planning capabilities as `MODEL_ASSISTED_TEXT_ONLY`. None are marked target-device verified.

Normal and Dark are connected to persisted conversation mode, Chat text and voice commands. Both keep identical tool authority and privacy/approval rules. Character-aware Android TTS uses installed offline voices and stable voice-profile locks. When a device exposes only one compatible offline voice, characters share that timbre; separate voices are not claimed without evidence.

The Debate runtime is distinct from Board Meeting. It supports registered participants, verified research-ledger citations, a local-only model-assessed non-participant verifier, with host-checked evidence IDs and transcript completeness; semantic source-support is a model assessment, not cryptographic proof, encrypted Android Keystore AES-GCM session persistence and Pause/Resume/Stop controls. An incomplete transcript cannot be accepted as converged.

The inspected source provides monogram/presentation fallback but no character avatar image assets. Actual offline Bangla TTS availability, audible character distinction and Keystore recovery still require an Android 11+ physical-device test.

## Three phases and parallel foundation lanes

| Phase | Scope | State |
|---|---|---|
| 1 | Core intelligence, specialist agents, Normal/Dark and Debate completion | **In progress — not accepted** |
| 2 | Character teams, differentiated voice/personality, dynamic Normal/Dark Chat, real Agent Board Meeting | **Foundation active; runtime integration gated by Phase 1 acceptance** |
| 3 | System-wide hardening, physical-device acceptance and release | Blocked until Phase 2 acceptance |

Phase 2 foundation now includes registry-backed three-member-per-team roster validation and dynamic Normal/Dark palette tokens with animated Chat theme wiring. These are not yet wired to the historic six-member production roster or live meeting UI. A distinct durable Board Meeting coordinator, agenda/chair workflow, evidence-and-dissent-aware minutes store, member-specific voices and avatar Board Room remain Phase 2 integration work. Debate must not be renamed or presented as Board Meeting. Phase 1 validation and independent Phase 2 foundation may proceed in parallel; integration/acceptance still waits for Phase 1 acceptance.

## Verification and CI

The Phase 1 test sources exist, but current-head Gradle tests/build and Android instrumentation tests have not been run. No Android 11+ physical-device acceptance has been recorded. See the status and ledger documents for the precise remaining gates.

GitHub Actions remains manual-only and must not be dispatched during Phase 1 or Phase 2, or during Phase 3 implementation. Run the consolidated clean CI only after all three phases and their pre-CI reviews are complete. Historical CI runs do not establish a current-head pass.

## Build

Requirements: JDK 17, Gradle wrapper 9.6.0, Android Gradle Plugin 9.4.0, Android SDK platform 37.0, Build Tools 37.0.0.

    ./gradlew --no-daemon :app:testDebugUnitTest
    ./gradlew --no-daemon :app:assembleDebug
