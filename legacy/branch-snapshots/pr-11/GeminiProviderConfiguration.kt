package com.deadshot.ai.core.providers

import android.content.Context

object ReservedProviderSlots {
    const val GROQ = "groq"
    const val DEEPSEEK = "deepseek"
    val ids = listOf(GROQ, DEEPSEEK)
}

data class GeminiSlot(
    val id: String,
    val title: String,
    val skillGroup: String,
    val role: String
)

/** Five independent Gemini credential/provider slots. All cloud use is disabled by default. */
class GeminiProviderConfiguration(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("deadshot_gemini_slots_v1", Context.MODE_PRIVATE)
    val slots = listOf(
        GeminiSlot("gemini-01", "Gemini 01 · Main Brain", "main", "Conversation, command understanding and planning"),
        GeminiSlot("gemini-02", "Gemini 02 · Engineering", "engineering", "Coding, debugging and software engineering"),
        GeminiSlot("gemini-03", "Gemini 03 · Research", "research", "Research, analysis and document understanding"),
        GeminiSlot("gemini-04", "Gemini 04 · Multimedia", "multimedia", "Image, audio and multimedia understanding"),
        GeminiSlot("gemini-05", "Gemini 05 · Creator", "creator", "Writing, content and creative production")
    )
    fun isEnabled(id: String) = prefs.getBoolean(id + ".enabled", false)
    fun setEnabled(id: String, enabled: Boolean) { requireKnown(id); check(prefs.edit().putBoolean(id + ".enabled", enabled).commit()) }
    fun hasKey(id: String) = prefs.getBoolean(id + ".key-configured", false)
    fun setKeyConfigured(id: String, configured: Boolean) { requireKnown(id); check(prefs.edit().putBoolean(id + ".key-configured", configured).commit()) }
    fun allowPersonalData(id: String) = prefs.getBoolean(id + ".personal", false)
    fun setAllowPersonalData(id: String, allowed: Boolean) { requireKnown(id); check(prefs.edit().putBoolean(id + ".personal", allowed).commit()) }
    fun allowImageTransfer(id: String) = prefs.getBoolean(id + ".image", false)
    fun setAllowImageTransfer(id: String, allowed: Boolean) { requireKnown(id); check(prefs.edit().putBoolean(id + ".image", allowed).commit()) }
    fun dailyRequestLimit(id: String) = prefs.getInt(id + ".daily-limit", DEFAULT_DAILY_LIMIT).coerceIn(1, MAX_DAILY_LIMIT)
    fun setDailyRequestLimit(id: String, limit: Int) {
        requireKnown(id); require(limit in 1..MAX_DAILY_LIMIT)
        check(prefs.edit().putInt(id + ".daily-limit", limit).commit())
    }
    @Synchronized fun reserveDailyRequest(id: String): Boolean {
        requireKnown(id)
        val day = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString()
        val dayKey = id + ".usage-day"
        val countKey = id + ".usage-count"
        val count = if (prefs.getString(dayKey, "") == day) prefs.getInt(countKey, 0) else 0
        if (count >= dailyRequestLimit(id)) return false
        return prefs.edit().putString(dayKey, day).putInt(countKey, count + 1).commit()
    }
    fun snapshot(): List<GeminiSlotState> = slots.map { GeminiSlotState(it, isEnabled(it.id), hasKey(it.id), allowPersonalData(it.id), allowImageTransfer(it.id), dailyRequestLimit(it.id)) }
    companion object { private const val DEFAULT_DAILY_LIMIT = 50; private const val MAX_DAILY_LIMIT = 5_000 }
    private fun requireKnown(id: String) { require(slots.any { it.id == id }) { "Unknown Gemini slot." } }
}

data class GeminiSlotState(
    val slot: GeminiSlot,
    val enabled: Boolean,
    val keyConfigured: Boolean,
    val allowPersonalData: Boolean,
    val allowImageTransfer: Boolean,
    val dailyRequestLimit: Int
)
