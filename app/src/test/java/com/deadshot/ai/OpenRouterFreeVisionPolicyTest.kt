package com.deadshot.ai

import com.deadshot.ai.core.brain.ModelImage
import com.deadshot.ai.core.providers.OpenRouterModelPolicy
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class OpenRouterModelPolicyTest {
    @Test
    fun recognizesOnlyExplicitImageInputCapability() {
        assertTrue(OpenRouterModelPolicy.supportsImageInput(
            JSONObject("""{"input_modalities":["text","image"],"output_modalities":["text"]}""")
        ))
        assertFalse(OpenRouterModelPolicy.supportsImageInput(
            JSONObject("""{"input_modalities":["text"],"output_modalities":["text"]}""")
        ))
        assertFalse(OpenRouterModelPolicy.supportsImageInput(JSONObject()))
        assertFalse(OpenRouterModelPolicy.supportsImageInput(null))
    }

    @Test
    fun buildsResponsesApiImagePayloadFromValidatedRequest() {
        val payload = OpenRouterModelPolicy.buildResponsesImagePayload(
            "vendor/model:free",
            "Describe this screen.",
            ModelImage("image/jpeg", byteArrayOf(1, 2, 3))
        )

        assertEquals("vendor/model:free", payload.getString("model"))
        assertFalse(payload.getBoolean("store"))
        assertFalse(payload.getBoolean("stream"))

        val message = payload.getJSONArray("input").getJSONObject(0)
        assertEquals("user", message.getString("role"))
        val content = message.getJSONArray("content")
        assertEquals("input_text", content.getJSONObject(0).getString("type"))
        assertEquals("Describe this screen.", content.getJSONObject(0).getString("text"))
        assertEquals("input_image", content.getJSONObject(1).getString("type"))
        assertEquals("data:image/jpeg;base64,AQID", content.getJSONObject(1).getString("image_url"))
    }

    @Test
    fun rejectsInvalidModelIdsAndBlankPrompts() {
        assertThrows(IllegalArgumentException::class.java) {
            OpenRouterModelPolicy.buildResponsesImagePayload(
                "invalid model id",
                "Describe this.",
                ModelImage("image/jpeg", byteArrayOf(1))
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            OpenRouterModelPolicy.buildResponsesImagePayload(
                "vendor/model",
                "   ",
                ModelImage("image/jpeg", byteArrayOf(1))
            )
        }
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
        assertEquals("Visible answer.", OpenRouterModelPolicy.extractResponsesOutputText(response))
    }
}
