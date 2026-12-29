package com.deadshot.ai.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

class CreatorTimelineStructuredVisualTest {
    @Test
    fun chartDataValidatesAndSurvivesTimelineCodecRoundTrip() {
        val project = projectWith(
            CreatorTimelineClip(
                id = "chart-1", track = CreatorTimelineTrack.GRAPHICS,
                startFrame = 0, durationFrames = 60,
                visualTreatment = CreatorVisualTreatment.ANIMATED_CHART,
                motionDescription = "Bars grow upward in sequence from the zero baseline.",
                claimIds = listOf("claim-1", "claim-2"),
                chartData = CreatorChartData(
                    title = "Published annual totals", unitLabel = "k",
                    xAxisTitle = "Year", yAxisTitle = "Total",
                    points = listOf(
                        CreatorChartPoint("p1", "2024", 12.0, "claim-1"),
                        CreatorChartPoint("p2", "2025", 18.5, "claim-2")
                    )
                )
            )
        )
        val report = CreatorTimelineValidator.validate(project, CreatorTimelineTrustContext())
        assertFalse(report.blockers.any { it.code.startsWith("CHART_") })
        assertFalse(report.warnings.any { it.code == "VISUAL_RENDERER_PLACEHOLDER" })
        assertEquals(project, CreatorTimelineProjectCodec.decode(CreatorTimelineProjectCodec.encode(project)))
    }

    @Test
    fun chartWithoutStructuredDataIsBlockedInsteadOfRenderingFakeBars() {
        val report = CreatorTimelineValidator.validate(
            projectWith(
                CreatorTimelineClip(
                    id = "chart-missing", track = CreatorTimelineTrack.GRAPHICS,
                    startFrame = 0, durationFrames = 60,
                    visualTreatment = CreatorVisualTreatment.ANIMATED_CHART,
                    motionDescription = "Bars animate from the baseline."
                )
            ), CreatorTimelineTrustContext()
        )
        assertTrue(report.blockers.any { it.code == "CHART_DATA_MISSING" })
    }

    @Test
    fun chartPointMustLinkToAClaimOnItsOwnClip() {
        val report = CreatorTimelineValidator.validate(
            projectWith(
                CreatorTimelineClip(
                    id = "chart-unlinked", track = CreatorTimelineTrack.GRAPHICS,
                    startFrame = 0, durationFrames = 60,
                    visualTreatment = CreatorVisualTreatment.ANIMATED_CHART,
                    motionDescription = "Bars animate from the baseline.",
                    claimIds = listOf("claim-1"),
                    chartData = CreatorChartData(
                        "Evidence chart",
                        points = listOf(
                            CreatorChartPoint("p1", "A", 1.0, "claim-1"),
                            CreatorChartPoint("p2", "B", 2.0, "claim-2")
                        )
                    )
                )
            ), CreatorTimelineTrustContext()
        )
        assertTrue(report.blockers.any { it.code == "CHART_POINT_EVIDENCE_LINK_MISSING" })
    }

    @Test
    fun mapCoordinatesAreRangeCheckedAndCodecPreservesThem() {
        val project = projectWith(
            CreatorTimelineClip(
                id = "map-1", track = CreatorTimelineTrack.GRAPHICS,
                startFrame = 0, durationFrames = 60,
                visualTreatment = CreatorVisualTreatment.ANIMATED_MAP,
                motionDescription = "A route line draws from the first coordinate to the last.",
                claimIds = listOf("claim-a", "claim-b"),
                mapData = CreatorMapData(
                    title = "Documented route",
                    points = listOf(
                        CreatorMapPoint("a", "Start", 23.8103, 90.4125, "claim-a"),
                        CreatorMapPoint("b", "End", 22.3569, 91.7832, "claim-b")
                    )
                )
            )
        )
        val report = CreatorTimelineValidator.validate(project, CreatorTimelineTrustContext())
        assertFalse(report.blockers.any { it.code.startsWith("MAP_") })
        assertEquals(project, CreatorTimelineProjectCodec.decode(CreatorTimelineProjectCodec.encode(project)))
    }

    @Test
    fun identicalMapCoordinatesCannotPretendToBeARoute() {
        val report = CreatorTimelineValidator.validate(
            projectWith(
                CreatorTimelineClip(
                    id = "map-static", track = CreatorTimelineTrack.GRAPHICS,
                    startFrame = 0, durationFrames = 60,
                    visualTreatment = CreatorVisualTreatment.ANIMATED_MAP,
                    motionDescription = "A route line is progressively revealed.",
                    claimIds = listOf("claim-a", "claim-b"),
                    mapData = CreatorMapData(
                        "Identical locations",
                        listOf(
                            CreatorMapPoint("a", "Point A", 23.0, 90.0, "claim-a"),
                            CreatorMapPoint("b", "Point B", 23.0, 90.0, "claim-b")
                        )
                    )
                )
            ), CreatorTimelineTrustContext()
        )
        assertTrue(report.blockers.any { it.code == "MAP_COORDINATES_NOT_DISTINCT" })
    }

    @Test
    fun outOfRangeMapCoordinatesAreBlocked() {
        val report = CreatorTimelineValidator.validate(
            projectWith(
                CreatorTimelineClip(
                    id = "map-invalid", track = CreatorTimelineTrack.GRAPHICS,
                    startFrame = 0, durationFrames = 60,
                    visualTreatment = CreatorVisualTreatment.ANIMATED_MAP,
                    motionDescription = "A route line is revealed progressively.",
                    claimIds = listOf("claim-a", "claim-b"),
                    mapData = CreatorMapData(
                        "Bad coordinates",
                        listOf(
                            CreatorMapPoint("a", "Start", 95.0, 90.0, "claim-a"),
                            CreatorMapPoint("b", "End", 20.0, 91.0, "claim-b")
                        )
                    )
                )
            ), CreatorTimelineTrustContext()
        )
        assertTrue(report.blockers.any { it.code == "MAP_COORDINATE_INVALID" })
    }

