# DEADSHOT AI — Phase 1 ও Phase 2 Gap-Closure Report

**তারিখ:** 30 December 2026  
**Implementation branch:** `work/phase-1-2-closeout-fixes`  
**Base branch:** `execution/three-phase-plan`  
**বর্তমান acceptance:** Phase 1 — NOT ACCEPTED; Phase 2 — NOT ACCEPTED; Phase 3 — BLOCKED

## Executive result

Phase 1 ও Phase 2-এর source-level অসম্পূর্ণ কাজের একটি বড় অংশ বাস্তবায়ন করে পৃথক working branch-এ সংরক্ষণ করা হয়েছে। 3+3 specialist roster, বিদ্যমান skill registry, MasterBrain, worker permission boundary, Creator Research evidence ledger, TTS event synchronizer এবং encrypted Board store পুনর্ব্যবহার করা হয়েছে; নতুন parallel authority/permission system তৈরি করা হয়নি।

**এটি implementation handoff, acceptance certificate নয়।** বর্তমান branch-এর tests/build/device acceptance এখনো চালানো হয়নি।

## Phase 1 closure work

1. Existing six specialist profiles-এর unique speaker ID ও voice-profile ID test-এর পাশাপাশি six distinct persona-style assertion যোগ করা হয়েছে।
2. Motion runtime Android animator-duration scale, Power Saver mode এবং API 29+ thermal state পড়ে animation amplitude ও UI frame publication কমায়।
3. Animator scale শূন্য হলেও product-এর নির্ধারিত identity behaviour অনুযায়ী 12% bounded non-zero motion থাকে; Power Saver ও thermal state-ও intensity/frame cadence কমায়।
4. Eight preferred offline TTS slots-এর বাস্তব Bangla voice availability বা Normal/Dark audible distinction-এর device evidence তৈরি করা হয়নি; তাই voice acceptance এখনও pending।

## Phase 2 implementation

### Task-fit, chair ও agenda

- Conservative bilingual English/Bangla intent matching দিয়ে registered role নির্বাচন।
- Unmatched request হলে কোনো worker dispatch হয় না; unresolved item রাখা হয়।
- প্রতি member-এ সর্বোচ্চ আটটি distinct assigned skill।
- Deterministic owner-chaired scheduler; canonical roster order; নির্দিষ্ট N1/N2/N3 বা D1/D2/D3 target।
- Cross-team/mixed-team explicit target হলে সম্পূর্ণ round বাতিল; অন্য seat-এ fallback নয়।
- Persisted active/completed agenda checkpoint; owner follow-up-এর জন্য bounded নতুন checkpoint।
- Pause/Stop-এ active coroutine join করে member state reconcile করা; cancelled batch THINKING state-এ আটকে থাকে না।

### Trusted evidence ও verifier

- Board source ID Creator Research ledger-এ unambiguous, owner-VERIFIED record হিসেবে resolve হতে হবে।
- Reviewer identity ও review timestamp বাধ্যতামূলক এবং evidence digest-এ অন্তর্ভুক্ত।
- Worker turn কেবল meeting-এ attached source-কে `[EVIDENCE:id]` দিয়ে cite করতে পারবে।
- Non-participant `verifier` profile local-only MasterBrain route ব্যবহার করে transcript, claims, dissent, unresolved items ও exact draft minutes assess করে।
- Final minutes-এর জন্য agenda complete, verifier pass, transcript digest, owner-reviewed evidence/provenance digest এবং exact minutes text digest—সব মেলাতে হবে।
- যেকোনো transcript/agenda/note/source/minutes পরিবর্তনে আগের verification আর finalization-এর জন্য গ্রহণযোগ্য থাকে না।
- Source excerpt preview প্রথম 250 character; full stored excerpt hash দিয়ে bind করা হয়। Preview অসম্পূর্ণ হতে পারে, তাই verifier unsupported claim-কে unresolved রাখবে। Model-based verification factual truth-এর cryptographic proof নয়।
- Specialist skill batch-এ `FAILED`/`BLOCKED`/`TIMED_OUT` result বা result-count mismatch থাকলে agenda checkpoint আর advance করে না; unresolved/disagreement record হয়। Owner request >8,000 বা rendered worker prompt >12,000 characters হলে prompt truncate না করে reject করা হয়। Active/paused restored session-এ agenda consistency enforce হয়, legacy terminal session অক্ষুণ্ণ থাকে।

