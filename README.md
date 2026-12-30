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

## Android implementation

The active repository now carries the reconstructed Android application under `app/`, its Gradle project files, unit-test sources, and selected build/verification helpers under `tools/ci/`. Source migration excludes duplicate overlay folders and historical archive copies.

The current Android integration branch is `feature/gemini-five-slot-android-setup`. Its work includes the five-slot Gemini implementation and CI workflow; build/test/device acceptance status must be confirmed from the branch's actual workflow results before release claims are made.

## Provider implementation contracts

- [Gemini five-slot Free-Tier setup and Test Connection contract](docs/GEMINI_FIVE_SLOT_FREE_TIER_SETUP_BN.md) — five encrypted key slots, an enforced Free-Tier model allowlist, project-level quota handling, and a real per-slot connection test.
- [Source migration provenance and license status](docs/SOURCE_MIGRATION_PROVENANCE.md) — records the selected source baseline, exclusions, and remaining file-level license review.

## Engineering rules

1. The repository is the implementation source of truth.
2. The legacy repository is read-only input. Migrate modules selectively after source, license, dependency, test, and security review.
3. Do not label a capability complete because a screen, profile, prompt, or interface exists.
4. Do not report success without a real postcondition or test receipt.
5. Keep paid API usage disabled by default; never silently fall back to paid endpoints.
6. Keep API credentials out of source, logs, build artifacts, and prompts.
7. Run local checks before a small number of deliberate CI runs.
8. Physical-device acceptance and release signing are separate release gates.

## Target platform

- Android 11+ (API 30+)
- ARM64-first
- Owner's Infinix HOT 11S class device, subject to on-device capability discovery
- No root requirement

## Security and acceptance

See [SECURITY.md](SECURITY.md), [Android 11 device acceptance checklist](docs/ANDROID_11_DEVICE_ACCEPTANCE_TEST.md), [source audit](docs/SOURCE_AUDIT.md), and [PR/branch audit](docs/PR_BRANCH_AUDIT.md).

A Debug APK is not production-signed. A production release requires the release keystore, a verified exact-head build, test reports, APK SHA-256, and target-device acceptance evidence.
