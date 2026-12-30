package com.deadshot.ai.core.brain

import com.deadshot.ai.core.knowledge.LocalKnowledgeContextProvider
import kotlinx.coroutines.CancellationException

/**
 * Enriches requests with local catalogue context before routing.
 * All lookup work is offline and the provider's locality/privacy attributes are preserved.
 */
class KnowledgeAugmentingProvider(
    private val delegate: ModelProvider,
    private val knowledge: LocalKnowledgeContextProvider
) : ModelProvider {
    override val id: String get() = delegate.id
    override val supportsPersonalData: Boolean get() = delegate.supportsPersonalData
    override val supportsImages: Boolean get() = delegate.supportsImages
    override val isLocal: Boolean get() = delegate.isLocal
    override val isReady: Boolean get() = delegate.isReady

    override suspend fun generate(request: ModelRequest): Result<ModelResponse> {
        val context = try {
            knowledge.contextFor(request.prompt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ""
        }
        val enriched = if (context.isBlank()) request else request.copy(
            prompt = "$context\n\n${request.prompt}"
        )
        return delegate.generate(enriched)
    }

}
