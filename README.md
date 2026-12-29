# DEADSHOT AI

Single-owner, Bengali-first Android personal assistant.

**Active execution plan:** docs/THREE_PHASE_EXECUTION_PLAN_BN.md  
**Execution status:** docs/THREE_PHASE_EXECUTION_STATUS.md  
**Phase ledger:** docs/PHASE_EXECUTION_LEDGER.md  
**Active planning branch:** execution/three-phase-plan

## Product invariants

- Permanent navigation stays Chat, History and Settings. Debate and the future Board Room open contextually from Chat.
- Bengali (Bangladesh) is the default owner-facing language; English/Banglish input remains supported.
- One Master Brain coordinates registered skills and specialist workers. Agent roles are backend execution identities, not separate user accounts or permanent navigation destinations.
- Paid provider routing stays disabled unless explicitly configured and approved. No silent paid fallback.
- External account access, sensitive data transfer and consequential writes remain owner-approved.
- A registered profile, adapter or UI card is not proof that a complete capability works. Every completion claim requires real execution and verification evidence.
- Android 11 / API 30 minimum; ARM64-first; no root-only guarantees.

## Current source snapshot

The implementation source contains one Master Brain, 16 specialist role definitions, 16 SkillBacked worker registrations, 21 professional skill profiles, 12 character profiles and an integrated multi-character Debate runtime.

Normal and Dark profiles, character-aware offline TTS selection, the Debate Room card, speaker attribution and Debate pause/resume/stop logic already exist in source. Ordinary chat/voice character-mode control still needs completion, some profiles have no avatar assets, Debate session state is in-memory, and evidence attachment to each Debate contribution needs stronger integration.

A distinct, durable Board Meeting coordinator, chair/agenda workflow, evidence-and-dissent-aware minutes store and Board Room UI have not been found in the current source inventory. Debate must not be described as Board Meeting.

Source-level integration is not equivalent to a successful exact-head build, verified installed voice, Android 11 physical-device acceptance, signed APK or release readiness. See the status and ledger documents for the evidence boundary.

## Three sequential phases

| Phase | Scope | State |
|---|---|---|
| 1 | Core intelligence, specialist agents, Normal/Dark and Debate completion | Not started |
| 2 | Real Agent Board Meeting and full capability integration | Blocked until Phase 1 acceptance |
| 3 | System-wide hardening, physical-device acceptance and release | Blocked until Phase 2 acceptance |

Only one phase may be active at a time. The next phase starts after the previous phase is fully implemented, reviewed and accepted.

## CI policy

GitHub Actions remains manual-only. Do not dispatch CI during Phase 1 or Phase 2. Do not dispatch it during Phase 3 implementation. Run the consolidated clean CI only after all three phases and their pre-CI reviews are complete. The last historical run is not a current source-head pass; see docs/THREE_PHASE_EXECUTION_STATUS.md.

## Build

Requirements: JDK 17, Gradle wrapper 9.6.0, Android Gradle Plugin 9.4.0, Android SDK platform 37.0, Build Tools 37.0.0.

    ./gradlew --no-daemon :app:testDebugUnitTest
    ./gradlew --no-daemon :app:assembleDebug
