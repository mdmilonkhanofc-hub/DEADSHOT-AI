# DEADSHOT AI — Phase 2 Character Teams & Board Room Specification

**Status:** Implementation contract and source gap register  
**Branch:** execution/three-phase-plan  
**Snapshot:** 868084a2e79987ac264759874efd4318d1ea3af6

## Source hierarchy and roster truth

The old Master Product Blueprint and Advanced Master Plan v3.3 call for registry-driven Normal/Dark boards, unique member voice/personality, skill-backed workers, encrypted meeting state and playback-driven avatar interaction. The accessible historical documents do not enumerate exact 3+3 member IDs/names/role assignments. The IDs below are current code-level working roster, not recovered historic IDs.

## Leads and members

### Normal lead
Natural, cooperative, composed and explanatory Bangladesh Bangla. Separate voice identity, warm and clear pacing.

### Dark lead
Direct, concise, strategic, critical and risk-focused Bangladesh Bangla. Voice differs from Normal by timbre/register/pacing/prosody, not only pitch. Dark is not abusive and does not get policy bypass.

### Normal members
- **N1 normal_n1 — Intelligence & Operations.** Warm, methodical, patient, evidence-first. Roles: research_evidence, documentary_architect, independent_qa, project_archivist, workflow_orchestrator.
- **N2 normal_n2 — Engineering & Production.** Practical, technically fluent, precise, implementation-first. Roles: video_editor, timeline_materializer, timeline_editor, sound_designer, voice_director, visual_director, motion_graphics, documentary_scriptwriter.
- **N3 normal_n3 — Communications & Publishing.** Articulate, audience-aware, expressive and constructive. Roles: youtube_strategist, thumbnail_metadata, copyright_auditor.

### Dark members
- **D1 dark_d1 — Cyber Intelligence.** Tactical, indicator-focused, concise, cautious about attribution. Role: cyber_intelligence.
- **D2 dark_d2 — Security Engineering.** Technically exact, rigorous, skeptical, remediation-driven. Roles: security_engineering, security_module_analyst, dark_code_engineer.
- **D3 dark_d3 — Forensics & Defense.** Methodical, calm, chronological, evidence-integrity-focused. Role: forensics_defense.

Each profile has a distinct characterId, speakerId, voiceProfileId, personaStyle, evidence responsibility and presentation ID. Role/skill/engine mappings are host-defined; UI labels are not registrations.

## Multi-skill contract

A member may run multiple assigned skills in one mission:
- Every selected role becomes a separate AgentTask.
- Up to 8 distinct assigned roles/skills per member bundle.
- Each task gets a unique task ID/nonce, timeout, role scope and required engine allowlist.
- Existing global worker limits remain max 3 concurrent, max 12 tasks per dispatch.
- Member may not invoke another member's role or widen an engine scope.
- Network/origin/data-class/owner-approved action/transfer policy remains unchanged.
- Report preserves every skill's role, skill ID, engine, output, SUCCEEDED/SUCCEEDED_UNVERIFIED/BLOCKED/FAILED/TIMED_OUT status, receipt, conflicts and evidence gaps.
- Multi-skill summary is not a verification verdict or Board consensus. Mixed batches retain individual failed/unverified outcomes.

Current Chat flow dispatches per-team bundles. It is deterministic and still needs an intent-aware role/skill selector so irrelevant skill work is not run for unrelated topics.

## Dark capability boundary

Current code supports:
- **D1:** pattern extraction of CVE, IP, SHA-256, URL/domain indicators from owner-supplied text; no external attribution/reputation lookup.
- **D2 security engineering:** bounded heuristic static source/config checks; not full SAST certification.
- **D2 security modules:** 19 offline rule-based defensive text analyzers for supplied artifacts; no network probing, exploitation or arbitrary execution.
- **D2 advanced coding:** scoped GitHub repository API operations via existing GitHub skill, subject to task allowlist and owner approval; not arbitrary local shell, Gradle build/test or CI dispatch.
- **D3:** supplied incident/log text triage; no endpoint access.

