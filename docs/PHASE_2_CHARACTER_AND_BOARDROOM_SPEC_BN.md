# DEADSHOT AI — Phase 2 Character Teams & Board Room Specification

**Status:** Phase 2 foundation specification · 29 Dec 2026  
**Canonical implementation branch:** `execution/three-phase-plan`  
**Repository:** `mdmilonkhanofc-hub/DEADSHOT-AI`

## 1. Authority and source hierarchy

This specification applies the existing Advanced Master Plan v3.3, the older Master Product Blueprint, the Bengali Language & Voice Identity Contract and the owner's latest instructions. It does not replace the one-Master-Brain architecture, existing capability registry, specialist-worker runtime, TTS engine, MotionRuntime or Sentinel policy gateway.

The owner specifies two three-member teams: Normal Board (three members) and Dark Board (three members). The current execution branch contains Normal/Dark lead profiles and generic specialist profiles, but no canonical six-member roster mapping. Therefore exact member IDs, names, role assignments and voice bindings must be recovered from the authoritative historic roster/registry before production roster registration. Test fixtures are not production members.

## 2. Character identity contract

### Normal lead

Natural, cooperative, composed and explanatory Bangladesh Bangla. Its owner-facing voice direction is warm, clear, balanced mid-range, conversational and gently expressive. Response structure and detail follow the task; no exaggerated praise or needless drama.

### Dark lead

Strategic, direct, concise, critical and risk-focused Bangladesh Bangla. It challenges weak assumptions and exposes failure modes. Its voice must be recognizably distinct from Normal in timbre, register, pace and prosody—not merely a pitch adjustment. It is not rude, threatening or abusive.

Both lead characters use the same Master Brain, conversation/task context and safety/permission policy. Switching is by explicit owner voice command. The new character voice applies to the next audio segment without truncating an already-playing sentence. The Chat surface morphs theme/orb/avatar without reloading the brain or interrupting a running mission.

## 3. Six-member specialist-team contract

Each team contains exactly three actual registered Board members. Each member must have:
- stable member/character ID and team affiliation;
- unique speaker ID and unique voice-profile ID;
- a concrete role mapped to a real `AgentRoleCatalog` entry;
- a matching `AgentRoleSkillBindings` entry and currently registered executable worker adapter;
- task-specific capability scope, input/output schema and evidence requirements;
- distinct persona prompt and Bengali communication style;
- unique, properly licensed voice/model binding and `bn-BD` pronunciation/prosody profile;
- avatar/presentation identity, caption color, motion profile and accessibility label;
- real readiness, permission and failure state.

Normal members inherit Normal's cooperative and accessible communication identity but must sound and reason differently from each other according to their jobs. Dark members inherit Dark's strategic/critical communication identity but likewise retain three distinct job-specific personalities and voices. The member voice must never be substituted with another member's voice when unavailable.

The exact role/persona mapping is registry data, not hard-coded UI text. No speculative role names, member IDs or voice IDs may be assigned as production defaults.

## 4. Capability asymmetry: Normal versus Dark

The owner's product requirement gives Dark a broader specialist capability set than Normal. The board roster may expose additional Dark-team capabilities only when their real handlers, engines and permissions are available.

Dark capability groups to map against the actual capability/skill registry:
- advanced coding and multi-file engineering work;
- source-tree/repository inspection, Git history/branch/diff and controlled build/test workflows;
- secure code review, dependency/secret/SBOM/license review;
- defensive cybersecurity, threat modelling, vulnerability assessment and controlled validation in an isolated, authorized target;
- architecture analysis, debugging, test generation, failure analysis and advanced technical research.

Normal's team uses the capabilities actually assigned to its recovered roster and the available registry; it must not be represented as having every advanced Dark capability. The source-of-truth mapping is the authoritative team registry—not a prompt, label or UI card.

A capability is available only when the corresponding executable engine/adapter is registered, healthy, compatible and within the task scope. The existing source has specialist research/coding/security worker concepts and GitHub/browser/MCP/repository-intake skills, but the inspected source did not demonstrate a dedicated production cybersecurity agent team or all named advanced-code engines. Missing handlers remain unavailable until implemented and verified.

**Capability breadth is not authority escalation.** Dark uses the same owner approval, Sentinel policy, least privilege, Android permission, data classification, origin/network allowlist, secret broker, audit receipt and sandbox constraints as Normal. Unauthorized intrusion, credential theft, stealth, persistence, evasion or privilege escalation are not Dark capabilities. High-risk security work must be explicitly authorized and safely isolated.

## 5. Voice Identity Registry

Voice identity resolution:

`Conversation/Meeting → Team → Member ID → Speaker ID → Voice Profile → TTS Engine/Model → Audio Segment → Caption/Avatar Motion`

Each profile stores locale, model/engine/version, license/provenance, model checksum, timbre, register, pitch range, rate, prosody, accent, pause/emphasis, pronunciation lexicon, offline/online status and fallback reason.

Quality requirements:
- six distinct member identities plus two lead character identities; unique speaker and voice-profile IDs;
- actual timbre differentiation; prosody-only distinction is insufficient where the requirement calls for separate voices;
- offline neural Bangla TTS is preferred after target-device performance/license checks;
- cloud TTS requires explicit consent, data classification, network and quota/cost checks; confidential content remains local-only;
- no member may be voiced by another member's TTS identity;
- no lip-sync or speaking glow without actual audio playback events;
- blind speaker recognition target >=85%; naturalness/clarity target >=4/5 on a Bangladesh Bangla listener panel, as inherited from the existing voice contract.

