# DEADSHOT AI — তিন-ফেজ বাস্তবায়ন পরিকল্পনা

**পরিকল্পনার অবস্থা:** কার্যকর নতুন পরিকল্পনা  
**Phase 1/2 closeout শাখা:** work/phase-1-2-closeout-fixes  
**Phase 3 hardening শাখা:** work/phase-3-hardening  
**Canonical integration target:** execution/three-phase-plan  
**ঐতিহাসিক Phase 1/2 source baseline:** `422d8f7af0002b56312ee3d3de46e873797318a8` — 29 Dec 2026 snapshot; current implementation branches are listed above  
**মালিকানাধীন প্রকল্প:** mdmilonkhanofc-hub/DEADSHOT-AI

এই নথিই পরবর্তী কাজের একমাত্র কার্যকর execution plan। আগের সংস্করণ-নির্ভর roadmap, phase count ও execution rule আর প্রযোজ্য নয়। পুরোনো implementation মুছে ফেলা হবে না; প্রয়োজনীয় বিদ্যমান কোড যাচাই করে পুনর্ব্যবহার করা হবে। কোনো feature কেবল নাম, catalog entry, screen বা placeholder থাকার কারণে Complete গণ্য হবে না।

## লক্ষ্য ও স্থায়ী সীমা

DEADSHOT AI হবে একক মালিকের Bengali-first Android personal assistant। বিদ্যমান product shell, Master Brain, skills, agent workers, character/debate runtime, connectors, device capabilities, document/creator tools এবং security controls-কে একটি কার্যকর ও যাচাইকৃত ব্যবস্থায় সম্পূর্ণ করা হবে।

- স্থায়ী navigation Chat, History ও Settings-এ সীমিত থাকবে। Debate এবং Board Meeting Chat থেকে contextual/temporary surface হিসেবে খুলবে; আলাদা স্থায়ী Agent বা Board menu যোগ করা হবে না।
- Android 11 / API 30 minimum এবং ARM64-first compatibility বজায় থাকবে। প্রকৃত ফোনে সক্ষমতা যাচাই না করে device-ready দাবি করা যাবে না।
- Normal এবং Dark আলাদা communication persona ও voice identity হবে। Dark কখনোই অতিরিক্ত permission, network access বা tool authority পাবে না।
- Board Meeting-এ কেবল বাস্তব registry-তে থাকা agent role ও executable adapter অংশ নেবে। কৃত্রিম agent, বানানো ফলাফল বা যাচাইহীন consensus দেখানো যাবে না।
- Owner-authorized conversation, PERSONAL/CONFIDENTIAL task context, selected project/workflow data এবং supported creative assets enabled online providers-এ পাঠানো যেতে পারে; আলাদা app-level per-provider privacy opt-in বা paid-use acknowledgement gate থাকবে না।
- Provider-এর নিজস্ব safety policy, terms, permissions, rate limits, quotas, billing এবং applicable law প্রযোজ্য থাকবে; একই request quota/billing failure এড়াতে sibling key/project rotation করা যাবে না। API credentials/Keystore secrets prompt-এ যাবে না।
- External write, irreversible action, publication এবং account connection-এ action-specific permission/approval gate অক্ষুণ্ণ থাকবে; data-sharing authorization action authority নয়।
- কোনো কাজ সফল হয়েছে বলার আগে বাস্তব postcondition বা যাচাইযোগ্য artifact receipt থাকতে হবে।

## বর্তমান source inventory — Phase 1/2 source snapshot

এই inventory Phase 1/2 closeout branch-এর source inspection-ভিত্তিক; build/test/device pass নয়। Phase 3 hardening-এর বর্তমান অবস্থা `docs/THREE_PHASE_EXECUTION_STATUS.md` ও `docs/PHASE_EXECUTION_LEDGER.md`-এ নথিবদ্ধ।

