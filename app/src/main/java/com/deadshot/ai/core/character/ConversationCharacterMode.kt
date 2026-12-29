package com.deadshot.ai.core.character

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** The two owner-selectable conversation personas. Both retain identical authority. */
enum class AssistantCharacterMode(
    val characterId: String,
    val labelBn: String
) {
    NORMAL("normal", "Normal"),
    DARK("dark", "Dark");

    val confirmationBn: String
        get() = when (this) {
            NORMAL -> "Normal mode সক্রিয়। উত্তর হবে সহযোগী, পরিষ্কার ও ব্যাখ্যামূলক।"
            DARK -> "Dark mode সক্রিয়। উত্তর হবে সরাসরি, সমালোচনামূলক ও পাল্টা-যুক্তিনির্ভর।"
        }

    val personaDirective: String
        get() = when (this) {
            NORMAL -> "NORMAL COMMUNICATION STYLE: Be collaborative, explanatory, calm and clear. Help the owner understand options and trade-offs."
            DARK -> "DARK COMMUNICATION STYLE: Be direct, skeptical and analytical. Challenge weak assumptions, surface counterarguments, risks and failure cases. Do not be hostile or argumentative for its own sake."
        } + " This changes communication style only. It grants no additional tools, permissions, network access, data access or execution authority. Apply exactly the same privacy, safety, owner-approval and security policies in both modes."
}

/** Exact owner commands only; ordinary mentions of a character are not mode changes. */
object AssistantCharacterModeCommand {
    fun parse(input: String): AssistantCharacterMode? {
        var command = input.trim().lowercase(Locale.ROOT)
            .replace(Regex("[.!?。！؟।]+$"), "")
            .trim()
        command = command.removePrefix("deadshot ").removePrefix("ডেডশট ").trim()
        return when (command) {
            "dark", "dark mode", "switch to dark", "switch to dark mode",
            "activate dark mode", "use dark mode", "dark mode on",
            "ডার্ক", "ডার্ক মোড", "ডার্ক মোড চালু করো", "ডার্ক মোড চালু কর",
            "ডার্ক হও", "ডার্কে যাও", "ডার্ক চালু করো" -> AssistantCharacterMode.DARK

            "normal", "normal mode", "switch to normal", "switch to normal mode",
            "activate normal mode", "use normal mode", "normal mode on",
            "নরমাল", "নরমাল মোড", "নরমাল মোড চালু করো", "নরমাল মোড চালু কর",
            "স্বাভাবিক মোড", "সাধারণ মোড", "নরমাল হও", "স্বাভাবিক হও",
            "ডার্ক মোড বন্ধ করো", "ডার্ক বন্ধ করো" -> AssistantCharacterMode.NORMAL

            else -> null
        }
    }
}

/**
 * Persists the active persona for one conversation. The current product has a
 * single "default" chat; the key remains conversation-scoped for future threads.
 */
class ConversationCharacterModeStore(
    context: Context,
    conversationId: String = DEFAULT_CONVERSATION_ID
) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val preferenceKey: String

    private val mutableMode: MutableStateFlow<AssistantCharacterMode>

    val mode: StateFlow<AssistantCharacterMode>
        get() = mutableMode.asStateFlow()

    init {
        require(conversationId.matches(Regex("[A-Za-z0-9._-]{1,80}"))) {
            "Conversation ID is invalid."
        }
        preferenceKey = "conversation.$conversationId.character_mode"
        mutableMode = MutableStateFlow(
            preferences.getString(preferenceKey, AssistantCharacterMode.NORMAL.name)
                ?.let { saved -> AssistantCharacterMode.values().firstOrNull { it.name == saved } }
                ?: AssistantCharacterMode.NORMAL
        )
    }

    @Synchronized
    fun select(mode: AssistantCharacterMode): Boolean {
        val persisted = preferences.edit().putString(preferenceKey, mode.name).commit()
        if (persisted) mutableMode.value = mode
        return persisted
    }

    /** Returns null for normal chat text; recognized commands never reach task execution. */
    fun applyOwnerCommand(input: String): AssistantCharacterMode? {
        val requested = AssistantCharacterModeCommand.parse(input) ?: return null
        check(select(requested)) { "The selected conversation mode could not be saved." }
        return requested
    }

    fun personaDirective(): String = mode.value.personaDirective

    companion object {
        const val DEFAULT_CONVERSATION_ID = "default"
        private const val PREFERENCES_NAME = "deadshot_conversation_character_modes_v1"
    }
}
