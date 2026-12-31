# ADR-0001: Kotlin-first Android application stack

- Status: Accepted for foundation
- Date: 2026-12-29

## Decision

Use Kotlin as the primary Android application and domain language, Jetpack Compose for UI, Gradle Kotlin DSL, Room, coroutines/Flow, and Android Keystore for device-bound key material.

Use C/C++ only behind narrow NDK/JNI boundaries when a measured inference, DSP, or media workload requires native performance.

## Build baseline

- Android Gradle Plugin: 9.4.0
- Gradle wrapper: 9.6.0 with official distribution SHA-256 pinned
- AGP built-in Kotlin integration (KGP 2.2.10)
- Compose compiler plugin 2.2.10
- Compose BOM 2026.09.00
- Compile / target SDK 36
- Minimum SDK 30
- Java bytecode target 17

The selected versions are pinned as a compatibility set and must be tested together.
