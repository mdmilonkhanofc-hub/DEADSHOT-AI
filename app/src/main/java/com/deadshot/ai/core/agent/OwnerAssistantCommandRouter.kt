package com.deadshot.ai.core.agent

import com.deadshot.ai.core.character.AssistantCharacterMode
import com.deadshot.ai.core.mission.MissionRuntime
import com.deadshot.ai.core.agent.AgentMissionExecution
import java.util.Locale

sealed interface OwnerAssistantCommand {
    data object ListAgents : OwnerAssistantCommand
    data class ConveneBoard(val requestedMode: AgentBoardroomMode?, val topic: String) : OwnerAssistantCommand
    data class TalkToAgent(val agentId: String, val message: String) : OwnerAssistantCommand
    data class DelegateSixAgents(val objective: String) : OwnerAssistantCommand
}

data class OwnerAssistantCommandReply(
    val text: String,
    val source: String,
    val voiceCompleted: Boolean = false,
    val agentId: String? = null,
    val voiceReason: String? = null
)

/** Deterministic parser for owner roster, Board and named-Agent commands. */
object OwnerAssistantCommandParser {
    private val sixAgentMissionPhrase = Regex(
        """(?iu)^\\s*(?:delegate\\s+to\\s+all\\s+six\\s+agents|coordinate\\s+all\\s+six\\s+agents|run\\s+all\\s+six\\s+agents|six[- ]agent\\s+mission|ছয়\\s+এজেন্ট\\s+দিয়ে|ছয়\\s+এজেন্ট\\s+দিয়ে|ছয়টি\\s+এজেন্ট\\s+দিয়ে|ছয়টি\\s+এজেন্ট\\s+দিয়ে)\\s*(?:[:,-]\\s*)?(.+)$"""
    )
    private val englishRoster = Regex(
        """(?iu)\b(?:list|show)\s+(?:my\s+)?agents?\b|\bwho\s+are\s+my\s+agents?\b|\bmy\s+agents?\s+list\b|\b(?:list|show)\s+(?:my\s+)?board\s+members?\b|\bwho\s+are\s+my\s+board\s+members?\b"""
    )
    private val bengaliRoster = Regex(
        """(?iu)(?:আমার\s+)?(?:কোন\s+কোন|সব)\s+(?:এজেন্ট|এজেন্টদের|বোর্ড\s*মেম্বার|বোর্ড\s*সদস্য|board\s*members?)(?:\s*(?:আছে|নাম|তালিকা|লিস্ট))?|(?:আমার\s+)?(?:এজেন্ট|এজেন্টদের|বোর্ড\s*মেম্বারদের|বোর্ড\s*সদস্যদের?|board\s*members?)\s+(?:নাম|তালিকা|লিস্ট)\s+(?:বলো|দেখাও|দাও)"""
    )
    private val boardPhrase = Regex(
        """(?iu)\bboard\s*(?:room\s*)?meeting\b|\bboardroom\b|বোর্ড\s*মিটিং|বোর্ডরুম"""
    )
    private val boardAction = Regex(
        """(?iu)\b(?:call|start|convene|summon|hold|open|launch)\b|ডাকো|ডেকে\s+নাও|শুরু\s+করো|আহ্বান\s+করো|বসাও|খোলো|খুলে\s+দাও|চালু\s+করো"""
    )
    private val normalMode = Regex("""(?iu)\bnormal\b|নরমাল|স্বাভাবিক""")
    private val darkMode = Regex("""(?iu)\bdark\b|ডার্ক""")
    private val mixedMode = Regex("""(?iu)\bmixed\b|\bboth\b|দুই\s+দল|দুটো\s+বোর্ড|মিশ্র""")
    private val localizedNames = mapOf(
        "nexa" to listOf("নেক্সা"),
        "muse" to listOf("মিউজ"),
        "pulse" to listOf("পালস"),
        "forge" to listOf("ফোর্জ", "ফর্জ"),
        "phantom" to listOf("ফ্যান্টম"),
        "atlas" to listOf("অ্যাটলাস", "এটলাস")
    )
    private val shortNames = mapOf(
        "nexa" to listOf("N1"), "muse" to listOf("N2"), "pulse" to listOf("N3"),
        "forge" to listOf("D1"), "phantom" to listOf("D2"), "atlas" to listOf("D3")
    )

