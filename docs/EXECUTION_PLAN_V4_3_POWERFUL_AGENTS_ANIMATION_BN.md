# DEADSHOT AI — শক্তিশালী ছয় এজেন্ট ও অ্যানিমেশন বাস্তবায়ন v4.3

**তারিখ:** ২৯ ডিসেম্বর ২০২৬  
**ভিত্তি:** v4.0 canonical architecture + v4.1 Agent Interaction addendum  
**Implementation branch:** `implementation/v3.4-foundation`

## ১. মালিক ও এজেন্টের কর্তৃত্ব

DEADSHOT AI একজন মালিকের ব্যক্তিগত সিস্টেম। মালিকই একমাত্র CEO ও চূড়ান্ত সিদ্ধান্তদাতা। ছয়টি মূল Personal Agent:
- NORMAL: NEXA, MUSE, PULSE
- DARK: FORGE, PHANTOM, ATLAS

প্রত্যেক এজেন্টের male character-presentation metadata, স্বতন্ত্র character identity, voice profile ID এবং animation profile ID আছে। NORMAL agent কখনো DARK-only skill পাবে না এবং কোনো capability inherit করে না। DARK agent-এর প্রতিটির explicit inherited backend-skill allowlist আলাদা; কেবল NORMAL agent-দের declared backend ID থেকে নির্বাচিত skill-ই inherit হয়। Parent Agent identity যুক্ত থাকলেই তার সব skill পাওয়া যায় না। Prompt-এ কোনো skill-এর নাম থাকলেই সেই capability তৈরি হয় না; execution-এর জন্য বাস্তব SkillRegistry adapter আবশ্যক।

Legacy Debate Characters এবং ১৬টি specialist worker adapter আলাদা subsystem হিসেবে থাকবে; Personal Agent-এর সঙ্গে তাদের identity বা memory মিশবে না।

## ২. শক্তিশালী role-specific prompt

`PersonalAgentIntelligence.kt`-এ:
- একটি shared owner-only doctrine: Bengali-first, bn-BD, Asia/Dhaka, factuality, uncertainty, security, least privilege ও auditability।
- প্রতিটি Agent prompt-এ ১০-ধাপের advanced reasoning loop: intent/constraint parsing, fact-assumption separation, dependency planning, exact skill matching, risk/privacy/cost/resource assessment, least-privilege routing, Sentinel-governed execution, independent postcondition verification, bounded recovery এবং evidence-based owner report।
- Delegation accountability, progress truth, Android resource/network discipline এবং private-memory/cloud prompt separation-এর স্পষ্ট operating contract।
- ছয়টি role-specific operating doctrine: NEXA personal executive, MUSE creative production, PULSE digital growth, FORGE software engineering, PHANTOM authorized cyber defense, ATLAS systems architecture।
- direct conversation, task execution এবং Boardroom-এর জন্য আলাদা prompt composer।
- conservative bilingual request classifier; সাধারণ প্রশ্ন direct conversation-এ থাকবে, স্পষ্ট action request registered skill workflow-এ যাবে।
- prompt-এ available skill allowlist এবং unconnected skill status দেখানো হয়।

Prompt কোনো adapter, permission, connector বা external access তৈরি করে না। Skill না থাকলে Agent-কে তা স্পষ্টভাবে বলতে হবে।

## ৩. Direct Agent conversation ও task execution

`PersonalAgentCommandRouter`-এ দুটি পৃথক route:
- CONVERSATION: Agent-এর private encrypted history কেবল `LOCAL_ONLY` model inference-এ ব্যবহৃত হয়। Local model না থাকলে context বাদ দিয়ে cloud-safe fallback চেষ্টা হয়; সেখানে কেবল বর্তমান owner turn ও Agent role থাকে, পুরোনো private memory থাকে না। Cloud fallback-ও বিদ্যমান PERSONAL data-consent gate-এর অধীন।
- EXECUTION: নির্বাচিত Agent-এর প্রকৃত SkillRegistry allowlist দিয়ে CommandDrivenWorkflowExecutor-এ কাজ পাঠায়। Executable task prompt API private conversation history গ্রহণই করে না; তাই AUTO cloud-capable task planner-এ Agent memory যুক্ত হয় না।

Workflow host-এর Sentinel, risk classification, owner approval, network allowlist, recovery, checkpoint এবং postcondition verification অক্ষত থাকে। Agent-ই ব্যবহারকারীর কাছে কথা বলে ও মূল কাজের দায়িত্ব রাখে; Main Brain inference/governance host হিসেবে কাজ করে, প্রতিটি সাধারণ conversation-এর মধ্যস্থতাকারী নয়।

