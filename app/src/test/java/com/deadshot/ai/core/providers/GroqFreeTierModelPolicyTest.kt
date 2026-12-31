package com.deadshot.ai.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroqFreeTierModelPolicyTest {
    @Test
    fun allowsOnlyReviewedStableFreePlanTextModels() {
        assertTrue(GroqFreeTierModelPolicy.isAllowed(GroqFreeTierModelPolicy.GPT_OSS_120B))
        assertTrue(GroqFreeTierModelPolicy.isAllowed(GroqFreeTierModelPolicy.GPT_OSS_20B))
        assertTrue(GroqFreeTierModelPolicy.isAllowed(GroqFreeTierModelPolicy.QWEN_38_27B))
        assertFalse(GroqFreeTierModelPolicy.isAllowed("llama-3.3-70b-versatile"))
        assertFalse(GroqFreeTierModelPolicy.isAllowed("unknown-model"))
    }

    @Test
    fun selectsExistingAllowedModelOrFirstAvailableAllowedModel() {
        assertEquals(
            GroqFreeTierModelPolicy.GPT_OSS_20B,
            GroqFreeTierModelPolicy.choose(
                listOf(GroqFreeTierModelPolicy.GPT_OSS_120B, GroqFreeTierModelPolicy.GPT_OSS_20B, GroqFreeTierModelPolicy.QWEN_38_27B),
                GroqFreeTierModelPolicy.GPT_OSS_20B
            )
        )
        assertEquals(
            GroqFreeTierModelPolicy.GPT_OSS_120B,
            GroqFreeTierModelPolicy.choose(
                listOf(GroqFreeTierModelPolicy.GPT_OSS_120B, "paid-or-unreviewed-model")
            )
        )
    }

    @Test
    fun refusesCatalogueWithoutAnAllowlistedFreeModel() {
        assertNull(GroqFreeTierModelPolicy.choose(listOf("paid-model", "enterprise-model")))
    }
}
