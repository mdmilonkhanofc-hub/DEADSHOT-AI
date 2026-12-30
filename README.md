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
- Creator Studio processes media using streaming/chunked I/O and available-storage/runtime checks; it must not impose arbitrary fixed file-byte limits.

## Engineering rules

1. The repository is the implementation source of truth.
2. The legacy repository is read-only input. Migrate modules selectively after source, license, dependency, test, and security review.
3. Do not label a capability complete because a screen, profile, prompt, or interface exists.
4. Do not report success without a real postcondition or test receipt.
5. Keep paid API usage disabled by default; never silently fall back to paid endpoints.
6. Keep API credentials out of source, logs, build artifacts, and prompts.
7. Run local checks before a small number of deliberate CI runs.
8. Physical-device acceptance and release signing are separate release gates.

## Current integration status

The integration branch imports the Android project baseline, Master Brain/runtime sources, provider and skill adapters, specialist skill catalog, Creator media pipeline, test sources, licensing notices, and build tooling from the reviewed Forward EXT branches. Bengali and multilingual local TTS adapters are integrated as a separately pinned native/ONNX layer.

This is a source integration, not a release-complete declaration. Android compilation, lint, JVM tests, APK generation, APK SHA-256 verification, and physical-device acceptance must be evidenced by CI/device reports before marking the product complete. The current CI builds an ARM64 debug APK only. Production signing requires the project's Release Keystore and is not performed by the debug workflow.

See [Forward EXT migration and validation notes](docs/FORWARD_EXT_MIGRATION.md).

## Target platform

- Android 11+ (API 30+)
- ARM64-first (arm64-v8a)
- Owner's Infinix HOT 11S class device, subject to on-device capability discovery
- No root requirement

## Security

See [SECURITY.md](SECURITY.md) for reporting and credential-handling requirements.
