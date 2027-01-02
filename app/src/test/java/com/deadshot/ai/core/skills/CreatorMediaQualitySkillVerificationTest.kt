package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.media.CreatorIndependentMediaQa
import com.deadshot.ai.core.media.CreatorVideoFacts
import com.deadshot.ai.core.media.CreatorVideoMediaProbe
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CreatorMediaQualitySkillVerificationTest {
    @Test fun mediaQaReopensAndReprobesExactArtifactBeforeIssuingReceipt() = runBlocking {
        val root = createTempDirectory(prefix = "deadshot-media-qa-").toFile()
        try {
            val file = File(root, "review.mp4").apply { writeBytes(ByteArray(4_096) { (it % 251).toByte() }) }
            val inspections = AtomicInteger()
            val probe = CreatorVideoMediaProbe {
                inspections.incrementAndGet()
                CreatorVideoFacts(
                    width = 1_920,
                    height = 1_080,
                    durationMillis = 12_000L,
                    videoMime = "video/avc",
                    audioMime = "audio/mp4a-latm",
                    audioSampleRate = 48_000,
                    audioChannelCount = 2,
                    frameRate = 30
                )
            }
            val profile = requireNotNull(ProfessionalSkillCatalog.find("documentary_quality_controller"))
            val skill = CreatorMediaQualitySkill(
                profile = profile,
                projectsRoot = root,
                qa = CreatorIndependentMediaQa(probe)
            )
            val task = BrainTask(
                id = "media-qa-task",
                instruction = "MP4_PATH: ${file.canonicalPath}",
                skillId = profile.id
            )

            val execution = skill.execute(task)
            assertTrue(execution.isSuccess)
            val output = execution.getOrThrow()
            val receipt = skill.verifyExecution(task, output)

            assertNotNull(receipt)
            assertEquals(2, inspections.get())
            assertTrue(requireNotNull(receipt).matches(task, output))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun mediaQaRejectsArtifactChangedAfterTheInitialPass() = runBlocking {
        val root = createTempDirectory(prefix = "deadshot-media-qa-tamper-").toFile()
        try {
            val file = File(root, "review.mp4").apply { writeBytes(ByteArray(4_096) { 7 }) }
            val probe = CreatorVideoMediaProbe {
                CreatorVideoFacts(
                    width = 1_920,
                    height = 1_080,
                    durationMillis = 12_000L,
                    videoMime = "video/avc",
                    audioMime = "audio/mp4a-latm",
                    audioSampleRate = 48_000,
                    audioChannelCount = 2,
                    frameRate = 30
                )
            }
            val profile = requireNotNull(ProfessionalSkillCatalog.find("documentary_quality_controller"))
            val skill = CreatorMediaQualitySkill(profile, root, CreatorIndependentMediaQa(probe))
            val task = BrainTask(
                id = "media-qa-tamper",
                instruction = "MP4_PATH: ${file.canonicalPath}",
                skillId = profile.id
            )
            val output = skill.execute(task).getOrThrow()
            file.appendBytes(byteArrayOf(1, 2, 3, 4))

            var rejected = false
            try {
                skill.verifyExecution(task, output)
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("The independent verifier must reject changed MP4 bytes.", rejected)
        } finally {
            root.deleteRecursively()
        }
    }
}
