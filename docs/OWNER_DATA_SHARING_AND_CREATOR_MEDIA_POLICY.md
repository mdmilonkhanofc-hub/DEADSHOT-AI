# Owner Data-Sharing and Creator Media Policy

**Owner direction recorded:** 30 December 2026  
**Applies to:** Unified online providers, Master Brain, specialist tasks, Dynamic Skills, provider DAGs and Creator Studio media assets.

## 1. Online provider data flow

The owner has explicitly authorized the DEADSHOT AI application to share ordinary conversation content, task prompts/results, owner-selected project context, workflow inputs and user-provided creative assets with enabled online providers when the selected provider/model supports that modality.

Application-level per-provider personal/confidential-data opt-ins and separate paid-use acknowledgement gates are not required for this owner-authorized workflow. AUTO routing prefers an eligible online provider; explicit LOCAL_ONLY and CLOUD_ONLY routing modes remain respected. Model context-window errors, API request validation, provider capability, network availability, account permissions, quotas and billing are determined by the provider or runtime.

This policy does not bypass or disable a provider's own safety systems, terms, policy enforcement, account controls, rate limits, usage quotas, billing, or applicable law. DEADSHOT AI must not evade a quota/billing rejection by rotating sibling keys/projects for the same request. A different provider family may be considered only through its own valid account, policy and quota path.

## 2. Credential boundary

API keys, Android Keystore encryption keys, refresh tokens, session cookies, device credentials and other authentication secrets remain in the encrypted local credential vault or their designated secure host store. They must never be inserted into model prompts, workflow context, dependency text, Creator asset manifests or ordinary provider payloads. The owner-authorized sharing setting applies to conversation/project content, not authentication material.

## 3. Creator Studio media size

Creator trusted-media import has no configurable or default application byte ceiling. The import pipeline streams through a fixed-size buffer, checks available filesystem space before and during copying, verifies source consistency and SHA-256, and atomically finalizes the asset and manifest. Storage/filesystem capacity and runtime resources determine whether a particular import can complete. Supported formats are still a separate capability constraint.

Creator delivery ZIP packaging has no fixed archive-size or metadata-character ceiling. It streams source files and metadata into a temporary archive, checks storage availability during writes, syncs the completed archive and atomically finalizes it. The mandatory set of one documentary, three Shorts and three or five thumbnails is a delivery-format contract, not a byte-size restriction. The new `CreatorVerifiedDeliveryCoordinator` composes owner-approved final MP4 export, independent media QA, immutable final-export receipt persistence and ZIP packaging, and is exposed from `AppContainer`. The coordinator still requires an already-saved owner preview-approval receipt; a live review/approval UI action has not yet been wired, so the full owner-facing delivery journey is not yet accepted.

Supported trusted-media input types remain JPEG, PNG, WebP, MP4/M4V, WebM and WAV. Unsupported types are not accepted by this media registry. Actual export resolution/frame-rate/audio format and codec restrictions are separate product-output specifications, not input-file-size caps.

## 4. Prompt, response and execution sizing

The application no longer rejects Master Brain prompts at a fixed 24,000-character limit, specialist outputs at 20,000 characters, TaskOrchestrator instructions at 16,000 characters, WorkflowOrchestrator owner context at 8,000 characters, workflow instructions at 16,000 characters, workflow DAGs at 20 steps, or dependency output at 4,000 characters. The provider DAG also has no fixed task-count or dependency-character ceiling. Creator text-artifact task input, rendered prompt and generated text output no longer have the former 48,000/22,000/50,000-character caps or silent prompt truncation; these tasks now route through AUTO and the creative provider group. Creator project content and AES-GCM payloads also no longer have their former 60,000-character/250,000-byte caps. Creator text history still uses in-memory JSON/byte arrays and therefore remains subject to Android heap and runtime array limits. Provider HTTP response buffering and in-memory image admission use current Android heap headroom rather than the former fixed ceilings.

Runtime back-pressure remains intentional: the shared provider limiter and Skill execution semaphore protect the Android process from unbounded concurrent work. They do not truncate a file or impose an account-level provider quota. A selected provider's own model context window and image/file capabilities remain authoritative.

## 5. Scope that remains separately bounded

The Office Open XML import/editor path is a separate text/document parser and still has its own 12 MiB compressed-input, 10 MiB expanded-input, 1,024 ZIP-entry, spreadsheet dimension, cell and editor-text bounds. It currently accepts the entire input as a ByteArray and expands selected XML into memory. It is not the streaming Creator trusted-media path. Do not remove its ZIP-expansion safeguards as a cosmetic cap removal: arbitrary-size DOCX/XLSX support requires a file-backed ZIP/XML parser and a file-backed document-editor model.

Timeline JSON, workflow-state JSON (48,000 characters), encrypted preview manifests (32 KiB) and approval receipts (4 KiB) retain structural/control-plane bounds. Creator project count/version retention is also bounded (60 projects/eight versions). These are not media asset byte limits.

