# DEADSHOT AI — Frontend + Backend Phase 0–9 Execution Plan

**Canonical source:** DEADSHOT_AI_ADVANCED_MASTER_PLAN_BN_v3_3.md and IMPLEMENTATION_ROADMAP_BN_v3_3.md  
**Target repository:** mdmilonkhanofc-hub/DEADSHOT-AI  
**Numbering:** ten phases, zero-based (Phase 0 through Phase 9).  
**Planning rule:** the eight v3.3 macro phases and WP0–WP16 are preserved. This document only gives them an explicit 0–9 execution sequence: v3.3 Phase 1 is split into Phase 0 (truth/inventory/architecture) and Phase 1 (Android foundation); v3.3 Phase 8 is split into Phase 8 (hardening) and Phase 9 (release/acceptance). No agreed product capability is removed.

## 1. Architecture invariants

### Frontend
- Main navigation has exactly three permanent destinations: **Chat, History, Settings**. There is no bottom navigation.
- Browser, Debate, document viewer, Creator timeline, Git/repository and other specialist workspaces are contextual/temporary surfaces opened when a task requires them; they are not permanent primary navigation destinations. Board Room and Personal Agent/Agent Set are backend-only capabilities: voice/text commands invoke them, and their summaries/approval/progress return in ordinary Chat messages. They have no primary or contextual visual destination.
- Chat is the single assistant surface: text, Bengali/Banglish voice, attachment/share input, progress, approval, interruption, evidence and artifact presentation.
- Bangladesh-first UX: bn-BD, natural Bangla by default, English/Banglish input, Asia/Dhaka time, BDT-aware formatting, robust mixed-script typography, TalkBack, large-font and reduced-motion support.
- One shared theme and MotionRuntime. UI state is rendered from real domain/runtime events; no fabricated progress, fake connectivity or placeholder success.
- UI calls ViewModels/use cases; it does not directly call HTTP providers, DAOs, Android system services or MCP tools.

### Backend
- One Master Brain, one Capability/Skill Registry, one Sentinel Policy Gateway, one Unified Execution/Mission Runtime, one Secret Broker, one Evidence/Receipt model and one shared MotionRuntime.
- Modular monolith first. Keep dependency direction: UI → ViewModel → use case/domain → repository/interface → adapter.
- Deterministic local fast path is independent of cloud LLM. Offline phone commands must work with Airplane Mode, no API keys and no local LLM where Android/OEM permissions allow.
- Model/provider adapters are replaceable. Free tier, temporary trial, paid plan and no-API local operation are distinct. Zero-paid-spend mode fails closed on unknown/exhausted quota; no silent paid fallback.
- All external side effects pass permission/risk/approval checks and independent postcondition verification. Durable missions use idempotency, checkpoints, cancellation, recovery and auditable receipts.
- Credentials/tokens remain in secure storage or approved broker; they are never prompt content or embedded in an APK.

## 2. Ten-phase execution sequence

