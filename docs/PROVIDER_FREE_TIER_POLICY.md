# Online provider sharing, quota and credential policy

**Owner direction:** 30 December 2026. This policy supersedes the earlier free-tier-only, per-provider privacy opt-in and paid-use acknowledgement requirements.

## Enabled provider pool

The Unified Brain source includes five separately configurable Gemini API slots, one shared Groq slot and one on-device Local Brain. A slot becomes usable when its credential, model ID and provider-specific configuration are present and the owner has enabled that slot. Gemini's five project/account labels remain separate owner-entered routing metadata; labels do not independently prove account identity.

## Owner-authorized data sharing

The owner has authorized ordinary conversation, PERSONAL/CONFIDENTIAL task context, owner-selected project/memory context, workflow instructions/results and supported creative inputs to be sent to enabled online providers without a separate app-imposed privacy opt-in or paid-use acknowledgement. Image input is sent only to an adapter/model that advertises image capability. Text-only providers receive text only. Explicit LOCAL_ONLY routing and provider/model capability remain respected.

The app must not silently redact, shorten or block user content using arbitrary fixed prompt or dependency-character limits. Provider model context windows and API validation remain authoritative. Provider response buffering and in-memory image serialization use current Android heap headroom; this is a device memory safeguard, not a media file-size ceiling.

## Provider rules still apply

This owner authorization does not bypass a provider's own safety systems, acceptable-use policies, terms, account permissions, rate limits, quotas, billing, model availability or applicable law. A provider may reject a request or impose its own content/modality/context limits. DEADSHOT AI must surface those provider failures honestly rather than attempting to evade them.

A 429, billing denial or quota rejection must not be bypassed by retrying the same request through sibling Gemini keys/projects. A different provider family may be considered only through its own valid account, policy and quota path. This is not a free-tier-only guarantee; the app does not offer a universal USD spend cap or provider-independent pricing guarantee.

## Credential boundary

API keys, Android Keystore encryption keys, refresh tokens, OAuth/session tokens, cookies, device credentials and similar authentication secrets remain in the encrypted local vault or designated secure host store. They must never be appended to prompts, memory context, dependency text, workflow plans, logs or user-visible generated artifacts.

## Runtime and physical constraints

The application maintains bounded concurrent provider/Skill execution to protect Android RAM, CPU, thermal and network stability. Provider request/output data is not subject to arbitrary fixed character caps. Media files are read/written as streams where the pipeline supports it; actual storage, filesystem, media format, encoder and provider modality limits remain.

## Validation status

This is an owner-approved source policy. Provider keys, model availability, account permissions, current quotas/billing and successful live inference have not yet been verified. Exact-head JVM tests, Gradle build, APK assembly and Android 11+ physical-device validation remain NOT RUN. No phase is accepted by this document.


## MCP, command-workflow and live Creator wiring audit — 30 December 2026

Owner-authorized conversation, PERSONAL/CONFIDENTIAL task/project context may be sent to connected/enabled MCP servers only through their exact owner-approved tool allowlist. The former per-server personal-data consent UI and gateway block are removed. MCP response/request/tool-result buffering, tool descriptions, tool count, server count, tool-allowlist count and encrypted registry storage no longer have the former fixed byte/character/count ceilings; payload buffering and encrypted registry file size use current Android heap headroom. Tool schema validation, safe server setup, credential isolation, remote-result untrusted-data handling and exact owner approval for high-risk side effects remain.

Command-driven workflow command, character/screen context, planner prompt and step-status output no longer use fixed character truncation. Local KnowledgeAugmentingProvider no longer shortens its context. The inactive legacy OpenRouter free-only adapter is not part of the current Unified Brain provider pool; current online model adapters are the configured Gemini slots and Groq.

Creator source import and ZIP packaging helpers have no fixed default media-byte cap, but their wiring into the live Creator Studio production import/export path has not yet been verified. Treat end-to-end unlimited Creator file handling as NOT VERIFIED until those callsites are proven and large-file device tests pass. Office XML import (12 MB compressed / 10 MB expanded) remains a separate bounded parser needing a streaming redesign.

MCP/command/workflow/Creator test source has been added or updated but **has not been executed**. No exact-head JVM test, Gradle build, APK assembly, instrumentation or Android 11+ physical-device acceptance has run. Accepted phases remain **0/3**.
