package com.deadshot.ai.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeadshotDesignTokensTest {
    @Test
    fun sharedTypographyDefinesPhoneReadableHierarchy() {
        val typography = DeadshotDesignTokens.typography
        assertEquals(44, typography.displayLarge.fontSize.value.toInt())
        assertEquals(28, typography.headlineLarge.fontSize.value.toInt())
        assertEquals(16, typography.bodyLarge.fontSize.value.toInt())
        assertTrue(typography.bodyLarge.lineHeight >= typography.bodyLarge.fontSize)
        assertTrue(typography.labelSmall.fontSize.value >= 11f)
    }

    @Test
    fun semanticDarkPaletteAndAccessibleTouchTargetAreDefined() {
        assertEquals(0xFF070B13.toInt(), DeadshotDesignTokens.colorScheme.background.value.toLong().toInt())
        assertEquals(48, DeadshotDesignTokens.Spacing.touchTarget.value.toInt())
        assertTrue(DeadshotDesignTokens.Spacing.screenHorizontal.value >= 16f)
        assertTrue(DeadshotDesignTokens.Spacing.cardPadding.value >= 16f)
    }
}
