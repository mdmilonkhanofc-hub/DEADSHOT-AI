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

Creator trusted-media import has no fixed default file-size cap. The default budget is Long.MAX_VALUE; effective capacity is available filesystem storage, supported filesystem/file format, device/runtime resources and downstream encoder/provider capabilities. The import pipeline copies media through a fixed-size streaming buffer, checks free storage before and during copying, verifies the byte count and SHA-256, and atomically finalizes the asset and manifest.

Creator delivery ZIP packaging has no fixed package-size cap. It streams each source file and metadata entry into a temporary archive, checks available storage during writes, syncs the finished archive and atomically replaces the destination. The mandatory set of one documentary, three Shorts and three or five thumbnails is a delivery-format contract, not a byte-size restriction.

Supported trusted-media input types remain JPEG, PNG, WebP, MP4/M4V, WebM and WAV. Unsupported types are not accepted by this media registry. Actual export resolution/frame-rate/audio format and codec restrictions are separate product-output specifications, not input-file-size caps.

## 4. Prompt, response and execution sizing

The application no longer rejects Master Brain prompts at a fixed 24,000-character limit, specialist outputs at 20,000 characters, TaskOrchestrator instructions at 16,000 characters, WorkflowOrchestrator owner context at 8,000 characters, workflow instructions at 16,000 characters, workflow DAGs at 20 steps, or dependency output at 4,000 characters. The provider DAG also has no fixed task-count or dependency-character ceiling. Provider HTTP response buffering and in-memory image admission use current Android heap headroom rather than fixed 1.5 MB/100,000-character and 2 MB constants.

Runtime back-pressure remains intentional: the shared provider limiter and Skill execution semaphore protect the Android process from unbounded concurrent work. They do not truncate a file or impose an account-level provider quota. A selected provider's own model context window and image/file capabilities remain authoritative.

## 5. Scope that remains separately bounded

The Office Open XML import/editor path is a separate text/document parser and still has its own 12 MB compressed-input, 10 MB expanded-input and spreadsheet/text model limits. It is not the Creator trusted-media import path. If Office document editing must accept arbitrarily large documents, that path needs a separate streaming XML/document architecture rather than removing its ZIP-bomb and heap protections.

Timeline JSON, history records, encrypted metadata and small preview manifests also retain structural/state retention limits. These are control-plane metadata records; they do not limit the size of media bytes stored in the trusted-asset library.

## 6. Acceptance status

The source-level changes described here are not evidence of a passing build or physical-device test. Phase acceptance still requires exact-head JVM tests, Gradle compile/APK assembly, independent source review, Android 11+ physical-device storage/RAM/thermal tests and a consolidated CI run after implementation freeze. Until those results exist, phases remain NOT ACCEPTED.


## Consolidated integration status

Phase 1/2 motion/theme fixes, Phase 3 security/workflow/media hardening and Unified Brain/provider changes are combined in draft PR #6. The consolidated source is not yet built or tested; this document does not constitute phase acceptance.


## MCP, command-workflow and live Creator wiring audit — 30 December 2026

Owner-authorized conversation, PERSONAL/CONFIDENTIAL task/project context may be sent to connected/enabled MCP servers only through their exact owner-approved tool allowlist. The former per-server personal-data consent UI and gateway block are removed. MCP response/request/tool-result buffering, tool descriptions, tool count, server count, tool-allowlist count and encrypted registry storage no longer have the former fixed byte/character/count ceilings; payload buffering and encrypted registry file size use current Android heap headroom. Tool schema validation, safe server setup, credential isolation, remote-result untrusted-data handling and exact owner approval for high-risk side effects remain.

Command-driven workflow command, character/screen context, planner prompt and step-status output no longer use fixed character truncation. Local KnowledgeAugmentingProvider no longer shortens its context. The inactive legacy OpenRouter free-only adapter is not part of the current Unified Brain provider pool; current online model adapters are the configured Gemini slots and Groq.

Creator source import and ZIP packaging helpers have no fixed default media-byte cap, but their wiring into the live Creator Studio production import/export path has not yet been verified. Treat end-to-end unlimited Creator file handling as NOT VERIFIED until those callsites are proven and large-file device tests pass. Office XML import (12 MB compressed / 10 MB expanded) remains a separate bounded parser needing a streaming redesign.

MCP/command/workflow/Creator test source has been added or updated but **has not been executed**. No exact-head JVM test, Gradle build, APK assembly, instrumentation or Android 11+ physical-device acceptance has run. Accepted phases remain **0/3**.
