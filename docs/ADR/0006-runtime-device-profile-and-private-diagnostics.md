# ADR-0006: Runtime device measurements; no inferred hardware profile

- Status: Proposed for independent review.
- Date: 2026-12-31
- Related plan: WP0, WP15, WP16; Master Plan v3.3 §§17–18.

## Context

Memory, storage, ABI, thermal and OS behavior are device-dependent. The repository has a DeviceProfileReader, but source code alone does not establish the actual X6812 variant or available resources.

## Decision

- Read manufacturer, model, Android release/API, supported ABIs, total/available RAM, total/available data-partition storage and Android low-RAM classification at runtime using Android platform APIs.
- Display timestamped measurements in the contextual System Dashboard and allow explicit refresh.
- Do not collect serial number, IMEI, Android ID, precise location or other unnecessary device identifiers.
- Measurements are point-in-time and must be refreshed before memory/model admission and during target-device acceptance; do not hard-code assumed free RAM or storage.
- Battery/thermal/CPU frame pacing measurements require separate platform telemetry and physical-device tests; do not infer them from the model name or static profile.

## Consequences

- Emulator and physical-device evidence are separate. The emulator verifies API/runtime compatibility; only the owner’s X6812 can establish target acceptance.
- Local diagnostics must fail truthfully when an OS query is unavailable; no fallback values are substituted.