| Phase | Name | Frontend delivery | Backend delivery | Mandatory exit evidence |
|---:|---|---|---|---|
| 0 | Truth, Inventory & Architecture Lock | user journeys, three-destination navigation map, screen/context-surface inventory, design tokens/locale/accessibility contract | exact repo/source/branch inventory, provenance/licence/dependency/assets, device/provider facts, ADRs, threat/risk and Release Scope Register | verified source baseline and write access; complete requirement→component→test map; target-device facts; provider/free-quota evidence; approved architecture and no duplicate subsystem |
| 1 | Android Foundation & Product Shell | Compose app shell, Chat/History/Settings navigation, responsive Bengali layout, composer, lifecycle-safe loading/error/empty states | Gradle/build foundation, DI, domain/data boundaries, Room and Keystore-backed stores, repositories, crash-safe lifecycle, migration baseline | clean reproducible build; navigation and accessibility tests; persistence/migration tests; architecture dependency checks |
| 2 | Motion & Presentation Platform | approved identity/orb, task/progress/approval/evidence surfaces, state transitions, themes, reduced-motion and low-resource presentation | typed MotionEvent model, MotionRuntime, reducer, declarative Motion Profile schema/compiler, auto-binding and Skill Motion Auto-Provisioner | a new sample Skill manifest generates/binds motion without per-Skill UI code; event→state tests; visual regression; accessibility and target-device frame-pacing evidence |
| 3 | Voice & Realtime Perception | Bengali voice mode, transcript/caption, speaking/listening/thinking states, barge-in/interrupt, attachment and screen-context UX | mic/wake/VAD/offline ASR/TTS, deterministic Bangla/Banglish command parser, Normal/Dark and board-member voice identities, audio/screen/file/video ingestion, permission lifecycle | fresh-install Bangla voice without cloud/LLM; Airplane Mode local command suite; playback/interrupt and permission lifecycle tests; screen-consent tests |
| 4 | Master Brain & Memory | model/route truth surfaced clearly, streaming/cancel states, grounded memory/context UX, provider onboarding | model-agnostic Brain Gateway, deterministic fast path, provider free-tier registry/quota/cost guard, router/health/failover, local inference budget, encrypted memory, RAG/context compiler/knowledge graph/decision ledger | provider-swap and failure tests; no-paid-spend proof; Bengali quality benchmark; grounded retrieval tests; RAM/thermal/offline behavior on target hardware |
| 5 | Unified Execution, Skills & Proof | contextual task views, mission progress, owner approvals, evidence/receipt and recovery display; Board Room/Agent Set execute invisibly in the backend and return results to Chat | canonical capability registry, Skill lifecycle/compatibility, goal compiler/planner, mission DAG/scheduler, worker isolation, Sentinel, Secret Broker, approval/idempotency/checkpoints/recovery, verifier and receipts | all mandatory Release Scope items pass end-to-end DoD; Debate max 12 participants with unlimited rounds; Board roster is registry-derived; interruption/recovery/evidence tests |
| 6 | Connectors, Git, Browser & Android Operator | contextual Browser/Git/connector/phone-action surfaces, connection/scopes/consent and postcondition display | MCP protocol, OAuth/PKCE/token lifecycle, tool validation, real Git object/tree/history, quarantined Power Library intake, semantic browser, Android intent/accessibility adapters and offline command engine | live scope-limited account tests; Git history/provenance; sandbox/security checks; offline Android action matrix; verified real postconditions |
| 7 | Knowledge, Productivity & Creator | research/citation viewer, document preview/editor, routine/notification/share UX, Creator timeline and export review | source-grounded research/contradiction graph, document/PDF import/export, artifact writer, scheduler/reminders/notification triage/Share inbox, media/photo/audio/video production/QA/YouTube delivery | citations and contradiction handling; artifact integrity; large-media streaming/resume; media QA; upload/visibility recovery and schedule tests |
| 8 | Security, Performance & Reliability Hardening | inspect/revoke/delete controls, risk explanations, permission history, accessibility and low-resource behavior | threat model, Sentinel review, scoped secrets/task sandbox, data minimization/retention, fault injection, concurrency/recovery, dependency/SAST/SBOM review, RAM/thermal/battery/network optimization | zero unresolved critical/high release blockers; privacy/accessibility review; stress/fault-injection; target X6812 performance and resource acceptance |
| 9 | Release Engineering & Final Acceptance | release notes, known limitations, upgrade/recovery UX, version/build identity | frozen exact commit, reproducible signed APK, CI/report pipeline, SHA-256/provenance, SBOM/licence review, data migration, rollback and recovery plan | exact-head CI all green; tests/lint/instrumentation; signed installable APK; verified hash/SBOM; clean install/upgrade/rollback; final Android 11 X6812 acceptance and explicit owner sign-off |

## 3. Work-package crosswalk

- Phase 0: WP0.
- Phase 1: WP1.
- Phase 2: WP2.
- Phase 3: WP3–WP4.
- Phase 4: WP5–WP6.
- Phase 5: WP7–WP8.
- Phase 6: WP9–WP11.
- Phase 7: WP12–WP14.
- Phase 8: WP15.
- Phase 9: WP16.

