# DEADSHOT AI — Mandatory Release Scope Register

**Revision:** 1.0 · **Date:** 31 December 2026  
**Baseline:** main `a2169ad045abed2c5130b9c620723e9fe9109f90`  
**Integration candidate:** PR #24 / zero-based Phase 0–9 program  
**Purpose:** Trace each mandatory product capability to its UI, domain/use case, adapter, safety boundary, automated evidence and acceptance owner. This is a traceability register, not proof that every row is accepted.

## Status vocabulary

- **SOURCE_PRESENT:** implementation is visible in the inspected source; no end-to-end acceptance implied.
- **PARTIAL:** some source exists, but a required path or integration is missing.
- **EXTERNAL_SETUP:** source exists but requires a real account, key, OAuth grant, MCP tool or owner permission.
- **NOT_IMPLEMENTED:** no production implementation was found in the audited source.
- **BLOCKED:** acceptance requires an owner-only device, credential, signing key, or external account fact.
- **ACCEPTED:** only when the exact commit, passing tests, review and required device/external proof are attached in the Phase Acceptance Ledger.

## Cross-cutting invariants

Board Room, Agent Set and Personal Agent execution are backend-only. They have no dedicated visual screen or navigation route. The user invokes them explicitly with voice/text commands; only final summaries and relevant approval/progress information return to Chat. Browser, Document Studio and Creator Studio remain contextual visual workspaces.

1. Permanent navigation: Chat, History, Settings. Specialist workspaces are contextual surfaces.
2. Chat is clean conversation; Board Room and Agent Set are backend capabilities invoked by text/voice commands.
3. One Master Brain, one Capability/Skill Registry, one Sentinel policy boundary, one Mission Runtime, one Secret Broker, one Evidence/Receipt contract and one MotionRuntime. Do not add duplicate subsystems.
4. Compose UI → ViewModel → use case/domain → repository/interface → adapter. UI must not call HTTP clients, DAOs, system services or MCP directly.
5. No model output grants execution authority. External side effects require policy, scope, approval where applicable, idempotency, checkpoint and verified postcondition.
6. Owner-required cloud configuration is exactly Gemini key slots 1–5 and Groq key slot 1. No project/account-label/owner-attestation input. Per-key model discovery is independent; duplicate Gemini model IDs are valid.
7. Free-only policy is a model/account constraint, not something a public catalogue can prove. Unknown model IDs fail closed; no paid fallback and no sibling-key quota bypass. Account billing tier remains an external acceptance fact unless the provider adds a supported entitlement API.
8. API keys, refresh tokens, encryption keys, cookies and device credentials never enter prompts, memory, logs or generated artifacts.
9. No arbitrary fixed media-byte ceiling. Stream/chunk/resume, verify checksums and actual available storage. Parser/editor/memory budgets are separate control-plane constraints and must be explicit.
10. A source class, registered card, screen, PR description or test source file is not acceptance evidence.

## Release-scope traceability

