# ADR-0005: Zero-based Phase 0–9 acceptance ledger with evidence binding

- Status: Proposed; source model and unit tests are implemented on Phase 0 integration work.
- Date: 2026-12-31
- Related plan: docs/FRONTEND_BACKEND_PHASE_PLAN_BN.md and Master Plan v3.3 §§19–21, 31.

## Context

A previous app ledger counted Phase 1–10 and used generic booleans. This conflicted with the owner's explicitly requested zero-based Phase 0–9 plan and could not prove which exact build, test, review or device evidence had satisfied a gate.

## Decision

- The authoritative sequence has exactly ten records: Phase 0 through Phase 9.
- Each phase has named, phase-specific acceptance checks; a screen/class/adapter registration is not a completed check.
- Each check must be backed by an evidence URI, exact 40-character source commit SHA, reviewer identity and verification timestamp.
- A phase is accepted only when every required check for that phase has valid evidence. The Release Dashboard reports accepted phases out of ten; missing evidence remains not accepted.
- Evidence import is performed only from validated CI artifacts, reviewer records or owner-observed device acceptance. User/model editable text cannot directly set a phase to PASS.
- CI, APK, checksum, SBOM and physical-device evidence is bound to one exact source SHA. Results from older commits do not satisfy a newer head.
- The historical 1–10 and 0/3 ledgers remain historical records and must never be shown as the current phase count.

## Consequences

- Unit tests cover zero-based numbering, exact phase ownership of evidence, malformed SHA/reviewer/timestamp, missing evidence and final release/rollback gates.
- The initial ledger is 0/10 accepted.
- A durable evidence repository and validated CI/device evidence importer are still required before the dashboard can transition records from empty to accepted.
