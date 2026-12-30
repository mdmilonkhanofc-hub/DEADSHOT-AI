package com.deadshot.ai

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.security.OwnerAutonomyGrantStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OwnerAutonomyGrantStoreInstrumentedTest {
    @Test
    fun ownerAuthorityDefaultsDisabledPersistsAndRejectsOversizedPreferenceValues() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val preferenceNamespace = "phase3-owner-authority-${UUID.randomUUID()}"
        val context = IsolatedPreferencesContext(target, preferenceNamespace)
        val preferences = context.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        val store = OwnerAutonomyGrantStore(context)

        try {
            assertFalse(store.isConfigured())
            assertFalse(store.isEnabled())

            store.setEnabled(true)
            assertTrue(store.isConfigured())
            assertTrue(store.isEnabled())

            store.setEnabled(false)
            assertTrue(store.isConfigured())
            assertFalse(store.isEnabled())

            val oversizedCiphertext = "A".repeat(1_000_000)
            preferences.edit().putString(KEY_CIPHERTEXT, oversizedCiphertext).commit()
            assertFalse("Oversized encrypted preference values must fail closed.", store.isEnabled())
            assertTrue(
                "Reading corrupt authority data must not rewrite the stored ciphertext.",
                preferences.getString(KEY_CIPHERTEXT, null) == oversizedCiphertext
            )
        } finally {
            preferences.edit().clear().commit()
        }
    }

    private class IsolatedPreferencesContext(
        base: Context,
        private val namespace: String
    ) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this

        override fun getSharedPreferences(name: String, mode: Int) =
            super.getSharedPreferences("$namespace-$name", mode)
    }

    private companion object {
        const val PREFERENCES_NAME = "deadshot-owner-authority-v1"
        const val KEY_CIPHERTEXT = "authority_ciphertext"
    }
}