## 6. Normal/Dark Chat visual transitions

Normal mode uses a clear, calm, welcoming palette with warm neutral/cyan-blue accents and restrained glow. Dark uses near-black/charcoal foundations, deep crimson/red/burgundy accents and controlled ember lighting to suggest a darker cinematic world without reducing readability.

Theme tokens control background, elevated surfaces, message surfaces, outlines, accent, active glow, orb, selection, status and motion. A single state source (active conversation character mode) drives all these tokens. Use an animated theme/container transition and a corresponding orb/avatar morph. Avoid a hard cut, duplicate state, flickering or jarring full-screen flash.

Transition requirements:
- voice command changes mode and persists it;
- current audio sentence is allowed to finish; next segment uses the new voice;
- current mission is not restarted or cancelled;
- real state/event drives animation; no fake progress or fake speaking;
- reduced motion, low battery/thermal and accessibility profiles have graceful fallbacks.

## 7. Board Room interaction model

Board Room is opened contextually from Chat and returns to Chat when closed. There is no permanent Board/Agents menu.

Layout:
- the three selected team members each have a clear avatar seat/card;
- the owner remains visibly present as meeting owner/chair and can speak or type;
- agenda and current question are visible;
- transcript/captions identify speaker by the exact member ID;
- evidence, claims, disagreement, decisions and action items have visible states;
- one speaker is active at a time by default; other members show listening/thinking state;
- active speaker spotlight, avatar movement, waveform/viseme and caption all use the same event/speaker ID.

Owner interaction:
- owner can start a meeting with topic, objective, constraints and requested output;
- owner can interrupt, ask a member directly, redirect agenda, request evidence, pause/resume/stop and finish;
- member turns are scheduled against actual device/model resource budget; do not require three concurrent LLM/TTS processes;
- each member's analysis is bound to its role/skill/worker task and result receipt;
- chair synthesis preserves agreement, disagreement, unresolved claims, evidence gaps and risks;
- Board Meeting discussion does not execute external side effects. External actions require a separate exact owner approval.

Session lifecycle:
- persist agenda, roster snapshot, member turns, evidence references, verifier outcome, dissent, minutes and owner-approved next actions in encrypted local storage;
- support process-death recovery, pause/resume/cancel, partial failure and duplicate-request prevention;
- after completion/stop, return to Chat and retain a link to the meeting minutes/history;
- Debate remains a distinct domain, state store and runtime.

## 8. Avatar and motion event contract

Required member states: `IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `CHALLENGING`, `AGREEING`, `DISAGREEING`, `WAITING_APPROVAL`, `VERIFYING`, `BLOCKED`, `FAILED`, `PAUSED`.

Only verified runtime events can move a member between states. `SPEAKING` requires an active TTS playback event from the same speaker ID. The avatar mouth follows actual TTS viseme/phoneme events or measured audio envelope. On interruption, stop, missing voice or stale playback generation, speaking animation stops immediately. Owner speech changes all eligible member seats to listening state. Meeting decisions never glow as verified until a verifier result and required evidence conditions pass.

## 9. Phase 2 implementation order

1. Recover authoritative 3+3 team roster/role mapping and capability assignments; do not synthesize IDs.
2. Validate roster against CharacterRegistry, AgentRoleCatalog, AgentRoleSkillBindings and active adapters.
3. Add member-level Voice Identity Registry fields and runtime TTS availability/distinction reporting.
4. Implement Normal/Dark dynamic Chat theme and transition, reusing existing mode StateFlow and MotionRuntime.
5. Implement BoardMeeting domain/coordinator, role-scoped worker execution, agenda, turn events, evidence/dissent/decision and verifier contracts.
6. Add encrypted durable meeting state/minutes, recovery and duplicate protection.
7. Wire contextual Board Room UI, avatars, owner interaction, transcript/captions and real playback-driven motion.
8. Run focused unit tests, source review and local build where available. Keep Actions locked until all three phases are ready.

## 10. Acceptance checklist

- [ ] exactly three real registered members per Normal/Dark team; member identity/role maps to executable worker.
- [ ] all eight identities (two leads + six members) have unique stable IDs and licensed/available voices; unavailable voice is reported honestly.
- [ ] Normal and Dark lead/agent personas are distinct, task-appropriate and Bangladesh-Bangla-first.
- [ ] Dark's extra capability groups resolve to real registered engines; Normal does not receive those capabilities unless its roster explicitly maps them.
- [ ] both teams retain identical security/permission/approval boundaries.
- [ ] mode switch persists and smoothly morphs Chat palette/orb/avatar without cancelling the mission or cutting current speech.
- [ ] Board Room displays owner and three real member avatars, real speaker/listener state, captions and actual TTS-driven motion.
- [ ] pause/resume/stop/recovery/minutes/dissent/evidence/verifier behavior is tested.
- [ ] Debate remains separate from Board Meeting.
- [ ] current-head tests, review and Android 11+ device acceptance evidence are recorded before Phase 2 acceptance.

