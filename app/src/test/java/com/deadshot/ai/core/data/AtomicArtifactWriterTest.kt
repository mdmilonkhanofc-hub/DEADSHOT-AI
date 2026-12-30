package com.deadshot.ai.core.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class AtomicArtifactWriterTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun createOnlyWritesArtifactAndReadBackDigestMatches() = runBlocking {
        val root = temporary.newFolder("artifacts")
        val writer = AtomicArtifactWriter(root)
        val payload = "first revision".toByteArray()
        val receipt = writer.write(
            ArtifactWriteRequest(
                relativePath = "creator/project/script.txt",
                bytes = payload,
                createOnly = true,
                idempotencyKey = "mission-create-000001"
            )
        )

        assertEquals(ArtifactWriteStatus.CREATED, receipt.status)
        assertEquals(sha256(payload), receipt.sha256)
        assertEquals("first revision", File(root, "creator/project/script.txt").readText())
    }

    @Test fun updateRequiresExactExpectedRevisionAndRefusesStaleWriter() = runBlocking {
        val root = temporary.newFolder("artifacts")
        val target = File(root, "documents/report.txt").apply {
            parentFile!!.mkdirs()
            writeText("revision one")
        }
        val writer = AtomicArtifactWriter(root)
        val staleHash = sha256(target.readBytes())
        target.writeText("revision two")

        val failure = runCatching {
            writer.write(
                ArtifactWriteRequest(
                    relativePath = "documents/report.txt",
                    bytes = "revision three".toByteArray(),
                    expectedSha256 = staleHash,
                    idempotencyKey = "mission-update-000001"
                )
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals("revision two", target.readText())
    }

    @Test fun idempotentRetryReturnsReplayWithoutOverwriting() = runBlocking {
        val root = temporary.newFolder("artifacts")
        val writer = AtomicArtifactWriter(root)
        val request = ArtifactWriteRequest(
            relativePath = "exports/final.txt",
            bytes = "final content".toByteArray(),
            createOnly = true,
            idempotencyKey = "mission-export-000001"
        )

        val first = writer.write(request)
        val replay = writer.write(request)

        assertEquals(ArtifactWriteStatus.CREATED, first.status)
        assertEquals(ArtifactWriteStatus.REPLAYED, replay.status)
        assertEquals(first.sha256, replay.sha256)
    }

    @Test fun reusingIdempotencyKeyWithDifferentPayloadIsRejected() = runBlocking {
        val root = temporary.newFolder("artifacts")
        val writer = AtomicArtifactWriter(root)
        writer.write(
            ArtifactWriteRequest(
                "exports/final.txt",
                "first".toByteArray(),
                createOnly = true,
                idempotencyKey = "mission-export-000002"
            )
        )

        val failure = runCatching {
            writer.write(
                ArtifactWriteRequest(
                    "exports/final.txt",
                    "second".toByteArray(),
                    expectedSha256 = sha256("first".toByteArray()),
                    idempotencyKey = "mission-export-000002"
                )
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals("first", File(root, "exports/final.txt").readText())
    }

    @Test fun createOnlyCannotOverwriteDifferentExistingArtifact() = runBlocking {
        val root = temporary.newFolder("artifacts")
        val target = File(root, "notes/current.txt").apply {
            parentFile!!.mkdirs()
            writeText("owner version")
        }
        val writer = AtomicArtifactWriter(root)

        val failure = runCatching {
            writer.write(
                ArtifactWriteRequest(
                    "notes/current.txt",
                    "assistant version".toByteArray(),
                    createOnly = true,
                    idempotencyKey = "mission-create-000003"
                )
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals("owner version", target.readText())
    }

    @Test fun traversalAndReservedMetadataPathsAreRejected() = runBlocking {
        val root = temporary.newFolder("artifacts")
        val writer = AtomicArtifactWriter(root)
        val traversal = runCatching {
            writer.write(
                ArtifactWriteRequest(
                    "../outside.txt",
                    "bad".toByteArray(),
                    createOnly = true,
                    idempotencyKey = "mission-traversal-0001"
                )
            )
        }.exceptionOrNull()
        val reserved = runCatching {
            writer.write(
                ArtifactWriteRequest(
                    ".deadshot-receipts/forged.json",
                    "bad".toByteArray(),
                    createOnly = true,
                    idempotencyKey = "mission-reserved-0001"
                )
            )
        }.exceptionOrNull()

        assertTrue(traversal is IllegalArgumentException)
        assertTrue(reserved is IllegalArgumentException)
        assertFalse(File(root.parentFile, "outside.txt").exists())
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
