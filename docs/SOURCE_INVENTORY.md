# Source, dependency, asset and licence inventory

**Audit date:** 2026-12-29  
**Audited repository:** `mdmilonkhanofc-hub/DEADSHOT-AI`  
**Audited branch:** `implementation/v3.4-foundation`

## Repository and provenance

- The active implementation is maintained in this repository; `main` remains the bootstrap baseline while work is isolated on the implementation branch.
- The current Kotlin/Compose foundation is newly structured in this repository.
- The professional skill catalogue was adapted from the owner's legacy source at `forworkext-web/DEADSHOT-AI`, source path `app/src/main/java/com/deadshot/ai/core/skills/ProfessionalSkillCatalog.kt`, source commit `df69b2742f040d72786ca54f7a0d3323bfca9878`. The target composition root assigns readiness per profile: 17 have engine-integrated source paths, 3 are model-assisted text-only, and remaining catalogue definitions stay specified-only. Integrated source status is not target-device verification.
- The legacy repository has separate Whisper MIT and sherpa-onnx Apache-2.0 licence texts under its Android assets. Those assets, binaries and model packs have **not** been imported into this target branch.
- No third-party model weights, native engine binaries, audio samples, stock media, fonts or external visual asset packs were found in the target branch tree at this audit.

## Explicit licence state

- No root `LICENSE`, `NOTICE` or `COPYING` file exists in the target repository at this audit.
- Therefore this audit does not assert an open-source licence for the project. Until the owner selects and adds an explicit project licence, default copyright restrictions apply; do not redistribute or relicense the repository based on an assumption.
- Third-party dependency licences still need automated inventory/SBOM generation and review before release (Phase 10).
- Any future model, voice, image, font, media or native-code asset must include source URL, exact version/hash, licence text, permitted commercial/use restrictions, attribution and removal/rollback instructions before activation.

## Build and dependency inventory

- Android Gradle Plugin: 9.4.0
- Kotlin Compose plugin: 2.2.10
- KSP: 2.2.10-2.0.2
- Gradle wrapper: 9.6.0
- JDK: 17
- Android compile SDK: 37
- Android target SDK: 36
- Android minimum SDK: 30 (Android 11)
- Main libraries: AndroidX Core 1.17.0; Activity Compose 1.12.0; Compose BOM 2026.09.00; Lifecycle 2.11.0; Room 2.8.5; Kotlin Coroutines 1.10.2; JUnit 4.13.2; AndroidX Test Ext JUnit 1.3.0; AndroidX Test Runner 1.7.0.
- Dependency resolution is restricted to Google Maven, Maven Central and Gradle Plugin Portal.
- A full resolved dependency tree, licence report, vulnerability scan and SBOM are Phase 10 acceptance artifacts; the direct dependency list above is not a complete transitive inventory.

## Phase 1 findings and closure blockers

1. Android SDK dependency metadata mismatch was fixed by moving compile SDK and CI platform to 37 while retaining minSdk 30 and targetSdk 36.
2. CI #23 passed unit tests and debug APK assembly and uploaded a checksum artifact.
3. Historical CI #24/#25 results are on older commits; #25 failed Android instrumentation compilation because of an unresolved `assertExists` import. That invalid import has since been removed, and current navigation/voice/GitHub/document instrumentation sources have been expanded. They have not yet been run on the current branch head.
4. Project licence selection is an owner decision; keep the repository's licence status explicit and do not invent one.
5. Physical target-device acceptance and release signing are not Phase 1 tasks; they remain explicit Phase 10 gates.

## Current branch source inventory (2026-12-29)

- Audited code HEAD before this documentation-only refresh: `a13240da0207e874cbbc7cb666287313dd219418`.
- 156 production Kotlin files, 45 JVM test files and 2 Android instrumentation files.
- Motion, Chat microphone, contextual navigation, GitHub REST connector, BM25 re-ranking, bounded Office import/export, ten-phase live dashboard and explicit cancellation-safe execution paths exist in source. The dashboard distinguishes registered/runtime evidence from accepted phase completion.
- Owner cancellation is propagated through skills, missions, workflow motion, provider/voice/memory/MCP/GitHub/owner authority and Google OAuth refresh. Scheduled jobs persist cancellation or NEEDS_REVIEW state to prevent automatic replay after uncertain side effects. Source additions include three JVM cancellation tests; they are not verified until run.
- No APK has been produced from this HEAD. Current manual Actions dispatch has not been run.

## Ongoing intake policy

No legacy source tree, dependency, plugin, MCP server, model, voice, font or media asset is activated merely because it exists in another repository. Intake requires pinned provenance, licence review, dependency/security checks, sandboxing where executable, regression tests and an owner-approved migration record.
