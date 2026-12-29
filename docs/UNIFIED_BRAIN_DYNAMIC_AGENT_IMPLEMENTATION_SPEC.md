# DEADSHOT AI — Unified Brain & Dynamic Agent Ecosystem
## Implementation Integration Specification

**Status:** Implementation work branch opened; source integration pending.
**Branch:** `feat/unified-brain-dynamic-agents`
**Base:** `work/phase-1-2-gap-closure` at `3cd9ba3f8484b674716d905e5388e355a8f16d99`
**Repository:** `mdmilonkhanofc-hub/DEADSHOT-AI`

This specification translates the Owner's Consolidated Implementation Plan v1.0 into repository-specific implementation work. It does not mark any feature complete merely because a type, setting, profile, or placeholder exists.

## 1. Existing architecture to preserve and extend

The current source already contains reusable components:

- `MasterBrain`, `ModelRouter`, `ModelRequest`, and `ModelProvider` as the single inference boundary.
- `ApiKeyVault`, an Android Keystore AES-GCM encrypted provider-key vault.
- `LocalLlamaRuntime` and `LocalLlamaProvider` for on-device GGUF inference.
- `SkillRegistry`, `ExecutableSkillRegistry`, capability/Sentinel gates, and execution receipts.
- `AgentRoleSkillBindings`, `AgentRoleCatalog`, specialist worker adapters and orchestration.
- `EncryptedMemoryStore`, `EncryptedMissionJournal`, and encrypted Board/Debate stores.
- Existing six Board identities, `CharacterPresentationCatalog`, `MotionRuntime`, voice policy, Board Meeting runtime, and existing Settings/ViewModel composition.

These are the integration points. Do not create parallel Master Brain, provider router, skill registry, permission manager, mission journal, voice engine, motion engine, or Board runtime.

## 2. Required architecture additions

### 2.1 Five independent Gemini provider slots

Create five distinct provider instances with stable IDs `gemini-slot-01` through `gemini-slot-05`. Each slot must have:

- Its own API-key vault entry; key values must never be copied between slots.
- A separately editable Google account/project label (informational metadata only; do not claim that a key proves account identity).
- Independent enabled state, model ID, skill-group mapping, health/quota snapshot, latency/failure counters and last-success timestamp.
- Independent per-slot privacy policy and explicit spend policy.
- A real Gemini Developer API adapter with bounded HTTP timeouts, response-size limits, structured error classification and no secret logging.

Initial group assignments:
1. Main brain, conversation, command understanding and planning.
2. Coding, programming, debugging and engineering.
3. Research, web, analysis, documents and knowledge.
4. Multimedia, image, video, audio and transcription.
5. Writing, content creation and creative work.

The group mapping must be configurable. A request must select a slot only through its task-group route. Do not treat five slots as interchangeable aliases for one key. Reject duplicate key fingerprints across slots without displaying or logging key material.

Health checks must distinguish missing key, invalid key/permission, quota exhaustion, rate limiting, timeout, server unavailability and healthy generation. A model-list response alone is not proof that generation is permitted. Track observed token usage from provider responses; do not fabricate remaining quota when the provider does not expose it.

### 2.2 Provider abstraction and failover

Extend the existing `ModelProvider` / `ModelRouter` contract rather than adding another router. Keep provider identity separate from agent identity. Future Groq and DeepSeek implementations must satisfy the same provider contract and capability declaration.

Failover is permitted only for transient availability errors (429, timeout, 5xx, network unavailable), only to a configured provider allowed for the same task group and data sensitivity, and only when spending policy allows it. Never rotate through invalid credentials or permission failures. Never silently switch to a paid route. Preserve task ID, nonce, context, checkpoint and idempotency state.

### 2.3 Local brain requirement

The current repository's local runtime is configured around Qwen3.5-2B, while this Owner plan explicitly requires Qwen3-1.7B. Treat this as a model migration, not a naming change. Pin an exact upstream revision, licence, GGUF file, SHA-256, quantization, context size and RAM/storage preflight in a model manifest. Retain the existing safe import/download/atomic-install lifecycle and Android 11/ARM64 constraints. Do not claim Qwen3-1.7B is installed or ready until the exact artifact is loaded and inference succeeds on target hardware.

Deterministic actions must continue to use registered host handlers and Sentinel, not model-generated text. Cloud-only skills must report unavailable offline.

### 2.4 Dynamic Skill Registry

Extend the current skill/capability registries with versioned metadata: stable ID, description, category, input/output schema, required engine/dependencies, capability tags, permission/risk class, data sensitivity, offline policy, health check, execution adapter, verification contract and owner approval requirements.

Registration and execution are separate states. A skill is not executable until its adapter is registered, dependencies and health pass, permission checks pass, and a real execution plus independent postcondition verifier returns a matching receipt.

Matching must be deterministic/reproducible where possible, confidence-scored, explainable, deduplicated, and constrained by each agent's allowlist. Low-confidence matches remain pending. Sensitive permissions are never auto-granted. Future agents must be reconsidered whenever new skills are registered.

