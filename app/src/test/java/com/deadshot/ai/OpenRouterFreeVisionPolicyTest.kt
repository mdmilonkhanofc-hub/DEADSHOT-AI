package com.deadshot.ai

import com.deadshot.ai.core.brain.ModelImage
import com.deadshot.ai.core.providers.OpenRouterFreeVisionPolicy
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterFreeVisionPolicyTest {
    @Test
    fun recognizesOnlyExplicitImageInputCapability() {
        assertTrue(OpenRouterFreeVisionPolicy.supportsImageInput(
            JSONObject("""{"input_modalities":["text","image"],"output_modalities":["text"]}""")
        ))
        assertFalse(OpenRouterFreeVisionPolicy.supportsImageInput(
            JSONObject("""{"input_modalities":["text"],"output_modalities":["text"]}""")
        ))
        assertFalse(OpenRouterFreeVisionPolicy.supportsImageInput(JSONObject()))
        assertFalse(OpenRouterFreeVisionPolicy.supportsImageInput(null))
    }

    @Test
    fun requiresExactFreeModelAndZeroAcrossPublishedPriceFields() {
        val free = JSONObject("""{"prompt":"0","completion":"0","image":"0","request":"0"}""")
        assertTrue(OpenRouterFreeVisionPolicy.isZeroPriceFreeModel("vendor/model:free", free, true))
        assertFalse(OpenRouterFreeVisionPolicy.isZeroPriceFreeModel("vendor/model", free, true))
        assertFalse(OpenRouterFreeVisionPolicy.isZeroPriceFreeModel(
            "vendor/model:free",
            JSONObject("""{"prompt":"0","completion":"0","image":"0.000001"}"""),
            true
        ))
        assertFalse(OpenRouterFreeVisionPolicy.isZeroPriceFreeModel(
            "vendor/model:free",
            JSONObject("""{"prompt":"0","completion":"0","request":"0.01"}"""),
            true
        ))
    }

    @Test
    fun missingImagePriceFailsClosedButTextOnlyCanIgnoreSeparateImagePrice() {
        assertFalse(OpenRouterFreeVisionPolicy.isZeroPriceFreeModel(
            "vendor/model:free",
            JSONObject("""{"prompt":"0","completion":"0"}"""),
            true
        ))
        assertTrue(OpenRouterFreeVisionPolicy.isZeroPriceFreeModel(
            "vendor/model:free",
            JSONObject("""{"prompt":"0","completion":"0","image":"0.001"}"""),
            false
        ))
    }

    @Test
    fun rejectsConditionalOrUnknownPricingFields() {
        assertFalse(OpenRouterFreeVisionPolicy.isZeroPriceFreeModel(
            "vendor/model:free",
            JSONObject("""{"prompt":"0","completion":"0","overrides":[{"completion":"0.00001"}]}"""),
            true
        ))
        assertFalse(OpenRouterFreeVisionPolicy.isZeroPriceFreeModel(
            "vendor/model:free",
            JSONObject("""{"prompt":"0","completion":"0","future_media_charge":"0"}"""),
            true
        ))
    }

    @Test
    fun buildsResponsesApiPayloadWithLowDetailAndNoFallback() {
        val payload = OpenRouterFreeVisionPolicy.buildResponsesImagePayload(
            "vendor/model:free",
            "Describe this screen.",
            ModelImage("image/jpeg", byteArrayOf(1, 2, 3))
        )
        assertEquals("vendor/model:free", payload.getString("model"))
        assertEquals(false, payload.getBoolean("store"))
        assertEquals(false, payload.getJSONObject("provider").getBoolean("allow_fallbacks"))
        assertEquals("deny", payload.getJSONObject("provider").getString("data_collection"))
        val input = payload.getJSONArray("input").getJSONObject(0).getJSONArray("content")
        assertEquals("input_text", input.getJSONObject(0).getString("type"))
        assertEquals("input_image", input.getJSONObject(1).getString("type"))
        assertEquals("low", input.getJSONObject(1).getString("detail"))
        assertEquals("data:image/jpeg;base64,AQID", input.getJSONObject(1).getString("image_url"))
    }

    @Test
    fun extractsOnlyAssistantOutputTextFromResponsesApiShape() {
        val response = JSONObject(
            """{"output":[
              {"type":"reasoning","summary":[{"type":"summary_text","text":"private"}]},
              {"type":"message","role":"assistant","content":[
                {"type":"output_text","text":"Visible answer."}
              ]}
            ]}"""
        )
        assertEquals("Visible answer.", OpenRouterFreeVisionPolicy.extractResponsesOutputText(response))
    }
}
