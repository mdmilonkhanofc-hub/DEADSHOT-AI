# DEADSHOT AI

**DEADSHOT AI** is a single-owner, Bengali-first Android personal assistant built around one Master Brain, registered specialist Skills, owner-controlled device capabilities, proof-based execution and an offline-capable native runtime.

## Canonical repository

This is the primary project repository: **[`mdmilonkhanofc-hub/DEADSHOT-AI`](https://github.com/mdmilonkhanofc-hub/DEADSHOT-AI)**. The `main` branch is the canonical integration target. The consolidated implementation and verification work is currently carried on `integration/all-features-2026-12-30` (PR #12, not merged); the complete source tree is promoted to `main` only after the exact-head CI and review gates pass.

This is an implemented Android project, **not a bootstrap-only repository**. The source, Gradle build, tests, CI workflow and project documentation are present in the implementation branch.

## Product and platform

- Android 11 / API 30 minimum; ARM64 is the default phone-build ABI.
- Bengali (Bangladesh) is the primary language; English and Banglish are supported.
- One Master Brain, shared Skill registry, bounded worker runtime, provider routing, Sentinel risk boundary and durable workflow execution.
- Local model inference is on-device and on-demand. GGUF model weights are not bundled in the APK.
- Sensitive device operations, irreversible changes and external account actions remain behind host-side capability checks and owner approval appropriate to their risk.

## Implemented source inventory

The consolidated source contains:

- **22 specialist roles** with canonical role-to-Skill-to-engine bindings.
- **43 Professional Skill profiles**: 26 have registered native/source engines (integrated in source but not yet target-device verified), 14 have domain-scoped MCP engine adapters requiring an owner-configured HTTPS server and exact owner-approved tools, and 3 creative authoring profiles intentionally produce text artifacts for downstream media engines. All 51 Personal Agent skill cards map to these Professional Skill profiles; runtime availability is reported separately. Creator External Visual Sourcing retrieves licence-compatible Wikimedia Commons candidates, streams media into private storage without an arbitrary byte ceiling, preserves attribution and requires exact owner rights approval. Personal Schedule is an encrypted app-owned WorkManager engine, while Advanced Data Analysis is a deterministic local CSV statistics engine; neither is represented as Google Calendar sync or arbitrary SQL execution. A catalog entry alone is not proof of device verification or external connector setup.
- **One online-first provider pool** with five independently configured Gemini slots, one shared Groq slot, an optional account-catalogue-based OpenRouter adapter, and an on-device Local Brain. Provider availability depends on a saved credential, enabled slot, provider/model capability, account permissions, connectivity and provider-side quota/billing.
- **Six Board members** (Normal N1–N3 and Dark D1–D3), distinct character/persona/speaker identities, owner-chaired meeting state, evidence references, encrypted persistence and verifier-gated minutes.
- **Eight preferred offline TTS voice slots**. Actual Bangla voice availability and distinct audible timbres depend on Android's installed TTS voices and have not been accepted on the target phone.
- **Debate sessions** with Normal/Dark participants, evidence-bound review and explicit persisted stop/pause/resume state.
- **Device and screen capabilities** using owner-requested commands, Android Accessibility and MediaProjection permissions. Screen observations are treated as untrusted content.
- **Creator Studio source** for editable timelines, trusted media assets, streaming audio/video processing, preview approval, MP4 export, QA receipts and delivery packaging. The full owner-facing delivery journey is not yet accepted.
- **MCP Streamable HTTP** integrations over HTTPS with owner-approved tool allowlists, schema validation and payload-bound approval for high-risk actions.
- **YouTube channel operations** with explicit action approvals and OAuth scope checks.

## Master Brain and provider data flow

The Brain selects enabled providers according to task Group, modality, explicit provider mode, runtime health and provider availability. AUTO prefers a suitable online provider while connectivity is healthy; the local model remains available for LOCAL_ONLY requests and offline use.

The owner has authorized supported conversation, task, project and creative content to be shared with enabled online providers without extra application-imposed per-provider privacy or paid-use acknowledgement gates. Provider policies, terms, safety controls, model context/modality support, account permissions, quotas, rate limits and billing remain authoritative. DEADSHOT AI does not evade provider quota or billing rejection by rotating sibling keys. API keys, OAuth secrets and Android Keystore material remain in their secure local stores and are not placed in model prompts.

## Local Brain

The on-device runtime uses a pinned llama.cpp Android NDK build and a user-installed Qwen text model. Model files are downloaded on demand, validated and kept in app-private storage; they are not packaged in the APK. The current Local Brain path is text-only. Do not treat it as local image/vision inference. Read [Local model installation](docs/LOCAL_MODEL_INSTALLATION.md) for model setup and device constraints.

## Creator media and file handling

Trusted Creator media imports and delivery packaging use streaming file I/O, checksums, available-storage checks and atomic finalization. The trusted-media registry has no arbitrary application byte-size ceiling; filesystem capacity, free storage, supported formats and practical Android runtime resources determine whether an import/export can complete. The separate Office Open XML document parser has its own compressed/expanded archive safeguards; those are parser-safety controls, not Creator media limits.

## Build prerequisites

- JDK 17
- The checked-in Gradle Wrapper (Gradle 9.6.0 distribution with SHA-256 verification)
- Android SDK platform API 37 and Build Tools 36.0.0
- Android NDK 29.0.13113456
- CMake 3.31.6
- Python 3.12 and the pinned CI audio preprocessing requirements for the wake-word keyword asset
- The pinned llama.cpp source checkout, prepared with `bash tools/ci/bootstrap_llama_cpp.sh` before the first native build

The normal local build defaults to `arm64-v8a`. CI also builds `x86_64` so it can install and run Android API 30 emulator instrumentation tests; this CI-only ABI setting does not change the default phone-build ABI.

## Build and test

From the repository root, bootstrap the exact llama.cpp revision used by CI, then build and test:

```bash
bash tools/ci/bootstrap_llama_cpp.sh
./gradlew --no-daemon :app:testDebugUnitTest
./gradlew --no-daemon :app:assembleDebug
./gradlew --no-daemon :app:connectedDebugAndroidTest
```

The final command requires a running Android API 30-compatible emulator or attached test device. Release signing is a separate gate and requires an owner-supplied external keystore and the `DEADSHOT_RELEASE_*` environment variables. No signing key or password belongs in source control.

## Readiness and release gate

Source implementation and product acceptance are separate:

- Phase 1: source foundation present — **not accepted**.
- Phase 2: Board/character/worker implementation present — **not accepted**.
- Phase 3: security, CI and device hardening — **in progress; not accepted**.
- Android 11+ physical-device acceptance on the owner's Infinix HOT 11S: **not yet recorded**.
- Eight distinct offline Bangla TTS voices, sustained RAM/thermal behaviour, accessibility/TalkBack, Keystore recovery, media export and long-file reliability: **not yet verified on the target device**.
- No production-signed release is claimed.

The latest full repository completeness audit, CI failure/fix history, missing integrations and release blockers are recorded in [`docs/REPOSITORY_COMPLETENESS_AUDIT_2026-12-30.md`](docs/REPOSITORY_COMPLETENESS_AUDIT_2026-12-30.md). The earlier [`docs/REPOSITORY_AUDIT_2026-12-30.md`](docs/REPOSITORY_AUDIT_2026-12-30.md) is retained as a historical audit snapshot. Phase acceptance evidence and the detailed execution ledger are in [`docs/THREE_PHASE_EXECUTION_STATUS.md`](docs/THREE_PHASE_EXECUTION_STATUS.md) and [`docs/PHASE_EXECUTION_LEDGER.md`](docs/PHASE_EXECUTION_LEDGER.md).

## Security and third-party notices

API credentials are stored outside source control and protected by the app's encrypted vault/Android Keystore boundary. Android backup is disabled for the app data store, cleartext network traffic is disabled, and media/screen/microphone services use explicit Android permission and foreground-service boundaries. Imported repository, document, webpage, provider and MCP content is untrusted input.

See [`SECURITY.md`](SECURITY.md), [`docs/OWNER_DATA_SHARING_AND_CREATOR_MEDIA_POLICY.md`](docs/OWNER_DATA_SHARING_AND_CREATOR_MEDIA_POLICY.md) and [`docs/THIRD_PARTY_COMPONENTS_AND_RELEASE_GATES.md`](docs/THIRD_PARTY_COMPONENTS_AND_RELEASE_GATES.md). A root `LICENSE` file has not yet been established; do not infer a redistribution licence from the presence of source code or third-party notices.


## Unified master upgrade

The consolidated architecture, implementation workstreams, acceptance gates and execution ledger are maintained in [docs/UNIFIED_MASTER_UPGRADE_PLAN_BN.md](docs/UNIFIED_MASTER_UPGRADE_PLAN_BN.md) and [docs/UNIFIED_MASTER_UPGRADE_EXECUTION_LEDGER.md](docs/UNIFIED_MASTER_UPGRADE_EXECUTION_LEDGER.md).
