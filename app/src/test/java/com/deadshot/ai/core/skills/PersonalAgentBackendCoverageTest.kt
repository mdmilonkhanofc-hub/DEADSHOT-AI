package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.ModelResponse
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalAgentBackendCoverageTest {
    @Test
    fun everyNewPersonalAgentBackendIsExplicitlyTextPlanningOnly() = runBlocking {
        assertTrue("Expected all twenty previously-unmapped Personal Agent skills.",
            PersonalAgentSkillProfiles.all.size == 20)

        PersonalAgentSkillProfiles.all.forEachIndexed { index, profile ->
            var prompt = ""
            val skill = ModelAssistedSpecialistSkill(profile) { request ->
                prompt = request.prompt
                Result.success(ModelResponse("Planning draft only; no external action performed.", "fixture-provider"))
            }
            val result = skill.execute(
                BrainTask(
                    id = "personal-agent-backend-$index",
                    instruction = "Prepare a safe plan for ${profile.displayName}.",
                    skillId = profile.id,
                    sensitivity = DataSensitivity.PERSONAL
                )
            )
            assertTrue("Backend failed: ${profile.id}", result.isSuccess)
            assertTrue("Backend must disclose text-only boundary: ${profile.id}",
                result.getOrThrow().contains("NOT A PRODUCTION MEDIA RENDER OR INDEPENDENT QA PASS"))
            assertTrue("Prompt must prevent fabricated execution: ${profile.id}",
                prompt.contains("CAPABILITY LIMIT: TEXT/PLANNING OUTPUT ONLY."))
            assertTrue("Prompt must disclose unavailable external engines: ${profile.id}",
                prompt.contains("Never claim an unavailable engine executed."))
        }
    }
}
