# DEADSHOT AI — তিন-ফেজ বাস্তবায়ন পরিকল্পনা

**পরিকল্পনার অবস্থা:** কার্যকর নতুন পরিকল্পনা  
**বাস্তবায়ন শাখা:** execution/three-phase-plan  
**কোডের ভিত্তি:** implementation/v3.4-foundation শাখার বিদ্যমান Android/Kotlin source  
**মালিকানাধীন প্রকল্প:** mdmilonkhanofc-hub/DEADSHOT-AI

এই নথিই পরবর্তী কাজের একমাত্র কার্যকর execution plan। আগের সংস্করণ-নির্ভর roadmap, phase count ও execution rule আর প্রযোজ্য নয়। পুরোনো implementation মুছে ফেলা হবে না; প্রয়োজনীয় বিদ্যমান কোড যাচাই করে পুনর্ব্যবহার করা হবে। কোনো feature কেবল নাম, catalog entry, screen বা placeholder থাকার কারণে Complete গণ্য হবে না।

## লক্ষ্য ও স্থায়ী সীমা

DEADSHOT AI হবে একক মালিকের Bengali-first Android personal assistant। বিদ্যমান product shell, Master Brain, skills, agent workers, character/debate runtime, connectors, device capabilities, document/creator tools এবং security controls-কে একটি কার্যকর ও যাচাইকৃত ব্যবস্থায় সম্পূর্ণ করা হবে।

- স্থায়ী navigation Chat, History ও Settings-এ সীমিত থাকবে। Debate এবং Board Meeting Chat থেকে contextual/temporary surface হিসেবে খুলবে; আলাদা স্থায়ী Agent বা Board menu যোগ করা হবে না।
- Android 11 / API 30 minimum এবং ARM64-first compatibility বজায় থাকবে। প্রকৃত ফোনে সক্ষমতা যাচাই না করে device-ready দাবি করা যাবে না।
- Normal এবং Dark আলাদা communication persona ও voice identity হবে। Dark কখনোই অতিরিক্ত permission, network access বা tool authority পাবে না।
- Board Meeting-এ কেবল বাস্তব registry-তে থাকা agent role ও executable adapter অংশ নেবে। কৃত্রিম agent, বানানো ফলাফল বা যাচাইহীন consensus দেখানো যাবে না।
- Personal/confidential তথ্যের network transfer, external write, irreversible action এবং account connection-এ বিদ্যমান owner-approval ও security gate অক্ষুণ্ণ থাকবে।
- Free-only বা user-approved provider policy বজায় থাকবে; নীরবে paid fallback নয়।
- কোনো কাজ সফল হয়েছে বলার আগে বাস্তব postcondition বা যাচাইযোগ্য artifact receipt থাকতে হবে।

## বর্তমান source inventory — পরিকল্পনার শুরুর অবস্থা

নিচের তথ্য implementation শাখার source inspection থেকে নেওয়া। এগুলো source-level evidence; সর্বশেষ source commit-এ build, CI বা physical-device acceptance সফল হয়েছে—এমন প্রমাণ নয়।

| ক্ষেত্র | বর্তমানে পাওয়া গেছে | প্রকৃত সীমাবদ্ধতা |
|---|---|---|
| Master Brain | একটি Master Brain ও provider routing | target phone-এ model setup, real failover ও resource performance যাচাই বাকি |
| Agent role catalogue | ১৬টি specialist role | role catalogue নিজে executable agent নয় |
| Specialist workers | ১৬টি SkillBacked worker adapter DI-তে নিবন্ধিত | adapter-এর ফলাফল সংশ্লিষ্ট skill readiness, engine ও permission-এর ওপর নির্ভরশীল |
| Worker orchestration | একসঙ্গে সর্বোচ্চ ৩টি worker; একটি dispatch-এ সর্বোচ্চ ১২টি task | cancellation, failure, timeout, dependency এবং evidence handling end-to-end যাচাই বাকি |
| Professional skills | ২১টি profile; ১৮টি engine-integrated source path, ৩টি model-assisted text-only path | integrated source path মানেই device-verified production capability নয় |
| Character profiles | ১২টি registered profile; Normal ও Dark অন্তর্ভুক্ত | profile-গুলোর avatar asset ID খালি; সব চরিত্রের বাস্তব voice quality যাচাই হয়নি |
| Normal/Dark TTS | character ID-ভিত্তিক offline voice lock ও prosody selection | ফোনে offline voice inventory ছোট হলে Normal/Dark একই base voice ব্যবহার করতে পারে; chat-এর স্বাভাবিক response এখনও Normal-এ যায় |
| Multi-character Debate | ২–১২ participant, evidence-driven session এবং প্রতি command-এ সর্বোচ্চ ২০ round | session state in-memory; app process restart recovery নেই; সাধারণ Debate turn-এ evidence ID বর্তমানে খালি যেতে পারে |
| Debate UI | Chat-এ Debate Room card, participant identity, active speaker, transcript, Pause/Resume/Stop | এটি Board Meeting নয় |
| Board Meeting | আলাদা meeting coordinator, board state store, chair/agenda workflow বা Board Meeting UI পাওয়া যায়নি | Phase 2-তে বাস্তবভাবে তৈরি করতে হবে |
| CI workflow | GitHub Actions manual workflow_dispatch-only | সর্বশেষ উপলভ্য পুরোনো run-এ JVM tests ও debug APK পাস, কিন্তু Android 11 instrumentation-test compilation ব্যর্থ হয়েছিল |

