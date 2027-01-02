package com.deadshot.ai.core.providers

import android.content.Context
import com.deadshot.ai.core.brain.BrainGroup

/**
 * Non-secret provider metadata. API keys remain exclusively in ApiKeyVault.
 * Google account/project labels are owner-entered labels, not verified identities.
 */
data class GeminiSlotDefinition(
    val id: String,
    val label: String,
    val group: BrainGroup,
    val purpose: String,
    val defaultModel: String,
    /** Lowercase Interactions API thinking_level; applied only to this slot's default model. */
    val defaultThinkingLevel: String,
    val supportsMultimodalByDefault: Boolean = false
)

data class ProviderSlotSnapshot(
    val id: String,
    val enabled: Boolean,
    val modelId: String,
    val accountLabel: String,
    val projectLabel: String,
    val modelDiscovered: Boolean,
    val allowPersonalData: Boolean,
    val allowImageData: Boolean,
    val spendPolicyAcknowledged: Boolean
)

class UnifiedProviderConfiguration(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "deadshot_unified_providers_v1", Context.MODE_PRIVATE
    )

    init {
        // Legacy builds treated online sharing as globally approved. Revoke those
        // implicit grants once; each provider now requires separate explicit consent.
        if (preferences.getInt(DATA_CONSENT_MIGRATION_KEY, 0) < DATA_CONSENT_MIGRATION_VERSION) {
            val editor = preferences.edit()
            (GEMINI_SLOTS.map { it.id } + GROQ_ID).forEach { providerId ->
                editor.putBoolean(key(providerId, "personal"), false)
                    .putBoolean(key(providerId, "images"), false)
            }
            editor.putInt(DATA_CONSENT_MIGRATION_KEY, DATA_CONSENT_MIGRATION_VERSION)
            check(editor.commit()) {
                "Could not migrate provider data-sharing consent. Online personal-data routing must remain blocked."
            }
        }
        // Older builds could persist model IDs that are no longer approved by the
        // current provider-tier allowlists. Invalidate those selections instead of
        // silently substituting another model or leaving an enabled stale route.
        val staleProviders = (GEMINI_SLOTS.map { it.id } + GROQ_ID).filter { providerId ->
            val stored = preferences.getString(key(providerId, "model"), null)?.trim().orEmpty()
            stored.isNotEmpty() && !isAllowedStoredModel(providerId, stored)
        }
        if (staleProviders.isNotEmpty()) {
            val editor = preferences.edit()
            staleProviders.forEach { providerId ->
                editor.remove(key(providerId, "model"))
                    .putBoolean(key(providerId, "model_discovered"), false)
                    .putBoolean(key(providerId, "enabled"), false)
            }
            check(editor.commit()) { "Could not invalidate obsolete provider model selections." }
        }
    }

    private fun isAllowedStoredModel(providerId: String, modelId: String): Boolean =
        if (providerId == GROQ_ID) {
            GroqFreeTierModelPolicy.isAllowed(modelId)
        } else {
            GeminiFreeTierModelPolicy.isAllowed(modelId)
        }

    fun isEnabled(providerId: String): Boolean =
        preferences.getBoolean(key(providerId, "enabled"), false)

    fun setEnabled(providerId: String, enabled: Boolean) {
        check(preferences.edit().putBoolean(key(providerId, "enabled"), enabled).commit()) {
            "Could not save provider enabled state."
        }
    }

    /**
     * There is no runnable default model. A model is returned only after this
     * credential has independently completed authenticated model discovery.
     */
    fun modelId(providerId: String): String {
        require(isKnownProvider(providerId)) { "Unknown provider slot." }
        val stored = preferences.getString(key(providerId, "model"), null)?.trim().orEmpty()
        val allowed = if (providerId == GROQ_ID) {
            GroqFreeTierModelPolicy.isAllowed(stored)
        } else {
            GeminiFreeTierModelPolicy.isAllowed(stored)
        }
        return stored.takeIf { it.isNotBlank() && allowed }.orEmpty()
    }

    fun hasDiscoveredModel(providerId: String): Boolean {
        require(isKnownProvider(providerId)) { "Unknown provider slot." }
        return preferences.getBoolean(key(providerId, "model_discovered"), false) &&
            modelId(providerId).isNotBlank()
    }

    fun setModelId(providerId: String, modelId: String) {
        require(isKnownProvider(providerId)) { "Unknown provider slot." }
        val normalized = modelId.trim()
        require(normalized.length in 1..160 && MODEL_ID.matches(normalized)) {
            "Model ID contains unsupported characters or is too long."
        }
        if (providerId == GROQ_ID) {
            GroqFreeTierModelPolicy.requireAllowedModel(normalized)
        } else {
            GeminiFreeTierModelPolicy.requireAllowedModel(normalized)
        }
        check(
            preferences.edit()
                .putString(key(providerId, "model"), normalized)
                .putBoolean(key(providerId, "model_discovered"), true)
                .commit()
        ) { "Could not save provider model discovery." }
    }

    /** A new key or failed discovery invalidates the old model and disables its route. */
    fun clearModelId(providerId: String) {
        require(isKnownProvider(providerId)) { "Unknown provider slot." }
        check(
            preferences.edit()
                .remove(key(providerId, "model"))
                .putBoolean(key(providerId, "model_discovered"), false)
                .putBoolean(key(providerId, "enabled"), false)
                .commit()
        ) { "Could not clear stale provider model discovery." }
    }

    fun accountLabel(providerId: String): String =
        preferences.getString(key(providerId, "account"), "").orEmpty()

    fun setAccountLabel(providerId: String, value: String) {
        setBoundedLabel(providerId, "account", value)
    }

    fun projectLabel(providerId: String): String =
        preferences.getString(key(providerId, "project"), "").orEmpty()

    fun setProjectLabel(providerId: String, value: String) {
        setBoundedLabel(providerId, "project", value)
    }

    /**
     * Legacy labels remain optional migration metadata only. They do not participate
     * in authentication, model discovery, slot readiness or provider routing.
     */
    fun setGeminiIdentityLabels(providerId: String, account: String, project: String) {
        require(GEMINI_SLOTS.any { it.id == providerId }) { "Unknown Gemini slot." }
        setAccountLabel(providerId, account)
        setProjectLabel(providerId, project)
    }

    /** Compatibility method: no account/project labels are required by the six-key setup. */
    fun validateGeminiIdentity(providerId: String) {
        require(GEMINI_SLOTS.any { it.id == providerId }) { "Unknown Gemini slot." }
    }

    /** Personal content is sent to this cloud slot only after explicit owner opt-in. */
    fun allowsPersonalData(providerId: String): Boolean =
        preferences.getBoolean(key(providerId, "personal"), false)

    fun setAllowPersonalData(providerId: String, allowed: Boolean) {
        setBoolean(providerId, "personal", allowed)
    }

    /** Image attachments need a separate per-provider opt-in and model capability. */
    fun allowsImageData(providerId: String): Boolean =
        preferences.getBoolean(key(providerId, "images"), false)

    fun setAllowImageData(providerId: String, allowed: Boolean) {
        setBoolean(providerId, "images", allowed)
    }

    /** The app adds no separate paid-use acknowledgement gate; account billing is provider-owned. */
    fun hasSpendPolicyAcknowledgement(providerId: String): Boolean {
        key(providerId, "spend_ack")
        return true
    }

    /** Retained for migration compatibility; this value no longer controls provider readiness. */
    fun setSpendPolicyAcknowledgement(providerId: String, acknowledged: Boolean) {
        setBoolean(providerId, "spend_ack", true)
    }

    fun snapshot(providerId: String): ProviderSlotSnapshot = ProviderSlotSnapshot(
        id = providerId,
        enabled = isEnabled(providerId),
        modelId = modelId(providerId),
        accountLabel = accountLabel(providerId),
        projectLabel = projectLabel(providerId),
        modelDiscovered = hasDiscoveredModel(providerId),
        allowPersonalData = allowsPersonalData(providerId),
        allowImageData = allowsImageData(providerId),
        spendPolicyAcknowledged = hasSpendPolicyAcknowledgement(providerId)
    )

    fun allSnapshots(): List<ProviderSlotSnapshot> =
        (GEMINI_SLOTS.map { it.id } + GROQ_ID).map(::snapshot)

    private fun setBoolean(providerId: String, field: String, value: Boolean) {
        require(isKnownProvider(providerId)) { "Unknown provider slot." }
        check(preferences.edit().putBoolean(key(providerId, field), value).commit()) {
            "Could not save provider policy."
        }
    }

    private fun setBoundedLabel(providerId: String, field: String, value: String) {
        require(isKnownProvider(providerId)) { "Unknown provider slot." }
        val normalized = value.trim()
        require(normalized.length <= 120 && !normalized.contains(Regex("[\\r\\n\\u0000-\\u001f]"))) {
            "Account/project label is invalid."
        }
        check(preferences.edit().putString(key(providerId, field), normalized).commit()) {
            "Could not save provider label."
        }
    }

    private fun key(providerId: String, field: String): String {
        require(isKnownProvider(providerId)) { "Unknown provider slot." }
        return "$providerId.$field"
    }

    private fun isKnownProvider(providerId: String): Boolean =
        providerId == GROQ_ID || GEMINI_SLOTS.any { it.id == providerId }

    companion object {
        private const val DATA_CONSENT_MIGRATION_KEY = "data_consent_migration_version"
        private const val DATA_CONSENT_MIGRATION_VERSION = 1

        const val GROQ_ID = "groq-shared"
        private const val DEPRECATED_GEMINI_ARGON = "gemini-4-argon"
        private const val GEMINI_ARGON_REPLACEMENT = "gemini-4-carbon"
        val GEMINI_SLOTS = listOf(
            GeminiSlotDefinition("gemini-slot-01", "Gemini Key 1", BrainGroup.GENERAL,
                "General conversation, intent and planning", "gemini-3.5-flash-lite", "minimal"),
            GeminiSlotDefinition("gemini-slot-02", "Gemini Key 2", BrainGroup.REASONING_RESEARCH,
                "Reasoning and research", "gemini-3.5-flash-lite", "high"),
            GeminiSlotDefinition("gemini-slot-03", "Gemini Key 3", BrainGroup.REASONING_RESEARCH,
                "Independent review and cross-check", "gemini-3.5-flash-lite", "medium"),
            GeminiSlotDefinition("gemini-slot-04", "Gemini Key 4", BrainGroup.ENGINEERING,
                "Coding and engineering", "gemini-3.5-flash-lite", "medium"),
            GeminiSlotDefinition("gemini-slot-05", "Gemini Key 5", BrainGroup.MULTIMODAL_CREATIVE,
                "Multimodal and creative tasks", "gemini-3.5-flash-lite", "medium", supportsMultimodalByDefault = true)
        )
        private const val MODEL_ID_PATTERN = "^[A-Za-z0-9][A-Za-z0-9._/-]{0,159}$"
        private val MODEL_ID = Regex(MODEL_ID_PATTERN)
    }
}
