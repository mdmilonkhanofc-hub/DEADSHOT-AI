package com.deadshot.ai.core.audio

class TinyAsrNative private constructor() {
    external fun nativeVersion(): Int
    external fun nativeLoad(asrPath: String, vadPath: String): Long
    external fun nativeTranscribe(modelHandle: Long, language: String, samples: FloatArray): String
    external fun nativeFree(modelHandle: Long)

    companion object {
        val instance: TinyAsrNative by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            System.loadLibrary("ai-chat")
            TinyAsrNative()
        }
    }
}
