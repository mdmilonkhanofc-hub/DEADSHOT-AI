# DEADSHOT AI — তিন-ফেজ বাস্তবায়ন অবস্থা

**কার্যকর পরিকল্পনা:** `docs/THREE_PHASE_EXECUTION_PLAN_BN.md`  
**কার্যকর শাখা:** `execution/three-phase-plan`  
**সর্বশেষ reviewed Phase 1 source/test commit:** `70fac9035919575edad1a88cde8165d419e746a1`  
**Phase 2 foundation/theme commit:** `98bd0486156439ffd09502344b1fef727464e7bd`

## সামগ্রিক অবস্থা

- পরিকল্পনা ও তিন-ফেজ gate: **সম্পন্ন**
- Phase 1 — Core Intelligence, Specialist Agents ও Dual Character: **IN_PROGRESS — source implementation landed; tests/review/device acceptance pending**
- Phase 2 — Real Agent Board Meeting ও Full Capability Integration: **EARLY_START — Phase 2A/2B independent foundation work active; runtime integration/acceptance BLOCKED until Phase 1 acceptance**
- Phase 3 — System-wide Hardening, Device Acceptance ও Release: **BLOCKED — Phase 2 acceptance pending**
- Accepted phases: **0/3**
- Final CI/clean run: **LOCKED — তিনটি phase-এর implementation ও pre-CI review সম্পূর্ণ হওয়ার পরেই অনুমোদিত**

কোডে feature যুক্ত হওয়া, test source থাকা, বা branch-এ commit হওয়া acceptance নয়।

## Source inventory ও সীমাবদ্ধতা

| Component | Code-level evidence | Remaining acceptance |
|---|---|---|
| Master Brain | DI-তে একটি MasterBrain, ModelRouter ও local/optional provider routing | target-phone model setup, provider failover ও resource tests |
| Agent roles | AgentRoleCatalog + AgentRoleSkillBindings-এ ১৬টি role-এর unique skill ও engine mapping | mapping/adapter tests execute এবং per-task execution verify |
| Worker adapters | AppContainer canonical mapping থেকে ১৬টি SkillBacked adapter register করে; non-executable readiness fail-closed | timeout, cancellation, receipt/data-scope tests |
| Worker execution | সর্বোচ্চ ৩ concurrent worker; প্রতি dispatch-এ সর্বোচ্চ ১২ task; receipt task scope/hash/nonce-এ bound | exact-head test results এবং failure/recovery review |
| Professional skills | ২১ profile; ১৮ `INTEGRATED_NOT_DEVICE_VERIFIED`, ৩ `MODEL_ASSISTED_TEXT_ONLY` | কোনো profile target-device verified নয় |
| Characters | ১২ generic registered profile; Normal/Dark lead identity, stable speaker/voice-profile IDs, persisted mode | Normal/Dark-এর তিন-জন করে canonical team roster, per-member persona/voice binding এবং avatar mapping active source-এ পাওয়া যায়নি; image asset নেই, monogram fallback আছে |
| TTS | voiceProfileId-ভিত্তিক offline voice lock, Normal/Dark bounded prosody, pause/stop playback guard | lead-character voice distinction-এর audibility এবং ছয় Board agent-এর distinct timbre/voice profile target device-এ যাচাই বাকি |
| Debate | ২–১২ participant; verified-ledger evidence/citation; local-only independent verifier; bounded evidence/transcript; incomplete transcript convergence blocked | Keystore recovery, audio interruption ও current-head tests pending |
| Debate persistence | Android Keystore AES-GCM encrypted storage, startup validation/recovery ও fail-closed handling | physical process-death recovery test pending |
| Board Meeting | আলাদা coordinator/store/meeting UI নেই; Phase 2 foundation now defines team-roster validation and character theme tokens | six-member authoritative roster import, coordinator/store/meeting UI, DI wiring, TTS/avatar events ও device acceptance বাকি |
| Permanent navigation | Chat, History, Settings | Board Room Chat থেকে contextual থাকবে |

## Phase 1 — implementation record (29 Dec 2026)

**State:** `IN_PROGRESS` · **Acceptance:** `NOT_ACCEPTED`  
**Latest source commit:** `1a6c6c7a618bb549d64a704113cd55481083214f`  
**Latest regression-test commit:** `70fac9035919575edad1a88cde8165d419e746a1`

### বাস্তবায়িত ও wired

