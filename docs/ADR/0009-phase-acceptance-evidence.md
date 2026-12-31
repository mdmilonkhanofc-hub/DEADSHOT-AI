# ADR 0009 — Phase acceptance evidence is commit-bound

- Status: Accepted.
- Date: 31 December 2026.

## Decision
The zero-based execution plan contains ten phases, Phase 0 through Phase 9. A phase is complete only when every required check in PhaseAcceptanceLedger has real evidence containing:
- a resolvable evidence URI,
- the exact 40-character commit SHA tested/reviewed,
- a named reviewer,
- an actual verification timestamp,
- a passing relevant automated test or physical-device record.

A class, manifest, navigation route, test source file or PR description is not evidence that behavior works. A phase cannot be marked complete merely because implementation exists.

Phase acceptance is separate from source status. SOURCE PRESENT, IMPLEMENTED, IN_PROGRESS, BLOCKED and ACCEPTED are distinct states.

## Consequences
- Phase evidence is reset when code changes make prior commit-bound proof stale.
- Physical-device claims require a real device report.
- Live provider/connector claims require actual account tests.
- Phase 9 requires exact-head CI, installable signed APK, SHA-256, SBOM/licence review, upgrade/migration/rollback and target-device acceptance.
- If owner-only credentials, signing keys, provider accounts or physical-device access are missing, the affected phase stays blocked rather than being fabricated complete.
