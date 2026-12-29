package com.deadshot.ai.core.character

/** Durable persistence boundary for the validated local Debate session ledger. */
interface DebateSessionPersistence {
    fun loadAll(): List<DebateSession>
    fun saveAll(sessions: List<DebateSession>)
}