Chat history-তে প্রতিটি Agent-এর message source আলাদা। Agent-এর private context আবার আলাদা AES-GCM encrypted memory partition-এ থাকে; প্রতিটি Agent-এর নিজস্ব Android Keystore key আছে। প্রতিটি partition-এ সর্বোচ্চ ৩২টি turn এবং প্রতি turn-এ ৪,০০০ character রাখা হয়। Context builder শুধু নির্বাচিত Agent-এর partition পড়ে। গুরুত্বপূর্ণ সীমা: সাধারণ Room Chat History database-কে এই পরিবর্তন encrypted করেনি; encryption দাবিটি Agent internal memory file-এর জন্য।

## ৪. Boardroom

তিনটি mode:
- `NORMAL_ONLY`: NEXA, MUSE, PULSE
- `DARK_ONLY`: FORGE, PHANTOM, ATLAS
- `MIXED`: উভয় স্তরের অনুমোদিত Agent

Boardroom-এ ১–৬টি discussion round, role-specific prompt, পূর্ববর্তী বক্তব্যের ওপর প্রতিক্রিয়া, disagreement, chairperson synthesis, minutes এবং proposed action plan থাকে। UI-তে এক সময়ে একজন active speaker দেখানো হয়। Boardroom আলোচনা বা consensus কোনো external action-এর অনুমোদন নয়। মালিকের পৃথক অনুমোদন এবং Sentinel policy অপরিবর্তিত। Owner Stop এখন সক্রিয় Boardroom coroutine/model inference cancel করে, TTS থামায় এবং session-কে STOPPED state-এ ফেরায়; কেবল stop flag দিয়ে দীর্ঘ inference শেষ হওয়ার অপেক্ষা করে না।

Chat flow থেকেই `@BOARDROOM NORMAL:`, `@BOARDROOM DARK:` বা `@BOARDROOM MIXED:` command ব্যবহার করা যায়। আলাদা permanent navigation item যোগ করা হয়নি।

## ৫. Animation Runtime

বিদ্যমান app-owned `MotionFrameClock` এবং Compose transition runtime ব্যবহার করা হয়েছে। Agent presence state:
`IDLE`, `ENTERING`, `LISTENING`, `THINKING`, `SPEAKING`, `WORKING`, `DELEGATING`, `WAITING`, `REPORTING`, `SUCCESS`, `ERROR`, `EXITING`।

বর্তমান UI animation:
- ছয়টি male procedural 2D portrait-এর জন্য পৃথক `PersonalAgentAnimationSpec`: unique effect, idle/orbit/speech cadence এবং bounded particle budget।
- layered radial holographic aura, reactor depth, independently rotating orbital arcs, role-specific particles এবং thinking/working/delegation scan sweep।
- shaded face/armor gradient, eye socket highlight, expressive brow, gaze, blink এবং role-specific insignia।
- বাস্তব Agent presence state অনুযায়ী breathing, speaking-reactive mouth cadence, listening, working, success ও error motion।
- App-owned frame clock-চালিত summon/entrance এবং EXITING fade/scale/translation path।
- message arrival, status label, Boardroom participant row ও turn entrance; active speaker-এর জন্য 104dp animated holographic stage এবং direct conversation-এ 96dp avatar focus।
- JVM test source-এ ছয়টি unique effect, profile bounds, male Agent mapping ও fallback যাচাই।
- Chat, History, Settings navigation অপরিবর্তিত; Agent ও Boardroom contextual surface হিসেবে খোলে ও বন্ধ হয়।

Avatar এখন layered, state-driven procedural animated 2D Compose Canvas portrait, 3D-style shading সহ; photorealistic/rigged 3D model নয়। Speaking motion বাস্তব SPEAKING presence অনুসরণ করে, কিন্তু Android TTS phoneme timing/amplitude না দেওয়ায় phoneme-level lip-sync নয়। অ্যানিমেশন কখনো বাস্তব task success বা permission approval না ঘটলে তা visual-এ সফল বলে দেখাবে না।

## ৬. Voice identity

