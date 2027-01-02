# Deferred Qwen3.5 vision overlay

These three source files are preserved from the earlier PR #18 implementation, but are deliberately not part of the active Android source set.

The current main application uses a pinned Qwen2.5-1.5B **text-only** local Master Brain. Its active `LocalLlamaProvider` rejects image payloads and its `LocalLlamaRuntime` does not install or initialize the Qwen3.5 vision projector. The PR #18 one-shot card instead calls Qwen3.5-specific runtime APIs and JNI symbols that are not available in the current main runtime. Re-enabling this source in `app/src/main` without a compatible model/runtime port would create a false capability claim and may break compilation or native loading.

The supported screen feature in the active application is `LiveScreenShareService`: owner-started Android MediaProjection, local Bengali/English OCR, and local-only Master Brain interpretation. It does not claim pixel-level Qwen vision.

Reintegration requires a model-compatible projector, a corresponding pinned native libmtmd build for both supported ABIs, explicit current-AppContainer/Compose wiring, model/RAM headroom tests, local-only routing tests, and physical-device acceptance. The original source is retained here for that work; it is not compiled into the current APK.
