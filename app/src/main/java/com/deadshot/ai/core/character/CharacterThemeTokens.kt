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


/**
 * Shared semantic status colors. Status meaning stays legible across character
 * palettes; surfaces, role accents and primary UI styling remain mode-aware.
 */
object CharacterStatusColorTokens {
    val successArgb: Int = 0xFF68E0BD.toInt()
    val warningArgb: Int = 0xFFFFC66D.toInt()
    val dangerArgb: Int = 0xFFFF7B83.toInt()
    val infoArgb: Int = 0xFF6AD7F4.toInt()
    val pausedArgb: Int = 0xFFB0A0FF.toInt()
}

object CharacterThemeCatalog {
    private val normal = CharacterThemeTokens(
        backgroundTopArgb = 0xFFF1F5FF,
        backgroundBottomArgb = 0xFFE7EDFF,
        surfaceArgb = 0xFFFFFFFF,
        elevatedSurfaceArgb = 0xFFE2EAFE,
        primaryAccentArgb = 0xFF315FEA,
        secondaryAccentArgb = 0xFF7457E8,
        activeGlowArgb = 0xFF20B9E8,
        messageSurfaceArgb = 0xFFDDE7FF,
        transitionDurationMillis = 420
    )

    private val dark = CharacterThemeTokens(
        backgroundTopArgb = 0xFF090A18,
        backgroundBottomArgb = 0xFF16112B,
        surfaceArgb = 0xFF17152B,
        elevatedSurfaceArgb = 0xFF292044,
        primaryAccentArgb = 0xFFB58CFF,
        secondaryAccentArgb = 0xFFEE4E86,
        activeGlowArgb = 0xFF8B5CF6,
        messageSurfaceArgb = 0xFF26203E,
        transitionDurationMillis = 520
    )

    fun forMode(mode: AssistantCharacterMode): CharacterThemeTokens = when (mode) {
        AssistantCharacterMode.NORMAL -> normal
        AssistantCharacterMode.DARK -> dark
    }
}
