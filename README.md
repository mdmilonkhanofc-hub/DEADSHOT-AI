# DEADSHOT AI

DEADSHOT AI is an Android-first, Bengali-first personal assistant built around one Master Brain, a unified capability registry, proof-based execution, and an offline-first native runtime.

## Canonical implementation baseline

The implementation baseline is the user-reviewed DEADSHOT AI Advanced Master Plan v3.4 (integrated v3.1 + v3.2 + v3.3). It requires:

- Main navigation limited to Chat, History, and Settings.
- Settings contains a dedicated AI Provider API screen; connector OAuth is kept separate.
- Offline-first phone commands, local-model routing, local memory/RAG, and offline-capable skills.
- Skill motion profiles generated and bound automatically during skill registration.
- One unified execution controller with policy checks, owner approval where required, verifiable receipts, checkpointing, and recovery.
- No fixed Debate round limit; a maximum of 12 distinct Debate characters per session.
- Android 11+ compatibility, Bengali-first voice, resource-aware execution, privacy, and secure secret storage.

## Provider implementation contracts

- [Gemini five-slot Free-Tier setup and Test Connection contract](docs/GEMINI_FIVE_SLOT_FREE_TIER_SETUP_BN.md) — merges the existing provider/free-API requirements with five encrypted key slots, a reviewed free-model allowlist, project-level quota handling, and a real per-slot connection test. It is a setup contract; Android source integration remains pending selective source migration and verification.

## Engineering rules

1. The repository is the implementation source of truth.
2. The legacy repository is read-only input. Migrate modules selectively after source, license, dependency, test, and security review.
3. Do not label a capability complete because a screen, profile, prompt, or interface exists.
4. Do not report success without a real postcondition or test receipt.
5. Keep paid API usage disabled by default; never silently fall back to paid endpoints.
6. Keep API credentials out of source, logs, build artifacts, and prompts.
7. Run local checks before a small number of deliberate CI runs.
8. Physical-device acceptance and release signing are separate release gates.

## Current status

Repository bootstrap only. Product implementation, Android build, device acceptance, and release readiness are not yet established.

## Target platform

- Android 11+ (API 30+)
- ARM64-first
- Owner's Infinix HOT 11S class device, subject to on-device capability discovery
- No root requirement

## Security

See [SECURITY.md](SECURITY.md) for reporting and credential-handling requirements.
