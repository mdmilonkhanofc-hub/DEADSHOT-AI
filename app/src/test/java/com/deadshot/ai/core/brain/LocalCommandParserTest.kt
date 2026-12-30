package com.deadshot.ai.core.brain

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalCommandParserTest {
    private val parser = LocalCommandParser()

    @Test
    fun parsesBanglaNoteCommand() {
        assertEquals(
            LocalCommand.CreateNote("আগামীকাল বিদ্যুৎ বিল দিতে হবে"),
            parser.parse("নোট তৈরি করো: আগামীকাল বিদ্যুৎ বিল দিতে হবে")
        )
    }

    @Test
    fun parsesEnglishNoteCommand() {
        assertEquals(LocalCommand.CreateNote("Buy milk"), parser.parse("Create note: Buy milk"))
    }

    @Test
    fun emptyNoteAsksForContent() {
        assertEquals(LocalCommand.CreateNote(null), parser.parse("নোট তৈরি করো"))
    }

    @Test
    fun helpCommandIsRecognized() {
        assertEquals(LocalCommand.Help, parser.parse("সাহায্য"))
    }

    @Test
    fun unknownActionIsNotGuessed() {
        assertEquals(LocalCommand.Unknown, parser.parse("আমার ইমেইল পাঠিয়ে দাও"))
    }
}
