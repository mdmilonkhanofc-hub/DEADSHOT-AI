package com.deadshot.ai.core.workflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class YouTubeResumableUploadPolicyTest {
    @Test
    fun formatsInclusiveByteRangesForContiguousChunks() {
        assertEquals("bytes 0-8388607/16777217", youtubeContentRange(0L, 8_388_607L, 16_777_217L))
        assertEquals("bytes 8388608-16777215/16777217", youtubeContentRange(8_388_608L, 16_777_215L, 16_777_217L))
        assertEquals("bytes 16777216-16777216/16777217", youtubeContentRange(16_777_216L, 16_777_216L, 16_777_217L))
    }

    @Test
    fun rejectsInvalidOrNonContiguousContentRanges() {
        assertThrows(IllegalArgumentException::class.java) {
            youtubeContentRange(-1L, 10L, 100L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            youtubeContentRange(20L, 10L, 100L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            youtubeContentRange(0L, 100L, 100L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            youtubeContentRange(0L, 0L, 0L)
        }
    }

    @Test
    fun parsesServerConfirmedNextOffsetAndMissingRangeAsZero() {
        assertEquals(0L, parseYouTubeNextOffset(null, 16_777_217L))
        assertEquals(0L, parseYouTubeNextOffset("", 16_777_217L))
        assertEquals(8_388_608L, parseYouTubeNextOffset("bytes=0-8388607", 16_777_217L))
        assertEquals(16_777_216L, parseYouTubeNextOffset("bytes=0-16777215", 16_777_217L))
    }

    @Test
    fun rejectsMalformedOrOutOfRangeServerOffsets() {
        listOf("bytes=1-100", "bytes=0-abc", "0-100", "bytes=0-100,200-300").forEach { header ->
            assertThrows(IOException::class.java) {
                parseYouTubeNextOffset(header, 1_000L)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseYouTubeNextOffset("bytes=0-1000", 1_000L)
        }
    }

    @Test
    fun enforcesProviderChunkAlignmentExceptForTheFinalChunk() {
        assertTrue(isYouTubeResumableChunkSizeValid(8L * 1024L * 1024L, false))
        assertTrue(isYouTubeResumableChunkSizeValid(256L * 1024L, false))
        assertTrue(isYouTubeResumableChunkSizeValid(1_234L, true))
        assertFalse(isYouTubeResumableChunkSizeValid(1_234L, false))
        assertFalse(isYouTubeResumableChunkSizeValid(0L, true))
    }
}
