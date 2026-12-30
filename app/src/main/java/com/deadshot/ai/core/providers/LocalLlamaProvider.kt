package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.ModelProvider
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelResponse
import com.deadshot.ai.core.brain.ProviderFamily
import kotlinx.coroutines.CancellationException

/** Runs the prompt on the imported GGUF model without network access. */
class LocalLlamaProvider(
    private val runtime: LocalLlamaRuntime
) : ModelProvider {
    override val id: String = "local-llama.cpp"
    override val family: ProviderFamily = ProviderFamily.LOCAL
    override val isLocal: Boolean = true
    override val supportsPersonalData: Boolean = true
    override val supportsImages: Boolean = false
    // Installed models are lazily loaded on demand; memory preflight runs at load time.
    override val isReady: Boolean
        get() = runtime.isQwen35Installed

    override suspend fun generate(request: ModelRequest): Result<ModelResponse> {
        return try {
            require(isReady) { "Install Qwen3.5-2B before using the local Master Brain." }
            if (!runtime.isQwen35Loaded) runtime.loadSelectedModel()
            require(request.image == null) {
                "The on-device Qwen Master Brain is text-only. Use the separately approved image-analysis route."
            }
            val answer = runtime.generate(request.prompt)
            require(answer.isNotBlank()) { "The local model returned an empty response." }
            Result.success(ModelResponse(answer, id))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
}
