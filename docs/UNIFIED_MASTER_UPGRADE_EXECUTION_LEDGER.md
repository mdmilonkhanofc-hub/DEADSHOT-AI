# Unified Master Upgrade — Execution Ledger

**Branch:** `implementation/unified-master-upgrade-2027-01-02`  
**Base:** `upgrade/android-phone-first-three-phase-2027-01` at `97ecae66aca7739c3a71c88ec6726e47accdf7d9`  
**State:** Implementation started; all release phases remain unaccepted until evidence is attached.

## Initial implementation slice

| Item | Change | Status |
|---|---|---|
| Branch isolation | Created dedicated implementation branch from the reviewed upgrade branch | Done |
| Agent avatar identity | Added stable per-agent avatar asset key and catalog uniqueness invariants | Included in source commit |
| Agent voice identity | Preserved existing six distinct voice character IDs; existing voice-slot policy remains authoritative | Existing source; device verification pending |
| Orb long-press | Added long-press gesture and control-surface entry point | Included in source commit |
| Orb System | Long-press surface opens existing System Dashboard/diagnostics | Included in source commit |
| Orb Roster | Long-press surface displays six registered Personal Agents and their identity metadata | Included in source commit |
| Fullboard | No Fullboard UI or replacement is introduced | Must remain absent |
| Browser UI | Removed Browser contextual destination and owner-facing command route; internal Browser service/skill is retained | Included in source commit |
| Browser backend | Internal read-only search and exact-URL inspection; shared with all six Personal Agents; external page text remains untrusted | Source integration added; live research quality still pending |
| Chat routing | Ordinary conversation bypasses the large tool planner; provider group derives from raw owner intent and media modality | Source integration added; real provider/device test pending |
| Provider model state | Discovered Gemini model catalogue is persisted and restored; replacement credentials invalidate the cached catalogue | Source integration and instrumentation test added |
| Provider health | Aggregate health, cooldown and usage counters persist without prompts, output or secrets | Source integration and instrumentation test added |
| Generation health UI | Settings exposes a real provider generation test with separate busy state | Source integration added; live key test pending |
| Tests | Agent identity, shared Browser, search contract, routing and provider persistence assertions added | CI pending |
| Build | Must be run on the resulting exact branch head | Pending CI |

## Latest implementation progress — 2027-01-02

