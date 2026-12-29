# DEADSHOT AI — তিন-ফেজ বাস্তবায়ন অবস্থা

**কার্যকর পরিকল্পনা:** docs/THREE_PHASE_EXECUTION_PLAN_BN.md  
**কার্যকর শাখা:** execution/three-phase-plan  
**Source baseline:** implementation/v3.4-foundation — source inventory ও runtime wiring read-only inspection করা হয়েছে।

## সামগ্রিক অবস্থা

- পরিকল্পনা repository-তে সংরক্ষিত: **সম্পন্ন**
- Phase 1 — Core Intelligence, Specialist Agents ও Dual Character: **শুরু হয়নি**
- Phase 2 — Real Agent Board Meeting ও Full Capability Integration: **Phase 1-এর acceptance-এর অপেক্ষায়**
- Phase 3 — System-wide Hardening, Device Acceptance ও Release: **Phase 2-এর acceptance-এর অপেক্ষায়**
- Final CI/clean run: **LOCKED — তিনটি phase-এর implementation ও acceptance evidence সম্পূর্ণ না হওয়া পর্যন্ত চালানো যাবে না**

এই plan branch তৈরি ও নথি commit করা কোনো product implementation বা phase acceptance নয়। নতুন তিন-ফেজ পরিকল্পনায় accepted phase এখনো 0/3।

## Source inventory থেকে নিশ্চিত অবস্থা

| Component | Code-level evidence | Gap / acceptance needed |
|---|---|---|
| Master Brain | DI-তে একটি MasterBrain, ModelRouter ও local/optional provider | target device setup, runtime failover ও resource test |
| Agent roles | AgentRoleCatalog-এ ১৬টি role | role definition একা executable behaviour নয় |
| Worker adapters | AppContainer-এ ১৬টি SkillBackedSpecialistWorkerAdapter registration | linked skill readiness ও real engine execution যাচাই |
| Worker execution | সর্বোচ্চ ৩ concurrent worker; প্রতি dispatch-এ সর্বোচ্চ ১২ task | failure, timeout, cancellation, receipt ও data-scope integration |
| Professional skills | ২১ profile; ১৮ engine-integrated source path, ৩ model-assisted text-only | production/device acceptance অসম্পূর্ণ |
| Characters | ১২ registered profile; Normal/Dark-সহ | avatarAssetId অনুপস্থিত; main chat character-mode control নেই |
| TTS | character ID অনুযায়ী offline voice lock, Normal/Dark voice index selection এবং prosody | installed Bangla voice availability ও perceptual voice separation phone-এ যাচাই হয়নি |
| Debate | বাস্তব DebateRuntime, ২–১২ participant, UI card, Pause/Resume/Stop, independent verifier gate | session in-memory; app restart restore নেই; Debate turn evidence integration incomplete |
| Board Meeting | আলাদা BoardMeeting coordinator/store/meeting UI source পাওয়া যায়নি | Phase 2-তে build করতে হবে |
| Permanent navigation | Chat, History, Settings | Board Room Chat থেকে contextual থাকবে |

## বিদ্যমান CI evidence

- Workflow: Android foundation CI, manual workflow_dispatch-only।
- সর্বশেষ পর্যালোচিত পুরোনো run: #25 / run ID 52441576864; head SHA 93f97f8f67fbace402ce0da6ab5751094ca38c60।
- ওই run-এ JVM unit tests এবং debug APK assembly pass করেছিল।
- Android 11 instrumentation smoke-test compile-এ NavigationAccessibilitySmokeTest.kt-এর assertExists unresolved reference-এ fail হয়েছিল; APK checksum/upload ধাপ skip হয়েছিল।
- ওই failure-এর পর source documentation-এ সংশোধন করা হয়েছে বলে উল্লেখ আছে, কিন্তু বর্তমান source head-এ কোনো successful integrated CI run প্রমাণ পাওয়া যায়নি।
- নতুন execution/three-phase-plan branch তৈরির পর কোনো CI run dispatch করা হয়নি। এই নথি-commit automatic CI trigger করে না; workflow manual-only।

## Phase gate

| Phase | State | Start condition | Completion evidence |
|---|---|---|---|
| 1 | NOT_STARTED | Plan setup recorded | Agent/skill mapping, Normal/Dark ordinary Chat + voice, Debate verification, targeted tests, code review ও phase ledger |
| 2 | BLOCKED | Phase 1 accepted | Board Meeting with real worker roster, evidence-aware consensus/dissent, durable recovery, UI/voice integration, tests ও code review |
| 3 | BLOCKED | Phase 2 accepted | whole-app integration, security/performance/device acceptance, final CI/clean run, artifact/signing/rollback evidence |

## Rules

1. এক সময়ে একটিই phase active হবে।
2. আগের phase-এর completion evidence ও acceptance record ছাড়া পরের phase শুরু হবে না।
3. Phase 1 ও Phase 2 চলাকালে GitHub Actions dispatch করা যাবে না।
4. Phase 3-এর implementation ও pre-CI review সম্পূর্ণ হওয়ার পরেই final consolidated CI চালানো যাবে।
5. কোনো profile/adapter/screen নামমাত্র থাকলে Complete লেখা যাবে না।
6. External API key, OAuth consent, Android permission, model file বা device-side setup ছাড়া নির্ভরশীল capability-কে verified দেখানো যাবে না।
