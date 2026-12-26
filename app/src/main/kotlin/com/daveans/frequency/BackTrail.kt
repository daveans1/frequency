package com.daveans.frequency

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue

/** What lay over a page when the person left it: the player, perhaps with its comments open. */
internal enum class Overlay { None, Player, Comments }

/**
 * What Back needs beyond the back stack, so it returns to exactly where the person was (David's
 * request, 26 December 2026): the tabs they came through, and the player when a page was opened
 * from it.
 *
 * Each tab keeps its own pages. Back goes through those first, then to the tab before it.
 */
internal class BackTrail private constructor(tabs: List<TabVisit>, pages: Map<String, OpenedPage>) {
    constructor() : this(emptyList(), emptyMap())

    private data class TabVisit(val tab: TopLevel, val overlay: Overlay)

    private data class OpenedPage(val fromId: String, val overlay: Overlay)

    private var tabs by mutableStateOf(tabs)
    private val pages = LinkedHashMap(pages)

    val hasEarlierTab: Boolean get() = tabs.isNotEmpty()

    /** The person went from [from] to [to]. Each tab is kept once, so Back always runs out. */
    fun switchedTab(from: TopLevel, to: TopLevel, overlay: Overlay) {
        if (from == to) return
        tabs = tabs.filter { it.tab != from && it.tab != to } + TabVisit(from, overlay)
    }

    /** The tab to go back to and what lay over it, or null when this is where the person started. */
    fun previousTab(): Pair<TopLevel, Overlay>? {
        val last = tabs.lastOrNull() ?: return null
        tabs = tabs.dropLast(1)
        return last.tab to last.overlay
    }

    fun forgetTabs() {
        tabs = emptyList()
    }

    /** [pageId] was opened over the page [fromId] with [overlay] on it. Ids are the back stack entries'. */
    fun openedPage(pageId: String, fromId: String, overlay: Overlay) {
        if (overlay == Overlay.None || pageId == fromId) return
        pages[pageId] = OpenedPage(fromId, overlay)
        if (pages.size > MAX_PAGES) pages.remove(pages.keys.first())
    }

    /** Back went from [pageId] to [toId]: what to put back over it. */
    fun leftPage(pageId: String, toId: String): Overlay {
        if (pages[pageId]?.fromId != toId) return Overlay.None
        return pages.remove(pageId)!!.overlay
    }

    companion object {
        private const val MAX_PAGES = 32

        val Saver: Saver<BackTrail, Any> = listSaver(
            save = { trail ->
                listOf(
                    ArrayList(trail.tabs.flatMap { listOf(it.tab.name, it.overlay.name) }),
                    ArrayList(trail.pages.flatMap { (id, page) -> listOf(id, page.fromId, page.overlay.name) }),
                )
            },
            restore = { (tabs, pages) ->
                BackTrail(
                    tabs.chunked(2).map { (tab, overlay) -> TabVisit(TopLevel.valueOf(tab), Overlay.valueOf(overlay)) },
                    pages.chunked(3).associate { (id, from, overlay) -> id to OpenedPage(from, Overlay.valueOf(overlay)) },
                )
            },
        )
    }
}
