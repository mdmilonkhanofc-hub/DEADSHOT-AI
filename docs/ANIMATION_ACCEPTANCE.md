# App-owned animation acceptance contract

## Owner requirement

DEADSHOT UI motion must remain visible when Android's global animator/window/transition animation scales are set to 0. The app-owned motion runtime is the authority for DEADSHOT-owned visual movement; Android's animator scale must not silently collapse product transitions or live state indicators to static UI.

This overrides the earlier product-design preference to follow Android's global animator scale. It does not override an explicit in-app accessibility or resource profile: those profiles may lower motion intensity and reduce continuous decorative work, but they must not silently replace a required live state cue with a frozen indicator.

## Implementation contract

- `MotionFrameClock.kt` produces time from `withFrameNanos`, not from `ValueAnimator` or Compose's animator-duration scale.
- `MotionEntrance` and `MotionFrame.entranceProgress` derive transition progress from elapsed display-frame time.
- `MotionSpinner` and `MotionProgressTrack` render loading and progress cues from the same frame state.
- Drawer open/close passes a dedicated `MotionDurationScale` coroutine-context element with a fixed 1.0 factor, so Compose's built-in drawer transition does not collapse when Android's animator scale is 0.
- The Orb, message arrival, page/contextual surface changes, approvals, Browser, Studio, settings panels, debate/status cards and skill renderers consume the shared motion frame or event state.
- Voice/listening motion must follow actual microphone capture and audio state; direct-conversation and Boardroom speaking motion is switched to SPEAKING only by Android TextToSpeech's actual utterance `onStart` callback. A missing voice or failed playback must never trigger speaking-mouth animation. Never animate a task as running, approved, completed or successful without the matching runtime event/evidence.
- `SkillMotionCompiler` rejects STATIC as the reduced-motion or low-resource fallback. A new skill must receive a versioned declarative motion profile and pass event-sequence test vectors before registration.

## Six-agent advanced character motion

The six Personal Agents now have a dedicated immutable animation manifest in `PersonalAgentAnimationSpec.kt`. Each manifest provides a unique visual effect and bounded idle/orbit/speech cadence plus a bounded particle budget. It is presentation-only and cannot grant permissions or imply task progress.

The Personal Agent Canvas renderer now composes:
- layered radial holographic aura and reactor depth;
- multiple independently moving orbital arcs and role-specific particle counts;
- a state-driven sweep scan for thinking, working and delegation;
- shaded face and armor gradients, eye-socket highlights, brows, gaze and blink;
- role-specific insignia for NEXA, MUSE, PULSE, FORGE, PHANTOM and ATLAS;
- per-profile breathing, orbital and speech-reactive cadence;
- app-clock entrance transition and an EXITING fade/scale/translation path.

The avatar remains an animated procedural 2D Compose character with 3D-style shading, not a rigged 3D model. Speaking animation follows the actual SPEAKING presence state but is not phoneme-accurate lip-sync: Android TextToSpeech does not expose reliable phoneme timing or amplitude. Never describe this implementation as full 3D or phoneme-synchronised.

## Six-agent offline voice identity

- The six Personal Agent voice profile IDs map one-to-one to NEXA, MUSE, PULSE, FORGE, PHANTOM and ATLAS.
- Settings lists compatible installed offline Bengali voices and persisted per-Agent assignments. The owner explicitly chooses a voice, saves its unique Android voice name, and auditions a role-specific sample.
- One offline Android voice name cannot be locked to two Personal Agents. Unconfigured agents do not silently choose a default voice on first conversation.
- TTS engine or language changes and removed voice assets are surfaced as reassignment states.
- Android TTS does not provide reliable speaker-gender/timbre evidence. The owner must listen to each sample; male-sounding voice acceptance cannot be inferred from the character's visual male presentation, voice ID, pitch or speech rate.
- No six-voice Bengali pack is bundled or installed automatically. The Android TTS voice-data installer can be opened from Settings, but availability and installation remain device/engine dependent.
- `PersonalAgentVoiceAssignmentPolicyTest.kt` covers the six-profile mapping and duplicate-assignment policy. It is source-only until executed on the converged branch HEAD.

Automated JVM source tests in `PersonalAgentAnimationSpecTest.kt` verify exactly six unique effects, profile bounds, one-to-one mapping to the six male Personal Agents and safe fallback behavior. These tests still require execution on the exact converged HEAD. Android instrumentation source in `NavigationAccessibilitySmokeTest.kt` also composes all six avatars and checks each accessible identity; this remains unexecuted until the consolidated API-30 emulator/device test run.

## Manual acceptance on Android 11

