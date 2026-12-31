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
    /**
     * Legacy optional labels retained only for migration compatibility.
     * They are never required for a key, model discovery, provider enablement or routing.
     */
    fun setGeminiIdentityLabels(providerId: String, account: String, project: String) {
        require(GEMINI_SLOTS.any { it.id == providerId }) { "Unknown Gemini slot." }
        setBoundedLabel(providerId, "account", account)
        setBoundedLabel(providerId, "project", project)
    }

    fun validateGeminiIdentity(providerId: String) {
        // Retained for migration compatibility. Gemini setup now requires only an API key
        // and a successful per-key model catalogue discovery; labels are never required.
        require(GEMINI_SLOTS.any { it.id == providerId }) { "Unknown Gemini slot." }
    }

    private fun normalizeIdentityLabel(value: String): String =
        value.trim().lowercase().replace(Regex("\\s+"), " ")

    /**
     * Owner-approved sharing policy: ordinary conversation and project context may be sent
     * to enabled online providers. Provider terms, permissions, quotas and safety policies
     * still apply. API credentials and encryption keys remain in the separate local vault.
     */
    fun allowsPersonalData(providerId: String): Boolean {
        key(providerId, "personal")
        return true
    }

    /** Retained for migration compatibility; global owner sharing remains enabled. */
    fun setAllowPersonalData(providerId: String, allowed: Boolean) {
        setBoolean(providerId, "personal", true)
    }

    /** Image bytes are forwarded whenever the selected provider/model supports image input. */
    fun allowsImageData(providerId: String): Boolean {
        key(providerId, "images")
        return true
    }

    /** Retained for migration compatibility; provider capability remains authoritative. */
    fun setAllowImageData(providerId: String, allowed: Boolean) {
        setBoolean(providerId, "images", true)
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
                "Multimodal and creative tasks", "gemini-3.5-flash-lite", "medium")
        )
        private const val MODEL_ID_PATTERN = "^[A-Za-z0-9][A-Za-z0-9._/-]{0,159}$"
        private val MODEL_ID = Regex(MODEL_ID_PATTERN)
    }
}
