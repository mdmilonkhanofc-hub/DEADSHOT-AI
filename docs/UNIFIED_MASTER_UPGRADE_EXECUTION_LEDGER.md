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
| RAG import wiring | Fixed the ViewModel to call the import service's actual `importDocument(uri)` API. Encrypted indexing, supported document extraction, chunk provenance and local BM25 retrieval remain in source. | Exact-head Android build/test; real PDF/Office/text import; semantic embeddings are not implemented and must not be claimed. |
| Scheduler startup | Application startup reconciles pending encrypted schedule rows against WorkManager active states, interrupted RUNNING executions and interrupted owner-approved executions. Terminal historical WorkInfo rows do not block recovery; recovered work uses KEEP to avoid replacing a concurrently enqueued job. Connectivity changes are mirrored into pending records. | Worker/device tests across process death, reboot, Doze, OEM battery limits and Force Stop. |
| Scheduler replay safety | Missing scheduled work is restored only when no active WorkManager request exists and the encrypted row remains enabled and pending. Historical terminal rows are distinguished from ENQUEUED/RUNNING/BLOCKED work; recovery uses KEEP. Ambiguous RUNNING/approval outcomes remain NEEDS_REVIEW and are not replayed. | Instrumented WorkManager recovery and duplicate-side-effect tests. |
| CI architecture contracts | Added source-level assertions for the RAG import API and scheduler startup recovery wiring. | Confirm the Python contract and Android Kotlin build pass on the same exact head. |
| Internal Browser research | Search now extracts up to three distinct public HTTPS publisher links, unwraps DuckDuckGo redirect targets, independently opens each source page and records per-source inspection/failure status. Page evidence stays untrusted. | Live multi-source accuracy, publisher credibility and structured publication-date/event-date extraction still require dedicated verification and tests. |
| Agent-to-plugin routing | Generic and Personal Agent MCP skill adapters now consult the Marketplace registry for installed plugin-owned tools and route those calls through lifecycle/permission-gated Marketplace invocation. Non-marketplace MCP connectors preserve the existing host gateway path. | Real connector invocation, runtime approval integration and revocation/disable race tests remain pending. |
| Native GitHub plugin | Added a built-in `NATIVE_GITHUB` transport/catalog/runtime using the existing vault-backed `GitHubRestClient`. Exposes bounded repository, branch, commit, tree, file, issue and pull-request tools; all mutations require exact owner approval. Composite catalog/runtime dispatch is wired in `AppContainer`, and enabled native tools are included in Agent tool discovery without relaxing existing domain-scoped MCP names. | Unit tests cover fixed host/identity, permission scopes, schema, tool exposure and approval gates. Actual account connection, token permission compatibility, live REST reads/writes and post-write readback acceptance remain pending. The pre-existing GitHub account connection is reused; OAuth login onboarding remains open. |
| RAG metadata and partitioning | Encrypted documents now persist OWNER/PROJECT/AGENT scope, bounded scope IDs and tags; retrieval supports MIME/source/tag/import-date filters and filters before BM25 ranking. Import service/ViewModel accept explicit scope metadata and the library displays it. | Instrumentation test and exact-head CI pending; semantic/vector retrieval remains unavailable because no genuine embedding runtime is in the repo. |
| Plugin tool invocation | Added a Marketplace manager invocation path restricted to installed/enabled plugins, declared manifest tools and explicitly approved execution/data scopes; actual MCP calls still use the central schema/risk/privacy/audit gateway. Wired the same manager into the generic and Personal Agent MCP skill adapters so Agent-selected calls cannot bypass a Marketplace plugin's lifecycle state. | Source API, routing path and fake-runtime lifecycle tests are present; a real owner-approved connector invocation, disable/revoke race and exact-head CI are still pending. Native API/SDK transports and public third-party discovery remain open. |
| Shared premium design tokens | Added semantic dark palette, typography hierarchy, shape scale and spacing/touch-target tokens; applied the shared theme globally and used spacing tokens on Dashboard and Settings. | Extend tokenized components across Chat, Provider setup, Marketplace, Voice, Scheduler, Diagnostics, Creator and onboarding; add screenshot/visual-regression evidence on narrow screens and target Android 11. |

The current implementation does not add semantic/vector retrieval, native API/SDK plugin transports, a public third-party plugin directory or target-phone acceptance. Those remain explicit open workstreams. Source integration is tracked separately from runtime/device verification.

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
