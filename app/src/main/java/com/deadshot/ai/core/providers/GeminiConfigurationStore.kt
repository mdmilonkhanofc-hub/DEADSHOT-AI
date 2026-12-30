package com.deadshot.ai.core.providers

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.deadshot.ai.core.workflow.AndroidKeystoreCreatorProjectDataProtector
import java.nio.charset.StandardCharsets

/** Five independently managed Gemini keys, encrypted at rest with Android Keystore. */
class GeminiConfigurationStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "deadshot_gemini_cloud", Context.MODE_PRIVATE
    )
    private val protector = AndroidKeystoreCreatorProjectDataProtector(
        alias = "deadshot.gemini.api.aes.v1"
    )

    data class SlotStatus(
        val index: Int,
        val label: String,
        val hasKey: Boolean,
        val projectLabel: String,
        val freeTierAttested: Boolean,
        val attestedAtEpochMs: Long?,
        val lastTestAtEpochMs: Long?,
        val lastTestModel: String?,
        val lastTestSucceeded: Boolean,
        val lastTestCode: String?,
        val isActive: Boolean
    )

    init {
        migrateLegacySingleKey()
        normalizeStoredModel()
    }

    fun slotStatus(index: Int): SlotStatus {
        requireValidSlot(index)
        val attestedAt = preferences.getLong(attestedAtKey(index), 0L).takeIf { it > 0L }
        val testedAt = preferences.getLong(lastTestAtKey(index), 0L).takeIf { it > 0L }
        val hasKey = !readSlotApiKey(index).isNullOrBlank()
        val freeTierAttested = preferences.getBoolean(freeTierAttestedKey(index), false) &&
            attestedAt != null && isFresh(attestedAt, ATTESTATION_MAX_AGE_MS)
        val lastTestModel = preferences.getString(lastTestModelKey(index), null)
        val lastTestSucceeded = preferences.getBoolean(lastTestSucceededKey(index), false) &&
            testedAt != null && isFresh(testedAt, TEST_MAX_AGE_MS)
        val isActive = activeSlotIndex() == index && hasKey && freeTierAttested &&
            lastTestSucceeded && lastTestModel == modelId()
        return SlotStatus(
            index = index,
            label = SLOT_LABELS[index],
            hasKey = hasKey,
            projectLabel = preferences.getString(projectLabelKey(index), "").orEmpty(),
            freeTierAttested = freeTierAttested,
            attestedAtEpochMs = attestedAt,
            lastTestAtEpochMs = testedAt,
            lastTestModel = lastTestModel,
            lastTestSucceeded = lastTestSucceeded,
            lastTestCode = preferences.getString(lastTestCodeKey(index), null),
            isActive = isActive
        )
    }

    fun slotStatuses(): List<SlotStatus> = (0 until SLOT_COUNT).map { slotStatus(it) }

    fun saveSlot(index: Int, apiKeyInput: String, projectLabelInput: String) {
        requireValidSlot(index)
        val secret = apiKeyInput.trim()
        require(secret.length in 8..4096) { "Enter a valid Gemini API key." }
        val projectLabel = projectLabelInput.trim().take(MAX_PROJECT_LABEL_CHARS)
        val encrypted = protector.encrypt(secret.toByteArray(StandardCharsets.UTF_8))
        val encoded = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        val editor = preferences.edit()
            .putString(encryptedKey(index), encoded)
            .putString(projectLabelKey(index), projectLabel)
            .putBoolean(lastTestSucceededKey(index), false)
            .remove(lastTestAtKey(index))
            .remove(lastTestModelKey(index))
            .remove(lastTestCodeKey(index))
            .putBoolean(freeTierAttestedKey(index), false)
            .remove(attestedAtKey(index))
        if (activeSlotIndex() == index) editor.putInt(KEY_ACTIVE_SLOT, NO_ACTIVE_SLOT)
        check(editor.commit()) { "Could not save the encrypted Gemini key." }
    }

    fun saveProjectLabel(index: Int, value: String) {
        requireValidSlot(index)
        val label = value.trim().take(MAX_PROJECT_LABEL_CHARS)
        val previous = preferences.getString(projectLabelKey(index), "").orEmpty()
        if (previous == label) return
        val editor = preferences.edit()
            .putString(projectLabelKey(index), label)
            .putBoolean(freeTierAttestedKey(index), false)
            .remove(attestedAtKey(index))
            .putBoolean(lastTestSucceededKey(index), false)
            .remove(lastTestAtKey(index))
            .remove(lastTestModelKey(index))
            .remove(lastTestCodeKey(index))
        if (activeSlotIndex() == index) editor.putInt(KEY_ACTIVE_SLOT, NO_ACTIVE_SLOT)
        check(editor.commit()) { "Could not update the Gemini project label." }
    }

    fun setFreeTierAttested(index: Int, confirmed: Boolean) {
        requireValidSlot(index)
        val editor = preferences.edit().putBoolean(freeTierAttestedKey(index), confirmed)
        if (confirmed) editor.putLong(attestedAtKey(index), System.currentTimeMillis())
        else {
            editor.remove(attestedAtKey(index))
            if (activeSlotIndex() == index) editor.putInt(KEY_ACTIVE_SLOT, NO_ACTIVE_SLOT)
        }
        check(editor.commit()) { "Could not update the Gemini Free Tier confirmation." }
    }

    fun readSlotApiKey(index: Int): String? {
        requireValidSlot(index)
        val encoded = preferences.getString(encryptedKey(index), null) ?: return null
        return runCatching {
            val encrypted = Base64.decode(encoded, Base64.NO_WRAP)
            String(protector.decrypt(encrypted), StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun markTestStarted(index: Int, model: String) {
        requireValidSlot(index)
        requireFreeModel(model)
        val editor = preferences.edit()
            .putLong(lastTestAtKey(index), System.currentTimeMillis())
            .putString(lastTestModelKey(index), model)
            .putBoolean(lastTestSucceededKey(index), false)
            .putString(lastTestCodeKey(index), "TESTING")
        if (activeSlotIndex() == index) editor.putInt(KEY_ACTIVE_SLOT, NO_ACTIVE_SLOT)
        check(editor.commit()) { "Could not record the Gemini connection test." }
    }

    fun markTestSucceeded(index: Int, model: String, testedAtEpochMs: Long) {
        requireValidSlot(index)
        requireFreeModel(model)
        check(
            preferences.edit()
                .putLong(lastTestAtKey(index), testedAtEpochMs)
                .putString(lastTestModelKey(index), model)
                .putBoolean(lastTestSucceededKey(index), true)
                .putString(lastTestCodeKey(index), "OK")
                .commit()
        ) { "Could not save the Gemini connection test result." }
    }

    fun markTestFailed(index: Int, model: String, safeErrorCode: String) {
        requireValidSlot(index)
        requireFreeModel(model)
        check(
            preferences.edit()
                .putLong(lastTestAtKey(index), System.currentTimeMillis())
                .putString(lastTestModelKey(index), model)
                .putBoolean(lastTestSucceededKey(index), false)
                .putString(lastTestCodeKey(index), safeErrorCode.take(40))
                .commit()
        ) { "Could not save the Gemini connection test result." }
    }

    fun activateSlot(index: Int) {
        requireValidSlot(index)
        check(slotReadyForCurrentModel(index)) {
            "Test this slot successfully with the selected Free Tier model and confirm its Free Tier project first."
        }
        check(preferences.edit().putInt(KEY_ACTIVE_SLOT, index).commit()) {
            "Could not activate the Gemini key slot."
        }
    }

    fun activeSlotIndex(): Int = preferences.getInt(KEY_ACTIVE_SLOT, NO_ACTIVE_SLOT)
        .takeIf { it in 0 until SLOT_COUNT } ?: NO_ACTIVE_SLOT

    fun isActiveSlotReady(): Boolean {
        val active = activeSlotIndex()
        return active != NO_ACTIVE_SLOT && slotReadyForCurrentModel(active)
    }

    fun readActiveApiKey(): String? =
        if (isActiveSlotReady()) readSlotApiKey(activeSlotIndex()) else null

    fun hasApiKey(): Boolean = (0 until SLOT_COUNT).any { slotStatus(it).hasKey }

    /** Compatibility alias; callers receive only the explicitly activated, verified slot. */
    fun readApiKey(): String? = readActiveApiKey()

    fun modelId(): String {
        val stored = preferences.getString(KEY_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL
        return stored.takeIf { isFreeTierModel(it) } ?: DEFAULT_MODEL
    }

    fun setModelId(value: String) {
        val model = value.trim()
        requireFreeModel(model)
        if (model == modelId()) return
        val editor = preferences.edit().putString(KEY_MODEL, model)
            .putInt(KEY_ACTIVE_SLOT, NO_ACTIVE_SLOT)
        for (index in 0 until SLOT_COUNT) {
            editor.putBoolean(lastTestSucceededKey(index), false)
                .remove(lastTestAtKey(index))
                .remove(lastTestModelKey(index))
                .remove(lastTestCodeKey(index))
        }
        check(editor.commit()) { "Could not update the Gemini Free Tier model." }
    }

    fun allowPersonalData(): Boolean = preferences.getBoolean(KEY_ALLOW_PERSONAL, false)

    fun setAllowPersonalData(allow: Boolean) {
        check(preferences.edit().putBoolean(KEY_ALLOW_PERSONAL, allow).commit()) {
            "Could not save the Gemini privacy setting."
        }
    }

    fun removeSlot(index: Int) {
        requireValidSlot(index)
        val editor = preferences.edit()
            .remove(encryptedKey(index))
            .remove(projectLabelKey(index))
            .remove(freeTierAttestedKey(index))
            .remove(attestedAtKey(index))
            .remove(lastTestAtKey(index))
            .remove(lastTestModelKey(index))
            .remove(lastTestSucceededKey(index))
            .remove(lastTestCodeKey(index))
        if (activeSlotIndex() == index) editor.putInt(KEY_ACTIVE_SLOT, NO_ACTIVE_SLOT)
        check(editor.commit()) { "Could not remove the Gemini key slot." }
    }

    fun clearApiKey() {
        val editor = preferences.edit()
            .putInt(KEY_ACTIVE_SLOT, NO_ACTIVE_SLOT)
            .putBoolean(KEY_ALLOW_PERSONAL, false)
        for (index in 0 until SLOT_COUNT) {
            editor.remove(encryptedKey(index))
                .remove(projectLabelKey(index))
                .remove(freeTierAttestedKey(index))
                .remove(attestedAtKey(index))
                .remove(lastTestAtKey(index))
                .remove(lastTestModelKey(index))
                .remove(lastTestSucceededKey(index))
                .remove(lastTestCodeKey(index))
        }
        check(editor.commit()) { "Could not remove the saved Gemini API keys." }
    }

    private fun slotReadyForCurrentModel(index: Int): Boolean {
        val state = slotStatus(index)
        return state.hasKey && state.freeTierAttested && state.lastTestSucceeded &&
            state.lastTestModel == modelId()
    }

    private fun migrateLegacySingleKey() {
        val legacy = preferences.getString(KEY_LEGACY_API_KEY, null) ?: return
        val editor = preferences.edit()
        if (preferences.getString(encryptedKey(0), null) == null) {
            editor.putString(encryptedKey(0), legacy)
                .putString(projectLabelKey(0), "Migrated existing Gemini key")
        }
        check(editor.remove(KEY_LEGACY_API_KEY).commit()) {
            "Could not migrate the existing encrypted Gemini key into Slot 1."
        }
    }

    private fun normalizeStoredModel() {
        val stored = preferences.getString(KEY_MODEL, null) ?: return
        if (!isFreeTierModel(stored)) {
            preferences.edit()
                .putString(KEY_MODEL, DEFAULT_MODEL)
                .putInt(KEY_ACTIVE_SLOT, NO_ACTIVE_SLOT)
                .apply()
        }
    }

    private fun isFresh(timestamp: Long, maxAgeMs: Long): Boolean {
        val age = System.currentTimeMillis() - timestamp
        return age in 0..maxAgeMs
    }

    private fun requireValidSlot(index: Int) {
        require(index in 0 until SLOT_COUNT) {
            "Gemini key slot must be between 1 and $SLOT_COUNT."
        }
    }

    private fun encryptedKey(index: Int): String = "slot_" + (index + 1) + "_encrypted_api_key"
    private fun projectLabelKey(index: Int): String = "slot_" + (index + 1) + "_project_label"
    private fun freeTierAttestedKey(index: Int): String = "slot_" + (index + 1) + "_free_tier_attested"
    private fun attestedAtKey(index: Int): String = "slot_" + (index + 1) + "_attested_at"
    private fun lastTestAtKey(index: Int): String = "slot_" + (index + 1) + "_last_test_at"
    private fun lastTestModelKey(index: Int): String = "slot_" + (index + 1) + "_last_test_model"
    private fun lastTestSucceededKey(index: Int): String = "slot_" + (index + 1) + "_last_test_succeeded"
    private fun lastTestCodeKey(index: Int): String = "slot_" + (index + 1) + "_last_test_code"

    companion object {
        const val SLOT_COUNT = 5
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        const val MODEL_GEMINI_35_FLASH_LITE = "gemini-3.5-flash-lite"
        const val MODEL_GEMINI_31_FLASH_LITE = "gemini-3.1-flash-lite"
        val FREE_TIER_MODELS = listOf(MODEL_GEMINI_35_FLASH_LITE, MODEL_GEMINI_31_FLASH_LITE)
        private val SLOT_LABELS = listOf(
            "Gemini Key 1", "Gemini Key 2", "Gemini Key 3", "Gemini Key 4", "Gemini Key 5"
        )
        private const val KEY_ACTIVE_SLOT = "active_slot_index"
        private const val KEY_MODEL = "model_id"
        private const val KEY_ALLOW_PERSONAL = "allow_personal_data"
        private const val KEY_LEGACY_API_KEY = "encrypted_api_key"
        private const val NO_ACTIVE_SLOT = -1
        private const val MAX_PROJECT_LABEL_CHARS = 64
        private const val TEST_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
        private const val ATTESTATION_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

        fun isFreeTierModel(model: String): Boolean = model in FREE_TIER_MODELS

        fun requireFreeModel(model: String) {
            require(isFreeTierModel(model)) {
                "Only the reviewed Gemini Free Tier models can be used. Select an allowlisted model."
            }
        }
    }
}
