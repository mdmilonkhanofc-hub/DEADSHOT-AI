package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.ModelImage
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * Explicit allowlist of Gemini models whose standard input/output token pricing is
 * documented as free-tier eligible. Keep this list conservative and update it only
 * after checking Google's live pricing documentation.
 */
data class GeminiFreeModelOption(
    val id: String,
    val displayName: String,
    val supportsImages: Boolean
)

object GeminiFreeModelCatalog {
    val options: List<GeminiFreeModelOption> = listOf(
        GeminiFreeModelOption(
            id = "gemini-helium",
            displayName = "Gemini Helium",
            supportsImages = true
        ),
        GeminiFreeModelOption(
            id = "gemini-3.8-flash",
            displayName = "Gemini 3.8 Flash",
            supportsImages = true
        ),
        GeminiFreeModelOption(
            id = "gemini-3.5-flash-lite",
            displayName = "Gemini 3.5 Flash-Lite",
            supportsImages = false
        )
    )

    const val DEFAULT_MODEL_ID = "gemini-helium"

    fun isFreeModelId(modelId: String): Boolean =
        options.any { it.id == modelId.trim() }

    fun optionFor(modelId: String): GeminiFreeModelOption? =
        options.firstOrNull { it.id == modelId.trim() }
}

/**
 * Builds the Interactions API input union in the documented REST shape:
 * plain text is sent as a string; multimodal input is an array of content blocks.
 * A UserInputStep wrapper is a response/resource representation, not the create input.
 */
internal object GeminiInteractionsRequestPolicy {
    fun buildInput(prompt: String, image: ModelImage?): Any {
        if (image == null) return prompt
        return JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(
                JSONObject()
                    .put("type", "image")
                    .put("data", Base64.getEncoder().encodeToString(image.bytes))
                    .put("mime_type", image.mimeType)
            )
    }
}