Dark has a broader specialist capability inventory, not greater permission. Both teams retain same Sentinel controls, data classification, least privilege, owner approval, network allowlists, secret handling and receipts. No unauthorized intrusion, credential theft, stealth, persistence, evasion or privilege escalation.

## Voice identity and TTS

Eight preferred offline TTS slots are assigned:
- Normal 0, Dark 1
- N1 2, N2 3, N3 4
- D1 5, D2 6, D3 7

Each has unique speaker and voice profile plus distinct bounded prosody. If a slot is absent from the installed bn-BD offline voice inventory, the member is unavailable for speech; it must not borrow another member's identity. The eight slots are preferences, not proof the device has eight distinct Bangla timbres. Physical-phone voice inventory, licenses, versions, checksums, pronunciation and listener testing remain mandatory.

Android TTS playback event (START/COMPLETED/INTERRUPTED/FAILED/UNAVAILABLE) is connected to the Board playback synchronizer. Avatar speaking state may start only for matching member/speaker/voice/role events.

## Normal/Dark visual transition

Theme tokens exist for Normal cyan/blue/neutral and Dark near-black/charcoal/deep-crimson. Material theme colours and Orb transition are animated from persisted character mode. Chat background uses theme surfaces. Remaining work: audit remaining hard-coded components, reduced motion, low battery/thermal, screen reader, larger font and frame pacing.

## Board Room UI and runtime

Current source is wired into AppContainer and Chat:
- Board roster resolver checks real characters, roles, skill bindings, engine and active worker.
- BoardMeetingController manages session, agenda data, turns, member states, Pause/Resume/Stop and encrypted store contract.
- EncryptedBoardMeetingStore uses Android Keystore AES-GCM and validates restored session/receipt metadata.
- BoardMeetingWorkerCoordinator checks role assignment, Dark-only skills, network origins, data class and approval flags.
- BoardMemberSkillOrchestrator runs up to eight assigned skills per member and creates per-skill reports.
- Board TTS events update member speaking/listening/error states.
- Chat opens a contextual Board Room panel with Normal/Dark start, owner prompt, member cards, role/skill labels, transcript/status, Pause/Resume/Stop and procedural Canvas avatars.

Remaining:
1. Agenda display and chair/turn scheduler.
2. Dynamic skill-fit selector; current team bundles are fixed per meeting.
3. Trusted source evidence resolver (exact record/excerpt/hash/provenance/freshness).
4. Non-participant independent verifier and dissent-aware synthesis.
5. Minutes UI and finalization; Controller.finish currently fails closed until real verifier/evidence gate exists.
6. Richer member-specific artwork/animation; current Canvas avatar is generic fallback and speaking ring is playback-event-driven, not lip-sync.
7. Caption/waveform/viseme sync only when actual TTS supports it.
8. Accessibility, reduced motion, large font, low-memory and thermal fallback.
9. Recovery/idempotency/cancellation/timeout/concurrent-result testing.

Debate remains a separate domain/store and must not be relabelled as Board Meeting.

## Acceptance conditions

- [ ] exactly three registered and executable members per team.
- [ ] all 8 lead/member voice identities are unique and real Bangla offline timbres verified on target device.
- [ ] role→skill→engine→adapter mapping works for every assigned role.
- [ ] multi-skill batch execution preserves per-skill receipt/status and failure details.
- [ ] only task-relevant skills run.
- [ ] both teams have same security/approval policy; Dark only has wider registered capability.
- [ ] animated character switch and Board/avatar TTS event identity are correct and accessible.
- [ ] chair, agenda, evidence, verifier, dissent-aware synthesis and fail-closed minutes work.
- [ ] encrypted restore, interruption, cancellation, recovery and duplicate prevention pass.
- [ ] current-head tests/build, independent review, Android 11+ device evidence and explicit Phase 2 acceptance are recorded.
