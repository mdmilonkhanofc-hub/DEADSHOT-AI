package com.deadshot.ai.core.workflow

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.nio.file.Files

class CreatorProjectHistoryStoreTest {
    private class TestProtector : CreatorProjectDataProtector {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext.copyOf()
        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext.copyOf()
    }

    private fun project(content: String = "private project draft") = CreatorProjectRecord(
        id = "project_0001",
        title = "Research draft",
        format = "document",
        topic = "Research",
        status = "draft",
        content = content
    )

    @Test
    fun corruptExistingProjectFailsClosedAndCannotBeOverwritten() {
        val root = Files.createTempDirectory("creator-history-corrupt-project").toFile()
        root.deleteOnExit()
        val store = CreatorProjectHistoryStore(root, TestProtector())
        store.save(project())
        val file = root.resolve("projects/project_0001.json")
        val corruptBytes = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        file.writeBytes(corruptBytes)

        val readFailure = runCatching { store.get("project_0001") }.exceptionOrNull()
        assertTrue("Corrupt project must fail closed.", readFailure is IOException)
        val listFailure = runCatching { store.list(includeArchived = true, includeDeleted = true) }.exceptionOrNull()
        assertTrue("A corrupt project must not silently disappear from history.", listFailure is IOException)

        val saveFailure = runCatching { store.save(project("replacement content")) }.exceptionOrNull()
        assertTrue("Save must preserve the unreadable existing record.", saveFailure is IOException)
        assertArrayEquals(corruptBytes, file.readBytes())
    }

    @Test
    fun corruptProjectVersionIsNotSilentlyOmittedFromVersionHistory() {
        val root = Files.createTempDirectory("creator-history-corrupt-version").toFile()
        root.deleteOnExit()
        val store = CreatorProjectHistoryStore(root, TestProtector())
        store.save(project("initial content"))
        store.save(project("updated content"))
        val versionDirectory = root.resolve("versions/project_0001")
        val version = requireNotNull(versionDirectory.listFiles()?.firstOrNull { it.extension == "json" })
        version.writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))

        val failure = runCatching { store.versionHistory("project_0001") }.exceptionOrNull()
        assertTrue("Corrupt project versions must fail closed rather than disappear.", failure is IOException)
    }

    @Test
    fun creatorTextArtifactCanExceedTheFormerFixedContentLimit() {
        val root = Files.createTempDirectory("creator-history-large-content").toFile()
        root.deleteOnExit()
        val store = CreatorProjectHistoryStore(root, TestProtector())
        val content = "long-form creator script ".repeat(4_000)

        val saved = store.save(project(content))

        assertTrue("Test content must exceed the former 60,000 character cap.", content.length > 60_000)
        assertTrue("Saved content must remain complete.", saved.content == content)
        assertTrue("Read-back content must remain complete.", store.get("project_0001")?.content == content)
    }
}