### Persistence ও UI

- Creator Research resolver একইভাবে AppContainer, Board controller, worker coordinator ও independent verifier-এ wired।
- Encrypted Board store schema v4; v2/v3 backward read আছে; legacy v2 evidence marker trusted source হিসেবে গ্রহণ করা হয় না।
- Board Room-এ agenda state, source attachment, decision/dissent/open-item note, verifier state, gated minutes এবং previous verified minutes।
- ছয় member-এর পৃথক procedural vector role emblem, active TTS speaker-এর playback aura, actual spoken turn থেকে live caption, TalkBack semantics।
- TTS playback indicator কেবল actual playback state active থাকলে pulse করে; এটি measured audio waveform নয়, lip-sync-ও নয়।
- Reduced motion/Power Saver/thermal state অনুযায়ী animation intensity ও frame pacing কমে।

## নতুন বা সম্প্রসারিত tests

- `BoardTaskFitSelectorTest`
- `BoardMeetingTurnSchedulerTest`
- `BoardMeetingVerificationTest`
- `MotionFrameClockTest`
- `BoardMeetingControllerTest` — agenda progression/follow-up
- `CharacterPresentationCatalogTest` — persona uniqueness
- `CreatorResearchDebateEvidenceResolverTest` — owner review provenance

Verifier minutes-এর shared 4,000-character limit+1 rejection test-ও source branch-এ আছে। Tests source branch-এ যোগ করা হয়েছে; **কোনো test run বা pass দাবি করা হচ্ছে না**।

## Diff summary

Base `execution/three-phase-plan` থেকে working branch-এ:

- **24টি file changed**
- Working branch base branch-এর চেয়ে ahead; exact commit count PR compare-এ live থাকে।
- নতুন source classes: `BoardTaskFitSelector`, `BoardMeetingTurnScheduler`, `BoardMeetingVerifier`
- Updated source surfaces: Board controller, coordinator, encrypted store, evidence resolver/model, DI, ChatViewModel, Board UI, motion runtime
- Added/expanded 7টি targeted test surface
- Updated canonical plan, phase specification, execution status ও ledger

## এখনও অসম্পূর্ণ / acceptance blocker

1. Exact branch HEAD-এ targeted JVM tests run ও failure fix।
2. Gradle compile এবং debug APK assemble।
3. Independent source review—worker concurrency, permission, role scope, evidence trust, cancellation, encrypted restore, TTS/voice, DI ও UI।
4. Android 11+ physical device-এ Keystore process-death recovery, eight Bangla TTS slot, actual audible timbre separation, interruption/playback, captions/TalkBack, font scale, Power Saver এবং thermal behaviour।
5. সম্পূর্ণ Chat hard-coded colour audit ও বাকি low-resource visual regression review।
6. Measured waveform/viseme animation কেবল platform data সমর্থন করলে; বর্তমান pulse waveform নয়।
7. Phase 1 এবং Phase 2-এর পৃথক explicit acceptance record।

## Verification ও CI

| Check | ফলাফল |
|---|---|
| JVM tests | NOT RUN |
| Gradle compile | NOT RUN |
| Debug APK assembly | NOT RUN |
| Android instrumentation | NOT RUN |
| Android 11+ device acceptance | NOT RUN |
| Eight Bangla offline TTS timbres | NOT VERIFIED |
| GitHub Actions | NOT DISPATCHED |

বর্তমান workflow file-এ শুধুমাত্র `workflow_dispatch` trigger আছে। CI usage রক্ষায় এই implementation turn-এ কোনো workflow dispatch করা হয়নি। Consolidated CI run তিন phase-এর implementation ও pre-CI review শেষ হওয়ার পরেই চালানো যাবে।

