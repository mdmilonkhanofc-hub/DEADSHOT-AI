# Phase Execution Ledger — DEADSHOT AI

**Active implementation branch:** `work/phase-3-hardening`  
**Base plan branch:** `execution/three-phase-plan`  
**Plan:** `docs/THREE_PHASE_EXECUTION_PLAN_BN.md`  
**Phase 2 specification:** `docs/PHASE_2_CHARACTER_AND_BOARDROOM_SPEC_BN.md`  
**Updated:** 30 Dec 2026  
**Accepted phases:** 0/3

## Acceptance register

| Phase | State | Acceptance evidence still required |
|---|---|---|
| 1 — Core Intelligence, Specialist Agents and Dual Character | SOURCE FOUNDATION PRESENT — NOT ACCEPTED | exact-head tests/build, independent review, Android 11+ device proof and explicit sign-off |
| 2 — Character Teams, Multi-skill execution, Animated Chat and Board Meeting | IMPLEMENTATION GAP CLOSURE ON WORK BRANCH — NOT ACCEPTED | tests/build/review, complete UI/accessibility, Android device evidence and explicit sign-off |
| 3 — System-wide Hardening, Device Acceptance and Release | IMPLEMENTATION IN PROGRESS — OWNER-APPROVED SEQUENCING EXCEPTION | security/reliability/skill/UX/device/performance/licence/release reviews and final consolidated CI |

Owner authorized Phase 1 closure and Phase 2 implementation to proceed in parallel. Acceptance remains phase-specific.

## Phase 1 baseline and closure increment

- Existing baseline: 22 registered specialist roles and 22 canonical role→skill→engine bindings.
- Existing skill inventory: 26 professional skill profiles (23 integrated-not-device-verified; 3 model-assisted text-only).
- Existing worker limits: max 3 concurrent workers and max 12 tasks per dispatch, with timeout/cancellation/nonce/scope/receipt controls.
- Existing character foundation: Normal/Dark leads and three members per team with distinct speaker ID, voice-profile ID and persona-style data.
- Existing TTS foundation: eight preferred offline voice slots and bounded per-character prosody; actual voice inventory depends on Android device data.
- New source-level closure increment: character presentation tests now explicitly assert six distinct specialist persona styles; motion runtime scales amplitude and frame cadence using Android animator duration, Power Saver and thermal state.

Phase 1 acceptance is still open because tests/build/review/target-device evidence have not been produced on the current branch head.

## Phase 2 gap closure — implementation ledger

### Board routing and turn order

- Added `BoardTaskFitSelector`: bilingual phrase matching over registered team-role IDs, no default all-role fan-out, max eight skills per member and no automatic repository-write routing.
- Added `BoardMeetingTurnScheduler`: owner-chaired, agenda-aware deterministic rounds; canonical member order; explicit Normal/Dark seat targeting; mixed-team or cross-roster explicit targets block the full round.
- Integrated routing into the ChatViewModel Board flow; no-match requests are preserved as unresolved and dispatch no workers.
- Added agenda progression and bounded owner follow-up checkpoints.
- Fixed cancellation state: member batches recover from THINKING on cancellation, and Pause/Stop join the active coroutine before the controller persists final member states.

### Evidence and verifier gates

- Creator Research resolver now returns reviewer identity and review timestamp with the source record.
- Board evidence IDs must resolve uniquely to owner-verified records; project-ambiguous IDs, missing review metadata and unknown/unattached citations are rejected.
- Per-turn evidence citation format is validated against the session's attached IDs.
- Worker prompts include untrusted source metadata and a bounded excerpt preview. Preview limits are explicit; a full stored-excerpt hash binds the original source content.
- Added a separate non-participant verifier character and local-only verifier runtime.
- Verifier receipt binds the complete Board transcript digest, owner-reviewed evidence/provenance digest and exact minutes text digest.
- Minutes cannot finalize while the agenda is incomplete, no source is cited, verification fails, the transcript changes, source data changes or minutes are edited after verification.
- Added owner controls for additional verified evidence, decision proposals, dissent and unresolved items.

### Persistence and UI

