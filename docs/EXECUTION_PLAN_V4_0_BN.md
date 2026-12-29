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

| Phase | Name | Included work packages | Scope | Mandatory exit gate |
|---|---|---|---|---|
| 1 | Repository Truth, Android Foundation & Product Shell | WP0–WP1 | Current repository/source inventory; access and branch truth; license/dependency/asset/model inventory; Android project, DI, persistence, lifecycle; Bengali design tokens; Chat/History/Settings navigation; build/CI reproducibility; architecture ADRs. | Clean reproducible build; unit and navigation/accessibility smoke tests; exact-head CI; no unresolved critical source/provenance issue. |
| 2 | Motion, Interaction & Frontend Presentation Platform | WP2 | Shared event bus/reducer; assistant Orb; message/task/approval/verification/error states; voice, browser, Git, MCP and creator motion templates; Skill Motion Manifest schema and compiler; atomic skill+motion registration; reduced-motion, low-resource and screen-reader behavior; visual regression harness. | A new test skill auto-generates, binds and tests its versioned profile without manual UI wiring; stale events and fake-success/progress tests pass; target-device jank/resource gate. |
| 3 | Bengali Voice, Audio Runtime & Realtime Multimodal Perception | WP3–WP4 | bn-BD/Banglish normalization; microphone consent; wake-word, VAD, offline ASR packs, language identification, offline Bangla TTS, speaker identity, Normal/Dark voice, streaming playback, barge-in; image/file/audio/video input; one-shot screen capture and changed-frame perception; attachment/Share intake. | Fresh-install basic offline Bengali command without a cloud LLM; measurable ASR/TTS corpus acceptance; mic/screen consent, revoke, interrupt and lifecycle tests; no silent cloud transfer. |
| 4 | Master Brain, Fast Decision Engine & Provider Gateway | WP5 | Deterministic fast path; intent/confidence and task classification; local/cloud model contracts; model/provider router; free-tier catalog and live quota handshake; privacy-aware routing; stream/cancel/timeout/failover; cost/token/latency controls; paid fallback kill switch; online search/API policy. | Model-swap and routing contract tests; no paid-spend path in zero-cost mode; provider health/region/quota evidence; confidential-data egress tests; online/offline truth tests. |
| 5 | Encrypted Memory, RAG, Knowledge Graph & Context Intelligence | WP6 | Permissioned episodic/semantic memory; encrypted store; personal knowledge inbox; RAG and source provenance; entity/relationship graph; context compiler; preference/decision ledger; inspect/correct/export/delete; retention and isolation boundaries. | Source-grounded retrieval; inspect/edit/delete and restore tests; encryption/key-loss behavior; cross-project and confidential-data isolation; no unsupported memory claim. |
| 6 | Unified Skills, Specialist Agents, Mission Execution & Characters | WP7–WP8 | Capability schema/registry; all planned professional skill profiles and real engine adapters; 15 specialist agent roles; bounded worker orchestration and result aggregator; Sentinel/Secret Broker/per-task workspace; plan/DAG/parallel locks; durable mission checkpoints/replan/recovery; idempotency; receipts/verifier; Normal/Dark personas; up to 12 registered Debate characters with no fixed round cap and independent evidence convergence; registry-driven Boardroom with real members/voices. | Every release-scope skill has an executable adapter, health test, real result/artifact and independent evidence; mission interruption/restart/recovery tests; no unauthorized side effect; Debate has no arbitrary round cap and does not call consensus proof. |
| 7 | MCP, OAuth, Connectors, Git & Power Library | WP9–WP10 | Curated connector center in Settings/contextual Chat; current MCP protocol and transports; OAuth/PKCE, scopes, refresh/revoke; GitHub, YouTube, Google and supported productivity connectors; real Git clone/tree/history/diff/branch/commit/PR/workflows; repository and skill intake; provenance, SBOM, license/security scan, quarantine, versioning and rollback. | Live least-privilege account handshake; token lifecycle/revoke; malicious tool/repository prompt-injection and sandbox tests; Git history and rollback proof; owner approval for write/publish actions. |
| 8 | Browser Automation, Native Android Operator & Screen Intelligence | WP11 | Isolated browser profiles; DOM/accessibility/vision grounding; safe navigation/forms/downloads; app intents/share/content providers; native offline phone commands; protected-setting system handoff; notification integration; owner-granted accessibility; one-shot screen capture, change detection and postcondition verification. | Offline command matrix passes with all providers disabled; Android permission/OS-version gates pass; browser action postconditions pass; capture/consent/revoke and prompt-injection tests; no root or silent privilege escalation. |
| 9 | Research, Documents, Productivity, Creator & Media Delivery | WP12–WP14 | General research and claim/evidence ledger; PDF/document/spreadsheet ingestion and citations; routines/reminders/notification triage/share inbox; creator planning; photo, graphics, audio, voiceover, sound design, motion graphics, video timeline/edit/render, Shorts, thumbnails, metadata, rights and QA; artifact library/versioning; YouTube packaging/upload/resumable recovery. | Real output files—not text-only promises; claim/source and rights traceability; independent media/audio/video QA; version/hash/restore; exact deliverable package and upload postcondition proof. |
| 10 | Security, Reliability, Performance, Device Acceptance & Release | WP15–WP16 | Threat model; Sentinel adversarial tests; privacy/egress audit; dependency/licence/SBOM and secret scan; cost controls; resource governor; RAM/thermal/battery/network/performance; accessibility and visual regression; 200-task benchmark; Android 11 physical acceptance; signing, provenance/SHA-256, install/upgrade/data migration/rollback and release notes. | Zero critical/high untriaged vulnerability; all mandatory skill/feature gates pass; exact release SHA CI; signed APK and checksum; physical-device acceptance; tested upgrade/rollback; documented known limits. |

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