## Final decision

- Phase 1: source closure update complete; validation and device acceptance remain open.
- Phase 2: source gap-closure implementation complete for this increment; validation and device acceptance remain open.
- Accepted phases: **0/3**.
- Phase 3: **BLOCKED** until Phase 1 and Phase 2 are separately accepted.


**Application source baseline:** `422d8f7af0002b56312ee3d3de46e873797318a8`. Later commits after this SHA update the documentation/report only. Current GitHub compare (base `execution/three-phase-plan` → head `work/phase-1-2-gap-closure`) is the authority for the live ahead/behind count; no static commit count is embedded here.


### Final UI validation correction

Board minutes field-এ আগে `take(4,000)` থাকায় text field নীরবে oversized draft কেটে দিত। সর্বশেষ source commit `422d8f7af0002b56312ee3d3de46e873797318a8`-এ এটি সরানো হয়েছে: সম্পূর্ণ draft অক্ষুণ্ণ থাকে, live character count/error দেখায় এবং ৪,০০০ অতিক্রম করলে finalize বন্ধ থাকে। এই UI interaction এখনো Compose/device test-এ যাচাই করা হয়নি।


## ৩০ ডিসেম্বর ২০২৬ — অতিরিক্ত Phase 1/2 source gap closure

**বর্তমান working branch:** `work/phase-1-2-closeout-fixes`  
**সর্বশেষ source commit:** `2ebd1effb10b6e5eafb79b2706f6d4e9e7d953c5`

### Phase 1
- Android animator-duration setting পরিবর্তন, Power Saver broadcast, thermal-status listener এবং app resume-এ motion intensity পুনরায় গণনা হয়; Compose lifecycle শেষ হলে observer/listener সরিয়ে ফেলা হয়। Root UI ও frame clock একই monitor subscription ভাগ করে, duplicate receiver/observer তৈরি করে না।
- Motion intensity-এর জন্য pure policy যোগ করা হয়েছে; thermal level অনুযায়ী scale কমে এবং ১২% identity-motion floor অক্ষুণ্ণ থাকে।
- ২৫০ ms / ১,০০০ ms cycle-এর reduced-motion test-এ ভুল phase offset ঠিক করা হয়েছে। আগের offset-এ ফল ০.৫০ হতো, অথচ assertion ০.৫০-এর বেশি চাইছিল।
- Normal, Power Saver, thermal pressure, zero animator scale, combined pressure ও non-finite setting-এর জন্য ৬টি policy test যোগ হয়েছে।

### Phase 2
- `timeline_materializer`-এর English/Bangla task-fit signal যোগ করা হয়েছে এবং `timeline_editor` থেকে generic timeline signal সরানো হয়েছে। Timeline তৈরি/materialize এবং বিদ্যমান timeline edit/review এখন আলাদা role-এ route হয়।
- English materialization, Bangla scene-timeline creation এবং N2 timeline review-এর জন্য ৩টি routing regression test যোগ হয়েছে।
- Chat/Board-এর System Dashboard, readiness/network indicator, Motion status, Debate surface/status, character monogram, Orb approval indicator ও Board avatar foreground active theme surface/accent token, registered character accent এবং centralized semantic status-color token ব্যবহার করছে; সংশ্লিষ্ট composable-এ component-local fixed palette literal সরানো হয়েছে।

### যাচাইয়ের সীমা
নতুন test source যোগ/সংশোধন করা হয়েছে, কিন্তু JVM test, Gradle compile, APK assembly, instrumentation এবং Android 11+ physical-device validation **চালানো হয়নি**। GitHub Actions manual-only lock অনুযায়ী dispatch করা হয়নি। তাই Phase 1 ও Phase 2 **NOT ACCEPTED**, accepted phase ০/৩ এবং Phase 3 **BLOCKED** অপরিবর্তিত।
