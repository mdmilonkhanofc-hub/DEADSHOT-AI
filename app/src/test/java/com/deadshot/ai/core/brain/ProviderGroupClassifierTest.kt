package com.deadshot.ai.core.brain

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderGroupClassifierTest {
    @Test
    fun ownerRoutingUsesOnlyTheRawUserRequestAndMediaCapability() {
        assertEquals(BrainGroup.GENERAL, ProviderGroupClassifier.classifyOwnerRequest("hi"))
        assertEquals(BrainGroup.GENERAL, ProviderGroupClassifier.classifyOwnerRequest("hello"))
        assertEquals(BrainGroup.REASONING_RESEARCH, ProviderGroupClassifier.classifyOwnerRequest("latest Android security update"))
        assertEquals(BrainGroup.ENGINEERING, ProviderGroupClassifier.classifyOwnerRequest("debug this Kotlin function"))
        assertEquals(BrainGroup.MULTIMODAL_CREATIVE, ProviderGroupClassifier.classifyOwnerRequest("hi", hasMedia = true))
    }

    @Test fun classifiesEnglishEngineeringRequests() {
        assertEquals(
            BrainGroup.ENGINEERING,
            ProviderGroupClassifier.classify("Debug this Kotlin Android build failure")
        )
    }

    @Test fun classifiesBanglaResearchRequests() {
        assertEquals(
            BrainGroup.REASONING_RESEARCH,
            ProviderGroupClassifier.classify("এই বিষয় নিয়ে গবেষণা করে তথ্য যাচাই করো")
        )
    }

    @Test fun classifiesBanglishMultimodalRequests() {
        assertEquals(
            BrainGroup.MULTIMODAL_CREATIVE,
            ProviderGroupClassifier.classify("ei image ta diye video thumbnail banao")
        )
    }

    @Test fun defaultsOrdinaryConversationToGeneral() {
        assertEquals(
            BrainGroup.GENERAL,
            ProviderGroupClassifier.classify("আজকের দিনটা কেমন গেল?")
        )
    }
}