| ID / package | User-visible surface | Domain / use case | Adapter / persistence | Authority / risk boundary | Automated evidence to run | Current audited source state |
|---|---|---|---|---|---|---|
| WP0 Repository truth & architecture | Settings/About, internal diagnostics | Source inventory, provenance, dependency and asset manifest, ADRs, release scope | Git tree, Gradle lock/dependency report, docs, SBOM | No unlicensed source/assets activated; no invented project licence | inventory consistency, ADR review, traceability completeness | PARTIAL; licence and owner device facts open |
| WP1 App shell & navigation | Chat, History, Settings | navigation, lifecycle, theme, Room/Keystore repositories | Compose app, ViewModels, AppContainer, Room, encrypted stores | UI/domain separation, migration safety, no lost conversations | navigation, accessibility, lifecycle, migration, build | SOURCE_PRESENT; exact-head and X6812 proof open |
| WP2 Motion & presentation | DEADSHOT Intelligence Core, progress, approval/evidence views | Motion events, reducer, profile compiler and Skill auto-binding | MotionRuntime, SkillMotionAutoProvisioner, ProfessionalSkillMotionProvisioner | Animation only reflects real state; no fabricated success | compiler, event transition, idempotency, sample skill binding, accessibility, frame pacing | SOURCE_PRESENT; sample-skill and device proof open |
| WP3 Voice & perception | voice mode, transcript, listening/speaking Core states | capture, wake/VAD, ASR/TTS, interruption, audio context | AudioCaptureController, offline ASR, Sherpa processors, AndroidSpeechOutput, audio pack installer | explicit permissions, foreground-service lifecycle, local/offline behavior, cancellation | ASR language suite, fresh-install offline Bengali, barge-in, permission/restart tests | SOURCE_PRESENT; Bengali target-phone voice/timbre proof open |
| WP4 Master Brain & model providers | model selector, streaming/cancel, route truth | deterministic command fast path, model-neutral request, memory/context | MasterBrain, ModelRouter, Gemini/Groq adapters, Local Qwen, encrypted memory | Free-only registry, no paid fallback, no quota evasion, credential isolation | key rotation, model allowlist, quota errors, provider swap, stream cancellation, memory grounding | PARTIAL; free account entitlement and zero-spend proof blocked |
| WP5 Unified execution & skills | contextual task progress, approval, evidence and recovery | capability registry, planner, mission DAG, worker, verifier, Board/Agent routing | SkillRegistry, TaskOrchestrator, Mission/Workflow runtime, Sentinel, Secret Broker, receipts | exact tool allowlist, approval, idempotency, scoped data, fail-closed verification | all mandatory skill E2E, DAG, worker timeout/cancel/recovery, receipts and Board evidence | PARTIAL; verify 22 core role bindings and 51 card-to-skill routes end-to-end; 14 MCP connector profiles require owner setup; 3 authoring profiles are text-only |
| WP6 Connectors, Git, Browser, Android operator | contextual connector/browser/Git/phone-action views | OAuth, MCP, repository operations, web automation, local phone commands | MCP transport/gateway, OAuth session, GitHub adapter, Browser, Android operator | exact scope, SSRF protection, user approval, postcondition, disconnect/revoke | live OAuth scopes/revoke, MCP handshake/tool schema, Git history, browser postconditions, offline phone action matrix | SOURCE_PRESENT / EXTERNAL_SETUP; live account and connection-level DNS pinning open |
| WP7 Research, documents, productivity | research citations, documents, schedules, Creator | research grounding, Office/PDF, scheduler, media timeline/render/export, YouTube | Research resolver, OfficeArtifactEngine/importer, WorkManager, Creator timeline, YouTube OAuth/client | evidence provenance, no formula evaluation, file integrity, publish approval and reconciliation | citations/contradictions, Office round-trip, large-file streaming, export probe, YouTube upload/visibility recovery | PARTIAL; Office streaming, corpus and live delivery evidence open |
| WP8 Security & reliability | privacy/security controls, audit, diagnostics | threat model, permission history, sandbox, fault recovery, performance | Sentinel, Secret Broker, encrypted stores, network policy, CI security jobs | least privilege, secrets isolation, SSRF, no critical findings | SAST/dependency scan, fault injection, process death, stress, battery/thermal/accessibility | PARTIAL; connection-level DNS pinning and independent security review open |
| WP9 Release engineering | build identity, release notes, upgrade/recovery UX | reproducible build, exact-head CI, signed APK, provenance and rollback | Gradle CI, APK signer, SHA-256, CycloneDX SBOM, migration runner | signing key protected; no release with critical gate open | exact-head JVM/lint/instrumentation, APK install/upgrade/rollback, signature, hash and SBOM | BLOCKED; CI and production signing/device evidence pending |

## Work-package implementation inventory

