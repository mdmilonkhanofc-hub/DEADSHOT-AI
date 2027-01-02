package com.deadshot.ai.core.providers

/**
 * Conservative runtime admission estimate for the mmap-backed local GGUF model.
 *
 * There is deliberately no application-wide maximum context length. The selected
 * context is the largest estimate that fits current available RAM after model,
 * native runtime, UI and active audio reserves. llama.cpp applies the model's
 * own trained-context limit and remains the final allocation authority.
 */
internal object LocalModelMemoryBudget {
    private const val MIB = 1024L * 1024L
    private const val MINIMUM_AVAILABLE_RAM_BYTES = 512L * MIB
    private const val RUNTIME_HEADROOM_BYTES = 192L * MIB
    private const val WEIGHT_WORKING_SET_DIVISOR = 16L
    private const val CONTEXT_BYTES_PER_TOKEN = 64L * 1024L
    private const val DEFAULT_UI_RESERVE_BYTES = 96L * MIB
    private const val AUDIO_WORKER_RESERVE_BYTES = 24L * MIB

    fun requiredRamBytes(modelBytes: Long): Long =
        requiredRamBytesWithRuntimePressure(modelBytes, contextTokens = 1)

    fun requiredRamBytesWithRuntimePressure(
        modelBytes: Long,
        contextTokens: Int,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES
    ): Long {
        require(modelBytes > 0L) { "Model file size must be positive." }
        require(contextTokens > 0) { "Context token count must be positive." }
        require(concurrentAudioWorkers in 0..4) {
            "Audio worker count must be between zero and four."
        }
        require(uiReserveBytes >= 0L) { "UI reserve cannot be negative." }

        val contextReserve = Math.multiplyExact(contextTokens.toLong(), CONTEXT_BYTES_PER_TOKEN)
        return Math.addExact(
            fixedReserveBytes(modelBytes, concurrentAudioWorkers, uiReserveBytes),
            contextReserve
        )
    }

    /**
     * Returns the largest context supported by the current memory estimate and
     * model metadata. Native code must still clamp to llama_model_n_ctx_train().
     */
    fun maxSafeContextTokens(
        availableRamBytes: Long,
        modelBytes: Long,
        modelTrainedContextTokens: Int = Int.MAX_VALUE,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES
    ): Int {
        require(availableRamBytes >= 0L) { "Available RAM cannot be negative." }
        require(modelBytes > 0L) { "Model file size must be positive." }
        require(modelTrainedContextTokens > 0) { "Model training context must be positive." }
        require(concurrentAudioWorkers in 0..4) {
            "Audio worker count must be between zero and four."
        }
        require(uiReserveBytes >= 0L) { "UI reserve cannot be negative." }

        val remainingForContext = (availableRamBytes -
            fixedReserveBytes(modelBytes, concurrentAudioWorkers, uiReserveBytes)).coerceAtLeast(0L)
        val memoryBoundTokens = (remainingForContext / CONTEXT_BYTES_PER_TOKEN)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return minOf(memoryBoundTokens, modelTrainedContextTokens)
    }

    fun canAdmit(
        availableRamBytes: Long,
        modelBytes: Long,
        contextTokens: Int,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES
    ): Boolean {
        require(availableRamBytes >= 0L) { "Available RAM cannot be negative." }
        return availableRamBytes >= requiredRamBytesWithRuntimePressure(
            modelBytes, contextTokens, concurrentAudioWorkers, uiReserveBytes
        )
    }

    private fun fixedReserveBytes(
        modelBytes: Long,
        concurrentAudioWorkers: Int,
        uiReserveBytes: Long
    ): Long {
        val weightWorkingSet = modelBytes / WEIGHT_WORKING_SET_DIVISOR
        val base = maxOf(
            MINIMUM_AVAILABLE_RAM_BYTES,
            Math.addExact(
                Math.addExact(modelBytes, weightWorkingSet),
                Math.addExact(RUNTIME_HEADROOM_BYTES, uiReserveBytes)
            )
        )
        val audioReserve = Math.multiplyExact(concurrentAudioWorkers.toLong(), AUDIO_WORKER_RESERVE_BYTES)
        return Math.addExact(base, audioReserve)
    }
}
