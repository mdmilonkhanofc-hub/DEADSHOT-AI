# Personal Agent and Professional Skill Backend Audit — 2026-12-30

## Scope

This change targets the canonical repository \`mdmilonkhanofc-hub/DEADSHOT-AI\`, integration branch \`integration/all-features-2026-12-30\`, not the archival \`forworkext-web/DEADSHOT-AI\` mirror. The six Personal Agents expose 51 skill cards. Each card must resolve to a profile and a registered native or connector adapter before it is treated as executable.

## Backend readiness

The Professional Skill Catalog now has 43 profiles, classified into three disjoint categories:

- 26 source-integrated engines, including an encrypted WorkManager-backed Personal Schedule engine and deterministic on-device CSV analysis. These integrations are not yet verified on the target handset.
- 14 domain-scoped MCP engines. They execute only exact tools discovered from an enabled owner-approved HTTPS MCP server. Until a matching tool is connected, the UI reports connector setup required; there is no text-only fallback.
- 3 text-only creative authoring profiles: story architecture, documentary scriptwriting and storyboard planning. These are deliberately text deliverables consumed by downstream media engines.

Security-related Personal Agent cards now use existing bounded local static source/configuration review and owner-supplied incident-log/evidence triage. These engines do not claim live DAST, unrestricted network scanning, malware sandboxing, disk imaging, automatic isolation or remediation.

## Orchestration fixes

The Personal Agent planner previously hid the entire live MCP tool catalogue whenever an explicit skill allowlist was supplied. A Personal Agent could therefore be authorized for an MCP-backed capability but could not see the exact approved server, tool or input schema needed to execute it. The planner now receives only tools exposed by the registered, domain-filtered MCP adapters included in that Agent's allowlist. Each adapter rejects tools outside its domain; the shared gateway still enforces server allowlist, JSON schema, risk and approval policy.

The Personal Agent message input previously truncated drafts silently at 4,000 characters. It now preserves the draft, displays a live character count and over-limit warning, and prevents submission until the message fits the runtime contract.

## Native engines added

- **Personal Schedule:** lists, creates and cancels encrypted app-owned scheduled workflows through WorkManager. Create/cancel require approval of the exact task, the run time must contain an explicit timezone offset, and sensitive workflow actions require fresh approval when the scheduled workflow executes. This is not Google Calendar synchronisation.
- **Structured Data Analysis:** parses owner-supplied CSV locally and calculates row/column counts, missing values, numeric min/max/mean/median/population standard deviation and categorical frequencies. It does not send source rows to a model, evaluate spreadsheet formulas, execute arbitrary SQL or access an external database.

## Verification and remaining setup

The exact pull-request head must pass JVM unit tests, Android debug assembly, Android API 30 navigation/accessibility smoke tests, CycloneDX SBOM generation, APK/SBOM SHA-256 checksums and artifact upload. MCP-backed skills remain unavailable until an owner configures an HTTPS MCP server, approves exact tools and connects the session. Source integration is not target-device verification or production release acceptance.

## Composition-root regression fixed

The application composition root was registering the three creative text profiles twice: first as persisted `CreatorTextArtifactSkill` engines and then again through the generic `ProfessionalSkillRegistrar`. The registry correctly rejects duplicate IDs, so this could abort `AppContainer` construction before the first screen appeared. The composition root now excludes those three already-backed IDs from generic registration.

Startup now runs a fail-closed registration audit: every Professional Skill profile must have exactly one registry entry, every Personal Agent card must have a backend ID that resolves to a registered skill, and every specialist-role binding must resolve to a registered skill. This verifies wiring, not target-device capability or connector credentials.


## Selective legacy engine migration

The legacy Wikimedia Commons visual-source adapter was migrated into the canonical Creator Skill registry as `creator_external_visual_sourcing`. It searches Commons metadata, restricts media downloads to the approved HTTPS upload host, filters non-commercial/no-derivatives licences and keeps imported assets UNREVIEWED. Exact page/licence evidence and explicit owner approval are required before a rights record can enter the commercial-use trust set. Media downloads use 64 KiB streaming with Content-Length consistency and live available-storage checks; there is no fixed application media-byte ceiling. The existing trusted asset library verifies SHA-256 on read-back.