| Workstream | Source added/changed | Remaining acceptance |
|---|---|---|
| RAG import wiring | Encrypted document import has OWNER/PROJECT/AGENT scope, MIME/source/tag/date filters, chunk provenance, Keystore-encrypted source storage, local BM25 and conservative source-backed graph extraction. | Real PDF/Office/text imports and target-device import/retrieval acceptance remain pending. |
| Scheduler startup | Application startup reconciles pending encrypted schedule rows against WorkManager active states, interrupted RUNNING executions and interrupted owner-approved executions. Terminal historical WorkInfo rows do not block recovery; recovered work uses KEEP to avoid replacing a concurrently enqueued job. Connectivity changes are mirrored into pending records. | Worker/device tests across process death, reboot, Doze, OEM battery limits and Force Stop. |
| Scheduler replay safety | Missing scheduled work is restored only when no active WorkManager request exists and the encrypted row remains enabled and pending. Historical terminal rows are distinguished from ENQUEUED/RUNNING/BLOCKED work; recovery uses KEEP. Ambiguous RUNNING/approval outcomes remain NEEDS_REVIEW and are not replayed. | Instrumented WorkManager recovery and duplicate-side-effect tests. |
| CI architecture contracts | Added source-level assertions for the RAG import API and scheduler startup recovery wiring. | Confirm the Python contract and Android Kotlin build pass on the same exact head. |
| Internal Browser research | Search now extracts up to three distinct public HTTPS publisher links, unwraps DuckDuckGo redirect targets, independently opens each source page and records per-source inspection/failure status. Page evidence stays untrusted. | Live multi-source accuracy, publisher credibility and structured publication-date/event-date extraction still require dedicated verification and tests. |
| Agent-to-plugin routing | Generic and Personal Agent MCP skill adapters now consult the Marketplace registry for installed plugin-owned tools and route those calls through lifecycle/permission-gated Marketplace invocation. Non-marketplace MCP connectors preserve the existing host gateway path. | Real connector invocation, runtime approval integration and revocation/disable race tests remain pending. |
| Native adapters | Built-in `NATIVE_GITHUB`, `NATIVE_YOUTUBE`, `NATIVE_GOOGLE_DRIVE` and owner-imported `NATIVE_OPENAPI` transports are registered in the composite Marketplace runtime. The bounded OpenAPI 3.0/3.1 JSON adapter imports one fixed public HTTPS server plus header API-key/Bearer auth, inline scalar path/query parameters and declared JSON object properties; the encrypted spec registry is separate from the vault-backed credential. Per-operation read/write/personal-data scopes are checked at invocation; mutations require exact owner approval. | The OpenAPI adapter intentionally does not support OAuth flows, remote `$ref`, GraphQL, binary/multipart bodies, arbitrary SDK code or multiple server profiles. Native SDK/OAuth adapter coverage, real provider-account calls, token refresh/revocation and postcondition verification remain pending. |
| RAG metadata and partitioning | Encrypted documents persist OWNER/PROJECT/AGENT scope, bounded scope IDs and tags; retrieval filters by MIME/source/tag/import date before ranking. Semantic retrieval is implemented with multilingual-E5-small ONNX embeddings, SentencePiece tokenization, an encrypted model-versioned vector index and BM25/vector reciprocal-rank fusion. Local E5 is preferred; remote Gemini embedding is used only with explicit owner consent. | Exact-head Gradle/JVM/instrumentation evidence and target Android 11 model download/load/inference, Bengali retrieval, RAM/storage/thermal acceptance remain pending. |
| Plugin tool invocation and public discovery | Marketplace manager invocation remains gated by installed/enabled state, manifest allowlist, operation-specific owner-approved permissions, sensitivity, schema/risk/privacy/audit gateway. Added official MCP Registry read-only active/latest search, cursor paging, untrusted listing separation, explicit install/update scope checkboxes and owner-selected OpenAPI import. | Public metadata is not an installable package. OpenAPI imports are owner-supplied JSON and remain disabled until explicit install/enable. Live endpoint review, OAuth provider onboarding, token refresh/revocation and native SDK coverage remain owner/account acceptance work. |
| Shared premium design tokens | Semantic dark palette, typography hierarchy, shape scale, spacing and touch-target tokens are shared through the app theme. Dashboard, Settings and some Marketplace surfaces consume the system. | Full screen-by-screen polish, narrow-screen screenshot/visual regression and Android 11/TalkBack/low-RAM visual acceptance remain pending. |

The source implementation now includes an encrypted provenance-aware Knowledge Graph and optional on-device multilingual-E5-small ONNX embeddings with a canonical encrypted vector index and BM25/vector retrieval fusion. Public MCP Registry read-only discovery and native GitHub/YouTube adapters have also been added. These are source integrations, not proof of account connectivity, model execution on the target phone, microphone capture, OEM scheduler survival or release acceptance.

## CI failure analysis and corrective commits — 2027-01-02

The latest failed verification on commit `884aacaa7dc6febf7e6c1388a776d84a34872dc6` was not an APK production-build failure. The debug APK build, JVM unit tests, Android Lint, Room schema validation, APK checksum, ARM64-only APK packaging, SBOM generation and OSV scan completed successfully. The API 30 instrumentation stage failed before executing UI tests because Android-test Kotlin sources did not compile:

- `NavigationAccessibilitySmokeTest.kt` imported `assertDoesNotExist` as a top-level function even though it is a `SemanticsNodeInteraction` member.
- The same test called unsupported `onFirst()` on the semantics-node collection.
- `OrbAccessibilityInstrumentedTest.kt` repeated the invalid top-level import.

Corrections committed on this implementation branch:
- `cb149c575d0dd55327b2d3f4eb843267f6c258ba`: remove the invalid import and use indexed semantics-node collection access.
- `5945b076ee8229d61c2b16bbfa09103b06628d1a`: remove the invalid import from the Orb instrumentation test.
- `0daa3d4feea1f32c8fe9a3e17fba0169317a6771`: limit push-triggered CI to `main`, `upgrade/**` and `release/**`; feature branches with PRs are verified by the PR event, avoiding duplicate push/PR runs and independent cancellation groups.

Historical CI failures were also reviewed. Earlier commits had a missing return in the native GitHub adapter, stale Python architecture-contract assertions after the scoped RAG/Marketplace API changes, and two failing Browser/design-token unit tests. Those failures were not present in the latest pre-fix verification run: Python helper tests, Kotlin compilation, JVM tests and Lint all passed there. The current exact-head rerun remains the authority for acceptance; earlier runs must not be treated as release evidence.