## Owner-approved parallel execution amendment — 29 Dec 2026

মালিকের সর্বশেষ নির্দেশ অনুযায়ী Phase 1 validation/acceptance lane এবং Phase 2-এর independent foundation lane একই সময়ে চলবে। এটি Phase 1 acceptance waive করে না এবং Phase 2 integration/acceptance আগে খুলে দেয় না।

- **Lane A — Phase 1 closure:** exact-head JVM tests, complete source review, Android 11+ physical-device evidence, voice/Keystore verification ও explicit Phase 1 acceptance চলবে।
- **Lane B — Phase 2 foundation:** Phase 1-এর unresolved implementation-এর ওপর নির্ভরশীল নয় এমন Board roster contract, character/agent voice identity contract, Normal/Dark dynamic theme token, animation contract, Board Room presentation model ও isolated tests এখনই তৈরি করা যাবে।
- Phase 1-এর worker/permission/receipt/character execution API-র ওপর নির্ভরশীল Board coordinator, durable meeting persistence, live TTS/audio binding ও integrated UI wiring Phase 1 acceptance না হওয়া পর্যন্ত integration-ready/accepted দেখানো যাবে না।
- Phase 2-এর final integration, end-to-end test, device acceptance ও acceptance decision Phase 1 explicit acceptance-এর পর হবে। Phase 3 Phase 2 acceptance-এর আগে শুরু হবে না।
- দুইটি foundation lane parallel হওয়া মানে একই feature-এর duplicate registry, agent framework, Master Brain বা permission system তৈরি নয়। বিদ্যমান registry, worker orchestrator, Master Brain, TTS, MotionRuntime ও Sentinel policy-ই reuse করতে হবে।

## Phase 1 — Core Intelligence, Specialist Agents ও Dual Character সম্পূর্ণ করা

**উদ্দেশ্য:** বিদ্যমান Master Brain, worker registry, skills, character profiles, voice এবং Debate runtime-কে একক নির্ভরযোগ্য foundation-এ আনা। এই ফেজে Board Meeting তৈরি হবে না।

### কাজ

