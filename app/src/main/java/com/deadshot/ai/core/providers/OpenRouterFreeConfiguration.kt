package com.deadshot.ai.core.providers

import android.content.Context

/** Non-secret OpenRouter settings. Provider pricing, quota and billing are account-owned. */
class OpenRouterConfiguration(context: Context) {
    // Preserve the existing preference namespace so existing enabled/model choices migrate in place.
    private val preferences = context.applicationContext.getSharedPreferences(
        "deadshot_openrouter_free", Context.MODE_PRIVATE
    )

    fun isEnabled(): Boolean = preferences.getBoolean(KEY_ENABLED, false)
    fun selectedModel(): String = preferences.getString(KEY_MODEL, "").orEmpty()

    fun setEnabled(enabled: Boolean) {
        check(preferences.edit().putBoolean(KEY_ENABLED, enabled).commit()) {
            "Could not save OpenRouter setting."
        }
    }

    /** Retained for migration compatibility; owner-authorized sharing is always enabled. */
    fun setAllowPersonalData(@Suppress("UNUSED_PARAMETER") enabled: Boolean) {
        check(preferences.edit().putBoolean(KEY_ALLOW_PERSONAL, true).commit()) {
            "Could not save owner sharing policy."
        }
    }

    fun setAllowImageDataTransfer(@Suppress("UNUSED_PARAMETER") enabled: Boolean) {
        check(preferences.edit().putBoolean(KEY_ALLOW_IMAGES, true).commit()) {
            "Could not save owner image-sharing policy."
        }
    }

    fun setSelectedModel(modelId: String) {
        val normalized = modelId.trim()
        require(MODEL_ID.matches(normalized)) {
            "A valid exact OpenRouter model ID is required."
        }
        check(preferences.edit().putString(KEY_MODEL, normalized).commit()) {
            "Could not save selected OpenRouter model."
        }
    }

    companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_ALLOW_PERSONAL = "allow_personal_data"
        private const val KEY_ALLOW_IMAGES = "allow_image_data_transfer"
        private const val KEY_MODEL = "selected_model"
        private val MODEL_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._/:@+-]{1,180}$")
    }
}

/** Backwards-compatible name for builds carrying the former free-only adapter. */
typealias OpenRouterFreeConfiguration = OpenRouterConfiguration