## 6. Acceptance status

The source-level changes described here are not evidence of a passing build or physical-device test. Phase acceptance still requires exact-head JVM tests, Gradle compile/APK assembly, independent source review, Android 11+ physical-device storage/RAM/thermal tests and a consolidated CI run after implementation freeze. Until those results exist, phases remain NOT ACCEPTED.


## Consolidated integration status

Phase 1/2 motion/theme fixes, Phase 3 security/workflow/media hardening and Unified Brain/provider changes are combined in draft PR #6. The consolidated source is not yet built or tested; this document does not constitute phase acceptance.


## MCP, command-workflow and live Creator wiring audit — 30 December 2026

Owner-authorized conversation, PERSONAL/CONFIDENTIAL task/project context may be sent to connected/enabled MCP servers only through their exact owner-approved tool allowlist. The former per-server personal-data consent UI and gateway block are removed. MCP response/request/tool-result buffering, tool descriptions, tool count, server count, tool-allowlist count and encrypted registry storage no longer have the former fixed byte/character/count ceilings; payload buffering and encrypted registry file size use current Android heap headroom. Tool schema validation, safe server setup, credential isolation, remote-result untrusted-data handling and exact owner approval for high-risk side effects remain.

Command-driven workflow command, character/screen context, planner prompt and step-status output no longer use fixed character truncation. Local KnowledgeAugmentingProvider no longer shortens its context. The Unified Brain provider pool includes the optional OpenRouter account-model adapter alongside the configured Gemini slots, Groq and local runtime. Once the owner enables the provider and saves its API key, any valid model returned by that account's live catalogue can be selected, including paid or free models. The app no longer applies a :free-only filter, spend acknowledgement, local RPM/prompt/output cap, or provider-fallback prohibition. Provider pricing, quota, rate limits, fallback behaviour and billing are controlled by the OpenRouter account/API.

Creator trusted-media import and ZIP packaging helpers have no application byte cap and use streaming file operations. The verified-delivery coordinator is DI-exposed, but a live owner action to save preview approval and a UI route to retrieve/export the final ZIP remain unresolved. Large-file device tests have not run. Office XML import (12 MiB compressed / 10 MiB expanded) remains a separate bounded parser requiring a streaming redesign.

MCP/command/workflow/Creator test source has been added or updated but **has not been executed**. No exact-head JVM test, Gradle build, APK assembly, instrumentation or Android 11+ physical-device acceptance has run. Accepted phases remain **0/3**.


## Latest source update — 30 December 2026

- Removed the configurable byte ceiling from `CreatorTrustedAssetLibrary`; imports stream to storage and retain source-length, integrity and available-space checks.
- Removed Creator text-artifact task/prompt/output character caps and changed that skill from local-only to AUTO routing in the creative provider group.
- Removed Creator project-content and AES-GCM payload byte ceilings. Large text history is still in-memory and must be constrained by actual heap/runtime capacity, not described as a guarantee of arbitrary-size text processing.
- Added regression-test source for large asset import, >60k Creator project text, >250KB AES-GCM payloads and >50k text-artifact prompts/outputs. Tests have not run.
- Added `CreatorVerifiedDeliveryCoordinator` and AppContainer DI exposure to compose final render, owner-approved receipt validation, independent QA, immutable final-export persistence and ZIP packaging. An owner approval receipt must already exist; a production UI approval action is still missing.
- Added the enabled OpenRouter account-model adapter to the Unified Brain router; removed the :free-only selection filter, personal/image opt-ins, spend acknowledgement, local RPM ceiling, prompt/output caps and forced no-fallback setting. Paid/free model billing, provider rate limits and quota remain provider-account responsibilities.
- Office document import remains a separate in-memory bounded path and is not covered by the no-cap Creator media import guarantee.


## OpenRouter general-model routing update — 30 December 2026

The former free-only OpenRouter adapter was broadened to all valid model IDs returned by the authenticated account-scoped `/api/v1/models/user` catalogue, so workspace/key accessibility—not a public catalogue or app-made free-tier filter—determines which models can be selected. The adapter no longer calls the free-tier daily-quota endpoint, filters the catalogue by zero-price metadata or `:free` suffix, verifies zero reported cost, sets `allow_fallbacks=false`, or imposes local prompt/output/RPM caps. The owner selects a model, and provider billing, fallback, quota, policy and rate limits apply. The API key remains in the encrypted vault. Supported image input is determined by the model catalogue's input-modality metadata.

Relevant saved personal memory is retrieved locally and attached to the selected provider request by `MasterBrain.requestForProvider()`; the previous UI statement that it was local-model-only was inaccurate and has been corrected. Memory remains encrypted at rest. Authentication secrets are excluded from model prompts.

Creator preview approval is an action gate, not a provider data-sharing gate: `CreatorTimelineEditorSkill.approve_preview` requires a host-set owner confirmation flag and the exact preview/timeline hashes. No skill/model can set that host flag itself.