1. Master Brain, AgentRoleCatalog, SpecialistWorkerRegistry, SpecialistWorkerOrchestrator, SkillBackedSpecialistWorkerAdapter, professional skill registry এবং DI wiring-এর পূর্ণ mapping তৈরি করতে হবে। ১৬টি role-এর প্রতিটির adapter কোন skill ও engine চালায়, তার health/readiness, permission scope এবং real output যাচাই করতে হবে।
2. model-assisted text-only capability-কে production engine হিসেবে দেখানো যাবে না। ২১টি professional skill profile-এর প্রতিটির জন্য input schema, registered handler, required engine, permission, positive/negative path, cancellation, timeout, retry/recovery এবং output verification contract নির্ধারণ ও কার্যকর করতে হবে।
3. Worker orchestration-এর task identity, execution nonce, timeout, output bound, concurrency, allowed-engine/origin, data-class restriction, cancellation propagation এবং task/output-bound verification receipt পরীক্ষা ও প্রয়োজনমতো সংশোধন করতে হবে। Adapter না থাকলে কাজকে fail-closed করতে হবে।
4. Normal/Dark-এর জন্য conversation-scoped character mode state তৈরি করতে হবে। Chat text, voice response, prompt/persona, speaker attribution ও UI একই active character অনুসরণ করবে। মালিকের স্পষ্ট voice/text command-এ mode পরিবর্তন হবে এবং session পুনরায় খোলার পর নির্ধারিত persistence policy অনুযায়ী state পুনরুদ্ধার হবে।
5. Normal হবে সহযোগী ও ব্যাখ্যামূলক; Dark হবে সরাসরি, সমালোচনামূলক ও counterargument-কেন্দ্রিক। দুই persona-র tool permission, network permission, privacy policy এবং owner authority একই থাকবে।
6. প্রতিটি character-এর stable speaker ID, voice profile binding, offline voice lock, locale, prosody ও fallback record যাচাই করতে হবে। একই installed voice দিয়ে কাজ চললে UI বা report-এ আলাদা timbre দাবি করা যাবে না। X6812/Android 11-এ offline Bangla voice না পাওয়া গেলে সে সীমাবদ্ধতা সত্যভাবে দেখাতে হবে।
7. বর্তমান Debate Room UI ও ২–১২ participant runtime বজায় রেখে speaker-to-caption/audio synchronization, actual turn attribution, pause/resume/stop, app interruption এবং evidence attachment সম্পূর্ণ করতে হবে। প্রতি turn-এ source evidence না থাকলে বক্তব্যকে unverified হিসেবে রাখতে হবে; verifier কেবল host-validated source ID গ্রহণ করবে।
8. Character-এর visual asset, avatar/monogram fallback এবং accessibility label বাস্তব asset manifest-এর সঙ্গে bind করতে হবে। অনুপস্থিত avatar asset-কে ready দেখানো যাবে না।
9. নির্দিষ্ট JVM tests লিখে/সংশোধন করে registry uniqueness, all 16 worker role mappings, missing adapter, permission boundaries, timeout, parent cancellation, receipt mismatch, Normal/Dark state, TTS fallback, Debate transcript ও independent verifier gate পরীক্ষা করতে হবে। এগুলো targeted/local validation; GitHub Actions CI নয়।

### Phase 1 সম্পন্ন হওয়ার শর্ত

- ১৬টি role-এর প্রত্যেকটির বাস্তব adapter/skill mapping এবং readiness প্রমাণসহ নথিভুক্ত।
- Normal/Dark chat ও voice path end-to-end একই character state ব্যবহার করে।
- Character switch tool authorization বদলায় না; প্রত্যেক speaker-এর transcript ও voice attribution মেলে।
- Debate pause/resume/stop, interruption, evidence ও verifier logic নির্ভরযোগ্য।
- অনুপস্থিত engine, voice, avatar বা permission-কে সফল হিসেবে দেখানো হয় না।
- Phase 1-এর সব code review, targeted checks এবং evidence record সম্পূর্ণ।

Phase 1 acceptance-এর আগে Phase 2-এর কেবল independent foundation lane চলবে। Phase 2-এর runtime integration, DI wiring, live Board Meeting execution ও acceptance Phase 1 লিখিতভাবে accepted না হওয়া পর্যন্ত blocked থাকবে।

## Phase 2 — Real Agent Board Meeting ও Full Capability Integration

**উদ্দেশ্য:** Debate থেকে আলাদা একটি durable Board Meeting system তৈরি করা এবং agent, skill, memory, evidence, voice, UI ও execution runtime একসঙ্গে সংযুক্ত করা।

### Phase 2A — Character Teams, Voice Identity ও Capability Contract

