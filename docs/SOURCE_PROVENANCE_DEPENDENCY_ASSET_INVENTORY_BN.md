# DEADSHOT AI — Source Provenance, Dependency & Asset Inventory

**Audit date:** 31 December 2026  
**Target repository baseline:** main @ a2169ad045abed2c5130b9c620723e9fe9109f90  
**Phase plan:** docs/FRONTEND_BACKEND_PHASE_PLAN_BN.md  
**Related register:** docs/RELEASE_SCOPE_REGISTER_BN.md

## 1. Source-of-truth and provenance

- Active target repository: mdmilonkhanofc-hub/DEADSHOT-AI.
- Baseline commit: a2169ad045abed2c5130b9c620723e9fe9109f90.
- Recursive baseline tree: 407 tracked blobs.
- The connected legacy source candidate is forworkext-web/DEADSHOT-AI at immutable commit df69b2742f040d72786ca54f7a0d3323bfca9878. It is a provenance/reference source, not the current integration target.
- No blind whole-repository copy is approved. Each migrated file needs original path/revision, target path, change summary, author/copyright provenance, licence/notice, dependency and removal/rollback record.
- The legacy source commit contains a Whisper MIT text notice, Sherpa-ONNX Apache-2.0 text notice and a historical app visual-identity JSON asset. The target branch contains third-party audio notices for Whisper, Sherpa-ONNX and tessdata-fast; it does not currently contain the historical visual-identity JSON asset.
- A previous legacy README's license notices do not license the complete DEADSHOT application or every legacy source file.

## 2. Baseline source inventory

| Area | Count | Interpretation |
|---|---:|---|
| All tracked blobs | 407 | Exact main baseline tree |
| Production Kotlin | 223 | Android app/domain/data/runtime code |
| JVM Kotlin tests | 114 | Unit/contract tests |
| Android instrumentation Kotlin | 13 | Real Android framework/Compose tests |
| Markdown docs under docs/ | 23 | Architecture, status, policies and audit |
| Python helper/CI files | 4 | Model asset and audio keyword generation/validation |
| Native C/C++/header files | 2 | JNI inference boundary sources |
| Android application modules | 1 | Modular monolith foundation; not multiple independent apps |

The inventory count is from the recursive Git tree at the exact baseline SHA. It is a file count, not a capability-completion metric.

## 3. Build and toolchain

| Component | Baseline |
|---|---|
| Android Gradle Plugin | 9.4.0 |
| Gradle wrapper | 9.6.0; distribution SHA-256 pinned in gradle-wrapper.properties |
| Kotlin Compose plugin | 2.2.10 |
| KSP | 2.2.10-2.0.2 |
| CycloneDX Gradle plugin | 3.6.1 |
| JDK / Java bytecode | 17 |
| Android compile SDK | 37 |
| Android target SDK | 36 |
| Android minimum SDK | 30 (Android 11) |
| NDK | 29.0.13113456 |
| CMake | 3.31.6 |
| Native CI ABIs | arm64-v8a and x86_64 (x86_64 for emulator) |
| Production default ABI | arm64-v8a |
| Namespace/application ID | com.deadshot.ai |
| Current app version | 0.1.0-foundation / versionCode 1 |

Gradle direct dependencies declared in app/build.gradle.kts:

- AndroidX core-ktx 1.17.0.
- AndroidX Activity Compose 1.12.0.
- Compose BOM 2026.09.00 with Compose UI, Foundation, Material3, extended icons and tooling.
- AndroidX Lifecycle 2.11.0 (runtime, Compose, ViewModel).
- Google Play Services Auth 22.0.0.
- WorkManager KTX 2.12.0.
- Room runtime/ktx/compiler 2.8.5.
- Kotlin coroutines Android/test 1.10.2.
- sherpa-onnx Android 1.13.5; the declared module excludes sherpa-onnx-jvm.
- Tesseract4Android 4.9.0.
- Apache Commons Compress 1.27.1.
- org.json 20250517.
- JUnit 4.13.2.
- AndroidX Compose UI instrumentation test, AndroidX test JUnit 1.3.0, runner/rules 1.7.0.

Plugin repositories are Google, Maven Central and Gradle Plugin Portal. Dependency repositories are Google, Maven Central and JitPack. Repository mode is FAIL_ON_PROJECT_REPOS.

Observed dependency-control gap: the audited tree did not contain Gradle dependency locking files, a version catalog or Gradle dependency verification metadata. Direct dependencies and Gradle distribution are version-pinned, but the complete resolved transitive graph is not shown as locked/verified by this source inventory. Generate and review the exact resolved graph/SBOM in CI; do not describe all transitive dependencies as locked until lock/verification metadata exists.

