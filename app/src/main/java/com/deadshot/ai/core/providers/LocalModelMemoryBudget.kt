package com.deadshot.ai.core.providers

/**
 * Conservative admission estimate for the mmap-backed CPU-only Qwen text profile.
 *
 * GGUF length is not resident RAM. This budget adds a working-set allowance,
 * the full Qwen GQA KV-cache estimate, native/runtime headroom, UI reserve and concurrent
 * audio-worker reserve. Android's native allocator remains the final authority.
 */
internal object LocalModelMemoryBudget {
    private const val MIB = 1024L * 1024L
    private const val MINIMUM_AVAILABLE_RAM_BYTES = 512L * MIB
    private const val RUNTIME_HEADROOM_BYTES = 192L * MIB
    private const val WEIGHT_WORKING_SET_DIVISOR = 16L
    // Conservative 64 KiB per token for the configured Qwen2.5-1.5B mobile profile.
    private const val CONTEXT_BYTES_PER_TOKEN = 64L * 1024L
    private const val DEFAULT_UI_RESERVE_BYTES = 96L * MIB
    private const val AUDIO_WORKER_RESERVE_BYTES = 24L * MIB

    /**
     * Compatibility/default profile when no other model workload is running:
     * Full model-trained context, foreground UI and no separate audio inference worker.
     */
    fun requiredRamBytes(modelBytes: Long): Long =
        requiredRamBytesWithRuntimePressure(modelBytes)

    fun requiredRamBytesWithRuntimePressure(
        modelBytes: Long,
        contextTokens: Int = MIN_CONTEXT_TOKENS,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES
    ): Long {
        require(modelBytes > 0L) { "Model file size must be positive." }
        require(contextTokens in MIN_CONTEXT_TOKENS..MAX_CONTEXT_TOKENS) {
            "Context must be between $MIN_CONTEXT_TOKENS and $MAX_CONTEXT_TOKENS tokens."
        }
        require(concurrentAudioWorkers in 0..4) {
            "Audio worker count must be between zero and four."
        }
        require(uiReserveBytes >= 0L) { "UI reserve cannot be negative." }

        val weightWorkingSet = modelBytes / WEIGHT_WORKING_SET_DIVISOR
        val contextReserve = Math.multiplyExact(contextTokens.toLong(), CONTEXT_BYTES_PER_TOKEN)
        val audioReserve = Math.multiplyExact(concurrentAudioWorkers.toLong(), AUDIO_WORKER_RESERVE_BYTES)
        val base = maxOf(
            MINIMUM_AVAILABLE_RAM_BYTES,
            Math.addExact(
                Math.addExact(
                    Math.addExact(modelBytes, weightWorkingSet),
                    Math.addExact(RUNTIME_HEADROOM_BYTES, contextReserve)
                ),
                uiReserveBytes
            )
        )
        return Math.addExact(base, audioReserve)
    }

    fun canAdmit(
        availableRamBytes: Long,
        modelBytes: Long,
        contextTokens: Int = MIN_CONTEXT_TOKENS,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES
    ): Boolean {
        require(availableRamBytes >= 0L) { "Available RAM cannot be negative." }
        return availableRamBytes >= requiredRamBytesWithRuntimePressure(
            modelBytes, contextTokens, concurrentAudioWorkers, uiReserveBytes
        )
    }

    const val MIN_CONTEXT_TOKENS = 2_048
    const val MAX_CONTEXT_TOKENS = 4_096
}
