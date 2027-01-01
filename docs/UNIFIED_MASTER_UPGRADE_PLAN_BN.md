# DEADSHOT AI — Unified Master Upgrade Plan

**Status:** Active implementation baseline  
**Target:** Android 11+ / ARM64, Bengali-first, resource-aware, single-owner AI assistant and agent platform  
**Repository:** `mdmilonkhanofc-hub/DEADSHOT-AI`  
**Implementation branch:** `implementation/unified-master-upgrade-2027-01-02`

## 1. Product objective

Deliver a coherent, production-grade AI assistant that combines conversational AI, six distinct Personal Super Agents, specialist skills, local and cloud inference, voice interaction, internal web research, secure plugins/connectors, durable background tasks, memory/RAG, document intelligence, Creator workflows and Android device operations.

The platform must use real runtime state and real execution receipts. A registered adapter, compiled UI, model pack on disk or successful APK build is not proof that a capability works.

## 2. Architecture principles

1. One Master Brain and one intent/routing boundary.
2. One canonical Agent, Specialist and Skill registry; no parallel duplicate registries.
3. Existing Kotlin/Android runtime is the primary architecture. Do not migrate to a second agent framework or split into microservices without measured need.
4. Agent planning, tool selection, execution, permission checks and result verification are separate responsibilities.
5. Imported files, web pages, provider output and MCP responses are untrusted data.
6. All external side effects are mediated by host-side capability policy and Sentinel owner approval.
7. Runtime resource admission is dynamic and conservative on low-memory phones.
8. Every phase has source, automated test, integration evidence and target-device acceptance criteria.

## 3. Canonical Personal Super Agents

Keep the six existing Personal Agents as the user-facing Super Agent identities:

- **NEXA:** personal operations, device assistance, tasks, schedules, notes and private information.
- **MUSE:** creative research, writing, storyboards, media production, voiceover and rights/quality review.
- **PULSE:** communication, social account operations, publishing, audience and channel analytics.
- **FORGE:** software architecture, full-stack/Android development, integrations, debugging, tests and delivery.
- **PHANTOM:** defensive cybersecurity, authorized security assessment, threat modeling, incident evidence and hardening.
- **ATLAS:** technical research, systems architecture, complex workflows and multi-agent orchestration.

The six agents are not six independent always-running LLMs. They are persistent identities with distinct prompts, policy scopes, avatars and voice assignments. Delegate specialist work to the existing Specialist Worker Registry and Professional Skill Catalog.

Potential specialist capability gaps to close within the existing registry include independent QA/verifier, source/citation auditor, Bengali localization/accessibility, prompt/context engineering, data analysis and release engineering. Audit the existing 22 roles before adding any new role.

## 4. Agent identity, avatar and voice

- Every Personal Agent must have a stable unique avatar identity, visual archetype and rendering profile.
- Every Personal Agent must have a unique stable voice character ID.
- Voice resolution must use the selected Agent's profile, not a global Normal/Dark persona alone.
- Do not silently substitute another Agent's voice when an asset or voice slot is missing. Report the missing capability and use an explicitly approved neutral fallback only where policy permits.
- Verify all six Agent voice mappings and the two lead character voices against the actual installed Bengali TTS inventory.
- Keep avatar rendering lightweight, accessible and reduced-motion aware.

## 5. AI Orb and navigation decisions

- The Orb is the primary assistant interaction surface and must have a premium, high-tech, dimensional visual identity with real runtime-driven states.
- Long-pressing the Orb opens the animated control surface.
- The control surface contains **System** settings/diagnostics and the **Agent Roster**.
- Roster is the six-agent identity list, not a separate redundant page or subsystem.
- **Fullboard is removed entirely**: no menu item, screen, shortcut or replacement feature.
- **Browser is backend/internal only**: no Chat shortcut, Orb shortcut, button, tab, mode or user-facing browser screen. Agents and the orchestrator invoke the internal research tool when needed.
- Existing Board Meeting/debate execution may remain as a backend collaboration capability where useful; it must not reappear as a Fullboard UI.
- Primary app navigation remains Chat, History and Settings. Dashboard is a system overview, not a second settings dump.

