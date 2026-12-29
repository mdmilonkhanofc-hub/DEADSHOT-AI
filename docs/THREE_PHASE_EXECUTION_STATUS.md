# DEADSHOT AI — তিন-ফেজ বাস্তবায়ন অবস্থা

**কার্যকর পরিকল্পনা:** docs/THREE_PHASE_EXECUTION_PLAN_BN.md  
**কার্যকর শাখা:** execution/three-phase-plan  
**Source baseline:** implementation/v3.4-foundation — source inventory ও runtime wiring read-only inspection করা হয়েছে।

## সামগ্রিক অবস্থা

- পরিকল্পনা repository-তে সংরক্ষিত: **সম্পন্ন**
- Phase 1 — Core Intelligence, Specialist Agents ও Dual Character: **IN_PROGRESS — implementation landed; execution/device verification pending**
- Phase 2 — Real Agent Board Meeting ও Full Capability Integration: **Phase 1-এর acceptance-এর অপেক্ষায়**
- Phase 3 — System-wide Hardening, Device Acceptance ও Release: **Phase 2-এর acceptance-এর অপেক্ষায়**
- Final CI/clean run: **LOCKED — তিনটি phase-এর implementation ও acceptance evidence সম্পূর্ণ না হওয়া পর্যন্ত চালানো যাবে না**

এই plan branch তৈরি ও নথি commit করা কোনো product implementation বা phase acceptance নয়। নতুন তিন-ফেজ পরিকল্পনায় accepted phase এখনো 0/3।

## Source inventory থেকে নিশ্চিত অবস্থা

| Component | Code-level evidence | Gap / acceptance needed |
|---|---|---|
| Master Brain | DI-তে একটি MasterBrain, ModelRouter ও local/optional provider | target device setup, runtime failover ও resource test |
| Agent roles | AgentRoleCatalog + AgentRoleSkillBindings-এ ১৬টি role-এর unique skill এবং role-engine mapping | mapping tests লেখা হয়েছে; test execution ও per-task engine acceptance বাকি |
| Worker adapters | AppContainer canonical mapping থেকে ১৬টি SkillBacked adapter register করে; non-executable readiness fail-closed | real engine/device execution ও targeted test result যাচাই বাকি |
| Worker execution | সর্বোচ্চ ৩ concurrent worker; প্রতি dispatch-এ সর্বোচ্চ ১২ task; receipt পূর্ণ task scope/hash/nonce-এ bound | targeted timeout, cancellation, receipt ও data-scope tests চালানো বাকি |
| Professional skills | ২১ profile; ১৮ `INTEGRATED_NOT_DEVICE_VERIFIED`, ৩ `MODEL_ASSISTED_TEXT_ONLY` | readiness/device gates explicit; target-device acceptance বাকি |
| Characters | ১২ registered profile; unique speaker/voice-profile IDs; Chat UI + Bengali/English text/voice Normal/Dark controls | visual avatar assets এখনও নেই; mode/device regression tests চালানো বাকি |
| TTS | voiceProfileId-ভিত্তিক offline voice lock, Normal/Dark bounded prosody এবং pause/stop playback guard | installed Bangla voice inventory ও audible voice separation phone-এ যাচাই হয়নি |
| Debate | ২–১২ participant; verified-ledger evidence/citation, local-only independent verifier, AES-GCM persistence/recovery, Pause/Resume/Stop | Android Keystore recovery এবং device/audio interruption acceptance বাকি |
| Board Meeting | আলাদা BoardMeeting coordinator/store/meeting UI source পাওয়া যায়নি | Phase 2-তে build করতে হবে |
| Permanent navigation | Chat, History, Settings | Board Room Chat থেকে contextual থাকবে |

## বিদ্যমান CI evidence

- Workflow: Android foundation CI, manual workflow_dispatch-only।
- সর্বশেষ পর্যালোচিত পুরোনো run: #25 / run ID 52441576864; head SHA 93f97f8f67fbace402ce0da6ab5751094ca38c60।
- ওই run-এ JVM unit tests এবং debug APK assembly pass করেছিল।
- Android 11 instrumentation smoke-test compile-এ NavigationAccessibilitySmokeTest.kt-এর assertExists unresolved reference-এ fail হয়েছিল; APK checksum/upload ধাপ skip হয়েছিল।
- ওই failure-এর পর source documentation-এ সংশোধন করা হয়েছে বলে উল্লেখ আছে, কিন্তু বর্তমান source head-এ কোনো successful integrated CI run প্রমাণ পাওয়া যায়নি।
- নতুন execution/three-phase-plan branch তৈরির পর কোনো CI run dispatch করা হয়নি। 29 Dec 2026 review-এ repository-র 25টি পুরোনো run-ই completed ছিল; queued/in-progress run ছিল 0। এই branch-এর workflow manual-only, তাই source commits automatic CI trigger করে না।

