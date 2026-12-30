package com.deadshot.ai.core.brain

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderGroupClassifierTest {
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
