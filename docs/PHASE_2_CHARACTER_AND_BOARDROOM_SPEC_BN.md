# DEADSHOT AI — Phase 2 Character Teams & Board Room Specification

**Status:** Implementation contract; source gap-closure work is on `work/phase-1-2-gap-closure`. Phase 2 remains **NOT ACCEPTED**.  
**Updated:** 29 Dec 2026

## Source hierarchy and roster truth

The prior Master Product Blueprint and Advanced Master Plan call for registry-driven Normal/Dark boards, unique member voice/personality, skill-backed workers, encrypted meeting state and playback-driven avatar interaction. The historical documents accessible to this implementation do not enumerate exact historic 3+3 member IDs/role assignments. The IDs below are the current code-level working roster, not recovered legacy IDs.

## Leads and members

### Normal lead
Natural, cooperative, composed and explanatory Bangladesh Bangla. Separate voice identity, clear pacing and bounded prosody.

### Dark lead
Direct, concise, strategic, critical and risk-focused Bangladesh Bangla. Voice differs from Normal by timbre/register/pacing/prosody, not only pitch. Dark is not abusive and does not receive a policy bypass.

### Normal members
- **N1 normal_n1 — Intelligence & Operations.** Warm, methodical, patient, evidence-first. Roles: research_evidence, documentary_architect, independent_qa, project_archivist, workflow_orchestrator.
- **N2 normal_n2 — Engineering & Production.** Practical, technically fluent, precise, implementation-first. Roles: video_editor, timeline_materializer, timeline_editor, sound_designer, voice_director, visual_director, motion_graphics, documentary_scriptwriter.
- **N3 normal_n3 — Communications & Publishing.** Articulate, audience-aware, expressive and constructive. Roles: youtube_strategist, thumbnail_metadata, copyright_auditor.

### Dark members
- **D1 dark_d1 — Cyber Intelligence.** Tactical, indicator-focused, concise, cautious about attribution. Role: cyber_intelligence.
- **D2 dark_d2 — Security Engineering.** Technically exact, rigorous, skeptical, remediation-driven. Roles: security_engineering, security_module_analyst, dark_code_engineer.
- **D3 dark_d3 — Forensics & Defense.** Methodical, calm, chronological, evidence-integrity-focused. Role: forensics_defense.

Each profile has distinct character, speaker, voice-profile, persona-style and presentation identifiers. Role/skill/engine mappings are host-defined; UI labels are not registrations.

## Multi-skill and task-fit contract

A member may run multiple assigned skills in one owner-directed mission:
- Every selected role becomes a separate AgentTask.
- Up to eight distinct assigned roles/skills per member bundle.
- Each task retains its own task ID/nonce, timeout, role scope, required engine allowlist, output and verification receipt.
- Global worker limits remain max 3 concurrent workers and max 12 tasks per dispatch.
- Member may not invoke another member's role or widen engine scope.
- Network/origin/data-class/owner-approved action/transfer policy remains unchanged.
- Mixed results preserve each skill's SUCCEEDED, SUCCEEDED_UNVERIFIED, BLOCKED, FAILED or TIMED_OUT outcome.
- New `BoardTaskFitSelector` uses conservative bilingual owner-intent signals and only the existing registered assignments. Unmatched requests dispatch nothing and are logged as unresolved.
- New `BoardMeetingTurnScheduler` sequences owner-chaired rounds in canonical seat order, follows the active agenda item, and supports explicit N1/N2/N3 or D1/D2/D3 targeting. Cross-team or mixed-team targets block the round.
- A member batch is sequential at the member level; underlying worker concurrency limits remain authoritative.
- `dark_code_engineer` is excluded from automatic intent routing. Repository writes remain a separate owner-approved, task-scoped action.

## Dark capability boundary

Current code supports bounded defensive analysis of owner-supplied content:
- **D1:** CVE, IP, SHA-256 and URL/domain indicator extraction; no external attribution/reputation lookup is implied.
- **D2 security engineering:** bounded heuristic static source/config checks; not full SAST certification.
- **D2 security modules:** 19 offline defensive rule-based text analyzers for supplied artifacts; no network probing, exploitation or arbitrary execution.
- **D2 advanced coding:** scoped GitHub repository API operations via the existing GitHub skill, subject to task allowlists and owner approval; not arbitrary local shell, Gradle build/test or CI dispatch.
- **D3:** supplied incident/log text triage; no endpoint access.

Dark has a broader specialist capability inventory, not greater permission. Both teams retain the same Sentinel controls, data classification, least privilege, owner approval, network allowlists, secret handling and receipts.

## Voice identity and TTS