- AppContainer wires controller, worker coordinator and verifier to the same Creator Research evidence resolver.
- Encrypted Board store schema is v4; v2/v3 migration preserves historic sessions but does not trust legacy v2 evidence IDs.
- Board UI displays agenda state, source IDs, live spoken captions, verifier state, previous verified minutes and owner notes.
- Added six procedural role-emblem avatars with playback-bound speaking aura.
- Added a TTS playback status pulse synchronized to actual host speaking state; this is **not** an audio-amplitude waveform.
- Added TalkBack semantics for headings, avatar/member states and live captions.
- Reduced-motion, Power Saver and Android thermal state lower motion amplitude/frame cadence in source.

## Changed source surface (base branch → work branch)

- `BoardMeetingController.kt`: role-aware agenda, source binding, provenance checks, receipt digests and fail-closed minutes.
- `BoardMeetingTurnScheduler.kt`: new deterministic owner-chair/member order scheduler.
- `BoardMeetingVerifier.kt`: new local-only, non-participant verifier.
- `BoardTaskFitSelector.kt`: new conservative bilingual role-fit selector.
- `BoardMeetingWorkerCoordinator.kt`: evidence-aware task prompts and cancellation recovery.
- `EncryptedBoardMeetingStore.kt`: schema-v4 migration and verifier/evidence/agenda persistence.
- `DebateEvidence.kt`, `CreatorResearchDebateEvidenceResolver.kt`: source review provenance.
- `AppContainer.kt`, `DeadshotApp.kt`: runtime/DI/UI integration.
- `BoardRoomPanel.kt`: agenda/minutes/evidence/notes, avatar emblems, captions, playback status and accessibility.
- `MotionFrameClock.kt`: reduced-motion, Power Saver and thermal-aware frame pacing.

## Added or expanded tests (not executed on this branch)

- `BoardTaskFitSelectorTest.kt`: Bangla/English intents, team boundaries, role restrictions, empty routing and per-member cap.
- `BoardMeetingTurnSchedulerTest.kt`: canonical order, direct registered role, explicit targeting, cross-team blocking and no fallback.
- `BoardMeetingVerificationTest.kt`: owner-reviewed evidence, receipt requirements, transcript/minutes binding, source change and non-participant verifier.
- `MotionFrameClockTest.kt`: normal/reduced motion amplitude and bounded nonzero identity movement.
- Expanded `BoardMeetingControllerTest.kt`, `CreatorResearchDebateEvidenceResolverTest.kt` and `CharacterPresentationCatalogTest.kt`.

## Verification status

| Check | Result |
|---|---|
| Targeted JVM unit tests | NOT RUN |
| Gradle compile | NOT RUN |
| Debug APK assembly | NOT RUN |
| Android instrumentation | NOT RUN |
| Android 11+ physical device | NOT RUN |
| Eight Bangla offline TTS voices | NOT VERIFIED |
| GitHub Actions | NOT DISPATCHED — locked |

These source changes must not be described as accepted or device verified. The Board verifier is a local-model semantic review, not a cryptographic guarantee of source truth; excerpt previews are partial, with full source content bound by a hash.

## Final CI lock

No Actions run is dispatched during this implementation increment. A consolidated clean run is eligible only after Phase 1, Phase 2 and Phase 3 implementation/pre-CI reviews are complete and frozen. Record exact SHA, run URL, job outcomes and artifact checksum.

## Latest source-level integrity hardening — application baseline `422d8f7af0002b56312ee3d3de46e873797318a8`

- Failed/blocked/timed-out specialist results or a mismatch between requested and returned skill counts keep the active agenda checkpoint open; unresolved items and conflicts are recorded.
- Worker prompts are not silently truncated: owner instructions are bounded at 8,000 characters, rendered prompt context at 12,000, and oversized prompts are rejected.
- Restore validation requires a consistent active agenda for non-terminal sessions, while preserving legacy terminal sessions.
- Draft minutes use a shared 4,000-character complete-review bound; oversized drafts are rejected by UI/ViewModel/controller/verifier. Limit+1 rejection test exists but is unexecuted.
- Power Saver and thermal state further scale motion and frame publication. Animator scale zero retains the product's 12% identity-motion floor, so the UI is not fully motion-free.
- Owner reviewer identity and review timestamp are mandatory for evidence and included in the source/provenance digest; excerpt previews are partial and a hash is not proof of source truth.