## Phase 1 — implementation record (29 Dec 2026)

**State:** `IN_PROGRESS` · **Acceptance:** `NOT_ACCEPTED`
**Implementation branch:** `execution/three-phase-plan` · **Baseline:** `implementation/v3.4-foundation`

### Landed in source

- **16 specialist roles:** added one canonical role → skill mapping; every catalogue role is explicitly mapped, the adapter receives the mapped engine gate, and DI no longer maintains a second hand-written mapping.
- **Worker integrity:** verification receipts now bind the complete task scope (including execution nonce, timeout, data class, engine/origin allowlists and owner-approved transfer). Non-executable readiness states fail closed.
- **21 professional skills:** centralized readiness classification covers 18 engine-integrated source paths as `INTEGRATED_NOT_DEVICE_VERIFIED` and 3 model-assisted text/planning paths as `MODEL_ASSISTED_TEXT_ONLY`. No skill is marked target-device verified.
- **Normal/Dark:** Chat UI controls, exact Bengali/English text and voice commands, conversation-scoped persisted mode, and a bounded style directive on model-backed Chat requests. Both modes retain identical tools, permissions, safety, privacy and approval rules.
- **Character voice:** registered speaker/voice-profile identifiers are uniqueness-checked. Android TTS uses stable voice-profile locks, offline-only voice selection and bounded persona prosody. When only one compatible offline voice exists, characters share it; distinct timbre is not claimed.
- **Debate evidence:** Debate accepts only exact IDs resolved from the owner-reviewed `VERIFIED` creator research ledger. Turns must display citation markers that exactly match their host-validated evidence IDs. Ambiguous IDs across projects are rejected.
- **Independent verifier:** a separately registered verifier persona reviews the transcript and supplied source excerpts through the local-only model route. A malformed, unsupported, stale or interrupted review cannot converge the session.
- **Debate recovery:** session transcript, speaker attribution, evidence references and verifier result are stored using Android Keystore AES-GCM. Startup revalidates saved state and evidence; corrupt, unauthenticated or no-longer-verified records fail closed. Interrupted audio is not replayed.
- **Pause/stop:** playback generation guards prevent a queued TTS utterance or a stale verifier response from taking effect after pause/stop.

### Targeted test changes

Added or extended JVM test coverage in:
`AgentRoleSkillBindingsTest`, `SkillBackedSpecialistWorkerAdapterTest`, `SpecialistWorkerOrchestratorTest`, `ProfessionalSkillReadinessPolicyTest`, `AssistantCharacterModeCommandTest`, `CharacterVoicePolicyTest`, `CharacterPresentationCatalogTest`, `DebateSessionControllerTest`, `DebateSessionPersistenceTest`, and `CreatorResearchDebateEvidenceResolverTest`.

**Execution result:** source changes and test cases are committed; **the JVM tests have not been executed**, and no Android build/APK or device test has been run. GitHub Actions has not been dispatched.

### Remaining Phase 1 acceptance gates

1. Run the targeted Gradle JVM tests and resolve any compile/test failures.
2. Complete an independent code review of the full branch diff, including DI, cancellation, persistence, receipt validation and evidence lifecycle.
3. On an Android 11+ device, verify Keystore persistence/recovery and offline Bengali TTS inventory, selected voice IDs, playback interruption and audible character distinction. Device-specific voice inventory and perceptual separation remain unverified.
4. Reconcile any findings, update this ledger with actual test/device evidence, and record explicit Phase 1 acceptance before Phase 2 can start.

No Board Meeting implementation has been started. Phase 2 and Phase 3 remain blocked.

## Phase gate

| Phase | State | Start condition | Completion evidence |
|---|---|---|---|
| 1 | IN_PROGRESS — NOT ACCEPTED | Current implementation is landed | Targeted tests executed, independent review, device evidence and recorded acceptance |
| 2 | BLOCKED | Phase 1 accepted | Board Meeting with real worker roster, evidence-aware consensus/dissent, durable recovery, UI/voice integration, tests ও code review |
| 3 | BLOCKED | Phase 2 accepted | whole-app integration, security/performance/device acceptance, final CI/clean run, artifact/signing/rollback evidence |

## Rules

1. এক সময়ে একটিই phase active হবে।
2. আগের phase-এর completion evidence ও acceptance record ছাড়া পরের phase শুরু হবে না।
3. Phase 1 ও Phase 2 চলাকালে GitHub Actions dispatch করা যাবে না।
4. Phase 3-এর implementation ও pre-CI review সম্পূর্ণ হওয়ার পরেই final consolidated CI চালানো যাবে।
5. কোনো profile/adapter/screen নামমাত্র থাকলে Complete লেখা যাবে না।
6. External API key, OAuth consent, Android permission, model file বা device-side setup ছাড়া নির্ভরশীল capability-কে verified দেখানো যাবে না।
