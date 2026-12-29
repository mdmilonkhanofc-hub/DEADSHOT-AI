# DEADSHOT AI

Single-owner, Bengali-first Android personal assistant. Canonical implementation baseline: Unified Master Architecture v4.0.

**Connectivity policy: online-capable by default, with capability-based local execution when disconnected.** DEADSHOT is not offline-first. When internet is available, eligible cloud models, live search, OAuth connectors, MCP, and external APIs may be used under privacy and spending policy. Without internet, only capabilities marked and tested as local-capable may execute. Network-dependent tasks must wait or fail honestly; cached data must never be presented as live.

Invariants:
- Permanent navigation: Chat, History, Settings.
- AI model-provider credentials and OAuth app connectors are separate systems.
- Kotlin is the primary Android language; Jetpack Compose is the UI framework.
- Android 11 / API 30 minimum; ARM64-first.
- One Master Brain, capability registry, mission runtime, Sentinel policy gateway, evidence system, and shared motion runtime.
- A screen, prompt, manifest, or interface is not proof of a complete feature.
- Paid provider routing is disabled by default; no silent paid fallback.
- Credentials must not appear in source, logs, prompts, build artifacts, or Git history.
- Legacy source repositories are read-only migration inputs and require provenance, licensing, dependency, security, and test review.

## Foundation implementation

This branch establishes the Android project/build, three-screen shell, Room-backed chat and note persistence, deterministic Bengali/English note command, low-risk policy check, database read-back verification and receipt, connectivity state, shared motion reducer, and Android Keystore-backed provider-key vault.

Cloud model adapters, voice engines, connectors, browser automation, full Git operations, screen intelligence, creator pipelines, physical-device acceptance, and release signing are not claimed complete.

## Build

Requirements: JDK 17, Android SDK platform 36, Build Tools 36.0.0.

    ./gradlew :app:testDebugUnitTest
    ./gradlew :app:assembleDebug
