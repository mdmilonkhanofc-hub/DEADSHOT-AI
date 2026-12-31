package com.deadshot.ai.core.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalAgentBackendCoverageTest {
    @Test fun connectorCapabilitiesHaveRealDomainScopedMcpEngines() {
        assertEquals(15, PersonalAgentSkillProfiles.connectorBindings.size)
        PersonalAgentSkillProfiles.connectorBindings.forEach { binding ->
            assertEquals(
                SkillReadiness.ENGINE_REQUIRES_CONNECTOR_SETUP,
                ProfessionalSkillReadinessPolicy.apply(binding.profile).readiness
            )
            assertTrue(binding.profile.requiredEngines.containsAll(
                listOf("mcp_streamable_http_transport", "owner_approved_tool_allowlist", "domain_tool_name_policy")
            ))
            assertTrue(binding.profile.qualityGates.any { it.id == "tool_allowlist" })
            assertTrue(binding.profile.qualityGates.any { it.id == "approval" })
            assertTrue(binding.allows(binding.representativeToolName))
            assertFalse(binding.allows("unrelated_untrusted_operation"))
        }
    }

    @Test fun connectorCapabilitiesHaveExplicitApprovalBoundaries() {
        val forced = PersonalAgentSkillProfiles.connectorBindings
            .filter { it.requiresOwnerApproval }
            .map { it.profile.id }
            .toSet()
        assertTrue(forced.containsAll(setOf(
            "personal_communications_planner",
            "personal_file_operations_planner",
            "social_account_operations_planner",
            "social_publishing_planner",
            "social_community_management_planner",
            "full_stack_engineering_planner",
            "android_application_engineering_planner",
            "web_backend_engineering_planner",
            "software_testing_planner",
            "devops_delivery_planner",
            "authorized_security_testing_planner",
            "network_security_assessment_planner",
            "wordpress_cms_backend"
        )))
        assertFalse(PersonalAgentSkillProfiles.connectorBindings
            .first { it.profile.id == "social_audience_insights_planner" }.requiresOwnerApproval)
        assertFalse(PersonalAgentSkillProfiles.connectorBindings
            .first { it.profile.id == "social_trend_monitoring_planner" }.requiresOwnerApproval)
    }

    @Test fun wordPressCmsIsBackendOnlyDomainScopedAndApprovalGated() {
        val binding = PersonalAgentSkillProfiles.connectorBindings
            .single { it.profile.id == "wordpress_cms_backend" }
        assertTrue(binding.allows("wordpress_posts_list"))
        assertTrue(binding.allows("wp_pages_update"))
        assertFalse(binding.allows("github_repository_commit"))
        assertFalse(binding.allows("send_sms"))
        assertTrue(binding.requiresOwnerApproval)
        assertEquals(
            SkillReadiness.ENGINE_REQUIRES_CONNECTOR_SETUP,
            ProfessionalSkillReadinessPolicy.apply(binding.profile).readiness
        )
    }

    @Test fun scheduleAndDataAnalysisProfilesDeclareTheirNativeEngines() {
        val schedule = ProfessionalSkillCatalog.find("personal_schedule_engine")
        val data = ProfessionalSkillCatalog.find("advanced_data_analysis_engine")
        assertNotNull(schedule)
        assertNotNull(data)
        assertEquals(
            SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED,
            ProfessionalSkillReadinessPolicy.apply(schedule!!).readiness
        )
        assertEquals(
            SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED,
            ProfessionalSkillReadinessPolicy.apply(data!!).readiness
        )
        assertTrue(schedule.requiredEngines.contains("workmanager_owner_scheduler"))
        assertTrue(data.requiredEngines.contains("local_statistics_engine"))
    }

    @Test fun onlyCreativeAuthoringRemainsModelAssistedTextOnly() {
        assertEquals(
            setOf("documentary_story_architect", "documentary_scriptwriter", "cinematic_storyboard_director"),
            ProfessionalSkillReadinessPolicy.modelAssistedTextOnlyIds
        )
        val cards = com.deadshot.ai.core.agent.PersonalAgentCatalog.all
            .flatMap { it.skillGroups }.flatMap { it.skills }
        assertEquals(51, cards.size)
        cards.forEach { card ->
            val id = card.backendSkillId
            assertFalse("Missing backend for " + card.id, id.isNullOrBlank())
            assertNotNull("Missing profile for " + card.id, ProfessionalSkillCatalog.find(id!!))
        }
    }
}
