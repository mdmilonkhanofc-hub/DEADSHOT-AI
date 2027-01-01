package com.deadshot.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerAssistantCommandParserTest {
    private val profiles = PersonalAgentCatalog.all

    @Test
    fun parsesBengaliAndEnglishAgentRosterCommands() {
        assertTrue(
            OwnerAssistantCommandParser.parse("আমার কোন কোন এজেন্ট আছে", profiles) is
                OwnerAssistantCommand.ListAgents
        )
        assertTrue(
            OwnerAssistantCommandParser.parse("Show my agents", profiles) is
                OwnerAssistantCommand.ListAgents
        )
        assertTrue(
            OwnerAssistantCommandParser.parse("list my board members", profiles) is
                OwnerAssistantCommand.ListAgents
        )
        assertTrue(
            OwnerAssistantCommandParser.parse("আমার বোর্ড মেম্বারদের নাম বলো", profiles) is
                OwnerAssistantCommand.ListAgents
        )
    }

    @Test
    fun parsesNormalAndDarkBoardMeetingCommandsAndTopics() {
        val normal = OwnerAssistantCommandParser.parse(
            "Normal Board Meeting ডাকো DEADSHOT AI-র response speed নিয়ে",
            profiles
        ) as OwnerAssistantCommand.ConveneBoard
        assertEquals(AgentBoardroomMode.NORMAL_ONLY, normal.requestedMode)
        assertEquals("DEADSHOT AI-র response speed", normal.topic)

        val dark = OwnerAssistantCommandParser.parse(
            "Dark Board Meeting call about security and failure analysis",
            profiles
        ) as OwnerAssistantCommand.ConveneBoard
        assertEquals(AgentBoardroomMode.DARK_ONLY, dark.requestedMode)
        assertEquals("security and failure analysis", dark.topic)
    }

    @Test
    fun explicitOpenBoardroomCommandsInvokeBackendMeetingInsteadOfOpeningAWorkspace() {
        val english = OwnerAssistantCommandParser.parse("Open Boardroom", profiles)
            as OwnerAssistantCommand.ConveneBoard
        assertTrue(english.topic.isNotBlank())

        val bengali = OwnerAssistantCommandParser.parse("বোর্ড মিটিং খুলে দাও", profiles)
            as OwnerAssistantCommand.ConveneBoard
        assertTrue(bengali.topic.isNotBlank())
    }

    @Test
    fun defaultsBoardTopicWhenOwnerOnlyRequestsMeeting() {
        val command = OwnerAssistantCommandParser.parse("বোর্ড মিটিং ডাকো", profiles)
            as OwnerAssistantCommand.ConveneBoard
        assertNull(command.requestedMode)
        assertTrue(command.topic.isNotBlank())
    }

    @Test
    fun routesNamedAgentsByDisplayNameAndBengaliAlias() {
        val nexa = OwnerAssistantCommandParser.parse(
            "NEXA, আমার জন্য একটি reminder তৈরি করো",
            profiles
        ) as OwnerAssistantCommand.TalkToAgent
        assertEquals("nexa", nexa.agentId)
        assertEquals("আমার জন্য একটি reminder তৈরি করো", nexa.message)

        val forge = OwnerAssistantCommandParser.parse("ফোর্জকে ডাকো", profiles)
            as OwnerAssistantCommand.TalkToAgent
        assertEquals("forge", forge.agentId)
        assertEquals("", forge.message)
    }

    @Test
    fun resolvesDynamicallyRegisteredAgentsWithoutHardcodedProfiles() {
        val dynamic = PersonalAgentCatalog.find("forge")!!.copy(
            id = "qa-scout",
            displayName = "QA Scout"
        )
        val command = OwnerAssistantCommandParser.parse(
            "Ask QA Scout to review this test failure",
            profiles + dynamic
        ) as OwnerAssistantCommand.TalkToAgent
        assertEquals("qa-scout", command.agentId)
        assertEquals("review this test failure", command.message)
    }

    @Test
    fun doesNotTreatAnAgentMentionInsideAnOrdinarySentenceAsACall() {
        assertNull(
            OwnerAssistantCommandParser.parse(
                "আমি NEXA সম্পর্কে জানতে চাই",
                profiles
            )
        )
    }

    @Test
    fun fullBoardMeetingDefaultsToMixedAndUsesAllSixSeats() {
        val full = OwnerAssistantCommandParser.parse("Full Board Meeting ডাকো", profiles)
            as OwnerAssistantCommand.ConveneBoard
        assertEquals(AgentBoardroomMode.MIXED, full.requestedMode)
        assertEquals(6, AgentBoardroomRosterPolicy.defaultParticipantIds(AgentBoardroomMode.MIXED, profiles).size)
    }

    @Test
    fun completeBoardMeetingAlsoDefaultsToMixed() {
        val complete = OwnerAssistantCommandParser.parse("Complete Board Meeting ডাকো", profiles)
            as OwnerAssistantCommand.ConveneBoard
        assertEquals(AgentBoardroomMode.MIXED, complete.requestedMode)
    }

    @Test
    fun parsesDismissActiveAgentCommand() {
        assertTrue(OwnerAssistantCommandParser.parse("Dismiss Active Agent", profiles) is
            OwnerAssistantCommand.DismissActiveAgent)
        assertTrue(OwnerAssistantCommandParser.parse("এজেন্টকে বিদায় দাও", profiles) is
            OwnerAssistantCommand.DismissActiveAgent)
    }
}
