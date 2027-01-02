package com.deadshot.ai.core.audio

/** Provider-neutral contract for local speech recognition engines. */
interface SpeechRecognitionRuntime {
    val engineName: String
    val selectedLanguage: String
    suspend fun installRequiredModels()
    suspend fun verifyInstalled(): Boolean
    suspend fun setLanguage(language: String)
    suspend fun transcribeSamples(samples: FloatArray): OfflineTranscription
}
