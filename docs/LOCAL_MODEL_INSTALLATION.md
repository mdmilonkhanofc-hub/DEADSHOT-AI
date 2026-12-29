# Local Qwen2.5-1.5B Text Master Brain

The local inference path uses the repository's pinned llama.cpp Android NDK/JNI adapter for ARM64. The model is not bundled in the APK. Model weights are downloaded only after installation, from Settings, after an explicit owner action.

## On-device installation

1. Install the APK normally.
2. Open Settings → Local Master Brain.
3. Tap **Download Qwen2.5-1.5B-Instruct Q4_K_M**. The app downloads the immutable Hugging Face revision using HTTP Range when supported. The UI reports actual downloaded bytes and percentage against the pinned 1,117,320,736-byte artifact.
4. A completed transfer is accepted only after HTTP range/length checks, the GGUF header check and the pinned SHA-256 pass. Installation uses an app-private temporary file and an atomic replacement/rollback; interrupted downloads remain resumable.
5. Tap **Load**. The app checks model integrity and current Android memory pressure before native initialization. The UI follows llama.cpp's real model-load progress callback, then reports context and system-prompt preparation.
6. Qwen2.5-1.5B-Instruct documents a 32,768-token context window, while this pinned GGUF's embedded default context metadata is 8,192. For this exact selected Qwen model only, Kotlin passes a 32,768 context override to llama.cpp using the `qwen2.context_length` metadata key. Native load verifies that the effective model context is exactly 32,768 and fails closed if the override is ignored. Other imported GGUF models receive no override. Q8_0 K/V cache reduces context memory; the RAM admission check includes the full 32K cache and reserves memory for other skills, UI and active audio workers.
7. The local model is text-only. It does not download, map, initialize or execute a separate vision projector or image model. Vision remains in the separately configured system.
8. The app never includes GGUF weights in the APK, never auto-downloads on first launch and never silently routes local/private prompts to a cloud provider.

## Pinned upstream model artifact

- Repository: `Qwen/Qwen2.5-1.5B-Instruct-GGUF`
- Revision: `91cad51170dc346986eccefdc2dd33a9da36ead9`
- File: `qwen2.5-1.5b-instruct-q4_k_m.gguf`
- Quantization: `Q4_K_M`
- Exact size: `1,117,320,736` bytes (Hugging Face displays 1.12 GB)
- SHA-256: `6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e`
- License: Apache-2.0

## Native adapter

- llama.cpp commit: `2d69dd657e5ef863759e435e42feed3bcbf01dff`
- Android API: 30+; ABI: `arm64-v8a`; CPU inference.
- Existing Kotlin `LocalLlamaProvider` → `LocalLlamaRuntime` → `InferenceEngine` JNI adapter is reused.
- Native load progress comes from llama.cpp `llama_model_params.progress_callback`; it is not a timer-based estimate.
- K/V cache uses `GGML_TYPE_Q8_0`; the selected Qwen2.5 model receives a model-specific `qwen2.context_length=32768` override. The loader verifies the resulting native context before declaring the model ready.
- No extra inference runtime or vision adapter is required.

## Memory behavior

The preflight budgets the pinned model weights, mmap working-set headroom, the full 32K Q8 K/V cache, native runtime, UI, a 384 MiB reserve for other skills, and active audio-worker overhead. Actual Android memory allocation remains authoritative. If available memory is below the full estimate, loading fails with a diagnostic rather than silently taking memory reserved for other foreground skills or risking an avoidable OOM.
