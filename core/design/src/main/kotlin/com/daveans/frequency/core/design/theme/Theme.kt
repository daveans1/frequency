package com.daveans.frequency.core.design.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/**
 * The Frequency theme. Screens read colours and text styles from [FrequencyTheme], and Material
 * components get a matching black-and-white colour scheme so they look the same.
 */
@Composable
fun FrequencyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkFrequencyColors else LightFrequencyColors
    val materialColors = if (darkTheme) {
        darkColorScheme(
            primary = colors.text,
            onPrimary = colors.background,
            secondary = colors.text,
            onSecondary = colors.background,
            background = colors.background,
            onBackground = colors.text,
            surface = colors.background,
            onSurface = colors.text,
            surfaceVariant = colors.surface,
            onSurfaceVariant = colors.textSecondary,
            surfaceContainerLow = colors.surface,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface,
            surfaceContainerHighest = colors.surface,
            outline = colors.textSecondary,
            outlineVariant = colors.divider,
            error = colors.error,
            inverseSurface = colors.text,
            inverseOnSurface = colors.background,
        )
    } else {
        lightColorScheme(
            primary = colors.text,
            onPrimary = colors.background,
            secondary = colors.text,
            onSecondary = colors.background,
            background = colors.background,
            onBackground = colors.text,
            surface = colors.background,
            onSurface = colors.text,
            surfaceVariant = colors.surface,
            onSurfaceVariant = colors.textSecondary,
            surfaceContainerLow = colors.background,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.background,
            surfaceContainerHighest = colors.surface,
            outline = colors.textSecondary,
            outlineVariant = colors.divider,
            error = colors.error,
            inverseSurface = colors.text,
            inverseOnSurface = colors.background,
        )
    }
    val type = DefaultTypography
    CompositionLocalProvider(
        LocalFrequencyColors provides colors,
        LocalFrequencyTypography provides type,
    ) {
        MaterialTheme(
            colorScheme = materialColors,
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

object FrequencyTheme {
    val colors: FrequencyColors
        @Composable @ReadOnlyComposable get() = LocalFrequencyColors.current

    val type: FrequencyTypography
        @Composable @ReadOnlyComposable get() = LocalFrequencyTypography.current
}

/** A copy of this style in [color]. */
fun TextStyle.withColor(color: Color) = copy(color = color)