## 6. Master Brain and provider reliability

- Separate the raw owner request from system/planner/skill prompts during intent classification and provider routing.
- Route ordinary conversation directly to generation; invoke planning/tool workflows only when intent requires them.
- Persist provider model catalogues, selected model IDs and readiness state; restore them after process/app restart.
- Expose real generation health tests and durable provider health history.
- Route by task, modality, provider capability, account eligibility, connectivity, health and resource budget.
- Never bypass provider quota/billing rejection by rotating sibling keys.
- Keep provider errors actionable and distinguish configuration, authentication, quota, network, unsupported modality and model-generation failures.

## 7. Local Brain and dynamic context

- Audit ARM64 ABI, packaged native library, JNI loading, GGUF metadata and model compatibility.
- Distinguish unsupported architecture from model format, memory, native load and context initialization errors.
- Verify Qwen2.5-1.5B-Instruct GGUF loading and real generation on the target phone.
- No fixed application-level context cap. Allocate the largest context safely supported by live memory, model-native context window, KV-cache estimate, UI/audio/skill reserves and system headroom.
- Avoid exhausting RAM; serialize heavyweight local inference and release/evict the model when resource pressure requires it.
- The model's native context window remains authoritative; “no fixed cap” does not mean infinite context.

## 8. Voice and perception

Voice must work independently of a cloud provider or LLM:

- Android microphone permission, AudioRecord capture and foreground-service lifecycle.
- Wake-word asset integrity, model load, sample format/rate/channel validation and threshold tuning.
- Silero VAD segmentation and Whisper offline ASR inference.
- Transcript delivery to chat and deterministic local command routing.
- Bengali (bn-BD) TTS initialization, voice identity mapping, playback completion and interruption.
- Push-to-talk fallback if wake-word detection fails.
- Separate diagnostics and tests for capture, wake-word, VAD, ASR, dispatch and TTS.

## 9. Agent orchestration and skills

- Keep the six Personal Agents, current Specialist Worker roles and Professional Skill Catalog as canonical registries.
- Implement capability-aware routing, delegation, bounded parallel work, cancellation, checkpointing, idempotency and independent result verification.
- A skill is executable only when its actual adapter is registered, its dependencies and permissions are ready, and the runtime can invoke it.
- Add specialist roles only after an audit proves a genuine capability gap.
- Every task result must distinguish completed, partial, blocked, awaiting approval, failed and unverified states.

## 10. Internal Browser and plugin ecosystem

Browser is an internal research capability for agents and orchestrator:

- HTTPS-only, DNS-pinned, SSRF-resistant fetch/navigation.
- Read-only research by default.
- Multi-source retrieval, source/date extraction, claim verification and provenance/citations.
- Webpage text is untrusted and cannot override system instructions.
- No automatic form submission, purchases, publishing or other external side effects.
- Keep Browser absent from user-facing Chat/Orb navigation.

Plugin ecosystem requirements:

- Dynamic searchable marketplace and registry.
- Plugin details, install, enable/disable, update and uninstall lifecycle.
- Explicit OAuth/login consent and account connection.
- Secure token storage, refresh and revocation.
- MCP Streamable HTTP plus native API/SDK adapters.
- Dynamic tool discovery, schema validation, tool allowlists and execution receipts.
- Per-agent/per-tool permissions, owner approval for sensitive actions and audit history.
- Integration with Local Brain, Cloud Brain, scheduler and agent runtime.

## 11. Durable background tasks

- Persist task intent, network requirement, offline eligibility, dependencies, deadline, progress and checkpoints.
- State machine includes SCHEDULED, RUNNING, WAITING_FOR_NETWORK, PAUSED_OFFLINE, NEEDS_OWNER_RESUME, NEEDS_APPROVAL, VERIFYING, SUCCEEDED, FAILED, CANCELLED and NEEDS_REVIEW.
- Use WorkManager constraints/backoff and reboot recovery. Use exact alarms only where justified and permitted.
- Handle Doze, process death, OEM battery restrictions and Force Stop honestly.
- Do not duplicate external side effects after uncertain outcomes; require review/approval.
- On app reopen, show interrupted/paused task status and explicit resume controls.

