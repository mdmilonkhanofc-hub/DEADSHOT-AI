# Implementation status

Status is recorded against a commit; it is not inferred from a plan or UI element.

| Area | State | Evidence / limitation |
|---|---|---|
| Kotlin/Compose project | Source added; build not run | Requires JDK 17 and Android SDK platform 36 |
| Chat / History / Settings | Implemented in source | Only these three permanent destinations exist |
| Chat persistence | Implemented in source | Room entities, DAO, repository |
| Local note command | Implemented in source | Deterministic parser, capability registry and low-risk policy |
| Execution receipt | Implemented in source | Note read-back result persisted |
| Connectivity | Implemented in source | Android validated-network callback |
| Provider key vault | Implemented in source | AES-GCM with Android Keystore; no provider connection implied |
| Motion reducer | Implemented in source | Verified state requires prior verification state |
| Unit tests | Added, not run | Android build environment required |
| Physical-device tests | Not run | Requires target phone |
| Cloud model adapters | Not implemented | No provider represented as connected |
| Voice / ASR / TTS / wake | Not implemented | Engine, packs, licensing and device tests required |
| OAuth / MCP / Git / browser / screen | Not implemented | Separate phases and external authorization required |
| Creator pipelines | Not implemented | No output engine claimed |
| Signed APK | Not produced | Release gates remain open |

## Build

    ./gradlew :app:testDebugUnitTest
    ./gradlew :app:assembleDebug

Use JDK 17 and Android SDK platform 36. Verify the exact commit and physical target device before release.
