package com.deadshot.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalAgentIntelligenceTest {
    @Test
    fun ordinaryGreetingAndQuestionsStayOnDirectConversationPath() {
        assertEquals(AgentRequestIntent.CONVERSATION, PersonalAgentRequestClassifier.classify("hi"))
        assertEquals(AgentRequestIntent.CONVERSATION, PersonalAgentRequestClassifier.classify("hello"))
        assertEquals(AgentRequestIntent.CONVERSATION, PersonalAgentRequestClassifier.classify("কেমন আছো?"))
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("What is the latest Android security update?"))
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("আজকের খবর কী?"))
    }

    @Test fun ordinaryQuestionsStayInDirectConversation() {
        assertEquals(AgentRequestIntent.CONVERSATION, PersonalAgentRequestClassifier.classify("What can you do?"))
        assertEquals(AgentRequestIntent.CONVERSATION, PersonalAgentRequestClassifier.classify("তুমি কী কী করতে পারো?"))
        assertEquals(AgentRequestIntent.CONVERSATION, PersonalAgentRequestClassifier.classify("কীভাবে একটা Android app তৈরি করব?"))
        assertEquals(AgentRequestIntent.CONVERSATION, PersonalAgentRequestClassifier.classify("তুমি কী করতে পারো?"))
        assertEquals(AgentRequestIntent.CONVERSATION, PersonalAgentRequestClassifier.classify("Can you explain what an API is?"))
        assertEquals(AgentRequestIntent.CONVERSATION, PersonalAgentRequestClassifier.classify("Explain the difference between an API and an SDK."))
    }

    @Test fun clearActionRequestsEnterTheSkillPlanner() {
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("Create an Android app for my notes."))
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("Make a private task planner."))
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("একটা logo বানাও।"))
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("আমার জন্য একটা প্ল্যান তৈরি করে দাও।"))
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("আমার জন্য একটা নোট তৈরি করে দাও।"))
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("তুমি কি আমার জন্য একটা অ্যাপ তৈরি করে দিতে পারবে?"))
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("Can you create an app for me?"))
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("Could you please build this tool?"))
        assertEquals(AgentRequestIntent.EXECUTION, PersonalAgentRequestClassifier.classify("এই কোডটা পরীক্ষা করো।"))
    }

    @Test fun promptsExposeRealRoleAndExecutableSkillBoundaries() {
        val profile = PersonalAgentCatalog.find("forge")!!
        val prompt = PersonalAgentPromptComposer.execution(
            profile = profile,
            availableSkillIds = setOf("github_repository"),
            ownerMessage = "Review this repository"
        )
        assertTrue(prompt.contains("FORGE"))
        assertTrue(prompt.contains("github_repository"))
        assertTrue(prompt.contains("NOT_CONNECTED:"))
        assertFalse(prompt.contains("NO_REGISTERED_BACKEND"))
        assertTrue(prompt.contains("Sentinel"))
        assertTrue(prompt.contains("owner approval"))
        assertFalse(prompt.contains("NO_REGISTERED_BACKEND:EXECUTABLE"))
    }

    @Test fun executableTaskPromptsCannotAcceptPrivateConversationMemory() {
        val profile = PersonalAgentCatalog.find("forge")!!
        val prompt = PersonalAgentPromptComposer.execution(
            profile = profile,
            availableSkillIds = setOf("github_repository"),
            ownerMessage = "Review this repository"
        )
        assertFalse(prompt.contains("Earlier private owner context"))
        assertFalse(prompt.contains("RECENT PRIVATE CONTEXT"))
        assertTrue(prompt.contains("Sentinel"))
    }

    @Test fun allRolePromptsIncludeTheAdvancedExecutionAndVerificationDoctrine() {
        PersonalAgentCatalog.all.forEach { profile ->
            val prompt = PersonalAgentPromptComposer.conversation(
                profile = profile,
                availableSkillIds = emptySet(),
                priorContext = "",
                ownerMessage = "তোমার কাজের পদ্ধতি কী?"
            )
            assertTrue(prompt.contains("ADVANCED REASONING LOOP"))
            assertTrue(prompt.contains("independent host evidence"))
            assertTrue(prompt.contains("never simulate progress", ignoreCase = true))
            assertTrue(prompt.contains("Main Brain is a shared inference/governance service"))
            assertTrue(prompt.contains(profile.displayName))
            assertTrue(prompt.contains(profile.domain))
        }
    }

    @Test fun darkRolePromptsCannotClaimUnregisteredInheritedCapabilities() {
        val phantom = PersonalAgentCatalog.find("phantom")!!
        val prompt = PersonalAgentPromptComposer.execution(
            profile = phantom,
            availableSkillIds = setOf("research_verification"),
            ownerMessage = "Review this authorized security scope"
        )
        assertTrue(prompt.contains("research_verification"))
        assertTrue(prompt.contains("NOT_CONNECTED:"))
        assertFalse(prompt.contains("NO_REGISTERED_BACKEND"))
        assertTrue(prompt.contains("never invoke an unregistered tool"))
        assertTrue(prompt.contains("owner approval"))
    }

    @Test fun allCoreAgentsHaveUniqueMaleCharacterAndAnimationManifests() {
        assertEquals(6, PersonalAgentCatalog.all.size)
        assertTrue(PersonalAgentCatalog.all.all { it.genderPresentation == AgentGenderPresentation.MALE })
        assertEquals(6, PersonalAgentCatalog.all.map { it.characterIdentityId }.distinct().size)
        assertEquals(6, PersonalAgentCatalog.all.map { it.animationProfileId }.distinct().size)
        assertEquals(6, PersonalAgentCatalog.all.map { it.voiceCharacterId }.distinct().size)
    }
}
