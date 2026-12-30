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

}}
