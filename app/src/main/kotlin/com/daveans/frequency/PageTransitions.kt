package com.daveans.frequency

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import com.daveans.frequency.core.design.component.PageOpenings
import com.daveans.frequency.core.design.theme.FrequencyMotion

private typealias PageChange = AnimatedContentTransitionScope<NavBackStackEntry>

/**
 * How one page replaces another. Tabs crossfade. A page opened from a cover or card grows out of it
 * and shrinks back into it (OpeningPage draws that itself, so here it has no transition of its
 * own). Any other page slides [shiftPx] from the end edge while fading.
 */
internal class PageTransitions(private val openings: PageOpenings, private val shiftPx: Int) {
    fun enter(change: PageChange): EnterTransition = with(change) {
        when {
            betweenTabs() -> fadeIn(FrequencyMotion.short())
            openings.moves(page = targetState.id, other = initialState.id) -> EnterTransition.None
            else -> fadeIn(FrequencyMotion.enter()) + slideInHorizontally(FrequencyMotion.enter()) { shiftPx }
        }
    }

    fun exit(change: PageChange): ExitTransition = with(change) {
        if (betweenTabs()) {
            fadeOut(FrequencyMotion.short())
        } else {
            openings.behindOpening(fromId = initialState.id, toId = targetState.id)
                ?: fadeOut(FrequencyMotion.exit(FrequencyMotion.SHORT))
        }
    }

    fun popEnter(change: PageChange): EnterTransition = with(change) {
        openings.behindClosing(fromId = initialState.id, toId = targetState.id) ?: fadeIn(FrequencyMotion.enter())
    }

    fun popExit(change: PageChange): ExitTransition = with(change) {
        if (openings.moves(page = initialState.id, other = targetState.id)) {
            ExitTransition.None
        } else {
            fadeOut(FrequencyMotion.exit()) + slideOutHorizontally(FrequencyMotion.exit()) { shiftPx }
        }
    }

    private fun PageChange.betweenTabs() = initialState.destination.isAnyTab() && targetState.destination.isAnyTab()
}
