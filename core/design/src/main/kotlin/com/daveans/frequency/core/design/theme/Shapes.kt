package com.daveans.frequency.core.design.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Corner sizes: 14 to 24 dp on cards and sheets, pills for chips and buttons. */
object FrequencyShapes {
    val Small = RoundedCornerShape(14.dp)
    val Card = RoundedCornerShape(20.dp)
    val Sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val Dock = RoundedCornerShape(FrequencyDimens.DockCornerRadius)
    val Pill = RoundedCornerShape(percent = 50)
}

/** Spacing and sizes used across screens. */
object FrequencyDimens {
    val ScreenPadding = 20.dp
    val MinTouchTarget = 48.dp
    val DockCornerRadius = 24.dp
    val DockTabsHeight = 64.dp
    val DockMargin = 12.dp

    /** Space under every scrolling list so the last row is never hidden behind the dock. */
    val DockClearance = DockTabsHeight + DockMargin * 2

    /** Extra height the dock gains when the mini player is in it. */
    val MiniPlayerHeight = 62.dp
}

/**
 * The space the dock currently takes at the bottom (more once the mini player shows).
 * Every scrolling list adds it as bottom padding.
 */
val LocalDockClearance = androidx.compose.runtime.compositionLocalOf { FrequencyDimens.DockClearance }
