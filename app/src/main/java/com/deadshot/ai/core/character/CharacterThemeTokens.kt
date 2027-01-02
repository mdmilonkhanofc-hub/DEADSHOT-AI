package com.deadshot.ai.core.character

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
    init { require(transitionDurationMillis in 180..900) }
}

/** Semantic status colors retain their meaning in both Normal and Dark palettes. */
object CharacterStatusColorTokens {
    val successArgb: Int = 0xFF168C67.toInt()
    val warningArgb: Int = 0xFF9A6100.toInt()
    val dangerArgb: Int = 0xFFCE334B.toInt()
    val infoArgb: Int = 0xFF176BC1.toInt()
    val pausedArgb: Int = 0xFF7652C8.toInt()
}

object CharacterThemeCatalog {
    /** Bright Normal identity: porcelain surfaces with electric-blue and cyan accents. */
    private val normal = CharacterThemeTokens(
        backgroundTopArgb = 0xFFF1F5FF,
        backgroundBottomArgb = 0xFFE7EEFF,
        surfaceArgb = 0xFFFFFFFF,
        elevatedSurfaceArgb = 0xFFDDE7FF,
        primaryAccentArgb = 0xFF315BDE,
        secondaryAccentArgb = 0xFF147DA8,
        activeGlowArgb = 0xFF38A9E8,
        messageSurfaceArgb = 0xFFD9E6FF,
        transitionDurationMillis = 380
    )

    /** Advanced Dark identity: deep violet surfaces with purple/crimson highlights. */
    private val dark = CharacterThemeTokens(
        backgroundTopArgb = 0xFF090713,
        backgroundBottomArgb = 0xFF160D26,
        surfaceArgb = 0xFF171128,
        elevatedSurfaceArgb = 0xFF2B1D45,
        primaryAccentArgb = 0xFFAE79FF,
        secondaryAccentArgb = 0xFFE14A73,
        activeGlowArgb = 0xFFC06CFF,
        messageSurfaceArgb = 0xFF302044,
        transitionDurationMillis = 520
    )

    fun forMode(mode: AssistantCharacterMode): CharacterThemeTokens = when (mode) {
        AssistantCharacterMode.NORMAL -> normal
        AssistantCharacterMode.DARK -> dark
    }
}
