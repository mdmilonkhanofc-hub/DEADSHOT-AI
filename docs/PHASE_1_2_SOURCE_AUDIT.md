# Phase 1–2 Source Audit Findings

> **Historical baseline snapshot — superseded.** This document records the early PR #26 source state. Its Room-v1, single-image, missing-attachment-tray and PDF-disabled observations are not current branch facts. Use `docs/THREE_PHASE_PARALLEL_EXECUTION_AUDIT.md` and `docs/PHASE_1_CHAT_VOICE_STATUS.md` for the current implementation/status. Do not use this file as a current completion checklist.

Audit date: 2027-01-01  
Audited ref: `upgrade/android-phone-first-three-phase-2027-01` at baseline `32bdaaaadc3fa2145bbfbd248e03400265b80be8`.

This is a source-level audit, not a runtime test report.

## Confirmed implementation already present

- Jetpack Compose Chat screen with a text composer, send/stop control, voice-mode control and observable streaming state.
- Gemini provider has a streaming request path and currently accepts one optional image in `ModelRequest`.
- Offline audio factory composes wake-word, optional Silero VAD, offline ASR and command transcription components, with explicit model verification before session creation.
- Office document import is file-backed through Android `ContentResolver`, with cancellation passed into the import engine.
- Android Gradle defaults ABI selection to `arm64-v8a`; CI deliberately adds `x86_64` for emulator instrumentation.
- Room database and existing chat persistence are present.

## Verified gaps requiring implementation

1. **Chat attachment tray:** The inspected Chat composer has voice, text and send/stop controls; no Chat Plus attachment tray or multi-attachment preview/queue was found in the composer.
2. **Attachment persistence:** Inspected Room schema is version 1 and has no attachment entity or message-to-attachment relation. Add a migration; do not store file bytes in Room.
3. **Multimodal request contract:** Inspected `ModelRequest` and Gemini request construction support one optional image, not a general list of images/documents/audio/video parts. Add capability-aware attachment references and provider-specific conversion without reading entire large files into heap.
4. **PDF import:** `OfficeArtifactImportEngine` explicitly throws `UnsupportedOperationException` for PDF import. PDF export exists; PDF import must not be advertised until a real text/OCR processor is implemented and tested.
5. **Video/audio/document analysis:** Existing isolated media/Office functions do not by themselves prove end-to-end Chat attachment analysis. Add the orchestration path, provenance metadata, progress, cancellation, retry and lifecycle handling.
6. **Runtime voice issue:** The source contains a voice pipeline, but source inspection cannot determine why the user's phone fails to activate wake word or speak. Device logs and a physical-device run are required to isolate model, permission, foreground-service, audio-focus, ASR or TTS failure.
7. **Desktop payload:** No tracked Windows/macOS executable or native-library payload was found in the audited Git tree. The Gradle ABI configuration is Android-specific. Final APK still needs an archive-level ABI/resource audit after build; source-tree absence is not proof of APK contents.
8. **PR candidate scope:** PR #26 removes three large UI files (`BoardRoomPanel.kt`, `PersonalAgentCenterScreen.kt`, `PersonalAgentScreens.kt`) while documenting that Board Room/Personal Agent are backend-only. This is intentional only if all backend command paths and tests remain covered. Review those deletions against product requirements before final PR acceptance.

## Required next implementation order

1. Stabilise Phase 1 Chat send/stream/cancel/history and voice runtime diagnostics.
2. Define attachment domain contract and Room v2 migration with repository tests.
3. Add app-private streaming storage and file metadata lifecycle.
4. Add per-format processors and capability-aware multimodal routing; PDF requires licensed/verified parser plus OCR fallback.
5. Add MCP directory/authorization and settings integration after auditing existing gateway and YouTube OAuth code.
6. Add CI tasks for ARM64 final APK inspection and x86_64 emulator-only variant, then device validation.

## Evidence limitations

- The CI success cited in the execution plan belongs to PR #26 head, not to this branch's new documentation commit.
- No new Android build or tests have been run on this branch yet.
- No physical-device test has been performed in this session.
- No release keystore was supplied; no production-signed release can be claimed.
