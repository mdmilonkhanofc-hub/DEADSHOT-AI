# ADR 0002 — Align compile SDK with resolved AndroidX metadata

- **Status:** Accepted for Phase 1
- **Date:** 2026-12-29
- **Context:** The latest exact-head Android CI run failed at \`:app:checkDebugAarMetadata\`. Thirteen resolved Compose/Lifecycle artifacts (Compose 1.12.1 and Lifecycle 2.11.0) declare a minimum compile API of 37, while the Android app and CI runner were pinned to platform 36.
- **Decision:** Pin the app to compile SDK 37 and install platform \`android-37.0\` plus Build Tools \`37.0.0\` in CI. Keep \`minSdk=30\` for Android 11 and keep \`targetSdk=36\` until Android 17 runtime behavior has its own explicit migration/acceptance work. Keep AGP 9.4.0, Gradle 9.6.0 and JDK 17; AGP 9.4 supports API 37 and requires Gradle 9.6.0.
- **Consequences:** Build can satisfy dependency metadata without opting the app into API 37 runtime behavior. Android 11 remains the minimum install target. A single post-change CI run must verify the SDK package identifier and build.
- **Evidence:** Run #22 (\`52439191038\`) log; official Android SDK 37 setup and AGP 9.4 compatibility documentation:
  - https://developer.android.com/about/versions/17/setup-sdk
  - https://developer.android.com/build/releases/agp-9-4-0-release-notes
  - https://developer.android.com/build/releases/about-agp
