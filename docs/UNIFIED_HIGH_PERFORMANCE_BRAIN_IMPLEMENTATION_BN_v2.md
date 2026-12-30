# DEADSHOT AI — Unified High-Performance Brain v2.0

**তারিখ:** 30 Dec 2026  
**Current consolidated implementation branch:** `integration/all-features-2026-12-30` (PR #12; the original Brain branch is historical)  
**Integration base:** `main`  
**Status:** Source implementation in progress — **not accepted / not release-ready**

এই নথি বর্তমান source implementation এবং ভবিষ্যৎ expansion contract-এর বাস্তব অবস্থা রেকর্ড করে। Architecture-এ কোনো Skill, Character বা Board subsystem-কে নতুন করে duplicate করা হবে না।

## 1. Provider topology

Active Brain pool-এর নির্ধারিত endpoint:

- পাঁচটি পৃথক Gemini API slot: `gemini-slot-01` ... `gemini-slot-05`
- একটি shared Groq slot: `groq-shared`
- একটি on-device Local Brain: `local-llama.cpp`

বর্তমান `AppContainer`-এ `OpenRouterModelProvider` সক্রিয় provider pool-এ register করা আছে; owner credential ও enablement থাকলে account catalogue থেকে উপলভ্য model ব্যবহার করতে পারে। Cloudflare/DeepSeek-এর live adapter এই source tree-তে নেই।

### Four functional Groups

| Group | Primary assignment | Shared alternative |
|---|---|---|
| Group 1 — General Intelligence | Gemini 1 | Groq |
| Group 2 — Deep Reasoning & Research | Gemini 2 | Groq; Gemini 3 reserved for independent review |
| Group 3 — Coding & Engineering | Gemini 4 | Groq |
| Group 4 — Multimodal & Creative | Gemini 5 | Groq for supported text-only tasks |

Groq declares support for all four groups. It is not a second Gemini key and does not inherit Gemini quotas. Local Brain is shared as a fallback but remains text-only.

### Model defaults

বর্তমান default model identifiers Google-এর Interactions API documentation-এ প্রকাশিত identifier থেকে নেওয়া:

- Gemini 1: `gemini-helium` (low-latency general/agentic work)
- Gemini 2: `gemini-4-argon`
- Gemini 3: `gemini-3.5-flash-lite`
- Gemini 4: `gemini-helium`
- Gemini 5: `gemini-3.8-flash`

Provider model catalogue ও availability পরিবর্তনশীল। Settings-এ model ID owner-editable। Default model-এর জন্য workload-specific Interactions thinking level ব্যবহৃত হয়: Group 1 minimal, Group 2 high, Group 3/4 medium, independent review medium। Custom model ID-তে unsupported thinking level পাঠানো হয় না। Image input কেবল Group 4 slot এবং curated multimodal model allowlist-এ অনুমোদিত। অজানা/custom model ID-কে image-capable ধরে নেওয়া হয় না।

Gemini Developer API REST call uses `POST https://generativelanguage.googleapis.com/v1beta/interactions`, the `x-goog-api-key` header and `store=false`; the API key is bound to its Google AI Studio project. This is distinct from Vertex AI's project/location endpoint. Five Gemini slots use separate owner-provided key/project pairs.

References:
- https://ai.google.dev/gemini-api/docs/get-started
- https://docs.cloud.google.com/gemini/platform/models/google-models
- https://docs.cloud.google.com/gemini/platform/models/gemini/choosing-a-model
- https://docs.cloud.google.com/gemini/platform/models/capabilities/thinking

## 2. Account, key, owner data-sharing and billing

- প্রতিটি API key `ApiKeyVault`-এ Android Keystore-backed encrypted storage-এ থাকে; key SharedPreferences-এ রাখা হয় না।
- পাঁচ Gemini slot-এর account label ও project label আলাদা এবং non-empty না হলে slot enable হয়। Labels owner-entered metadata; প্রকৃত Google identity app স্বাধীনভাবে প্রমাণ করে না।
- Owner-approved data-sharing policy অনুযায়ী normal conversation, PERSONAL/CONFIDENTIAL task context, owner-selected project memory এবং supported image input enabled online provider-এ পাঠানো যায়। Per-provider privacy toggle বা app-level confidential-data block নেই।
- Separate paid-use acknowledgement gate নেই। Provider enablement key, model ID এবং Gemini slot-এর distinct account/project configuration-এর ওপর নির্ভর করে। Actual model availability, account billing, quota and API permissions provider-owned.
- এই সিদ্ধান্ত provider-এর নিজস্ব safety policy, terms, account control, quota, rate limit বা applicable law bypass করে না। DEADSHOT একই quota/billing failure এড়াতে sibling Gemini key/project rotate করবে না; failure handling পৃথক provider family ও Local fallback-এর নিজস্ব বৈধ eligibility মানবে।
- API keys, Android Keystore keys, refresh tokens ও authentication secrets কখনো prompt বা workflow context-এ যুক্ত হয় না; এগুলো dedicated secure vault/store-এ থাকে।
- HTTP 429 বা billing/quota rejection-এর পর একই request-কে sibling Gemini key/project-এ retry করা হয় না; ব্যর্থ slot নিজস্ব cooldown/hard-block পায়। Invalid credential failure কেবল সংশ্লিষ্ট slot-কে hard-block করে; অন্য স্বাধীনভাবে enabled provider-এর নিজস্ব policy/quota path বিবেচিত হতে পারে।

## 3. Online-first routing and execution

`ModelRouter` Group affinity, provider readiness, modality, health/cooldown এবং measured EWMA latency অনুযায়ী candidate সাজায়। Owner-authorized data scope-কে app-level cloud privacy gate হিসেবে ব্যবহার করে না। AUTO routing-এ eligible online Provider আগে; Local শেষ fallback। Internet validated না থাকলে cloud call skip হয়।

### Parallel execution

- `ParallelProviderCoordinator` dependency-aware DAG গ্রহণ করে; task-count এবং dependency-result character limits সরানো হয়েছে। Dependency text সম্পূর্ণ downstream request-এ পাঠানো হয়; provider-এর নিজস্ব context window চূড়ান্তভাবে নির্ধারণ করে request গ্রহণযোগ্য কি না।
- Provider network concurrency runtime back-pressure default 6; প্রতি Provider slot-এর request lock থাকে। এটি Android memory/network stability safeguard, prompt/file-size cap নয়।
- Provider load reservation synchronized, যাতে simultaneous task একই idle slot-এ অকারণে জমা না হয়।
- Dependent task সফল dependency result না পেলে চালু হয় না; dependency text untrusted data হিসেবে downstream যায়। প্রতিটি dependency-এর sensitivity downstream task-এ inherit হয়; metadata audit-এর জন্য রাখা হয়, owner sharing policy থাকায় এটি cloud block করে না।
- একই prompt সব Provider-এ broadcast করা হয় না।
- Existing Specialist Worker orchestration-এর Skill concurrency budget 3; TaskOrchestrator-এর fixed 16,000-character instruction rejection সরানো হয়েছে। Per-Skill mutex, cancellation, verification, owner-action approval ও Dynamic Skill manifest checks বজায় থাকে। WorkflowOrchestrator শুধু adapter-এর explicit `supportsConcurrentExecution` opt-in থাকা independent step-গুলো parallel wave-এ dispatch করে; Dynamic Skill-এর ক্ষেত্রে owner-approved manifest-এর `parallelExecutionSafe`-ও true হতে হবে। অন্য Skill sequential থাকে। Cloud request concurrency ও device Skill concurrency আলাদা resource budget।
- `MasterBrain.generateParallel` coordinator expose করে। Workflow-generated plan থেকে সব provider subtasks স্বয়ংক্রিয়ভাবে তৈরি/dispatch করার end-to-end planner এখনো acceptance পায়নি; তাই coordinator-এর অস্তিত্বকে automatic six-provider fan-out-এর প্রমাণ বলা যাবে না।

### Streaming

Gemini/Groq native stream interface আছে। Command planner visible prose stream করে, কিন্তু `<DEADSHOT_WORKFLOW_PLAN>` marker ও JSON payload UI-তে প্রকাশ করে না। Stream-এর প্রথম visible text-এর পরে provider বদলালে partial response জোড়া লাগানো হয় না; failure-কে partial বলে দেখানো হয়।

## 4. Local Brain and device resource limits

বর্তমান repository implementation Qwen2.5-1.5B GGUF profile ব্যবহার করে; এটি text-only। Model owner action ছাড়া download হয় না, partial download resumable, final file GGUF header ও SHA-256 যাচাইয়ের পরে install হয়। Installed model first local request-এ lazy-load হয়; Android ComponentCallbacks2 low-memory/background trim signal-এ model asynchronously unload করে।

- RAM admission model size, working set, context, runtime, UI ও audio reserve ধরে হিসাব করে।
- Context budget 2,048–4,096 token।
- Local inference serialized; load/unload/inference একই engine mutex দিয়ে নিয়ন্ত্রিত। Memory trim-এ unload বর্তমান inference শেষ হওয়ার পর lock নিয়ে চলে।
- Model file maximum 1.5 GiB; import/download-এর পরে অন্তত 1 GiB free storage reserve রাখতে হয়।
- 6 GB RAM Infinix target phone-এ প্রকৃত inference, peak PSS, thermal ও দীর্ঘ session acceptance এখনো সম্পন্ন হয়নি। বর্তমান RAM estimate device acceptance নয়।

## 5. Skill, Agent, Character and Board integration

### Dynamic Skills

`DynamicSkillRegistry` encrypted manifest lifecycle রাখে: REGISTERED → NEEDS_SETUP / PENDING_OWNER_APPROVAL → ACTIVE, এবং SUSPENDED/RETIRED। ACTIVE হওয়ার জন্য compiled host adapter, independent verifier identity/version, dependency readiness, health check এবং প্রয়োজনীয় owner approval আবশ্যক। Model-generated script বা arbitrary executable code register/execute করা যায় না।

Dynamic Skill-এর `groupAffinity`, capabilities, permission IDs, sensitivity, offline behavior, dependencies, resource budget ও verification contract থাকে। `TaskOrchestrator` manifest-এর minimum sensitivity অনুযায়ী BrainTask-এর sensitivity upgrade করে; downstream model-backed adapter-কে সেই effective sensitivity মানতে হবে। Group affinity manifest-এ সংরক্ষিত; সব future adapter-এ affinity routing বাধ্যতামূলকভাবে propagate করা এখনো end-to-end acceptance-এর বিষয়।

### Future Skill families

বর্তমান 26 profile কোনো hard limit নয়। নতুন Skill একই manifest/lifecycle contract ব্যবহার করে যুক্ত হবে। ভবিষ্যৎ family-গুলোর মধ্যে Personal Assistant, Communication, Research, Office, Coding, Device/Android, Browser, Audio, Image, Video, Creator, Publishing, Knowledge/RAG, Security, Workflow/Automation এবং External Integration/MCP থাকবে। এগুলো ভবিষ্যৎ scope; বর্তমান source বা device acceptance হিসেবে গণ্য নয়।

### Existing Skills and Specialists

বর্তমান catalog-এর 26 Professional Skill Profile ও 22 Specialist Role সংরক্ষিত। Profile/adapter থাকা মানেই target device-এ verified নয়। তিনটি text-only model-assisted profile কোনো media rendering, publishing, live retrieval বা device operation করতে পারে না।

### Dual Character and Board Meeting

Normal/Dark lead, পৃথক persona/context, ছয় Board member (N1–N3, D1–D3), role-to-skill mapping, owner-chaired Board Meeting, evidence resolver, encrypted meeting store, local-only independent verifier এবং contextual Board UI existing implementation থেকে reuse করা হয়। নতুন Brain কেবল shared provider/worker infrastructure দেয়; Character/Board permission boundary বদলায় না।

## 6. Data integrity and recovery

- AI Provider শুধু output প্রস্তাব করে; authoritative data write করে না।
- Skill handler permission ও risk gate পেরিয়ে host-side কাজ করে।
- Verification receipt Task ID, Skill, action, owner approval, execution nonce, sensitivity, input digest ও output digest একসঙ্গে bind করে। Workflow dependency-তে sensitivity inherit হয়; resume-এর সময় stored execution proof পুনরায় যাচাই হয়।
- Room, encrypted memory, mission, Board/Debate ও provider credential store তাদের dedicated persistence boundary বজায় রাখে।
- `AtomicArtifactWriter` app-owned ordinary generated artifact-এর জন্য DI-তে expose করা হয়েছে। এটি create-only/update-with-expected-SHA, idempotency receipt, process lock, same-directory temp file, fsync, atomic rename ও read-back digest ব্যবহার করে।
- Creator timeline, Board/Debate, Room ও Keystore store-কে AtomicArtifactWriter দিয়ে প্রতিস্থাপন করা হয় না।
- Atomic writer সব existing artifact Skill-এ migrate হয়েছে—এমন দাবি করা হচ্ছে না।

## 7. Current implementation mapping

| Component | Source location / status |
|---|---|
| Five Gemini slots + Groq config | `core/providers/UnifiedProviderConfiguration.kt` |
| Gemini Interactions adapter | `core/providers/GeminiModelProvider.kt` |
| Groq Chat Completions adapter | `core/providers/GroqModelProvider.kt` |
| Encrypted API key vault | `core/security/ApiKeyVault.kt` |
| Online-first Group-aware routing | `core/brain/ModelRouter.kt` |
| Runtime health/EWMA/cooldown | `core/brain/ProviderRuntimeMetrics.kt` |
| Parallel provider DAG | `core/brain/ParallelProviderCoordinator.kt` |
| Master Brain + streaming | `core/brain/MasterBrain.kt` |
| Chat planner streaming gate | `core/workflow/CommandDrivenWorkflowExecutor.kt` |
| Dynamic Skill lifecycle | `core/skills/DynamicSkillRegistry.kt` |
| Atomic artifact commit | `core/data/AtomicArtifactWriter.kt` |
| DI and provider pool | `di/AppContainer.kt` |
| Provider settings and live preview | `ui/DeadshotApp.kt` |

## 8. Known incomplete work and acceptance gates

এই implementation branch-এর বর্তমান source increment-কে complete/release-ready বলা যাবে না।

1. Exact-head JVM tests have not been executed after the latest edits.
2. Gradle compile and debug APK assembly have not been run.
3. No Android instrumentation or target-device test has been run.
4. Five real Gemini keys and the Groq key have not yet been configured by the owner; live account identity, model access, quota and billing cannot be verified.
5. No hard USD spend cap is enforced by the app.
6. Six-provider network fan-out has unit-test source, but not an executed test result or real provider quota benchmark.
7. Group 2-এর dedicated Gemini 3 independent-review route এখন optional `MasterBrain.generateWithIndependentReview()` API দিয়ে wired; তবে Task Planner, Board Meeting ও Workflow থেকে স্বয়ংক্রিয় invocation এখনো wired/accepted নয়। Automatic workflow-to-provider DAG decomposition-ও বাকি।
8. Dynamic Skill group affinity propagation এবং manifest sensitivity সব model-backed host adapter-এ propagate করা require tests/integration.
9. AtomicArtifactWriter is exposed but not every generated-artifact Skill uses it.
10. Dual Character/Board Meeting existing source has not been re-accepted on this exact HEAD.
11. Local Qwen2.5-1.5B RAM, Bengali/Banglish/English quality, tool planning, thermal and offline acceptance remain pending.
12. Phase 1 and Phase 2 acceptance remain independent; Phase 3 remains blocked until both are accepted.
13. Safe public-only response cache, speculative inference and universal parallel-result aggregation are not implemented; duplicate provider fan-out remains disabled by default to avoid unnecessary quota/cost.

No test, build, CI, or physical-device success is claimed in this document.


## 9. Consolidated repository completeness recheck — 30 December 2026

- The active application candidate is PR #12 (`integration/all-features-2026-12-30`). `OpenRouterModelProvider` is registered in `AppContainer`; Cloudflare and DeepSeek are not live adapters.
- `MasterBrain.generateParallel()` exists as a batch API, but the source audit found no production call site. `generateWithIndependentReview()` is similarly optional and has tests, but no automatic Task Planner, Board or Workflow invocation was found. Dynamic Skill `groupAffinity` is persisted and exposed by `groupFor()`, but the live TaskOrchestrator does not consume it for provider routing. These remain integration gaps until wired and tested.
- The local model manifest targets Qwen2.5-1.5B-Instruct GGUF and is text-only. Device RAM/thermal behaviour, offline inference and Bengali/English quality require target-device acceptance.
- See `docs/REPOSITORY_COMPLETENESS_AUDIT_2026-12-30.md` for the CI history, exact Personal Agent backend mapping gaps and product/release blockers.
