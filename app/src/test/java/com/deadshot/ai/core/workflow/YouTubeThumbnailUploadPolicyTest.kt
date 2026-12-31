package com.deadshot.ai.core.workflow

import org.junit.Assert.assertThrows
import org.junit.Test

class YouTubeThumbnailUploadPolicyTest {
    @Test fun acceptsProviderMinimumAndMaximumSizes() {
        YouTubeThumbnailUploadPolicy.requireValidSize(YouTubeThumbnailUploadPolicy.MIN_BYTES)
        YouTubeThumbnailUploadPolicy.requireValidSize(YouTubeThumbnailUploadPolicy.MAX_BYTES)
    }

    @Test fun rejectsEmptyAndBelowMinimumThumbnailFiles() {
        assertThrows(IllegalArgumentException::class.java) {
            YouTubeThumbnailUploadPolicy.requireValidSize(0L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            YouTubeThumbnailUploadPolicy.requireValidSize(3L)
        }
    }

    @Test fun rejectsFilesAboveCurrentYouTubeApiLimit() {
        assertThrows(IllegalArgumentException::class.java) {
            YouTubeThumbnailUploadPolicy.requireValidSize(
                YouTubeThumbnailUploadPolicy.MAX_BYTES + 1L
            )
        }
    }
}
