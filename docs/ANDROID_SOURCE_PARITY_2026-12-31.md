# Android source-parity integration — 2026-12-31

## Baseline and source provenance

- Target baseline: `main` at `a2169ad045abed2c5130b9c620723e9fe9109f90`.
- Forward EXT Android/Brain/skills migration: PR #17 head `c6dbc62e3db2d411c8022df038707a55d821caa7`.
- Five-slot Gemini and reconstructed Android source additions: PR #18 head `335a337361a7b469aa3eb888c71a13bb8801661b`.
- Their upstream source revisions and feature scope are recorded in `docs/FORWARD_EXT_MIGRATION.md` and `docs/GEMINI_FIVE_SLOT_FREE_TIER_SETUP_BN.md`.

## Additional branch inventory

PR #11, #12 and #9 were also compared by recursive Git tree. PR #12 and #9 introduce no additional tracked paths beyond the candidate tree; their differing blobs are older versions of files already present and are not allowed to replace the current main implementations.

PR #11 has three additional paths. Its voice-assignment policy/test uses legacy character IDs (`agent.nexa`, etc.) that do not match the current catalog's reserved voice-profile IDs, while the active `CharacterVoicePolicy` and `AndroidSpeechOutput` already enforce stable per-profile voice locks and cross-profile uniqueness. Its `GeminiProviderConfiguration` only tracks a key-configured boolean in ordinary SharedPreferences; it does not store or encrypt the actual API key and is superseded by the current `GeminiConfigurationStore`, which uses Android Keystore authenticated encryption. Those unused legacy files are therefore not imported as active source.

## Reconciliation policy

The integration is additive rather than a replacement of the current application. The source trees contain different implementations: 285 tracked files existed only on the target baseline, 372 files existed only on PR #17, and 81 shared paths contained different blobs. The integration retains every target-baseline file and keeps the target-baseline version of shared paths unless a specific change is explicitly reimplemented and verified. PR #18 contributes its unique paths not already present in either tree.

This preserves the current `DeadshotApplication`, `AppContainer`, Compose navigation/UI, Android 11 security settings, API-30-compatible services, SBOM tooling and release-signing gates. The older PR #17 `MainActivity`, manifest, Gradle project and root CI configuration are not copied over the current equivalents.

## Restored source and supporting assets

The integration tree adds 392 unique tracked files from the two reviewed source branches, including 329 Kotlin source/test files, CI helper and model-verification scripts, skill/capability registries, documentation, native source, model frontends and third-party notices. The first integrated compile identified 507 Kotlin diagnostics in 47 files. 42 failing files originated from the older PR #17/#18 snapshots and target incompatible Brain, MCP, provider, skill, workflow and UI contracts; these 42 files are preserved verbatim under `legacy/forward-ext/incompatible/` rather than compiled. The five diagnostics on current-main files were caused by duplicate declarations or constructors introduced by those legacy files. Current-main source was not overwritten.

The Gradle project uses Kotlin/Compose compiler 2.5.0 and standalone KSP2 2.3.15 with the existing Android Gradle Plugin 9.4.0 and Gradle 9.6.0 wrapper. Kotlin's published compatibility matrix includes AGP 9.4.0 and Gradle 9.6.0 in the supported range. CI also builds a host-native eSpeak NG tool from the exact pinned source commit and uses it only for phoneme-data generation while cross-compiling the Android shared library; it never attempts to execute an Android ELF binary on the Linux runner. The Android module now declares the ONNX Runtime, navigation, LiteRT, subject-segmentation and CommonMark dependencies used by the restored modules. The CMake project retains ARM64 and x86_64 support and builds the pinned eSpeak NG phonemizer beside llama.cpp. The Android manifest keeps the current application identity and backup/data-extraction protections while adding the floating-orb service, recognition query, optional native-library declarations and required foreground-service permissions.

The active app's screen-intelligence implementation remains the current owner-started LiveScreenShareService: foreground MediaProjection, local Bengali/English OCR, and local-only interpretation by the current Master Brain. The older PR #18 Qwen3.5 image-projector overlay was not made active because it requires Qwen3.5-specific runtime APIs/native libmtmd while current main is pinned to a Qwen2.5-1.5B text-only model. Its three original Kotlin source files are preserved under `legacy/forward-ext/qwen35-vision/`, outside the Android build. The current local provider explicitly rejects image payloads; no unsupported visual capability is advertised.

CI prepares immutable llama.cpp and eSpeak NG source revisions, verifies and bundles model/voice assets, reconstructs the pinned ONNX Runtime AAR in the local Maven repository, runs helper tests, then assembles and verifies the APK. The APK check validates the native TTS library, model manifest, model provenance and required licence/source notices.

## Full branch-head inventory

The recursive tree comparison was extended beyond PR #17 and PR #18 to every repository branch head present during this audit: the Motion Studio variants, Qwen2.5 local-brain and Dynamic Agent branches, Gemini/free-tier and phase 1–3 integrations, CI/release/remediation branches, validation branches, and phase 1–3 work branches.

The full branch scan found no unaccounted source path. Of the unique historical branch sources, compatible production code and tests are restored under the active Android source tree; 42 compile-incompatible files are preserved verbatim under `legacy/forward-ext/incompatible/`, not silently dropped or claimed as active:
- Motion Studio had two missing regression-test files, now restored under `app/src/test`; its three Qwen3.5-specific vision files are retained under `legacy/forward-ext/qwen35-vision` pending a compatible multimodal runtime port.
- PR #11's three additional application files and phase 1–3's two `GeminiFreeModelCatalog` files are preserved under `legacy/branch-snapshots`. They are intentionally not active because their IDs, provider payloads, model/free-tier assumptions or credential handling are superseded by the current app implementation.
- The Motion Studio branch's ZIP-driven project reconstruction script is preserved under `legacy/ci`; its external ZIP inputs are not tracked, so it is not invoked by the canonical build.
- All unique Motion Studio ownership/engine/UI/publishing docs, V4 execution plans and the Dynamic Agent implementation specification have been restored under `docs/`.

Branches whose path sets were already covered by the candidate were not allowed to replace current-main blobs. This avoids reintroducing older CI, RAM policy, provider, permissions or security implementations merely because a feature branch differs.

## Verification status and remaining gates

This document records the integration design, not a passed build. The candidate must still pass the exact-head GitHub Actions run: Gradle configuration and APK assembly, JVM tests, Android lint, API 30 instrumentation, native TTS payload verification, APK SHA-256, and CycloneDX SBOM generation.

The following are separate release gates and must not be inferred from a successful CI build:

- Physical-device acceptance on the target Infinix HOT 11S / Android 11 device, including available-RAM reserve, local inference, Bengali TTS, offline ASR, permissions, foreground services, and large Creator Studio import/export.
- Confirmation that restored specialist modules are wired into the current `AppContainer` and Compose UI where product flows require them; adding source files alone is not proof that every feature is exposed or operational.
- Root project licence decision and review of third-party redistribution obligations, including eSpeak NG GPL-3.0-or-later corresponding-source delivery.
- Production-signed release APK. The project Release Keystore is not stored in source control and must be supplied through protected build secrets.

No production release, physical-device pass, or complete feature-acceptance claim is made by this integration record.
