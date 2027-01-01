# Phase 1 — Chat and Voice Recovery Status

**Status:** BLOCKED — implementation patches and regression tests are committed, but the acceptance gate has not passed.  
**Canonical branch:** `upgrade/android-phone-first-three-phase-2027-01`  
**Baseline:** PR #26 head `32bdaaaadc3fa2145bbfbd248e03400265b80be8`

## Chat pipeline work

- Gemini Interactions SSE now treats `interaction.completed` as the success boundary. Socket EOF after partial text is an invalid/incomplete response, not success.
- Explicit SSE error events and terminal interaction states are classified into the existing provider failure categories. Rate-limit/quota events therefore reach the existing provider-family failover policy with their typed meaning.
- Only text deltas are passed to the visible stream. The parser rejects malformed JSON, data after completion, duplicate completion and responses beyond the current heap-derived buffer budget.
- Regression tests cover text streaming, completion, EOF without completion, explicit provider errors, error-code mapping, terminal failure status and the output budget.
- Existing `MasterBrainStreamingTest` already exercises incremental chunks, provider failover, quota-family blocking, invalid credentials and stopping failover after partial output. New provider-parser tests complement those routing tests.

## Chat persistence work

- Added Room in-memory instrumentation coverage for user/assistant persistence, chronological model history and the distinction between complete model history and the recent UI window.
- The existing Room schema is still version 1. No migration or attachment entity has been introduced; this is deliberately deferred until Phase 1 passes.

## Voice lifecycle work

- Audio session creation verifies installed Whisper and wake-word assets before microphone capture begins.
- The factory releases a loaded local LLM before checking live RAM headroom and building the ASR/KWS pipeline.
- If native audio processor initialization fails part-way through, already-created resources are closed. Coordinator teardown unregisters from the shared audio bus and attempts every processor close even if one JNI release fails.
- The foreground notification now distinguishes model/session preparation from actual microphone listening. The listening state is published only after Android reports the AudioRecord recording state.
- Owner stop and service destruction cancel pending startup, gate later microphone activation and release partially initialized session resources.
- TTS stop invalidates queued playback generations, wakes active playback and initialization waiters, serializes engine stop/shutdown on the main looper, and emits terminal playback state before resuming waiters.
- Added unit tests for TTS playback generation invalidation and audio coordinator teardown.

## Verification still required

The following are **not yet verified** on this branch:

1. Kotlin/Gradle compilation.
2. New and existing JVM unit tests.
3. API 30 Android instrumentation tests, including `ChatRepositoryInstrumentedTest`.
4. GitHub Actions run on this exact branch head, including APK assembly, lint, emulator tests and artifacts.
5. Physical-device Android 11 voice run: service start/stop, wake-word detection, Whisper transcription, Chat request dispatch, TTS start/completion/interruption, process death and permission revocation.
6. End-to-end Chat send/stop/retry, real provider timeout/error, streamed UI state, database failure recovery and restored conversation state.

The GitHub connection available during this implementation exposes workflow-run reads but no workflow-dispatch write operation. The repository workflow supports `workflow_dispatch`, but no run has been created for this branch. No local Gradle execution was available in the current environment. The earlier green CI run belongs to PR #26 baseline commit `32bdaaa`, not to this branch.

## Acceptance decision

**Phase 1 remains BLOCKED.** Source changes and tests are not proof of build/runtime success. Do not start the Room migration or Phase 2 attachment work until exact-head CI passes and the physical Android device confirms the full text and voice round trips. Keep the final PR consolidated after all three phases; do not open an early PR for this work.
