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
    fun routesEnglishSixAgentMissionCommands() {
        val command = OwnerAssistantCommandParser.parse(
            "delegate to all six agents: audit marketplace adapters and remaining source gaps",
            profiles
        ) as OwnerAssistantCommand.DelegateSixAgents
        assertEquals("audit marketplace adapters and remaining source gaps", command.objective)
    }

    @Test
    fun routesBengaliSixAgentMissionCommands() {
        val command = OwnerAssistantCommandParser.parse(
            "ছয়টি এজেন্ট দিয়ে: লোকাল ব্রেন ও অফলাইন ভয়েসের বাকি কাজগুলো অডিট করো",
            profiles
        ) as OwnerAssistantCommand.DelegateSixAgents
        assertEquals("লোকাল ব্রেন ও অফলাইন ভয়েসের বাকি কাজগুলো অডিট করো", command.objective)
    }

    @Test
    fun incompleteSixAgentMissionCommandDoesNotStartAnEmptyMission() {
        assertNull(OwnerAssistantCommandParser.parse("delegate to all six agents", profiles))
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
}
