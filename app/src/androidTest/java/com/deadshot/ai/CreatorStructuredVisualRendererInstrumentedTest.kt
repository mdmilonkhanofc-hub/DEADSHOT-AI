package com.deadshot.ai

import com.deadshot.ai.core.media.CreatorChartData
import com.deadshot.ai.core.media.CreatorChartPoint
import com.deadshot.ai.core.media.CreatorMapData
import com.deadshot.ai.core.media.CreatorMapPoint
import com.deadshot.ai.core.media.CreatorRenderedFrame
import com.deadshot.ai.core.media.CreatorTimelineCanvas
import com.deadshot.ai.core.media.CreatorTimelineClip
import com.deadshot.ai.core.media.CreatorTimelineProject
import com.deadshot.ai.core.media.CreatorTimelineTrack
import com.deadshot.ai.core.media.CreatorTimelineCanvasRenderer
import com.deadshot.ai.core.media.CreatorTimelineTrustContext
import com.deadshot.ai.core.media.CreatorVisualTreatment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class CreatorStructuredVisualRendererInstrumentedTest {
    @Test
    fun chartAndMapProduceRealCanvasFramesWithoutPlaceholderWarnings() {
        val chart = render(
            CreatorTimelineClip(
                id = "chart", track = CreatorTimelineTrack.GRAPHICS,
                startFrame = 0, durationFrames = 60,
                claimIds = listOf("claim-1", "claim-2"),
                visualTreatment = CreatorVisualTreatment.ANIMATED_CHART,
                motionDescription = "Bars grow from zero in a left-to-right sequence.",
                chartData = CreatorChartData(
                    "Measured series", " units",
                    points = listOf(
                        CreatorChartPoint("a", "First", 10.0, "claim-1"),
                        CreatorChartPoint("b", "Second", 20.0, "claim-2")
                    )
                )
            ), 30
        )
        val map = render(
            CreatorTimelineClip(
                id = "map", track = CreatorTimelineTrack.GRAPHICS,
                startFrame = 0, durationFrames = 60,
                claimIds = listOf("claim-a", "claim-b"),
                visualTreatment = CreatorVisualTreatment.ANIMATED_MAP,
                motionDescription = "The coordinate route draws from start to end.",
                mapData = CreatorMapData(
                    "Coordinate journey",
                    listOf(
                        CreatorMapPoint("a", "Start", 23.8103, 90.4125, "claim-a"),
                        CreatorMapPoint("b", "End", 22.3569, 91.7832, "claim-b")
                    )
                )
            ), 45
        )
        try {
            assertEquals(1920, chart.bitmap.width)
            assertEquals(1080, map.bitmap.height)
            assertTrue(chart.renderWarnings.isEmpty())
            assertTrue(map.renderWarnings.isEmpty())
            assertNotEquals(chart.bitmap.getPixel(960, 540), map.bitmap.getPixel(960, 540))
        } finally {
            chart.close()
            map.close()
        }
    }

    private fun render(clip: CreatorTimelineClip, frameIndex: Long): CreatorRenderedFrame {
        val project = CreatorTimelineProject(
            id = "renderer-test-${clip.id}",
            title = "Renderer test",
            canvas = CreatorTimelineCanvas(1920, 1080),
            durationFrames = 60,
            primaryNarratorId = "narrator",
            narrationBeats = emptyList(),
            assets = emptyList(),
            clips = listOf(clip)
        )
        return CreatorTimelineCanvasRenderer().renderFrame(
            project, frameIndex, CreatorTimelineTrustContext(verifiedClaimIds = clip.claimIds.toSet())
        )
    }
}
