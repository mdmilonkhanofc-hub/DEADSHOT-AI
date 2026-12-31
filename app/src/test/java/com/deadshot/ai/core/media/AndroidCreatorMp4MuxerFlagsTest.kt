package com.deadshot.ai.core.media

import android.media.MediaCodec
import android.media.MediaExtractor
import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidCreatorMp4MuxerFlagsTest {
    @Test
    fun syncSampleMapsToCodecKeyFrameFlag() {
        assertEquals(MediaCodec.BUFFER_FLAG_KEY_FRAME, mapExtractorSampleFlags(MediaExtractor.SAMPLE_FLAG_SYNC))
    }

    @Test
    fun partialFrameMapsToCodecPartialFrameFlag() {
        assertEquals(MediaCodec.BUFFER_FLAG_PARTIAL_FRAME, mapExtractorSampleFlags(MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME))
    }

    @Test
    fun noExtractorFlagsMapsToZero() {
        assertEquals(0, mapExtractorSampleFlags(0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun encryptedSamplesAreRejected() {
        mapExtractorSampleFlags(MediaExtractor.SAMPLE_FLAG_ENCRYPTED)
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownExtractorFlagsAreRejected() {
        mapExtractorSampleFlags(Int.MIN_VALUE)
    }
}