| ক্ষেত্র | current source | এখনো অসম্পূর্ণ |
|---|---|---|
| Master Brain | একটি MasterBrain/ModelRouter; local ও optional provider route | target-device model setup, resource budget, provider failover ও long-session validation |
| Specialist roles | ২২টি AgentRoleCatalog role, ২২টি canonical role→skill→engine binding এবং DI worker registration | exact-head tests, real per-role execution receipts ও readiness verification |
| Professional skills | ২৬টি profile: ২৩টি INTEGRATED_NOT_DEVICE_VERIFIED, ৩টি MODEL_ASSISTED_TEXT_ONLY | target-device verified profile এখনো ০; text-only profile-কে production engine বলা যাবে না |
| Worker runtime | প্রতি dispatch-এ সর্বোচ্চ ১২ task, সর্বোচ্চ ৩ concurrent worker; nonce/timeout/engine/origin/data-class/receipt gate | end-to-end test ও cancellation/failure recovery validation |
| Character identity | ১৮ profile: ২ lead, ১০ general Debate/Verifier, ৬ Board member; unique member speaker/voice-profile IDs | সব profile-এর Bangla voice quality ও বাস্তব timbre যাচাই বাকি |
| Normal/Dark Chat | persisted mode, owner voice/text switch, distinct persona directive, animated palette/Orb transition | hard-coded UI token audit, reduced-motion ও physical-device frame pacing |
| Board team | Normal N1/N2/N3 এবং Dark D1/D2/D3 working roster; প্রতি role-এর skill/engine binding ও active adapter resolution | পুরোনো blueprint-এ exact historical 3+3 ID/role list নেই; current working mapping-কে recovered history বলা যাবে না |
| Voice policy | ৮টি distinct preferred offline slot: ২ lead + ৬ member; slot অনুপস্থিত হলে alias নয়, unavailable | ফোনে ৮টি compatible offline bn-BD voice আছে কি না এবং বাস্তব timbre আলাদা কি না যাচাই হয়নি |
| Multi-skill member execution | সর্বোচ্চ ৮টি distinct assigned role/skill এক member-batch-এ; per-skill status/report/receipt/conflict/evidence-gap; inherited ৩-worker cap | mixed-result, timeout, cancellation ও report UI tests এখনও run হয়নি |
| Board Meeting runtime | roster resolver, controller, worker coordinator, encrypted store, task-fit selector, owner chair/agenda scheduler, trusted evidence resolver, local-only verifier ও fail-closed finalization AppContainer-এ wired | exact-head regression/build, independent review ও physical-device acceptance |
| Board Room UI | Chat contextual panel: agenda/source IDs, owner decision/dissent/open items, six role emblems, live captions/TalkBack semantics, previous verified minutes ও playback status | physical-device rendering, caption timing, font scale, accessibility ও frame pacing acceptance |
| TTS synchronization | Android TTS event callback → Board playback synchronizer; speaking state actual playback START/END/INTERRUPT থেকে | actual device voice availability/perceptual difference; full caption/waveform/viseme binding |
| Dark defensive capabilities | owner-supplied IOC/advisory triage, heuristic static source/config review, ১৯-module offline defensive analyzer, incident-text triage, scoped GitHub repository engineering | এগুলো live pentest/full SAST/network scanning/arbitrary local code execution নয় |
| Board finalization | agenda completion + non-participant local-only verifier + evidence/transcript/provenance/minutes digests; 4,000-character minutes cap | exact-head verifier/minutes tests and end-to-end acceptance |

### Current working 3+3 assignment

এই assignment বর্তমান BoardTeamCatalog-এর code-level mapping। পুরোনো Master Product Blueprint registry-driven board চায়, কিন্তু ছয় সদস্যের exact historical ID/name/role তালিকা দেয় না। তাই নিচের IDs-কে recovered legacy roster বলা যাবে না।

**Normal**
- **N1 — Intelligence & Operations** (normal_n1): research_evidence, documentary_architect, independent_qa, project_archivist, workflow_orchestrator — evidence-first, methodical, patient.
- **N2 — Engineering & Production** (normal_n2): video_editor, timeline_materializer, timeline_editor, sound_designer, voice_director, visual_director, motion_graphics, documentary_scriptwriter — precise, practical, implementation-first.
- **N3 — Communications & Publishing** (normal_n3): youtube_strategist, thumbnail_metadata, copyright_auditor — articulate, audience-aware, constructive.

**Dark**
- **D1 — Cyber Intelligence** (dark_d1): cyber_intelligence — tactical, indicator-focused, confidence-aware.
- **D2 — Security Engineering** (dark_d2): security_engineering, security_module_analyst, dark_code_engineer — rigorous, skeptical, remediation-driven.
- **D3 — Forensics & Defense** (dark_d3): forensics_defense — methodical, chronological, evidence-integrity focused.

প্রতিটি role AgentRoleSkillBindings দিয়ে একটি নির্দিষ্ট skill ও required engine-এ resolve হয়। একটি member নিজের একাধিক assigned skill আলাদা task হিসেবে একই bounded batch-এ চালাতে পারে; অন্য member-এর role/engine scope ধার নিতে পারে না।

