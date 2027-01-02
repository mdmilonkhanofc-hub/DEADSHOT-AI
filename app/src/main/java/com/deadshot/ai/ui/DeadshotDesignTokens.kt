package com.deadshot.ai.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.darkColorScheme

/**
 * Shared visual foundation for DEADSHOT AI surfaces. Feature screens may use
 * semantic colors and typography from MaterialTheme rather than hard-coded
 * one-off styles. Values are static to avoid runtime allocation on low-RAM phones.
 */
internal object DeadshotDesignTokens {
    val colorScheme = darkColorScheme(
        primary = Color(0xFF75D6F4),
        onPrimary = Color(0xFF002B37),
        primaryContainer = Color(0xFF123847),
        onPrimaryContainer = Color(0xFFD9F7FF),
        secondary = Color(0xFF9AA9FF),
        onSecondary = Color(0xFF111A46),
        secondaryContainer = Color(0xFF252F5A),
        onSecondaryContainer = Color(0xFFE0E5FF),
        tertiary = Color(0xFF68E0B5),
        onTertiary = Color(0xFF062B20),
        tertiaryContainer = Color(0xFF104334),
        onTertiaryContainer = Color(0xFFD0FBEA),
        background = Color(0xFF070B13),
        onBackground = Color(0xFFEAF2FA),
        surface = Color(0xFF101725),
        onSurface = Color(0xFFEAF2FA),
        surfaceVariant = Color(0xFF1A2637),
        onSurfaceVariant = Color(0xFFB4C2D2),
        outline = Color(0xFF52677D),
        outlineVariant = Color(0xFF2C3B4D),
        error = Color(0xFFFF6F7D),
        onError = Color(0xFF3B0710)
    )

    val typography = Typography(
        displayLarge = type(44, 52, FontWeight.Light, -0.8f),
        displayMedium = type(36, 44, FontWeight.Light, -0.5f),
        displaySmall = type(30, 38, FontWeight.Normal, -0.25f),
        headlineLarge = type(28, 36, FontWeight.SemiBold, -0.3f),
        headlineMedium = type(24, 32, FontWeight.SemiBold, -0.2f),
        headlineSmall = type(21, 28, FontWeight.SemiBold, 0f),
        titleLarge = type(19, 26, FontWeight.SemiBold, 0f),
        titleMedium = type(16, 24, FontWeight.SemiBold, 0.1f),
        titleSmall = type(14, 20, FontWeight.SemiBold, 0.1f),
        bodyLarge = type(16, 24, FontWeight.Normal, 0.15f),
        bodyMedium = type(14, 21, FontWeight.Normal, 0.15f),
        bodySmall = type(12, 20, FontWeight.Normal, 0.1f),
        labelLarge = type(14, 20, FontWeight.SemiBold, 0.1f),
        labelMedium = type(12, 18, FontWeight.Medium, 0.1f),
        labelSmall = type(11, 17, FontWeight.Medium, 0.05f)
    )

    val shapes = Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(30.dp)
    )

    object Spacing {
        val screenHorizontal = 20.dp
        val screenVertical = 16.dp
        val sectionGap = 20.dp
        val cardPadding = 18.dp
        val rowGap = 12.dp
        val controlGap = 8.dp
        val touchTarget = 48.dp
    }

    /** Feature-specific semantic roles mapped to the shared product palette. */
    object CreatorPreviewColors {
        val background: Color get() = DeadshotDesignTokens.colorScheme.background
        val panel: Color get() = DeadshotDesignTokens.colorScheme.surface
        val text: Color get() = DeadshotDesignTokens.colorScheme.onSurface
        val muted: Color get() = DeadshotDesignTokens.colorScheme.onSurfaceVariant
        val accent: Color get() = DeadshotDesignTokens.colorScheme.primary
        val success: Color get() = DeadshotDesignTokens.colorScheme.tertiary
        val warning = Color(0xFFFFC66D)
    }

    private fun type(
        sizeSp: Int,
        lineHeightSp: Int,
        weight: FontWeight,
        letterSpacingSp: Float
    ) = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = sizeSp.sp,
        lineHeight = lineHeightSp.sp,
        fontWeight = weight,
        letterSpacing = letterSpacingSp.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = true)
    )
}
