package com.daveans.frequency.core.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.daveans.frequency.core.model.ColorStyle

/** Brand colours, sampled from the logo. */
object BrandColors {
    val Navy = Color(0xFF10182D)
    val Cyan = Color(0xFF1EC3F5)
    val Green = Color(0xFF1CF0A0)

    /** Brand colour when it must be read as text on the light page (passes 4.5:1). */
    val DeepCyan = Color(0xFF0A7699)
}

/**
 * The colour tokens from docs/DESIGN.md. There are three colour styles (Settings › Appearance):
 * Tide (the default: navy-tinted ink on a cool off-white, deep navy in dark mode, the logo's cyan
 * for actions), Cover colour (soft neutral greys, the accent follows the playing song's cover) and
 * Soft mono (warm paper and graphite). Every style shares every layout.
 */
@Immutable
data class FrequencyColors(
    val background: Color,
    val text: Color,
    val textSecondary: Color,
    val surface: Color,
    /** Placeholder shapes and missing covers. */
    val placeholder: Color,
    val divider: Color,
    /** Bottom sheets and dialogs: white in light mode so they lift off the off-white page. */
    val sheet: Color,
    /**
     * The floating dock that holds the mini player and the tabs. It follows the theme: a white
     * card with a hairline edge and a soft shadow in light mode, a raised navy in dark mode.
     */
    val dock: Color,
    val onDock: Color,
    val onDockSecondary: Color,
    /** The dock's hairline edge, so a light dock still reads as a card over the page. */
    val dockEdge: Color,
    /** The default player background before a cover tint is worked out. */
    val playerBackground: Color,
    /** The fill of the main action: Play, the selected chip, primary buttons, switches that are on. */
    val accent: Color,
    /** Icons and text on [accent]. */
    val onAccent: Color,
    /**
     * The accent as a line, icon or text on the page: the seek bar, progress, the liked heart,
     * shuffle and repeat when on, links. Passes 4.5:1 on [background].
     */
    val accentStrong: Color,
    /** A soft accent container, such as the icon tiles on Library. */
    val accentSoft: Color,
    /** Icons and text on [accentSoft]. */
    val onAccentSoft: Color,
    /** The soft pill behind the active tab in the dock. */
    val tabPill: Color,
    /** Cover colour style: the accent tokens are taken from the playing song (see [withCoverAccent]). */
    val followsCover: Boolean = false,
    val error: Color,
    val isDark: Boolean,
)

val LightFrequencyColors = FrequencyColors(
    background = Color(0xFFF5F7FA),
    text = Color(0xFF141B2D),
    textSecondary = Color(0xFF5E6678),
    surface = Color(0xFFE9EDF3),
    placeholder = Color(0xFFDCE2EA),
    divider = Color(0xFFE1E6ED),
    sheet = Color(0xFFFFFFFF),
    dock = Color(0xFFFFFFFF),
    onDock = Color(0xFF141B2D),
    onDockSecondary = Color(0xFF5E6678),
    dockEdge = Color(0x14141B2D),
    playerBackground = Color(0xFFE9F2F7),
    accent = BrandColors.Cyan,
    onAccent = BrandColors.Navy,
    accentStrong = BrandColors.DeepCyan,
    accentSoft = Color(0xFFCDEEFA),
    onAccentSoft = Color(0xFF075F7D),
    tabPill = BrandColors.Cyan.copy(alpha = 0.18f),
    error = Color(0xFFB3261E),
    isDark = false,
)

val DarkFrequencyColors = FrequencyColors(
    background = Color(0xFF0D1321),
    text = Color(0xFFEDF1F7),
    textSecondary = Color(0xFF97A0B3),
    surface = Color(0xFF182033),
    placeholder = Color(0xFF222B40),
    divider = Color(0xFF1F283B),
    sheet = Color(0xFF121A2B),
    dock = Color(0xFF1B2438),
    onDock = Color(0xFFEDF1F7),
    onDockSecondary = Color(0xFF97A0B3),
    dockEdge = Color(0x14FFFFFF),
    playerBackground = Color(0xFF0F1A1F),
    accent = BrandColors.Cyan,
    onAccent = Color(0xFF0D1321),
    accentStrong = Color(0xFF4FD3FA),
    accentSoft = Color(0xFF14354B),
    onAccentSoft = Color(0xFF7FDCFA),
    tabPill = BrandColors.Cyan.copy(alpha = 0.18f),
    error = Color(0xFFF2B8B5),
    isDark = true,
)

