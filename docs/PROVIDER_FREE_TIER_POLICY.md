# Online provider, Free Plan, quota and credential policy

**Owner requirement:** exactly five Gemini API-key slots and one Groq API-key slot. **No other online provider is part of the active product configuration.** Local Qwen is a separate on-device provider.

## Credential contract

| Provider | Slot IDs | Setup input |
|---|---|---|
| Google Gemini | gemini-slot-01 through gemini-slot-05 | API key only |
| Groq | groq-shared | API key only |
| Local Brain | local-qwen | No API key |

No Google Cloud Project ID, Project Label, account label, Free Tier owner attestation, or model ID is requested from the user.

Each Gemini slot independently calls the authenticated Gemini model-catalogue endpoint with its own key. It filters the catalogue through the reviewed Free Model Registry, chooses one default model for that slot and stores a slot-specific discovery state. Duplicate model IDs across the five slots are explicitly allowed. Groq has one API key and one independent catalogue-discovery flow.

Adding/replacing/removing a key invalidates its previous model discovery and disables its provider route. A slot may run only when its current key is saved, the model was discovered using that credential, the model remains on the versioned allowlist and the owner enables the slot.

## Reviewed model registries — 31 December 2026

### Gemini
- Primary: gemini-3.5-flash-lite.
- Secondary/transition: gemini-3.1-flash-lite.

The Google Developer Community response states that both models are supported by the GA Interactions API and Free Tier; it recommends 3.5 Flash-Lite and reports a 7 May 2027 shutdown date for 3.1 Flash-Lite. The registry must be re-reviewed before that date and whenever Google updates model lifecycle or pricing:
https://discuss.ai.google.dev/t/gemini-free-tier-interactions-v1-quota-applicability/211328

The public models catalogue is not an account entitlement endpoint. Model listing does not prove a project is eligible for Free Tier. Google states that Gemini Free Tier eligibility is evaluated at account/project level; a key from the same project cannot create another quota bucket. See:
https://ai.google.dev/gemini-api/docs/rate-limits
https://ai.google.dev/gemini-api/docs/pricing
https://discuss.ai.google.dev/t/gemini-api-free-tier-unavailable-403-permission-denied/205742

### Groq
The reviewed Free Plan chat candidates are:
- openai/gpt-oss-120b
- openai/gpt-oss-20b
- qwen/qwen3.8-27b

The Free Plan and Developer Plan rate-limit tables are different. The registry must be based on the Free Plan table, not the paid Developer Plan pricing/model page. Groq's documentation says limits apply at organization level, not per individual API key. Confirm exact current organization limits in the owner's Groq Console:
https://console.groq.com/docs/rate-limits
https://console.groq.com/docs/models
The Free Plan model set is re-reviewed on every registry update. Current account plan cannot be inferred from the public /models response alone.

## Free-only runtime behavior

- Only models in the dated, reviewed provider-specific Free Model Registry may be selected.
- Unknown, retired, preview-only or paid-only model IDs fail closed.
- No paid OpenRouter route, no paid Google/Groq model, no silent billing fallback and no provider upgrade is permitted.
- A 401/403/402/429, provider cooldown or quota exhaustion is shown honestly.
- Do not bypass a quota failure by retrying the same request against sibling Gemini keys in the same Google project or another key in the same Groq organization.
- No silent retry through a different provider family after a quota/billing denial. An explicit user-selected alternate route may be considered only if that provider slot independently satisfies the Free-only contract.
- Local Qwen may be selected only when the model is installed, loaded, healthy and suitable for the requested modality.

## Discovery versus inference testing

Gemini GET /v1beta/models and Groq GET /openai/v1/models are catalogue-discovery requests. They authenticate and list models; they do not prove that a selected model successfully generated an answer and do not reveal account billing tier.

The UI must use separate states:
1. Credential saved.
2. Catalogue authenticated.
3. Free-registry model discovered.
4. Model selected.
5. Optional explicit generation test passed.

A catalogue test must never be labelled “generation verified”. Generation tests send a real inference request and consume the provider's quota; they require a separate user action and a clear quota notice.

## No-surprise-billing limitation

A model having a Free Plan entry does not prove that the owner's specific Google project or Groq organization is currently on the Free Plan. The public catalogue does not provide a definitive account billing-tier attestation. Therefore an app-only zero-paid-spend guarantee cannot be proven with an API key and model list alone.

The owner must keep the provider account/project on its no-billing Free Plan. If Free Tier entitlement is unavailable, billing is enabled or the account's plan cannot be established, the safe application state is cloud inference blocked and Local Brain available. The app must not upgrade an account, enable billing or silently use a paid route.

## Credential and data boundary

API keys, Android Keystore encryption keys, OAuth/session tokens, cookies and device credentials stay in the encrypted local vault or approved secure host store. They are never appended to prompts, memory, diagnostics, crash reports or generated artifacts.

Owner-authorized conversation and supported task context may flow to an enabled provider only within that provider/model's accepted modality, terms, quota and legal requirements. Image input is routed only to an image-capable model. Text-only providers receive text only. No provider may directly mutate authoritative app data; host Skills, Sentinel and postcondition verification own all side effects.

## Resource and file behavior

Concurrent provider/Skill execution remains bounded to protect Android RAM, CPU, thermal and network stability. Provider and media processing use streaming/chunked I/O and runtime headroom rather than arbitrary application-wide byte caps. Actual provider context/modality limits, available storage, file format, filesystem and Android resource limits still apply.

## Validation status

This document is a source policy, not proof of account eligibility or live inference. All six keys are unconfigured in repository CI. Bangladesh account/region entitlement, actual Free Plan state, provider quotas, successful generation and zero spend require owner-account verification. No account secret is stored in source or CI.
