package com.deadshot.ai.core.audio

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Persists the owner's voice-interaction preference. Voice mode is opt-in and defaults
 * to OFF; only an explicit owner action enables microphone permission/model setup.
 * Android permission and verified ASR/wake-word models are still required before
 * the foreground listening service can actually start.
 */
class VoiceModeStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )
    // Restores an explicit owner choice; a fresh install remains text-only until opted in.
    private val mutableEnabled = MutableStateFlow(
        preferences.getBoolean(KEY_ENABLED, false)
    )

    val enabled: StateFlow<Boolean> = mutableEnabled.asStateFlow()

    @Synchronized
    fun setEnabled(value: Boolean): Boolean {
        val persisted = preferences.edit().putBoolean(KEY_ENABLED, value).commit()
        if (persisted) mutableEnabled.value = value
        return persisted
    }

    companion object {
        // v1 was forced ON at every launch, so it cannot prove owner opt-in. Ignore it on upgrade.
        private const val PREFERENCES_NAME = "deadshot_voice_mode_v2"
        private const val KEY_ENABLED = "enabled"
    }
}

/** Exact, bilingual owner commands; ordinary mentions of voice or text do not toggle the mode. */
object VoiceModeCommand {
    fun parse(input: String): Boolean? {
        var command = input.trim().lowercase(Locale.ROOT)
            .replace(Regex("[.!?。！؟।]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        command = command.removePrefix("deadshot ").removePrefix("ডেডশট ").trim()

        return when (command) {
            "voice mode off", "turn off voice mode", "disable voice mode",
            "voice off", "turn voice off", "text mode", "switch to text",
            "switch to text mode", "only text" -> false

            "ভয়েস মোড বন্ধ", "ভয়েস মোড বন্ধ করো", "ভয়েস মোড বন্ধ কর",
            "ভয়েস মোড বন্ধ", "ভয়েস মোড বন্ধ করো", "ভয়েস মোড বন্ধ কর",
            "ভয়েস মোড অফ", "ভয়েস মোড অফ", "ভয়েস মোড অফ করো", "ভয়েস মোড অফ করো",
            "ভয়েস অফ", "ভয়েস অফ", "ভয়েস বন্ধ করো", "ভয়েস বন্ধ করো",
            "টেক্সট মোড", "শুধু টেক্সট", "শুধু টেক্সটে কথা বলব",
            "টেক্সটে কথা বলব", "টেক্সটে কনভারসেশন", "টেক্সট কনভারসেশন",
            "টেক্সট দিয়ে কথা বলব", "টেক্সট দিয়ে কথা বলব" -> false

            "voice mode on", "turn on voice mode", "enable voice mode",
            "voice on", "turn voice on", "switch to voice",
            "switch to voice mode" -> true

            "ভয়েস মোড চালু", "ভয়েস মোড চালু করো", "ভয়েস মোড চালু কর",
            "ভয়েস মোড চালু", "ভয়েস মোড চালু করো", "ভয়েস মোড চালু কর",
            "ভয়েস মোড অন", "ভয়েস মোড অন", "ভয়েস মোড অন করো", "ভয়েস মোড অন করো",
            "ভয়েস অন", "ভয়েস অন", "ভয়েস চালু করো", "ভয়েস চালু করো",
            "আবার ভয়েস চালু করো", "আবার ভয়েস চালু করো" -> true

            else -> null
        }
    }
}
