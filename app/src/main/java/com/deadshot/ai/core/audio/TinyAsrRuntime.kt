package com.deadshot.ai.core.audio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.Closeable

/** One resident TinyASR language model at a time; blocking JNI work stays off the UI thread. */
class TinyAsrRuntime(context: Context) : SpeechRecognitionRuntime, Closeable {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val installer = TinyAsrModelInstaller(context)
    private val native by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { TinyAsrNative.instance }
    private val mutex = Mutex()
    private var modelHandle = 0L
    private var loadedLanguage: String? = null
    private var integrityChecked = false

    override val engineName: String = "TinyASR"
    override val selectedLanguage: String
        get() = preferences.getString(KEY_LANGUAGE, "bn") ?: "bn"

    override suspend fun installRequiredModels() {
        installer.installRequiredModels()
        integrityChecked = false
    }

    override suspend fun verifyInstalled(): Boolean = installer.verifyInstalled()

    override suspend fun setLanguage(language: String) {
        require(language == "bn" || language == "en") { "TinyASR language must be Bengali or English." }
        mutex.withLock {
            if (loadedLanguage != language) releaseNativeLocked()
            check(preferences.edit().putString(KEY_LANGUAGE, language).commit()) {
                "TinyASR language preference could not be saved."
            }
        }
    }

    override suspend fun transcribeSamples(samples: FloatArray): OfflineTranscription = mutex.withLock {
        require(samples.size in MIN_SAMPLES..MAX_SAMPLES) { "Speech utterance must be 0.5–15 seconds." }
        val language = selectedLanguage
        withContext(Dispatchers.IO) {
            check(installer.verifyInstalled()) { "Install the TinyASR Bengali and English voice packs first." }
            if (!integrityChecked) {
                installer.verifyIntegrity()
                integrityChecked = true
            }
        }
        ensureModelLoaded(language)
        val payload = withContext(Dispatchers.Default) { native.nativeTranscribe(modelHandle, language, samples) }
        OfflineTranscription(joinWords(payload), language)
    }

    private suspend fun ensureModelLoaded(language: String) {
        if (modelHandle != 0L && loadedLanguage == language) return
        releaseNativeLocked()
        withContext(Dispatchers.IO) {
            check(installer.verifyInstalled()) { "TinyASR model files are not installed." }
        }
        val version = native.nativeVersion()
        check(version >= TinyAsrModelInstaller.MODEL_VERSION) {
            "TinyASR native version $version cannot load model version ${TinyAsrModelInstaller.MODEL_VERSION}."
        }
        val handle = withContext(Dispatchers.IO) {
            native.nativeLoad(installer.modelFile(language).absolutePath, installer.vadFile().absolutePath)
        }
        check(handle != 0L) { "TinyASR returned an empty native model handle." }
        modelHandle = handle
        loadedLanguage = language
    }

    private fun releaseNativeLocked() {
        val handle = modelHandle
        modelHandle = 0L
        loadedLanguage = null
        if (handle != 0L) runCatching { native.nativeFree(handle) }
    }

    private fun joinWords(payload: String): String {
        val output = StringBuilder()
        payload.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val tokens = JSONArray(line)
            for (index in 0 until tokens.length()) {
                val token = tokens.optJSONObject(index) ?: continue
                val text = token.optString("text").trim()
                if (text.isEmpty()) continue
                if (output.isNotEmpty() && !token.optBoolean("join", false)) output.append(' ')
                output.append(text)
            }
        }
        return output.toString().trim()
    }

    override fun close() {
        runCatching { releaseNativeLocked() }
    }

    companion object {
        private const val PREFERENCES = "deadshot_tinyasr_runtime_v1"
        private const val KEY_LANGUAGE = "language"
        private const val MIN_SAMPLES = 8_000
        private const val MAX_SAMPLES = 240_000
    }
}