/**
 * Cover colour: soft neutral greys. Until a cover gives a colour (and for covers with none, such
 * as a black-and-white one) the accent is Tide's cyan.
 */
val LightCoverColors = LightFrequencyColors.copy(
    background = Color(0xFFF7F7F5),
    text = Color(0xFF1C1C1F),
    textSecondary = Color(0xFF67676D),
    surface = Color(0xFFECECE8),
    placeholder = Color(0xFFE0E0DB),
    divider = Color(0xFFE4E4E0),
    onDock = Color(0xFF1C1C1F),
    onDockSecondary = Color(0xFF67676D),
    dockEdge = Color(0x12000000),
    playerBackground = Color(0xFFEFF1F2),
    followsCover = true,
)

val DarkCoverColors = DarkFrequencyColors.copy(
    background = Color(0xFF111113),
    text = Color(0xFFF0F0F2),
    textSecondary = Color(0xFFA0A0A8),
    surface = Color(0xFF1D1D21),
    placeholder = Color(0xFF28282D),
    divider = Color(0xFF26262A),
    sheet = Color(0xFF17171A),
    dock = Color(0xFF222226),
    onDock = Color(0xFFF0F0F2),
    onDockSecondary = Color(0xFFA0A0A8),
    playerBackground = Color(0xFF121416),
    onAccent = Color(0xFF111113),
    followsCover = true,
)

/** Soft mono: warm paper instead of white, graphite instead of black, charcoal in dark mode. */
val LightMonoColors = FrequencyColors(
    background = Color(0xFFFAF8F5),
    text = Color(0xFF262421),
    textSecondary = Color(0xFF6F6A63),
    surface = Color(0xFFF0EDE8),
    placeholder = Color(0xFFE4E0D9),
    divider = Color(0xFFE8E4DE),
    sheet = Color(0xFFFFFFFF),
    dock = Color(0xFFFFFFFF),
    onDock = Color(0xFF262421),
    onDockSecondary = Color(0xFF6F6A63),
    dockEdge = Color(0x14262421),
    playerBackground = Color(0xFFF3F0EB),
    accent = Color(0xFF34312D),
    onAccent = Color(0xFFFAF8F5),
    accentStrong = Color(0xFF34312D),
    accentSoft = Color(0xFFE3DED6),
    onAccentSoft = Color(0xFF34312D),
    tabPill = BrandColors.Cyan.copy(alpha = 0.18f),
    error = Color(0xFFB3261E),
    isDark = false,
)

val DarkMonoColors = FrequencyColors(
    background = Color(0xFF151412),
    text = Color(0xFFF3F0EB),
    textSecondary = Color(0xFFA7A199),
    surface = Color(0xFF22201D),
    placeholder = Color(0xFF2D2A27),
    divider = Color(0xFF2A2724),
    sheet = Color(0xFF1A1917),
    dock = Color(0xFF262421),
    onDock = Color(0xFFF3F0EB),
    onDockSecondary = Color(0xFFA7A199),
    dockEdge = Color(0x14FFFFFF),
    playerBackground = Color(0xFF171513),
    accent = Color(0xFFECE7E0),
    onAccent = Color(0xFF1C1B19),
    accentStrong = Color(0xFFECE7E0),
    accentSoft = Color(0xFF35322E),
    onAccentSoft = Color(0xFFECE7E0),
    tabPill = BrandColors.Cyan.copy(alpha = 0.18f),
    error = Color(0xFFF2B8B5),
    isDark = true,
)

/** The tokens for a colour style in light or dark mode. */
fun frequencyColors(style: ColorStyle, dark: Boolean): FrequencyColors = when (style) {
    ColorStyle.Tide -> if (dark) DarkFrequencyColors else LightFrequencyColors
    ColorStyle.Cover -> if (dark) DarkCoverColors else LightCoverColors
    ColorStyle.SoftMono -> if (dark) DarkMonoColors else LightMonoColors
}

val LocalFrequencyColors = staticCompositionLocalOf { LightFrequencyColors }
