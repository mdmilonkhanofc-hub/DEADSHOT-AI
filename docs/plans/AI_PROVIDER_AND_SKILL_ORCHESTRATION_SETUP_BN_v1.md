# DEADSHOT AI — AI Provider ও Skill Orchestration Setup Plan
**Version:** 1.0  
**Date:** 29 December 2026  
**Status:** Implementation plan only — no application code, API key, build, or live provider connection is included.  
**Target repository:** `mdmilonkhanofc-hub/DEADSHOT-AI`  
**Baseline:** Repository README-এর ঘোষিত Master Plan v3.4 ও তার Cloud/Local Brain, Capability Registry, unified execution, offline runtime এবং secure API settings নীতির পরিপূরক।

---

## 1. লক্ষ্য ও স্থায়ী নীতি

DEADSHOT AI হবে **Cloud-first, Local-fallback, model-agnostic** assistant।

- ইন্টারনেট ও usable cloud provider থাকলে জটিল reasoning, coding, research ও multimodal task উপযুক্ত cloud model-এ যাবে।
- সাধারণ/ছোট task deterministic fast path বা on-device local model-এ যাবে; এতে latency ও API quota সাশ্রয় হবে।
- ইন্টারনেট না থাকলে local brain এবং offline-capable skills চালু থাকবে। Cloud-dependent কাজ offline-এ অসম্ভব হলে তা স্পষ্টভাবে জানাতে হবে।
- কোনো AI provider কোনো skill-এর মালিক হবে না। Provider শুধু reasoning ও tool-call প্রস্তাব করবে; DEADSHOT-এর নিজস্ব Skill Runtime permission যাচাই করে বাস্তব action execute করবে।
- Free-only policy default থাকবে। কোনো paid endpoint বা paid fallback নীরবে চালু হবে না।
- Free-tier-কে স্থায়ী অধিকার হিসেবে ধরে নেওয়া যাবে না; quota, price, region, model ও terms versioned registry-তে যাচাই/আপডেট করতে হবে।

## 2. Settings UI — AI Provider API

Main navigation-এর Chat / History / Settings কাঠামো অক্ষুণ্ণ থাকবে। Settings-এর মধ্যে dedicated **AI Provider API** screen থাকবে; OAuth connectors (যেমন GitHub, Gmail, YouTube) এই screen-এর সঙ্গে মেশানো হবে না।

### 2.1 পাঁচটি প্রাথমিক Provider Card

প্রথম release-এ পাঁচটি initial slot থাকবে, তবে architecture পাঁচটিতে সীমাবদ্ধ হবে না। `Add Provider` দিয়ে ভবিষ্যতে নতুন adapter যুক্ত করা যাবে।

| Slot | Provider | Credential fields | Default policy |
|---|---|---|---|
| 1 | Google Gemini | API Key, Project/Model metadata | Selected model-এর verified Free tier only |
| 2 | GroqCloud | API Key, selected project/model | Free plan/model limits only |
| 3 | Cloudflare Workers AI | Account ID + API Token | Free-eligible model এবং 10,000-Neuron/day allocation-এর মধ্যে |
| 4 | OpenRouter | API Key, free model selector | শুধু `:free` model বা `openrouter/free`; paid route নিষিদ্ধ |
| 5 | DeepSeek | API Key, model, spending guard | Disabled by default; explicit owner opt-in ছাড়া কোনো request নয় |

Cloudflare-এর credential একটি সাধারণ single API key নয়; Account ID ও permission-scoped API Token লাগতে পারে। Provider card-এর field provider adapter অনুযায়ী পরিবর্তিত হবে।

### 2.2 প্রতিটি Provider Card-এর UI

- Enable/Disable switch
- API Key / Token input (masked by default; reveal only on tap)
- Account ID / Project ID / Region, যেখানে প্রয়োজন
- Model selector — provider থেকে সমর্থিত model list
- `Test Connection` — auth ও minimal non-billable/known-cost handshake; test সম্ভব না হলে কারণ দেখাবে
- Connection status: Not configured / Testing / Connected / Invalid key / Quota exhausted / Billing blocked / Unavailable
- Provider priority ও preferred task capability
- Free-only switch; paid usage control; per-day/per-month spend cap (paid provider-এর জন্য default 0)
- Last checked, last error, quota/reset metadata
- Remove / Replace key action

পাঁচটি UI slot মানে পাঁচটি বাধ্যতামূলক API key নয়। কোনো provider configure না করলেও Local/Offline assistant চলবে।

## 3. Provider Registry ও Credential Store

Provider registry-তে অন্তত থাকবে:

