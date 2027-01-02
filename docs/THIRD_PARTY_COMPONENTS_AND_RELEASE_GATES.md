# Third-party components, SBOM and release gates

**Working branch:** `work/phase-3-hardening`  
**Status:** inventory recorded; resolved SBOM and binary/release acceptance pending  
**Application module:** `:app`

## Dependency inventory

Versions below are pinned directly in `app/build.gradle.kts`. The generated CycloneDX aggregate SBOM is the authoritative record of the resolved direct and transitive graph for the exact build; the source list alone is not a substitute for that generated artifact.

| Component | Pinned version | Use | Licence/provenance status |
|---|---:|---|---|
| AndroidX Core KTX | 1.17.0 | Android platform extensions | Confirm against resolved POM/metadata in the SBOM review |
| AndroidX Activity Compose | 1.12.0 | Activity/Compose integration | Confirm against resolved POM/metadata in the SBOM review |
| Compose BOM / UI / Foundation / Material 3 / Material Icons | 2026.09.00 BOM | UI toolkit | Confirm each resolved component and licence from the aggregate SBOM |
| AndroidX Lifecycle runtime/viewmodel | 2.11.0 | Lifecycle and ViewModel | Confirm against resolved POM/metadata |
| Google Play services Auth | 22.0.0 | Google Identity authorization client used for YouTube OAuth | Review Google SDK terms and service-specific use restrictions; do not assume Apache licensing |
| AndroidX Work Runtime KTX | 2.12.0 | OS-managed scheduled work | Confirm against resolved POM/metadata |
| AndroidX Room runtime / KTX / compiler | 2.8.5 | Local persistence infrastructure | Confirm against resolved POM/metadata |
| Kotlinx Coroutines Android / Test | 1.10.2 | Structured concurrency and tests | Confirm against resolved POM/metadata |
| Sherpa-ONNX Android runtime | 1.13.5 | Offline ASR/TTS/audio runtime | Apache-2.0 notice is included under `app/src/main/assets/licenses`; verify the exact packaged artifact's notice |
| ONNX Runtime Android | 1.32.0 | Optional on-device multilingual-e5-small semantic embedding inference | MIT; model weights are separately downloaded from the model publisher and hash-pinned |
| SentencePiece4J | 1.0.2 | Pure-Java multilingual SentencePiece tokenizer for local E5 inference | Apache-2.0; source and version are pinned in Gradle |
| Tesseract4Android | 4.9.0 | On-demand OCR runtime | Exact packaged-artifact licence review remains required |
| Apache Commons Compress | 1.27.1 | Bounded model archive extraction | Confirm Apache-2.0 metadata against resolved POM |
| org.json | 20250517 | JSON parsing/serialization | Review the exact JSON licence notice before distribution |
| JUnit | 4.13.2 | JVM tests | Confirm test-only dependency licence |
| Compose UI test / AndroidX test runner / JUnit extension | versions pinned in Gradle | Instrumentation and UI tests | Confirm test-only dependency licences |

## Model, voice and media provenance

- Model weights are not bundled in the APK. Audio/model packs and the optional multilingual-e5-small ONNX embedding model are installed only on owner request, into app-private storage, and must pass pinned revision/size/SHA-256 validation before becoming available.
- The repository retains Whisper-related MIT, Sherpa-ONNX Apache-2.0 and Tesseract fast-data Apache-2.0 notice files. A notice file does not grant rights to model weights, datasets, voices, fonts or other separately distributed material.
- Before enabling any future model, voice, font or media asset, record the canonical source, immutable revision, cryptographic hash, licence and use restrictions, redistribution status, attribution obligation, and rollback/removal procedure.
- Google/YouTube use remains subject to the user's Google authorization and applicable API/service terms. Access tokens remain in memory; no client secret or refresh token is committed to this repository.

## SBOM generation

The root build applies the pinned CycloneDX Gradle plugin `org.cyclonedx.bom:3.6.1`. The final manual-only Android workflow runs:

```sh
./gradlew --no-daemon cyclonedxBom
```

Expected outputs from the plugin's default configuration:

- `build/reports/cyclonedx/bom.json` — aggregate dependency SBOM.
- `build/reports/cyclonedx/bom.xml` — aggregate dependency SBOM.
- `app/build/reports/cyclonedx-direct/bom.json` — Android module direct SBOM.

