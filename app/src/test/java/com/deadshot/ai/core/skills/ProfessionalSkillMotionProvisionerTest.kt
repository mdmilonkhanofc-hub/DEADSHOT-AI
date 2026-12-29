package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfessionalSkillMotionProvisionerTest {
    private fun skill(id: String) = object : DeadshotSkill {
        override val id: String = id
        override val displayName: String = id
        override suspend fun execute(task: BrainTask): Result<String> = Result.success("done")
    }

    @Test fun provisionsVersionBoundMotionForOnlyRegisteredSkills() {
        val skills = SkillRegistry().apply {
            register(skill("voice_director"))
            register(skill("documentary_scriptwriter"))
            register(skill("professional_video_editor"))
            register(skill("mcp_tool_gateway"))
        }
        val profiles = MotionProfileCatalog()
        val bindings = SkillMotionBindingRegistry()
        val provisioner = ProfessionalSkillMotionProvisioner(
            SkillMotionCompiler(),
            profiles,
            bindings
        )

        val created = provisioner.provisionRegisteredSkills(skills)

        assertEquals(4, created.size)
        assertEquals(4, bindings.all().size)
        assertEquals(
            MotionProfileClass.VOICE,
            bindings.find("voice_director")?.profileClass
        )
        assertEquals(
            MotionProfileClass.CREATOR,
            bindings.find("professional_video_editor")?.profileClass
        )
        assertEquals(
            MotionProfileClass.CONNECTOR,
            bindings.find("mcp_tool_gateway")?.profileClass
        )
        bindings.all().forEach { binding ->
            val compiled = profiles.get(binding.profileId)
            assertNotNull(compiled)
            assertEquals(binding.version, compiled?.capabilityVersion)
            assertEquals(MotionIntensity.REDUCED, compiled?.reducedMotionFallback)
            assertEquals(MotionIntensity.REDUCED, compiled?.lowResourceProfile)
        }
    }

    @Test fun provisionerIsIdempotentAndDoesNotCreateProfilesForUnknownSkills() {
        val skills = SkillRegistry().apply {
            register(skill("research_verification"))
            register(skill("android_device_operator"))
        }
        val profiles = MotionProfileCatalog()
        val bindings = SkillMotionBindingRegistry()
        val provisioner = ProfessionalSkillMotionProvisioner(
            SkillMotionCompiler(),
            profiles,
            bindings
        )

        assertEquals(2, provisioner.provisionRegisteredSkills(skills).size)
        assertTrue(provisioner.provisionRegisteredSkills(skills).isEmpty())
        assertEquals(2, bindings.all().size)
        assertEquals(2, bindings.all().count { profiles.get(it.profileId) != null })
    }

    @Test fun emptySkillRegistryProducesNoAnimationProfiles() {
        val profiles = MotionProfileCatalog()
        val bindings = SkillMotionBindingRegistry()
        val created = ProfessionalSkillMotionProvisioner(
            SkillMotionCompiler(),
            profiles,
            bindings
        ).provisionRegisteredSkills(SkillRegistry())

        assertTrue(created.isEmpty())
        assertTrue(bindings.all().isEmpty())
    }
}
