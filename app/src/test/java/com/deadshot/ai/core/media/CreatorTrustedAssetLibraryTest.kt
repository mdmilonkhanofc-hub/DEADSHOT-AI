package com.deadshot.ai.core.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class CreatorTrustedAssetLibraryTest {
    @Test
    fun mediaImportStreamsAndUsesAvailableStorageInsteadOfAFixedDefaultCap() {
        assertEquals(Long.MAX_VALUE, CreatorTrustedAssetLibrary.DEFAULT_MAX_ASSET_BYTES)

        val root = Files.createTempDirectory("deadshot-creator-assets").toFile()
        val source = File(root.parentFile, "creator-source-${System.nanoTime()}.mp4")
        val payload = ByteArray(3 * 1024 * 1024 + 37) { (it % 251).toByte() }
        source.writeBytes(payload)
        try {
            val library = CreatorTrustedAssetLibrary(File(root, "library"))
            val record = library.importAsset(
                source = source,
                id = "media_asset_01",
                sourceReference = "owner-selected local media"
            )

            assertEquals(payload.size.toLong(), record.byteCount)
            assertEquals(
                MessageDigest.getInstance("SHA-256").digest(payload)
                    .joinToString("") { "%02x".format(it) },
                record.sha256
            )
            assertTrue(library.resolve(record.id).isFile)
            assertArrayEquals(payload, library.resolve(record.id).readBytes())
        } finally {
            source.delete()
            root.deleteRecursively()
        }
    }

    @Test
    fun explicitDeploymentBudgetIsStillEnforcedWhenConfigured() {
        val root = Files.createTempDirectory("deadshot-creator-budget").toFile()
        val source = File(root.parentFile, "creator-budget-${System.nanoTime()}.webm")
        source.writeBytes(ByteArray(128) { it.toByte() })
        try {
            val library = CreatorTrustedAssetLibrary(File(root, "library"), maxAssetBytes = 64)
            val failure = runCatching {
                library.importAsset(source, "oversized_asset", "owner-selected file")
            }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
            assertTrue(!File(root, "library/oversized_asset").exists())
        } finally {
            source.delete()
            root.deleteRecursively()
        }
    }
}
