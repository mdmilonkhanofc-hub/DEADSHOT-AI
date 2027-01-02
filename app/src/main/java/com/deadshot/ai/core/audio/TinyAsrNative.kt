package com.deadshot.ai.core.audio

/**
 * Narrow JNI surface for the pinned TinyASR C API.
 *
 * All calls are blocking and must be made from a worker dispatcher. Model/session
 * handles are owned by the caller and must always be released in a finally block.
 */
internal object TinyAsrNative {
    init {
        System.loadLibrary("tinyasr-jni")
    }

    external fun nativeVersion(): Int

    external fun nativeLoad(
        asrModelPath: String,
        vadModelPath: String,
        threads: Int
    ): Long

    external fun nativeFree(modelHandle: Long)

    /** Returns {"chunks":[[{"text":"...","join":false}, ...], ...]}. */
    external fun nativeTranscribe(
        modelHandle: Long,
        samples: FloatArray,
        language: String
    ): String

    /** Returns "bn|0.91", "en|0.87", or an empty string when uncertain. */
    external fun nativeDetectLanguage(
        languageIdModelPath: String,
        vadModelPath: String,
        samples: FloatArray
    ): String
}
