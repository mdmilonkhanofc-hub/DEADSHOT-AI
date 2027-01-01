# Phase 1 — Chat and Voice Recovery Status

**Status:** BLOCKED — source implementation and regression tests are present, but the acceptance gate has not passed.
**Canonical branch:** `upgrade/android-phone-first-three-phase-2027-01`
**Baseline:** PR #26 head `32bdaaaadc3fa2145bbfbd248e03400265b80be8`

## Chat pipeline implementation present

- Gemini Interactions SSE requires `interaction.completed` as the success boundary; EOF after partial text is an incomplete response.
- Explicit SSE error events and terminal interaction states map to typed provider failure categories.
- Text deltas, completion, malformed events, duplicate completion, post-completion data and response-buffer budget are covered by source-level regression tests.
- Existing MasterBrain streaming tests cover incremental chunks, provider failover, quota-family blocking, invalid credentials and stopping failover after partial output.
- An atomic Chat admission gate prevents rapid duplicate sends while a lazy coroutine is being scheduled.
- The same admission gate serializes Chat send with workflow approval/rejection/recovery actions and releases on Job completion, including cancellation before a lazy Job starts.
- A Retry control is present for failed text-only requests. Attachment retry is deliberately not advertised until persisted-file resend and ambiguous side-effect handling are verified.

## Persistence implementation present

- The database source is schema version 2, with `chat_attachments` metadata and `MIGRATION_1_2`.
- AppContainer registers the migration.
- An API-30 instrumentation test constructs a schema-v1 database, inserts legacy chat history, migrates it, and checks that the message remains readable and attachment metadata can be inserted.
- Chat repository instrumentation coverage now includes user/assistant persistence, chronological history, the UI's recent-message window versus complete model history, and a database close/reopen persistence round trip.
- These tests have not yet been executed on the current branch head. Migration correctness is not accepted until the instrumentation tests pass.

## Voice lifecycle implementation present

- Audio session creation verifies installed Whisper and wake-word assets before microphone capture.
- The factory releases a loaded local LLM before checking live RAM headroom and creating the ASR/KWS pipeline.
- Partial native audio processor initialization is cleaned up; coordinator teardown attempts all processor closes.
- Foreground notification distinguishes preparation from actual microphone listening.
- Owner stop and service destruction cancel pending startup and prevent later microphone activation.
- TTS stop invalidates queued playback generations and serializes stop/shutdown on the main looper.
- Unit tests cover playback generation invalidation and coordinator teardown.

## Verification still required

1. Kotlin/Gradle compilation and all JVM unit tests, including the new admission-gate tests.
2. API 30 instrumentation, including Chat repository, attachment storage and schema-v1 migration tests.
3. Exact-head GitHub Actions success: APK assembly, lint, unit tests, emulator instrumentation, SBOM and APK validation.
4. Physical Android 11 device verification: text send/stop/retry, real provider failure/timeout, streamed UI state, database failure recovery and restored history.
5. Physical voice round-trip: microphone permission/service lifecycle, wake-word, Whisper transcription, Chat dispatch, TTS completion/interruption, process death and permission revocation.
6. Redacted device logs and test evidence tied to the exact tested commit.

The workflow file supports push events on `upgrade/**` and `workflow_dispatch`. A workflow run must be looked up against the exact current branch-head SHA; the older PR #26 green run is not evidence for later commits. No physical-device result is inferred from source code.

## Acceptance decision

**Phase 1 remains BLOCKED.** Source changes and added tests are not proof that tests pass. The Room migration implementation exists in the current source tree, but Phase 1 acceptance still requires exact-head CI and physical Android 11 text/voice evidence. Phase 2 and Phase 3 implementation work continues in parallel; the attachment schema and migration retain backward-compatibility tests.
