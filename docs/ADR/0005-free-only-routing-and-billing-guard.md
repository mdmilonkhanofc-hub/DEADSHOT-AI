# ADR 0005 — Free-only online routing and no paid fallback

- Status: Accepted policy; account-level zero-spend proof pending.
- Date: 31 December 2026.

## Context
The owner explicitly selected free API models only. The app must not silently move to a paid model, paid endpoint or paid service when a free route is unavailable.

## Decision
- Gemini candidates are restricted to IDs in the reviewed Gemini Free Model Registry.
- Groq candidates are restricted to IDs in the reviewed Groq Free Plan Model Registry.
- The registry is versioned and records provider, canonical ID, generation capability, free-plan evidence URI, review date, lifecycle and retirement state.
- Unknown, deprecated or unverified models fail closed.
- A model discovered from the API catalogue is not automatically free; catalogue discovery is filtered through the registry.
- HTTP 401/403/402/429, billing/quota errors and provider cooldowns are surfaced honestly.
- A quota failure is never bypassed by rotating through sibling keys belonging to the same Google project or Groq organization.
- No paid OpenRouter, paid Google model, paid Groq plan upgrade, silent billing fallback or second provider path is allowed.
- Local Brain may be selected only when its model is installed, loaded, healthy and permitted for the requested modality.

## Critical limitation
An API key and public model list alone cannot prove that a Google project or Groq organization is on an account-level free plan or has billing disabled. A strict guarantee of zero paid spend cannot be established solely by app-side model-ID filtering. Before enabling cloud generation, the owner must use provider accounts that are genuinely on the intended free plan and keep paid billing disabled. The app must not pretend it can verify that account fact if the provider exposes no supported API for it.

The catalogue Test & Find operation is non-generation discovery. A future generation test must be a separate explicit action and disclose that provider quota is consumed. If the no-paid-spend condition cannot be established, the safe route is to keep cloud inference disabled and use Local Brain.
