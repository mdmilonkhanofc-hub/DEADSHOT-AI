# ADR-0003: Three permanent destinations; specialist workspaces are contextual

- Status: Proposed for independent review; implementation candidate exists on Phase 0 branch.
- Date: 2026-12-31
- Related plan: docs/FRONTEND_BACKEND_PHASE_PLAN_BN.md and Master Plan v3.3.

## Context

The product Master Plan requires one assistant-centered Chat experience, History and Settings as the only permanent primary destinations. A previous workspace integration exposed Browser, Board Room, Dashboard, Document Studio, Creator Studio and Personal Agent Center as permanent drawer items. This added a second primary navigation model and fragmented assistant context.

## Decision

- Keep exactly three permanent destinations: Chat, History and Settings.
- Do not add bottom navigation.
- Open System Dashboard, Board Room, Browser, Document Studio, Creator Studio and Personal Agent Center only as temporary contextual surfaces when the owner explicitly asks through Chat or another task action.
- Keep contextual workspaces reversible with Back/Return to Chat; their task/approval/evidence state remains in the domain runtime, not in a duplicate page-local execution engine.
- Main Chat remains the only conversation surface. Specialist outcomes return as assistant messages/artifacts; the specialist's operational controls remain contextual.
- Natural-language workspace-open intent is parsed deterministically before general planner execution. Ambiguous or unrecognized targets are not opened and are handed to the normal assistant flow.

## Consequences

- UI navigation tests must assert exactly the three permanent destinations and absence of permanent specialist workspace entries.
- Instrumentation must open each specialist surface using a real owner-requested Chat command, then verify return-to-Chat behavior.
- Workspace state and ongoing mission state must survive temporary navigation and process recreation through the owning ViewModel/store.
- Product feature discovery comes through the assistant/contextual intent and in-flow actions rather than a permanent nine-item menu.

## Alternatives rejected

- Nine permanent navigation destinations: rejected because it conflicts with the agreed single-assistant UX and creates persistent navigation clutter.
- Duplicate bottom navigation: rejected because it creates competing navigation state and contradicts the Master Plan.