`provider_id`, display name, adapter/version, API base URL, region, model IDs, modalities, tool/function-call support, streaming/JSON support, free/paid tier, quota scope, RPM/RPD/TPM/TPD বা Neurons, reset time, expiry, account-region eligibility, billing state, allowed task classes, health state, last verification এবং spending policy।

**Quota scope-কে key-এর সঙ্গে গুলিয়ে ফেলা যাবে না।** একই project/organization-এর একাধিক API key একই project/organization quota ভাগ করতে পারে। তাই quota accounting provider/project/organization/model scope-এ হবে; key count দিয়ে quota অনুমান করা হবে না।

### Credential security

- API key কখনো source code, Git history, APK resource, analytics, crash report, prompt বা log-এ থাকবে না।
- Android-এ Android Keystore-র key দিয়ে credential encrypt করে local secure storage-এ রাখা হবে।
- Network request TLS ব্যবহার করবে; UI-তে key masked থাকবে।
- Export/backup-এ secret বাদ থাকবে; key delete/replace করলে local secret material মুছে দিতে হবে।
- যদি ভবিষ্যতে managed backend যোগ হয়, তার credential আলাদা server-side secret vault-এ থাকবে; mobile client-এ server secret embed করা যাবে না।
- Owner-এর API key কখনো ChatGPT/chat message-এ পাঠাতে হবে না; কেবল app-এর Settings screen-এ paste করতে হবে।

## 4. Master Brain ও AI Router

একটি provider-independent interface থাকবে, যেমন `ModelProvider.generate()`, `stream()`, `toolCall()`, `capabilities()`। Gemini-native, OpenAI-compatible এবং provider-specific API-কে adapter-এর মাধ্যমে একই internal request/response contract-এ রূপান্তর করা হবে।

### 4.1 Tiered routing

| Tier | কাজ | Execution |
|---|---|---|
| 0 — Deterministic Fast Path | পরিচিত command, local navigation, simple calculation, settings | Rule/Native code; LLM নয় |
| 1 — Local Brain | ছোট intent parse, short summary, routine planning, offline task | On-device model (Qwen candidate; device benchmark-এর পরে exact model/quantization স্থির হবে) |
| 2 — Cloud Reasoning | complex planning, coding, long research, difficult Bengali reasoning | Gemini/Groq/অনুমোদিত Free cloud provider |
| 3 — Specialized Engine | ASR, OCR, TTS, image/video/audio processing, browser, Git, Android APIs | সংশ্লিষ্ট dedicated engine/skill |

Router connectivity, task complexity, model capability, Bengali benchmark, latency, device health, provider status, quota ও cost policy একসঙ্গে বিবেচনা করবে। Online থাকলেই সব কাজ cloud-এ পাঠানো হবে না; ছোট কাজ Local tier-এ রাখা যাবে।

### 4.2 Failover rules

- `429`: response-এর `Retry-After`/reset তথ্য মানবে; সংশ্লিষ্ট quota scope exhausted চিহ্নিত করবে; অনুমোদিত অন্য provider থাকলে তবেই চেষ্টা করবে।
- `401`: key invalid/missing; ওই credential বন্ধ করে owner-কে জানাবে। একই provider-এর অন্য key অকারণে ঘুরিয়ে quota এড়াবে না।
- `403`: model/region/permission/billing restriction আলাদা করে দেখাবে।
- `5xx` বা network timeout: সীমিত exponential backoff; তারপর policy-সম্মত provider fallback।
- Paid provider বা paid model-এ যেতে হলে explicit opt-in এবং spend cap থাকতে হবে। Free quota শেষ হলে paid endpoint-এ silently downgrade/upgrade হবে না।
- একই provider-এর একাধিক key একই project/organization quota ভাগ করলে সেগুলোকে আলাদা quota pool হিসেবে গণ্য করা যাবে না।
- Provider failover-এ conversation context, system policy ও tool schemas একই canonical format থেকে পুনরায় তৈরি হবে।

## 5. Skill Registry ও Shared Execution

নতুন বা পুরোনো সব skill একই canonical registry-তে manifest প্রকাশ করবে। একটি skill manifest-এ থাকবে:

- Stable skill ID, version, description, input/output schema
- Capability tags ও required dependencies
- Tool/function schema ও supported modalities
- Network requirement এবং `offline_capable` flag
- Required Android/system permissions
- Read-only / reversible write / irreversible action risk class
- Owner approval requirement
- Timeout, cancellation, checkpoint ও recovery contract
- Completion verifier / postcondition definition

### Execution flow

