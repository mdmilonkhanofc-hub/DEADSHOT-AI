package com.deadshot.ai.core.agent

import com.deadshot.ai.core.character.AssistantCharacterMode
import java.util.Locale

sealed interface OwnerAssistantCommand {
    data object ListAgents : OwnerAssistantCommand
    data object DismissActiveAgent : OwnerAssistantCommand
    data class ConveneBoard(val requestedMode: AgentBoardroomMode?, val topic: String) : OwnerAssistantCommand
    data class TalkToAgent(val agentId: String, val message: String) : OwnerAssistantCommand
}

data class OwnerAssistantCommandReply(
    val text: String,
    val source: String,
    val voiceCompleted: Boolean = false
)

/** Deterministic parser for owner roster, Board and named-Agent commands. */
object OwnerAssistantCommandParser {
    private val englishRoster = Regex(
        """(?iu)\b(?:list|show)\s+(?:my\s+)?agents?\b|\bwho\s+are\s+my\s+agents?\b|\bmy\s+agents?\s+list\b|\b(?:list|show)\s+(?:my\s+)?board\s+members?\b|\bwho\s+are\s+my\s+board\s+members?\b"""
    )
    private val bengaliRoster = Regex(
        """(?iu)(?:আমার\s+)?(?:কোন\s+কোন|সব)\s+(?:এজেন্ট|এজেন্টদের|বোর্ড\s*মেম্বার|বোর্ড\s*সদস্য|board\s*members?)(?:\s*(?:আছে|নাম|তালিকা|লিস্ট))?|(?:আমার\s+)?(?:এজেন্ট|এজেন্টদের|বোর্ড\s*মেম্বারদের|বোর্ড\s*সদস্যদের?|board\s*members?)\s+(?:নাম|তালিকা|লিস্ট)\s+(?:বলো|দেখাও|দাও)"""
    )
    private val boardPhrase = Regex(
        """(?iu)\b(?:(?:full|mixed|normal|dark)\s+)?board\s*(?:room\s*)?(?:meeting)?\b|\bboardroom\b|বোর্ড\s*মিটিং|বোর্ডরুম"""
    )
    private val dismissAgentPhrase = Regex(
        """(?iu)^\s*(?:dismiss|release|send\s+away)\s+(?:(?:the|my)\s+)?(?:(?:active|current|summoned)\s+)?agent\s*[.!?।]*$|^\s*(?:এজেন্টকে\s+বিদায়\s+দাও|এজেন্ট\s+বিদায়\s+করো|ডাকা\s+এজেন্টকে\s+সরাও)\s*[.!?।]*$"""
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
        if (dismissAgentPhrase.matches(clean)) return OwnerAssistantCommand.DismissActiveAgent
        if (englishRoster.containsMatchIn(clean) || bengaliRoster.containsMatchIn(clean)) {
            return OwnerAssistantCommand.ListAgents
        }
        if (boardPhrase.containsMatchIn(clean) &&
            (boardAction.containsMatchIn(clean) ||
                clean.equals("board meeting", ignoreCase = true) ||
                clean.equals("boardroom", ignoreCase = true) ||
                clean.equals("full board meeting", ignoreCase = true) ||
                clean.equals("mixed board meeting", ignoreCase = true) ||
                clean.equals("full board", ignoreCase = true) ||
                clean.equals("বোর্ড মিটিং", ignoreCase = true))
        ) {
            val mode = when {
                normalMode.containsMatchIn(clean) -> AgentBoardroomMode.NORMAL_ONLY
                darkMode.containsMatchIn(clean) -> AgentBoardroomMode.DARK_ONLY
                mixedMode.containsMatchIn(clean) ||
                    Regex("""(?iu)\bfull\b|\bcomplete\b|সবাই""").containsMatchIn(clean) ->
                    AgentBoardroomMode.MIXED
                else -> null
            }
            val topic = clean
                .replace(boardPhrase, " ")
                .replace(boardAction, " ")
                .replace(normalMode, " ")
                .replace(darkMode, " ")
                .replace(mixedMode, " ")
                .replace(Regex("""(?iu)\b(?:full|complete|entire|all|please|kindly|the|now|my|about|on|regarding|for|topic)\b"""), " ")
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
    @Suppress("UNUSED_PARAMETER") private val activeMode: () -> AssistantCharacterMode
) {
    val activeAgentId get() = conversations.activeAgentId
    val presenceStates get() = conversations.presenceStates
    val boardroomState get() = boardroom.state

    fun profile(agentId: String): PersonalAgentProfile? = directory.findAgent(agentId)
    fun allProfiles(): List<PersonalAgentProfile> = directory.allAgents()

    suspend fun dismissActiveAgent(): String? {
        val id = conversations.activeAgentId.value ?: return null
        val name = directory.findAgent(id)?.displayName ?: id
        conversations.beginDismiss()
        kotlinx.coroutines.delay(360L)
        conversations.dismiss()
        return name
    }

    fun hideBoardroomPanel() = boardroom.hideCompletedSession()
    fun stopBoardroom() = boardroom.stop()

    suspend fun summonAgent(agentId: String, speakReply: Boolean = false): OwnerAssistantCommandReply? =
        handle(agentId, speakBoardTurns = false, speakAgentReplies = speakReply)

    suspend fun handle(
        input: String,
        speakBoardTurns: Boolean,
        speakAgentReplies: Boolean = false
    ): OwnerAssistantCommandReply? {
        val profiles = directory.allAgents()
        return when (val command = OwnerAssistantCommandParser.parse(input, profiles)) {
            null -> {
                // A summoned Agent owns the active private conversation until dismissed
                // or another explicit command changes the active route.
                val activeId = conversations.activeAgentId.value
                if (activeId == null) null
                else talkToAgent(OwnerAssistantCommand.TalkToAgent(activeId, input), speakAgentReplies)
            }
            OwnerAssistantCommand.ListAgents ->
                OwnerAssistantCommandReply(renderRoster(profiles), "agent-roster")
            OwnerAssistantCommand.DismissActiveAgent -> {
                val dismissed = dismissActiveAgent()
                OwnerAssistantCommandReply(
                    dismissed?.let { "$it-কে বিদায় জানানো হয়েছে।" }
                        ?: "এখন কোনো Agent summoned অবস্থায় নেই।",
                    "agent-dismissed"
                )
            }
            is OwnerAssistantCommand.ConveneBoard ->
                OwnerAssistantCommandReply(conveneBoard(command, speakBoardTurns), "agent-boardroom-summary")
            is OwnerAssistantCommand.TalkToAgent -> talkToAgent(command, speakAgentReplies)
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
        // An unqualified Board Meeting means the complete six-seat Mixed Board.
        val mode = command.requestedMode ?: AgentBoardroomMode.MIXED
        conversations.dismiss()
        boardroom.hideCompletedSession()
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
            rounds = 2,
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
            boardroom.hideCompletedSession()
            conversations.summon(profile.id)
            return OwnerAssistantCommandReply(
                profile.displayName + " উপস্থিত। কী আলোচনা বা কাজ দেবেন?",
                "agent-ready"
            )
        }
        boardroom.hideCompletedSession()
        return try {
            val response = conversations.send(
                agentId = profile.id,
                ownerText = command.message,
                speakReply = speakAgentReply
            )
            OwnerAssistantCommandReply(
                text = profile.displayName + ": " + response.text,
                source = "agent-conversation",
                voiceCompleted = response.voiceCompleted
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
