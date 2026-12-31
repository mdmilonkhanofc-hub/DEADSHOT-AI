package com.deadshot.ai.core.agent

import android.content.Context
import com.deadshot.ai.core.security.EncryptedRegistryDocumentStore
import org.json.JSONArray
import org.json.JSONObject

/** Encrypted, atomic persistence for full Boardroom discussions and final minutes. */
class EncryptedPersonalAgentBoardroomStore(context: Context) : PersonalAgentBoardroomPersistence {
    private val store = EncryptedRegistryDocumentStore(
        context = context.applicationContext,
        fileName = "personal-boardroom.v1.json.enc",
        keyAlias = "deadshot.personal-boardroom.v1"
    )

    override fun loadAll(): List<AgentBoardroomSession> = synchronized(lock) {
        val document = store.read()
        buildList {
            for (index in 0 until document.length()) add(decode(document.getJSONObject(index)))
        }
    }

    override fun saveAll(sessions: List<AgentBoardroomSession>) = synchronized(lock) {
        val document = JSONArray()
        sessions.forEach { document.put(encode(it)) }
        store.write(document)
    }

    private fun encode(session: AgentBoardroomSession): JSONObject = JSONObject()
        .put("id", session.id)
        .put("topic", session.topic)
        .put("participantIds", JSONArray(session.participantIds))
        .put("mode", session.mode.name)
        .put("roundsRequested", session.roundsRequested)
        .put("activeAgentId", session.activeAgentId)
        .put("activeAgentState", session.activeAgentState?.name)
        .put("turns", JSONArray().apply {
            session.turns.forEach { turn ->
                put(
                    JSONObject()
                        .put("index", turn.index)
                        .put("round", turn.round)
                        .put("agentId", turn.agentId)
                        .put("agentName", turn.agentName)
                        .put("statement", turn.statement)
                        .put("voiceCharacterId", turn.voiceCharacterId)
                        .put("voiceStarted", turn.voiceStarted)
                )
            }
        })
        .put("chairpersonSummary", session.chairpersonSummary)
        .put("status", session.status.name)
        .put("error", session.error)

    private fun decode(value: JSONObject): AgentBoardroomSession {
        val participants = value.getJSONArray("participantIds")
        val turnsJson = value.getJSONArray("turns")
        val turns = buildList {
            for (index in 0 until turnsJson.length()) {
                val turn = turnsJson.getJSONObject(index)
                add(
                    AgentBoardroomTurn(
                        index = turn.getInt("index"),
                        round = turn.getInt("round"),
                        agentId = turn.getString("agentId"),
                        agentName = turn.getString("agentName"),
                        statement = turn.getString("statement"),
                        voiceCharacterId = turn.getString("voiceCharacterId"),
                        voiceStarted = turn.getBoolean("voiceStarted")
                    )
                )
            }
        }
        return AgentBoardroomSession(
            id = value.getString("id"),
            topic = value.getString("topic"),
            participantIds = buildList {
                for (index in 0 until participants.length()) add(participants.getString(index))
            },
            mode = AgentBoardroomMode.valueOf(value.getString("mode")),
            roundsRequested = value.getInt("roundsRequested"),
            activeAgentId = value.optionalString("activeAgentId"),
            activeAgentState = value.optionalString("activeAgentState")?.let(AgentPresenceState::valueOf),
            turns = turns,
            chairpersonSummary = value.optionalString("chairpersonSummary"),
            status = AgentBoardroomStatus.valueOf(value.getString("status")),
            error = value.optionalString("error")
        )
    }

    private fun JSONObject.optionalString(name: String): String? =
        if (isNull(name)) null else getString(name)

    private companion object {
        val lock = Any()
    }
}