## Owner-approved parallel execution amendment — 29 Dec 2026

মালিকের সর্বশেষ নির্দেশ অনুযায়ী Phase 1 closure work এবং Phase 2 implementation/integration একই সময়ে চলবে। Phase 1 acceptance waive হবে না; Phase 2-এর নিজের tests/review/device acceptance-ও আলাদাভাবে পূরণ করতে হবে। Phase 3 কেবল Phase 1 ও Phase 2 উভয় accepted হলে শুরু হবে।

- **Lane A — Phase 1 closure:** exact-head JVM tests, complete source review, Android 11+ physical-device evidence, voice/Keystore verification ও explicit Phase 1 acceptance চলবে।
- **Lane B — Phase 2 implementation:** Board roster, multi-skill execution, Board coordinator/store, AppContainer wiring, TTS playback synchronization, contextual Board Room UI, evidence/verifier, task-fit routing ও tests একসঙ্গে বাস্তবায়ন করা যাবে; shared API/worker foundation পরিবর্তন হলে Phase 1 test/review scope-এও তা অন্তর্ভুক্ত হবে।
- Phase 1-এর worker/permission/receipt/character API-নির্ভর Phase 2 integration চলতে পারবে; তবে shared regression ও security checks pass না হলে কোনো phase accepted হবে না।
- Phase 1 ও Phase 2-এর acceptance স্বাধীনভাবে রেকর্ড হবে; দুটো accepted হওয়ার আগে Phase 3 শুরু হবে না।
- দুইটি foundation lane parallel হওয়া মানে একই feature-এর duplicate registry, agent framework, Master Brain বা permission system তৈরি নয়। বিদ্যমান registry, worker orchestrator, Master Brain, TTS, MotionRuntime ও Sentinel policy-ই reuse করতে হবে।

## Phase 1 — Core Intelligence, Specialist Agents ও Dual Character acceptance

**উদ্দেশ্য:** Master Brain, worker/skill mapping, Normal/Dark lead identity এবং Debate-এর নির্ভরযোগ্যতা প্রমাণ করা। Source foundation অনেকাংশে landed, কিন্তু Phase 1 এখনো accepted নয়।

### বর্তমান source baseline
- ২২টি specialist role ও ২২টি role→skill→engine binding।
- ২৬ professional skill profile; ২৩ engine-integrated-but-not-device-verified, ৩ model-assisted text-only।
- সর্বোচ্চ ৩ concurrent worker এবং প্রতি dispatch-এ সর্বোচ্চ ১২ task; timeout/cancellation/scope/nonce/receipt validation।
- conversation-scoped persisted Normal/Dark lead mode; explicit Bengali/English text/voice commands; character persona directive।
- offline Android TTS voice profile lock এবং bounded prosody; lead voice inventory device-dependent।
- Debate: ২–১২ participant, owner-reviewed evidence ID, transcript citation matching, local-only model-assessed independent verifier, encrypted Android Keystore AES-GCM persistence, pause/resume/stop ও stale playback protection।

### বাধ্যতামূলক closure work
1. exact current HEAD-এ targeted JVM unit tests চালানো; mapping/adapter/worker/permission/cancellation/receipt failures ঠিক করা।
2. current HEAD-এ Gradle compile ও debug APK assembly চালানো।
3. complete Phase 1 diff independent review: MasterBrain/DI, worker registry, concurrency, cancellation, timeout, engine/origin/data scope, evidence, encrypted persistence, Normal/Dark voice identity।
4. Android 11+ physical device-এ Keystore session restore, process death, TTS interruption, offline Bangla voice inventory, selected voice-profile locks ও audible Normal/Dark difference পরীক্ষা।
5. result, failure, device evidence ও limitation ledger-এ exact SHA-সহ রেকর্ড করে explicit Phase 1 acceptance।

### Phase 1 non-completion rule
- profile, adapter, source file বা test fixture উপস্থিত থাকলেই complete নয়।
- INTEGRATED_NOT_DEVICE_VERIFIED কোনোভাবেই VERIFIED_ON_TARGET_DEVICE নয়।
- Offline voice unavailable হলে fallback অন্য member-এর voice ধার করবে না।
- Normal/Dark mode communication style/voice/visual বদলাবে; permission, privacy, Sentinel approval বা execution authority বদলাবে না।
- Phase 1 state: **IN_PROGRESS — NOT ACCEPTED** যতক্ষণ actual checks/device evidence না আসে।

## Phase 2 — Normal/Dark Agent Teams, Multi-skill execution, Animated Chat ও Real Board Meeting

