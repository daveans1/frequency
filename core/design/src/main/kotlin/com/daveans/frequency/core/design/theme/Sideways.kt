package com.daveans.frequency.core.design.theme

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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

/**
 * How many tiles go beside each other on a page: [upright] of them, and as many as fit at about
 * [wide] each on a phone held sideways. Large text needs wider tiles, so then there are fewer.
 */
@Composable
@ReadOnlyComposable
fun tilesAcross(upright: Int, wide: Dp): Int {
    val screen = LocalConfiguration.current
    if (!screen.isSideways) return upright
    val page = screen.screenWidthDp.dp - FrequencyDimens.SideBarWidth - PAGE_EDGES
    return (page / (wide * screen.fontScale.coerceAtLeast(1f))).toInt().coerceAtLeast(upright)
}

private val PAGE_EDGES = 40.dp

/** Lower than this doesn't hold a cover with the player's controls under it. */
private const val LOW = 480
