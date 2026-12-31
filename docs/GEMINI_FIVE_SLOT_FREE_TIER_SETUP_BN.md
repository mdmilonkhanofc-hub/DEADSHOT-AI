# DEADSHOT AI — Gemini Five-Slot Provider Configuration

**Applies to:** DEADSHOT AI Android provider pool  
**Reviewed:** 31 December 2026  
**Status:** Five credential slots are represented in source. Live project access and physical-device behaviour still require owner verification.

## Credential and slot model

DEADSHOT AI keeps one Gemini provider family with five independent slot identities. Each slot has its own encrypted API-key entry in the Android Keystore-backed vault, model selection and routing identity. Keys are entered by the owner inside the app; they must never be committed to source, GitHub issues, CI logs, prompts or build artifacts.

The five slots are not five quota pools by themselves. Google applies quota at the project level, so keys associated with the same Google Cloud project share that project's available quota. A slot label is owner-supplied metadata, not verified proof of the Google account or project behind a key.

## Model lifecycle and billing

Model availability, free/paid eligibility, quota, rate limits and billing are controlled by Google and by the selected project. DEADSHOT AI must display the selected model identity and must not silently switch to a different model or provider after a model-access, billing or quota error. It must not rotate sibling keys to evade a 403 or 429 response.

The default reasoning slot now selects gemini-4-carbon directly. Google deprecated gemini-4-argon effective 15 December 2026 and routes requests using that deprecated ID to Carbon. Keeping the retired alias in configuration obscures the model actually serving the request and can obscure the applicable access tier or rate. Existing saved Argon selections are migrated to the explicit Carbon model ID when the slot configuration is read.

Carbon access and billing eligibility must be checked in the owner's Google AI Studio / Cloud project. No billing account is enabled or changed by this application. If a model is unavailable to the configured project, show the provider's sanitised error and let the owner select another model explicitly.

## Request and credential handling

The Interactions API adapter uses the /v1beta/interactions REST route, sends the API key in the x-goog-api-key header, and sends store=false for stateless requests. Never put a credential in a URL or query parameter. Sanitise provider errors and do not log request headers, credentials or full confidential prompts.

A connection test is successful only after a real model inference returns non-empty output; local key presence or a model-list response is not proof that generation works. A real inference consumes project quota and may incur charges according to the provider's current project/model tier. The owner must be able to see which slot and model are being tested before the request is sent.

## Failure behaviour

- 401: report the selected credential/authentication failure; do not try another slot silently.
- 403: report project, model, API restriction or eligibility denial; do not enable billing automatically.
- 429 / RESOURCE_EXHAUSTED: report project/model quota exhaustion; do not rotate sibling keys or projects.
- 5xx / network failure: report transient provider/network failure. Any retry must be bounded and must keep the same model and slot.
- Missing credential or disabled slot: do not send a request.

## Acceptance evidence

Before calling the Gemini integration accepted, verify five-slot save/replace/remove isolation, encrypted-at-rest storage, per-slot model identity, request header/path/body, error mapping, absence of silent key/model/provider rotation, and a real owner-authorised inference. Device acceptance must be recorded separately from source presence or a successful compile.

## Official references

- https://ai.google.dev/gemini-api/docs/interactions
- https://ai.google.dev/gemini-api/docs/rate-limits
- https://discuss.ai.google.dev/t/please-keep-gemini-argon-available/212017
