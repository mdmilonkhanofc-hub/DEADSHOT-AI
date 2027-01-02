# Source Inventory — 31 December 2026

**Canonical repository:** mdmilonkhanofc-hub/DEADSHOT-AI  
**Exact audited baseline:** `main` / `a2169ad045abed2c5130b9c620723e9fe9109f90`  
**Audit type:** recursive Git tree, dependency/build-file and selected source inventory. This is not an APK binary audit.

## Repository tree

The recursive Git tree at the exact baseline contains 503 tree entries: 96 directories and 407 tracked file blobs.

| Category | Count |
|---|---:|
| Production Kotlin under app/src/main/java | 223 |
| JVM test Kotlin | 114 |
| Android instrumentation Kotlin | 13 |
| Markdown under docs | 23 |
| Python CI/helper files | 4 |
| Native C/C++/header files | 2 |
| **Tracked blobs** | **407** |

One Android application module is defined. The tree has no root `LICENSE`, `LICENCE`, `COPYING` or `NOTICE` file. The project licence is therefore unresolved; do not invent an open-source licence or imply that the whole repository may be redistributed.

No model-weight files with extensions `.gguf`, `.onnx`, `.tflite`, `.pt`, `.pth` or model `.bin` payloads were found in the audited tree. Runtime model packs are expected to be acquired on demand and hash-verified; that does not establish their licence or availability until each pack's source and redistribution/usage terms are recorded.

## Build and runtime inventory

| Item | Exact source configuration |
|---|---|
| Android application module | `:app` |
| Android Gradle Plugin | 9.4.0 |
| Gradle wrapper | 9.6.0 |
| Kotlin / Compose plugin | 2.2.10 |
| KSP | 2.2.10-2.0.2 |
| JDK | 17 |
| compileSdk | 37 |
| targetSdk | 36 |
| minSdk | 30 / Android 11 |
| NDK | 29.0.13113456 |
| CMake | 3.31.6 |
| Default native ABI | arm64-v8a |
| CycloneDX Gradle plugin | 3.6.1 |

Direct dependencies read from `app/build.gradle.kts`:

- AndroidX Core KTX 1.17.0; Activity Compose 1.12.0.
- Compose BOM 2026.09.00 with UI, Foundation, Material 3, Material Icons Extended and UI tooling.
- Lifecycle runtime/ViewModel 2.11.0.
- Google Play Services Auth 22.0.0 for Google authorization used by the YouTube workflow.
- WorkManager KTX 2.12.0.
- Room runtime/KT​X/compiler 2.8.5.
- Kotlin Coroutines Android/Test 1.10.2.
- Sherpa-ONNX 1.13.5; Tesseract4Android 4.9.0.
- Apache Commons Compress 1.27.1; org.json 20250517.
- JUnit 4.13.2; AndroidX Test Ext JUnit 1.3.0; AndroidX Test Runner 1.7.0; Compose UI test.

This list records direct Gradle declarations only. It is not the resolved transitive dependency graph. The CycloneDX aggregate SBOM, vulnerability scan and licence review must run on the frozen release commit.

## Source provenance and third-party licence notes

The professional skill catalog has a legacy source reference:
- Legacy repository: `forworkext-web/DEADSHOT-AI`.
- Pinned source commit: `df69b2742f040d72786ca54f7a0d3323bfca9878`.
- Referenced file: `app/src/main/java/com/deadshot/ai/core/skills/ProfessionalSkillCatalog.kt`.

The legacy repository tree at that pinned commit contains 579 tree entries and 446 tracked blobs. It also has no root `LICENSE`, `LICENCE`, `COPYING` or `NOTICE` file. Its audio assets include explicit Whisper MIT and Sherpa-ONNX Apache-2.0 licence text files:
- `app/src/main/assets/licenses/OPENAI-WHISPER-MIT-LICENSE.txt`
- `app/src/main/assets/licenses/SHERPA-ONNX-APACHE-2.0-LICENSE.txt`

Those notices apply only to the identified components, not to the whole legacy repository, model weights, voice packs, data sets, fonts or media. The target repository's own root licence remains unresolved. Any migrated source, third-party code or data must be traced to its exact revision and licence before use or redistribution.

## Core source subsystems observed

The target source contains dedicated packages for:
- `core/brain`: MasterBrain, ModelRouter, provider groups, conversation context, parallel coordinator and task orchestrator.
- `core/providers`: Gemini, Groq, Local Brain and provider configuration/adapters.
- `core/memory` and `core/knowledge`: encrypted memory/context and knowledge components.
- `core/capability`, `core/skills`, `core/mission`, `core/workflow`: capability registry, skill execution, mission and workflow infrastructure.
- `core/agent`, `core/board`: Personal Agents and Boardroom.
- `core/motion`: shared motion state/event architecture.
- `core/audio`: audio capture, offline ASR/VAD/wake-word and speech output components.
- `core/mcp`, `core/github`, `core/browser`, `core/device`: connectors and device/browser adapters.
- `core/documents`, `core/media`, `core/research`, `core/scheduling`: document, media, research and scheduling subsystems.
- `core/security`, `core/network`, `core/data`: security, network policy and persistence.

Source presence does not prove a production call site, live account access, target-device behavior, permission grant or verified postcondition.

## Known phase-closure items

- Current source has 6 Personal Agents, 51 mapped skill cards and 22 explicit core specialist role-to-skill bindings. ProfessionalSkillReadinessPolicy classifies 26 skills as integrated but not target-device verified, 14 as requiring owner-configured MCP connectors and 3 as model-assisted text-only authoring. These classifications do not establish that all 51 cards can independently perform external side effects.
- Fourteen profile capabilities require real owner-configured MCP endpoints/tools.
- MasterBrain parallel generation and independent-review methods exist but production invocation must be verified at product call sites.
- The Knowledge Engine had configuration/catalogue code but no verified bundled/licensed knowledge corpus.
- Office importer used an in-memory ByteArray path and 12 MiB compressed / 10 MiB expanded limits. A streaming path is being implemented on the Phase 0–9 closeout branch; it is not accepted until compile/tests and large-file verification pass.
- PDF text/OCR import remains unsupported; the UI must not pretend otherwise.
- General-purpose AI image generation/editing was not found in the audited target source.
- Infinix X6812 physical RAM variant, free memory, storage, OEM restrictions, thermal and battery measurements are not available from GitHub and remain an owner-device acceptance input.


## Closeout-branch implementation additions

- Document Studio now uses streamed ContentResolver input for DOCX/XLSX/CSV/TXT. The importer stages selected OOXML parts in app-private temporary storage, validates ZIP paths/duplicates, checks actual available storage plus reserve, uses secure SAX parsing with DTD/external entities disabled, supports cancellation/cleanup, and has tests for archives over the former 12 MiB ceiling. Output editor memory/row/cell budgets remain separate from upload bytes. PDF extraction remains unsupported.
- CommandDrivenWorkflowExecutor now contains explicit owner-chat routes to MasterBrain parallel generation and independent review. Normal chat and scoped Personal Agent runs do not fan out. Independent results require distinct successful provider slot IDs and remain advisory, not external fact-checking.
- Android Device Operator now opens the system Dialer or SMS Composer only after explicit owner approval; it never directly places a call or sends an SMS.
## Acceptance status

This inventory contributes to Phase 0 source truth and provenance review. It does not accept Phase 0 or any later phase. The phase ledger requires exact-commit evidence URI, reviewer and timestamp for every acceptance check.
