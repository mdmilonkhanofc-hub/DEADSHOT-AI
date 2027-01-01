# AI Orb 2.0, Agent Summoning and Interactive Boardroom

## Implemented in this source increment

- The Orb is a persistent Chat command-center header, not only an empty-chat welcome illustration.
- A deterministic state reducer distinguishes listening, thinking, generating, speaking, executing, approval, verifying, verified, paused, offline, error and disabled.
- Tap toggles Voice Mode through the existing Android permission/model lifecycle. Long-press exposes controls for voice, task stop, Agents, Full Board and dismissal.
- The command router exposes active Agent, presence and Boardroom StateFlows to Compose.
- A Personal Agent Center lists the six registered profiles and summons a selected Agent without widening skills or permissions.
- Summoned Agents appear in a state-driven procedural holographic presence card and can be dismissed.
- Unqualified Board Meeting commands default to all six members (Normal 3 + Dark 3), independent of the active chat persona. Explicit Normal and Dark requests remain team-specific.
- Boardroom turns are sequential: each member after the first receives the actual earlier turns from the same round and is instructed to respond directly.
- Two rounds are requested by default; the runtime's existing 1–6 round validation remains authoritative.
- Existing encrypted persistence, per-agent private memory, unique voice locks, Sentinel and owner approval remain in control.

## Deferred product work

The new character presence is procedural Canvas artwork, not final illustrated or 3D character assets. The current Android TTS interface exposes playback lifecycle rather than viseme/phoneme data or raw audio samples; no phoneme-level lip-sync or measured audio waveform is claimed. Broader Settings/Creator Studio redesign, PDF OCR and physical Android 11 device acceptance remain separate gates.

## Verification

JVM tests cover Orb state precedence, Mixed Board roster membership, parser routing and direct-reply Boardroom prompt contract. Android instrumentation covers Orb touch controls and summoned Agent presence. CI must run on the exact commit; emulator success does not replace physical-device acceptance.
