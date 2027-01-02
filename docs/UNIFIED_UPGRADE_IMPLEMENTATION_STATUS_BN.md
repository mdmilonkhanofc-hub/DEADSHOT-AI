# DEADSHOT AI — Unified Upgrade Implementation Status

**Updated:** 2 January 2027  
**Implementation branch:** `work/unified-final-upgrade-2027-01`  
**Pull request:** #29 — draft, targets `execution/three-phase-plan`  
**Acceptance:** NOT COMPLETE. No Android release or device acceptance is claimed.

## Implemented in source on this branch

- Runtime-derived Local Brain context budgeting is wired through the Kotlin/native inference path. The application no longer imposes the former fixed prompt-character ceiling; the model's own context metadata and safe device resource reserves remain authoritative.
- Microphone start requests are coalesced and audio-service cleanup/error handling was hardened.
- User-facing Browser navigation/entry points were removed; browser/research capability remains internal.
- Manual MCP endpoint/token configuration and manual GitHub PAT configuration were removed from the normal Settings path. MCP/native adapters remain internal integration mechanisms.
- A single searchable Plugins catalogue is present. It now contains 58 service listings across the requested categories. Search, category matching and unique IDs have unit-test source.
- Only YouTube is currently marked CONNECTABLE. Other catalogue entries remain visibly pending or require a verified official authorization adapter; they are not represented as working integrations.
- Voice policy now has exactly eight canonical core IDs: Normal, Dark and Agent 01–06. Previous Board speaker IDs resolve to those six Agent slots. Core profiles fail closed rather than silently sharing a slot if the installed offline voice inventory does not expose eight distinct compatible voices.
- Existing dual-mode/provider routing, parallel-provider orchestration, six specialist roles, scheduler, encrypted memory, diagnostics and theme foundations remain in the source.
- Settings navigation instrumentation assertions now check the unified Plugins surface and absence of Browser/manual connector entry points.
- Kotlin compilation issues found in the first CI run have been corrected in source, including missing return values, duplicate MCP RPC implementation, missing imports/contracts, cancellation status, receipt sensitivity serialization and Compose theme reads from Canvas draw scopes.

## Not yet implemented or not verified

| Requirement | Current state | Required completion evidence |
|---|---|---|
| TinyASR primary STT | NOT INTEGRATED | Android ARM runtime/JNI build, supported Bengali and English model loading, streaming/VAD tests, real-device transcription benchmarks |
| Whisper removal | NOT DONE | Only after TinyASR migration and rollback verification |
| Eight distinct offline TTS identities | CONFIGURED IN POLICY; NOT DEVICE VERIFIED | Eight compatible installed offline voices, unique persisted assignments and audible A/B evidence on target Android device |
| Full Plugin ecosystem | PARTIAL | Official OAuth/API adapter for each enabled listing, account lifecycle, secure token refresh/revoke, tool discovery, permissions, health and Agent access tests |
| Dynamic marketplace updates | PARTIAL | Remote signed/verified registry, compatibility checks and update lifecycle |
| Normal/Dark advanced intelligence | SOURCE FOUNDATION PRESENT; ACCEPTANCE PENDING | Mode-specific routing/orchestration tests, parallel execution evidence, failure fallback and action-approval tests |
| Premium UI/UX overhaul | PARTIAL | Full screen-by-screen design and interaction audit, consistent theme tokens, responsive typography and visual QA |
| Settings overlap fix | NOT ACCEPTED | Instrumented font-scale 100/150/200%, Bengali/English long text, narrow screen and portrait/landscape tests on Android |
| Local Brain runtime stability | SOURCE HARDENING PRESENT; DEVICE TEST PENDING | Actual model load/inference, low-memory, reload, crash and process-death tests on supported phone |
| Voice Model crash regression | SOURCE HARDENING PRESENT; DEVICE TEST PENDING | Install/validate/load/rollback cycles with Android crash logs and repeated app lifecycle tests |
| Scheduler and background tasks | SOURCE PRESENT; DEVICE TEST PENDING | Restart, retry, cancellation, permission and OS background restriction tests |
| Full regression suite | PENDING | Exact-head JVM tests, instrumentation, lint, native build and installable APK |
| Physical-device acceptance | NOT RUN | Owner device evidence on Android 11+ |
| Release readiness | NOT READY | Signed release build, SBOM/licence review, migration/rollback and checksum verification |

## Build verification

The first Android CI attempt reached Gradle compilation and failed with Kotlin errors across existing integration files. The source fixes are committed on this branch. A subsequent exact-head CI run is queued/running; until that run passes, this branch is not considered build-verified and no APK is considered installable.

CI checks must include:
- Python audio/model helper tests.
- JVM unit tests.
- Android instrumentation Kotlin compilation.
- Android lint and Gradle checks.
- Native CMake/NDK build and Debug APK assembly.
- APK package/ABI/signature/integrity verification and SHA-256 artifact.

## Product invariants retained

- Exactly eight core voice identities: six Agents plus Normal and Dark Characters.
- One user-facing Plugins section; MCP and native adapters remain internal.
- Browser is internal only; no Browser user-facing tab, shortcut, mode, button or screen.
- Fullboard remains removed; no replacement surface.
- No arbitrary application-level fixed Local Brain context cap; use the maximum safe runtime allocation within device and model architecture limits.
- No feature is marked available unless its adapter and authorization flow are implemented and verified.
- Irreversible external actions, payments, deletion and account/security changes retain explicit approval boundaries.

## Acceptance decision

**Status: IN PROGRESS — NOT ACCEPTED.** Source implementation has advanced, but TinyASR, complete Plugin OAuth coverage, real eight-voice device verification, complete UI audit and physical-device regression evidence remain outstanding. This status file is the authoritative checklist for the current unified-upgrade branch; it must be updated with exact commit/run/device evidence before any completion claim.