Run references: [#1047](https://github.com/mdmilonkhanofc-hub/DEADSHOT-AI/actions/runs/53244604346), [#1049](https://github.com/mdmilonkhanofc-hub/DEADSHOT-AI/actions/runs/53247087125), [#1050](https://github.com/mdmilonkhanofc-hub/DEADSHOT-AI/actions/runs/53247090537). The two post-test-fix runs #1049/#1050 were still running when this record was written; the workflow-trigger correction creates a further PR verification run.

Dependency audit evidence: the completed OSV Scanner job on commit `884aacaa7dc6febf7e6c1388a776d84a34872dc6` scanned 326 SBOM packages and its uploaded SARIF contained 0 results. This is dependency-vulnerability evidence only, not a full application security audit or penetration test. The connected Daybreak security-scan workspace denied scan access, so no Daybreak source audit is claimed.

## Source implementation update — 2027-01-02

| Area | Added to source | Still requires external/runtime acceptance |
|---|---|---|
| Knowledge Graph | Android-Keystore encrypted node/edge store; deterministic IDs; OWNER/PROJECT/AGENT partitions; provenance source ID/name/SHA-256; bounded search/traversal; source deletion; conservative explicit English/Bengali relation extraction; graph evidence appended to local memory context. | Validate graph extraction quality on real owner documents, corruption/recovery, large corpus scale and phone performance. |
| Semantic/vector RAG | Optional multilingual-e5-small ONNX Runtime model with SentencePiece tokenizer, pinned revisions and SHA-256, bounded owner-triggered download, local inference, encrypted model-versioned semantic vectors, scope-filtered search, reciprocal-rank fusion with BM25, model install/re-index UI. Local E5 is preferred; Gemini is used only when local model is absent and existing explicit remote consent is granted. | Exact-head Gradle/JVM tests; confirm pinned ONNX/tokenizer artifacts; first-time download/load/inference and Bengali retrieval on target Android 11 phone; RAM/storage/thermal impact. |
| Public Plugin Marketplace | Official MCP Registry read-only discovery for active latest entries, cursor paging, bounded responses, HTTPS/pinned host checks, untrusted listing UI, endpoint copy/review guidance. Install/update permission scopes require explicit per-scope checkbox selection. | Review publisher/endpoint live; connect real account with OAuth; inspect runtime tool schemas; verify token refresh/revoke and disable/uninstall behavior. Public registry metadata is never treated as verified executable package. |
| Native API adapters | Composite native runtime registers GitHub REST, YouTube Data/Analytics, Google Drive read-only and owner-imported generic OpenAPI REST adapters. OpenAPI import is encrypted and limited to one public HTTPS origin, API-key/Bearer header auth, declared scalar path/query fields and inline JSON object body fields; writes are approval-gated and confidential data is blocked. | Generic OAuth and arbitrary native SDK adapters are still incomplete. Live GitHub/Google/OAuth login, token refresh/revocation, provider quotas/rate limits and actual API readback/postcondition evidence remain outstanding. |
| Six Agent delegation | Chat/voice command parser recognises English/Bengali six-agent delegation, creates a bounded durable mission, delegates NEXA/MUSE/PULSE/FORGE/PHANTOM in parallel and makes ATLAS depend on their verified reports. Mission scope defaults to no network, no action and no data transfer. | Real registered skill invocation for all six Agents, independent verification receipts, partial/blocked/cancellation recovery, and end-to-end test with actual provider credentials. |
| Local Brain/Qwen | Existing dynamic context allocator uses live RAM, model size, KV cache and UI/skill/audio reserves; added strict HTTPS pinned-DNS Qwen download redirect allowlist, Range/Content-Range validation, storage/size bounds, GGUF validation and SHA-256 check. | Download/load/generate Qwen GGUF on target phone, adaptive context under memory pressure, native crash/recovery, sustained thermal/battery tests. No fixed app-level context cap is introduced; model-native context and safe memory budget remain authoritative. |
| Android Operator | Action result now distinguishes NOT_ACCEPTED, ACCEPTED_UNVERIFIED and POSTCONDITION_OBSERVED; only screen content actually observed through MediaProjection/Accessibility is labelled observed, with evidence. | Real Android accessibility/MediaProjection owner permission flows and device action postcondition verification. |
| Voice/Scheduler/Creator | Existing offline AudioRecord→wake-word→VAD→Whisper and Bengali TTS source plus scheduler WorkManager startup reconciliation/replay-safety and Creator artifact/approval source remain in place. | Still not accepted: complete offline microphone/wake-word/Whisper/Bengali TTS on device; reboot/Doze/process death/OEM battery/Force Stop; real Creator render/export and artifact inspection. |
| Security/Release | Dependency SBOM, OSV audit evidence, explicit permission scopes, private encrypted stores, pinned HTTPS model download and source-level tests remain part of verification. | Full source security assessment, live OAuth revocation, RAM/thermal/battery stress, install/upgrade/rollback, production signing and final Android 11 acceptance remain pending. |

The six-agent router, YouTube native adapter, Qwen redirect hardening and the current marketplace changes are under exact-head CI verification. They must not be described as complete until their associated tests pass. The branch does not contain physical-device evidence. The release gate remains closed.

## Phase gates

| Phase | Status | Required evidence |
|---|---|---|
| 0 Repository reconciliation | In progress | branch comparison, exact head, traceability |
| 1 Chat/provider/settings | Not accepted | restart persistence, generation tests, UI navigation |
| 2 Premium UI/Orb/avatars | In progress | Compose tests, screenshots, long-press accessibility |
| 3 Voice/perception | Not accepted | microphone, wake-word, VAD, ASR, dispatch and TTS on device |
| 4 Brain/Local Brain/RAG | Not accepted | provider routing, GGUF load/generation, adaptive context, retrieval |
| 5 Agents/skills/missions | Not accepted | real skill invocation, approval, recovery and verification |
| 6 Browser/MCP/plugins | Not accepted | internal research, citations, OAuth, live tool execution |
| 7 Scheduler/documents/Creator | Not accepted | background recovery and real artifacts |
| 8 Security/performance | Not accepted | security scan, RAM/thermal/battery and fault tests |
| 9 Release | Not accepted | exact-head CI, target-device acceptance, APK/checksum/reports |

## Non-negotiable product decisions

- Six user-facing Personal Agents remain the canonical Super Agent set: NEXA, MUSE, PULSE, FORGE, PHANTOM and ATLAS.
- Each Agent has a unique avatar identity and dedicated voice mapping.
- Orb long-press is the single entry point for System and Agent Roster.
- Fullboard is removed entirely.
- Browser is backend/internal only; no Chat or Orb shortcut, tab, mode or screen.
- Board/debate backend is not automatically deleted when Fullboard UI is removed.
- Local Brain context has no fixed app-level cap; dynamic allocation remains bounded by model-native limits and safe runtime resources.
- Voice input/output must not depend on a cloud provider or LLM.
- Sensitive/external side effects remain behind Sentinel and owner approval.
- Do not mark source wiring, model-pack installation or CI success as device acceptance.

## Evidence log

No physical-device evidence is attached yet. Append exact commit SHA, workflow URL, test result, artifact checksum and device/OS details for each verified gate.


## Native OpenAPI adapter implementation — 2027-01-02

A bounded owner-imported OpenAPI REST transport is now present in the Marketplace source. The owner selects a JSON document and supplies an API key/Bearer token; the document is stored in the encrypted registry and the credential is stored separately in the encrypted API vault. The import parser accepts OpenAPI 3.0/3.1, one public HTTPS server, one global header API-key/Bearer scheme, unique operation IDs, scalar path/query parameters and inline object-shaped JSON request bodies with declared scalar properties. It rejects private/local endpoints, remote schema references, server variables, anonymous or alternate per-operation security overrides, OAuth scopes, unsafe headers, undeclared request fields and oversized documents/results. Tool invocation is limited to imported operations, per-operation permissions are rechecked, non-read-only calls require owner approval, personal-data use needs an explicit manifest scope and per-invocation approval for read and write calls, and confidential data is blocked. HTTP redirects are disabled, DNS is pinned to a validated public address set, and static routes plus dynamic path parameters reject dot-segments, backslashes and encoded separators to prevent path-normalization traversal.

The implementation does not claim generic OAuth login, GraphQL, multipart/binary payloads, arbitrary SDK execution, automatic public package trust, or live account acceptance. Those remain separate Marketplace adapter work. Exact-head CI and instrumented tests are still required before this source change is accepted.
