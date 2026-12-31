# Deferred Android source from forward-extension branches

The files in this tree are preserved verbatim from PR #17 and PR #18, but excluded from the active Android source set because they target an older, incompatible application contract.

The exact integrated candidate was compiled with the current main application. The Kotlin compiler reported 507 diagnostics across 47 files. 42 affected files originated only in the older feature branches; five diagnostics appeared in current-main files because the imported source introduced duplicate type declarations and incompatible legacy constructor signatures. The affected imported files are preserved here rather than deleted.

Examples of incompatible assumptions include:
- a second `FastDecisionEngine` and duplicate Brain models alongside the active Master Brain;
- a legacy MCP registry with `McpServerConfig` and SharedPreferences/legacy SecureVault semantics, conflicting with the active encrypted `McpServerConfiguration` store and credential-vault gateway;
- legacy skill interfaces and action kinds not present in the current `DeadshotSkill`/Sentinel contract;
- old streaming callbacks and file-attachment APIs not implemented by the current `StreamingModelProvider`;
- legacy YouTube and Creator workflow methods that do not exist on the current API clients and stores;
- old Compose screens and runtime bootstrap classes that bypass the active `DeadshotApplication`, `AppContainer` and `DeadshotApp`.

The active application code from `main` remains unchanged. These files must be ported one feature at a time against the current contracts, with dedicated tests, before any source is moved back under `app/src`. Do not reactivate this directory wholesale.