### Board minutes input validation correction — `422d8f7af0002b56312ee3d3de46e873797318a8`

The Board Room minutes field previously clipped user input with `take(4,000)`, which hid an oversized draft from the owner even though controller/verifier enforced the limit. It now preserves the full typed text, shows a live character count and explicit overflow error, and disables finalization while over `MAX_VERIFIER_MINUTES_CHARS`. The same shared controller constant is used by the UI. Source change only; Compose/device test remains pending.


## Follow-up source closeout — 30 Dec 2026

**Working branch:** `work/phase-1-2-closeout-fixes`  
**Latest source commit:** `2ebd1effb10b6e5eafb79b2706f6d4e9e7d953c5`

- Phase 1: Motion intensity now responds to live animator-scale changes, Power Saver broadcasts, thermal-status listener events and app resume. The intensity calculation is a pure tested policy with 12% identity-motion floor. Corrected a pre-existing reduced-motion test whose phase offset yielded 0.50 while asserting a value above 0.50.
- Phase 2: Task-fit routes timeline materialization/create requests to the existing `timeline_materializer` role and editing/review requests to `timeline_editor`. Added English and Bangla routing regression tests.
- Phase 2 UI: System Dashboard, Chat/network state, MotionStatusCard, Debate surfaces/status, speaker monograms, Orb approval state and Board avatar foregrounds now use active theme surface/accent tokens, registered character accents and centralized semantic status-color tokens instead of component-level palette literals.
- Added `MotionIntensityPolicyTest` (6 cases); expanded `BoardTaskFitSelectorTest` (3 cases); corrected `MotionFrameClockTest`.
- Source read-back and change-scope review completed. Automated test execution, Gradle build, emulator/instrumentation, physical-device evidence and independent reviewer acceptance remain outstanding.

**Acceptance remains unchanged:** Phase 1 NOT ACCEPTED; Phase 2 NOT ACCEPTED; accepted phases 0/3. Phase 3 implementation is now IN PROGRESS under the owner-approved sequencing amendment. No Actions workflow was dispatched.


## Phase 3 implementation ledger — 30 Dec 2026

**Working branch:** `work/phase-3-hardening`

### Security/privacy — Keystore key-loss handling
- Reviewed `CreatorProjectDataProtector.kt` and found that decrypt invoked a key loader that generated a new Android Keystore key when the existing alias was missing.
- Split key access by intent: encrypt may create a key; decrypt may only load an existing key. Missing key now throws an explicit `IOException` and refuses replacement.
- Added `CreatorProjectDataProtectorTest.kt` covering AES-GCM round-trip, no replacement-key request on decrypt after key loss, and tampered-ciphertext authentication failure.
- Source review confirms `CreatorProjectHistoryStore.save()` refuses to overwrite an existing project record when authenticated read fails, preserving the unreadable ciphertext for recovery investigation.
- Device-backed Keystore recovery and encrypted-store process-death tests remain unverified.

### Current validation state
- Source read-back: completed against the Phase 3 working branch after the code/test commits.
- `WorkflowOrchestrator.kt`: removed silent truncation of owner command context and rendered workflow prompts. Owner context over 8,000 characters now blocks before any dispatch; rendered prompts over 12,000 characters block the affected step rather than being truncated.
- Expanded `WorkflowOrchestratorVerificationTest.kt` with no-dispatch coverage for oversized owner context and oversized dependency context.
- `ApiKeyVault.kt`: serialized `put`, `remove`, `listProviderIds` and `getForAdapter` with a process-wide coroutine mutex, covering multiple vault instances. Replaced the shared predictable `.tmp` file with a unique temporary file and atomic rename cleanup.
- Added `ApiKeyVaultInstrumentedTest.kt` to issue eight concurrent encrypted provider-key writes and verify that every key remains readable.
- JVM tests: NOT RUN.
- Gradle compile/debug APK: NOT RUN.
- Android instrumentation/physical device: NOT RUN.
- GitHub Actions: NOT DISPATCHED — final consolidated CI lock remains active.
- Phase 1 NOT ACCEPTED; Phase 2 NOT ACCEPTED; accepted phases 0/3. Phase 3 implementation is in progress only; no release readiness claim is made.
