package com.deadshot.ai.core.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeGoogleDrivePluginAdapterTest {
    @Test
    fun manifestIsFixedToGoogleDriveReadOnlyIdentityAndScope() {
        val manifest = NativeGoogleDrivePluginDefinition.manifest
        manifest.validate()
        assertEquals("www.googleapis.com", manifest.endpointHost)
        assertEquals(setOf("google.drive.read"), manifest.requiredPermissionIds)
        assertEquals(
            setOf("drive.search_files", "drive.get_file_metadata", "drive.read_text_file"),
            manifest.toolIds
        )
    }

    @Test
    fun manifestRejectsPermissionWideningHostSpoofAndUnknownTools() {
        val manifest = NativeGoogleDrivePluginDefinition.manifest
        assertTrue(runCatching {
            manifest.copy(requiredPermissionIds = manifest.requiredPermissionIds + "google.drive.write").validate()
        }.isFailure)
        assertTrue(runCatching {
            manifest.copy(endpointHost = "attacker.example").validate()
        }.isFailure)
        assertTrue(runCatching {
            manifest.copy(toolIds = manifest.toolIds + "drive.delete_file").validate()
        }.isFailure)
    }

    @Test
    fun nativeDriveToolDefinitionsContainNoWriteOrDeleteOperations() {
        assertTrue(NativeGoogleDrivePluginDefinition.tools.all { it.startsWith("drive.") })
        assertFalse(NativeGoogleDrivePluginDefinition.tools.any {
            it.contains("delete") || it.contains("update") || it.contains("upload") || it.contains("write")
        })
    }
}
