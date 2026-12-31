# Historical branch source snapshots

These files are retained for provenance and future porting only. They are outside `app/src` and are not compiled into the Android application.

## PR #11 — Personal Agent voice policy and Gemini provider slots

The historical `PersonalAgentVoiceAssignmentPolicy` uses character IDs such as `agent.nexa`, which do not match the current catalog's voice-profile identifiers. The active `CharacterVoicePolicy` and `AndroidSpeechOutput` already implement stable reserved voice identities and cross-profile uniqueness.

The old `GeminiProviderConfiguration` stores a key-configured boolean in ordinary SharedPreferences; it does not persist the API key itself. It is superseded by the active `GeminiConfigurationStore`, which encrypts the API key with Android Keystore authenticated encryption. Neither legacy class is wired into the active dependency graph.

## Phase 1–3 — Gemini free-model catalog

The old `GeminiFreeModelCatalog` is retained as a snapshot, not as an active allowlist. Its free-tier eligibility assumptions and request payload policy do not match the current `UnifiedProviderConfiguration` and `GeminiInteractionsProvider`. In particular, importing its tests as active would assert that every current provider slot uses a free-tier model, which is not the current configuration. Do not use this historical catalogue as current pricing/access guidance without re-verifying Google's current model availability and API billing terms.

The current active source and tests remain under `app/src`; these archived files are not part of build/test source sets.
