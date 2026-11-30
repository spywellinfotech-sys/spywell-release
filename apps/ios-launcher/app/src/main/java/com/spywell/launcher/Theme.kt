package com.spywell.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

/**
 * RedLine design system. Palette (strict):
 *   white #FFFFFF, primary red #E53935, deep red #C62828, text #111111, secondary text #666666,
 *   light red #FFEBEE, divider #FFCDD2.
 * mode 0 = RedLine (white, red outlines, red headings, black text). mode 1 = Classic dark glass.
 */
object Th {
    var mode by mutableIntStateOf(0)
    val isRed: Boolean get() = mode == 0
    /** Dark = black background + red text/borders. Light = white background + red text/borders. */
    var dark by mutableStateOf(false)

    private fun darkOf(c: Long): Long = when (c) {
        0xFFFFFFFF -> 0xFF000000
        0xFFFFEBEE -> 0xFF140505
        0xFFFFCDD2 -> 0xFF4A1515
        0xFFC62828 -> 0xFFFF4D4D
        0xFF111111 -> 0xFFFF4D4D
        else -> c
    }

    private fun pick(red: Long, classic: Long): Color =
        Color(if (isRed) (if (dark) darkOf(red) else red) else classic)

    val bgBrush: Brush get() = SolidColor(if (dark) Color(0xFF000000) else Color(0xFFFFFFFF))

    // home screen
    val onBg: Color get() = pick(0xFFC62828, 0xFFFFFFFF)
    val glow: Color get() = pick(0x00FFFFFF, 0x99000000)
    val glowDy: Float get() = if (isRed) 0f else 2f
    val glowBlur: Float get() = if (isRed) 0f else 6f
    val field: Color get() = pick(0xFFFFFFFF, 0x40FFFFFF)
    val fieldBorder: Color get() = pick(0xFFE53935, 0x00000000)
    val fieldHint: Color get() = pick(0xFFE57373, 0xB3FFFFFF)
    val dock: Color get() = pick(0xFFFFEBEE, 0x42FFFFFF)
    val dockBorder: Color get() = pick(0xFFE53935, 0x38FFFFFF)
    val pill: Color get() = pick(0xFFE53935, 0x66000000)
    val pillText: Color get() = Color.White
    val badge: Color get() = pick(0xFFC62828, 0xFF8E8E93)
    val folderTile: Color get() = pick(0xFFFFEBEE, 0x59FFFFFF)
    val dotOn: Color get() = pick(0xFFE53935, 0xF2FFFFFF)
    val dotOff: Color get() = pick(0xFFFFCDD2, 0x66FFFFFF)

    // cards (widgets, App Library, opened folder, menus)
    val card: Color get() = pick(0xFFFFFFFF, 0x40FFFFFF)
    val cardBorder: Color get() = pick(0xFFE53935, 0x00000000)
    val ink: Color get() = pick(0xFFC62828, 0xFFFFFFFF)
    val header: Color get() = pick(0xFFE53935, 0xB3FFFFFF)
    val sub: Color get() = pick(0xFFE53935, 0xCCFFFFFF)
    val link: Color get() = pick(0xFFC62828, 0xFF9CCBFF)
    val track: Color get() = pick(0xFFFFCDD2, 0x33FFFFFF)
    val barFill: Color get() = pick(0xFFE53935, 0xFFFFFFFF)
    val charging: Color get() = pick(0xFFC62828, 0xFF34C759)
    val warn: Color get() = pick(0xFF111111, 0xFFFF453A)
    val folderPanel: Color get() = pick(0xFFFFFFFF, 0x59FFFFFF)
    val tileBorder: Color get() = pick(0xFFE53935, 0x00000000)
    val divider: Color get() = pick(0xFFFFCDD2, 0x22000000)
    val menuText: Color get() = pick(0xFFC62828, 0xFF111111)
    val menuBg: Color get() = pick(0xFFFFFFFF, 0xF5F2F2F7)

    // full-screen sheets (search, all apps, settings)
    val overlayBg: Color get() = pick(0xFFFFFFFF, 0xD9101014)
    val overlayText: Color get() = pick(0xFFC62828, 0xFFFFFFFF)
    val overlayMuted: Color get() = pick(0xFFE53935, 0x99FFFFFF)
    val overlayHeader: Color get() = pick(0xFFE53935, 0x99FFFFFF)
    val overlayAccent: Color get() = pick(0xFFE53935, 0xFF4DA3FF)
    val overlayField: Color get() = pick(0xFFFFFFFF, 0x33FFFFFF)
    val title: Color get() = pick(0xFFE53935, 0xFFFFFFFF)

    // settings controls
    val chipOn: Color get() = pick(0xFFE53935, 0xFF1F6FEB)
    val chipOff: Color get() = pick(0xFFFFEBEE, 0x33FFFFFF)
    val chipOnText: Color get() = Color.White
    val chipOffText: Color get() = pick(0xFFC62828, 0xFFFFFFFF)
    val row: Color get() = pick(0xFFFFEBEE, 0x1FFFFFFF)
    val toggleOn: Color get() = pick(0xFFE53935, 0xFF34C759)
    val toggleOff: Color get() = pick(0xFFFFCDD2, 0x55FFFFFF)
}

/** One theme for the launcher and the dialer: 0 = Light, 1 = Dark, 2 = follow the phone. */
object AppTheme {
    fun savedMode(ctx: android.content.Context): Int =
        ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).getInt("theme", 0).let { if (it in 0..2) it else 0 }

    fun save(ctx: android.content.Context, mode: Int) {
        ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).edit().putInt("theme", mode).apply()
        apply(ctx, mode)
    }

    fun apply(ctx: android.content.Context, mode: Int) {
        val night = (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val d = mode == 1 || (mode == 2 && night)
        Th.mode = 0
        Th.dark = d
        DT.dark = d
    }
}