Android TTS selector Personal Agent-দের offline voice name আলাদা করে lock করে; এক voice name একাধিক Personal Agent-কে দেওয়া যাবে না। ফোনে ছয়টি আলাদা compatible offline Bengali voice না থাকলে voice unavailable থাকবে, shared voice identity নীরবে ব্যবহার করা হবে না।
Settings-এ ছয়টি Agent-এর জন্য পৃথক installed offline Bengali voice বেছে নেওয়া, unique voice-name lock করা এবং role-specific sample Save & audition করার UI যোগ হয়েছে। এখন Agent-এর প্রথম conversation-এ voice স্বয়ংক্রিয়ভাবে assign হয় না; owner-কে explicit selection করতে হয়। TTS engine/locale বদলালে বা voice data সরলে setup state reassignment দেখায়।

Android TTS metadata নির্ভরযোগ্যভাবে speaker gender প্রমাণ করে না। স্বতন্ত্র voice ID, pitch বা speech rate একা male timbre-এর প্রমাণ নয়। তাই ছয়টি আলাদা offline male-sounding Bengali voice-এর owner audition ও approval বাস্তব ফোনে করতে হবে। কোনো bundled male Bengali voice pack উপস্থিত আছে বলে দাবি করা হচ্ছে না।

## ৭. Performance Intelligence

`PersonalAgentPerformanceTracker` এখন per-Agent:
- requests received, conversation replies ও execution requests;
- independently verified task count;
- completed-but-unverified task এবং blocked/approval-needed task;
- failed request, voice playback success/unavailable;
- average response latency ও সর্বশেষ response timestamp।

শুধু workflow-এর independent verification receipt থাকলেই verified task গণনা হয়। এগুলো বর্তমানে process-session counters; app process বন্ধ হলে reset হয়। Encrypted persistent analytics, long-term trend history, owner feedback score ও resource/energy attribution এখনো বাকি।

## ৮. এখনো অসম্পূর্ণ capability ও বাস্তব সীমা

Profile-এ বর্ণিত সব skill executable নয়। কেবল SkillRegistry-তে বাস্তবে নিবন্ধিত backend ID চালানো যায়। বর্তমানে সীমাবদ্ধতার উদাহরণ:
- PULSE-এর সাধারণ social media publishing, replies ও DM-এর পূর্ণ connector নেই; YouTube analytics কিছু অংশে যুক্ত।
- NEXA-এর কিছু calls/SMS/calendar/file workflow-এর dedicated Android adapter নেই।
- FORGE-এর local source editing, Android build/test/deploy pipeline সম্পূর্ণ connected নয়; GitHub repository skill কিছু কাজ করতে পারে।
- PHANTOM-এর dedicated pentest/scanner/sandbox adapter নেই; তাই active security test দাবি করা যাবে না।
- MUSE-এর সব video rendering/export ও creative media production engine প্রতিটি profile skill-এর জন্য connected নয়।
- ATLAS orchestration ও registered connectors ব্যবহার করতে পারে, কিন্তু arbitrary system privilege পায় না।

Dynamic specialist proposal/owner approval-এর পর registry-তে নতুন Agent তৈরি, সর্বোচ্চ ১২টি Agent registry, persisted performance analytics এবং full background employee lifecycle এখনো সম্পূর্ণ বাস্তবায়িত নয়। কোনো Agent নিজে privilege বাড়াতে বা নিজেকে registry-তে যোগ করতে পারবে না।

## ৯. Test ও release acceptance

Source-level validation এবং test code লেখা, actual Gradle test execution, emulator acceptance, Android 11 physical-device acceptance এবং release acceptance আলাদা ধাপ:
1. Final commit-এ consolidated JVM + Android instrumentation test run।
2. Target Android 11 device-এ install ও direct text/voice/Boardroom acceptance।
3. ছয়টি distinct male-sounding offline Bengali voice install, audition, owner approval ও lock।
4. Idle, speaking, task, background/foreground ও Boardroom animation-এ frame pacing, memory, battery ও thermal measurement।
5. Reduced-motion/low-resource behavior, TalkBack semantics, cancellation এবং exit-transition race যাচাই।
6. প্রতিটি skill adapter-কে registered ও independently verified না করা পর্যন্ত connected ঘোষণা নয়।
7. Ten-phase acceptance gate সম্পূর্ণ না হওয়া পর্যন্ত default `main` branch অক্ষত রাখা।

## ১০. Status semantics

এই branch-এ source change ও test cases যোগ করা হয়েছে। কিন্তু compile/test runner বা target Android device-এ final validation না হওয়া পর্যন্ত কোনো feature-কে build-verified বা device-verified বলা হবে না। UI, prompt বা adapter class থাকা মানেই end-to-end capability complete নয়।