1. Master Brain user intent বুঝবে।
2. Capability Registry থেকে উপযুক্ত skill ও dependency খুঁজবে।
3. Planner structured task plan ও tool call তৈরি করবে।
4. Policy engine permission, risk ও owner approval যাচাই করবে।
5. Unified Skill Runtime skill execute করবে।
6. Verifier বাস্তব postcondition/evidence পরীক্ষা করবে।
7. Result, status, timestamps, errors ও evidence pointer সংরক্ষণ হবে।
8. ফলাফল Chat/Voice-এ জানানো হবে।

Gemini, Groq, DeepSeek বা অন্য model একই registry-এর skill invoke করার জন্য একই canonical tool interface ব্যবহার করবে। Provider-specific function-calling format adapter-এ রূপান্তরিত হবে। মডেল নিজে সরাসরি arbitrary script বা shell command execute করতে পারবে না।

### Future skill onboarding

নতুন skill install/register হলে manifest validate হবে; valid capability registry-তে যুক্ত হবে; tool schema ও permission contract তৈরি/লোড হবে; security/compatibility test পাস না করলে skill disabled থাকবে। শুধু skill-এর নাম বা prompt যোগ করলেই সেটি executable/complete ধরা হবে না।

## 6. প্রাথমিক Provider Selection

1. **Gemini:** primary advanced reasoning ও supported multimodal analysis; কেবল যে model-এর Free tier বর্তমান ও account-eligible সেটি।
2. **Groq:** দ্রুত text/reasoning ও tool-use fallback; selected model-এর Free Plan quota অনুযায়ী।
3. **Cloudflare Workers AI:** ছোট inference, classification, embeddings ও eligible lightweight task; 10,000 Neurons/day free allocation-এর বেশি হলে Free Plan request fail করবে; কিছু model billing চায়।
4. **OpenRouter:** শুধু explicit free model ID (`:free`) বা `openrouter/free`; free route না থাকলে paid model বেছে নেবে না।
5. **DeepSeek:** optional paid-capable adapter। 29 Dec 2026-এ official pricing token-based; স্থায়ী public free API tier যাচাই করা যায়নি। balance/granted credit শূন্য হলে request ব্যর্থ হতে পারে। তাই default disabled, paid spend cap 0।

অতিরিক্ত evaluator/experimental option হিসেবে AI Horde বা Cohere trial বিবেচনা করা যাবে; এগুলো core availability guarantee নয়। Cohere Trial-এর production/commercial restrictions মেনে চলতে হবে।

## 7. Free API Quota ও Terms

- Gemini limits model/project scoped; এক project-এর একাধিক key নতুন independent quota তৈরি করে না। একই app-এর workload ঘুরিয়ে Free quota বাড়ানোর উদ্দেশ্যে একাধিক project/account ব্যবহার করা হবে না।
- Groq rate limits organization/model scope-এ; dashboard-এর current exact model limits runtime configuration-এ refresh করতে হবে।
- Cloudflare-এর Free allocation 10,000 Neurons/day; Neuron token নয় এবং model অনুযায়ী খরচ পরিবর্তিত হয়।
- OpenRouter Free variants-এর বর্তমান published cap 20 RPM / 50 requests/day; account credit history ও free model availability অনুযায়ী পরিবর্তন হতে পারে।
- কোনো Free plan চিরস্থায়ী ধরে নেওয়া হবে না। `last_verified_at`, terms URL, plan state ও current limits সংরক্ষণ করতে হবে।

## 8. Owner-এর API Key সংগ্রহ ও সেটআপ

### Groq API Key

1. https://console.groq.com/ এ sign up / log in করো।
2. Console-এ একটি descriptive project তৈরি/নির্বাচন করো, যেমন `deadshot-ai`।
3. https://console.groq.com/keys খুলে `Create API Key` চাপো।
4. Key-এর নাম দাও, যেমন `deadshot-android`; তৈরি হলে পূর্ণ key কপি করে নিরাপদে রাখো।
5. DEADSHOT AI → Settings → AI Provider API → Groq card-এ key paste করো।
6. `Test Connection` চালাও; test সফল হলে preferred model ও task role নির্বাচন করো।
7. Console-এর Limits page এবং https://console.groq.com/docs/rate-limits থেকে নির্বাচিত model-এর exact RPM/RPD/TPM/TPD দেখো। সীমা model ও organization অনুযায়ী ভিন্ন; কোনো একটিমাত্র global দৈনিক সংখ্যা hard-code করা যাবে না।

Groq Quickstart: https://console.groq.com/docs/quickstart

### DeepSeek API Key

