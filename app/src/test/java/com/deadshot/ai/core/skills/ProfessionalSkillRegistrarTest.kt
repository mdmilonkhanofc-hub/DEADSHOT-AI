package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.ModelResponse
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProfessionalSkillRegistrarTest {
    @Test
    fun registersEveryTextOnlyProfileIncludingDocumentaryScriptwriter() = runBlocking {
        val registry = SkillRegistry()
        val profiles = ProfessionalSkillReadinessPolicy.applyAll()
        ProfessionalSkillRegistrar.registerModelAssistedTextAdapters(
            registry = registry,
            profiles = profiles,
            generate = { Result.success(ModelResponse("draft", "test-provider")) }
        )
        val expected = ProfessionalSkillReadinessPolicy.modelAssistedTextOnlyIds
        assertEquals(3, expected.size)
        expected.forEach { id -> assertNotNull("Unregistered text-only skill: " + id, registry.find(id)) }
        assertEquals(expected, registry.all().map { it.id }.toSet())
    }
    @Test
    fun preRegisteredCreatorTextEnginesAreNotRegisteredTwice() = runBlocking {
        val registry = SkillRegistry()
        val expected = ProfessionalSkillReadinessPolicy.modelAssistedTextOnlyIds
        val existing = expected.associateWith { skillId ->
            object : DeadshotSkill {
                override val id: String = skillId
                override val displayName: String = id
                override suspend fun execute(task: com.deadshot.ai.core.brain.BrainTask): Result<String> =
                    Result.success("persisted creator artifact")
            }
        }
        existing.values.forEach(registry::register)

        ProfessionalSkillRegistrar.registerModelAssistedTextAdapters(
            registry = registry,
            profiles = ProfessionalSkillReadinessPolicy.applyAll(),
            generate = { Result.success(ModelResponse("unused", "test-provider")) },
            excludedSkillIds = expected
        )

        expected.forEach { id ->
            org.junit.Assert.assertSame(existing.getValue(id), registry.find(id))
        }
        assertEquals(expected, registry.all().map { it.id }.toSet())
    }

}
