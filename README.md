# DEADSHOT AI

Single-owner, Bengali-first Android personal assistant. Product and implementation source of truth: Unified Master Architecture v4.0 with its ten-phase execution plan.

**Connectivity:** online-capable by default, with capability-based local execution when disconnected. DEADSHOT is not offline-first. On validated internet it may use policy-approved providers, live retrieval, OAuth, MCP and external APIs. Without internet, only tested local-capable features run. Network-required requests queue or fail honestly; cached content is never reported as live.

## System invariants

- One Master Brain, capability registry, Sentinel, mission runtime, evidence layer and shared motion runtime.
- Permanent navigation stays Chat, History and Settings. Studio, browser, Git, Debate, Boardroom, skills and agents are contextual/backend capabilities, not permanent duplicate menus.
- Bengali default: \`bn-BD\`; timezone: \`Asia/Dhaka\`.
- AI provider secrets and OAuth connector authorization are separate systems.
- Paid routing is disabled by default; no silent paid fallback.
- A planned skill/profile is not executable until a real adapter health check passes.
- A generated artifact is not complete until independently validated.
- Every skill's declarative motion manifest must compile, bind and test automatically.
- Android 11 / API 30 minimum; ARM64-first; no root-only guarantees.
- Legacy repositories are read-only migration candidates until provenance, licence, dependency, security and regression review is complete.

## Current implementation slice

The implementation branch contains the Android/Kotlin/Compose shell, Room persistence, shared MotionRuntime and motion-profile registration, local Master Brain/provider-routing foundations, encrypted mission and approval recovery, 21 professional skill profiles (18 engine-integrated source paths and 3 model-assisted text-only profiles), 16 specialist worker-role adapters, and growing Creator media engines.

Creator capabilities currently include Bengali narration/audio tooling, owner-approved soundtrack WAV stems with hash-bound sound-design receipts, a registered frame-accurate visual timeline move/trim editor, declarative Motion Code compiled to bounded Canvas primitives, timeline materialization, animated Canvas treatments, MP4 preview/export, rights/QA paths, YouTube private-publish workflow, and a thumbnail skill that emits three distinct 1280×720 JPEG compositions from a validated project frame. Structured chart and WGS84 coordinate payloads now flow through the timeline codec and are rendered as progressive bars or a schematic route plot. The scene planner reads bounded exact supporting excerpts from the host evidence ledger, and host checks every chart value/map coordinate against the excerpt for its own pending claim. This route plot is not a street map. General text-to-image or image-editing inference is not implemented.

**Acceptance remains 0/10 phases complete.** Source implementation and test fixtures are not equivalent to an exact-head build, passing tests, physical Android 11 acceptance, signed release or rollback proof. Current source counts and remaining blockers are recorded in docs/IMPLEMENTATION_STATUS.md and docs/PHASE_EXECUTION_LEDGER.md.

## Build

Requirements: JDK 17, Gradle wrapper 9.6.0, Android Gradle Plugin 9.4.0, Android SDK platform 37.0, Build Tools 37.0.0.

    ./gradlew --no-daemon :app:testDebugUnitTest
    ./gradlew --no-daemon :app:assembleDebug
