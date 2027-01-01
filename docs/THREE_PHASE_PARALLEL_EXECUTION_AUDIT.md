# DEADSHOT AI — Three-Phase Parallel Execution Audit

**Branch:** `upgrade/android-phone-first-three-phase-2027-01`
**Audit date:** 2027-01-01
**Baseline:** PR #26 head `32bdaaaadc3fa2145bbfbd248e03400265b80be8`
**Rule:** This report records source presence separately from verified acceptance. No source-only feature is treated as tested or release-ready.

## Repository state observed

- The canonical branch is based on the reviewed PR #26 head and remains ahead of that base with no commits behind it at the latest comparison.
- The changed-file comparison includes Chat, Room, attachment storage, PDF/Office extraction, Gemini multimodal/provider handling, voice lifecycle, MCP/YouTube, CI and APK validation files.
- Existing CI green evidence from PR #26 applies only to that older commit. The current branch head requires its own complete workflow result.

## Phase 1 — Core Intelligence, Full Client & Voice Recovery

### Implementation found
- Gemini SSE completion/error handling and typed provider failure classification.
- Regression tests for stream completion, incomplete EOF, provider errors and output budget.
- An atomic Chat send admission gate with concurrent-call test; gate is shared with approval, rejection and interrupted-workflow review actions and released through Job completion callbacks.
- A text-only Retry control for a failed request; attachment retry is intentionally not enabled yet.
- Chat repository tests cover user/assistant persistence, chronological history, complete model history and persistence after database close/reopen.
- Voice startup, ASR/KWS readiness, microphone lifecycle, cleanup and TTS cancellation changes.
- Unit tests for audio coordinator teardown and playback cancellation.

### Remaining blockers
- Compile and execute all JVM and Android instrumentation tests on the exact branch head.
- Verify provider failure, timeout, retry, streaming, cancellation and persistence failure recovery.
- Verify real Android 11 text and voice round-trips with redacted logs.
- Confirm process-death, permission-revocation and TTS interruption behaviour on a physical device.

**Phase state: IMPLEMENTED IN PART; ACCEPTANCE BLOCKED.**

## Phase 2 — Multimodal Attachments, Documents/Media, MCP & Resources

### Implementation found
- Chat Plus tray has distinct Images, Videos, Audio and Documents pickers; selected URIs are collected into one chat attachment send.
- Room schema version 2 adds `chat_attachments`, message relation and a v1-to-v2 migration.
- File-backed attachment store uses app-private storage, streamed import, cancellation checks, SHA-256 integrity and orphan reconciliation.
- Multi-URI imports are now treated as one logical batch; rollback and message cleanup run in a `NonCancellable` section so cancellation cannot interrupt cleanup. A regression test exercises second-URI failure after the first blob has committed.
- Attachment storage preserves a dynamic minimum-free-space reserve (minimum 16 MiB or 0.1% of currently available storage, whichever is greater); policy tests verify the reserve boundary. Room close/reopen coverage verifies attachment metadata and private file bytes remain associated.
- PDF extraction uses sequential page rendering and on-device OCR with heap-aware bitmap/output budgets.
- The Office importer explicitly handles OOXML/CSV/TXT/Markdown only; the Chat attachment layer routes PDF to the dedicated on-device PDF extractor.
- DOCX/XLSX extraction is routed through the Office import engine; PPTX slide XML extraction was added with numeric slide ordering, bounded text output, duplicate/path validation and staging cleanup.
- The Office import path now receives coroutine cancellation state.
- Gemini request source accepts multiple `ModelMedia` values and checks provider media capability and serialization memory budget.
- Attachment storage and migration instrumentation test sources are present. Office tests cover DOCX, XLSX, PPTX ordering, ZIP path abuse, DTD/external entity rejection and cancellation cleanup.
- Existing MCP gateway/registry already provides owner allowlists, schema validation, risk classification, exact payload approvals, HTTPS-only transport, public DNS pinning, redirect blocking and encrypted metadata/credentials.
- MCP manager now rolls back the encrypted owner allowlist and vault credential together on update/remove failure; rollback disconnects the runtime and fails closed by disabling the server and removing the credential if restoration fails.
- Added tests cover exact MCP approval binding and injected MCP credential-rotation rollback.
- YouTube OAuth retains an already-authorized read-only session if an optional upload/manage/analytics scope upgrade fails or does not return the read scope.
- Existing Settings already exposes provider and Local Brain controls, live RAM/storage values, MCP settings and YouTube connector setup.

