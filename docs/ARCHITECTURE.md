> **Canonical current status — 31 December 2026:** Use docs/FRONTEND_BACKEND_PHASE_PLAN_BN.md for the zero-based Phase 0–9 execution contract and docs/PHASE_0_9_STATUS.md for current evidence/blockers. The live architecture target is a single assistant surface, one Master Brain, one capability registry, one Sentinel policy gateway, one Mission Runtime, one Secret Broker, one evidence system and one MotionRuntime. Permanent navigation is Chat, History and Settings only; Browser/Boardroom/Document/Creator/Agent workspaces open as task-contextual temporary surfaces. The earlier PR #12 topology and 0/3 phase acceptance statements below are historical snapshots. Current phase acceptance is 0/10 until exact-head, independent-review and target-device evidence is recorded.

# DEADSHOT AI Architecture

**Canonical repository:** `mdmilonkhanofc-hub/DEADSHOT-AI`  
**Current implementation branch:** `integration/all-features-2026-12-30` (PR #12; candidate for `main` after exact-head CI and review)  
**Architecture status:** Source implementation present; phases accepted 0/3.

## Operating model

DEADSHOT AI is **online-first and offline-capable**. With validated connectivity, enabled and eligible cloud providers are preferred. The owner has authorized ordinary conversation, PERSONAL/CONFIDENTIAL task context, selected project memory and supported creative inputs to be shared with enabled online providers without separate app-side privacy toggles. When the network is unavailable/degraded, cloud requests are skipped and only genuinely local-capable Skills/Local Brain may run.

## Provider topology

The active online provider contract is exactly five Gemini credential slots and one Groq credential slot, plus one on-device Local Brain. The five Gemini slots are independently configured and independently discover models using their own API key. They may select the same model ID. Groq is a single shared slot. There is no active OpenRouter, DeepSeek or Cloudflare route in the user-facing provider pool; legacy OpenRouter configuration may remain for reversible migration but must be disabled and excluded from routing.

Gemini's reviewed Free Model Registry currently prefers gemini-3.5-flash-lite and retains gemini-3.1-flash-lite as a secondary/transition model. Groq's reviewed Free Plan registry currently contains openai/gpt-oss-120b, openai/gpt-oss-20b and qwen/qwen3.8-27b. These registries are versioned and must be rechecked against provider documentation and model lifecycle before release.

A provider slot is ready only when its current key is saved, that key independently discovered an allowlisted model, the model remains eligible, the owner enabled the slot, and runtime health permits the request. Catalogue discovery is not inference verification. Public catalogue endpoints do not prove account billing tier; Free Plan eligibility is an external account fact and cannot be claimed verified from the API key alone. Quota failures must not be bypassed by rotating sibling keys in the same Google project or Groq organization. No paid fallback is permitted.

Gemini slots retain functional routing Groups:
1. Group 1 — General Intelligence: Gemini Key 1.
2. Group 2 — Deep Reasoning & Research: Gemini Key 2; Gemini Key 3 is reserved for independent review.
3. Group 3 — Coding & Engineering: Gemini Key 4.
4. Group 4 — Multimodal & Creative: Gemini Key 5.

Groq is shared across Groups only for supported task capabilities. Local Brain remains text-only unless an independently validated local multimodal adapter is added. Provider selection is based on model capability, reviewed Free eligibility, configured health, modality, user routing mode and available resource budget.

## Logical layers

1. **Experience:** Chat, History, Settings, Voice, Screen, Files, Dual Character and Board Room surfaces.
2. **Perception:** text, voice, audio, image/document input and screen observation.
3. **Context and memory:** conversation context, encrypted personal memory, project knowledge and local RAG.
4. **Master Brain:** deterministic fast path, intent classification, Group assignment, online-first routing and response.
5. **Provider pool:** five Gemini adapters, shared Groq adapter, optional OpenRouter adapter, Local Brain adapter, health telemetry, latency-aware routing and same-request sibling-key quota protection.
6. **Planning and workers:** workflow planner, dependency graph, parallel provider coordinator, bounded specialist workers and result aggregation.
7. **Capability and Skill Registry:** existing native Skills, dynamic Skill manifests, Agent roles, connectors, MCP, browser, Git, device and media engines.
8. **Sentinel and secret broker:** permissions, risk, action-specific owner approval, data sensitivity metadata and API credential access.
9. **Mission runtime:** durable missions, checkpoints, idempotency, pause, cancellation, recovery and replanning.
10. **Adapters:** Android, network, provider, browser, Git, MCP, documents and media.
11. **Evidence and verification:** source/artifact provenance, independent postconditions, approval records and execution receipts.
12. **Data:** Room, encrypted memory/mission/Board stores, Keystore-backed provider vault and atomic app-owned artifact writer.
13. **Resource governance:** RAM, CPU, thermal, battery, storage, network, background-work and diagnostics.
14. **Motion and presentation runtime:** shared typed event stream, character themes, Board member state and accessible motion.

These are logical boundaries, not a requirement to create one Gradle module per layer. Keep the modular monolith unless a measured boundary justifies module extraction.

## Dependency direction

Compose UI → ViewModel → Use Case / Domain → Repository or capability interface → adapter.

UI must not call provider HTTP clients, Room DAOs, Android system services or external tools directly.

## Data integrity boundary

AI providers return proposals/results; they never directly mutate authoritative app data. The host Skill handler checks permission and risk, performs the operation, commits through the owning data boundary and verifies the postcondition. Room, Keystore-backed stores, Creator timeline, Board/Debate and mission persistence retain their dedicated transactional/encrypted implementations. `AtomicArtifactWriter` is reserved for ordinary app-owned generated artifacts; it does not replace those stores.

## Existing subsystems to preserve

The current implementation branch contains source for the 46-skill profile catalog (23 engine-integrated, 23 text/planning-only), 22 specialist roles, Normal/Dark character system, six Board members (N1–N3 and D1–D3), Board Meeting controller, encrypted meeting state, evidence resolution, local-only verifier and contextual Board UI. These systems are reused by the new Brain; they are not replaced with duplicate registries or controllers.

Source presence is not device acceptance. Readiness labels such as integrated-not-device-verified and model-assisted-text-only must remain distinct from verified-on-target-device.

## Implementation detail and outstanding gates

See [Unified High-Performance Brain implementation v2.0](UNIFIED_HIGH_PERFORMANCE_BRAIN_IMPLEMENTATION_BN_v2.md) for provider mapping, routing policy, streaming, parallelism, local model budget, Dynamic Skill lifecycle and known gaps.

CI run #202 on the prior PR head completed Android SDK/NDK/CMake setup, pinned llama.cpp fetch, both Python/model helper suites, JVM unit tests and debug APK assembly. It was then cancelled while `:app:connectedDebugAndroidTest` was running: the emulator initially reported ADB `device offline`, later booted, and Gradle started the connected instrumentation task, but no instrumentation XML report or completed test case was produced. SBOM generation, checksums and APK artifact upload were skipped. Run #203 was started on the next PR commit (`f2a1371335c0f7075937bd20a384022a96e65269`); its outcome must be read from Actions and must not be inferred from #202. The 203-run history and category breakdown are in the current repository completeness audit. Phase 1–3 remain NOT ACCEPTED until exact-head CI, independent review and target-device evidence are recorded.


## Owner-authorized data flow and file sizing

Conversation, PERSONAL/CONFIDENTIAL task data, selected project context and supported creative assets may flow to enabled online providers when their API/model capability supports the requested modality. Provider policy, terms, permissions, context windows, quotas, rate limits and billing remain authoritative. API keys, Keystore encryption keys and authentication secrets remain local and are never prompt content. App-level external-write/irreversible-action approval remains a distinct authority boundary.

Creator trusted-asset import and delivery packaging use streaming file I/O, free-storage checks, checksums and atomic finalization with no fixed default media-byte cap. Device storage, filesystem, supported media formats, encoder capability and Android runtime resources still apply. Office XML parser and structured timeline metadata limits are separate control-plane constraints.
