# Local Qwen Master Brain and Vision Installation

The local inference engine uses the pinned llama.cpp Android NDK build for ARM64 only. Model GGUF files are not packaged in the APK.

## On-device installation
1. Open Settings → Local Master Brain.
2. Tap Download Qwen3.5-2B text model. The app downloads the immutable model revision using HTTP Range where supported, checks Content-Range and file size, validates the GGUF header, verifies SHA-256, then atomically swaps the file into app-private storage.
3. Tap Load local Master Brain. The runtime checks available RAM and model integrity before llama.cpp loads the text model. It does not auto-load on app start.
4. Image input is a separate optional component. Tap Download Qwen vision projector only when needed. It is a second explicit owner-triggered download, SHA-256 and GGUF validated, also stored privately. Vision loads lazily only for a real image request.
5. The app never includes a GGUF or projector file in the APK, never sends local prompts or images to a cloud fallback, and never reports local inference ready before model load succeeds.

## Pinned upstream source material
- Qwen text model: repository gguf/Qwen3.5-2B-GGUF, revision 19bb3a8fe3d2976d563e3c61e69c75e61806f2bc, Apache-2.0, SHA-256 9a3d0aa6c920f096441139b6a254542da855223fdad06855ea00c6c087fd713d.
- Qwen vision projector: repository wsjwong/Qwen3.5-2B-mmproj-Q8_0-GGUF, revision dc8eebd31d8ca65eacc57fd94f1e9828fa7946b8, SHA-256 3dc9c77a3323342e6a08b85cf715bf8d8d20704fb50723ba2458487703cb9c24, 300–400 MiB.
- llama.cpp native engine commit: 2d69dd657e5ef863759e435e42feed3bcbf01dff. CI prepares this exact source into .ci/llama.cpp; source is not copied as a floating Git submodule.

## Device constraints
The runtime targets ARM64/API 30+ and uses CPU inference. The text context is deliberately capped to a conservative 2K mobile profile; the vision projector is optional and memory-gated. GGUF file length is not treated as resident RAM. The RAM estimate is a preflight only; native allocation and actual device performance remain the final authority.
