package com.deadshot.ai.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile

class CreatorDeliveryPackagerTest {
    @Test
    fun packageStreamsAllRequiredMediaAndMetadataWithoutAPackageSizeSetting() {
        val root = Files.createTempDirectory("deadshot-delivery-package").toFile()
        try {
            fun media(name: String, bytes: ByteArray): File = File(root, name).apply { writeBytes(bytes) }
            val documentary = media("documentary.mp4", ByteArray(32 * 1024) { (it % 251).toByte() })
            val shorts = (1..3).map { media("short-$it.mp4", ByteArray(8 * 1024) { (it % 239).toByte() }) }
            val thumbnails = (1..3).map { media("thumbnail-$it.jpg", ByteArray(2 * 1024) { (it % 223).toByte() }) }
            val videos = listOf(documentary) + shorts
            val receipts = videos.map { file ->
                CreatorIndependentMediaQaReceipt(
                    file = file,
                    sha256 = MessageDigest.getInstance("SHA-256")
                        .digest(file.readBytes()).joinToString("") { "%02x".format(it) },
                    passed = true,
                    checks = listOf("test receipt"),
                    issues = emptyList()
                )
            }
            val metadata = """
                MAIN DOCUMENTARY
                SHORT 1
                SHORT 2
                SHORT 3
                REFERENCES
            """.trimIndent()
            val destination = File(root, "delivery.zip")

            val receipt = CreatorDeliveryPackager().packageFinal(
                CreatorDeliveryPackageRequest(
                    finalDocumentary = documentary,
                    shorts = shorts,
                    metadataText = metadata,
                    thumbnailOptions = thumbnails,
                    videoQaReceipts = receipts
                ),
                destination
            )

            assertTrue(destination.isFile)
            assertEquals(destination.length(), receipt.byteCount)
            ZipFile(destination).use { zip ->
                assertEquals(8, zip.entries().asSequence().count())
                assertTrue(zip.getEntry("documentary/final-documentary.mp4") != null)
                assertTrue(zip.getEntry("metadata-and-references.txt") != null)
                assertTrue(zip.getEntry("thumbnails/thumbnail-3.jpg") != null)
            }
        } finally {
            root.deleteRecursively()
        }
    }
}