## 4. Implementation status recorded at the start of this revision

**Verified GitHub baseline before the v4.0 plan commit**
- Repository: \`mdmilonkhanofc-hub/DEADSHOT-AI\`
- Default branch \`main\`: \`73e05eec837cd7dcd0d9a35323977840a6764801\` (bootstrap only; remains untouched).
- Active implementation branch: \`implementation/v3.4-foundation\`
- Observed branch head: \`af3aa9ddf2fd5fb8af5cc16712b699160c53074d\`
- Observed source tree at v4.0 plan audit: 18 production Kotlin files and 9 JVM unit-test files; Android instrumentation smoke test added afterward.
- Implemented in source: Compose Chat/History/Settings shell, Room chat/notes, deterministic Bengali/English local-note command, Android Keystore API-key vault, connectivity state, capability/Sentinel base, one registered local-note skill, motion reducer/runtime and one skill motion compiler/profile, encrypted mission journal with note-mission path, 15 specialist role definitions and 16 professional skill profiles, character registry (Normal/Dark), and evidence-gated Debate domain model.
- Not proof of completion: only \`notes.create\` is registered as an executable local skill; all 16 professional specialist profiles remain \`SPECIFIED_ONLY\`; specialist worker registry has no production adapter; character/debate domain is not a rendered voice/avatar session; mission runtime is not yet a full WorkManager-backed multi-mission service; the Orb is only an early native approximation, not the final approved visual; feature-wide motion templates are not wired; no cloud inference, live connector, voice engine, browser, native phone-control matrix, screen intelligence, full Git or Creator production pipeline is integrated.
- CI history at the observed head: run #22 failed at \`:app:checkDebugAarMetadata\`; 13 AndroidX Compose/Lifecycle dependencies require compile SDK 37 while app/CI were configured for 36. Earlier runs #1–#6 failed; runs #7–#21 were cancelled as newer commits superseded them under the branch concurrency rule. No successful APK artifact was observed.
- No physical-device test, provider live handshake, OAuth account test, release signing or production APK is claimed.

**Immediate Phase 1 build correction:** use AGP 9.4.0 + Gradle 9.6.0 + JDK 17 with compile SDK 37.0 and Build Tools 37.0.0. Keep \`minSdk=30\` and current \`targetSdk=36\` until target-behavior migration has its own tests. The API level required to compile dependencies must not silently raise runtime target behavior.

## 5. Phase execution protocol

1. Work on the implementation branch; keep \`main\` untouched until the final reviewed release integration.
2. Before each phase, inspect current branch head, files, tests, open CI runs and the previous phase's evidence. Never rely on this document as a substitute for GitHub state.
3. Implement the full phase scope plus wiring, documentation and regression tests before its integration CI run.
4. While developing, run local/targeted tests where the environment allows. This environment previously had no local Android SDK/Gradle installation, so do not claim local Android builds unless that environment changes.
5. Avoid one CI run per micro-commit. Keep only one intentional integrated run per phase; concurrency may cancel a superseded run. Inspect failure logs and fix root cause before another run; never blind-rerun.
6. A phase closes only when its mandatory exit gate has evidence linked to the exact commit SHA. A failed/blocked phase is repaired before dependent phase work is promoted.
7. Independent research/design can proceed in parallel only when it does not weaken a blocking dependency or trigger redundant builds.

## 6. Release truth

A source commit, a passing unit-test task, a debug APK, a signed release APK and physical-phone acceptance are different milestones. The final release requires all ten phase gates, exact-SHA CI, actual target-device evidence, signing, checksum/provenance and rollback. No green UI state, plan row, profile, role or model self-assessment can replace those artifacts.
