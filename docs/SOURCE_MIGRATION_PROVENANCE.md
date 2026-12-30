# DEADSHOT AI — Selective Android Source Migration Record

Date: 31 December 2026

## Target and reviewed source

- Target repository: `mdmilonkhanofc-hub/DEADSHOT-AI`
- Target branch: `feature/gemini-five-slot-android-setup`
- Source repository: `forworkext-web/DEADSHOT-AI`
- Source branch: `main`
- Source commit reviewed: `e86a9fb13a79dc4caa7adb6c1e309b8375caad31`
- Source root project contains a reconstructed Android Gradle project in `app/`, with root Gradle settings and Android build scripts.
- The active target's previous main commit was bootstrap-only and had no application source.

## Migration scope

The target imports the reconstructed root Android application and its unit tests from `app/`, root Gradle project files, the Gradle wrapper properties, selected CI helper scripts from the preserved source snapshot, and relevant audit/device-acceptance documents.

The import intentionally excludes:
- `source-overlay/` duplicate copies;
- `migration/source-snapshot/` and `migration/source-snapshot-binary/` archival duplicates;
- original ZIP archives and unrelated historical branches;
- old GitHub workflow files that would replace the active target workflow without review.

Gemini-specific provider and Settings files are replaced with the five-slot Free-Tier implementation in the target feature branch. The original encrypted single-key preference is migrated into slot 1; no secret values are copied into Git.

## Provenance and licensing status

The source audit describes the Android project as reconstructed from the earlier DEADSHOT AI source and records the preserved blob manifest. The reviewed source repository does not contain a root-level project LICENSE file. The app includes license texts for Whisper (MIT) and sherpa-onnx (Apache-2.0), but this does not establish a license for every source file or the overall application.

Accordingly, the source files are migrated as user-directed project material for continued owner-controlled development. A complete file-level provenance and third-party license audit remains a release gate. Do not publish or redistribute the migrated project as an open-source package until that audit and the project's intended license are resolved.

## Verification boundaries

Source presence is not build verification. Android unit tests, debug APK assembly/integrity verification, CI artifact creation, and physical-device acceptance must be reported as separate results. API key values are not migrated; the owner must enter them directly in the installed app.
