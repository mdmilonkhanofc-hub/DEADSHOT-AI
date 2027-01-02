# Local Qwen2.5-1.5B-Instruct Text Master Brain

The local inference path uses the repository's pinned llama.cpp Android NDK/JNI adapter for ARM64. The model is not bundled in the APK. Model weights are downloaded only after an explicit owner action from Settings.

## On-device installation

1. Install the APK normally.
2. Open Settings → Local Master Brain.
3. Tap **Download Qwen2.5-1.5B-Instruct Q5_K_M**. The app downloads an immutable Hugging Face revision using HTTP Range where supported, with a 45-second connect timeout, 90-second read timeout, bounded automatic retry/backoff for transient network errors, and visible byte progress. Interrupted `.part` files resume on the next attempt. The pinned artifact is exactly 1,285,494,304 bytes.
4. A completed transfer is accepted only after HTTP range/length checks, the GGUF header check and the pinned SHA-256 pass. Installation uses an app-private temporary file and an atomic replacement/rollback; interrupted downloads remain resumable.
5. Tap **Load**. The app checks model integrity and current Android memory pressure before native initialization. It calculates the largest exact context length that fits the current RAM snapshot while preserving foreground UI, other-skill and active audio-worker reserves. There is no fixed application context-profile ladder. The only upper boundary is Qwen2.5's own documented 32,768-token model window; if even the minimum viable native context does not fit safely, loading fails with a memory diagnostic.
6. The native loader applies and verifies the selected context override for this exact Qwen model. K/V cache uses Q8_0. Since llama.cpp loads the weights with mmap/lazy mode, admission reserves a conservative mapped resident working set plus page-cache headroom; it does not treat the entire GGUF file as permanently resident heap RAM. Other imported GGUF models use their own native context metadata and a conservative 64 KiB/token RAM estimate; llama.cpp clamps the admitted context to each model's native window.
7. Qwen2.5-1.5B-Instruct documents a 32,768-token context window and 8,192-token maximum generation. The application does not force 32K when available RAM is insufficient; it selects the exact largest token count admitted by the device's current memory. Native inference clamps the requested output length to the actual remaining context after the system prompt, user prompt and preserved conversation.
8. The local model is text-only. It does not download, map, initialize or execute a separate vision projector or image model. Vision remains in the separately configured system.
9. The app never includes GGUF weights in the APK, never auto-downloads on first launch and never silently routes local/private prompts to a cloud provider.

## Pinned upstream model artifact

- Repository: `Qwen/Qwen2.5-1.5B-Instruct-GGUF`
- Revision: `91cad51170dc346986eccefdc2dd33a9da36ead9`
- File: `qwen2.5-1.5b-instruct-q5_k_m.gguf`
- Quantization: `Q5_K_M`
- Exact size: `1,285,494,304` bytes
- SHA-256: `b46661073c18e5b56a41fa320975f866a00def1ff08feef4718e013258896f8c`
- License: Apache-2.0

## Native adapter

- llama.cpp commit: `2d69dd657e5ef863759e435e42feed3bcbf01dff`
- Android API: 30+; ABI: `arm64-v8a`; CPU inference.
- Existing Kotlin `LocalLlamaProvider` → `LocalLlamaRuntime` → `InferenceEngine` JNI adapter is reused.
- Native load progress comes from llama.cpp `llama_model_params.progress_callback`; it is not a timer-based estimate.
- K/V cache uses `GGML_TYPE_Q8_0`. The selected Qwen context is applied through the `qwen2.context_length` metadata override and verified before native context allocation.
- No extra inference runtime or vision adapter is required.

## Memory behavior

The admission estimate includes the pinned model file, mmap working-set headroom, the Q8 K/V cache estimate, native runtime, a 96 MiB UI reserve, a 384 MiB reserve for other skills, and active audio-worker overhead. Qwen context admission is recomputed from Android's current `availMem` at load time and selects the exact token count supported by the remaining budget, up to the model-native 32,768-token maximum. GGUF file length is not treated as resident RAM. The estimate is a preflight only; Android's allocator remains authoritative.
