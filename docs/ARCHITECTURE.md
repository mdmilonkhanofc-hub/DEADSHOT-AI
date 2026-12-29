# DEADSHOT AI Architecture

## Operating model

DEADSHOT is online-capable by default, with capability-based local execution when internet is unavailable. It is not offline-first. Every capability declares FULL_LOCAL, DEGRADED_LOCAL, QUEUE_ONLY, or NETWORK_REQUIRED. Local capability claims require no-network acceptance with cloud model adapters disabled. Network-dependent tasks must never be simulated or completed from stale cache.

## Logical layers

1. Experience and presentation: Chat, History, Settings, contextual task surfaces.
2. Perception: text, voice, files, images, screen, and Share Sheet input.
3. Context and memory: conversation, project memory, local notes, RAG, decisions, and artifacts.
4. Master Brain: intent, fast decision, model routing, context compilation, and response.
5. Planning: goal compiler, dependency graph, specialist workers, and result aggregation.
6. Capability registry: native skills, model adapters, connectors, MCP, browser, Git, and media tools.
7. Sentinel: independent policy, permission, scope, cost, and secret access decisions.
8. Mission runtime: durable tasks, checkpoints, retry, pause, cancellation, and recovery.
9. Adapters: native Android, network, provider, browser, Git, MCP, documents, and media.
10. Evidence: independent postcondition checks, receipts, and source provenance.
11. Data: Room database, encrypted files, provider vault, and artifact storage.
12. Motion: one event-driven runtime shared by Orb and task surfaces.
13. Resource governance: RAM, thermal, battery, storage, network, and diagnostics.

These are logical boundaries, not a requirement to create one Gradle module per layer. Start as a modular monolith and split only when a tested boundary requires it.

## Dependency direction

Compose UI -> ViewModel -> Use Case / Domain -> Repository or capability interface -> adapter

UI must not call provider SDKs, Room DAOs, Android system services, or external tools directly.

## Implemented foundation slice

Kotlin/Compose app; Chat, History, Settings; Room-backed chat and notes; deterministic Bengali/English note command; low-risk policy check; read-back verification and receipt; connectivity classification; Android Keystore provider-key vault; shared motion reducer.

Not yet implemented: cloud inference, voice engines, OAuth/MCP, browser automation, full Git operations, screen capture, and creator/media pipelines.