Eight preferred offline TTS slots are assigned: Normal 0, Dark 1, N1 2, N2 3, N3 4, D1 5, D2 6 and D3 7. Each has a distinct speaker/voice-profile ID and bounded prosody policy. They are preferences, not proof that the target phone has eight distinct Bangla timbres. Missing slots must remain unavailable instead of borrowing another member's identity. Physical-phone inventory, licenses, versions, checksums, pronunciation and listener testing remain mandatory.

Android TTS START/COMPLETED/INTERRUPTED/FAILED/UNAVAILABLE events are connected to the Board playback synchronizer. Speaking state is tied to the matching member/speaker/voice/role.

## Board Room chair, agenda and persistence

The working branch now has:
- An owner-chaired turn plan, deterministic member order and explicit seat targeting.
- Persisted agenda checkpoints (active/completed); incomplete agendas block final verification; follow-up after a completed agenda creates a bounded new item.
- Owner notes for decision proposals, dissent and unresolved items.
- An encrypted Board store schema-v4 migration which reads v2/v3, preserves historic sessions and discards untrusted legacy v2 evidence markers.
- Pause/Stop cancellation that joins the running task and reconciles member state before session state is persisted.

## Evidence, verification and final minutes

- Board accepts only unambiguous IDs from the existing Creator Research evidence ledger after an explicit owner VERIFIED review.
- Evidence records include claim, project, source title/URL, publication date, reviewer identity and review timestamp. Duplicate project-local IDs are rejected as ambiguous.
- Worker citations must reference attached IDs as `[EVIDENCE:id]`. Unknown or unattached IDs fail closed.
- Worker/verifier prompts treat source text and URLs as untrusted data. The visible source excerpt is a 250-character preview; the full stored excerpt and provenance are bound into a source-content digest.
- A separate non-participant `verifier` profile uses local-only model execution to inspect claims, dissent, unresolved items and the exact proposed minutes.
- Final minutes are blocked unless the agenda is complete, a passing verifier receipt exists, and the exact transcript, source content/provenance and minutes text remain unchanged.
- The verifier is a local model's semantic assessment, not cryptographic proof of factual truth. A preview may be insufficient; unsupported claims must remain unresolved. No external web source is fetched by this verifier.

## Visual identity, playback and accessibility

- The six Board members have separate procedural vector role emblems and monogram identity chips. They are not final illustrated character assets or 3D/facial animation.
- Member aura/state is driven by the actual TTS speaker event.
- Live spoken captions follow the active member turn and are exposed as a polite live region.
- A speaking pulse visual is shown only while TTS playback is active. It is a status pulse, **not** an audio-amplitude waveform or lip-sync.
- Board headings, avatars and member cards expose TalkBack descriptions/state information.
- Motion amplitude/frame cadence respond to Android animator scale, Power Saver and thermal state. On animator scale zero the product preserves a bounded 12% nonzero identity motion; this is a deliberate product constraint, not fully motion-free behaviour.

## Phase 2 remaining acceptance

- [ ] Run all changed and impacted JVM unit tests on the exact branch HEAD.
- [ ] Gradle compile and debug APK assembly pass on the exact branch HEAD.
- [ ] Independent code review of worker, role, trust, source, persistence, cancellation, UI and theme changes.
- [ ] Android 11+ target-device verification of all 6 member identities and 8 Bangla voice slots.
- [ ] Validate Board audio start/stop/interruption, captions, TalkBack, large font and playback indicator on the device.
- [ ] Validate schema migration, process death, pause/resume, owner interruption, concurrent requests and source changes.
- [ ] Complete remaining hard-coded Chat colour audit and physical-device Power Saver/thermal behaviour review.
- [ ] Record exact evidence and explicit Phase 2 acceptance.

Debate remains a separate domain and store. Debate results must not be relabelled as Board Meeting consensus.

## Final bounded-input and recovery rules

- Owner instruction is limited to 8,000 characters; the complete rendered worker prompt is limited to 12,000. The worker rejects oversized content rather than dropping its tail.
- Independent-verifier draft minutes are limited to 4,000 characters across the UI, ViewModel, verifier and controller. Oversized drafts are rejected rather than silently shortened.
- A failed/blocked/timed-out skill or result-count mismatch prevents agenda completion and is preserved as unresolved work; conflicts are captured as disagreement.
- Restored CREATED/ACTIVE/PAUSED sessions require a consistent active agenda unless all agenda entries are completed. Existing terminal sessions are not rejected solely because their agenda is no longer active.
- Motion responds to animator scale, Power Saver and Android thermal state. A 12% identity-motion floor remains when animator scale is zero; users are not promised a completely static UI.
