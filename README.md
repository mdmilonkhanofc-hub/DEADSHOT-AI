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

The implementation branch contains the Kotlin/Compose app shell, Room chat and note persistence, deterministic Bengali/English note command, local note skill with database read-back evidence, connectivity classification, Android Keystore provider-key vault, a shared motion runtime and initial skill motion compiler, encrypted mission journal, specialist/character/debate domain foundations, and unit-test sources.

This is not the complete product. Provider inference, voice, real specialist engines, OAuth/MCP, browser, Git, phone-control matrix, screen intelligence, full RAG and Creator pipelines, device acceptance and release signing remain gated by the ten-phase plan.

## Ten-phase plan and current status

See [docs/EXECUTION_PLAN_V4_0_BN.md](docs/EXECUTION_PLAN_V4_0_BN.md), [docs/PHASE_EXECUTION_LEDGER.md](docs/PHASE_EXECUTION_LEDGER.md), and [docs/SOURCE_INVENTORY.md](docs/SOURCE_INVENTORY.md) for the audited provenance/dependency/licence inventory. Phase 1 is in progress. Current build correction: AndroidX dependency metadata requires compile SDK 37; CI previously used 36.

## Build

Requirements: JDK 17, Gradle wrapper 9.6.0, Android Gradle Plugin 9.4.0, Android SDK platform 37.0, Build Tools 37.0.0.

    ./gradlew --no-daemon :app:testDebugUnitTest
    ./gradlew --no-daemon :app:assembleDebug
