# DEADSHOT AI voice identity specification

## Required voice inventory

The application reserves exactly eight distinct offline Bangla voice identities:

| Identity | Character / agent ID | Voice slot | Voice profile |
|---|---|---:|---|
| Normal lead character | `normal` | 0 | `voice.bn-BD.normal` |
| Dark lead character | `dark` | 1 | `voice.bn-BD.dark` |
| Normal Agent N1 — Intelligence & Operations | `normal_n1` | 2 | `voice.bn-BD.normal.n1` |
| Normal Agent N2 — Engineering & Production | `normal_n2` | 3 | `voice.bn-BD.normal.n2` |
| Normal Agent N3 — Communications & Publishing | `normal_n3` | 4 | `voice.bn-BD.normal.n3` |
| Dark Agent D1 — Cyber Intelligence | `dark_d1` | 5 | `voice.bn-BD.dark.d1` |
| Dark Agent D2 — Security Engineering | `dark_d2` | 6 | `voice.bn-BD.dark.d2` |
| Dark Agent D3 — Forensics & Defense | `dark_d3` | 7 | `voice.bn-BD.dark.d3` |

The six agents each own one voice. The two lead characters each own one voice. Skills do not receive individual voice identities. Debate-only expert personas reuse the Normal or Dark lead voice and must not consume or override any of the six agent voice slots.

## Runtime requirements

- Use installed offline Bangla TTS voices only for this reserved voice inventory.
- Persist a stable voice lock per voice profile so one agent cannot silently take another agent's voice.
- Keep each identity's prosody profile distinct; pitch/rate variation is supplementary and is not a substitute for a distinct installed voice.
- If the device does not have enough compatible offline Bangla voices, report the missing inventory clearly. Do not claim that all eight natural voices are available and do not silently substitute another agent's voice.
- The Android TTS engine and device voice pack determine actual Bangla naturalness. Source-level slot allocation cannot certify audio quality; verify on a physical device with the eight installed voices.
- Voice mode defaults to ON on each fresh app process. The owner can turn it OFF or ON using supported Bengali or English commands. Microphone permission and verified ASR assets are prerequisites for continuous listening.

## Acceptance checklist

- [ ] Eight compatible offline Bangla voices are enumerated on the target phone.
- [ ] All eight selected voice names are distinct and stable across app restarts.
- [ ] Each of the six agents speaks with its own assigned voice.
- [ ] Normal and Dark speak with their own two lead voices.
- [ ] Debate-only experts reuse a lead voice without changing agent voice locks.
- [ ] Bengali speech is listened to and reviewed for pronunciation, cadence and intelligibility on the target phone.
- [ ] Voice ON/OFF command, startup default and microphone permission flows pass device tests.
