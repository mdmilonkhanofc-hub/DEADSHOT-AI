package com.deadshot.ai.core.providers

import android.content.Context

/** Non-secret OpenRouter controls. Free-only routing is disabled until owner activation. */
class OpenRouterFreeConfiguration(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "deadshot_openrouter_free", Context.MODE_PRIVATE
    )
    fun isEnabled(): Boolean = preferences.getBoolean(KEY_ENABLED, false)
    fun allowPersonalData(): Boolean = preferences.getBoolean(KEY_ALLOW_PERSONAL, false)
    fun allowImageDataTransfer(): Boolean = preferences.getBoolean(KEY_ALLOW_IMAGES, false)
    fun selectedModel(): String = preferences.getString(KEY_MODEL, "").orEmpty()

    fun setEnabled(enabled: Boolean) {
        check(preferences.edit().putBoolean(KEY_ENABLED, enabled).commit()) { "Could not save OpenRouter setting." }
    }
    fun setAllowPersonalData(enabled: Boolean) {
        check(preferences.edit().putBoolean(KEY_ALLOW_PERSONAL, enabled).commit()) { "Could not save privacy setting." }
    }
    fun setAllowImageDataTransfer(enabled: Boolean) {
        check(preferences.edit().putBoolean(KEY_ALLOW_IMAGES, enabled).commit()) { "Could not save image privacy setting." }
    }
    fun setSelectedModel(modelId: String) {
        val normalized = modelId.trim()
        require(MODEL_ID.matches(normalized) && normalized.endsWith(":free")) {
            "Only an exact :free model ID can be selected."
        }
        check(preferences.edit().putString(KEY_MODEL, normalized).commit()) { "Could not save selected free model." }
    }

    companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_ALLOW_PERSONAL = "allow_personal_data"
        private const val KEY_ALLOW_IMAGES = "allow_image_data_transfer"
        private const val KEY_MODEL = "selected_model"
        private val MODEL_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._/-]{1,180}:free$")
    }
}
