# Provider usage authorization and quota policy

**Policy baseline:** 30 December 2026. Provider model catalogues, pricing, quota and billing rules change. A key being present or a model being listed is not proof of zero-cost use.

## Active provider pool

The Unified Brain routes only to:
- Five separately configured Gemini API slots.
- One shared Groq API slot.
- One on-device Local Brain.

OpenRouter credentials may remain in the encrypted vault for migration, but OpenRouter is disabled and excluded from active Brain routing. Cloudflare and DeepSeek are not in the active pool.

## Default-off authorization

Each cloud slot remains disabled until its key is stored in the encrypted vault, a model ID is configured and the owner explicitly acknowledges that requests may incur charges. For Gemini, a distinct owner-entered Google account label and Cloud project label are also required per slot.

The account/project labels are not cryptographic identity verification. The application does not inspect the external billing account, cannot guarantee free-tier-only operation and does not enforce a hard USD spend cap. The owner must set billing budgets, quotas and alerts in the relevant provider console before enabling a slot.

The possible-paid-use acknowledgement is default-off. Do not enable it if the account must remain strictly free-only. The UI explicitly warns that the app cannot enforce a hard USD cap.

## Privacy boundary

- Personal-data transfer is a separate per-provider opt-in and defaults off.
- Confidential data is device-only.
- Local personal memory and local knowledge context are not appended to cloud prompts.
- Image transfer is separately controlled and only enabled for the dedicated multimodal Gemini slot with a model ID in the curated image-capability allowlist.
- Groq is text-only in the current adapter.

## Quota and failover

- Provider health tracks actual successes, failures, latency, token usage when returned, cooldown and hard-block state.
- HTTP 429 or billing/quota failure blocks retry of the same request through sibling Gemini keys/projects. The failed slot receives its own cooldown or hard block. A different Group may continue using its independently assigned project for an independent task; this is not fallback for the failed request.
- একই request-এর জন্য Groq বা Local Brain কেবল তাদের নিজস্ব privacy, capability এবং possible-paid-use authorization পূরণ হলে বিবেচিত হতে পারে।
- Invalid credentials or provider-specific permission failures hard-block only the affected slot; another independently enabled provider may be eligible.
- Invalid requests are not retried through other providers.
- No silent paid fallback is allowed. Every cloud slot must be explicitly enabled by the owner after its own warning and policy checks.

## Operational limitation

The application currently does not have a reliable, provider-independent USD pricing and billing API for every model. Therefore it does not claim a hard spend cap or zero-cost guarantee. Free-tier-only operation requires the owner to verify current pricing/quota externally and keep any potentially billable slot disabled unless its cost is explicitly accepted.

## Runtime references

- Gemini Interactions API: https://ai.google.dev/gemini-api/docs/get-started
- Groq API reference: https://console.groq.com/docs/api-reference
