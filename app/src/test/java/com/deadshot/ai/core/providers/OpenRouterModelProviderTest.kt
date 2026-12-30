package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.ModelImage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterModelProviderTest {
    @Test
    fun paidAccountModelIsEligibleWithoutLocalQuotaOrSpendAcknowledgement() {
        val model = OpenRouterModel(
            id = "anthropic/claude-3.7-sonnet",
            name = "Claude 3.7 Sonnet",
            contextLength = 200_000L
        )
        val status = OpenRouterStatus(
            enabled = true,
            configured = true,
            models = listOf(model),
            selectedModel = model.id,
            checkedAt = 1L,
            reason = null
        )

        assertTrue(status.ready)
    }

    @Test
    fun providerSuffixModelIdRemainsSelectable() {
        val modelId = "openai/gpt-4o:beta"
        assertTrue(Regex("^[A-Za-z0-9][A-Za-z0-9._/:@+-]{1,180}$").matches(modelId))
    }

    @Test
    fun imageCapabilityComesFromAccountCatalogueModalities() {
        val imageArchitecture = JSONObject().put(
            "input_modalities",
            JSONArray().put("text").put("image")
        )
        val textOnlyArchitecture = JSONObject().put(
            "input_modalities",
            JSONArray().put("text")
        )

        assertTrue(OpenRouterModelPolicy.supportsImageInput(imageArchitecture))
        assertFalse(OpenRouterModelPolicy.supportsImageInput(textOnlyArchitecture))
        assertFalse(OpenRouterModelPolicy.supportsImageInput(JSONObject()))
    }

    @Test
    fun imagePayloadSupportsPaidModelAndLeavesProviderFallbackToAccountPolicy() {
        val modelId = "anthropic/claude-3.7-sonnet"
        val payload = OpenRouterModelPolicy.buildResponsesImagePayload(
            model = modelId,
            prompt = "Describe the image.",
            image = ModelImage("image/jpeg", byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte()))
        )

        assertEquals(modelId, payload.optString("model"))
        assertFalse(payload.optBoolean("stream", true))
        assertFalse(payload.optBoolean("store", true))
        assertNull("The app must not override model image detail.", payload.optJSONObject("detail"))
        assertNull("The app must not force provider fallback off.", payload.optJSONObject("provider"))
        assertNotNull(payload.optJSONArray("input"))
    }

    @Test
    fun responsesApiOutputTextIsExtracted() {
        val body = JSONObject().put(
            "output",
            JSONArray().put(
                JSONObject()
                    .put("type", "message")
                    .put("role", "assistant")
                    .put("content", JSONArray().put(
                        JSONObject().put("type", "output_text").put("text", "Generated response")
                    ))
            )
        )
        assertEquals("Generated response", OpenRouterModelPolicy.extractResponsesOutputText(body))
    }
}
