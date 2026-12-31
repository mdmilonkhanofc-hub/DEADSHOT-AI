package com.deadshot.ai

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.providers.UnifiedProviderConfiguration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GeminiModelConfigurationInstrumentedTest {
    @Test
    fun deprecatedArgonSelectionMigratesToCarbonAndCannotBeReintroduced() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("deadshot_unified_providers_v1", Context.MODE_PRIVATE)
        val slotId = "gemini-slot-02"
        try {
            preferences.edit().putString("$slotId.model", "gemini-4-argon").commit()
            val configuration = UnifiedProviderConfiguration(context)
            assertEquals("gemini-4-carbon", configuration.modelId(slotId))
            assertEquals("gemini-4-carbon", preferences.getString("$slotId.model", null))

            val rejected = runCatching { configuration.setModelId(slotId, "gemini-4-argon") }.isFailure
            assertEquals(true, rejected)
        } finally {
            preferences.edit().remove("$slotId.model").commit()
        }
    }
}
