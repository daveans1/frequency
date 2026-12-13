package com.daveans.frequency.core.design.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.daveans.frequency.core.model.ColorStyle

/**
 * The Frequency theme. Screens read colours and text styles from [FrequencyTheme], and Material
 * components get a matching colour scheme so they look the same. [colorStyle] picks Tide (the
 * default), Cover colour or Soft mono; see [frequencyColors].
 */
@Composable
fun FrequencyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    colorStyle: ColorStyle = ColorStyle.Tide,
    content: @Composable () -> Unit,
) {
    val colors = frequencyColors(colorStyle, darkTheme)
    val type = DefaultTypography
    CompositionLocalProvider(LocalFrequencyTypography provides type) {
        ProvideColors(colors) {
            MaterialTheme(
                colorScheme = MaterialTheme.colorScheme,
                typography = MaterialTheme.typography.copy(
                    bodyLarge = type.body,
                    bodyMedium = type.body,
                    bodySmall = type.caption,
                    labelLarge = type.label,
                    labelMedium = type.label,
                    labelSmall = type.caption,
                    titleLarge = type.title,
                    titleMedium = type.bodyStrong,
                    titleSmall = type.label,
                    headlineSmall = type.title,
                ),
                content = content,
            )
        }
    }
}

/**
 * For the Cover colour style: takes the accent from the playing song's cover, [seed] (any colour
 * picked from it, or null when nothing plays or the cover has no colour). The change fades over
 * 400 ms, like the player's tint. Other styles pass through unchanged.
 */
@Composable
fun CoverAccent(seed: Color?, content: @Composable () -> Unit) {
    val base = LocalFrequencyColors.current
    if (!base.followsCover) {
        content()
        return
    }
    val target = remember(base, seed) { base.withCoverAccent(seed) }
    val spec: AnimationSpec<Color> = if (rememberReduceMotion()) snap() else tween(400)
    val accent by animateColorAsState(target.accent, spec, label = "accent")
    val onAccent by animateColorAsState(target.onAccent, spec, label = "onAccent")
    val accentStrong by animateColorAsState(target.accentStrong, spec, label = "accentStrong")
    val accentSoft by animateColorAsState(target.accentSoft, spec, label = "accentSoft")
    val onAccentSoft by animateColorAsState(target.onAccentSoft, spec, label = "onAccentSoft")
    val colors = target.copy(
        accent = accent,
        onAccent = onAccent,
        accentStrong = accentStrong,
        accentSoft = accentSoft,
        onAccentSoft = onAccentSoft,
        tabPill = accent.copy(alpha = 0.18f),
    )
    ProvideColors(colors, content)
}

/** Provides [colors] to Frequency's components and a matching Material colour scheme. */
@Composable
private fun ProvideColors(colors: FrequencyColors, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFrequencyColors provides colors) {
        MaterialTheme(colorScheme = materialColors(colors), content = content)
    }
}

private fun materialColors(colors: FrequencyColors): ColorScheme = if (colors.isDark) {
    darkColorScheme(
        primary = colors.accentStrong,
        onPrimary = colors.background,
        primaryContainer = colors.accentSoft,
        onPrimaryContainer = colors.onAccentSoft,
        secondary = colors.accentStrong,
        onSecondary = colors.background,
        background = colors.background,
        onBackground = colors.text,
        surface = colors.background,
        onSurface = colors.text,
        surfaceVariant = colors.surface,
        onSurfaceVariant = colors.textSecondary,
        surfaceContainerLow = colors.sheet,
        surfaceContainer = colors.surface,
        surfaceContainerHigh = colors.sheet,
        surfaceContainerHighest = colors.surface,
        outline = colors.textSecondary,
        outlineVariant = colors.divider,
        error = colors.error,
        inverseSurface = colors.text,
        inverseOnSurface = colors.background,
    )
} else {
    lightColorScheme(
        primary = colors.accentStrong,
        onPrimary = colors.sheet,
        primaryContainer = colors.accentSoft,
        onPrimaryContainer = colors.onAccentSoft,
        secondary = colors.accentStrong,
        onSecondary = colors.sheet,
        background = colors.background,
        onBackground = colors.text,
        surface = colors.background,
        onSurface = colors.text,
        surfaceVariant = colors.surface,
        onSurfaceVariant = colors.textSecondary,
        surfaceContainerLow = colors.sheet,
        surfaceContainer = colors.surface,
        surfaceContainerHigh = colors.sheet,
        surfaceContainerHighest = colors.surface,
        outline = colors.textSecondary,
        outlineVariant = colors.divider,
        error = colors.error,
        inverseSurface = colors.text,
        inverseOnSurface = colors.background,
    )
}

object FrequencyTheme {
    val colors: FrequencyColors
        @Composable @ReadOnlyComposable get() = LocalFrequencyColors.current

    val type: FrequencyTypography
        @Composable @ReadOnlyComposable get() = LocalFrequencyTypography.current
}

/** A copy of this style in [color]. */
fun TextStyle.withColor(color: Color) = copy(color = color)