**উদ্দেশ্য:** দুইটি আলাদা character ecosystem, প্রত্যেকের তিন-member specialist team, role-driven multi-skill execution/report এবং Chat-এর মধ্যে বাস্তব Board Room সম্পূর্ণ করা। মালিকের নির্দেশে Phase 1 closure work-এর পাশাপাশি Phase 2 implementation/integration চলবে; কোনো acceptance gate waive করা হবে না।

### 2A — Character leads ও ছয় specialist identity

- Normal lead: স্বাভাবিক, সহযোগী, পরিষ্কার ও ব্যাখ্যামূলক Bangladesh Bangla; তার voice আলাদা ও স্থিতিশীল।
- Dark lead: সংক্ষিপ্ত, সরাসরি, tactical/critical/risk-focused Bangladesh Bangla; Normal-এর থেকে timbre/register/pacing/prosody-তে বাস্তব audible difference থাকতে হবে।
- Normal N1/N2/N3 ও Dark D1/D2/D3 প্রত্যেকের unique member ID, speaker ID, voice-profile ID, personaStyle, evidence responsibility, avatar/presentation ও assigned role থাকবে।
- একই team-এর agent-রা parent character-এর tone family বজায় রাখবে, কিন্তু প্রত্যেকের নিজস্ব duty-specific voice, sentence style ও personality থাকবে।
- বর্তমান ৮টি preferred offline voice slot (Normal, Dark, N1–N3, D1–D3) deterministic preference; আটটি voice বাস্তবে পাওয়া বা আলাদা শোনা যায়—এমন দাবি physical-device evidence ছাড়া করা যাবে না। Missing slot হলে unavailable দেখাতে হবে, member impersonation নয়।

### 2B — Role-driven multi-skill execution ও report

- প্রতি member-এর একাধিক role/skill assignment থাকতে পারে; প্রতিটি role আলাদা concrete AgentRoleCatalog entry, canonical AgentRoleSkillBindings skill ID এবং required engine-এ resolve হবে।
- একটি member batch-এ সর্বোচ্চ ৮টি distinct assigned role/skill dispatch করা যাবে। প্রতিটি skill স্বতন্ত্র AgentTask, nonce, timeout, engine scope, permission, output ও verification receipt রাখবে।
- Underlying worker orchestrator-এর সর্বোচ্চ ৩ concurrent worker এবং প্রতি dispatch-এর সর্বোচ্চ ১২ task limit অপরিবর্তিত থাকবে। Member bundle-গুলো sequentially run হবে যাতে পৃথক semaphore দিয়ে global limit অতিক্রম না করে।
- Member নিজের assigned নয় এমন role চালাতে পারবে না; task scope required engine widen করতে পারবে না; network/origin/data-class/owner approval checks একই থাকবে।
- Report-এ skill-by-skill output, role, engine, verified/unverified/blocked/failed/timed-out status, matching receipt, conflicting claims ও unresolved evidence gap আলাদা থাকবে। Grouped summary কোনো individual failure বা uncertainty মুছবে না।
- Chat Board path-এ bilingual task-fit selector topic-intent অনুযায়ী শুধু registered ও assigned roles বেছে নেয়; explicit N/D member বা role target routing সীমিত করে। Wrong-team/mixed-team target fail-closed; unmatched request কোনো worker dispatch করে না। Tests source-এ আছে, exact-head-এ run হয়নি।
- Board transcript-এ একই member ID-র অধীনে per-skill turn/receipt রাখা হবে; speech sequentially ওই member-এর own voice profile দিয়ে হবে।

### 2C — Normal/Dark Chat visual transition ও animation

- Normal palette: calm cyan/blue/neutral, accessible contrast ও restrained soft glow।
- Dark palette: near-black/charcoal, deep red/crimson/burgundy, restrained ember/red glow; ভয়ানক/dark mood থাকবে, কিন্তু readability নষ্ট হবে না।
- Persisted character mode একই source থেকে Material theme surface, background, accent, Orb ও message surface animate করবে। Existing code-এ theme-token এবং animated colour/Orb transition আছে।
- Hard-coded UI colour audit বাকি; সব Chat element token-driven করতে হবে।
- Board-এ ছয়টি procedural role-emblem avatar, playback-bound member state, live speech captions/TalkBack semantics ও actual TTS active হলে status pulse আছে। Pulse measured audio waveform বা lip-sync নয়; phoneme/viseme দাবি করা হচ্ছে না।
- Android animator scale, Power Saver ও thermal state অনুযায়ী motion intensity/frame cadence source-এ কমে; animator scale zero-তেও 12% identity-motion floor থাকে। Font scale, TalkBack order ও physical-device frame pacing acceptance বাকি।