- Normal এবং Dark-এর জন্য আলাদা তিন-সদস্যের agent team থাকবে (মালিকের নির্ধারিত product requirement)। প্রতিটি member-এর স্থায়ী character/member ID, unique speaker ID, unique voice-profile ID, team affiliation, role, skill/engine binding, communication/personality contract, voice/timbre/prosody, caption identity ও avatar/motion profile থাকবে।
- Normal team-এর তিন সদস্য Normal-এর সহযোগী/স্বাভাবিক tone-এর সঙ্গে সামঞ্জস্য রাখবে; কিন্তু প্রত্যেকের job-specific speech pattern, sentence length, vocabulary, reasoning role ও voice আলাদা হবে। Dark team-ও Dark-এর strategic/direct/critical identity বজায় রাখবে, কিন্তু তিন সদস্যের role/personality/voice পরস্পর স্বতন্ত্র হবে।
- Character lead-এর voice এবং তিন agent-এর voice আলাদা identity। Pitch/rate পরিবর্তন একা পৃথক voice প্রমাণ করে না; target device-এ পৃথক timbre/voice model না থাকলে অন্য member-এর voice ধার না করে unavailable দেখাতে হবে।
- **Roster source-of-truth:** six member ID/role mapping কেবল existing authoritative roster/registry থেকে import করতে হবে। বর্তমান inspected branch-এ Normal/Dark lead profile আছে, কিন্তু দুই team-এর ছয় member-এর canonical mapping নেই। তাই actual six-member mapping না পাওয়া পর্যন্ত test fixture বা অনুমানকে production roster করা নিষিদ্ধ।
- **Capability asymmetry:** Dark team-এর assigned capability set Normal team-এর চেয়ে বিস্তৃত হবে—বিশেষত advanced coding/engineering, source/repository analysis, secure code review, defensive cybersecurity, vulnerability/threat analysis, controlled security test, Git/CI/dependency/secret/SBOM audit এবং advanced technical investigation যেখানে বাস্তব engine/adapter registered ও ready। Normal team-এর ক্ষমতা তার বিদ্যমান skill/role inventory অনুযায়ী থাকবে। Role label বা prompt নিজে নতুন capability তৈরি করে না; প্রতিটি capability must resolve to an executable registered engine and pass readiness.
- Dark-এর বেশি capability মানে **বেশি authority নয়**। Normal/Dark উভয়ের জন্য একই Sentinel policy, least privilege, privacy/data-classification, owner approval, network allowlist, secure sandbox ও postcondition/receipt gate অপরিবর্তিত। অনুমোদনহীন intrusion, credential theft, stealth, persistence বা unauthorized access কখনো Dark power হিসেবে যোগ হবে না।
- Voice identity chain হবে `Board/Character Member → speaker_id → voice_profile_id → licensed TTS model/engine → audio segment → caption/avatar motion`। Bengali `bn-BD` default থাকবে; engine/model, locale, pronunciation, model checksum/license, offline/online status এবং fallback reason রেকর্ড করতে হবে।
- Normal ↔ Dark character switch voice command-এ হবে; পরবর্তী audio segment-এ নতুন voice profile কার্যকর হবে, চলমান sentence কেটে দেওয়া যাবে না। একই event stream theme, Orb, avatar, caption ও speech identity-কে synchronise করবে।

### Phase 2B — Character-aware Chat Visuals ও Motion

- Normal palette: calm, warm/neutral, clear and welcoming; existing DEADSHOT identity/contrast বজায় রেখে soft cyan/blue/neutral lighting.
- Dark palette: near-black, charcoal, deep red/crimson/burgundy এবং restrained ember/red edge glow; ominous cinematic feel, কিন্তু text readability ও accessibility অক্ষুণ্ণ।
- Character transition হবে animated palette/orb/avatar morph; colour, surface, border, glow ও motion একসঙ্গে transition করবে। fixed hard-coded Chat gradient আর active mode-কে ignore করতে পারবে না।
- Animation state real mode/runtime/playback event থেকে derive হবে। Random speaking/lip-sync/fake progress নয়; reduced-motion, battery/thermal low-power এবং accessibility fallback থাকবে।

### Phase 2C — Dual Board Room Experience

