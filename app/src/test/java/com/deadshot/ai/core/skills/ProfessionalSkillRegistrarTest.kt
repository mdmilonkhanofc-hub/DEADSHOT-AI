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
        assertEquals(23, expected.size)
        expected.forEach { id -> assertNotNull("Unregistered text-only skill: " + id, registry.find(id)) }
        assertEquals(expected, registry.all().map { it.id }.toSet())
    }
}
