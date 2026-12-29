# DEADSHOT AI — Powerful Six-Agent & Animation Implementation v4.3

**Revision:** 29 December 2026  
**Base architecture:** v4.0 + v4.1 Agent Interaction Addendum  
**Implementation branch:** `implementation/v3.4-foundation`  
**Scope:** Personal Agents only. Legacy Debate Characters and 16 backend specialist worker adapters remain separate.

## 1. Owner and employee authority

DEADSHOT AI serves one owner only. The owner is the sole CEO and final decision-maker. The six core Personal Agents are NEXA, MUSE, PULSE (NORMAL) and FORGE, PHANTOM, ATLAS (DARK). Every Personal Agent has male character-presentation metadata, a unique character identity, voice-profile ID and animation-profile ID.

NORMAL agents never inherit DARK-only skills. DARK agents may inherit only the explicit NORMAL agent IDs already registered in their profile. Inherited execution still resolves through the real SkillRegistry; display names and prompt text do not create capabilities.

## 2. Powerful role-specific prompt architecture

`PersonalAgentIntelligence.kt` contains:
- A shared owner-only system doctrine: Bengali-first, Asia/Dhaka, accuracy, uncertainty, auditable work, least privilege and owner supremacy.
- Six role-specific operating doctrines for personal executive operations (NEXA), creative production (MUSE), digital growth (PULSE), software engineering (FORGE), authorized cyber defense (PHANTOM), and systems architecture (ATLAS).
- A prompt composer for direct conversation, bounded task execution and Boardroom participation.
- A conservative request classifier: ordinary questions remain direct conversation; recognizable action requests enter the task workflow.

Prompts include the exact SkillRegistry-backed allowlist and indicate declared-but-unconnected skills. Prompt text does not create an adapter, bypass Sentinel, grant permission or prove task completion.

## 3. Direct conversation and autonomous task execution

`PersonalAgentCommandRouter` now has distinct routes:
- CONVERSATION calls MasterBrain for an ordinary direct reply. It does not require an executable skill.
- EXECUTION invokes CommandDrivenWorkflowExecutor with only the selected Agent's actual allowed Skill IDs.

The workflow host retains Sentinel, risk classification, owner approval, checkpoints, network policy and postcondition verification. The Agent remains the speaker and accountable employee; Main Brain is a host inference/governance service, not a mandatory conversational mediator. Conversation and task results remain visibly distinct.

Each Agent has a separate source partition in Chat History and a separate AES-GCM memory file protected by its own Android Keystore key. The context builder reads only the selected Agent's encrypted partition. Each partition is bounded to 32 turns and 4,000 characters per turn. The general Room chat history continues to retain displayable chat records; this change does not claim that the entire chat database is encrypted.

## 4. Boardroom

Modes:
- `NORMAL_ONLY`: only NEXA, MUSE and PULSE are eligible.
- `DARK_ONLY`: only FORGE, PHANTOM and ATLAS are eligible.
- `MIXED`: agents from both tiers are eligible.

Each participant receives their own role prompt and a bounded discussion context. Requests accept 1–6 rounds. The UI tracks one active participant at a time through THINKING and SPEAKING states. Completed minutes distinguish recommendations, disagreement, risks and owner decisions. Boardroom discussion never authorizes external execution.

## 5. Animation system

The existing app-owned MotionFrameClock remains the source of time for agent presence motion. The Personal Agent presentation now uses the following host-observed states:

`IDLE`, `ENTERING`, `LISTENING`, `THINKING`, `SPEAKING`, `WORKING`, `DELEGATING`, `WAITING`, `REPORTING`, `SUCCESS`, `ERROR`, `EXITING`.

Current first-party animation bindings include:
- Animated male character portrait: breathing/bob, blink, facial mouth movement during actual TTS playback, role-colored reactor and orbital accents.
- Agent entrance through MotionEntrance.
- Per-message entrance animation and animated scroll-to-latest.
- Boardroom active-speaker portrait and speaker-state projection.
- Agent and Boardroom views remain contextual, not new permanent navigation items.

The avatar is a procedurally drawn animated 2D portrait, not a photorealistic or rigged 3D model. The mouth responds to TTS playback state and is not phoneme-level lip-sync. Animations must never imply task success or approval before matching runtime events.

## 6. Voice identity rules

Offline Android TTS voices are locked per Agent to an installed voice name, engine and locale. The selector now refuses to assign an already-used voice name to a second Personal Agent. If the device lacks enough distinct installed offline voices, a later Agent may report voice output unavailable rather than silently sharing a voice identity.

Android's generic TTS Voice metadata does not reliably prove that the underlying voice sounds male. Unique IDs and pitch/rate differences are not evidence of distinct speaker timbres or male identity. The current implementation can enforce unique installed voice-name assignments, but owner audition and approval of six male-sounding Bengali offline voices is still a device-level acceptance requirement. No bundled male Bengali voice pack is claimed.

## 7. Skill readiness and known implementation boundaries

The six Personal Agent profiles describe broad skill families, but only SkillRegistry entries are executable. Examples of still-unconnected scope include social-media publishing and replies, some phone/call/SMS operations, general local code editing/build/deployment, and dedicated vulnerability-scanner or penetration-testing adapters. The agent UI and prompts must continue to report these as not connected until the real engine is registered and tested.

The current work does not claim that all six agents have unlimited autonomy, that every listed skill is already wired, that dynamic agent creation is complete, or that the final phone build has passed.

## 8. Required next acceptance

Before release:
1. Run the consolidated JVM and Android test suite on the exact final commit; do not use older CI status as evidence.
2. Verify Android 11 installation and exact feature behavior on the target device.
3. Install and audition six distinct owner-approved offline male Bengali voices; confirm no two Personal Agents share one voice identity.
4. Measure frame pacing, memory, battery and thermal impact during idle, voice, task and Boardroom animations.
5. Verify TalkBack semantics, reduced-intensity behavior and state correctness when app backgrounding or cancellation occurs.
6. Confirm each skill adapter is actually registered and independently verified before promoting its agent skill status.
7. Keep default `main` untouched until the full product's ten phase gates are accepted.

## 9. Implementation status semantics

Source code written, tests added, tests executed, emulator acceptance, physical-device acceptance and release acceptance are separate states. No phase may be marked complete solely because its prompt, profile, UI component or source adapter exists.
