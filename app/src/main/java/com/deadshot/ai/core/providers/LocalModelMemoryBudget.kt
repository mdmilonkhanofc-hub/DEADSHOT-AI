package com.deadshot.ai.core.providers

/**
 * RAM admission for the mmap-backed ARM64 CPU profile.
 *
 * Qwen2.5-1.5B has 28 layers and 2 KV heads. With the native Q8_0 K/V cache,
 * 16 KiB/token is used as a conservative planning estimate. The budget also includes
 * 96 MiB for UI, 384 MiB for other Skills, runtime/audio working sets, and 512 MiB
 * (768 MiB during audio capture) that must remain free after admission. Android's
 * allocator remains authoritative and the app rechecks memory before ASR inference.
 */
internal object LocalModelMemoryBudget {
    private const val MIB = 1024L * 1024L
    // Minimum free memory that must remain AFTER the local model is admitted.
    // Whisper Tiny independently requires 768 MiB before its CPU inference starts.
    private const val MINIMUM_REMAINING_RAM_BYTES = 512L * MIB
    private const val MINIMUM_REMAINING_RAM_WITH_AUDIO_BYTES = 768L * MIB
    private const val RUNTIME_HEADROOM_BYTES = 192L * MIB
    private const val WEIGHT_WORKING_SET_DIVISOR = 16L
    const val QWEN_Q8_CONTEXT_BYTES_PER_TOKEN = 16L * 1024L
    const val IMPORTED_CONTEXT_BYTES_PER_TOKEN = 64L * 1024L
    private const val DEFAULT_UI_RESERVE_BYTES = 96L * MIB
    private const val SKILL_RUNTIME_RESERVE_BYTES = 384L * MIB
    // Whisper Tiny encoder/decoder (~99 MiB), PCM/features, VAD/KWS and native workspace.
    private const val AUDIO_WORKER_RESERVE_BYTES = 192L * MIB

    private val qwenContextProfiles = intArrayOf(32_768, 16_384, 8_192, 4_096, 2_048)

    fun requiredRamBytes(modelBytes: Long): Long =
        requiredRamBytesWithRuntimePressure(modelBytes)

    fun requiredRamBytesWithRuntimePressure(
        modelBytes: Long,
        contextTokens: Int = MIN_CONTEXT_TOKENS,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES,
        contextBytesPerToken: Long = QWEN_Q8_CONTEXT_BYTES_PER_TOKEN
    ): Long {
        require(modelBytes > 0L) { "Model file size must be positive." }
        require(contextTokens in MIN_CONTEXT_TOKENS..MAX_CONTEXT_TOKENS) {
            "Context must be between $MIN_CONTEXT_TOKENS and $MAX_CONTEXT_TOKENS tokens."
        }
        require(concurrentAudioWorkers in 0..4) {
            "Audio worker count must be between zero and four."
        }
        require(uiReserveBytes >= 0L) { "UI reserve cannot be negative." }
        require(contextBytesPerToken > 0L) { "Context memory estimate must be positive." }

        val weightWorkingSet = modelBytes / WEIGHT_WORKING_SET_DIVISOR
        val contextReserve = Math.multiplyExact(contextTokens.toLong(), contextBytesPerToken)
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
        val remainingHeadroom = if (concurrentAudioWorkers > 0) {
            MINIMUM_REMAINING_RAM_WITH_AUDIO_BYTES
        } else {
            MINIMUM_REMAINING_RAM_BYTES
        }
        // Available RAM is measured BEFORE loading the model. Add all model/runtime
        // allocations AND the minimum free headroom that must remain after admission.
        return Math.addExact(base, remainingHeadroom)
    }

    fun largestAdmissibleContextTokens(
        availableRamBytes: Long,
        modelBytes: Long,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES
    ): Int {
        require(availableRamBytes >= 0L) { "Available RAM cannot be negative." }
        return qwenContextProfiles.firstOrNull { contextTokens ->
            availableRamBytes >= requiredRamBytesWithRuntimePressure(
                modelBytes = modelBytes,
                contextTokens = contextTokens,
                concurrentAudioWorkers = concurrentAudioWorkers,
                uiReserveBytes = uiReserveBytes
            )
        } ?: 0
    }

    fun canAdmit(
        availableRamBytes: Long,
        modelBytes: Long,
        contextTokens: Int = MIN_CONTEXT_TOKENS,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES,
        contextBytesPerToken: Long = QWEN_Q8_CONTEXT_BYTES_PER_TOKEN
    ): Boolean {
        require(availableRamBytes >= 0L) { "Available RAM cannot be negative." }
        return availableRamBytes >= requiredRamBytesWithRuntimePressure(
            modelBytes, contextTokens, concurrentAudioWorkers, uiReserveBytes, contextBytesPerToken
        )
    }

    const val MIN_CONTEXT_TOKENS = 2_048
    const val MAX_CONTEXT_TOKENS = 32_768
    const val MAX_IMPORTED_CONTEXT_TOKENS = 4_096
}
