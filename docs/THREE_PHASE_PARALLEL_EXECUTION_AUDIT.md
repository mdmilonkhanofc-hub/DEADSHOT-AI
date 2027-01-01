# DEADSHOT AI — Three-Phase Parallel Execution Audit

**Branch:** `upgrade/android-phone-first-three-phase-2027-01`
**Audit date:** 2027-01-01
**Rule:** This report records source presence separately from verified acceptance. No source-only feature is treated as tested or release-ready.

## Repository state observed

- The canonical branch compares as 53 commits ahead and 0 behind the recorded PR #26 base `32bdaaaadc3fa2145bbfbd248e03400265b80be8`.
- The changed-file comparison includes Chat, Room, attachment storage, PDF extraction, Gemini multimodal/provider handling, voice lifecycle, CI and APK validation files.
- The branch's current compare result is newer than the previously reported 32-commit state. Any old commit count or old phase ledger must not be reused as current evidence.
- The current branch-head SHA must be resolved and used for CI evidence before acceptance; a previously reported SHA is not assumed to still be the head.

## Phase 1 — Core Intelligence, Full Client & Voice Recovery

### Implementation found
- Gemini SSE completion/error handling and typed provider failure classification.
- Regression tests for stream completion, incomplete EOF, provider errors and output budget.
- Chat repository persistence tests.
- Voice startup, ASR/KWS readiness, microphone lifecycle, cleanup and TTS cancellation changes.
- Unit tests for audio coordinator teardown and playback cancellation.
- Chat persistence and Room schema-v1-to-v2 migration test are now present.

### Remaining blockers
- Compile and execute all JVM and Android instrumentation tests on the exact branch head.
- Verify provider failure, timeout, retry, streaming, cancellation and persistence failure recovery.
- Verify real Android 11 text and voice round-trips with redacted logs.
- Confirm process-death, permission-revocation and TTS interruption behaviour on a physical device.

**Phase state: IMPLEMENTED IN PART; ACCEPTANCE BLOCKED.**

## Phase 2 — Multimodal Attachments, Documents/Media, MCP & Resources

### Implementation found
- Chat UI has a multi-document picker path and attachment rendering.
- Room schema version 2 adds `chat_attachments`, message relation and a v1-to-v2 migration.
- File-backed attachment store uses app-private storage, streaming import, cancellation checks, SHA-256 integrity and orphan reconciliation.
- PDF extraction exists as sequential page rendering with on-device OCR and heap-aware bitmap/output budgets.
- Gemini request source accepts multiple `ModelMedia` values and checks provider media capability and serialization memory budget.
- Attachment storage and migration instrumentation test sources are present.
- Existing MCP gateway/registry and YouTube OAuth/API/publish components are already wired in the application container; these must be audited and tested rather than duplicated.

### Remaining blockers
- Run migration and attachment tests; test process restart, cancellation, low storage, corrupt files and orphan cleanup.
- Verify every advertised file format has a real parser/processor. Do not infer DOCX/XLSX/PPTX extraction from MIME acceptance alone.
- Verify images, scanned/text PDFs, audio and video processing paths and source references. A PDF OCR implementation alone does not establish general media intelligence.
- Verify attachment association is transactionally safe if an import fails part-way through a multi-file send.
- Verify the chat Plus tray exposes all intended Images/Videos/Audio/Documents choices; current source evidence shows a multi-document picker path, not proof of every planned media picker.
- Audit MCP OAuth scopes, per-tool permissions, destructive-action approval, revocation, timeout, audit logging and secret redaction.
- Verify YouTube scopes and connector operations using a configured test account; do not publish content without explicit owner approval.
- Complete Settings/Local Brain resource center and validate dynamic RAM/storage budgets on the target phone.

**Phase state: IMPLEMENTATION STARTED; ACCEPTANCE NOT VERIFIED.**

## Phase 3 — Security, Android Packaging, Performance & Release

### Implementation found
- CI workflow supports pushes to `upgrade/**`, manual dispatch, JVM tests, lint, API-30 emulator instrumentation, SBOM generation and artifact upload.
- CI config uses x86_64 for emulator verification and a separate ARM64-only phone APK build.
- APK validator checks the expected native ABI and rejects known desktop runtime/resource markers.
- Release Gradle tasks require externally supplied signing environment variables and enforce ARM64-only release ABI configuration.

### Remaining blockers
- Execute CI on the exact current branch head and resolve all failures.
- Inspect the actual produced APK (not just Gradle settings) for ARM64-only native libraries and desktop-only resources.
- Complete permission/exported-component, URI/file-provider, WebView, TLS, backup, logging, OAuth and MCP authority security review.
- Complete dependency vulnerability and licence review; verify SBOM completeness.
- Profile install size, cold start, RAM, thermal/battery, first-token latency, audio latency and attachment processing on the target device.
- Exercise network loss, provider throttling, corrupted model packs, low storage, process death and permission revocation.
- Obtain and configure the user's release keystore securely before claiming a production-signed APK. No keystore is assumed.
- Publish exact-release SHA-256, build/test reports, SBOM, security report, release notes and known-issues list.

**Phase state: PACKAGING/CI GUARDRAILS IMPLEMENTED IN PART; SECURITY, PERFORMANCE AND RELEASE ACCEPTANCE BLOCKED.**

## Execution decision

All three phases are active in parallel at the implementation/audit level. Phase dependencies remain enforced:
- Phase 1 Chat/persistence contracts are the source of truth for Phase 2 attachment integration.
- Phase 2 attachment and connector implementations must expose testable security boundaries for Phase 3.
- Phase 3 packaging and security checks can be improved while Phases 1 and 2 are being implemented.
- Do not merge to `main` or open the consolidated PR until all three acceptance gates have exact-commit evidence.

## Evidence limitations

This audit is based on repository source and test files. It does not claim that Gradle compilation, JVM tests, Android instrumentation, emulator CI, physical-device testing, YouTube account operations, or production signing succeeded.