    @Test
    fun codecRejectsOversizedStructuredVisualArrays() {
        val tooManyChartPoints = (1..13).map { index ->
            CreatorChartPoint("point-$index", "label-$index", index.toDouble(), "claim-$index")
        }
        val chartProject = projectWith(
            CreatorTimelineClip(
                id = "chart-overflow", track = CreatorTimelineTrack.GRAPHICS,
                startFrame = 0, durationFrames = 60,
                visualTreatment = CreatorVisualTreatment.ANIMATED_CHART,
                motionDescription = "Data bars expand one after another.",
                claimIds = tooManyChartPoints.map { it.claimId },
                chartData = CreatorChartData("Too many points", points = tooManyChartPoints)
            )
        )
        var rejected = false
        try {
            CreatorTimelineProjectCodec.encode(chartProject)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
    }

    @Test
    fun olderTimelineJsonWithoutOptionalChartMapKeysRemainsReadable() {
        val legacyProject = projectWith(
            CreatorTimelineClip(
                id = "legacy-graphic", track = CreatorTimelineTrack.GRAPHICS,
                startFrame = 0, durationFrames = 60,
                visualTreatment = CreatorVisualTreatment.ANIMATED_GRAPHIC,
                motionDescription = "A legacy animated graphic fades in.",
                headlineText = "Legacy scene"
            )
        )
        val json = JSONObject(CreatorTimelineProjectCodec.encode(legacyProject))
        val clip = json.getJSONArray("clips").getJSONObject(0)
        clip.remove("chart_data")
        clip.remove("map_data")
        val decoded = CreatorTimelineProjectCodec.decode(json.toString())
        assertEquals(legacyProject, decoded)
        assertNull(decoded.clips.single().chartData)
        assertNull(decoded.clips.single().mapData)
    }

    @Test
    fun declarativeMotionCodeIsCompiledAndPersistedInTimelineSchemaV2() {
        val spoken = "Venus has an extremely dense atmosphere."
        val raw = """{"schema_version":1,"commands":[{"op":"circle","x":0.72,"y":0.46,"radius":0.18,"color":"#2A86DE","enter":"scale","easing":"ease_out"}]}"""
        val compiled = CreatorMotionCodeCompiler.compile(raw, spoken)
        val project = projectWith(
            CreatorTimelineClip(
                id = "motion-code-1", track = CreatorTimelineTrack.GRAPHICS,
                startFrame = 0, durationFrames = 60,
                visualTreatment = CreatorVisualTreatment.ANIMATED_GRAPHIC,
                motionDescription = "A blue sphere scales into view.",
                motionCode = compiled
            )
        )
        val decoded = CreatorTimelineProjectCodec.decode(CreatorTimelineProjectCodec.encode(project))
        assertEquals(project, decoded)
        assertTrue(CreatorMotionCodeCompiler.decode(decoded.clips.single().motionCode!!).single().op == "circle")
    }

    @Test
    fun motionCodeRejectsExecutableOpsUnboundedShapesAndUnverifiedText() {
        val executable = """{"schema_version":1,"commands":[{"op":"eval","x":0.5,"y":0.5,"color":"#FFFFFF"}]}"""
        val outside = """{"schema_version":1,"commands":[{"op":"rect","x":0.9,"y":0.2,"width":0.4,"height":0.2,"color":"#FFFFFF"}]}"""
        val fabricatedText = """{"schema_version":1,"commands":[{"op":"text","x":0.1,"y":0.5,"size":0.06,"color":"#FFFFFF","text":"VENUS IS 900 DEGREES"}]}"""
        assertThrows(IllegalArgumentException::class.java) { CreatorMotionCodeCompiler.decode(executable) }
        assertThrows(IllegalArgumentException::class.java) { CreatorMotionCodeCompiler.decode(outside) }
        assertThrows(IllegalArgumentException::class.java) {
            CreatorMotionCodeCompiler.compile(fabricatedText, "Venus has an extremely dense atmosphere.")
        }
    }

    @Test
    fun legacySchemaV1TimelineRemainsReadableWithoutMotionCode() {
        val project = projectWith(
            CreatorTimelineClip(
                id = "legacy-motion", track = CreatorTimelineTrack.GRAPHICS,
                startFrame = 0, durationFrames = 60,
                visualTreatment = CreatorVisualTreatment.ANIMATED_GRAPHIC,
                motionDescription = "A legacy graphic fades into view."
            )
        )
        val legacy = JSONObject(CreatorTimelineProjectCodec.encode(project))
            .put("schema_version", 1)
        legacy.getJSONArray("clips").getJSONObject(0).remove("motion_code")
        assertEquals(project, CreatorTimelineProjectCodec.decode(legacy.toString()))
    }

    private fun projectWith(vararg clips: CreatorTimelineClip) = CreatorTimelineProject(
        id = "project-structured-001", title = "Structured visual test",
        canvas = CreatorTimelineCanvas(1920, 1080), durationFrames = 60,
        primaryNarratorId = "narrator-test", narrationBeats = emptyList(),
        assets = emptyList(), clips = clips.toList()
    )
}
