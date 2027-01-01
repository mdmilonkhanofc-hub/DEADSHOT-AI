package com.deadshot.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.providers.LocalLlamaRuntime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class LocalLlamaModelRemovalInstrumentedTest {
    @Test
    fun ownerRemovalUnloadsSelectionAndDeletesManagedQwenFiles() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("deadshot_local_model", android.content.Context.MODE_PRIVATE)
        val directory = File(context.filesDir, "models")
        assertTrue(directory.exists() || directory.mkdirs())

        val model = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf")
        val partial = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf.part")
        val previous = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf.previous")
        val tombstone = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf.removing")

        try {
            model.writeBytes(byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte()))
            partial.writeBytes(byteArrayOf(1, 2, 3))
            previous.writeBytes(byteArrayOf(4, 5, 6))
            assertTrue(
                preferences.edit()
                    .putString("selected_model_path", model.name)
                    .putString("selected_model_id", "qwen25")
                    .putString("selected_model_display_name", "Qwen test")
                    .commit()
            )

            val runtime = LocalLlamaRuntime.getInstance(context)
            assertTrue(runtime.isQwen25Installed)

            assertTrue(runtime.removeQwen25())

            assertFalse(runtime.isQwen25Installed)
            assertNull(runtime.selectedModel)
            assertFalse(model.exists())
            assertFalse(partial.exists())
            assertFalse(previous.exists())
            assertFalse(tombstone.exists())
            assertNull(preferences.getString("selected_model_path", null))
            assertNull(preferences.getString("selected_model_id", null))
            assertNull(preferences.getString("selected_model_display_name", null))
        } finally {
            // Keep the singleton and private preference namespace clean for later tests.
            preferences.edit().clear().commit()
            model.delete()
            partial.delete()
            previous.delete()
            tombstone.delete()
        }
    }
}
