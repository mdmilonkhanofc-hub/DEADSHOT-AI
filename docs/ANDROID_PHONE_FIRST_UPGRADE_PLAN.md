# DEADSHOT AI — Android Phone-First Upgrade Plan

## Product scope

DEADSHOT AI is being upgraded first for the owner's Android phone. This is not a cross-platform desktop release. Keep the existing Kotlin/Android architecture and target the phone's Android runtime.

### Platform and packaging rules

- Primary device target: Android ARM64 (`arm64-v8a`).
- Minimum supported Android version remains API 30 unless device testing justifies a change.
- Do not package Windows, macOS, or other desktop-only executables, native libraries, model runtimes, or assets in the Android APK.
- Keep only Android-compatible assets and dependencies required by the phone.
- Keep x86_64 only in a separate emulator/test build if it remains useful; do not include it in the phone APK.
- Verify packaged APK contents and size after every packaging change. Do not remove a resource until dependency/runtime checks prove it is unused on Android.

## Upgrade workstreams

1. **Core chat and provider reliability**
   - Fix provider readiness versus real generation health.
   - Restore direct normal-chat routing without unnecessary workflow planning.
   - Verify Gemini generation, streaming, error reporting, cancellation and fallback.

2. **Voice pipeline**
   - Verify microphone permission and foreground service lifecycle.
   - Test wake-word, VAD, Whisper ASR, transcript delivery, response generation and TTS end to end.
   - Distinguish model downloaded, integrity-verified, loaded and actively working states.

3. **Chat attachment system**
   - Add an expandable plus-button attachment tray with Images, Videos, Audio and one Documents category.
   - Support multiple attachments, previews, removal, retry and progress.
   - Add durable attachment metadata and safe private file storage; do not store large media blobs in Room.
   - Process large files through streaming/chunked pipelines and dynamic device-resource budgets.

4. **Media and document intelligence**
   - Image understanding and OCR.
   - Video metadata, sampled frames and audio transcription.
   - Audio transcription and summarization.
   - PDF text extraction plus OCR fallback; TXT, DOCX, XLSX, CSV, Markdown and supported document formats.
   - Keep provider capability checks explicit; do not claim a model supports a modality unless verified.

5. **Connector ecosystem**
   - App/connector directory, OAuth consent, tool discovery, permission scopes and custom MCP.
   - Direct YouTube connector with read-only defaults and explicit confirmation for write/upload actions.

6. **Settings and resources**
   - Separate AI & API, Connectors, Resources, Voice & Audio, Security and Diagnostics sections.
   - Resources manager for on-demand model downloads, SHA-256 verification, storage management and install/load state.

7. **Android UI and performance**
   - Redesign chat, settings, connector directory and resource screens for phone-sized layouts.
   - Optimize memory, battery, startup and APK size.
   - Keep Bengali and English typography readable.

8. **Verification and release**
   - Automated unit/integration tests and real-device tests.
   - Build installable ARM64 APK, verify manifest and native libraries, calculate SHA-256 and publish build/test/known-issues reports.
   - Do not call a build production-ready based on compilation alone.

## Device constraints

Use the previously recorded phone profile as a planning constraint: Infinix X6812, Android 11, 6 GB RAM. Preserve memory headroom for Android and other running skills; local inference must use a measured RAM budget rather than consume all available memory.

## Current execution order

Start with source audit and a reproducible baseline build. Then address the highest-impact chat/provider failure, followed by voice. In parallel, prepare the attachment architecture and Android-only packaging audit. Do not merge speculative packaging exclusions without verifying Android runtime dependencies and CI results.

## Acceptance rule

A feature is complete only after its implementation, automated tests, relevant Android-device validation, and documented known limitations are available. A successful Gradle build alone is insufficient.
