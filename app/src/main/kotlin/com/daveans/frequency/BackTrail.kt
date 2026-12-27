package com.daveans.frequency

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue

/**
 * What Back needs beyond the back stack, so it returns to the page the person was on (David's
 * request, 26 December 2026): the tabs they came through.
 *
 * Each tab keeps its own pages. Back goes through those first, then to the tab before it.
 */
internal class BackTrail private constructor(tabs: List<TopLevel>) {
    constructor() : this(emptyList())

    private var tabs by mutableStateOf(tabs)

    val hasEarlierTab: Boolean get() = tabs.isNotEmpty()

    /** The person went from [from] to [to]. Each tab is kept once, so Back always runs out. */
    fun switchedTab(from: TopLevel, to: TopLevel) {
        if (from != to) tabs = tabs - from - to + from
    }

    /** The tab to go back to, or null when this is where the person started. */
    fun previousTab(): TopLevel? {
        val last = tabs.lastOrNull() ?: return null
        tabs = tabs.dropLast(1)
        return last
    }

    fun forgetTabs() {
        tabs = emptyList()
    }

    companion object {
        val Saver: Saver<BackTrail, Any> = listSaver(
            save = { trail -> trail.tabs.map { it.name } },
            restore = { tabs -> BackTrail(tabs.map(TopLevel::valueOf)) },
        )
    }
}