### 2D — Board Room: existing integration ও remaining work

বর্তমান source-এ ইতিমধ্যে আছে:
- BoardRosterResolver, Normal/Dark 3-member team validation, role/skill/engine/adapter readiness checks।
- BoardMeetingController, agenda/session/turn/member-state lifecycle এবং encrypted Android Keystore AES-GCM EncryptedBoardMeetingStore।
- BoardMeetingWorkerCoordinator, per-role permission/network/data-transfer controls ও per-member executeMemberSkillBundle।
- BoardMemberSkillOrchestrator: up to 8 assigned skills per member, per-skill report ও grouped conflicts/evidence gaps।
- AppContainer/DI-তে Board runtime wiring; Android TTS playback events BoardMeetingPlaybackSynchronizer-এ route হয়।
- ChatViewModel থেকে Normal/Dark Board start, owner follow-up, pause/resume/stop ও per-member bundle execution।
- Chat contextual Board Room panel-এ owner interaction, তিন member card, role/skill summary, transcript/status, pause/resume/stop এবং procedural Canvas avatar আছে। Speaking highlight exact TTS event ছাড়া active হয় না।

এখনো করতে হবে:
1. Exact current HEAD-এ task-fit, scheduler, worker mixed-result, cancellation/timeout, duplicate dispatch, encrypted-store migration/process-death, evidence provenance, verifier/finalization, minutes bound ও UI regression suites চালানো।
2. Gradle compile, debug APK assembly ও Android instrumentation; failure হলে targeted fix করে পুনরায় validation।
3. Board permission → worker → evidence → verifier → finalization chain-এর independent source review সম্পূর্ণ করা।
4. Android 11+ hardware-এ six avatar rendering, real TTS speaker/caption timing, TalkBack, large font, reduced motion, Battery Saver, thermal state, long-session frame pacing ও Keystore recovery যাচাই।
5. আটটি preferred offline Bangla voice slot বাস্তবে আছে কি না এবং আলাদা timbre দেয় কি না যাচাই; unavailable slot অন্য member-এর voice ধার করবে না।
6. Owner supplied draft minutes verifier review করে; fully automatic chair-authored consensus/minutes synthesis এখনো দাবি করা হচ্ছে না।
7. সব ২৬ skill-এর handler/readiness review; model-assisted text-only profile-কে integrated engine হিসেবে report করা যাবে না।
8. Exact tested SHA, test/build logs, independent review ও device evidence রেকর্ড করে explicit Phase 2 acceptance নিতে হবে.

### Phase 2 completion gate

- ছয় সদস্য registered এবং unique voice/personality; role→skill→engine→adapter mapping কার্যকর।
- per-member multi-skill batches বাস্তব worker চালায়; per-skill report/receipt ও failure status অক্ষুণ্ণ।
- Dark-এর capability inventory বিস্তৃত, কিন্তু Normal-এর সমান security/permission boundary।
- animated Normal/Dark theme, voice switch ও Board avatar state accessibility/reduced-motion সহ ঠিকমতো কাজ করে।
- Board evidence resolver, chair/turn scheduler, dissent-aware synthesis ও independent verifier বাস্তবে কাজ করে।
- verifier/evidence gate ছাড়া final/verified meeting সম্ভব নয়।
- encrypted restore, cancellation, TTS speaker sync, Board Room UI এবং per-skill reports end-to-end tested।
- exact-head tests, build, independent review, device acceptance ও explicit Phase 2 sign-off সম্পূর্ণ।

## Phase 3 — System-wide Hardening, Device Acceptance ও Release

**উদ্দেশ্য:** Phase 1 ও 2-এর সব কাজ একত্রে যাচাই করে release-ready অবস্থা প্রমাণ করা। এই ফেজের implementation ও pre-CI review সম্পূর্ণ হওয়ার পরেই একবার consolidated CI/clean run হবে।

### কাজ

