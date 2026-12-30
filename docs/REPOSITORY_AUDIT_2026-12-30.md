# Repository audit — 30 December 2026

## Consolidated integration recheck — 30 December 2026

- Canonical application candidate: PR #12, branch `integration/all-features-2026-12-30`; current source head at this update: `d6beefef3e8bacf826a4f7cde0153bb9db67ea5f`.
- The candidate contains 372 changed files against `main`. The duplicate Android CI workflow file was removed from the candidate because the canonical workflow is maintained on `main`; this also removes the previous workflow-file add/add conflict.
- Android instrumentation test compilation previously failed because `NavigationAccessibilitySmokeTest.kt` imported `assertDoesNotExist` as a package-level symbol. That invalid import was removed; the assertion calls remain on the Compose test interaction.
- The canonical workflow on `main` now closes the diagnostics Python heredoc correctly and includes workflow-file changes in pull-request path filtering. Its push path filter intentionally excludes workflow-only changes while `main` is a bootstrap-only tree; application/Gradle/tooling changes still trigger CI.
- PR verification must complete on the current candidate head before promotion. A debug APK build alone is not sufficient: API 30 instrumentation, CycloneDX SBOM, SHA-256 generation and artifact upload are also release gates.
- No exact-current-head passing result is recorded in this note. The previous run was still in progress at the time of this source update; its outcome must be read from GitHub Actions rather than inferred.
- Production signing and Android 11+ owner-device acceptance remain separate requirements. The release keystore/signing secrets are owner-controlled and are not present in the repository session.


## Scope and canonical target

- Canonical project account/repository: `mdmilonkhanofc-hub/DEADSHOT-AI`.
- The `main` branch at audit start contained only one tracked file, `README.md`, and that README incorrectly described the product as “Repository bootstrap only”.
- The implemented Android project was on `release/deadshot-finalization`: 447 tracked tree entries, 354 files, 321 files below `app/`, 93 JVM test source files and 9 Android instrumentation tests.
- The implementation branch is the source of truth for this repair. The full tree is to be promoted to `main` only after current-head CI is reviewed; do not use another GitHub account/repository as the write target.

## CI root cause history

### Run #69 — production compile failures

The original run stopped during Kotlin production compilation. Root causes included a duplicate `ProviderPurpose` enum, stale Debate speech-stop calls, a missing Debate controller stop operation, missing MCP handshake/payload-hash helpers, malformed MCP imports and a malformed YouTube publish-job size check.

The fixes were committed as:

- `1ad28a94f4c13d0aa2669deddcd0886c6107ada2` — consolidated Kotlin production compile fixes.
- `efba37ffda905d3084c0826ea1dd49940a94f905` — persisted Debate STOPPED state and regression test.

### Run #71/#72 — test-source failures after production compilation

The next run exposed stale tests for removed OpenRouter/live-screen APIs, a missing streaming-provider import, a wrong Debate constructor argument, malformed MCP schema fixtures and an outdated scheduling receipt constructor. These test contracts were updated in:

- `7abb1ce60d95deb8a40df7b7350aabc1a6fae286` — aligns the affected regression tests with current production APIs.

Run #72 (`52713693769`) completed SDK/NDK/CMake setup, pinned llama.cpp fetch, model metadata tests, Python/audio helper tests, production Kotlin compilation and debug APK packaging. The remaining failure was one test-source compiler error: `OwnerScheduleOutcomePolicyTest.kt:128` referenced `DataSensitivity` without importing `com.deadshot.ai.core.brain.DataSensitivity`. The missing import is included in the current repair branch. No JVM suite pass is claimed until the fresh CI run completes.

The BPE/KWS asset download encountered transient connection-refused/timeout responses; the existing five-attempt exponential retry recovered and the step passed. This was network flakiness, not the final cause of the failed run.

## Additional defects found and addressed

- CI previously ran only on pushes to the isolated release branch and manual dispatch; it did not validate pull requests or pushes to canonical `main`. The workflow now covers `main`, the consolidated integration branch, the release candidate and pull requests to the canonical integration targets.
- CI invoked an x86_64 Android emulator while Gradle and CMake accepted only `arm64-v8a`. The phone/local default remains ARM64; CI can explicitly request `arm64-v8a,x86_64`, and CMake selects the corresponding llama.cpp architecture.
- The GitHub Actions workflow used Node 20-era action majors. It is moved to Node 24-compatible action releases.
- Gemini and Groq streaming inference used `readTimeout = 0`, allowing a stalled network response to block indefinitely. A five-minute per-read idle timeout is now applied; it does not cap total generation duration or output length.
- README and phase status documents contained stale bootstrap-only, old-branch and manual-CI claims. These are reconciled with the actual implementation and latest check evidence.

## Manual security and correctness review

Reviewed high-impact Android, provider, MCP, media, export, persistence and CI boundaries:

- API-key material is stored separately from provider metadata in the encrypted vault; credentials are resolved at call time and are not included in prompt context.
- The manifest disables app backup and cleartext traffic.
- Microphone and screen-projection services are non-exported; the Accessibility service is system-bound using `BIND_ACCESSIBILITY_SERVICE`.
- Remote MCP transport requires HTTPS, validates the configured tool allowlist/schema and binds high-risk action approval to the exact server, tool and payload digest.
- Creator trusted-media import uses streaming copy, source consistency/hash checks, free-storage checks and atomic finalization. It has no fixed application media-byte ceiling.
- Office Open XML import remains separately bounded against ZIP/XML expansion; it is a different parser and those safeguards must not be removed without a streaming parser redesign.
- Android 11+ physical-device performance, Keystore recovery, real Bangla TTS inventory/timbres, long media imports/exports and thermal/RAM behaviour remain unverified.

## Known verification limitations / release gates

- The Daybreak automated security-scan connector denied access in this session. No successful automated SAST/security scan is claimed.
- GitHub's Dependabot/code-scanning/secret-scanning alert endpoints were not available through the connected GitHub fetch wrapper; alert status is therefore unknown, not zero.
- The repository's `main` branch was unprotected at audit time. Branch protection settings could not be changed with the available GitHub actions in this session.
- A root `LICENSE` file is not present. Third-party notices exist, but that does not establish a project redistribution licence.
- CI must pass JVM tests, debug APK assembly, API 30 x86_64 emulator instrumentation, CycloneDX SBOM generation, checksum verification and artifact upload on the exact commit.
- All three phases remain **0/3 accepted** until independent review and owner-device Android 11+ acceptance evidence are recorded. A CI pass does not prove physical-device acceptance or production release readiness.
