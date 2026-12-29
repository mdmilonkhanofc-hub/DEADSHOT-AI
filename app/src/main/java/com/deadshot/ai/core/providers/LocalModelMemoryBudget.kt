package com.deadshot.ai.core.providers

/**
 * Admission estimate for the mmap-backed ARM64 CPU profile.
 *
 * Qwen2.5-1.5B has 28 layers and 2 KV heads. With Q8_0 K/V cache, 16 KiB/token
 * is a conservative planning estimate. A separate 384 MiB remains reserved for
 * foreground skills and their adapters; GGUF length is not resident RAM.
 * Android's allocator remains the final authority.
 */
internal object LocalModelMemoryBudget {
    private const val MIB = 1024L * 1024L
    private const val MINIMUM_AVAILABLE_RAM_BYTES = 512L * MIB
    private const val RUNTIME_HEADROOM_BYTES = 192L * MIB
    private const val WEIGHT_WORKING_SET_DIVISOR = 16L
    private const val Q8_KV_BYTES_PER_TOKEN = 16L * 1024L
    private const val DEFAULT_UI_RESERVE_BYTES = 96L * MIB
    private const val SKILL_RUNTIME_RESERVE_BYTES = 384L * MIB
    private const val AUDIO_WORKER_RESERVE_BYTES = 24L * MIB

    fun requiredRamBytes(modelBytes: Long): Long =
        requiredRamBytesWithRuntimePressure(modelBytes)

    fun requiredRamBytesWithRuntimePressure(
        modelBytes: Long,
        contextTokens: Int = MIN_CONTEXT_TOKENS,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES
    ): Long {
        require(modelBytes > 0L) { "Model file size must be positive." }
        require(contextTokens >= MIN_CONTEXT_TOKENS) {
            "Context must be at least $MIN_CONTEXT_TOKENS tokens."
        }
        require(concurrentAudioWorkers in 0..4) {
            "Audio worker count must be between zero and four."
        }
        require(uiReserveBytes >= 0L) { "UI reserve cannot be negative." }

        val weightWorkingSet = modelBytes / WEIGHT_WORKING_SET_DIVISOR
        val contextReserve = Math.multiplyExact(contextTokens.toLong(), Q8_KV_BYTES_PER_TOKEN)
        val audioReserve = Math.multiplyExact(concurrentAudioWorkers.toLong(), AUDIO_WORKER_RESERVE_BYTES)
        val base = Math.addExact(
            Math.addExact(
                Math.addExact(modelBytes, weightWorkingSet),
                Math.addExact(RUNTIME_HEADROOM_BYTES, contextReserve)
            ),
            Math.addExact(
                Math.addExact(uiReserveBytes, SKILL_RUNTIME_RESERVE_BYTES),
                audioReserve
            )
        )
        return maxOf(MINIMUM_AVAILABLE_RAM_BYTES, base)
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
}
