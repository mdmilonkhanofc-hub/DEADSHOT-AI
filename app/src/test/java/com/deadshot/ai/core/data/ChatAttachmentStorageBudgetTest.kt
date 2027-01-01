package com.deadshot.ai.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatAttachmentStorageBudgetTest {
    @Test
    fun reserveHasASafeFloorAndScalesWithLargeAvailableStorage() {
        val minimum = ChatAttachmentStore.STORAGE_RESERVE_BYTES
        assertEquals(minimum, attachmentStorageReserveBytes(minimum * 2L))
        val largeAvailable = 100L * 1024L * 1024L * 1024L
        assertEquals(largeAvailable / 1_000L, attachmentStorageReserveBytes(largeAvailable))
    }

    @Test
    fun nextChunkCannotConsumeTheReservedFreeSpace() {
        val available = 100L * 1024L * 1024L * 1024L
        val reserve = attachmentStorageReserveBytes(available)
        assertTrue(hasAttachmentStorageHeadroom(available, available - reserve - 1L))
        assertFalse(hasAttachmentStorageHeadroom(available, available - reserve))
        assertFalse(hasAttachmentStorageHeadroom(available, available - reserve + 1L))
        assertFalse(hasAttachmentStorageHeadroom(0L, 1L))
        assertFalse(hasAttachmentStorageHeadroom(available, 0L))
    }
}
