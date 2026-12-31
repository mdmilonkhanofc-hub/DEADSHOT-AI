# ADR-0004: One modular runtime, explicit adapters and no duplicate engines

- Status: Proposed for independent review.
- Date: 2026-12-31
- Related plan: Phase 0–9, Master Plan v3.3 §§7–9, 16 and 19.

## Context

The repository already contains substantial capability/runtime components: MasterBrain/ModelRouter, CapabilityRegistry, MissionRuntime/WorkflowOrchestrator, SkillRegistry, SentinelPolicyGateway, MotionRuntime, Keystore-backed ApiKeyVault and purpose-specific stores. Introducing parallel implementations for a feature would create conflicting sources of truth and inconsistent permission, progress and recovery behavior.

## Decision

Preserve a modular-monolith dependency direction:

UI/Compose → ViewModel → use case/domain → repository/interface → adapter/platform service.

Reuse the existing canonical instances and lifecycle owners:
- one Master Brain and provider router;
- one Capability/Skill registry and readiness contract;
- one Mission/Workflow runtime and scheduler;
- one Sentinel policy gateway for tool/device/file/browser/MCP side effects;
- one Secret Broker/credential vault boundary;
- one MotionRuntime and version-matched Skill Motion Provisioner;
- one evidence/receipt vocabulary and acceptance ledger.

Network/provider, MCP, GitHub, browser, Android OS, media codec, file and model operations stay behind replaceable interfaces/adapters. UI never directly performs provider HTTP, direct database/DAO writes, shell execution or external side effects.

Purpose-built persistence boundaries (Room, Keystore-backed encrypted files, Creator timeline and Board/Debate stores) remain valid where their transaction/consistency needs differ. AtomicArtifactWriter is not used to replace those stores indiscriminately; a shared artifact commit boundary is added only where it can preserve each store's transactional guarantees.

## Compatibility and migration

Any change that alters capability IDs, stored schemas, provider routing, mission checkpoint formats, motion profile IDs or encrypted data formats requires a versioned migration and rollback story. Never silently discard unreadable owner data.

## Consequences

- Architecture tests check dependency boundaries and absence of duplicate runtimes.
- Each adapter has contract tests, negative/fault cases and an independent real-state verifier.
- Registrations do not mark a capability ready; readiness is derived from actual adapter/account/permission/device state.
