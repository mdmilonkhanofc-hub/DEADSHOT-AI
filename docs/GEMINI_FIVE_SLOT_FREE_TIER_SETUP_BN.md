# DEADSHOT AI — Gemini 5-Slot Free-Tier Setup Contract

**Applies to:** user-reviewed DEADSHOT AI Advanced Master Plan v3.4 (integrated v3.1 + v3.2 + v3.3)  
**Provider:** Google Gemini API  
**Decision date:** 31 December 2026  
**Status:** Merged implementation contract; Android source integration is still pending source migration and verification.

## 1. Purpose and merge decision

This contract merges the existing online-provider/free-API contract, the v3.3 provider-gateway and cost-guard requirements, the v3.4 secret-storage and execution rules, and the owner's request for five Gemini API-key settings plus a real **Test Connection** action.

The existing Gemini implementation is a useful starting point, not a completed setup:

- `GeminiConfigurationStore` stores one encrypted API key and defaults to `gemini-2.5-flash`.
- `GeminiInteractionsProvider` already uses the `x-goog-api-key` header and `store=false`, but its current REST URL is `/v1/interactions`; Google's current REST example uses `/v1beta/interactions`.
- `AiSetupScreen` exposes one key field and a free-form model-ID field. Its **Save and Connect** action saves configuration; it does not perform a live model-generation check.
- The existing local Qwen Master Brain remains primary. Gemini remains one optional online provider.

The replacement must preserve one provider identity and one routing integration. Five credentials are five configurable slots under that provider—not five duplicate Gemini providers.

## 2. Five independent credential slots

Settings → AI Provider API → Gemini will show exactly five slots:

| Slot | Default label | Required state |
|---|---|---|
| 1 | Gemini Key 1 | Empty / Saved / Tested / Active / Error |
| 2 | Gemini Key 2 | Empty / Saved / Tested / Active / Error |
| 3 | Gemini Key 3 | Empty / Saved / Tested / Active / Error |
| 4 | Gemini Key 4 | Empty / Saved / Tested / Active / Error |
| 5 | Gemini Key 5 | Empty / Saved / Tested / Active / Error |

Each slot can independently add/replace a key, save, test, activate, and remove it. The UI must mask every saved key; display only its slot label and a non-secret status/fingerprint. A key edit invalidates that slot's previous test result.

Persist only encrypted credential material and non-secret metadata:

- stable slot ID and owner-editable label;
- encrypted API key ciphertext and required encryption metadata;
- owner-supplied project label (for identification only; never treat it as proof of project identity);
- enabled/active state and explicit slot priority;
- last test timestamp, result category, latency, model ID, and sanitized HTTP/error code;
- owner free-tier/no-billing attestation and its timestamp.

Use the existing Android Keystore-backed encryption path and app-private storage. Reuse the project's established secret-storage primitives; do not introduce a second unrelated vault. Plaintext keys must exist only briefly in memory during a request and must never be written to source, resources, BuildConfig, logs, analytics, crash reports, prompts, CI variables, or APK assets. Never put a key in a URL or query parameter.

Do not silently populate or infer any key. The owner enters each key directly into the app. Never request keys in ChatGPT, GitHub issues, or chat messages.

## 3. What five keys do—and do not—provide

Google applies Gemini API rate limits **per Google Cloud project, not per API key**. Five keys from the same project therefore share that project's RPM, TPM, and RPD limits. They do not create five times the free quota.

The slot list is for secure credential management, key replacement/revocation, explicit project selection, and recovery from a credential-specific failure. It is not a quota multiplier or a method to bypass a project's model limits.

Every key is project-bound. Keep a project label beside each slot so the owner can identify which AI Studio project it belongs to. Do not assume two keys represent two separate projects merely because their key strings differ.

**Never rotate to another key or project after HTTP 429 / `RESOURCE_EXHAUSTED`.** Stop Gemini calls for the affected project/model, show the quota/rate-limit state, and let the quota reset or the owner choose an independently configured provider through a separate explicit action. Do not use multiple keys/projects to evade provider limits.

A generic HTTP 403 must also fail closed. Explain that the project, model, API restriction, verification, or free-tier entitlement may be blocking access; do not upgrade billing or switch to a paid endpoint.

## 4. Free-model allowlist

Remove the free-form model-ID text field. The user may choose only from a versioned, reviewed **Free-Tier model allowlist**.

At the 31 December 2026 pricing-document check, the following text models show Free-of-charge input and output pricing in Google's Free Tier table:

| Model ID | DEADSHOT role | Selection |
|---|---|---|
| `gemini-3.5-flash-lite` | Default lightweight reasoning, Bengali translation and routine text tasks | Default |
| `gemini-3.1-flash-lite` | Secondary compatible lightweight model | Optional manual selection |

These are dated catalog observations, not a permanent guarantee. Before every release, re-check the official pricing/model pages, availability, deprecation notices, modality support, region/project eligibility, and the active project's rate limits. Update the catalog version and verification date. Unknown, preview-only, paid-only, retired, or unverified model IDs must be blocked.

Do not enable paid-only model features or add-ons on this path. In particular, the cited pricing table marks Google Search grounding and Google Maps grounding unavailable in the Free Tier for these model entries. A feature is not free just because the base model is free.

The Free Tier pricing page also says that submitted content may be used to improve Google products. Show this before enabling Gemini. Keep confidential data local. Personal-data transfer remains off by default and requires a separate explicit owner opt-in under the existing data-sensitivity policy. Redaction is preferred.

The catalog is a policy guard in the provider adapter, not merely a UI dropdown. A caller cannot bypass it by passing an arbitrary model ID through a prompt, skill, stored setting, or API request.

## 5. Enforce zero paid usage

DEADSHOT must default to zero paid API spending:

- no paid model IDs;
- no paid-only Gemini features or tools;
- no silent upgrade, billing activation, prepaid-credit path, or paid endpoint;
- no automatic fallback to another paid provider;
- no retry path that changes a free model to a paid model.

A model appearing in a Free Tier pricing table does not prove that a particular Google account/project is eligible for Free Tier access. Google's project/key documentation states that imported projects may require verification before they can use the Gemini API Free Tier. Access must be checked with a real generation request.

The client cannot reliably infer a project's billing-account attachment or Free-Tier eligibility from the API-key string or a model-list response. Before enabling a slot, require the owner to confirm in Google AI Studio that the selected project is eligible for the Free Tier and that no paid billing route is enabled for the intended use. Store this as a dated owner attestation, not as a claim of independent Google verification. If status is unknown, stale, or not confirmed, do not send production prompts.

The app must not tell the owner to enable billing to fix a Free-Tier error. If Google rejects Free-Tier access, leave the slot blocked and keep local Qwen available.

## 6. Test Connection behavior

Each configured slot gets its own **TEST CONNECTION** button. Testing is user-triggered, one slot at a time, and must use the exact selected slot's key and selected allowlisted Free-Tier model.

A successful test requires a real minimal inference—not only a local key-presence check or a model-list metadata response.

Current documented REST pattern:

```http
POST https://generativelanguage.googleapis.com/v1beta/interactions
Content-Type: application/json
x-goog-api-key: <the selected slot's key>
```

```json
{
  "model": "gemini-3.5-flash-lite",
  "input": "Reply with exactly: OK.",
  "store": false
}
```

Use the selected allowlisted model ID. `store=false` keeps the test stateless and opts out of server-side Interaction storage. The test text must contain no personal, project, or confidential data. Parse the returned model output and require a non-empty successful response.

A test call is a real API request and consumes the project's request/token quota. The UI must say so before the first test. The owner must confirm the Free-Tier/no-paid-billing attestation before the app sends the request. Do not describe the test as guaranteed free if that project status has not been confirmed.

Show a per-slot result with:
- connection result (success/failure);
- selected model ID;
- latency and last-tested time;
- sanitized HTTP status / stable error category;
- whether the owner has attested to Free-Tier/no-paid-billing status.

Use precise labels. For example, **API reachable — Free Tier owner-confirmed** is acceptable only after a successful generation and a current owner attestation. A key stored in the vault is not a connected key. A successful metadata lookup is not a successful generation.

### Error mapping and behavior

| Response / condition | Required behavior |
|---|---|
| 2xx + non-empty model output | Mark that slot's selected model test successful |
| 400 / unsupported model | Block the selected model for that slot; refresh the reviewed allowlist |
| 401 / UNAUTHENTICATED | Show key/authentication failure; a newly created Google AI Studio auth key may need up to one minute to activate, so explain that and allow an explicit retry before declaring it invalid |
| 403 / PERMISSION_DENIED | Fail closed; explain project verification, API restriction, model access, or Free-Tier eligibility; never suggest paid billing as an automatic fix |
| 429 / RESOURCE_EXHAUSTED | Mark project/model rate-limited or quota-exhausted; do not rotate keys; respect any retry-after guidance and the documented reset window |
| 5xx / service unavailable | Report temporary Google service failure; bounded retry with backoff only; do not switch to a paid route |
| DNS / TLS / timeout / offline | Report network failure; keep the slot configured but unverified; local Qwen remains available |

