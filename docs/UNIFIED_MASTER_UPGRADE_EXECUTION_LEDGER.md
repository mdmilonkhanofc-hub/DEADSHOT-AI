# Unified Master Upgrade — Execution Ledger

**Branch:** `implementation/unified-master-upgrade-2027-01-02`  
**Base:** `upgrade/android-phone-first-three-phase-2027-01` at `97ecae66aca7739c3a71c88ec6726e47accdf7d9`  
**State:** Implementation started; all release phases remain unaccepted until evidence is attached.

## Initial implementation slice

| Item | Change | Status |
|---|---|---|
| Branch isolation | Created dedicated implementation branch from the reviewed upgrade branch | Done |
| Agent avatar identity | Added stable per-agent avatar asset key and catalog uniqueness invariants | Included in source commit |
| Agent voice identity | Preserved existing six distinct voice character IDs; existing voice-slot policy remains authoritative | Existing source; device verification pending |
| Orb long-press | Added long-press gesture and control-surface entry point | Included in source commit |
| Orb System | Long-press surface opens existing System Dashboard/diagnostics | Included in source commit |
| Orb Roster | Long-press surface displays six registered Personal Agents and their identity metadata | Included in source commit |
| Fullboard | No Fullboard UI or replacement is introduced | Must remain absent |
| Browser UI | Removed Browser contextual destination and owner-facing command route; internal Browser service/skill is retained | Included in source commit |
| Browser backend | Internal read-only search and exact-URL inspection; shared with all six Personal Agents; external page text remains untrusted | Source integration added; live research quality still pending |
| Chat routing | Ordinary conversation bypasses the large tool planner; provider group derives from raw owner intent and media modality | Source integration added; real provider/device test pending |
| Provider model state | Discovered Gemini model catalogue is persisted and restored; replacement credentials invalidate the cached catalogue | Source integration and instrumentation test added |
| Provider health | Aggregate health, cooldown and usage counters persist without prompts, output or secrets | Source integration and instrumentation test added |
| Generation health UI | Settings exposes a real provider generation test with separate busy state | Source integration added; live key test pending |
| Tests | Agent identity, shared Browser, search contract, routing and provider persistence assertions added | CI pending |
| Build | Must be run on the resulting exact branch head | Pending CI |

## Phase gates

| Phase | Status | Required evidence |
|---|---|---|
| 0 Repository reconciliation | In progress | branch comparison, exact head, traceability |
| 1 Chat/provider/settings | Not accepted | restart persistence, generation tests, UI navigation |
| 2 Premium UI/Orb/avatars | In progress | Compose tests, screenshots, long-press accessibility |
| 3 Voice/perception | Not accepted | microphone, wake-word, VAD, ASR, dispatch and TTS on device |
| 4 Brain/Local Brain/RAG | Not accepted | provider routing, GGUF load/generation, adaptive context, retrieval |
| 5 Agents/skills/missions | Not accepted | real skill invocation, approval, recovery and verification |
| 6 Browser/MCP/plugins | Not accepted | internal research, citations, OAuth, live tool execution |
| 7 Scheduler/documents/Creator | Not accepted | background recovery and real artifacts |
| 8 Security/performance | Not accepted | security scan, RAM/thermal/battery and fault tests |
| 9 Release | Not accepted | exact-head CI, target-device acceptance, APK/checksum/reports |

## Non-negotiable product decisions

- Six user-facing Personal Agents remain the canonical Super Agent set: NEXA, MUSE, PULSE, FORGE, PHANTOM and ATLAS.
- Each Agent has a unique avatar identity and dedicated voice mapping.
- Orb long-press is the single entry point for System and Agent Roster.
- Fullboard is removed entirely.
- Browser is backend/internal only; no Chat or Orb shortcut, tab, mode or screen.
- Board/debate backend is not automatically deleted when Fullboard UI is removed.
- Local Brain context has no fixed app-level cap; dynamic allocation remains bounded by model-native limits and safe runtime resources.
- Voice input/output must not depend on a cloud provider or LLM.
- Sensitive/external side effects remain behind Sentinel and owner approval.
- Do not mark source wiring, model-pack installation or CI success as device acceptance.

## Evidence log

No physical-device evidence is attached yet. Append exact commit SHA, workflow URL, test result, artifact checksum and device/OS details for each verified gate.