- **১৬টি Specialist role:** canonical role → skill → engine mapping; AppContainer একই mapping দিয়ে worker adapter register করে।
- **Worker integrity:** bounded concurrency/task dispatch, task nonce/scope-bound verification receipt, timeout/cancellation/readiness এবং permission gate।
- **২১টি professional skill:** readiness classification-এ ১৮ engine-integrated-but-not-device-verified, ৩ model-assisted text-only; target-device verified zero।
- **Normal/Dark:** conversation-scoped persisted mode; Chat text/voice controls ও বাংলা/ইংরেজি explicit owner command; model-backed Chat request-এ persona directive। Tool, privacy ও approval authority সমান।
- **Character voice:** stable unique speaker/voice profile; offline-only Android TTS, per-profile installed voice lock, bounded persona prosody; একটিমাত্র compatible offline voice থাকলে shared timbre-কে সেভাবেই report করতে হবে।
- **Debate evidence:** কেবল owner-reviewed VERIFIED research ledger থেকে resolve হওয়া exact evidence ID; transcript citation marker ও stored evidence ID হুবহু মেলা বাধ্যতামূলক; project-জুড়ে ambiguous ID reject।
- **Independent verifier:** registered non-participant verifier persona; local-only model call; host-checked session-bound evidence IDs, structured affirmative verdict এবং complete transcript ছাড়া convergence হয় না। Truncated transcript, malformed/unknown-ID/stale/interrupted result block হয়। Semantic source-support assessment model-generated; এটি cryptographic proof of truth নয়।
- **Debate context bounds:** evidence field, aggregate evidence context ও verifier transcript context bounded; complete transcript review window-তে না ধরলে verifier pass করতে পারে না।
- **Debate recovery:** Android Keystore AES-GCM encrypted session storage; restored participant, speaker, timestamp, evidence ও verifier state revalidate; tampered/unauthenticated/unverified record fail-closed; interrupted audio replay হয় না।
- **Pause/stop:** playback generation guard queued TTS এবং stale verifier result discard করে।

### Targeted test source

সংযোজিত/সম্প্রসারিত JVM test source:
`AgentRoleSkillBindingsTest`, `SkillBackedSpecialistWorkerAdapterTest`, `SpecialistWorkerOrchestratorTest`, `ProfessionalSkillReadinessPolicyTest`, `AssistantCharacterModeCommandTest`, `CharacterVoicePolicyTest`, `CharacterPresentationCatalogTest`, `DebateSessionControllerTest`, `DebateSessionPersistenceTest`, `CreatorResearchDebateEvidenceResolverTest`।

**Execution result:** test source commit করা হয়েছে; কিন্তু এই branch-এর বর্তমান head-এ JVM tests **চালানো হয়নি**। Current-head Gradle compile, debug APK assembly, Android instrumentation বা physical-device test **চালানো হয়নি**। এই execution environment-এ JDK 21 আছে, কিন্তু Gradle executable, Android SDK বা checked-out repository নেই। GitHub Actions dispatch করা হয়নি; workflow manual final gate হিসেবে রাখা হয়েছে।

### বাকি Phase 1 acceptance gate

1. বর্তমান exact head-এ targeted Gradle JVM test চালিয়ে compile/test failure সমাধান।
2. DI, cancellation, persistence, task receipt, evidence lifecycle ও worker permission scope-সহ পূর্ণ branch diff-এর independent code review।
3. Android 11+ physical device-এ Keystore-backed Debate restore, process restart, offline Bangla TTS inventory/voice ID lock, playback interruption এবং বাস্তব audible character differentiation যাচাই।
4. প্রকৃত test/device receipt ledger-এ নথিভুক্ত করে explicit Phase 1 acceptance। এর আগে Phase 2A/2B independent foundation চলতে পারবে; Phase 2C runtime integration ও acceptance blocked থাকবে।

**Phase 2 foundation start:** roster-validation contract এবং Normal/Dark palette/motion token source/test যোগ করার কাজ শুরু হয়েছে। এগুলো production six-member roster বা live Board Meeting নয়। Debate-কে Board Meeting হিসেবে গণ্য করা যাবে না।

## বিদ্যমান CI evidence

- Workflow: Android foundation CI; manual `workflow_dispatch` only।
- সর্বশেষ আগে পর্যালোচিত historical run: #25 / run ID 52441576864; commit `93f97f8f67fbace402ce0da6ab5751094ca38c60`।
- ওই run-এ JVM unit tests ও debug APK assembly pass করেছিল।
- Android 11 instrumentation smoke-test compile-এ `NavigationAccessibilitySmokeTest.kt`-এর unresolved `assertExists` import-এ fail হয়েছিল; checksum/upload skip হয়।
- পরবর্তী source note-এ import সংশোধনের উল্লেখ আছে, কিন্তু active branch head-এর successful integrated CI run যাচাই করা হয়নি।
- নতুন three-phase implementation চলাকালে কোনো GitHub Actions run dispatch করা হয়নি।

## Phase gate

| Phase | State | Completion evidence |
|---|---|---|
| 1 | IN_PROGRESS — NOT ACCEPTED | exact-head tests, independent review, physical-device proof ও explicit acceptance |
| 2 | EARLY_START — FOUNDATION ONLY; integration blocked | authoritative six-member roster, worker-backed coordinator, encrypted minutes/recovery, contextual UI/TTS/avatar, tests/review |
| 3 | BLOCKED | whole-app integration, security/performance/device acceptance, final CI, artifact/signing/rollback |

## স্থায়ী execution rule

1. এক সময়ে একটিই phase active হবে।
2. আগের phase-এর implementation, review, acceptance evidence ছাড়া পরের phase শুরু নয়।
3. Phase 1 ও 2 চলাকালে এবং Phase 3 implementation চলাকালে GitHub Actions dispatch নিষিদ্ধ।
4. Phase 3 implementation/pre-CI review শেষ হওয়ার পর একবার consolidated final CI/clean run।
5. কোনো profile, adapter, screen, test fixture বা documentation label-কে একা completion ধরা যাবে না।
6. API key, OAuth consent, Android permission, model weight ও device-side setup ছাড়া নির্ভরশীল capability verified দেখানো যাবে না।
