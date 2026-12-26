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
    /** The mini player's card: its cover's corner and the room around that. */
    val DockCornerRadius = 22.dp
    val DockTabsHeight = 64.dp
    /** The tabs of a phone held sideways, in a bar down its start edge. */
    val SideBarWidth = 76.dp
    /** Beside the mini player's card. */
    val DockMargin = 10.dp

    /** Between the mini player's card and the tab bar. */
    val MiniPlayerGap = 8.dp

    /** Space under every scrolling list so the last row is never hidden behind the tab bar. */
    val DockClearance = DockTabsHeight + MiniPlayerGap

    /** What the mini player adds to that: its card and the gap under it. */
    val MiniPlayerHeight = 66.dp + MiniPlayerGap
}

/**
 * The space the dock currently takes at the bottom (more once the mini player shows).
 * Every scrolling list adds it as bottom padding.
 */
val LocalDockClearance = androidx.compose.runtime.compositionLocalOf { FrequencyDimens.DockClearance }
