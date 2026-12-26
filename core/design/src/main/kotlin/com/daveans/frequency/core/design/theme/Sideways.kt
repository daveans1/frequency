package com.daveans.frequency.core.design.theme

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Whether the app is on a phone held sideways: wide, and too low for what is stacked when it is
 * upright. Things then go beside each other instead. A tablet, or a narrow half of a split
 * screen, is not sideways and keeps the upright layout. See docs/DESIGN.md › Held sideways.
 */
@Composable
@ReadOnlyComposable
fun isSideways(): Boolean = LocalConfiguration.current.isSideways

val Configuration.isSideways: Boolean
    get() = screenHeightDp < LOW && screenWidthDp >= LOW

/** Lower than this doesn't hold a cover with the player's controls under it. */
private const val LOW = 480