1. https://platform.deepseek.com/ এ sign up / log in করো।
2. Dashboard-এর **API keys** section-এ যাও।
3. `Create new API key` নির্বাচন করে key তৈরি করো এবং সঙ্গে সঙ্গে কপি করো।
4. Usage/Balance পরীক্ষা করো। API token usage অনুযায়ী charge হয়; API-র জন্য DeepSeek Chat app-এর free chat access যথেষ্ট নয়।
5. DEADSHOT AI-তে DeepSeek card-এ key paste করা যাবে, কিন্তু paid usage চালুর আগে owner-কে explicit enable করতে হবে এবং spending limit সেট করতে হবে।
6. Base URL: `https://api.deepseek.com`; official current model IDs ও price: https://api-docs.deepseek.com/quick_start/pricing/

DeepSeek API documentation: https://api-docs.deepseek.com/

### Google Gemini API Key

1. https://aistudio.google.com/ খুলে API keys page-এ যাও।
2. বিদ্যমান app/project-এর জন্য উপযুক্ত key নির্বাচন/তৈরি করো।
3. Key-টি DEADSHOT AI → Settings → AI Provider API → Gemini card-এ paste করো।
4. Project/model অনুযায়ী Free quota ও billing state যাচাই করো।
5. একই project-এর একাধিক key-কে আলাদা quota হিসেবে ব্যবহার করা যাবে না; quota evasion-এর জন্য একাধিক project/account ঘুরিয়ে request চালানো হবে না।

Official getting started: https://ai.google.dev/gemini-api/docs/get-started

## 9. Implementation Work Packages

| WP | Deliverable | Exit gate |
|---|---|---|
| WP0 | Repo/source baseline, plan alignment, dependency & legacy read-only inventory | Correct target repo pinned; no secrets; no invented code status |
| WP1 | Settings → AI Provider API UI, five initial cards, dynamic Add Provider | Masked fields, validation, key replace/delete, accessible Bengali UI |
| WP2 | Secure Credential Store + Provider Registry schema | Android Keystore-backed encryption; no key in logs/build/repo |
| WP3 | Gemini, Groq, Cloudflare, OpenRouter adapters | Unit + live owner-provided-key handshake; exact capability map |
| WP4 | DeepSeek optional adapter + hard paid gate | Disabled by default; spend cap 0 until explicit opt-in; no silent billing |
| WP5 | Canonical model interface + Provider Router + quota/failover | 401/403/429/5xx/timeout tests; no provider key-rotation quota bypass |
| WP6 | Skill manifest contract + Tool Adapter + Unified Skill Runtime | All existing skills discoverable; schema/permission/approval checks |
| WP7 | Local Brain & offline routing | Device benchmark, memory/thermal test, network-off acceptance |
| WP8 | End-to-end integration & acceptance | Bengali task suite; tool receipts; provider fallback; paid guard; offline regression |

প্রতিটি WP-তে implementation → integration → local automated tests → evidence review হবে। সব সম্ভাব্য local checks শেষ না হওয়া পর্যন্ত GitHub Actions/CI অপ্রয়োজনীয়ভাবে চালানো হবে না। কোনো screen/skeleton/placeholder-কে completed বলা যাবে না।

## 10. Acceptance Criteria

- কোনো API key source code, GitHub, prompt বা logs-এ নেই।
- পাঁচটি initial provider card configure না করলেও app start হয়; local/offline path কাজ করে।
- Configured provider-এর key test ও error state স্পষ্ট দেখা যায়।
- Provider switch হলেও একই conversation, memory contract, personality ও skill schema অক্ষুণ্ণ থাকে।
- Skill call model থেকে structured request হিসেবে আসে, কিন্তু execution permission ও validation পার হয়ে native runtime-এ হয়।
- 429/invalid key/temporary outage-এ policy-সম্মত fallback কাজ করে।
- কোনো paid provider/endpoint/feature user consent ছাড়া call হয় না।
- Offline mode-এ cloud request হয় না এবং online-only task সঠিকভাবে unavailable দেখায়।
- New skill valid manifest দিয়ে যোগ হলে registry-তে আসে; failed validation হলে disabled থাকে।
- প্রতিটি completed action-এর independently verified receipt/postcondition থাকে।

## 11. Official References

- Gemini API: https://ai.google.dev/gemini-api/docs/get-started
- Groq Quickstart: https://console.groq.com/docs/quickstart
- Groq Rate Limits: https://console.groq.com/docs/rate-limits
- Cloudflare Workers AI Pricing: https://developers.cloudflare.com/workers-ai/platform/pricing/
- OpenRouter Free Models & limits: https://openrouter.ai/collections/free-models
- DeepSeek API Pricing: https://api-docs.deepseek.com/quick_start/pricing/
- DeepSeek API Docs: https://api-docs.deepseek.com/

**End state:** One DEADSHOT Master Brain interface, an extensible provider registry, five initial provider cards, one shared Skill Registry/runtime, automatic policy-governed routing, and a tested local offline fallback. This document is a plan, not proof that the implementation exists.
