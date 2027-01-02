package com.deadshot.ai

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.providers.UnifiedProviderConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GeminiModelConfigurationInstrumentedTest {
    @Test
    fun deprecatedArgonSelectionIsInvalidatedAndRequiresAuthenticatedRediscovery() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("deadshot_unified_providers_v1", Context.MODE_PRIVATE)
        val slotId = "gemini-slot-02"
        val preferenceKey = "$slotId.model"
        val discoveredKey = "$slotId.model_discovered"
        val enabledKey = "$slotId.enabled"
        val previousModel = preferences.getString(preferenceKey, null)
        val previousDiscovered = preferences.getBoolean(discoveredKey, false)
        val previousEnabled = preferences.getBoolean(enabledKey, false)

        try {
            // Simulate a slot persisted by a prior build with a now-unapproved model.
            preferences.edit()
                .putString(preferenceKey, "gemini-4-argon")
                .putBoolean(discoveredKey, true)
                .putBoolean(enabledKey, true)
                .commit()

            val configuration = UnifiedProviderConfiguration(context)
            assertEquals("", configuration.modelId(slotId))
            assertFalse(configuration.hasDiscoveredModel(slotId))
            assertFalse(configuration.isEnabled(slotId))
            assertNull(preferences.getString(preferenceKey, null))

            assertThrows(IllegalArgumentException::class.java) {
                configuration.setModelId(slotId, "gemini-4-argon")
            }
            // A migration must not silently select a different, undiscovered model.
            assertThrows(IllegalArgumentException::class.java) {
                configuration.setModelId(slotId, "gemini-4-carbon")
            }
        } finally {
            val editor = preferences.edit()
            if (previousModel == null) editor.remove(preferenceKey) else editor.putString(preferenceKey, previousModel)
            editor.putBoolean(discoveredKey, previousDiscovered)
                .putBoolean(enabledKey, previousEnabled)
                .commit()
        }
    }
}
