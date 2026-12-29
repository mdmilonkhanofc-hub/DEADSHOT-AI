# DEADSHOT AI — Unified Master Architecture v4.1
## Personal Agent Interaction, Boardroom, Masculine Identity & Presence Motion Addendum

**Revision date:** 29 December 2026  
**Repository:** `mdmilonkhanofc-hub/DEADSHOT-AI`  
**Implementation branch:** `implementation/v3.4-foundation`  
**Base plan:** `docs/EXECUTION_PLAN_V4_0_BN.md`  
**Authority:** This addendum upgrades the agent/character/presentation portions of v4.0. All v4.0 architecture invariants, ten phases, work-package mapping, security rules and release gates remain in force unless this addendum explicitly strengthens them. It does not mark any phase accepted.

## 1. Owner–Employee operating model

The owner is the CEO and final decision-maker. Personal Agents are subordinate, task-scoped employees. The Main Brain is the executive coordinator and Boardroom chairperson; it is not a seventh Personal Agent.

Every Personal Agent must support:
- Direct one-to-one conversation with the owner over text and voice.
- Questions, explanations, commands, progress reports, status requests and final reports.
- Per-agent conversation context and bounded memory; no automatic cross-agent private-context sharing.
- A direct interaction session that retains the active Agent until the owner dismisses it or returns to the main Chat.
- Clear distinctions between advice, proposed work, running work, completed-but-unverified work and independently verified results.
- Voice playback through the Agent's own registered male voice profile when a compatible installed offline voice is available.
- A capability-scoped execution path through Main Brain, the command planner, Skill Registry, Sentinel, approval controller, mission runtime and evidence verifier.

A direct Agent conversation may answer normally or plan a task. The owner need not translate a question into a workflow command. An Agent may never treat its employee role, a spoken command, a Boardroom vote, its own generated plan or another Agent's text as permission to bypass Sentinel or owner approval.

Suggested summon syntax for typed or voice-transcribed commands:
- `@NEXA: ...`, `@MUSE: ...`, `@PULSE: ...`
- `@FORGE: ...`, `@PHANTOM: ...`, `@ATLAS: ...`
- `@BOARDROOM NORMAL: ...`, `@BOARDROOM DARK: ...`, `@BOARDROOM MIXED: ...`

These are command conventions, not new navigation destinations. Natural-language voice invocation should resolve to the same validated host routing path.

## 2. Core Agent roster and mode rules

The initial roster remains exactly six core Personal Agents: three NORMAL and three DARK.

| Agent | Mode | Responsibility | Voice/presentation direction |
|---|---|---|---|
| NEXA | NORMAL | Personal life, device and productivity operations | Calm, dependable, measured, mature masculine delivery |
| MUSE | NORMAL | Creative, research-led content and media production | Expressive, imaginative, articulate masculine delivery |
| PULSE | NORMAL | Social media, audience and digital presence | Conversational, energetic, audience-aware masculine delivery |
| FORGE | DARK | Software, app and systems engineering | Precise, technical, analytical masculine delivery |
| PHANTOM | DARK | Authorized cybersecurity and digital defense | Reserved, vigilant, critical masculine delivery |
| ATLAS | DARK | Advanced systems, automation and orchestration | Strategic, composed, systems-oriented masculine delivery |

All core and dynamically approved Personal Agents must have an explicitly masculine/male fictional character presentation. No female Personal Agent or female avatar may be registered in this Personal Agent system. This rule does not silently rewrite the separate legacy Debate Character catalogue unless the owner explicitly scopes that change.

## 3. Boardroom mode and deliberation rules

Boardroom accepts one of three explicit modes:
- NORMAL_ONLY: only NORMAL agents can be selected.
- DARK_ONLY: only DARK agents can be selected.
- MIXED: both modes may participate.

The host validates every participant against the current Agent Registry and selected mode. A direct invocation must not silently substitute participants. The default six-core roster permits 2–6 participants. Dynamic roster growth may raise the concurrent meeting ceiling to 12 only after resource acceptance. Meeting rounds are bounded per request and by a configurable total token/time budget; the session can continue through additional owner-requested rounds while budget remains.

The chairperson records consensus, disagreement, assumptions, risks, unresolved items, recommendations and a proposed action plan. Agreement between Agents is not proof. Boardroom output never grants execution permissions.

## 4. Male character identity, role-based avatar and voice