Do not echo raw provider error bodies if they could contain sensitive data. Sanitize and cap any user-visible diagnostic. Never include request headers, API keys, or full prompts in logs.

## 7. Slot selection and runtime routing

Use one `GeminiInteractionsProvider` registered once with the unified `ModelRouter`. It reads the active, owner-approved, successfully tested slot from `GeminiConfigurationStore`.

- Default active slot: the first slot the owner explicitly tests and activates.
- The owner can manually select another previously tested slot.
- A slot with no current Free-Tier attestation, no successful test, a revoked/invalid key, or a blocked model is not eligible for production routing.
- Do not automatically switch slots on 403 or 429. Credential-specific 401 errors may mark that slot unhealthy, but switching must be transparent and must not hide a Free-Tier or quota error.
- If all Gemini slots are unavailable, route only to the existing local Qwen path or report offline/unavailable. Do not silently use a paid cloud provider.

Gemini remains optional. Local Qwen remains the primary Master Brain and must continue to work if every Gemini slot is empty, untested, rate-limited, or blocked.

## 8. API authentication compatibility

Google AI Studio creates authorization API keys by default for new keys from 28 May 2026. Unrestricted standard keys are rejected; standard keys with explicit API restrictions continue to work. The REST documentation currently demonstrates the `x-goog-api-key` header.

Test both supported key types. Do not mislabel a newly created authorization key as permanently invalid after an immediate 401: Google documents that activation can take up to one minute. Do not log or display the credential to diagnose this.

## 9. Code integration map

When the application source is migrated into the active target repository, implement the contract in these existing integration points rather than creating duplicate modules:

1. `GeminiConfigurationStore.kt`: replace one-key storage with five encrypted slots, per-slot metadata, model allowlist version, active slot, and owner attestation.
2. `GeminiInteractionsProvider.kt`: use the currently documented Interactions REST route, enforce the free-model allowlist at request time, accept the selected slot, preserve `store=false`, classify errors, and provide a dedicated test call.
3. `DeadshotRuntime.kt`: retain one Gemini provider registration and the current local-first routing behavior.
4. `AiScreens.kt` / `AiSetupScreen`: replace the one-key/free-form-model screen with five slot cards, masked inputs, independent save/remove/test controls, Free-Tier disclosure, owner attestation, and clear test states.
5. Add unit and integration tests for encryption, slot isolation, save/replace/delete, active-slot selection, request headers/path/body, model allowlist enforcement, response parsing, error classification, no rotation on 403/429, redaction, offline behavior, and no paid fallback.

Do not copy the legacy repository wholesale. The active target repository is still bootstrap-only; the separate legacy source is read-only input and is subject to the repository's selective migration, license/provenance, dependency, security, and test review. Therefore this contract does not claim that the Android UI, provider code, tests, APK, or live Gemini connection have been implemented.

## 10. Acceptance gates

The feature is complete only when all of the following are evidenced:

- Exactly five independently manageable Gemini key slots exist in the app.
- All saved secrets are encrypted at rest with Android Keystore-backed protection; no key appears in logs, source, build outputs, or APK assets.
- Only reviewed Free-Tier model IDs can reach the network.
- The selected slot passes a real minimal Interactions generation test.
- The slot's Free-Tier/no-paid-billing state has a current owner attestation; no unsupported claim of automatic billing verification is shown.
- A 403 or 429 does not trigger key/project rotation or paid fallback.
- If Gemini is unavailable, the local Qwen path remains operational.
- Automated unit/integration tests pass, the Android app builds, and the feature is verified on the Android 11 target device.
- Test receipts and known issues are recorded. No release claim is made from source presence or a successful compile alone.

## 11. Official references checked 31 December 2026

- [Gemini API pricing and Free Tier model table](https://ai.google.dev/gemini-api/docs/pricing)
- [Gemini API rate limits — project-level quotas](https://ai.google.dev/gemini-api/docs/rate-limits)
- [Gemini API key types and project association](https://ai.google.dev/gemini-api/docs/api-key)
- [Interactions API — recommended interface, REST example, and `store=false`](https://ai.google.dev/gemini-api/docs/interactions)

Pricing, model availability, API versions, regional/project eligibility, and quota values can change. Re-check official sources before every release.
