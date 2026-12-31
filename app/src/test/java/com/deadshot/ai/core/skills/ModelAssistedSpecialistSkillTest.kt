package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainGroup
import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelResponse
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelAssistedSpecialistSkillTest {
    @Test fun forwardsHostResolvedGroupAndSensitivityIntoProviderRequest() = runBlocking {
        val profile = requireNotNull(ProfessionalSkillCatalog.find("documentary_story_architect"))
        var captured: ModelRequest? = null
        val skill = ModelAssistedSpecialistSkill(profile) { request ->
            captured = request
            Result.success(ModelResponse("A bounded documentary outline.", "openrouter"))
        }
        val task = BrainTask(
            id = "group-affinity-test",
            instruction = "Prepare a documentary outline.",
            skillId = profile.id,
            sensitivity = DataSensitivity.PERSONAL,
            group = BrainGroup.ENGINEERING
        )

        val result = skill.execute(task)

        assertTrue(result.isSuccess)
        assertEquals(BrainGroup.ENGINEERING, captured?.group)
        assertEquals(DataSensitivity.PERSONAL, captured?.sensitivity)
    }

    @Test fun rejectsTaskThatDoesNotMatchTheRegisteredProfile() = runBlocking {
        val profile = requireNotNull(ProfessionalSkillCatalog.find("documentary_story_architect"))
        var providerCalled = false
        val skill = ModelAssistedSpecialistSkill(profile) {
            providerCalled = true
            Result.success(ModelResponse("not used", "openrouter"))
        }

        val result = skill.execute(
            BrainTask(
                id = "wrong-skill-test",
                instruction = "Do not execute.",
                skillId = "different.skill"
            )
        )

        assertTrue(result.isFailure)
        assertTrue(!providerCalled)
    }
}
