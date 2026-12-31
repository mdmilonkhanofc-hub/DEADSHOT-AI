# DEADSHOT AI — Repository Remediation Record

**Baseline reviewed:** 03b9bc8d1590f9ed8db6ca4fb3d28203cdd3cb71  
**Integration target:** main  
**Release:** Not created; no production release is claimed.

## Changes in this remediation branch

- Restores the full Android project tree, Gradle project, native code, tests, CI workflow, security policy and engineering documentation to a branch proposed for integration into main. The earlier main snapshot contained only bootstrap documentation and a workflow.
- Repairs all five blocking Android Lint errors from workflow run 52837712511: microphone permission checks in the capture and offline ASR entry points, suspicious indentation in MasterBrain.respondStream, explicit Extractor-to-Codec sample-flag mapping in the MP4 muxer, and the correct LineBreaker constant for PDF layout.
- Rejects encrypted/unknown extractor sample flags rather than forwarding incompatible bit values into MediaCodec.BufferInfo.
- Pins MCP HTTPS sockets to validated public DNS addresses; the TLS socket keeps the original hostname for SNI and HTTPS endpoint-identity checks. Redirects remain disabled.
- Changes the Gemini reasoning slot from the deprecated Argon alias to the explicit Carbon model ID, and migrates existing saved Argon values to Carbon. Provider-side project eligibility, quota and billing remain authoritative; the app does not enable billing or rotate keys after quota/permission errors.
- Removes Activity-context retention from AudioRuntimeViewModel by retaining only applicationContext.
- Adds a bounded WakeLock lease with periodic renewal during active microphone capture.
- Declares Android 12+ data-extraction rules and keeps app-private credential/memory data excluded from transfer.
- Adds regression tests for DNS answer validation and MP4 sample-flag mapping.
- Replaces the stale Gemini setup contract with current five-slot, provider-owned quota/billing and model-lifecycle behaviour.

## Verification still required

The exact remediation commit must complete the GitHub Actions workflow. A successful Gradle compile alone is not acceptance: review JVM test reports, Android API 30 instrumentation XML, Android Lint, the dependency SBOM, APK checksum files and the uploaded debug artifact from the same commit.

The Android 11 physical-device acceptance suite on the owner's Infinix device has not been run from this workflow and remains outstanding. Bangla TTS voice availability, Local Brain sustained RAM/thermal behaviour, offline ASR, accessibility/permission flows, large media import/export and recovery after process/device restart require on-device verification.

## Owner-controlled repository settings not changed by this code PR

- main was reported by GitHub as unprotected. The available GitHub connection exposes branch-protection reads but no branch-protection write action. Before merging, the owner should enable a ruleset requiring pull requests, required status check verify, stale-review dismissal and force-push/deletion restrictions.
- No root LICENSE was present. A project licence determines redistribution and reuse rights; this remediation does not invent or select a legal licence. The owner must choose the intended licence or explicitly keep the project proprietary before publishing source for reuse.
- Existing open PRs remain open. This branch is intended as the consolidated source-restoration/remediation candidate; stale PRs should be reviewed for supersession after exact-head CI evidence is available.

## Non-blocking Lint advisories

The previous lint report also contained informational/version/style advisories (for example newer dependency versions, target SDK 37, StorageManager allocatable-space recommendations, KTX/style hints and API-level checks). They are not equivalent to the five blocking errors. Dependency and target-SDK upgrades are not applied blindly because they require compatibility testing; the project currently targets API 36 and retains Android 11/API 30 as its minimum.
