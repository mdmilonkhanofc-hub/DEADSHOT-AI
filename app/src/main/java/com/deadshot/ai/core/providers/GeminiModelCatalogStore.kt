package com.deadshot.ai.core.providers

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists only the non-secret result of an authenticated model-catalogue discovery.
 * API keys remain in ApiKeyVault. A new/replaced credential must clear this cache.
 */
class GeminiModelCatalogStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "deadshot_gemini_model_catalog_v1",
        Context.MODE_PRIVATE
    )

    fun save(slotId: String, models: List<GeminiAvailableModel>) {
        require(isGeminiSlot(slotId)) { "Unknown Gemini provider slot." }
        val normalized = models
            .filter { GeminiFreeTierModelPolicy.isAllowed(it.id) }
            .filter { "generateContent" in it.supportedMethods }
            .distinctBy { it.id }
        require(normalized.isNotEmpty()) { "A discovered Gemini catalogue cannot be empty." }
        require(normalized.size <= GeminiFreeTierModelPolicy.allowedModelIds.size) {
            "Discovered catalogue contains more models than the reviewed allowlist."
        }
        val payload = JSONArray()
        normalized.forEach { model ->
            val methods = JSONArray()
            model.supportedMethods.sorted().forEach { methods.put(it) }
            payload.put(
                JSONObject()
                    .put("id", model.id)
                    .put("displayName", model.displayName.take(160))
                    .put("inputTokenLimit", model.inputTokenLimit ?: JSONObject.NULL)
                    .put("outputTokenLimit", model.outputTokenLimit ?: JSONObject.NULL)
                    .put("supportedMethods", methods)
            )
        }
        check(preferences.edit().putString(key(slotId), payload.toString()).commit()) {
            "Could not persist the discovered Gemini model catalogue."
        }
    }

    fun load(slotId: String): List<GeminiAvailableModel> {
        require(isGeminiSlot(slotId)) { "Unknown Gemini provider slot." }
        val raw = preferences.getString(key(slotId), null) ?: return emptyList()
        return runCatching {
            val payload = JSONArray(raw)
            buildList {
                for (index in 0 until payload.length()) {
                    val item = payload.optJSONObject(index) ?: continue
                    val id = item.optString("id").trim()
                    if (!GeminiFreeTierModelPolicy.isAllowed(id)) continue
                    val methodsJson = item.optJSONArray("supportedMethods") ?: JSONArray()
                    val methods = buildSet {
                        for (methodIndex in 0 until methodsJson.length()) {
                            methodsJson.optString(methodIndex)
                                .takeIf { it.isNotBlank() }
                                ?.let(::add)
                        }
                    }
                    if ("generateContent" !in methods) continue
                    add(
                        GeminiAvailableModel(
                            id = id,
                            displayName = item.optString("displayName").ifBlank { id }.take(160),
                            inputTokenLimit = item.optNullableLong("inputTokenLimit"),
                            outputTokenLimit = item.optNullableLong("outputTokenLimit"),
                            supportedMethods = methods
                        )
                    )
                }
            }.distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    fun clear(slotId: String) {
        require(isGeminiSlot(slotId)) { "Unknown Gemini provider slot." }
        check(preferences.edit().remove(key(slotId)).commit()) {
            "Could not clear the cached Gemini model catalogue."
        }
    }

    private fun isGeminiSlot(slotId: String): Boolean =
        UnifiedProviderConfiguration.GEMINI_SLOTS.any { it.id == slotId }

    private fun key(slotId: String): String = "$slotId.catalogue"

    private fun JSONObject.optNullableLong(name: String): Long? =
        if (!has(name) || isNull(name)) null else optLong(name).takeIf { it > 0L }
}
