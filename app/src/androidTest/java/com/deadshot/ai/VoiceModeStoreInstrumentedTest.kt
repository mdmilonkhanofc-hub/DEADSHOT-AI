package com.deadshot.ai

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.audio.VoiceModeStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceModeStoreInstrumentedTest {
    @Test
    fun voiceModeIgnoresLegacyForcedOnAndRestoresOnlyAnExplicitOwnerChoice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val legacyPreferences = context.getSharedPreferences("deadshot_voice_mode_v1", Context.MODE_PRIVATE)
        val preferences = context.getSharedPreferences("deadshot_voice_mode_v2", Context.MODE_PRIVATE)
        val hadLegacyChoice = legacyPreferences.contains("enabled")
        val previousLegacyChoice = legacyPreferences.getBoolean("enabled", false)
        val hadStoredChoice = preferences.contains("enabled")
        val previousChoice = preferences.getBoolean("enabled", false)

        try {
            // v1 used to force true at startup. That value is not verifiable owner consent.
            assertTrue(legacyPreferences.edit().putBoolean("enabled", true).commit())
            assertTrue(preferences.edit().remove("enabled").commit())
            assertFalse(VoiceModeStore(context).enabled.value)

            val ownerChoice = VoiceModeStore(context)
            assertTrue(ownerChoice.setEnabled(true))
            assertTrue(VoiceModeStore(context).enabled.value)

            assertTrue(ownerChoice.setEnabled(false))
            assertFalse(VoiceModeStore(context).enabled.value)
        } finally {
            val legacyRestore = legacyPreferences.edit()
            if (hadLegacyChoice) legacyRestore.putBoolean("enabled", previousLegacyChoice) else legacyRestore.remove("enabled")
            legacyRestore.commit()

            val restore = preferences.edit()
            if (hadStoredChoice) restore.putBoolean("enabled", previousChoice) else restore.remove("enabled")
            restore.commit()
        }
    }
}
