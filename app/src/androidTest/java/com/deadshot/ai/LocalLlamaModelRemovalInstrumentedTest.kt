package com.deadshot.ai

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.providers.LocalLlamaRuntime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class LocalLlamaModelRemovalInstrumentedTest {
    @Test
    fun startupRestoresQwenIfProcessDiedBeforeSelectionWasCleared() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val namespace = "local-brain-restore-" + System.nanoTime()
        val isolatedFilesDir = File(context.cacheDir, namespace)
        assertTrue(isolatedFilesDir.mkdirs())
        val isolatedContext = isolatedContext(context, namespace, isolatedFilesDir)
        val preferences = isolatedContext.getSharedPreferences("deadshot_local_model", Context.MODE_PRIVATE)
        val directory = File(isolatedFilesDir, "models")
        assertTrue(directory.mkdirs())
        val model = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf")
        val tombstone = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf.removing")

        try {
            tombstone.writeBytes(byteArrayOf(71, 71, 85, 70))
            assertTrue(
                preferences.edit()
                    .putString("selected_model_path", model.name)
                    .putString("selected_model_id", "qwen25")
                    .putString("selected_model_display_name", "Qwen test")
                    .commit()
            )

            val runtime = LocalLlamaRuntime.createIsolatedForTest(
                isolatedContext,
                "deadshot_local_model"
            )

            assertTrue(runtime.isQwen25Installed)
            assertTrue(model.isFile)
            assertFalse(tombstone.exists())
            assertEquals(4L, model.length())
        } finally {
            preferences.edit().clear().commit()
            isolatedFilesDir.deleteRecursively()
        }
    }

    @Test
    fun startupCompletesRemovalIfPreferencesWereAlreadyCleared() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val namespace = "local-brain-finish-remove-" + System.nanoTime()
        val isolatedFilesDir = File(context.cacheDir, namespace)
        assertTrue(isolatedFilesDir.mkdirs())
        val isolatedContext = isolatedContext(context, namespace, isolatedFilesDir)
        val preferences = isolatedContext.getSharedPreferences("deadshot_local_model", Context.MODE_PRIVATE)
        val directory = File(isolatedFilesDir, "models")
        assertTrue(directory.mkdirs())
        val tombstone = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf.removing")
        val partial = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf.part")
        val previous = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf.previous")

        try {
            tombstone.writeBytes(byteArrayOf(71, 71, 85, 70))
            partial.writeBytes(byteArrayOf(1, 2, 3))
            previous.writeBytes(byteArrayOf(4, 5, 6))

            val runtime = LocalLlamaRuntime.createIsolatedForTest(
                isolatedContext,
                "deadshot_local_model"
            )

            assertFalse(runtime.isQwen25Installed)
            assertFalse(tombstone.exists())
            assertFalse(partial.exists())
            assertFalse(previous.exists())
            assertNull(preferences.getString("selected_model_path", null))
            assertNull(preferences.getString("selected_model_id", null))
        } finally {
            preferences.edit().clear().commit()
            isolatedFilesDir.deleteRecursively()
        }
    }

    private fun isolatedContext(
        base: Context,
        namespace: String,
        filesDirectory: File
    ): Context = object : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = filesDirectory
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            base.getSharedPreferences("$namespace.$name", mode)
    }

    @Test
    fun ownerRemovalUnloadsSelectionAndDeletesManagedQwenFiles() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val namespace = "local-brain-removal-" + System.nanoTime()
        val isolatedFilesDir = File(context.cacheDir, namespace)
        assertTrue(isolatedFilesDir.mkdirs())

        val isolatedContext = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = isolatedFilesDir
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                context.getSharedPreferences("$namespace.$name", mode)
        }
        val preferences = isolatedContext.getSharedPreferences("deadshot_local_model", Context.MODE_PRIVATE)
        val directory = File(isolatedFilesDir, "models")
        assertTrue(directory.exists() || directory.mkdirs())

        val model = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf")
        val partial = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf.part")
        val previous = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf.previous")
        val tombstone = File(directory, "qwen2.5-1.5b-instruct-q5_k_m.gguf.removing")

        try {
            model.writeBytes(byteArrayOf(71, 71, 85, 70)) // GGUF header; native loading is not exercised.
            partial.writeBytes(byteArrayOf(1, 2, 3))
            previous.writeBytes(byteArrayOf(4, 5, 6))
            assertTrue(
                preferences.edit()
                    .putString("selected_model_path", model.name)
                    .putString("selected_model_id", "qwen25")
                    .putString("selected_model_display_name", "Qwen test")
                    .commit()
            )

            val runtime = LocalLlamaRuntime.createIsolatedForTest(
                isolatedContext,
                "deadshot_local_model"
            )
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
            preferences.edit().clear().commit()
            isolatedFilesDir.deleteRecursively()
        }
    }
}