- Normal Board বা Dark Board ডাকা হলে Chat-এর ভেতরে contextual immersive Board Room খুলবে; permanent navigation item হবে না। নির্বাচিত Board-এর তিন বাস্তব member-এর তিনটি avatar seat এবং owner-এর নিজের interaction/turn area থাকবে।
- প্রতি member card-এ নাম, responsibility, avatar, voice identity, live state (listening/thinking/speaking/challenging/agreeing/disagreeing/blocked), turn order ও evidence status থাকবে।
- একজন member কথা বললে তার avatar/seat spotlight, waveform/viseme এবং caption একই speaker/event ID অনুসরণ করবে; বাকিরা listener/thinking state-এ থাকবে। owner কথা বললে board members listening state-এ যাবে। TTS unavailable হলে lip-sync/speaking animation হবে না।
- Owner text বা voice-এ agenda, প্রশ্ন, clarification ও interruption দিতে পারবেন। Meeting chair/host turn order, question routing, dissent, decision এবং action item পরিচালনা করবে; member-রা একই সময়ে parallel LLM process চালাতে বাধ্য নয়—device budget অনুযায়ী sequential turn ও bounded worker execution হবে।
- Meeting শেষে transcript, evidence, verified decisions, dissent/unresolved items, risks, minutes ও owner-approved action items persist হবে; Board Room বন্ধ হলে স্বাভাবিক Chat-এ ফিরবে।
- Board Meeting, Debate ও সাধারণ chat আলাদা domain/state/store/completion semantics রাখবে। Existing Debate-কে rename বা reuse করে Board Meeting বলা যাবে না।


### Board Meeting-এর প্রয়োজনীয় workflow

1. **Meeting setup:** মালিক Chat-এ voice বা text দিয়ে বিষয়/লক্ষ্য, agenda, constraints এবং প্রয়োজনীয় output বলবেন।
2. **Roster selection:** AgentRoleCatalog ও SpecialistWorkerRegistry থেকে প্রয়োজনীয় বাস্তব participant নির্বাচন হবে। কেবল active এবং উপযুক্ত adapter থাকা role অংশ নেবে। অকারণে সব role চালিয়ে ফোনের resource অপচয় করা যাবে না।
3. **Independent position:** participant-রা একই agenda-তে নিজেদের role অনুযায়ী আলাদা analysis, evidence এবং uncertainty দেবে। এক agent-এর উত্তর অন্য agent-এর প্রমাণ হিসেবে গণ্য হবে না।
4. **Challenge round:** সমালোচক/সন্দেহবাদী participant দুর্বল অনুমান, বিরোধ, safety ও alternative পরীক্ষা করবে। সংশ্লিষ্ট specialist-রা প্রশ্নের উত্তর দেবে।
5. **Evidence review:** source ID, exact excerpt, claim mapping, timestamp এবং provenance host-side যাচাই হবে। model-generated citation বা participant-এর assertion নিজে নিজে evidence নয়।
6. **Chair synthesis:** chair/coordinator agreement, disagreement, unresolved claim, risk এবং সিদ্ধান্তের বিকল্প একত্র করবে। বাস্তব disagreement মুছে ফেলা বা জোর করে unanimous consensus দেখানো যাবে না।
7. **Independent verifier:** verifier participant roster-এর বাইরে থাকবে এবং host-validated evidence ছাড়া meeting-কে verified consensus হিসেবে বন্ধ করতে পারবে না।
8. **Final minutes:** agenda, participant list, প্রতিটি position, evidence, বিরোধ, সিদ্ধান্ত, unresolved items এবং owner-approved next action সংরক্ষিত হবে।

### বাস্তবায়নের কাজ

