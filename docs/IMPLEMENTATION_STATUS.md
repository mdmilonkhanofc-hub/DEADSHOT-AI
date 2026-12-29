# Implementation status — evidence based

**Observed baseline:** implementation branch \`implementation/v3.4-foundation\`, commit \`af3aa9ddf2fd5fb8af5cc16712b699160c53074d\`. This file is updated as code/evidence changes; a plan or UI element is not proof.

| Area | State at audited head | Evidence / limitation |
|---|---|---|
| Android project/build scaffold | Build + unit tests passed on CI #23 | AGP 9.4.0, Gradle 9.6.0, JDK 17, compileSdk 37; minSdk 30 and targetSdk 36. CI #23 assembled debug APK and uploaded checksum artifact. |
| App frontend | Source present | Three permanent destinations: Chat, History, Settings. Current theme/chat/Orb are initial implementations, not final UI acceptance. |
| Room persistence | Implemented in source | Chat and local-note DAO/repositories. |
| Bengali/English fast path | Implemented in source | Deterministic local note command and help/unknown response. |
| Local executable skill | One registered | \`notes.create\` has a health-checked handler and Room read-back evidence. |
| Capability/Sentinel foundation | Implemented in source | Unknown/unregistered capability is blocked; current policy safely allows only low-risk/non-approval capabilities. Full approval UI and full risk model remain incomplete. |
| Skill catalogue | 16 profiles present | All professional specialist profiles remain \`SPECIFIED_ONLY\`; no production engine should be inferred. |
| Specialist agents | 15 backend role definitions present | Worker orchestration supports bounded scopes; production adapters registered: 0. |
| Motion | Foundation present | Shared reducer/runtime and one manifest-to-motion compiler/profile. Feature-wide templates, animation binding, process recreation, visual regression and device performance gates remain incomplete. |
| Characters/Debate | Domain foundation present | Normal/Dark registry and 12-participant/unlimited-turn debate model; no avatar stage, Bengali speaker TTS, persistent session transcript or full independent evidence verifier. |
| Mission runtime | Partial foundation | Keystore-encrypted journal, DAG validation, atomic sequence updates and note mission; no complete WorkManager scheduler, parallel DAG executor or process-death duplicate-side-effect proof. |
| Provider key vault | Implemented in source | AES-GCM backed by Android Keystore. Saving a key is not a provider handshake. |
| AI provider inference/router | Not implemented | No live model provider represented as connected; free quota and billing guard not operational. |
| Voice/ASR/TTS/wake | Not implemented | No production speech adapter/model pack integrated in this target branch. |
| Memory/RAG/knowledge graph | Not implemented | Notes and mission journal do not equal personal semantic memory. |
| OAuth/MCP/connectors/Git | Not implemented | No live connector token, MCP server or real Git engine. |
| Browser/device/screen | Not implemented | No operational browser or native phone-control matrix. |
| Research/productivity/Creator/media | Not implemented | No integrated output engine in this target branch. |
| Tests | Unit tests pass on CI #23 and #24; API 30 instrumentation compile currently blocked | CI #24 passed `:app:testDebugUnitTest` and `:app:assembleDebug`, booted API 30 emulator, then failed compiling `NavigationAccessibilitySmokeTest.kt` because `assertExists` was unresolved. Replaced with `assertIsDisplayed` in `93f97f8`. CI #25 attempt 1 failed before app configuration due remote Kotlin Compose plugin marker resolution; attempt 2 retry is queued. No emulator assertions have executed yet. |
| APK/release/device | Debug APK produced; release/device not verified | CI #23 produced an installable debug APK and checksum artifact. It is not a production-signed release. No physical HOT 11S acceptance has occurred. |

## CI evidence at audited baseline

- Run #22 (\`52439191038\`) on \`af3aa9ddf2fd\`: **failed**, step \`:app:checkDebugAarMetadata\`; 13 dependency metadata checks require API 37. Checksum and artifact upload were skipped; no APK was delivered.
- Runs #1–#6: failed. Runs #7–#21: cancelled when newer commits superseded them; they are not successful builds.
- Next action: align \`compileSdk\` and installed CI platform to API 37.0, keep \`targetSdk=36\` and \`minSdk=30\`, then run a single integrated exact-head workflow after Phase 1 code/test wiring is finished.

## Build

    ./gradlew --no-daemon :app:testDebugUnitTest
    ./gradlew --no-daemon :app:assembleDebug

Requirements: JDK 17, Gradle wrapper 9.6.0, AGP 9.4.0, Android SDK platform 37.0 and Build Tools 37.0.0.