### Remaining blockers
- Execute migration, attachment rollback/reopen, corruption, orphan-cleanup and storage-budget tests on the exact branch head; verify cancellation during an active URI import on Android.
- Validate all advertised formats on real fixtures and target Android. Do not infer that MIME acceptance is equivalent to successful end-to-end provider interpretation.
- Verify video keyframe/audio-track analysis and audio transcription workflows; current source forwards supported media to capable cloud providers but does not establish a complete local media-intelligence pipeline.
- Verify attachment association is transactionally safe if an import fails part-way through a multi-file send.
- Audit MCP OAuth scopes, per-tool permissions, destructive-action approval, revocation, timeout, audit logging and secret redaction with live test servers.
- Verify YouTube scopes and connector operations using a configured test account; do not publish content without explicit owner approval.
- Complete remaining Settings/Local Brain resource controls and validate dynamic RAM/storage budgets on the target phone.

**Phase state: IMPLEMENTATION SUBSTANTIALLY STARTED; ACCEPTANCE NOT VERIFIED.**

## Phase 3 — Security, Android Packaging, Performance & Release

### Implementation found
- CI workflow supports pushes to `upgrade/**`, manual dispatch, JVM tests, lint, API-30 emulator instrumentation, SBOM generation and artifact upload.
- CI config uses x86_64 for emulator verification and a separate ARM64-only phone APK build.
- APK validator checks expected native ABI, rejects known desktop runtime/resource markers, duplicate ZIP entries, unsafe archive paths and malformed native-library paths.
- APK validator regression tests cover ARM64 acceptance and desktop, non-Android ABI, duplicate and path-traversal rejection.
- Release Gradle tasks require externally supplied signing environment variables and enforce ARM64-only release ABI configuration.
- Android API-key vault instrumentation now covers encrypted key round-trip/removal and concurrent provider-key writes.
- MCP approval, credential rotation and rollback tests add coverage for security-sensitive workflows.

### Remaining blockers
- Execute CI on the exact current branch head and resolve all failures.
- Inspect the actual produced APK for ARM64-only native libraries and desktop-only resources.
- Complete permission/exported-component, URI/file-provider, WebView, TLS, backup, logging, OAuth and MCP authority security review.
- Complete dependency vulnerability and licence review; verify SBOM completeness and run repository security scanning.
- Profile install size, cold start, RAM, thermal/battery, first-token latency, audio latency and attachment processing on the target device.
- Exercise network loss, provider throttling, corrupted model packs, low storage, process death and permission revocation.
- Obtain and configure the user's release keystore securely before claiming a production-signed APK. No keystore is assumed.
- Publish exact-release SHA-256, build/test reports, SBOM, security report, release notes and known-issues list.

**Phase state: PACKAGING/SECURITY GUARDRAILS IMPLEMENTED IN PART; SECURITY, PERFORMANCE AND RELEASE ACCEPTANCE BLOCKED.**

## Execution decision

All three phases continue in parallel at the implementation/audit level. Dependency order remains enforced:
- Phase 1 Chat/persistence contracts are the source of truth for Phase 2 attachment integration.
- Phase 2 attachment and connector implementations expose testable security boundaries for Phase 3.
- Phase 3 packaging, security and performance checks continue while Phases 1 and 2 are implemented.
- Do not merge to `main` or open the consolidated PR until all three acceptance gates have exact-commit evidence.

## Evidence limitations

This audit is based on repository source and test files. It does not claim that Gradle compilation, JVM tests, Android instrumentation, emulator CI, physical-device testing, YouTube account operations, security scanning, performance profiling or production signing succeeded.