The workflow stores these files with the APK and a SHA-256 checksum manifest. The SBOM is generated only when the final consolidated workflow is run; no SBOM artifact is claimed before that run.

## Release signing and artifact integrity

Release signing is configured to read only these environment variables, supplied by the release operator in a secure build environment:

- `DEADSHOT_RELEASE_KEYSTORE_FILE`
- `DEADSHOT_RELEASE_STORE_PASSWORD`
- `DEADSHOT_RELEASE_KEY_ALIAS`
- `DEADSHOT_RELEASE_KEY_PASSWORD`

The release validation task fails before signing when any value is absent or the keystore file does not exist. Keystore files, passwords, aliases and API secrets must never be committed. The current release build intentionally keeps minification disabled pending a release-specific keep-rule review.

The final workflow calculates SHA-256 checksums for the debug APK and SBOM outputs. A release build needs a separate signed-artifact hash, signature verification, install/upgrade test and owner handover record. A debug APK hash is not evidence for a release APK.

## Migration, rollback and owner acceptance

- Board Meeting persistence currently supports schema v4 reads of v2/v3 data with legacy evidence markers treated as untrusted. This is source-level migration logic, not a device-tested upgrade/rollback result.
- Android app backup is disabled. Release upgrade must validate the app's supported migration path; rollback procedures must not imply that a downgrade can read a newer encrypted schema unless that exact downgrade has been tested.
- Keystore key loss is intentionally fail-closed. Recovery requires a documented owner-facing export/recovery path; the app must not replace the missing key and overwrite ciphertext.
- Final release cannot be accepted until exact-commit tests/build/instrumentation, dependency/licence review, signed artifact/checksum, migration/rollback evidence and Android 11/API 30 physical-device acceptance are recorded.

## Current release blockers

1. Phase 1 and Phase 2 remain NOT ACCEPTED; accepted phases remain 0/3.
2. JVM tests, Gradle compile, debug APK assembly and Android instrumentation have not been run on this Phase 3 head.
3. Android 11/API 30 owner-phone acceptance, voice inventory, Keystore hardware properties, process-death recovery, performance and accessibility evidence are not available.
4. Resolved SBOM generation and licence review are configured but not yet executed/reviewed.
5. Release keystore and credentials are owner-controlled external inputs and have not been supplied to this repository.
6. Release APK signature, install/upgrade and rollback evidence do not exist yet.

No release-ready or device-verified claim is made by this inventory.


## Owner direction and latest source update — 30 Dec 2026

The owner authorized normal conversation, personal/confidential task context, selected project/workflow data and supported creative assets to be shared with enabled online providers without application-imposed per-provider privacy or paid-use acknowledgement gates. Provider safety policy, terms, API permission, context/modality limits, quotas, rate limits, billing and applicable law remain in force. Credential and encryption secrets remain in the local secure vault and are never sent as prompt context.

On the separate online Brain branch, fixed app-side limits on MasterBrain prompts (24,000 chars), specialist responses (20,000 chars), Skill instructions (16,000 chars), parallel DAG size (12 tasks) and dependency output/context (16,000/48,000 chars) have been removed. Provider response buffering and image admission now use runtime Android heap headroom rather than fixed response/image-size constants. Provider/Skill concurrency back-pressure remains to protect device resources.

On this Phase 3 branch, Creator trusted-media import no longer has a 512 MiB default cap and delivery ZIP creation no longer has an 8 GiB cap or 200,000-character metadata cap. Both paths stream through fixed-size buffers, check available storage, verify data integrity and atomically finalize. Regression test source was added but not run.

Office Open XML document import remains a separate parser with 12 MB compressed and 10 MB expanded limits; it requires a streaming parser redesign before those limits can be removed safely. Timeline/history/encrypted metadata limits are control-plane constraints, not media file-size caps.

**Current gate:** accepted phases remain 0/3. The Phase 1–2 closeout, Phase 3 hardening and online Brain/provider work are still in separate draft PRs. No exact-head JVM test, Gradle build, APK assembly, instrumentation, independent review or Android 11+ physical-device acceptance has been completed. GitHub Actions remains manual-only and locked; no run was dispatched.
