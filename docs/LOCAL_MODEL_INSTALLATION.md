# Local Qwen2.5-1.5B-Instruct Text Master Brain

The local inference engine uses a pinned llama.cpp Android NDK build for ARM64. No GGUF weights are packaged in the APK.

## On-device installation

1. Open Settings → Local Master Brain.
2. Tap Download Qwen2.5-1.5B-Instruct Q5_K_M text model. The app resumes downloads using HTTP Range where supported, checks Content-Range and file size, validates the GGUF header, verifies the pinned file SHA-256, then atomically swaps the file into app-private storage.
3. Tap Load local Master Brain. The runtime checks available RAM and model integrity before llama.cpp loads the text model. It does not auto-load on app start.
4. The local Qwen engine is text-only. It does not download, map, initialize or execute a separate vision projector or image model. Image/screen understanding must use an independently consented OCR or online provider path; raw screen frames must never be forwarded automatically.
5. The app never includes GGUF weights in the APK and never silently routes local/private prompts to a cloud provider. Local inference is marked ready only after native model loading succeeds.

## Pinned upstream source material

- Qwen text model: repository `Qwen/Qwen2.5-1.5B-Instruct-GGUF`, file `qwen2.5-1.5b-instruct-q5_k_m.gguf`, upstream download ref `main`, SHA-256 `b46661073c18e5b56a41fa320975f866a00def1ff08feef4718e013258896f8c`. The runtime verifies the exact file bytes; the URL itself follows the upstream `main` ref, not an immutable commit.
- llama.cpp native engine commit: `2d69dd657e5ef863759e435e42feed3bcbf01dff`. CI prepares this exact source into `.ci/llama.cpp`; source is not copied as a floating Git submodule.

## Device constraints

The runtime targets ARM64/API 30+ and uses CPU inference. The default text context is a conservative 2K mobile profile. A hard 4K ceiling is available only when the full RAM preflight admits it. The estimate includes a conservative 64 KiB per-token KV-cache reserve, model working-set allowance, native/runtime headroom, foreground UI reserve and concurrent audio workers. GGUF file length is not treated as resident RAM. The RAM estimate is a preflight only; native allocation and actual device performance remain the final authority.
