# Integration reconciliation — 2026-12-30

## Canonical baseline

`release/deadshot-finalization` is the consolidation baseline. It contains the later Phase 1–3 integration, repository-audit repairs, hardening, provider adapters, Creator Studio, the owner-approval workflow, Dynamic Agent Registry, encrypted memory, and the current eight-slot Bangla offline voice policy.

The following work branches are ancestors or fully superseded by the release baseline and do not need a second merge: `execution/three-phase-plan`, `integration/phase-1-3-unified`, `work/phase-1-2-gap-closure`, `work/phase-1-2-closeout-fixes`, `work/phase-3-hardening`, `work/repository-audit-repair-2026-12-30`, `fix/ci-regression-batch-2026-12-30`, and `feat/motion-studio-v4-code-audio`.

Older divergent snapshots were reviewed rather than merged wholesale. Their project trees predate the current application and would overwrite or conflict with newer release implementations. The newer release code is retained for unified provider routing, parallel orchestration, dynamic agents/skills, encrypted stores, and Creator Studio.

## Selectively integrated features and fixes

- Personal Agent Boardroom runtime and owner-facing screen were ported from the Qwen feature line, wired through the existing Agent Center, and configured to use the existing AUTO provider router. Boardroom output is advisory only; consensus does not grant execution authority.
- Added Boardroom roster validation tests, including NORMAL/DARK separation, duplicate/unknown rejection, and dynamic specialist seats.
- Qwen model download preflight now accounts for bytes already present in a resumable partial download. It still requires at least 1 GiB free after the remaining download; response range and actual size are validated again before writing.
- Native context compaction now adjusts the stop-generation boundary when KV-cache positions shift and safely skips a zero-token discard.
- Retained the release branch's conservative on-device memory admission policy (2,048–4,096 context tokens and 64 KiB estimated context memory per token). The divergent 32K context defaults were not imported because they are not safe to enable without device-level RAM measurements.
- Retained the release branch's eight reserved, distinct Bangla offline voice slots; the older feature-branch voice policy does not match the current profile identifiers.

## Build and acceptance gates

The canonical Android workflow runs Python asset-generation/helper tests, JVM unit tests, debug APK assembly, API-30 emulator instrumentation, CycloneDX SBOM generation, and APK/SBOM checksums. The workflow is present on `main` and filters for Android, Gradle, and CI-tooling changes.

Qwen GGUF weights remain an explicit, on-demand download and are not bundled into the APK. A successful debug APK build does not equal a production-signed release; release signing requires the owner's release keystore and protected signing secrets. Physical-device acceptance remains a separate gate.

Do not describe this integration as release-ready until the full CI run passes on the final PR head and the owner's target Android device has completed acceptance testing.
