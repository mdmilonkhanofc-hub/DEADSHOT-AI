# Forward EXT source migration

## Repositories and immutable source revisions

The current repository is `mdmilonkhanofc-hub/DEADSHOT-AI`. The source repository was `forworkext-web/DEADSHOT-AI`, used as read-only input.

- Main Android/Brain/skills baseline: `work/phase-1-3-provider-and-creator-gap-closure-2026-12-30`, commit `2f5f0dd2b8661237af7d834143cc2d1a25b83b54`.
- Neural Bengali/multilingual TTS overlay: `work/full-tiny-swara-mithi-android-tts-2026-12-25-rebased`, commit `3a4b2720cd1d758c26462662cca8ed4aa68eddf5`.

The target's `main` branch was bootstrap-only (README and CI workflow). All source integration is kept on `integration/forward-ext-android-skills-2026-12-30` for review; do not bypass the PR review by writing directly to `main`.

## What was migrated

The selective baseline contains the Android application and resource tree, Gradle project configuration, Android manifest, ARM64 CMake runtime, Master Brain and workflow execution path, provider configuration/adapters, skill registry/catalog/parser, approval/proof/retry contracts, Superpower engine hub and adapter, specialist Creator/research/security/MCP/YouTube skills, device/audio services, tests, CI helper scripts, configuration registries, and licensing/security documentation.

The separate TTS layer adds Tiny-Swara Bengali and Mithi Tiny multilingual ONNX frontends, eSpeak NG JNI/native integration, asset installers, runtime selectors, unit and instrumentation tests, model-bundling and APK-verification scripts, and their license notices. Model weights are not committed as opaque binaries: CI downloads source artifacts from pinned revisions, verifies their digests/metadata, and stages them into the APK.

The old source snapshot/archive, source-overlay restoration machinery, old README, and source repository CI workflow are not imported. The target's plan and README remain canonical.

## Integration adjustments

- Merged neural TTS routing into the newer emotion-aware Android narration engine rather than replacing it with the older TTS branch file.
- Added an optional `NARRATION_ENGINE` task directive to the Creator Voiceover skill; `auto` preserves the router's language-aware selection and Android platform TTS remains the fallback.
- Removed the duplicate narrator-lock declaration from the TTS engine overlay so both TTS paths share one identity lock.
- Preserved the newer phase manifest's permissions/services while adding the optional native-library declarations required by the Android native runtime.
- Removed the arbitrary 16 MiB upper bound from Creator PNG validation. It still verifies that the file is readable, nonempty, and has the PNG signature; it does not reject otherwise valid media by a fixed byte limit.
- Retained chunked model/audio preparation and content hashing. Model asset budgets are separate from Creator Studio media import limits.

## Build and platform constraints

- App module uses compile/target SDK 36 and min SDK 30.
- Native CMake targets `arm64-v8a` only. CI therefore compiles instrumentation APKs but does not run an x86_64 emulator against an ARM64-only native library.
- CI prepares the pinned llama.cpp and eSpeak NG source trees, generates/bundles offline audio/TTS/OCR/photo assets, installs the pinned ONNX Runtime Android AAR, runs Python helper tests, Android lint and JVM tests, compiles instrumentation tests, builds a debug APK, and validates the APK's native TTS payload and provenance.
- The CI artifact is a debug APK. A production-signed release APK requires the project's Release Keystore and a separate signing configuration.
- eSpeak NG is GPL-3.0-or-later. The APK must include the applicable licence and exact corresponding-source revision notice; distribution obligations require a separate release/legal review.

## Outstanding verification gates

This migration document records source provenance and integration decisions; it is not a test report. The following are not claimed complete until their actual reports exist:

1. Gradle configuration, Android lint, JVM unit tests, instrumentation-test compilation, and debug APK generation.
2. SHA-256 manifest for the generated APK and retained build/test reports.
3. Runtime smoke tests on the target Infinix HOT 11S / Android 11 device, including memory headroom, Bengali TTS, foreground services, local Brain inference, and Creator media processing.
4. Review of imported UI/navigation against the target plan's Chat/History/Settings layout.
5. Production signing, release APK, and third-party licence/source compliance review.

A successful Gradle configuration or APK assembly alone does not satisfy the project's release acceptance criteria.
