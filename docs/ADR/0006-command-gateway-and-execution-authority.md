# ADR 0006 — Unified command gateway and execution authority

- Status: Accepted architecture; end-to-end evidence pending.
- Date: 31 December 2026.

## Decision
Text messages and speech transcripts share one command gateway. Deterministic local commands are evaluated before model planning when the operation is unambiguous. Model output is a proposal, never execution authority.

The gateway routes to one of:
1. Normal conversation.
2. A registered Skill/capability.
3. A Board Room or Personal Agent workflow.
4. A contextual workspace.
5. A scheduled mission.

All external side effects pass the Sentinel permission/risk policy, exact tool allowlist, required owner approval, idempotency key, execution checkpoint and independent postcondition verifier. High-risk or irreversible actions do not execute solely because a model or agent requested them.

Board and Agent internals remain backend-only by default. The user receives a final answer; task progress, approvals and recovery details appear only when relevant.

## Consequences
- Command routing must be retained when Boardroom/Agent UI is removed from Chat.
- Cancellation of speech playback is distinct from cancellation of the underlying mission.
- Paused, cancelled, timed-out and uncertain side effects must be persisted as such and reconciled before automatic replay.
- A model response cannot claim an action succeeded without a verified postcondition receipt.
