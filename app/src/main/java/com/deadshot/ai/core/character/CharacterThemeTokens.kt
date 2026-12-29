package com.deadshot.ai.core.character

/**
 * Character-aware design tokens. Compose/UI layers resolve these tokens from
 * the persisted conversation mode; this catalogue does not own mode state.
 */
data class CharacterThemeTokens(
    val backgroundTopArgb: Long,
    val backgroundBottomArgb: Long,
    val surfaceArgb: Long,
    val elevatedSurfaceArgb: Long,
    val primaryAccentArgb: Long,
    val secondaryAccentArgb: Long,
    val activeGlowArgb: Long,
    val messageSurfaceArgb: Long,
    val transitionDurationMillis: Int
) {
    init {
        require(transitionDurationMillis in 180..900)
    }
}

object CharacterThemeCatalog {
    private val normal = CharacterThemeTokens(
        backgroundTopArgb = 0xFF101923,
        backgroundBottomArgb = 0xFF182630,
        surfaceArgb = 0xFF1B2A33,
        elevatedSurfaceArgb = 0xFF243640,
        primaryAccentArgb = 0xFF74D6E7,
        secondaryAccentArgb = 0xFFB7C9CF,
        activeGlowArgb = 0xFF7DE3D1,
        messageSurfaceArgb = 0xFF22343D,
        transitionDurationMillis = 420
    )

    private val dark = CharacterThemeTokens(
        backgroundTopArgb = 0xFF070509,
        backgroundBottomArgb = 0xFF17090F,
        surfaceArgb = 0xFF140D13,
        elevatedSurfaceArgb = 0xFF241019,
        primaryAccentArgb = 0xFFE54858,
        secondaryAccentArgb = 0xFF9B263B,
        activeGlowArgb = 0xFFFF465B,
        messageSurfaceArgb = 0xFF211018,
        transitionDurationMillis = 520
    )

    fun forMode(mode: AssistantCharacterMode): CharacterThemeTokens = when (mode) {
        AssistantCharacterMode.NORMAL -> normal
        AssistantCharacterMode.DARK -> dark
    }
}