    fun parse(input: String, profiles: List<PersonalAgentProfile>): OwnerAssistantCommand? {
        val clean = input.trim()
        if (clean.isBlank()) return null
        if (englishRoster.containsMatchIn(clean) || bengaliRoster.containsMatchIn(clean)) {
            return OwnerAssistantCommand.ListAgents
        }
        sixAgentMissionPhrase.matchEntire(clean)?.let { match ->
            val objective = match.groupValues[1].trim()
            if (objective.isNotBlank()) return OwnerAssistantCommand.DelegateSixAgents(objective)
        }
        if (boardPhrase.containsMatchIn(clean) &&
            (boardAction.containsMatchIn(clean) ||
                clean.equals("board meeting", ignoreCase = true) ||
                clean.equals("boardroom", ignoreCase = true) ||
                clean.equals("বোর্ড মিটিং", ignoreCase = true))
        ) {
            val mode = when {
                normalMode.containsMatchIn(clean) -> AgentBoardroomMode.NORMAL_ONLY
                darkMode.containsMatchIn(clean) -> AgentBoardroomMode.DARK_ONLY
                mixedMode.containsMatchIn(clean) -> AgentBoardroomMode.MIXED
                else -> null
            }
            val topic = clean
                .replace(boardPhrase, " ")
                .replace(boardAction, " ")
                .replace(normalMode, " ")
                .replace(darkMode, " ")
                .replace(mixedMode, " ")
                .replace(Regex("""(?iu)\b(?:please|kindly|the|now|my|about|on|regarding|for|topic)\b"""), " ")
                .replace(Regex("""(?u)(?:দয়া\s+করে|দয়া\s+করে|এখন|নিয়ে|নিয়ে|বিষয়ে|বিষয়ে|টপিক)"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim(' ', ',', ':', ';', '-', '—', '.', '!', '?', '।')
                .ifBlank { DEFAULT_BOARD_TOPIC }
            return OwnerAssistantCommand.ConveneBoard(mode, topic)
        }

        for (profile in profiles.sortedByDescending { it.displayName.length }) {
            val aliases = buildList {
                add(profile.displayName)
                add(profile.id)
                addAll(localizedNames[profile.id.lowercase(Locale.ROOT)].orEmpty())
                addAll(shortNames[profile.id.lowercase(Locale.ROOT)].orEmpty())
            }.distinct()
            for (alias in aliases) {
                val prefix = Regex(
                    """(?iu)^\s*(?:(?:please|kindly)\s+)?(?:(?:call|ask|talk\s+to|message|contact|invoke|ডাকো|ডেকে\s+নাও)\s+)?${Regex.escape(alias)}(?:-?কে)?(?:\s*[,ঃ:—-]\s*|\s+|$)(.*)$"""
                )
                val match = prefix.matchEntire(clean) ?: continue
                val message = match.groupValues[1]
                    .replace(
                        Regex("""(?iu)^\s*(?:কে\s*)?(?:ডাকো|ডেকে\s+নাও|বলো|কথা\s+বলো|কথা\s+বলতে\s+চাই|কল\s+করো)\s*"""),
                        ""
                    )
                    .replace(Regex("""(?iu)^\s*(?:to|that)\s+"""), "")
                    .trim()
                return OwnerAssistantCommand.TalkToAgent(profile.id, message)
            }
        }
        return null
    }

    private const val DEFAULT_BOARD_TOPIC = "সাধারণ প্রকল্প ও কাজের অগ্রগতি পর্যালোচনা"
}

/**
 * Shared dispatcher for text and offline voice transcripts. Full Board discussion
 * is retained in encrypted Boardroom history; Chat receives only the final summary.
 */
class OwnerAssistantCommandRouter(
    private val directory: PersonalAgentCatalog.Directory,
    private val conversations: PersonalAgentConversationRuntime,
    private val boardroom: PersonalAgentBoardroomRuntime,
    private val activeMode: () -> AssistantCharacterMode,
    private val missionRuntime: MissionRuntime? = null
) {
    suspend fun handle(
        input: String,
        speakBoardTurns: Boolean,
        speakAgentReplies: Boolean = false
    ): OwnerAssistantCommandReply? {
        val profiles = directory.allAgents()
        return when (val command = OwnerAssistantCommandParser.parse(input, profiles)) {
            null -> null
            OwnerAssistantCommand.ListAgents ->
                OwnerAssistantCommandReply(renderRoster(profiles), "agent-roster")
            is OwnerAssistantCommand.ConveneBoard ->
                OwnerAssistantCommandReply(conveneBoard(command, speakBoardTurns), "agent-boardroom-summary")
            is OwnerAssistantCommand.TalkToAgent -> talkToAgent(command, speakAgentReplies)
            is OwnerAssistantCommand.DelegateSixAgents -> delegateSixAgents(command)
        }
    }

    private suspend fun delegateSixAgents(
        command: OwnerAssistantCommand.DelegateSixAgents
    ): OwnerAssistantCommandReply {
        val runtime = missionRuntime
            ?: return OwnerAssistantCommandReply(
                "Six-Agent Mission runtime configured নয়; কোনো delegation শুরু হয়নি।",
                "six-agent-mission-unavailable"
            )
        return try {
            val plan = SixAgentMissionPlanFactory.create(
                objective = command.objective,
                profiles = directory.allAgents()
            )
            val execution = runtime.executeAgentDelegation(plan)
            val report = execution.delegation
            val labels = report.results.joinToString("\\n") { result ->
                val name = directory.findAgent(result.agentId.orEmpty())?.displayName ?: result.agentId ?: result.roleId
                val state = when {
                    result.status == AgentExecutionStatus.SUCCEEDED && result.verificationReceipt != null -> "VERIFIED"
                    result.status == AgentExecutionStatus.SUCCEEDED_UNVERIFIED -> "UNVERIFIED"
                    else -> result.status.name
                }
                name + ": " + state
            }
            val status = if (report.isFullyVerified && execution.mission.state.name == "COMPLETED") {
                "SIX-AGENT MISSION VERIFIED"
            } else {
                "SIX-AGENT MISSION PARTIAL / BLOCKED"
            }
            OwnerAssistantCommandReply(
                text = buildString {
                    appendLine(status)
                    appendLine("Mission ID: " + execution.mission.missionId)
                    appendLine("Dependency waves: " + report.dependencyWaves)
                    appendLine("Verified Agents: " + report.verifiedTaskIds.size + "/6")
                    appendLine("Blocked tasks: " + report.blockedTaskIds.size)
                    appendLine(labels)
                    appendLine()
                    appendLine("Mission state: " + execution.mission.state.name)
                    appendLine("A successful discussion is not an external-action approval; this mission ran with network and action permissions disabled.")
                    if (report.conflicts.isNotEmpty()) appendLine("Conflicting claims require owner review: " + report.conflicts.size)
                    if (report.unresolvedEvidence.isNotEmpty()) appendLine("Unresolved evidence claims: " + report.unresolvedEvidence.size)
                }.trim(),
                source = "six-agent-mission"
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            OwnerAssistantCommandReply(
                "Six-Agent mission শুরু করা যায়নি: " + (failure.message ?: failure.javaClass.simpleName).take(220),
                "six-agent-mission-error"
            )
        }
    }

    private fun renderRoster(profiles: List<PersonalAgentProfile>): String = buildString {
        appendLine("বর্তমানে " + profiles.size + " জন registered Personal Agent আছে।")
        for (mode in listOf(PersonalAgentMode.NORMAL, PersonalAgentMode.DARK)) {
            appendLine()
            appendLine(if (mode == PersonalAgentMode.NORMAL) "Normal Agents:" else "Dark Agents:")
            profiles.filter { it.mode == mode }.forEach { profile ->
                val seat = when (profile.id) {
                    "nexa" -> "N1"
                    "muse" -> "N2"
                    "pulse" -> "N3"
                    "forge" -> "D1"
                    "phantom" -> "D2"
                    "atlas" -> "D3"
                    else -> "Dynamic"
                }
                appendLine("• " + profile.displayName + " (" + seat + ") — " + profile.domain)
            }
        }
    }.trim()

    private suspend fun conveneBoard(
        command: OwnerAssistantCommand.ConveneBoard,
        speakBoardTurns: Boolean
    ): String {
        val mode = command.requestedMode ?: when (activeMode()) {
            AssistantCharacterMode.NORMAL -> AgentBoardroomMode.NORMAL_ONLY
            AssistantCharacterMode.DARK -> AgentBoardroomMode.DARK_ONLY
        }
        val requiredAgentMode = when (mode) {
            AgentBoardroomMode.NORMAL_ONLY -> PersonalAgentMode.NORMAL
            AgentBoardroomMode.DARK_ONLY -> PersonalAgentMode.DARK
            AgentBoardroomMode.MIXED -> null
        }
        // The canonical Board has six fixed seats. Dynamic Agents remain callable
        // individually but are not silently added to a Board roster.
        val participants = PersonalAgentCatalog.all
            .filter { requiredAgentMode == null || it.mode == requiredAgentMode }
        val participantIds = AgentBoardroomRosterPolicy.defaultParticipantIds(mode, participants)
        val session = boardroom.convene(
            topic = command.topic,
            participantIds = participantIds,
            mode = mode,
            rounds = 1,
            speakTurns = speakBoardTurns
        )
        val teamName = when (mode) {
            AgentBoardroomMode.NORMAL_ONLY -> "Normal Board"
            AgentBoardroomMode.DARK_ONLY -> "Dark Board"
            AgentBoardroomMode.MIXED -> "Mixed Board"
        }
        return when (session.status) {
            AgentBoardroomStatus.COMPLETED -> buildString {
                appendLine("$teamName meeting সম্পন্ন হয়েছে।")
                appendLine("অংশগ্রহণকারী: " + session.turns.map { it.agentName }.distinct().joinToString(", "))
                session.chairpersonSummary?.takeIf { it.isNotBlank() }?.let {
                    appendLine()
                    append(it)
                }
            }.trim()
            AgentBoardroomStatus.STOPPED ->
                "$teamName meeting থামানো হয়েছে। সম্পন্ন আলোচনার সংখ্যা: " +
                    session.turns.size + "।"
            AgentBoardroomStatus.FAILED ->
                "$teamName meeting সম্পন্ন হয়নি। কারণ: " + (session.error ?: "অজানা ত্রুটি")
            else -> "$teamName meeting প্রত্যাশিত completed state-এ পৌঁছায়নি: " + session.status.name + "।"
        }
    }

    private suspend fun talkToAgent(
        command: OwnerAssistantCommand.TalkToAgent,
        speakAgentReply: Boolean
    ): OwnerAssistantCommandReply {
        val profile = directory.findAgent(command.agentId)
            ?: return OwnerAssistantCommandReply("এই Agent এখন registered বা active নেই।", "agent-not-found")
        if (command.message.isBlank()) {
            return OwnerAssistantCommandReply(
                profile.displayName + " প্রস্তুত। কী কাজ বা প্রশ্ন দেবেন?",
                "agent-ready"
            )
        }
        return try {
            val response = conversations.send(
                agentId = profile.id,
                ownerText = command.message,
                speakReply = speakAgentReply
            )
            OwnerAssistantCommandReply(
                text = profile.displayName + ": " + response.text,
                source = "agent-conversation",
                voiceCompleted = response.voiceCompleted,
                agentId = profile.id,
                voiceReason = response.voiceReason
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            OwnerAssistantCommandReply(
                profile.displayName + " উত্তর দিতে পারেনি: " +
                    (failure.message ?: failure.javaClass.simpleName),
                "agent-conversation-error"
            )
        }
    }
}
