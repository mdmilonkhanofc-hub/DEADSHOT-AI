package com.deadshot.ai.core.character

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterThemeTokensTest {
    @Test fun normalAndDarkUseDistinctPalettes() {
        val normal = CharacterThemeCatalog.forMode(AssistantCharacterMode.NORMAL)
        val dark = CharacterThemeCatalog.forMode(AssistantCharacterMode.DARK)

        assertNotEquals(normal.backgroundTopArgb, dark.backgroundTopArgb)
        assertNotEquals(normal.backgroundBottomArgb, dark.backgroundBottomArgb)
        assertNotEquals(normal.surfaceArgb, dark.surfaceArgb)
        assertNotEquals(normal.primaryAccentArgb, dark.primaryAccentArgb)
        assertTrue(dark.primaryAccentArgb == 0xFFE54858)
        assertTrue(normal.primaryAccentArgb == 0xFF74D6E7)
    }

    @Test fun bothTransitionsStayWithinMotionBudget() {
        BoardlessThemeModes.assertTransitionBudget()
    }

    private object BoardlessThemeModes {
        fun assertTransitionBudget() {
            listOf(AssistantCharacterMode.NORMAL, AssistantCharacterMode.DARK)
                .map(CharacterThemeCatalog::forMode)
                .forEach { assertTrue(it.transitionDurationMillis in 180..900) }
        }
    }
}
