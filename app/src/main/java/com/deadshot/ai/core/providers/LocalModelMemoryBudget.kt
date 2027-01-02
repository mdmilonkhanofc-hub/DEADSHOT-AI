package com.deadshot.ai.core.providers

/**
 * RAM admission for the mmap-backed ARM64 CPU profile.
 *
 * GGUF weights are memory-mapped, not copied wholesale into a non-reclaimable Java heap.
 * Android may reclaim clean file-backed pages and fault them back in later. Admission
 * therefore reserves a conservative half-model resident working set plus separate
 * page-cache headroom rather than treating the entire disk file as resident RAM.
 * Qwen's Q8_0 KV cache is budgeted at 16 KiB/token. UI, other-Skill, runtime/audio
 * reserves and minimum post-admission free memory remain explicit. Android's allocator
 * and low-memory killer remain authoritative.
 */
internal object LocalModelMemoryBudget {
    private const val MIB = 1024L * 1024L
    // Minimum free memory that must remain AFTER the local model is admitted.
    // Whisper Tiny independently requires 768 MiB before its CPU inference starts.
    private const val MINIMUM_REMAINING_RAM_BYTES = 512L * MIB
    private const val MINIMUM_REMAINING_RAM_WITH_AUDIO_BYTES = 768L * MIB
    private const val RUNTIME_HEADROOM_BYTES = 192L * MIB
    private const val MMAP_RESIDENT_WORKING_SET_DIVISOR = 2L
    private const val MMAP_PAGE_CACHE_HEADROOM_DIVISOR = 16L
    const val QWEN_Q8_CONTEXT_BYTES_PER_TOKEN = 16L * 1024L
    const val IMPORTED_CONTEXT_BYTES_PER_TOKEN = 64L * 1024L
    private const val DEFAULT_UI_RESERVE_BYTES = 96L * MIB
    private const val SKILL_RUNTIME_RESERVE_BYTES = 384L * MIB
    // Whisper Tiny encoder/decoder (~99 MiB), PCM/features, VAD/KWS and native workspace.
    private const val AUDIO_WORKER_RESERVE_BYTES = 192L * MIB

    // Qwen2.5's documented native model window is 32,768 tokens. This is a model
    // capability boundary, not an application profile ladder or a user-configured cap.
    // Context below this ceiling is calculated continuously from live memory, never from fixed tiers.

    fun requiredRamBytes(modelBytes: Long): Long =
        requiredRamBytesWithRuntimePressure(modelBytes)

    fun requiredRamBytesWithRuntimePressure(
        modelBytes: Long,
        contextTokens: Int = DEFAULT_CONTEXT_TOKENS,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES,
        contextBytesPerToken: Long = QWEN_Q8_CONTEXT_BYTES_PER_TOKEN
    ): Long {
        require(modelBytes > 0L) { "Model file size must be positive." }
        require(contextTokens >= 0) {
            "Context token count cannot be negative."
        }
        require(concurrentAudioWorkers in 0..4) {
            "Audio worker count must be between zero and four."
        }
        require(uiReserveBytes >= 0L) { "UI reserve cannot be negative." }
        require(contextBytesPerToken > 0L) { "Context memory estimate must be positive." }

        // The model is loaded with llama.cpp mmap/lazy mode. Reserve a conservative
        // half-model resident working set, not the entire file as non-reclaimable RAM.
        // Add a separate 1/16-file allowance for page-cache/native mapping overhead.
        val weightWorkingSet = modelBytes / MMAP_RESIDENT_WORKING_SET_DIVISOR
        val pageCacheHeadroom = modelBytes / MMAP_PAGE_CACHE_HEADROOM_DIVISOR
        val contextReserve = Math.multiplyExact(contextTokens.toLong(), contextBytesPerToken)
        val audioReserve = Math.multiplyExact(concurrentAudioWorkers.toLong(), AUDIO_WORKER_RESERVE_BYTES)
        val base = Math.addExact(
            Math.addExact(
                Math.addExact(weightWorkingSet, pageCacheHeadroom),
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

    /**
     * Uses every safely admissible token up to the model's own context window.
     * There is no application profile ladder: the result is calculated from the
     * current RAM snapshot and the measured conservative bytes-per-token estimate.
     */
    fun largestAdmissibleContextTokens(
        availableRamBytes: Long,
        modelBytes: Long,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES,
        modelMaxContextTokens: Int = MAX_CONTEXT_TOKENS,
        contextBytesPerToken: Long = QWEN_Q8_CONTEXT_BYTES_PER_TOKEN
    ): Int {
        require(availableRamBytes >= 0L) { "Available RAM cannot be negative." }
        require(modelMaxContextTokens >= MIN_CONTEXT_TOKENS) {
            "Model-native context window is below the minimum viable native context."
        }
        require(contextBytesPerToken > 0L) { "Context memory estimate must be positive." }
        val fixedRequiredBytes = requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = 0,
            concurrentAudioWorkers = concurrentAudioWorkers,
            uiReserveBytes = uiReserveBytes,
            contextBytesPerToken = contextBytesPerToken
        )
        val contextBudgetBytes = (availableRamBytes - fixedRequiredBytes).coerceAtLeast(0L)
        val memoryLimitedTokens = contextBudgetBytes / contextBytesPerToken
        val selected = minOf(modelMaxContextTokens.toLong(), memoryLimitedTokens).toInt()
        return if (selected >= MIN_CONTEXT_TOKENS) selected else 0
    }

    fun canAdmit(
        availableRamBytes: Long,
        modelBytes: Long,
        contextTokens: Int = DEFAULT_CONTEXT_TOKENS,
        concurrentAudioWorkers: Int = 0,
        uiReserveBytes: Long = DEFAULT_UI_RESERVE_BYTES,
        contextBytesPerToken: Long = QWEN_Q8_CONTEXT_BYTES_PER_TOKEN
    ): Boolean {
        require(availableRamBytes >= 0L) { "Available RAM cannot be negative." }
        return availableRamBytes >= requiredRamBytesWithRuntimePressure(
            modelBytes, contextTokens, concurrentAudioWorkers, uiReserveBytes, contextBytesPerToken
        )
    }

    const val DEFAULT_CONTEXT_TOKENS = 2_048
    const val MIN_CONTEXT_TOKENS = 69
    const val MAX_CONTEXT_TOKENS = 32_768 // Qwen2.5 model-native maximum, not an app-imposed limit
}