| Package | Required capability | Primary implementation entry points | Evidence path |
|---|---|---|---|
| WP0 | exact main/PR/source inventory | `docs/SOURCE_INVENTORY.md`, `docs/PHASE_0_9_STATUS.md`, `docs/ADR/` | `docs/RELEASE_SCOPE_REGISTER.md`, Git tree, PR and CI links |
| WP1 | clean Chat, History persistence, three-destination shell | `ui/DeadshotApp.kt`, `ui/ChatViewModel.kt`, `di/AppContainer.kt`, data repositories | `app/src/androidTest/java/com/deadshot/ai/NavigationAccessibilitySmokeTest.kt`; Room/store tests |
| WP2 | Orb/Core, shared typed motion, automatic skill profiles | `core/motion/`, `core/skills/SkillMotionAutoProvisioner.kt`, `ProfessionalSkillMotionProvisioner.kt` | `core/skills/SkillMotionAutoProvisionerTest.kt`, `ProfessionalSkillMotionProvisionerTest.kt`, motion tests |
| WP3 | microphone, ASR, VAD, wake, TTS, Bengali | `core/audio/AudioCaptureController.kt`, `OfflineAsrRuntime.kt`, `AndroidSpeechOutput.kt`, audio service | audio JVM tests; `VoiceModeStoreInstrumentedTest.kt`; X6812 voice report |
| WP4 | Gemini x5, Groq x1, Local Qwen, memory/RAG | `core/brain/MasterBrain.kt`, `ModelRouter.kt`, `core/providers/`, `core/memory/`, `GeminiModelCatalog.kt` | provider/memory/router tests, live account report, no-paid-spend evidence |
| WP5 | Skill registry, missions, Board, Agent, receipts | `core/capability/`, `core/skills/`, `core/mission/`, `core/workflow/`, `core/agent/`, `core/board/` | Skill coverage, selector/scheduler, verifier, recovery and receipt tests |
| WP6 | MCP, OAuth, Git, Browser, Android actions | `core/mcp/`, `core/github/`, `core/browser/`, `core/device/`, network policies | MCP schema/DNS/socket tests, Git history fixtures, live OAuth and device action matrix |
| WP7 | research, Office, scheduling, Creator and YouTube | `core/research/`, `core/documents/`, `core/scheduling/`, `core/media/`, Creator skills | Office streaming/round-trip, artifact hash, media QA, upload reconcile tests |
| WP8 | Sentinel, secrets, sandbox, reliability | `core/security/`, `core/network/`, `core/execution/`, encrypted stores | threat-model review, SAST/SCA, fault-injection and X6812 stress tests |
| WP9 | CI, signing, checksum, SBOM, rollback | `.github/workflows/android-ci.yml`, Gradle, release scripts, migration tests | exact-head run, signed APK, SHA-256, SBOM, install/upgrade/rollback report |

## Explicit capability readiness, not marketing claims

| Capability | Source status | What must be true before it can be advertised as operational |
|---|---|---|
| 26 native skill profiles | integrated in source (audit classification) | end-to-end test, exact permission path, real result receipt and target device where relevant |
| 14 MCP-backed profiles | connector-required | owner connects HTTPS server, approves exact tools/scopes, handshake and live action/postcondition test |
| 3 creative text-only profiles | model-assisted authoring | label as text deliverable and pass it to a downstream engine; do not call it a media renderer |
| 6 Personal Agents / 51 mapped skill cards / 22 core specialist roles | 26 skills are integrated but not device-verified; 14 require owner MCP setup; 3 are model-assisted text-only | every card must route to its declared Skill; connector-only and text-only statuses remain explicit; external actions require real adapter, permission, approval and postcondition |
| PDF import | unsupported in current source | add and licence-review a real text/OCR adapter, then prove extraction on scanned and digital PDFs |
| Local vision/image generation | not present in audited Qwen source | add a model/engine and verify RAM, licence, output and target-device operation |
| Generic AI image generation/editing provider | not present in audited source | add a provider/engine and explicit cost, safety, output and asset provenance handling |
| Knowledge RAG corpus | no verified bundled corpus in audit | populate with licensed sources, provenance, indexing, re-index and grounded retrieval tests |

## Closeout-branch native Android communication

The Android device operator now supports exact owner-authored `DIAL_NUMBER` and `COMPOSE_SMS` commands. The skill requests host owner approval. The executor launches Android `ACTION_DIAL` or `ACTION_SENDTO` only; it does not use `ACTION_CALL`, `SmsManager.sendTextMessage`, call-log permissions or direct-send permissions. The owner confirms inside Android's system Dialer/SMS Composer. Parser and CI architecture tests are present; exact-head build and physical-device acceptance are pending.

## Phase completion rule

The phase evidence ledger is authoritative. No rows above are marked ACCEPTED by this register. For every mandatory row, attach exact-source test/CI evidence and external/device evidence as required. Phase 0–9 may be accepted only when all of that phase's required ledger checks are complete.
