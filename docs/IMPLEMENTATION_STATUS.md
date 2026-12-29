# DEADSHOT AI — Implementation Status Snapshot

**Active plan:** docs/THREE_PHASE_EXECUTION_PLAN_BN.md  
**Execution branch:** execution/three-phase-plan  
**Status document:** source inventory snapshot; not a release report  
**New-plan phase acceptance:** 0/3

## Verified source inventory

Inspection is based on the Android/Kotlin implementation source in the repository's implementation branch. The following is source evidence only; no new build, Gradle test, instrumentation test, APK build or physical-device test was executed while setting up this plan.

| Area | Verified in source | Current limitation |
|---|---|---|
| Master Brain | One MasterBrain, ModelRouter, local model path and optional provider path | Device model setup, provider failover and target-phone performance require acceptance |
| Specialist roles | AgentRoleCatalog defines 16 backend roles | Roles are not independent model instances |
| Specialist workers | AppContainer registers 16 SkillBackedSpecialistWorkerAdapter mappings | Each mapping still depends on its linked skill and required engine readiness |
| Worker orchestration | Parallel coroutine execution with at most 3 concurrent workers and 12 tasks per dispatch; task scope, timeout and task/output-bound verification receipt checks | End-to-end failure, recovery, cancellation and receipt integrity need targeted acceptance |
| Professional skills | 21 profiles; 18 engine-integrated source paths and 3 model-assisted text-only paths | Source integration is not proof of production-quality or device-verified behaviour |
| Characters | 12 CharacterRegistry profiles, including Normal and Dark; unique speaker IDs and per-character voice profile IDs | Character avatar asset IDs are null; ordinary Chat character-mode control is incomplete |
| TTS | AndroidSpeechOutput selects and locks offline voices by character ID and applies bounded per-character prosody | Actual Bangla offline voice availability is device-dependent; Normal/Dark may share one base voice if only one compatible installed voice exists |
| Debate | DebateSessionController and DebateRuntime; 2–12 registered characters; unlimited total session rounds, maximum 20 rounds per command; independent verifier gate | Session store is in-memory; Debate session cannot be relied on after process death; Debate turns currently attach no evidence IDs by default |
| Debate UI | Chat displays a Debate Room card with participant chips, active speaker, recent turns, evidence state and Pause/Resume/Stop controls | Debate is not Board Meeting |
| Board Meeting | No separate BoardMeeting coordinator, meeting store, chair/agenda workflow or Board Room UI found in the inspected source inventory | Not implemented; planned for Phase 2 |
| Navigation | Chat, History and Settings are permanent; Debate is contextual in Chat | Board Room should also remain contextual |
| Android / release | Android app shell, Gradle project, tests and manual CI workflow exist | Current-head build/test, device acceptance, signing and rollback proof are not established |

## Existing test-source coverage

The source tree contains targeted tests for specialist role contracts, skill-backed worker adapters, worker orchestration, character presentation and Debate session rules. Test files are not evidence of a passing test run. The new execution plan requires those tests and missing integration tests to be reviewed and run at the correct gate.

## Historical CI evidence

The most recent historical run inspected was Android foundation CI run 52441576864 (run #25), on commit 93f97f8f67fbace402ce0da6ab5751094ca38c60.

- JVM unit tests: passed in that run.
- Debug APK assembly: passed in that run.
- API 30 Android instrumentation smoke-test compilation: failed because NavigationAccessibilitySmokeTest.kt imported an unresolved assertExists symbol.
- APK checksum and artifact upload: skipped after the instrumentation compile failure.
- Subsequent source notes indicate that import was removed in a later source change, but no successful CI result for the latest source head was verified.

Workflow configuration is manual workflow_dispatch-only. No CI was dispatched while the new plan was created.

## New three-phase execution status

| Phase | Status | Required outcome |
|---|---|---|
| 1. Core Intelligence, Specialist Agents and Dual Character | NOT STARTED | Complete agent/skill wiring and readiness, Normal/Dark chat and voice mode, Debate evidence/runtime reliability and focused checks |
| 2. Real Agent Board Meeting and Full Capability Integration | BLOCKED BY PHASE 1 | Durable board workflow with real worker roster, evidence, dissent, verifier, recovery, UI and integrated capability inventory |
| 3. System-wide Hardening, Device Acceptance and Release | BLOCKED BY PHASE 2 | Security/privacy, reliability, target Android 11 device acceptance, one final consolidated CI/clean run, artifact and rollback evidence |

## Completion semantics

A component is Complete only when its real handler, DI wiring, permission boundary, success/failure path, persistence/recovery, user-facing behaviour and verification evidence agree. A profile, adapter registration, UI card, model response or source test fixture alone is not completion.

GitHub Actions CI must remain undispatched until all three new phases are implemented, reviewed and accepted. The final consolidated CI/clean run belongs at the end of Phase 3.