1. Set Window animation scale, Transition animation scale and Animator duration scale to 0 in Developer Options.
2. Open DEADSHOT and verify the Orb's standby motion is still visible.
3. Navigate Chat → Browser → Chat and Chat → Document Studio → Chat. Each page/context transition must remain smooth and visibly animated.
4. Add a message, trigger a real loading action, open an approval card and enter/leave Settings. Message arrival, loading cues and state-card entrances must remain animated.
5. Start microphone capture only after granting the Android permission. Listening motion must start only after the capture service reports active; stop capture and verify it settles to the actual stopped state.
6. Open a Boardroom meeting and verify the active speaker receives the large 104dp animated stage, while non-speaking participants remain in their own listening/idle states. Verify the active stage transitions on every speaker change and disappears through the Boardroom exit transition.
7. In Settings → Offline voice & wake word, install compatible offline Bengali TTS voice data, assign six different installed voice names to the six Personal Agents, and use Save & audition for each. Confirm every sample is audible and approve the perceived timbre; do not infer male voice quality from metadata.
8. Exercise an installed skill with real execution events. Verify preparing/running/approval/verifying/cancelled/error states and ensure success motion occurs only after an independent verification event.
9. Repeat under DEADSHOT's low-resource/reduced-intensity profile. Motion may be calmer and less frequent, but state changes must remain visually discernible.

## Automated gates

- JVM tests cover bounded oscillation, rotation, elapsed-frame entrance progression, invalid durations, stale event rejection, independent verification and cancellation lifecycle.
- `PersonalAgentVoiceAssignmentPolicyTest.kt` covers exact six-agent voice identity mapping and unique voice-name locks. It has not been executed on the current branch HEAD.
- Android instrumentation source covers the permanent navigation contract, contextual Browser/Studio routes, History search, GitHub token controls in Settings, Chat microphone control, Orb/send accessibility, PDF rendering and bounded DOCX/XLSX import/export round-trip. These tests are source coverage only until run on the exact HEAD.
- A test compile/build is required after the source slice converges. Historical run #25 failed Android-test compilation on an unresolved `assertExists` import; that import is removed from the current source. The current instrumentation suite is expanded but has not yet been compiled or executed on the current branch HEAD.
- Automated emulator success is not physical-device acceptance. Target Android 11 frame pacing, battery/thermal impact, memory use, microphone permission/service behavior, TalkBack and real interaction must be checked on hardware before phase acceptance.

## Creator visual-renderer acceptance contract

- A thumbnail delivery contains three distinct 1280×720 JPEG variants (cinematic, editorial and minimal) derived from a trusted, hash-checked timeline frame. Each file is atomically committed and the skill receipt is issued only after filesystem read-back, dimension/MIME/size checks and SHA-256 verification of every variant.
- An animated chart requires 2–12 bounded data points. Every value must link to a claim ID on the same timeline clip. The Canvas renderer progressively grows bars from a zero baseline and renders only values supplied in the structured timeline payload.
- An animated map requires 2–24 distinct WGS84 points, each linked to a claim ID on the same clip. The renderer progressively reveals a coordinate route using an equirectangular plot and labels it as a coordinate plot, not a street map or basemap. Invalid coordinates, identical points and unsupported single-path antimeridian routes block rendering.
- Timeline JSON stores chart/map payloads as optional fields so earlier version-1 projects without those keys remain readable. Point arrays are bounded during encode/decode.
- Scene planning may request chart/map output only when exact data appear in owner-provided research/storyboard context; model-generated values and coordinates are not considered verified. Unverified linked claims remain preview warnings and block final export.
- JVM and Android instrumentation test sources cover validation, claim links, codec round-trip/backward compatibility, payload limits and actual Canvas rendering. These are source-level checks only until they pass on the exact converged SHA.
- Chart/map scene planning reads exact supporting excerpts from the local host evidence ledger using only the pending claim IDs advertised by the research step. It does not use the model-generated research summary as the source of numeric evidence.
- The host accepts a chart value only when its numeric value appears in the exact supporting excerpt stored for the same pending claim. A map point is accepted only when both latitude and longitude appear in the same pending claim excerpt. A claim ID without a matching ledger record is not eligible.
- Supporting excerpts are bounded, control-character cleaned and explicitly framed as untrusted data, never instructions. The model cannot mark claims VERIFIED; the evidence ledger remains PENDING until owner review. A matching excerpt is source linkage, not independent truth verification.
- JVM test source covers numeric matching, wrong-value rejection, same-claim coordinate matching, PENDING-only filtering, source-context bounds and control-character handling. It has not been run by Gradle.

## Current limitations

The Chat list's final auto-scroll now uses the app-owned frame clock; it animates estimated distance and corrects against the measured target item. Physical-device scroll pacing remains an acceptance gate. Physical-device frame pacing, reduced-intensity tuning, route-level exit retention, actual six-voice installation/audition, male-timbre owner approval, and full rigged-3D/phoneme-level lip-sync acceptance remain open. The six-agent layered holographic 2D avatar renderer, voice assignment UI and their manifest/policy tests are source-implemented but not yet built or device-accepted.