This is a numbering crosswalk, not a second implementation architecture. Existing controller, scheduler, registry, memory and permission services must be reused; duplicate execution/policy/motion systems are prohibited.

## 4. Phase gate rules

1. A phase is not accepted merely because a screen, class, API adapter or manifest exists.
2. Each capability must be implemented, wired to the real backend, exercised through the real user journey, animated from actual state, automatically tested, reviewed and accepted on the target device where device behavior is relevant.
3. Exact commit SHA, test report, evidence URI, reviewer and acceptance date are required for every accepted check.
4. A failed blocking gate stops dependent phases. Independent research/test-harness work may proceed only when it does not mask a blocker.
5. IN_PROGRESS, FAILED_TEST, WAITING_FOR_OWNER_CONSENT, EXTERNAL_DEPENDENCY and NOT_STARTED are internal engineering states. The product UI must not advertise unimplemented features as available.
6. An external service is complete only after OAuth/permission scope, live handshake, action execution, error handling, revoke/disconnect and account-level tests. A source adapter is not a connected account.
7. Release is prohibited until 100% of owner-approved mandatory Release Scope passes acceptance. Optional/P3 items stay explicitly out of scope rather than being marked complete.

## 5. Initial Phase 0 audit baseline — 31 December 2026

- main baseline: a2169ad045abed2c5130b9c620723e9fe9109f90.
- Exact recursive Git tree at that SHA: 407 tracked blobs — 223 production Kotlin files, 114 JVM test Kotlin files, 13 Android instrumentation Kotlin files, 23 Markdown docs, 4 Python helper files and 2 native C/C++/header files.
- Build baseline: one Android app module, Gradle wrapper, JDK 17, compile SDK 37, target SDK 36, min SDK 30; canonical Android CI workflow is .github/workflows/android-ci.yml.
- Root project licence file is absent. Do not assume the project is open-source or redistribute it under an invented licence.
- Target device is owner-reported Infinix HOT 11S/X6812, Android 11, 6 GB RAM-class. Exact RAM variant, free memory, storage, OS build, thermal/battery and OEM policies still require live device measurement; use no hard-coded memory/accelerator assumptions.
- Current PR inventory contains overlapping drafts. PR #24 consolidates part of the UI/provider work but remains draft and is not accepted.
- Exact-head run #345 failed at Kotlin compile on PR #24 before APK creation: missing Compose rememberScrollState/verticalScroll imports and CheckCircle icon import. Those imports were added; subsequent contextual-navigation and phase-ledger changes are now on the branch and need a new exact-head CI run.
- The original PR #24 draft exposed six specialist workspaces as permanent drawer entries, which conflicted with the three-destination UX contract. The current integration branch removes those permanent entries and adds explicit Bangla/English Chat commands to open supported specialist surfaces contextually.
- The existing app phase ledger numbered 1–10 while the owner requires 0–9. The integration branch now defines phase-specific checks and binds each check to an evidence URI, exact commit SHA, reviewer and timestamp. CI/device evidence still has to be imported/recorded; the Dashboard remains 0/10 until real proof exists.
- Current provider source and PR state are not proof of live account access, free quota, successful inference or zero spend. Provider/model/plan data must be rechecked and account-specific free quota remains an external dependency.
- Current branch changes are implementation candidates only. No successful exact-head APK, instrumentation report, production signature, SHA-256 or target-device acceptance is established by this audit.

## 6. Phase 0 status

**IN_PROGRESS — not accepted.**

Completed in this audit increment: canonical plan crosswalk, exact main source inventory, open-PR inventory, root licence finding, latest PR #24 compile failure read-back, and mismatch finding for navigation and phase ledger.

Still required before Phase 0 acceptance: pinned legacy source/license comparison, dependency/component/asset inventory, complete 100% Release Scope Register, exact phone diagnostics, provider-specific official free-quota/region review, frontend/backend ADRs and independent review, and proof that every requirement maps to a real implementation/test owner.

No later phase is accepted by this document.
