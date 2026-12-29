# Provider free-tier and zero-spend policy

**Policy baseline:** 29 December 2026. Provider limits and catalogue contents change; runtime must query live status instead of hard-coding entitlements.

## OpenRouter free-only path

The app may use only model IDs ending in \`:free\` that the live model catalogue reports with prompt and completion prices both equal to zero. The provider request contains one exact model ID, uses \`provider.allow_fallbacks=false\`, and sends no \`models\` fallback list, tools, plugins or web-search add-ons.

Before inference, the app checks \`GET https://openrouter.ai/api/v1/key\` and requires a valid \`data.free_model_daily_requests.remaining\` value greater than zero. The app also enforces a local request-rate ceiling. If quota information cannot be retrieved, the selected model is missing from the live free catalogue, or the quota is exhausted, routing fails closed.

The model ID suffix alone is not a blanket promise of zero cost: OpenRouter documents that free-model access can become billable if paid fallbacks or paid add-ons are enabled. Therefore the app disables fallbacks and sends no paid plugins. No OpenRouter request is sent while the user-facing free-only switch is off. Personal-data transfer has a separate opt-in; confidential data is never sent to a cloud provider.

## Runtime documentation

- Free Variant documentation: https://openrouter.ai/docs/guides/routing/model-variants/free
- Key and rate limits: https://openrouter.ai/docs/api_reference/limits
- API authentication and key limits: https://openrouter.ai/docs/api_reference/authentication
- Free model catalogue: https://openrouter.ai/collections/free-models/

The daily free-model request cap varies by account purchase history. The UI must show the live quota response; do not hard-code 50 or 1,000 requests as a guaranteed entitlement. The API key status endpoint does not prove every endpoint or external tool is free, so all calls must remain constrained to verified zero-price \`:free\` model IDs and the no-fallback/no-add-on policy.

## Other providers

Gemini, Groq, Qwen Cloud, and any other provider must have separate live quota, pricing, billing state, model allowlist and data-use checks before registration in the free-only router. An API key being present, a provider name appearing in settings, or an advertised free tier is not proof of current zero-cost eligibility. Until an adapter can enforce these conditions, it must remain disabled in the zero-cost mode.
