package com.daveans.frequency.core.design.component

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

/**
 * Keeps what is in a bottom sheet clear of the navigation bar and the camera's cutout. On a phone
 * held sideways those are at the sides, where a sheet in the middle of the screen often doesn't
 * reach: only the part of them that is over the sheet counts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Modifier.sheetBarsPadding(): Modifier {
    val beside = ((LocalConfiguration.current.screenWidthDp.dp - BottomSheetDefaults.SheetMaxWidth) / 2).coerceAtLeast(0.dp)
    val sides = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    return windowInsetsPadding(
        WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).union(sides.exclude(WindowInsets(left = beside, right = beside))),
    )
}