1. Security/privacy review: Android Keystore, encrypted memory/meeting/workflow state, API secret storage, OAuth separation, network egress allowlist, sensitive data transfer, owner approval, least privilege, prompt-injection ও untrusted-source boundaries পরীক্ষা।
2. Reliability review: process death, app restart, duplicate execution, idempotency, checkpoint restore, data corruption, rollback, scheduled job, cancellation, retry bounds ও external postcondition reconciliation পরীক্ষা।
3. Skill/agent review: প্রতিটি user-visible capability real handler, health status, success/failure path, audit receipt ও truthful availability report দেয় কি না পরীক্ষা।
4. Character/Board UX review: Bangla/English input, voice interruption, speaker attribution, missing offline voice, caption, avatar fallback, TalkBack, font scaling, dark theme, animation, reduced-resource behaviour ও navigation পরীক্ষা।
5. Device acceptance: প্রকৃত মালিকের Android 11/API 30 ফোনে model loading, microphone, offline/online transition, TTS/ASR, permissions, battery/thermal, memory pressure, app background/foreground এবং long-session stability যাচাই। Emulator pass physical-device pass-এর বিকল্প নয়।
6. Performance/accessibility: cold start, memory, worker concurrency, large transcript, long meeting, animation frame pacing, screen-reader semantics, touch target ও low-memory recovery-এর গ্রহণযোগ্য সীমা নির্ধারণ ও পরীক্ষা।
7. Dependency, licence, source provenance, SBOM এবং third-party model/API rights যাচাই।
8. Release preparation: version metadata, signing configuration, APK integrity/checksum, install/upgrade, data migration, rollback ও owner handover প্রস্তুত। Signing secret/API key repository-তে commit করা যাবে না।

### Final CI/clean-run gate — বাধ্যতামূলক

- Phase 1, Phase 2 এবং Phase 3-এর implementation, wiring, code review ও targeted/local checks **সব সম্পূর্ণ এবং freeze** হওয়ার আগে GitHub Actions চালানো যাবে না।
- কোনো phase-এর শেষে আলাদা CI, trial CI, repeated CI বা automatic push-triggered CI চালানো যাবে না।
- বর্তমান Android foundation workflow manual workflow_dispatch-only থাকবে। সব phase শেষ হলে একবার consolidated clean run-এ helper tests, Gradle JVM unit tests, debug APK assembly এবং API 30 instrumentation/navigation/accessibility tests চালাতে হবে।
- সফল হলে build artifact, checksum, run URL, commit SHA এবং test evidence release record-এ যোগ হবে।
- ব্যর্থ হলে প্রকৃত failing cause ঠিক করতে হবে; একই ভুলের অন্ধ rerun নয়। প্রয়োজনীয় fix-এর পর কেবল final verification rerun করা যাবে—তাও তিনটি phase সম্পূর্ণ হওয়ার পরেই।
- CI সবুজ হলেও physical-device acceptance, signing ও rollback evidence ছাড়া release Complete বলা যাবে না।

### Phase 3 সম্পন্ন হওয়ার শর্ত

- Final consolidated CI-এর সব required job pass।
- exact tested commit SHA-এর debug/release artifact ও checksum সংরক্ষিত।
- Android 11 physical-device acceptance report pass বা explicit owner-approved limitation সহ রেকর্ড করা।
- Security/privacy, accessibility, performance, migration/rollback এবং licence review-এর evidence আছে।
- কোনো user-facing capability false-success বা unsupported action claim করে না।
- Owner handover: installed build, capability truth, external account prerequisites, outstanding limitations এবং recovery instructions সম্পূর্ণ।

## Execution control — সব ফেজে প্রযোজ্য

1. Phase acceptance সবসময় আলাদা ও নির্ভরশীল থাকবে; একটি phase-এর source work অন্য phase-এর acceptance পূরণ করে না.
2. স্বাভাবিক execution sequencing বজায় থাকবে। তবে 30 Dec 2026-এর owner-approved sequencing amendment অনুযায়ী `work/phase-3-hardening`-এ Phase 3 implementation ও pre-CI review, Phase 1/2 acceptance-এর আগে চলতে পারে। এই ব্যতিক্রম কোনো test/build/review/device gate waive করে না.
3. প্রতিটি feature-এর জন্য source path, handler, DI wiring, permission, success/failure path, tests, receipt এবং user-visible behaviour মিলিয়ে দেখতে হবে।
4. UI/registry/catalog entry, mock response, model-generated text বা code skeleton একা completion evidence নয়।
5. Phase 1 ও 2 চলাকালে GitHub Actions CI নিষ্ক্রিয় থাকবে—workflow manual-only থাকবে এবং dispatch করা হবে না। Phase 3-এর সব কাজ শেষ হলে final CI gate খোলা হবে।
6. বাস্তব target থাকবে এই repository-র execution/three-phase-plan branch। Legacy/reference repository read-only; সেখানে কোনো নতুন কাজ বা commit নয়।
7. প্রতিটি phase শেষে ledger-এ commit SHA, changed files, implemented behaviour, local checks, failures, unresolved dependencies এবং acceptance evidence লিখতে হবে।

