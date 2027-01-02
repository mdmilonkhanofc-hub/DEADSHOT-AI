# ADR 0007 — Shared motion runtime and state-driven presentation

- Status: Accepted architecture; sample-skill and target-device acceptance pending.
- Date: 31 December 2026.

## Decision
DEADSHOT has one shared MotionRuntime. Domain/runtime events are reduced into typed presentation state; Compose renders that state. Skills and workflows declare a motion profile through a manifest and are bound by the Skill Motion Auto-Provisioner. Individual Skills must not invent independent animation engines or claim success through decorative animation.

The Intelligence Core reflects the highest-priority real state (for example speaking over background execution). Secondary active work may be shown as a compact indicator. Listening, thinking, execution, success and failure visuals must be driven by runtime events.

Motion intensity respects reduced-motion preference, Android animator scale, Power Saver and thermal state. Motion must never be used as evidence that a backend operation completed.

## Consequences
- There is one Core state resolver and one MotionRuntime.
- Tests cover event-to-state transitions, auto-provision idempotency, missing profiles and unchanged permission/risk metadata.
- Target-device frame pacing and thermal behavior remain a physical-device acceptance item.
