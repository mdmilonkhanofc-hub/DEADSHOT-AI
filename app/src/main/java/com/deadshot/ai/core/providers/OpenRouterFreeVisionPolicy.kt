package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.ModelImage
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** Fail-closed capability and payload helpers for the optional free-only image route. */
internal object OpenRouterFreeVisionPolicy {
    private val modelIdPattern = Regex("^[A-Za-z0-9][A-Za-z0-9._/-]{1,180}:free$")
    private val priceFields = setOf(
        "prompt",
        "completion",
        "request",
        "image",
        "web_search",
        "internal_reasoning",
        "input_cache_read",
        "input_cache_write"
    )

    fun supportsImageInput(architecture: JSONObject?): Boolean {
        val inputs = architecture?.optJSONArray("input_modalities") ?: return false
        return (0 until inputs.length()).any { inputs.optString(it).equals("image", ignoreCase = true) }
    }

    /**
     * Requires an exact :free model, explicit zero prompt/completion prices,
     * every published optional price also zero, and no conditional price overrides.
     * Unknown pricing fields fail closed so a new billable SKU cannot be ignored.
     */
    fun isZeroPriceFreeModel(id: String, pricing: JSONObject, requiresImageInput: Boolean): Boolean {
        if (!modelIdPattern.matches(id) || !id.endsWith(":free")) return false
        if (pricing.optString("prompt").toDoubleOrNull() != 0.0) return false
        if (pricing.optString("completion").toDoubleOrNull() != 0.0) return false

        val keys = pricing.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key == "overrides") {
                val overrides = pricing.optJSONArray(key)
                if (overrides != null && overrides.length() > 0) return false
                continue
            }
            if (key !in priceFields) return false
            // Separate image cost is irrelevant for text-only requests.
            if (key == "image" && !requiresImageInput) continue
            val value = pricing.optString(key).toDoubleOrNull() ?: return false
            if (value != 0.0) return false
        }

        // Missing image pricing is not proof that image input is free.
        return !requiresImageInput || (pricing.has("image") && pricing.optString("image").toDoubleOrNull() == 0.0)
    }

    fun buildResponsesImagePayload(model: String, prompt: String, image: ModelImage): JSONObject {
        require(modelIdPattern.matches(model) && model.endsWith(":free")) {
            "Only an exact :free image model may be used."
        }
        require(prompt.isNotBlank() && prompt.length <= 24_000) { "Image prompt is empty or too long." }
        val dataUrl = "data:" + image.mimeType + ";base64," + Base64.getEncoder().encodeToString(image.bytes)
        val content = JSONArray()
            .put(JSONObject().put("type", "input_text").put("text", prompt))
            .put(
                JSONObject()
                    .put("type", "input_image")
                    .put("image_url", dataUrl)
                    .put("detail", "low")
            )
        return JSONObject()
            .put("model", model)
            .put("input", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
            .put("max_output_tokens", 1_024)
            .put("stream", false)
            .put("store", false)
            .put("provider", JSONObject().put("allow_fallbacks", false).put("data_collection", "deny"))
    }

    fun extractResponsesOutputText(root: JSONObject): String {
        root.optString("output_text").trim().takeIf(String::isNotEmpty)?.let { return it }
        val output = root.optJSONArray("output") ?: return ""
        val chunks = mutableListOf<String>()
        for (index in 0 until output.length()) {
            val message = output.optJSONObject(index) ?: continue
            if (message.optString("type") != "message" || message.optString("role") != "assistant") continue
            val content = message.optJSONArray("content") ?: continue
            for (partIndex in 0 until content.length()) {
                val part = content.optJSONObject(partIndex) ?: continue
                if (part.optString("type") == "output_text") {
                    part.optString("text").trim().takeIf(String::isNotEmpty)?.let(chunks::add)
                }
            }
        }
        return chunks.joinToString("\n").trim()
    }
}
