# ADR 0003 — Contextual specialist workspaces

- Status: Accepted as the implementation contract; target-device verification pending.
- Date: 31 December 2026.

## Context
The product must remain conversation-first. A permanently visible Board Room, Agent Set, provider dashboard or skill directory makes ordinary chat noisy and exposes internal orchestration details that are not required for routine use.

## Decision
The three permanent navigation destinations are Chat, History and Settings. Browser, Document Studio and Creator Studio are contextual visual workspaces opened only when the user asks for them or an approved task requires them. Board Room, Agent Set and Personal Agent orchestration are backend-only capabilities; they do not have user-facing routes or dedicated screens.

Board Room and Agent Set remain backend capabilities. Text commands and voice transcripts enter the same command gateway and may invoke them through the registered workflow/agent runtime. Their internal member turns are not inserted as chat messages; only the final result, approval request, progress summary or an explicitly requested execution report is presented in Chat.

## Consequences
- Chat UI must not render BoardRoomPanel, Agent Member cards, debate transcripts, system dashboard cards or permanent workspace shortcuts.
- Command routing and backend agent/boardroom registrations must not be deleted as part of the Chat refactor.
- A visual contextual surface must have a stable route, Back behavior, lifecycle ownership and accessibility semantics.
- An explicit “open Boardroom” command is routed to backend Boardroom execution, not a screen. Named Agent and Agent Set requests are routed to backend Agent capabilities.
- Unavailable workspaces must fail closed and must not appear connected merely because a navigation route exists.
- UI tests must assert both clean Chat and successful contextual navigation.

## Rejected alternatives
- Nine permanent top-level tabs: rejected because it violates the clean conversation contract.
- Dedicated Board Room or Personal Agent Center UI screens: rejected because Boardroom/Agent Set are intended to be called by voice/text and remain hidden backend capabilities.
- Removing Boardroom/Agent runtime entirely: rejected because owner command invocation is a required capability.
