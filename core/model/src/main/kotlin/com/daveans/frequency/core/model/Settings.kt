package com.daveans.frequency.core.model

/** How the app picks light or dark. */
enum class ThemeMode { System, Light, Dark }

/** The person's settings as the screens see them. Stored by core:datastore. */
data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val tintPlayerFromCover: Boolean = true,
    val commentDotsOnSeekBar: Boolean = true,
    val hasFinishedWelcome: Boolean = false,
)
