package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainGroup
import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelResponse
import com.deadshot.ai.core.brain.ProviderMode
import com.deadshot.ai.core.workflow.CreatorProjectDataProtector
import com.deadshot.ai.core.workflow.CreatorProjectHistoryStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class CreatorTextArtifactSkillTest {
    private class IdentityProtector : CreatorProjectDataProtector {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext.copyOf()
        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext.copyOf()
    }

    @Test
    fun longCreatorPromptAndArtifactUseEnabledOnlineProviderRouteWithoutTruncation() = runBlocking {
        val root = Files.createTempDirectory("creator-text-artifact").toFile()
        root.deleteOnExit()
        val history = CreatorProjectHistoryStore(root, IdentityProtector())
        val profile = requireNotNull(ProfessionalSkillCatalog.find("documentary_story_architect"))
        val skillId = profile.id
        val instruction = "PROJECT_ID: project_long_001\nPROJECT_TITLE: Long Creator Story\n" +
            "OWNER DETAIL: " + "x".repeat(50_000)
        val artifact = "Generated long-form story section.\n".repeat(2_100)
        var capturedRequest: ModelRequest? = null
        val skill = CreatorTextArtifactSkill(
            profile = profile,
            history = history,
            generate = { request ->
                capturedRequest = request
                Result.success(ModelResponse(text = artifact, providerId = "test-provider"))
            }
        )

        val result = skill.execute(
            BrainTask(
                id = "creator-long-task",
                instruction = instruction,
                skillId = skillId
            )
        )

        assertTrue("The long Creator task should execute.", result.isSuccess)
        val request = requireNotNull(capturedRequest)
        assertTrue("The complete owner prompt must be preserved.", request.prompt.contains(instruction))
        assertEquals(ProviderMode.AUTO, request.providerMode)
        assertEquals(BrainGroup.MULTIMODAL_CREATIVE, request.group)
        assertTrue("Test output must exceed the former 50,000 character cap.", artifact.length > 50_000)
        assertEquals(artifact, history.get("project_long_001")?.content)
    }
}
