# DEADSHOT AI — Gemini Five-Slot Free-Tier Provider Configuration

**Applies to:** DEADSHOT AI Android online provider pool  
**Reviewed:** 31 December 2026  
**Implementation contract:** exactly five independent Gemini credential slots and one separate Groq slot. This document covers only the Gemini five-slot side.

## Credential and slot model

Each Gemini slot has a stable ID, independent encrypted API-key entry, independent selected model, and independent model-discovery result. The owner adds, tests, replaces or removes each key separately in the app. A duplicate model ID may be selected in more than one slot.

A slot is not a separate quota pool. Google enforces Gemini API limits at the Google Cloud project level: keys associated with the same project share that project's quota. The app does not infer a different project or account from a slot label and does not rotate sibling keys to evade 403 or 429 responses.

The online credential contract is exactly:
- Gemini Key 1 through Gemini Key 5.
- One separate Groq Free Plan key, configured by the Groq provider.
- No OpenRouter provider slot, no paid-provider fallback and no automatic provider switching.

Legacy OpenRouter credentials may remain encrypted in an old vault solely for reversible migration, but they are not an online route and are not displayed as a configured provider slot.

## Model discovery and Free Tier policy

The current reviewed Gemini Free Tier allowlist is:
- `gemini-3.5-flash-lite` — preferred default.
- `gemini-3.1-flash-lite` — secondary eligible model.

The code starts each new Gemini slot on `gemini-3.5-flash-lite`. Discovery calls the authenticated Gemini `GET /v1beta/models` catalogue for that slot's own key, filters to the reviewed model IDs, and requires `generateContent` to be advertised. It never silently chooses an arbitrary listed model.

The UI action **Test key & find models** is a catalogue/authentication test. It does not send a generation prompt and does not prove that a generation request is permitted, that the project is eligible for Free Tier, or that quota is available. A separate owner-authorised inference is required for runtime acceptance.

Free Tier access is controlled by Google's current account/project eligibility, model availability and quotas. Some accounts/projects can be restricted even when model metadata can be listed. The app does not enable billing, does not select paid-only models, does not use paid tools/grounding as an implicit fallback, and does not retry a denied request with a different model or provider. A change to Google's free-model registry must be reviewed and tested before changing the allowlist.

## Request and credential handling

The Gemini Interactions API adapter sends the key in the `x-goog-api-key` request header, not a URL or query parameter, and uses `store=false` for stateless requests. Credentials must never be committed to source, issues, CI logs, prompts or build artifacts. Provider errors are sanitised; full request headers and confidential prompts are not logged.

A successful catalogue test is reported separately from successful inference. Real generation consumes the selected project's model quota; eligibility and billing remain provider-controlled. Before sending a test inference, the owner must see the slot and exact model ID.

## Failure behaviour

- **401:** report the selected key's authentication failure; do not try another key silently.
- **403:** report API/model/project eligibility or access denial; do not activate billing or rotate keys.
- **429 / RESOURCE_EXHAUSTED:** report quota exhaustion and provider reset guidance when supplied; do not rotate sibling keys.
- **5xx / network failure:** report a transient failure; any retry is bounded and keeps the same slot/model.
- **Missing key, disabled slot or unapproved model:** do not send a request.

## Acceptance evidence

Acceptance requires five-slot save/replace/remove isolation; encryption at rest; per-slot discovery/model selection; duplicate model selection; request header/path/body validation; error mapping; no sibling-key/model/provider rotation; confirmation that paid models and paid fallback are blocked; a real owner-authorised inference using a Free Tier-eligible project; and physical Android-device verification. Source presence or model-catalogue discovery alone is not acceptance.

## Official references

- Gemini API models: https://ai.google.dev/gemini-api/docs/models
- Gemini API rate limits: https://ai.google.dev/gemini-api/docs/rate-limits
- Gemini API Interactions: https://ai.google.dev/gemini-api/docs/interactions
- Gemini model lifecycle: https://ai.google.dev/gemini-api/docs/deprecations
