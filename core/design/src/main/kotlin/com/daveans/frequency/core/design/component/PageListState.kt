package com.daveans.frequency.core.design.component

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * The scroll position of a page's list, kept while another page is over it, so Back returns to
 * exactly the same spot (David's request, 26 December 2026).
 *
 * A list that is drawn before its rows are there forgets where it was: it is too short to scroll
 * that far. So until the page is [ready], its placeholder gets a position of its own, and the kept
 * one is only used once there is something to scroll.
 */
@Composable
fun rememberPageListState(ready: Boolean): LazyListState {
    val kept = rememberLazyListState()
    val placeholder = remember { LazyListState() }
    // Nothing to return to: the page scrolls as usual from the start.
    var placed by remember { mutableStateOf(kept.firstVisibleItemIndex == 0 && kept.firstVisibleItemScrollOffset == 0) }
    if (ready && !placed) {
        placed = true
        // The person has already scrolled what was there: carry on from that instead.
        if (placeholder.firstVisibleItemIndex > 0 || placeholder.firstVisibleItemScrollOffset > 0) {
            kept.requestScrollToItem(placeholder.firstVisibleItemIndex, placeholder.firstVisibleItemScrollOffset)
        }
    }
    return if (placed) kept else placeholder
}
