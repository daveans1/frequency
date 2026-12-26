package com.daveans.frequency.feature.player

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * On a phone held sideways, the player's own sheets (Up next, Comments) come up over the controls
 * only, at the end of the screen, so the cover stays in view beside them.
 */

/** For a sheet's modifier: puts it at the end of the screen instead of in the middle. */
internal val SideSheet: Modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.End)

/** The side sheet's insets: only what is at the end, such as a navigation bar there. */
internal val sideSheetInsets: WindowInsets
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.End)

/** The side sheet's width, about a phone's and never much over half the screen, with whatever the insets take on top. */
@Composable
internal fun sideSheetWidth(): Dp =
    minOf(384.dp, LocalConfiguration.current.screenWidthDp.dp * 0.55f) + sideSheetInsets.asPaddingValues().calculateEndPadding(LocalLayoutDirection.current)