### 2.5 Dynamic Agent Factory

Add a persistent agent registry and lifecycle manager that reuse existing character, voice, memory, motion, worker and Board systems. Before proposing an agent, compare its capabilities with all six protected core agents and existing specialists. A proposed agent must have a unique ID, capability profile, role, personality, allowlist, permission boundary, isolated memory namespace, voice/presentation profile, collaboration policy, resource budget and Board eligibility.

The initial autonomy policy is `PROPOSED → PENDING_APPROVAL → ACTIVE` only after Owner approval. No model or agent may grant itself permissions, modify core-agent locks, approve its own creation, or activate high-impact skills. Retire/merge operations must preserve audit history and task receipts.

### 2.6 Boardroom and motion

Reuse the current Board roster/controller/scheduler/verifier, Character Registry/Presentation Catalog, TTS playback synchronizer and shared MotionRuntime. Add new specialist members only through the existing eligibility and permission gates. Keep NORMAL/DARK/MIXED policy distinct from provider selection. Enforce the 12-participant maximum and bounded resource budgets. Debate rounds may be logically unbounded only with cancellation, checkpointing, per-round token/time budgets and an explicit owner stop control; never allow an unbounded background loop.

## 3. Implementation order and gates

1. **Baseline and integration map:** inspect current source, branch ancestry, settings/composition root, current tests and unresolved build blockers. Preserve existing six identities and permission contracts.
2. **Provider foundation:** add five independent Gemini slots, secure key-vault entries, model selection, group routing, health/usage reporting, strict privacy/spend gates, and Groq/DeepSeek extension contracts.
3. **Local brain:** pin and integrate Qwen3-1.7B using the existing llama.cpp lifecycle; benchmark RAM, latency, thermal and offline routing on Android 11 ARM64.
4. **Dynamic skills:** metadata schema, matching, allowlists, registration/health/adapter lifecycle, execution receipts, future-skill reassignment and manual override.
5. **Dynamic agents:** persistent registry, deduplication, template/factory, memory isolation, owner approval and lifecycle.
6. **Voice/motion:** provision unique identity profiles through existing shared runtimes; validate manifests, bindings, offline voices and reduced-motion behaviour.
7. **Boardroom:** dynamic registration, eligibility, turn scheduling, participation, reports and 12-seat enforcement.
8. **Collaboration:** parent/child task graph, delegated-task idempotency, mission journal checkpoints, cancellation/recovery and independent verification.
9. **Settings:** expose the five provider slots and policy controls in the existing Settings architecture without creating duplicate navigation.
10. **Acceptance:** exact-commit unit/integration tests, independent review, Android 11 physical-device tests, signed release build and rollback evidence.

## 4. Non-negotiable security and reliability properties

- Core agents NEXA, MUSE, PULSE, FORGE, PHANTOM and ATLAS remain immutable without explicit Owner authorization.
- No key, token, private prompt, personal memory or confidential content in logs, analytics, crash reports or source control.
- No silent paid fallback; no credential rotation after 401/403; no provider may bypass data-sensitivity policy.
- No skill is successful without a real adapter result and independent postcondition evidence.
- No agent becomes active or receives elevated permissions without the configured approval.
- Agent identity, provider selection, skill authorization and Board eligibility remain separate concerns.
- All long-running work is cancellable, checkpointed, idempotent and recoverable after process death.
- Android 11 (API 30) and ARM64 remain the minimum target.
- Do not dispatch GitHub Actions until implementation and pre-CI review are complete. Prefer targeted local tests; if the current environment lacks Gradle/Android SDK/ADB, record the blocker rather than claiming validation.

## 5. External acceptance dependencies

The repository can be prepared with empty secure slots, but live provider acceptance requires the Owner to create five separate Google AI Studio/Gemini API keys and enter each into its own in-app slot. Do not paste API keys into chat, source files, issues, commits or logs. Free-tier access, model availability and quota are account/project-specific and must be checked live per slot.

Physical Android 11+ acceptance requires the actual target phone, its available RAM/storage, and installed offline Bengali voice inventory. A signed release requires an Owner-controlled signing key; it must never be committed.

## 6. Current verified baseline

At the time this branch was created:
- The canonical working and integration branches were both at `3cd9ba3f8484b674716d905e5388e355a8f16d99`.
- Phase 1 and Phase 2 in the existing source status ledger were both `NOT ACCEPTED`; Phase 3 was blocked.
- Existing local model configuration targeted Qwen3.5-2B, not the requested Qwen3-1.7B.
- Existing provider composition contained Local Llama and optional OpenRouter; five Gemini slots were not present in the inspected composition root.
- Existing skill registry and executable skill registry were static registration surfaces; dynamic agent factory and persistent specialist registry were not found in the inspected source inventory.
- No open pull request existed at baseline.
- The connected GitHub environment can inspect and commit source files but does not provide a mounted Android checkout, Gradle executable, Android SDK or ADB. Therefore no local build, test or physical-device result may be claimed from this environment.

**Status remains IN PROGRESS. No phase is accepted by this specification.**
