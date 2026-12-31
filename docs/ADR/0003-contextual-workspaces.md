# ADR 0003 — Contextual specialist workspaces

- Status: Accepted as the implementation contract; target-device verification pending.
- Date: 31 December 2026.

## Context
The product must remain conversation-first. A permanently visible Board Room, Agent Set, provider dashboard or skill directory makes ordinary chat noisy and exposes internal orchestration details that are not required for routine use.

## Decision
The three permanent navigation destinations are Chat, History and Settings. Browser, Board Room, Document Studio, Creator Studio, Personal Agent Center, Git/repository tools and other specialist surfaces are contextual destinations opened only when the user asks for them or an approved task requires them.

Board Room and Agent Set remain backend capabilities. Text commands and voice transcripts enter the same command gateway and may invoke them through the registered workflow/agent runtime. Their internal member turns are not inserted as chat messages; only the final result, approval request, progress summary or an explicitly requested execution report is presented in Chat.

## Consequences
- Chat UI must not render BoardRoomPanel, Agent Member cards, debate transcripts, system dashboard cards or permanent workspace shortcuts.
- Command routing and backend agent/boardroom registrations must not be deleted as part of the Chat refactor.
- A contextual surface must have a stable route, Back behavior, lifecycle ownership and accessibility semantics.
- Unavailable workspaces must fail closed and must not appear connected merely because a navigation route exists.
- UI tests must assert both clean Chat and successful contextual navigation.

## Rejected alternatives
- Nine permanent top-level tabs: rejected because it violates the clean conversation contract.
- Removing Boardroom/Agent runtime entirely: rejected because owner command invocation is a required capability.
