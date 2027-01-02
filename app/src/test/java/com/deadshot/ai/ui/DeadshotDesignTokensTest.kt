package com.deadshot.ai.ui

import androidx.compose.ui.graphics.Color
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
    fun smallTextStylesKeepAdequateLineHeightForBengaliAndMixedScripts() {
        val styles = listOf(
            DeadshotDesignTokens.typography.bodySmall,
            DeadshotDesignTokens.typography.labelMedium,
            DeadshotDesignTokens.typography.labelSmall
        )
        styles.forEach { style ->
            assertTrue(
                "Small text line height must be at least 1.4x font size for wrapped Bengali text.",
                style.lineHeight.value >= style.fontSize.value * 1.4f
            )
        }
    }

    @Test
    fun semanticDarkPaletteAndAccessibleTouchTargetAreDefined() {
        assertEquals(Color(0xFF070B13), DeadshotDesignTokens.colorScheme.background)
        assertEquals(48, DeadshotDesignTokens.Spacing.touchTarget.value.toInt())
        assertTrue(DeadshotDesignTokens.Spacing.screenHorizontal.value >= 16f)
        assertTrue(DeadshotDesignTokens.Spacing.cardPadding.value >= 16f)
    }

    @Test
    fun creatorPreviewUsesTheSharedSemanticPalette() {
        val colors = DeadshotDesignTokens.CreatorPreviewColors
        assertEquals(DeadshotDesignTokens.colorScheme.background, colors.background)
        assertEquals(DeadshotDesignTokens.colorScheme.surface, colors.panel)
        assertEquals(DeadshotDesignTokens.colorScheme.onSurface, colors.text)
        assertEquals(DeadshotDesignTokens.colorScheme.onSurfaceVariant, colors.muted)
        assertEquals(DeadshotDesignTokens.colorScheme.primary, colors.accent)
        assertEquals(DeadshotDesignTokens.colorScheme.tertiary, colors.success)
        assertEquals(Color(0xFFFFC66D), colors.warning)
    }
}
