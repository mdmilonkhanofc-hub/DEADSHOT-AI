package com.deadshot.ai

import com.deadshot.ai.core.media.CreatorMotionCodeCompiler
import com.deadshot.ai.core.media.CreatorTimelineCanvas
import com.deadshot.ai.core.media.CreatorTimelineClip
import com.deadshot.ai.core.media.CreatorTimelineProject
import com.deadshot.ai.core.media.CreatorTimelineProjectCodec
import com.deadshot.ai.core.media.CreatorTimelineTrack
import com.deadshot.ai.core.media.CreatorVisualTreatment
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CreatorMotionCodeCompilerTest {
    private val valid = """{"schema_version":1,"commands":[{"op":"circle","x":0.72,"y":0.46,"radius":0.18,"color":"#2A86DE","enter":"scale","easing":"ease_out"}]}"""

    @Test
    fun compilesAndDecodesAllowlistedSceneCode() {
        val compiled = CreatorMotionCodeCompiler.compile(valid, "Venus has an extremely dense atmosphere.")
        val commands = CreatorMotionCodeCompiler.decode(compiled)
        assertEquals(1, commands.size)
        assertEquals("circle", commands.single().op)
        assertEquals(0.72f, commands.single().x, 0.0001f)
    }

    @Test
    fun rejectsExecutableOrUnknownOperations() {
        val source = """{"schema_version":1,"commands":[{"op":"eval","x":0.5,"y":0.5,"color":"#FFFFFF"}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            CreatorMotionCodeCompiler.compile(source, "Venus.")
        }
    }

    @Test
    fun rejectsMotionTextNotGroundedInItsNarrationUnit() {
        val source = """{"schema_version":1,"commands":[{"op":"text","x":0.1,"y":0.5,"size":0.06,"color":"#FFFFFF","text":"VENUS IS 900 DEGREES"}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            CreatorMotionCodeCompiler.compile(source, "Venus has an extremely dense atmosphere.")
        }
    }

    @Test
    fun rejectsOutOfBoundsGeometryAndTiming() {
        val geometry = """{"schema_version":1,"commands":[{"op":"rect","x":0.9,"y":0.2,"width":0.4,"height":0.2,"color":"#FFFFFF"}]}"""
        val timing = """{"schema_version":1,"commands":[{"op":"circle","x":0.5,"y":0.5,"radius":0.1,"color":"#FFFFFF","start_fraction":0.8,"duration_fraction":0.4}]}"""
        assertThrows(IllegalArgumentException::class.java) { CreatorMotionCodeCompiler.decode(geometry) }
        assertThrows(IllegalArgumentException::class.java) { CreatorMotionCodeCompiler.decode(timing) }
    }

    @Test
    fun codecPersistsMotionCodeAndReadsLegacyV1() {
        val project = CreatorTimelineProject(
            id = "motion-test01",
            title = "Code-driven scene",
            canvas = CreatorTimelineCanvas(1920, 1080),
            durationFrames = 90,
            primaryNarratorId = "channel-primary",
            narrationBeats = emptyList(),
            assets = emptyList(),
            clips = listOf(
                CreatorTimelineClip(
                    id = "scene-1", track = CreatorTimelineTrack.GRAPHICS,
                    startFrame = 0, durationFrames = 90,
                    visualTreatment = CreatorVisualTreatment.ANIMATED_GRAPHIC,
                    motionDescription = "A luminous circle scales into view.",
                    motionCode = CreatorMotionCodeCompiler.compile(valid, "Venus has an extremely dense atmosphere.")
                )
            )
        )
        val encoded = CreatorTimelineProjectCodec.encode(project)
        assertEquals(project, CreatorTimelineProjectCodec.decode(encoded))
        assertTrue(encoded.contains("\"schema_version\":2"))
        val legacy = JSONObject(encoded).put("schema_version", 1)
        legacy.getJSONArray("clips").getJSONObject(0).remove("motion_code")
        assertEquals(null, CreatorTimelineProjectCodec.decode(legacy.toString()).clips.single().motionCode)
    }
}
