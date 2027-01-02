# ADR 0004 — Six credential slots and per-key model discovery

- Status: Accepted product contract; live-account verification pending.
- Date: 31 December 2026.

## Context
The owner requested exactly five Gemini API keys and one Groq API key. The owner supplies only API keys; account/project labels, project IDs and owner attestation forms are not part of setup.

## Decision
The provider UI exposes exactly:
- Gemini Key 1 through Gemini Key 5.
- Groq Key 1.

Each Gemini slot independently authenticates against the Gemini model catalogue using its own stored key, filters the result through the reviewed Gemini Free Model Registry, selects one model for that slot and persists that discovery state. Model IDs need not be unique across slots. Groq Key 1 has its own authenticated catalogue discovery and Free Plan registry filter.

Saving/replacing/removing a key invalidates that slot's previous discovery, selected model and enabled route. A slot is runnable only when its current credential is saved, model discovery succeeded, the selected ID remains in the provider's reviewed allowlist, and the owner enabled the slot.

Catalogue discovery and inference verification are separate states. A catalogue request must not be reported as a successful generation test.

## Consequences
- No project ID, project label, account label or free-tier attestation is requested in the UI.
- The UI must show five independent Gemini slots plus one Groq slot.
- Duplicate model IDs across Gemini slots are valid.
- A slot's model may not be inherited from another slot.
- A replaced key must never continue using a model discovered with the previous key.
- Legacy OpenRouter credentials may be retained for reversible migration but must not be visible or routed under the current six-key contract.
- API secrets remain in the encrypted vault and never enter logs, prompts or diagnostics.

## External limitation
The public Gemini and Groq model catalogues expose model availability/capabilities, not a definitive account billing-tier attestation. A model may have both free-plan availability and paid pricing. The app therefore applies its dated free-model registry and does not claim a catalogue check proves that the owner's account is eligible for no-cost inference. Account eligibility and billing configuration remain external acceptance checks.
