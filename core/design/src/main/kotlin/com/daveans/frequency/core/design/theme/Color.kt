package com.daveans.frequency.core.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Brand colours, sampled from the logo. Used only where something says "this is Frequency". */
object BrandColors {
    val Navy = Color(0xFF10182D)
    val Cyan = Color(0xFF1EC3F5)
    val Green = Color(0xFF1CF0A0)

    /** Brand colour when it must be read as text on white (passes 4.5:1). */
    val DeepCyan = Color(0xFF0B7DA1)
}

/** The Stack colour tokens from docs/DESIGN.md. Light and dark share every layout. */
@Immutable
data class FrequencyColors(
    val background: Color,
    val text: Color,
    val textSecondary: Color,
    val surface: Color,
    /** Placeholder shapes and missing covers. */
    val placeholder: Color,
    val divider: Color,
    /**
     * The floating dock that holds the mini player and the tabs. It follows the theme: a white
     * card with a hairline edge and a soft shadow in light mode, a raised grey in dark mode.
     */
    val dock: Color,
    val onDock: Color,
    val onDockSecondary: Color,
    /** The dock's hairline edge, so a light dock still reads as a card over white pages. */
    val dockEdge: Color,
    /** The default player background before a cover tint is worked out. */
    val playerBackground: Color,
    /** Brand colour used as text or a small accent on [background]. */
    val brandAccent: Color,
    val error: Color,
    val isDark: Boolean,
)

val LightFrequencyColors = FrequencyColors(
    background = Color(0xFFFFFFFF),
    text = Color(0xFF0A0A0A),
    textSecondary = Color(0xFF6B6B6B),
    surface = Color(0xFFF2F2F2),
    placeholder = Color(0xFFE4E4E4),
    divider = Color(0xFFE6E6E6),
    dock = Color(0xFFFFFFFF),
    onDock = Color(0xFF0A0A0A),
    onDockSecondary = Color(0xFF6B6B6B),
    dockEdge = Color(0x14000000),
    playerBackground = Color(0xFFEEF8F3),
    brandAccent = BrandColors.DeepCyan,
    error = Color(0xFFB3261E),
    isDark = false,
)

val DarkFrequencyColors = FrequencyColors(
    background = Color(0xFF0B0B0B),
    text = Color(0xFFF5F5F5),
    textSecondary = Color(0xFFA3A3A3),
    surface = Color(0xFF1A1A1A),
    placeholder = Color(0xFF262626),
    divider = Color(0xFF242424),
    dock = Color(0xFF202020),
    onDock = Color(0xFFF5F5F5),
    onDockSecondary = Color(0xFF8C8C8C),
    dockEdge = Color(0x14FFFFFF),
    playerBackground = Color(0xFF0E1714),
    brandAccent = BrandColors.Cyan,
    error = Color(0xFFF2B8B5),
    isDark = true,
)

val LocalFrequencyColors = staticCompositionLocalOf { LightFrequencyColors }