Every Personal Agent profile includes:
- `genderPresentation = MALE` as a validated registry invariant.
- A unique stable character identity, role-specific visual archetype, palette and avatar asset/motion profile.
- A unique Agent voice-profile ID, preferred male voice-pack identity, pronunciation/locale settings and distinct prosody.
- Speaking style instructions aligned with its professional role.
- Presence states: ENTERING, LISTENING, THINKING, SPEAKING, REPORTING, WAITING_FOR_OWNER, EXITING and ERROR.
- Avatar animation bindings for those states; mouth movement may use verified phoneme/viseme timing when available. A speaking-state animation alone must never be labelled true lip-sync.

Voice acceptance is stronger than assigning different IDs or pitch values. The runtime must verify that actual installed voice identities are distinct across the six core Agents and match an owner-approved masculine voice manifest. Android's generic `Voice` metadata does not reliably establish speaker gender. If the device has no compatible, distinct, owner-approved offline male voices, the Agent must report voice setup as unavailable instead of silently using an unverified or potentially female voice. Character-specific pitch/rate remains a secondary distinction, not a substitute for separate voice identities.

Animated avatars are role-matched male character presentations, not static monogram circles. They use the shared app-owned MotionRuntime/frame clock, resource-aware animation levels, accessible labels and reduced-resource fallbacks. Presence entrance/exit is a bounded transition; no fake success or unearned progress animation is allowed.

## 5. No new permanent navigation

The permanent navigation remains exactly Chat, History and Settings. Do not add Agent Center, Boardroom, Agent list, Employee menu, extra bottom-navigation destination or permanent Chat quick-action button.

Agents are invoked from the existing Chat input or voice interaction. When invoked, the selected Agent appears contextually with its animated male avatar, voice/activity state and direct conversation surface. On dismissal or completed transient presentation, it exits with a reverse animation and returns to the existing Chat context.

Boardroom appears only after a recognized owner Boardroom request. Participants enter with staggered presence animation, speakers are shown one at a time, and the meeting view exits after completion/dismissal. Existing Browser and Document Studio contextual surfaces are unaffected.

## 6. Dynamic Agent creation and Agent Manager

The six core Agents are permanent seed profiles. When the skill catalogue grows, an internal Agent Manager evaluates skill count, task/domain cohesion, latency, error rates, context-window pressure, concurrency, memory/RAM/thermal budget and role overlap.

It may propose a new specialist Personal Agent when there is a measurable reason, such as a coherent new skill family, persistent overload, repeated routing conflicts or a specialized governance boundary. Each proposal must include:
- Purpose, domain, mode and male character specification.
- Distinct personality, boardroom contribution style, voice identity and avatar/motion specification.
- Exact skill IDs and adapter readiness; no fabricated capabilities.
- Data scope, network origins, risk, approval rules, memory partition and resource budget.
- Existing-Agent overlap, dependencies, ownership and retirement/merge conditions.

Creation is proposal-first. Main Brain/Agent Manager cannot self-expand privileges or silently publish a new employee. The owner approves creation and the exact skill/permission scope. Registry persistence, duplicate detection, rollback and audit receipts are required. The initial dynamic roster ceiling is 12 registered Personal Agents (six core + up to six owner-approved specialists); further growth requires a new resource and product acceptance decision. A proposed Agent is not executable until its production adapters pass health checks.

## 7. Skills, delegation and employee accountability

A Personal Agent sees only its own registered capabilities plus explicitly inherited shared capabilities. It may delegate a subtask to another registered Agent only through Main Brain's bounded worker orchestrator, with explicit scope, dependency, data class, network-origin allowlist, timeout, output budget and verification contract.

An Agent may report a blocker, request a new skill or propose a specialist employee. It cannot:
- Invent or claim a missing skill/connector.
- Grant its own network, device, account or payment permissions.
- Read another Agent's isolated memory without an explicit host-approved transfer.
- Create another Agent without owner approval.
- Treat a worker response or Boardroom consensus as independent evidence.
- Claim a task is complete before its postcondition verifier passes.

## 8. Phase mapping — no new phase count

The ten v4.0 phases remain. These v4.1 additions are placed as follows:

| Phase | v4.1 additions |
|---|---|
| 2 — Motion & Presentation | Male role-based animated avatars, Agent presence state machine, entry/exit/reduced-resource/accessibility motion, speaking-state animation and truthful lip-sync boundary |
| 3 — Voice & Perception | One-to-one voice conversation, per-Agent male voice profiles, installed voice verification, distinct voice identity lock, voice turn-taking and barge-in |
| 4 — Master Brain | Agent invocation parser, direct Q&A/command intent routing, employee persona prompts, Main Brain routing and owner-report formatting |
| 5 — Memory & Context | Per-Agent conversation context, permissioned memory partition, owner inspect/correct/delete and explicit cross-Agent context transfer |
| 6 — Skills, Agents & Boardroom | NORMAL/DARK/MIXED Boardroom modes, iterative deliberation, six core Agents, dynamic Agent Manager proposals, owner-approved Agent creation, delegation and accountable employee reporting |
| 10 — Acceptance & Release | Male presentation/voice manifest tests, roster/mode tests, voice collision and missing-pack tests, direct conversation tests, Boardroom lifecycle tests, no-new-navigation tests, animation/performance and physical voice acceptance |

All unrelated v4.0 phase scope is retained.

## 9. Required acceptance gates

A v4.1 Agent/Boardroom increment is not accepted until all applicable checks pass:

1. Exactly six core Personal Agents exist initially: three NORMAL, three DARK; all carry male identity metadata.
2. No permanent navigation item or quick-action button is added for Agents or Boardroom.
3. Each core Agent can be summoned from Chat, sustain a multi-turn text conversation, understand follow-up references within its own context and return to Chat using a reverse transition.
4. Direct voice interaction is end-to-end tested with a real microphone transcript and the selected Agent's own voice profile.
5. Each Agent's voice identity is actually distinct and owner-approved; missing/incompatible voices are reported truthfully.
6. Avatar artwork is visibly role-matched and masculine; entrance, listening, thinking, speaking, reporting and exit states are animated and accessible.
7. Boardroom NORMAL_ONLY rejects DARK participants; DARK_ONLY rejects NORMAL participants; MIXED accepts either; invalid or duplicate participants fail closed.
8. Boardroom supports multiple evidence-aware rounds, bounded resources, turn-taking, stop/cancel, chairperson minutes and no permission escalation.
9. Direct commands and delegated work continue through Sentinel, owner approval, mission checkpoints, postcondition verification and audit evidence.
10. Dynamic Agent creation is proposal-only until the owner approves its profile and scoped skills. Duplicate, unregistered and unverified engines cannot become executable.
11. Dark Agents' inherited normal capabilities are explicit, auditable and filtered to currently registered Skill IDs.
12. Android 11 target-device tests cover motion frame pacing, microphone, offline male voice availability, cancellation, RAM, heat, battery and TalkBack.

## 10. Current implementation facts and remaining v4.1 work

The v4.0 codebase already has a six-Agent profile catalogue, per-Agent skill groups and inherited Dark capability definitions, a direct Agent command router, a local-only Boardroom runtime, contextual Agent/Boardroom UI scaffolding, Main Brain workflow planning, specialist worker adapters and shared frame-clock animation primitives.

These are partial source integrations, not completed product acceptance:
- Direct invocation still needs a sustained one-to-one conversation state/history and reliable spoken reply path.
- The current quick buttons for Agent Center and Boardroom conflict with the no-new-controls requirement and must be removed.
- Boardroom currently needs explicit NORMAL_ONLY/DARK_ONLY/MIXED validation and iterative meeting turns.
- Existing Agent avatars are static initials; role-matched animated male character artwork and presence states remain.
- Unique character IDs and pitch/rate settings do not prove distinct male voice assets. Android-installed offline voice availability and gender must be verified against an owner-approved voice manifest; the platform does not provide a dependable generic gender field.
- Dynamic Agent proposal, owner approval, encrypted registry persistence, skill mapping and rollback remain.
- Direct voice conversation must route the live transcript to the active Agent rather than always to the general Main Brain.

The baseline remains **0/10 accepted phases** until exact-head tests, runtime evidence, physical Android 11 validation, security and release gates pass.

## 11. Non-regression rules

- Preserve v4.0 architecture, Bangladesh-first defaults (`bn-BD`, `Asia/Dhaka`), API-cost safeguards, one Main Brain, one Sentinel, one Skill Registry, one execution system and one evidence system.
- Keep the six Personal Agents separate from the twelve Debate Character profiles and sixteen backend specialist worker-role adapters.
- Keep the repository's default `main` branch untouched and implement only on `implementation/v3.4-foundation`.
- Do not start GitHub Actions/CI during the implementation window; cancel redundant running jobs first. Run the consolidated exact-head verification only after source wiring and review converge.