## 4. Native and model assets

- Native sources found: app/src/main/cpp/CMakeLists.txt, ai_chat.cpp and logging.h.
- The build downloads/checks out a pinned external llama.cpp source revision in CI; it is not the same as claiming all upstream native source is vendored.
- CI generates local model metadata/manifests without bundling GGUF model weights.
- Local model installer targets Qwen2.5-1.5B-Instruct GGUF; local inference is text-only.
- Audio model weights are owner-installed on demand to app-private storage; the AudioModelPackInstaller uses pinned size/hash metadata. Weights are not bundled in the audited target source.
- Tesseract OCR language packs are downloaded on demand; license and data-pack provenance are separately required.
- The target app asset tree contains knowledge catalogue/schema/runtime JSON and a licenses folder. It does not contain a verified factual knowledge-document corpus.
- Knowledge manifest/catalogue lists ten modules; all baseline module entries are planned and KnowledgeEngine verifiedDocumentCount is zero. This is catalogue metadata only, not an active RAG corpus.
- No general-purpose AI image-generation or image-editing provider adapter or local image-generation model was found.

## 5. License and notice findings

- No root project LICENSE, LICENCE, COPYING or NOTICE file exists at the audited baseline.
- app/src/main/assets/licenses includes OPENAI-WHISPER-MIT-LICENSE.txt, SHERPA-ONNX-APACHE-2.0-LICENSE.txt, TESSDATA_FAST-APACHE-2.0-LICENSE.txt and README.md.
- README describes only selected third-party audio runtime/model notices; it expressly does not relicense model weights or other third-party material.
- No complete repository-wide copyright/provenance and licence register was found in the audited tree.
- Release must remain blocked until project licence/ownership/distribution terms are explicitly decided by the owner and all bundled/downloaded third-party components, model packs, voices, fonts and media are inventoried with version, source, hash, license, restrictions and notices.
- Do not add a permissive root licence or infer that the whole project is MIT/Apache because two audio dependencies have those licenses.

## 6. Android platform permission surface

Main manifest currently requests INTERNET, ACCESS_NETWORK_STATE, RECORD_AUDIO, WAKE_LOCK, POST_NOTIFICATIONS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPHONE and FOREGROUND_SERVICE_MEDIA_PROJECTION. It declares a non-exported microphone foreground service, a non-exported MediaProjection foreground service and the protected AccessibilityService.

The audited manifest did not show:
- NotificationListenerService implementation and BIND_NOTIFICATION_LISTENER_SERVICE declaration.
- Android SEND/VIEW share-sheet intent filters for a personal knowledge inbox.
- Calendar/Contacts/Drive broad scopes.
Those absent entries are feature gaps, not accidental permissions to add. Add each special permission only with a concrete user journey, minimal scope, explanatory consent, revocation behavior and negative tests.

## 7. Secrets and release signing

- API key storage is handled by the Android Keystore-backed ApiKeyVault.
- Release signing reads DEADSHOT_RELEASE_KEYSTORE_FILE, DEADSHOT_RELEASE_STORE_PASSWORD, DEADSHOT_RELEASE_KEY_ALIAS and DEADSHOT_RELEASE_KEY_PASSWORD from the process environment.
- The build intentionally fails release tasks if any signing input is missing or the keystore is absent.
- No production keystore/password is committed. Release signing remains an owner-supplied external dependency; do not create or invent production signing credentials.
- No secret may appear in source, prompts, logs, crash reports, issue text, CI artifacts or scope documents.

## 8. Phase 0 closure requirements from this inventory

1. Complete per-file legacy-to-target provenance and license mapping for every migrated source file; identify the owner of any unlicensed/proprietary source.
2. Decide project-level license/distribution terms explicitly; audit every runtime dependency and downloaded model/voice/OCR/font/media pack.
3. Produce the exact resolved dependency graph and CycloneDX SBOM for the exact release SHA; review vulnerabilities and license compatibility.
4. Verify Android manifest special permissions against actual UI flows, including notification listener and share-sheet scope only when the relevant capability is implemented.
5. Confirm native model, OCR and audio pack source/hash/size/license/rollback rules without bundling owner-install-only weights in APK.
6. Bind all findings and approvals to the exact source SHA and a named reviewer.

**Status:** SOURCE INVENTORY DOCUMENTED — Phase 0 remains IN_PROGRESS until independent review, owner decisions, full provenance/legal register, provider review, physical device readings and architecture approvals are recorded.
