# DEADSHOT AI — Unified Master Architecture v4.0
## Ten-phase implementation and acceptance plan

**Revision date:** 29 December 2026  
**Target repository:** \`mdmilonkhanofc-hub/DEADSHOT-AI\`  
**Implementation branch:** \`implementation/v3.4-foundation\`  
**Planning authority:** Consolidated Master Plan v3.3, its contracts and WP0–WP16, carried forward under the unified v4.0 architecture baseline.  
**Purpose:** Re-sequence the entire agreed scope into exactly ten dependency-ordered phases. No feature family is removed or downgraded by this re-grouping.

## 1. Architecture invariants

1. **One product surface, one Master Brain, one capability registry, one execution system, one evidence system and one shared motion runtime.** Skills, agents, characters, browser, Git, MCP and creator engines remain backend capabilities or contextual surfaces—not duplicate permanent navigation systems.
2. **Online-capable by default.** With validated internet, policy-approved cloud models, live retrieval, OAuth, MCP and network APIs may operate. When disconnected, only capabilities explicitly classified and tested as \`FULL_LOCAL\` or \`DEGRADED_LOCAL\` can execute; \`QUEUE_ONLY\` waits and \`NETWORK_REQUIRED\` fails honestly. Cache is never described as live.
3. **Bangladesh-first:** \`bn-BD\`, \`Asia/Dhaka\`, Bangladesh account/region/quota checks, low-bandwidth/mobile-data awareness and natural Bengali/Banglish/English input. Bengali remains the default user-facing language.
4. **Zero unapproved spend:** paid model routing and paid fallback remain disabled by default. Free quota is live-checked, bounded and never represented as unlimited.
5. **Owner control and independent Sentinel:** the model cannot grant itself permissions. External, destructive, publishing, payment, account and sensitive device operations require a payload/scope-bound owner approval and postcondition verification.
6. **Real execution only:** catalog entries, prompts, screenshots, manifests, model confidence and generated descriptions do not prove a feature is executable. Readiness must come from an adapter health check; success must come from independently verified evidence.
7. **Animation is a platform contract:** every skill's declarative manifest automatically compiles and binds a version-matched motion profile. No fake progress, success animation before verification, arbitrary animation code or per-skill hand-wiring.
8. **Android 11 / API 30, ARM64, no-root target.** Device RAM, storage, thermal and codec capability must be measured on the actual phone; owner-specified device family is not a benchmark result.
9. **Legacy source remains read-only until provenance, licence, dependency, security and regression review passes.** No blind import of hundreds of source files.
10. **No phase is accepted by documentation alone.** Tests, exact-commit CI, real adapter behavior, artifact/evidence and device acceptance are separate gates.

## 2. Ten phases

| Phase | Name | Included work packages | Scope | Implementation deliverable (execution tests deferred) |
|---|---|---|---|---|
| 1 | Repository Truth, Android Foundation & Product Shell | WP0–WP1 | Current repository/source inventory; access and branch truth; license/dependency/asset/model inventory; Android project, DI, persistence, lifecycle; Bengali design tokens; Chat/History/Settings navigation; build/CI reproducibility; architecture ADRs. | Verified source/dependency/license inventory, app scaffold, DI, persistence and final navigation implemented; build/test execution held for the final convergence checkpoint. |
| 2 | Motion, Interaction & Frontend Presentation Platform | WP2 | Shared event bus/reducer; assistant Orb; message/task/approval/verification/error states; voice, browser, Git, MCP and creator motion templates; Skill Motion Manifest schema and compiler; atomic skill+motion registration; reduced-motion, low-resource and screen-reader behavior; visual regression harness. | Shared motion runtime, manifest compiler, declarative templates, feature bindings, reduced-motion/low-resource paths, accessibility semantics and visual-test fixtures implemented. Test execution deferred. |
| 3 | Bengali Voice, Audio Runtime & Realtime Multimodal Perception | WP3–WP4 | bn-BD/Banglish normalization; microphone consent; wake-word, VAD, offline ASR packs, language identification, offline Bangla TTS, speaker identity, Normal/Dark voice, streaming playback, barge-in; image/file/audio/video input; one-shot screen capture and changed-frame perception; attachment/Share intake. | Bengali voice/perception adapters, model-pack lifecycle, permission flow, multimodal input and changed-frame wiring implemented; acceptance corpus and test fixtures prepared for final verification. |
| 4 | Master Brain, Fast Decision Engine & Provider Gateway | WP5 | Deterministic fast path; intent/confidence and task classification; local/cloud model contracts; model/provider router; free-tier catalog and live quota handshake; privacy-aware routing; stream/cancel/timeout/failover; cost/token/latency controls; paid fallback kill switch; online search/API policy. | Fast path, model/provider adapters, free-quota/budget guard, privacy routing, cancellation/failover and provider settings wired; integration tests deferred. |
| 5 | Encrypted Memory, RAG, Knowledge Graph & Context Intelligence | WP6 | Permissioned episodic/semantic memory; encrypted store; personal knowledge inbox; RAG and source provenance; entity/relationship graph; context compiler; preference/decision ledger; inspect/correct/export/delete; retention and isolation boundaries. | Encrypted memory, RAG, knowledge graph, context compiler, provenance and owner data controls implemented and connected; test execution deferred. |
| 6 | Unified Skills, Specialist Agents, Mission Execution & Characters | WP7–WP8 | Capability schema/registry; all planned professional skill profiles and real engine adapters; 16 specialist worker roles, including the Creator Timeline Editor role; bounded worker orchestration and result aggregator; Sentinel/Secret Broker/per-task workspace; plan/DAG/parallel locks; durable mission checkpoints/replan/recovery; idempotency; receipts/verifier; Normal/Dark personas; up to 12 registered Debate characters with no fixed round cap and independent evidence convergence; registry-driven Boardroom with real members/voices. | All agreed skill/agent/character definitions have concrete engine interfaces and adapters, production registration, Sentinel/Secret Broker wiring, durable mission/approval/recovery, debate/boardroom execution and artifact verification. Test execution deferred. |
| 7 | MCP, OAuth, Connectors, Git & Power Library | WP9–WP10 | Curated connector center in Settings/contextual Chat; current MCP protocol and transports; OAuth/PKCE, scopes, refresh/revoke; GitHub, YouTube, Google and supported productivity connectors; real Git clone/tree/history/diff/branch/commit/PR/workflows; repository and skill intake; provenance, SBOM, license/security scan, quarantine, versioning and rollback. | OAuth/MCP/connectors/Git/power-intake engines, account lifecycle, scope controls, quarantine, provenance and rollback wired. External account test credentials/scopes remain owner-consented prerequisites. |
| 8 | Browser Automation, Native Android Operator & Screen Intelligence | WP11 | Isolated browser profiles; DOM/accessibility/vision grounding; safe navigation/forms/downloads; app intents/share/content providers; native offline phone commands; protected-setting system handoff; notification integration; owner-granted accessibility; one-shot screen capture, change detection and postcondition verification. | Browser, native Android operator, protected-settings handoff, Share, screen capture and change-detection adapters wired to OS permissions and postcondition receipts. Physical acceptance deferred. |
| 9 | Research, Documents, Productivity, Creator & Media Delivery | WP12–WP14 | General research and claim/evidence ledger; PDF/document/spreadsheet ingestion and citations; routines/reminders/notification triage/share inbox; creator planning; photo, graphics, audio, voiceover, sound design, motion graphics, video timeline/edit/render, Shorts, thumbnails, metadata, rights and QA; artifact library/versioning; YouTube packaging/upload/resumable recovery. | Research, PDF/docs/sheets, productivity and Creator engines wired to create real artifacts; editor/audio/media/thumbnail/rights/QA/delivery and resumable publishing adapters implemented. Render/upload QA deferred. |
| 10 | Security, Reliability, Performance, Device Acceptance & Release | WP15–WP16 | Threat model; Sentinel adversarial tests; privacy/egress audit; dependency/licence/SBOM and secret scan; cost controls; resource governor; RAM/thermal/battery/network/performance; accessibility and visual regression; 200-task benchmark; Android 11 physical acceptance; signing, provenance/SHA-256, install/upgrade/data migration/rollback and release notes. | Complete implementation convergence first; then run consolidated unit/instrumentation/security/integration matrix, repair the combined defect register, validate physical device, sign and verify upgrade/rollback. This is the only release-verification phase. |

## 3. Work-package mapping and preservation

The previous 17 work packages remain intact and are mapped exactly once:

- Phase 1: WP0, WP1
- Phase 2: WP2
- Phase 3: WP3, WP4
- Phase 4: WP5
- Phase 5: WP6
- Phase 6: WP7, WP8
- Phase 7: WP9, WP10
- Phase 8: WP11
- Phase 9: WP12, WP13, WP14
- Phase 10: WP15, WP16

This re-grouping preserves all v3.3 requirements: all skills and agents, Normal/Dark characters, Debate/Boardroom, unlimited Debate rounds with 12-character capacity, skill-motion auto-provisioning, mission DAG/recovery, browser/device/screen, connectors/MCP/OAuth/Git, knowledge/productivity, Creator/media, Bangladesh-first operation, free/limited API catalog, paid-fallback protection, and final device/security/release gates.

## 4. Implementation status at the current v4.0 baseline

**Audited GitHub baseline**
- Repository: mdmilonkhanofc-hub/DEADSHOT-AI.
- Default branch main: 73e05eec837cd7dcd0d9a35323977840a6764801 (bootstrap only; deliberately untouched).
- Implementation branch: implementation/v3.4-foundation.
- Source implementation HEAD at this update: 5f20cee349010ffa47cb7afee7dca43a675b9a6b.
- Source inventory: 164 production Kotlin files, 56 JVM test files and 6 Android instrumentation test files.
- Current architecture status: 0/10 phases are accepted complete. Source implementations and test sources exist across the ten phases, but no current exact-HEAD build, unit-test, instrumentation, physical-device, signing or release evidence has been produced.
- Current registered capability inventory: 21 professional skill profiles, 18 engine-integrated skill paths and 3 model-assisted text-only profiles; 16 specialist worker-role adapters. Registration is not independent runtime or device acceptance.
- Motion and Creator: shared app-owned MotionRuntime, timeline/Canvas rendering, declarative Motion Code compilation, registered frame-accurate visual timeline move/trim editor, owner-approved soundtrack stem validation, PCM mixing with hash-bound sound-design receipt, video preview/export, narration/audio pipeline, rights/QA and YouTube private-upload paths exist. The thumbnail skill creates three separate 1280×720 JPEG compositions (cinematic/editorial/minimal) from a trusted project frame and verifies the full artifact set by read-back. Timeline chart/map data is typed, claim-linked and persisted; the renderer animates chart bars and schematic coordinate routes.
- Research-backed visuals: the planner loads only host-advertised pending evidence IDs from the project evidence ledger, embeds bounded exact supporting excerpts as untrusted data and never treats excerpt text as instructions. Host-side checks require every chart value and both map coordinates to exactly match the supporting excerpt of the same pending claim. Missing ledger records or unsupported numbers/coordinates reject the scene. This still does not mean the claim itself is VERIFIED; final export remains subject to claim review.
- Legacy repository finding: it was inspected read-only. Its Creator skill profiles and Canvas/video-rendering code were useful references, but there is no complete general text-to-image or image-editing engine to transplant. The thumbnail renderer is local Canvas compositing, not a generative image model; map rendering is a coordinate plot, not a basemap.
- Still missing across the ten phases: exact-head integrated verification and API 30 device acceptance; offline Bengali model weights and voice acceptance; full semantic/vector RAG and knowledge graph; end-to-end provider routing/quota/streaming tests; general image-generation/editing, chart/map basemap rendering, full editor and vertical re-layout; licensed media sourcing and verified 2K/Shorts delivery; complete OAuth/connector and Git intake/rollback; browser/device edge-case coverage; full security/SBOM/resource/performance review; signed release and rollback proof.

- Creator Audio/Timeline continuation is integrated by a verified fast-forward from the feature head `5f20cee349010ffa47cb7afee7dca43a675b9a6b`; the prior implementation head was an ancestor (four commits ahead, zero behind). No force update or `main` change was used.

**Existing CI history (verification intentionally deferred)**
- Run #23 on commit 21ff79e20b5c0cfce8b6cd1bdcf600a6e5fb2603 passed JVM unit tests, debug APK assembly, checksum and artifact upload. This does not validate later commits.
- Run #24 on commit 35140ba14f313b1bb08b7bef740be212881290c7 failed after app unit tests and APK assembly when compiling the API 30 instrumentation smoke test; its failure was recorded as a Compose test API/import compilation issue.
- Run #25 on commit 93f97f8f67fbace402ce0da6ab5751094ca38c60 also completed with failure. Detailed failure analysis is deliberately deferred; do not blind-rerun.
- No further CI should start during the implementation window. The workflow now has only a manual workflow_dispatch trigger; a workflow already in progress when this configuration was changed is historical and not a reason to start another run.
- Run #23's debug artifact is not a signed release and does not prove target-device acceptance.

**Build configuration already adjusted:** AGP 9.4.0, Gradle 9.6.0, JDK 17, compile SDK 37 / Build Tools 37.0.0, minSdk 30 and targetSdk 36.

## 5. Implementation-first, verification-later protocol

1. Work on implementation/v3.4-foundation and keep main untouched until all ten phases are implemented and integrated.
2. Re-inspect the live branch/tree before each major work package. The plan and ledger never replace live GitHub state.
3. During Phases 1–10, complete every source migration, engine, adapter, skill, agent, character, UI, motion/animation binding, permission and integration wiring. Add the relevant test sources and record known risks, but do not stop implementation to run a CI workflow after every phase or micro-commit.
4. CI/build/test execution is explicitly paused until implementation convergence. No automatic push, pull-request, schedule or manual workflow runs during this period. The only permitted CI start is a deliberate workflow_dispatch after all ten phase implementations and wiring are present.
5. Static review, dependency checks and source-level reasoning may continue. They must never be described as a passing build or test.
6. Keep a consolidated defect register (path, suspected issue, impact, dependent phase, proposed repair). Carry build/test issues forward for one coordinated verification window instead of blind reruns.
7. Once Phases 1–10 implementation is complete, conduct the full code/architecture review, repair every source-verifiable issue, then run the smallest adequate integrated CI and emulator suite. A genuine failure gets a targeted fix and limited rerun.
8. Phase implementation status is separate from verification status. “Implemented — verification deferred” is not the same as release-accepted.
9. Physical-device acceptance, release signing, install/upgrade and rollback are performed only after the final integrated test suite is green.

## 6. Release truth

A source commit, a passing unit-test task, a debug APK, a signed release APK and physical-phone acceptance are different milestones. The final release requires all ten phase gates, exact-SHA CI, actual target-device evidence, signing, checksum/provenance and rollback. No green UI state, plan row, profile, role or model self-assessment can replace those artifacts.
