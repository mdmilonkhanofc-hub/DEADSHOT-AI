# DEADSHOT AI Architecture

## Operating model

DEADSHOT is online-capable by default, with capability-based local execution when internet is unavailable. It is not offline-first. Every capability declares \`FULL_LOCAL\`, \`DEGRADED_LOCAL\`, \`QUEUE_ONLY\`, or \`NETWORK_REQUIRED\`. Local capability claims require no-network acceptance with cloud model adapters disabled. Network-dependent tasks must never be simulated or completed from stale cache.

## Logical layers

1. **Experience and presentation:** Chat, History, Settings, contextual task surfaces, Bengali design system and accessible frontend.
2. **Perception:** text, voice, files, images, screen frames, Share Sheet input and realtime audio.
3. **Context and memory:** conversation, encrypted personal memory, project notes, RAG, knowledge graph, decisions and artifacts.
4. **Master Brain:** deterministic fast decision, intent, model/provider routing, context compilation and response.
5. **Planning and workers:** goal compiler, dependency graph, specialist workers, safe parallelism and result aggregation.
6. **Capability and skill registry:** real native skills, model adapters, connectors, MCP, browser, Git, device and media engines; planned entries remain disabled.
7. **Sentinel and secret broker:** independent policy, risk, permissions, data scope, cost and credential access.
8. **Mission runtime:** durable missions, DAG checkpoints, idempotency, pause, cancellation, recovery and replanning.
9. **Adapters:** native Android, network, provider, browser, Git, MCP, documents and media.
10. **Evidence:** postcondition checks, source/artifact provenance, approval records and receipts.
11. **Data:** Room database, encrypted memory/mission files, provider vault and artifact storage.
12. **Motion:** shared typed event stream/reducer, manifest compiler, Orb and task/feature renderers.
13. **Resource governance:** RAM, thermal, battery, storage, network, background-work and diagnostics.

These are logical boundaries, not a requirement to create one Gradle module per layer. Start as a modular monolith and split only when a tested boundary requires it.

## Dependency direction

Compose UI -> ViewModel -> Use Case / Domain -> Repository or capability interface -> adapter

UI must not call provider SDKs, Room DAOs, Android system services or external tools directly.

## Verified source foundations at the start of the v4.0 ten-phase plan

- Kotlin/Compose project, Chat/History/Settings shell and theme.
- Room-backed chat and notes; deterministic Bengali/English local-note parser.
- A local note handler with Room read-back verification and task receipt.
- Connectivity classification and Android Keystore AES-GCM provider-key vault.
- Shared motion reducer/runtime; a declarative skill-motion compiler/catalog with one local-note registration.
- Encrypted mission journal and an initial note mission path.
- Fifteen specialist role blueprints and sixteen professional skill profiles; all specialist profiles remain not executable.
- Normal/Dark character profiles and a Debate domain model; no rendered TTS/avatar/Boardroom session.
- Unit-test sources exist but are not a test-pass result.

## Explicitly incomplete

Cloud inference/provider routing, voice engines, full ASR/TTS/wake, encrypted personal memory/RAG/knowledge graph, complete skill adapters, specialist worker adapters, real owner approval UI/verification, mission scheduler/background recovery, feature-specific animation packages, OAuth/MCP, Git, browser, Android phone-control matrix, screen intelligence, research/documents, productivity routines, Creator/media, physical-device validation and signed release.
