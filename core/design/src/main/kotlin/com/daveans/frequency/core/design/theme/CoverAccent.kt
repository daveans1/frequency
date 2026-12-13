package com.daveans.frequency.core.design.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

/**
 * These colours with the accent taken from a cover colour [seed] (Cover colour style). The hue
 * comes from the cover; saturation and lightness are set so the accent reads on this theme and
 * its icons and text pass 4.5:1 whatever the cover: a deep shade with white on it in light mode,
 * a bright one with near-black on it in dark mode. A grey [seed] (or null) keeps the current
 * accent, which is Tide's cyan.
 */
fun FrequencyColors.withCoverAccent(seed: Color?): FrequencyColors {
    if (seed == null) return this
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(seed.toArgb(), hsl)
    if (hsl[1] < 0.18f) return this
    val hue = hsl[0]
    val sat = hsl[1].coerceIn(0.55f, 0.8f)
    return if (isDark) {
        val ink = onAccent
        val accent = shade(hue, sat, 0.68f, step = 0.02f) { ColorUtils.calculateContrast(ink.toArgb(), it) >= 4.5 }
        val soft = Color(ColorUtils.HSLToColor(floatArrayOf(hue, 0.4f, 0.19f)))
        val onSoft = shade(hue, 0.85f, 0.8f, step = 0.02f) { ColorUtils.calculateContrast(it, soft.toArgb()) >= 4.5 }
        copy(accent = accent, accentStrong = accent, accentSoft = soft, onAccentSoft = onSoft, tabPill = accent.copy(alpha = 0.18f))
    } else {
        val white = Color.White.toArgb()
        val page = background.toArgb()
        val accent = shade(hue, sat, 0.46f, step = -0.02f) {
            ColorUtils.calculateContrast(white, it) >= 4.5 && ColorUtils.calculateContrast(it, page) >= 4.5
        }
        val soft = Color(ColorUtils.HSLToColor(floatArrayOf(hue, 0.6f, 0.9f)))
        val onSoft = shade(hue, sat, 0.32f, step = -0.02f) { ColorUtils.calculateContrast(it, soft.toArgb()) >= 4.5 }
        copy(accent = accent, onAccent = Color.White, accentStrong = accent, accentSoft = soft, onAccentSoft = onSoft, tabPill = accent.copy(alpha = 0.18f))
    }
}

/** The first shade of [hue] from [start] lightness, moving by [step], that passes [ok]. */
private inline fun shade(hue: Float, sat: Float, start: Float, step: Float, ok: (Int) -> Boolean): Color {
    var l = start
    while (l in 0.05f..0.95f) {
        val c = ColorUtils.HSLToColor(floatArrayOf(hue, sat, l))
        if (ok(c)) return Color(c)
        l += step
    }
    return Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat, l.coerceIn(0.05f, 0.95f))))
}