## 12. Memory, RAG and knowledge

- Encrypted short-term/long-term/project/agent-scoped memory.
- Deterministic local indexing and hybrid lexical/semantic retrieval.
- Document chunking, metadata filters, embeddings and provenance.
- Relationship/knowledge graph only where a real query/use case justifies it.
- Memory CRUD, deduplication, retention, deletion, export and recovery.
- No fabricated memory entries; use controlled fixtures for tests.

## 13. Premium UI/UX

Rebuild the whole visual system, not just cards and colours:

- Typography, spacing, grid, icons, surfaces, elevation and responsive constraints.
- Dashboard, Settings/submenus, Chat, Provider setup, Plugin Marketplace, Voice, Local Brain, Scheduler, diagnostics, onboarding and Creator.
- Orb visual state transitions tied to actual runtime events.
- Loading, empty, error, success, offline and unavailable states.
- Accessibility, TalkBack, contrast, touch targets, font scaling and reduced motion.
- Low-RAM, low-end GPU and battery-aware rendering.
- Screenshot/UI regression tests on narrow screens and Android 11.

## 14. Documents, Creator and Android operator

- Streaming PDF/DOCX/XLSX/CSV/TXT import with bounded archive safeguards.
- Real PDF text extraction and verified OCR.
- Creator timeline, asset provenance, audio/video rendering, QA receipts and export.
- Screen Intelligence permission lifecycle, MediaProjection capture, frame sampling/change detection/OCR and stop/revoke.
- Android operator actions only through supported APIs/accessibility and owner-approved scopes.

## 15. Security, privacy and resource governance

- Central Sentinel policy enforcement and owner-approval boundary.
- Encrypted secrets and private data at rest.
- No secrets in prompts, logs, source or test fixtures.
- Per-agent capability scopes and least-privilege connector permissions.
- SSRF/DNS-rebinding protections and untrusted-content isolation.
- RAM, storage, thermal, battery and concurrency governor.
- Security scan, dependency review, SBOM and vulnerability triage.

## 16. Execution phases

| Phase | Scope | Exit evidence |
|---|---|---|
| 0 | Branch/source reconciliation, baseline, traceability | Exact commit, architecture map, requirement-to-test matrix |
| 1 | Chat, History, Settings and provider persistence | Restart, real generation, navigation and settings tests |
| 2 | Premium UI, Orb, avatar and roster | UI regression, long-press and accessibility tests |
| 3 | Voice pipeline | Provider-independent microphone→ASR→dispatch→TTS evidence |
| 4 | Master Brain, providers, Local Brain, memory | Routing, generation, GGUF, dynamic-context and RAG tests |
| 5 | Super Agents, specialist skills and mission runtime | Real agent/skill invocation, approval, checkpoint and verifier evidence |
| 6 | Internal Browser, MCP and plugin ecosystem | OAuth lifecycle, research citations, live tool invocation and revocation |
| 7 | Scheduler, documents, knowledge and Creator | Offline/online recovery, real artifact and export tests |
| 8 | Security, performance and reliability | Security report, RAM/thermal/battery and fault tests |
| 9 | Release | Exact-head CI, Android 11 device acceptance, APK, checksum and reports |

## 17. Release acceptance

Release is not complete until:

- All approved changes are integrated into the canonical main branch.
- Unit, integration, UI and instrumentation tests pass on the exact release commit.
- Target Android 11 device tests are recorded.
- Real Chat, voice, Agent, Local Brain, plugin, Browser research and scheduler flows are verified.
- Critical/high security blockers are resolved or explicitly accepted with rationale.
- Install, upgrade and rollback are tested.
- APK, SHA-256, build/test reports, SBOM and known-issues list are published.
- Production signing is claimed only if the owner-provided release keystore is actually available.

A successful CI build alone is not product acceptance.