- BoardMeeting domain model, participant/role binding, agenda, meeting state, turn/event, claim/evidence, decision, dissent, verifier receipt এবং minutes schema তৈরি করতে হবে।
- Board coordinator-কে SpecialistWorkerOrchestrator, MasterBrain, MissionRuntime, skill registry ও source-evidence store-এর সঙ্গে যুক্ত করতে হবে। Agent output ও execution receipt board record-এর সঙ্গে hash-bound থাকবে।
- Board session encrypted local persistence-এ রাখতে হবে। Process death, app restart, cancel, pause/resume, duplicate request, timeout, worker failure ও partial completion-এর পর নিরাপদ recovery থাকতে হবে।
- একই meeting-এর একই action দ্বিতীয়বার চালালে duplicate external side effect হতে পারবে না। Board discussion নিজে কোনো external action execute করবে না; action-এর জন্য আলাদা owner approval প্রয়োজন।
- Agent role থেকে board speaker identity-তে deterministic mapping রাখতে হবে। Audio TTS, avatar/identity card, active speaker, transcript ও caption একই member ID অনুসরণ করবে। কোনো member-এর voice unavailable হলে অন্য member-এর voice দিয়ে তাকে impersonate করা যাবে না।
- Chat থেকে ephemeral Board Room UI খুলবে। বাস্তব participant card, active/listening state, agenda, live transcript, evidence, dissent/consensus state, Pause/Resume/Stop এবং final minutes দেখাতে হবে। স্থায়ী নতুন navigation destination যোগ করা যাবে না।
- Debate ও Board Meeting আলাদা domain, session store, UI state এবং completion semantics ব্যবহার করবে। Debate-কে rename করে Board Meeting করা যাবে না।
- ২১টি professional skill-এর বাস্তব integration সম্পূর্ণ করতে হবে: engine-integrated source paths-গুলোর end-to-end readiness যাচাই এবং text-only roles-এর জন্য প্রকৃত engine/adapter তৈরি অথবা স্পষ্টভাবে scope-এর বাইরে রাখা। Board কোনো unavailable skill-কে available ধরে ডাকতে পারবে না।
- বাকি core capability path—document/PDF ingestion ও artifact validation, creator timeline/media export/QA, MCP/OAuth/connectors, GitHub, browser automation, Android owner-approved actions, memory/RAG ও scheduled workflow—একই permission, evidence, recovery এবং UI contract-এ সংযুক্ত করতে হবে। যেসব third-party account, API key, model weight বা Android permission মালিকের প্রয়োজন, সেগুলো আলাদা prerequisite হিসেবে রেকর্ড হবে; অনুমতি ছাড়া account action বা paid service ব্যবহার হবে না।
- Board roster-এর participant সংখ্যা ও worker concurrency device memory/thermal budget অনুযায়ী bounded হবে। ১৬টি role catalog-এ থাকা মানে প্রতিটি meeting-এ ১৬টি worker একসঙ্গে চালানো বাধ্যতামূলক নয়।

### Phase 2 সম্পন্ন হওয়ার শর্ত

- Board Meeting বাস্তব worker adapter চালায় এবং প্রতিটি result-এর role, evidence ও execution receipt traceable।
- chair/agenda, independent analysis, challenge, evidence review, dissent-aware synthesis ও independent verifier বাস্তবভাবে কাজ করে।
- Meeting restart/recovery, pause/resume/cancel ও encrypted minutes পরীক্ষা পাস করে।
- Board Room-এ UI/voice/transcript-এর speaker identity মেলে; unavailable participant/voice কখনো fabricated হয় না।
- Debate ও Board Meeting আলাদা থেকে end-to-end integrated।
- agreed skill ও capability inventory-তে প্রত্যেক item বাস্তবভাবে integrated অথবা স্পষ্টভাবে excluded with reason; কোনো skeleton-কে complete দেখানো হয় না।
- Phase 2-এর source review, targeted checks এবং acceptance evidence সম্পূর্ণ।

Phase 2-এর লিখিত acceptance না হওয়া পর্যন্ত Phase 3-এর release-hardening শুরু করা যাবে না।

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

1. এক সময়ে একটিই active phase। পরবর্তী phase শুরুর আগে আগের phase-এর সব কাজ, review, acceptance evidence ও ledger update শেষ করতে হবে।
2. কোনো phase অসম্পূর্ণ রেখে পরবর্তী phase-এর কাজ শুরু করা যাবে না; genuine external dependency থাকলে সেটি পরিষ্কারভাবে blocker হিসেবে লিখে রাখতে হবে।
3. প্রতিটি feature-এর জন্য source path, handler, DI wiring, permission, success/failure path, tests, receipt এবং user-visible behaviour মিলিয়ে দেখতে হবে।
4. UI/registry/catalog entry, mock response, model-generated text বা code skeleton একা completion evidence নয়।
5. Phase 1 ও 2 চলাকালে GitHub Actions CI নিষ্ক্রিয় থাকবে—workflow manual-only থাকবে এবং dispatch করা হবে না। Phase 3-এর সব কাজ শেষ হলে final CI gate খোলা হবে।
6. বাস্তব target থাকবে এই repository-র execution/three-phase-plan branch। Legacy/reference repository read-only; সেখানে কোনো নতুন কাজ বা commit নয়।
7. প্রতিটি phase শেষে ledger-এ commit SHA, changed files, implemented behaviour, local checks, failures, unresolved dependencies এবং acceptance evidence লিখতে হবে।

**পরবর্তী নির্ধারিত কাজ:** Phase 1 closure validation এবং Phase 2A/2B independent foundation implementation parallel; Phase 1 accepted হওয়ার পর Phase 2C runtime integration ও full acceptance.