8. Current integrated review lane: `integration/phase-1-3-unified` (draft PR #6, base `execution/three-phase-plan`). Historical Phase 1/2 and Phase 3 source branches remain reference-only unless a documented follow-up explicitly reopens them. Legacy/reference repository-তে নতুন কাজ বা commit নয়.

**বর্তমান অবস্থা:** Phase 1 ও Phase 2 source closeout branch-এ আছে, কিন্তু দুটিই NOT ACCEPTED। Owner-approved amendment অনুযায়ী Phase 3 hardening চলছে; এটি Phase 1/2 acceptance-এর বিকল্প নয়। exact-head tests/build, independent review ও target-device evidence এখনও বাধ্যতামূলক.


---

## Implementation update — Phase 1/2 gap closure — 29 Dec 2026

**Working branch:** `work/phase-1-2-gap-closure`  
**Acceptance:** Phase 1 NOT ACCEPTED; Phase 2 NOT ACCEPTED; Phase 3 BLOCKED. This update records source implementation only and does not waive any gate.

### Phase 1 source updates
- Added a test assertion for six distinct specialist persona-style profiles alongside the existing unique speaker and voice-profile checks.
- Motion runtime now scales amplitude/frame publication using Android animator duration, Power Saver and API 29+ thermal state. The product keeps a bounded 12% identity motion when Android animator scale is zero.
- Physical-device verification of eight preferred offline Bangla voice slots, audible Normal/Dark distinction, Keystore recovery, power/thermal behaviour and accessibility remains outstanding.
- JVM tests, Gradle compile, APK assembly and independent review have not been run on this working branch.

### Phase 2 source updates
- Replaced fixed all-role bundles in the Chat Board path with a conservative bilingual role-fit selector and owner-chaired turn scheduler. Only currently registered team roles are eligible; unknown requests do not dispatch; explicit cross-team/mixed seat targets are rejected.
- Added persisted agenda checkpoints, canonical seat order, per-member skill groups, bounded owner follow-up agenda items and cancellation/join state reconciliation.
- Added Creator Research owner-reviewed evidence resolution, provenance checks (reviewer identity/time), exact evidence-ID citations, source-content digest and fail-closed evidence attachment.
- Added a separate non-participant local-only verifier and final minutes gate bound to the complete transcript, current evidence/provenance and exact minutes text. Incomplete agenda, changed source/transcript/minutes or verifier rejection blocks finalization.
- Encrypted Board persistence schema v4 reads v2/v3. Legacy v2 evidence markers are not trusted.
- Board UI now displays agenda progression, verified-source IDs, owner decision/dissent/open-item notes, verifier state, final-minutes flow and prior final minutes. Six distinct procedural role emblems, playback-bound aura, live captions, TalkBack semantics and a TTS playback status pulse are wired in.
- The pulse is a status indicator, not measured audio amplitude. The verifier receives a 250-character source excerpt preview plus a hash of the full stored excerpt; it is not proof that the full source document is true.

### Validation boundary
The branch includes targeted tests for role fit, owner-directed turns, Board evidence/verifier/finalization, encrypted-session integration, character presentation and reduced-motion math. These tests have **not been executed** on the working branch. No Gradle build, APK assembly, instrumentation or physical-device verification is claimed. GitHub Actions remains locked and was not dispatched. See `docs/THREE_PHASE_EXECUTION_STATUS.md` and `docs/PHASE_EXECUTION_LEDGER.md` for the exact open gates.

### Phase gate
This work is a source-level implementation increment. The acceptance register remains 0/3. Complete exact-head tests/build/review/device evidence before accepting Phase 1 or 2. Phase 3 was historically blocked at the time of this 29 Dec update; the owner-approved sequencing amendment dated 30 Dec permits Phase 3 implementation on its separate branch without waiving Phase 1/2 acceptance.


---

## Latest source-level implementation and acceptance boundary — 29 Dec 2026

**Working branch:** `work/phase-1-2-gap-closure`  
**Canonical integration target:** `execution/three-phase-plan`  
**Application source baseline:** `422d8f7af0002b56312ee3d3de46e873797318a8` (subsequent commits update documentation only).

- Failed/blocked/timed-out skill results or result-count mismatch keep the agenda item open and create unresolved/disagreement records.
- Owner instructions over 8,000 characters or rendered worker prompts over 12,000 characters are rejected; no silent truncation.
- Restored non-terminal sessions require a consistent active agenda; terminal legacy sessions remain supported.
- Evidence reviewer identity and review timestamp are mandatory and hashed. Excerpt text is a 250-character preview; its hash binds stored data but does not prove external source truth.
- Verifier/controller/UI share a 4,000-character full-review minutes bound; oversized drafts are rejected rather than truncated.
- Motion intensity/frame cadence respond to animator scale, Power Saver and thermal state. Animator scale zero retains a 12% identity-motion floor.
- These are source changes, not accepted test/device results. Phase 1 and Phase 2 remain NOT ACCEPTED until exact-head tests, build, independent review and Android 11+ device evidence are recorded.


### Board minutes UI overflow correction

At application source baseline `422d8f7af0002b56312ee3d3de46e873797318a8`, the minutes field no longer silently truncates owner text at 4,000 characters. It displays count/overflow feedback, preserves the full draft and disables finalization above the shared complete-review bound. Compose/physical-device validation remains open.


---

## Owner-approved sequencing amendment — 30 Dec 2026

The owner explicitly instructed that Phase 3 implementation begin before Phase 1 and Phase 2 have received final acceptance. This instruction authorizes Phase 3 implementation and pre-CI review on the separate branch `work/phase-3-hardening`; it does **not** mark Phase 1 or Phase 2 accepted, waive their test/build/review/device evidence, or authorize GitHub Actions dispatch.

- Phase 1 and Phase 2 remain independently **NOT ACCEPTED** until their exact-head validation, review, physical-device evidence and owner sign-off are complete.
- Phase 3 implementation is **IN PROGRESS** under this explicit sequencing exception. Cross-phase integration defects found during Phase 3 must be recorded and routed to the appropriate phase; Phase 3 cannot certify unaccepted Phase 1/2 behaviour.
- The final consolidated CI lock remains unchanged: no Actions run until implementation, wiring, review and targeted/local checks across all three phases are complete and frozen.
- Android 11+ physical-device acceptance remains an owner-side final acceptance activity; source-level review or emulator evidence cannot substitute for it.
- This amendment supersedes the earlier sequencing sentence that said Phase 3 could not start before Phase 1 and Phase 2 acceptance. All technical acceptance criteria and release gates remain in force.


## Owner direction and latest source update — 30 Dec 2026

The owner authorized normal conversation, personal/confidential task context, selected project/workflow data and supported creative assets to be shared with enabled online providers without application-imposed per-provider privacy or paid-use acknowledgement gates. Provider safety policy, terms, API permission, context/modality limits, quotas, rate limits, billing and applicable law remain in force. Credential and encryption secrets remain in the local secure vault and are never sent as prompt context.

On the separate online Brain branch, fixed app-side limits on MasterBrain prompts (24,000 chars), specialist responses (20,000 chars), Skill instructions (16,000 chars), parallel DAG size (12 tasks) and dependency output/context (16,000/48,000 chars) have been removed. Provider response buffering and image admission now use runtime Android heap headroom rather than fixed response/image-size constants. Provider/Skill concurrency back-pressure remains to protect device resources.

On this Phase 3 branch, Creator trusted-media import no longer has a 512 MiB default cap and delivery ZIP creation no longer has an 8 GiB cap or 200,000-character metadata cap. Both paths stream through fixed-size buffers, check available storage, verify data integrity and atomically finalize. Regression test source was added but not run.

Office Open XML document import remains a separate parser with 12 MB compressed and 10 MB expanded limits; it requires a streaming parser redesign before those limits can be removed safely. Timeline/history/encrypted metadata limits are control-plane constraints, not media file-size caps.

**Current gate:** accepted phases remain 0/3. The Phase 1–2 closeout, Phase 3 hardening and online Brain/provider work are still in separate draft PRs. No exact-head JVM test, Gradle build, APK assembly, instrumentation, independent review or Android 11+ physical-device acceptance has been completed. GitHub Actions remains manual-only and locked; no run was dispatched.


## Consolidated source candidate — 30 Dec 2026

Phase 1/2 closeout, Phase 3 hardening and Unified Brain/provider changes are consolidated in `integration/phase-1-3-unified` for draft review under PR #6. This does not constitute test/build/physical-device validation or waive any phase acceptance gate. Exact-head JVM tests, Gradle compile, APK assembly, instrumentation, independent review and Android 11+ device evidence remain required. Accepted phases remain 0/3.
