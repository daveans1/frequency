package com.daveans.frequency.feature.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.bounceIn
import com.daveans.frequency.core.design.music.ItemTile
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.LocalNotInterested
import com.daveans.frequency.core.design.music.ShelfPlaceholder
import com.daveans.frequency.core.design.music.SongListRow
import com.daveans.frequency.core.design.music.longPress
import com.daveans.frequency.core.design.music.open
import com.daveans.frequency.core.design.theme.tilesAcross
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import com.daveans.frequency.core.model.without
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * A shelf on its own page. [key] finds the shelf the person tapped (kept in memory, see
 * [OpenShelves]); [browseId] is YouTube Music's fuller page behind it, when there is one.
 */
@Serializable
data class ShelfRoute(
    val key: String,
    val title: String,
    val browseId: String? = null,
    val params: String? = null,
    /** Keep what was marked "Not interested": the shelf is from a page the person went to anyway. */
    val showHidden: Boolean = false,
)

/** Shelves opened with "See all", by key, so the page can show them at once without a reload. */
object OpenShelves {
    private val shelves = mutableMapOf<String, Shelf>()

    fun put(shelf: Shelf): String = UUID.randomUUID().toString().also { key ->
        synchronized(shelves) {
            if (shelves.size > 20) shelves.clear()
            shelves[key] = shelf
        }
    }

    fun get(key: String): Shelf? = synchronized(shelves) { shelves[key] }
}

internal class ShelfViewModel(private val route: ShelfRoute, private val deps: BrowseDependencies) : ViewModel() {
    private val known = OpenShelves.get(route.key)
    private val _page = MutableStateFlow<Load<Shelf>>(known?.let { Load.Ready(it) } ?: Load.Loading)
    val page: StateFlow<Load<Shelf>> = _page.asStateFlow()

    /** Songs like the shelf's own, after them, when a shelf of songs has no fuller page behind it. */
    private val _related = MutableStateFlow<List<Song>>(emptyList())
    val related: StateFlow<List<Song>> = _related.asStateFlow()
    private var relatedJob: Job? = null

    init { load() }

    private fun loadRelated() {
        if (relatedJob != null) return
        val shelf = (_page.value as? Load.Ready)?.value ?: return
        val songs = shelf.items.filterIsInstance<SongItem>().map { it.song }
        if (songs.isEmpty() || songs.size != shelf.items.size || songs.size >= ENOUGH) return
        val have = songs.mapTo(HashSet()) { it.id }
        relatedJob = viewModelScope.launch {
            // Radios of the first two songs, taken in turns, so the list leans on the whole shelf.
            val radios = songs.take(2).map { seed ->
                runCatching { deps.youTube.radio(seed.id).items }.getOrDefault(emptyList())
            }
            val out = LinkedHashMap<String, Song>()
            var i = 0
            while (out.size < ENOUGH && radios.any { i < it.size }) {
                radios.forEach { radio -> radio.getOrNull(i)?.takeIf { it.id !in have }?.let { out.putIfAbsent(it.id, it) } }
                i++
            }
            _related.value = out.values.toList()
        }
    }

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    fun refresh() {
        val browseId = route.browseId ?: return
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            runCatching { deps.youTube.shelfPage(browseId, route.params) }
                .onSuccess { full -> fuller(full)?.let { _page.value = Load.Ready(it) } }
            _refreshing.value = false
        }
    }

    fun load() {
        val browseId = route.browseId
        if (browseId == null) {
            if (known == null) _page.value = Load.Failed else loadRelated()
            return
        }
        if (known == null) _page.value = Load.Loading
        viewModelScope.launch {
            runCatching { deps.youTube.shelfPage(browseId, route.params) }
                .onSuccess { full ->
                    val page = fuller(full)
                    if (page != null) _page.value = Load.Ready(page) else if (known == null) _page.value = Load.Failed
                }
                .onFailure { if (known == null) _page.value = Load.Failed }
            loadRelated()
        }
    }

    private companion object {
        /** A shelf this long is full enough without songs like it. */
        const val ENOUGH = 50
    }

    /**
     * The fuller page, when it really is more of the same shelf. The link behind "More" sometimes
     * leads somewhere else (Recaps led to the person's own uploads), so a page that shares nothing
     * with the shelf, or has fewer items, leaves the shelf as it was.
     */
    private fun fuller(full: Shelf): Shelf? {
        if (full.items.isEmpty()) return null
        val shelf = known ?: return full
        val knownIds = shelf.items.mapTo(HashSet()) { it.id }
        val overlaps = full.items.any { it.id in knownIds }
        return full.takeIf { overlaps && it.items.size >= shelf.items.size }
    }
}

@Composable
internal fun ShelfScreen(route: ShelfRoute, deps: BrowseDependencies, onBack: () -> Unit) {
    val viewModel = viewModel(key = "shelf-${route.key}") { ShelfViewModel(route, deps) }
    val load by viewModel.page.collectAsStateWithLifecycle()
    val title = (load as? Load.Ready)?.value?.title?.ifBlank { null } ?: route.title

    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val hidden = if (route.showHidden) NotInterested.NONE else LocalNotInterested.current
    val allRelated by viewModel.related.collectAsStateWithLifecycle()
    val related = remember(allRelated, hidden) { allRelated.without(hidden) }
    val relatedTitle = stringResource(R.string.browse_more_like_these)
    val columns = tilesAcross(upright = 2, wide = 125.dp)
    PageFrame(
        onBack = onBack,
        ready = load is Load.Ready,
        title = title,
        refreshing = refreshing,
        onRefresh = viewModel::refresh.takeIf { route.browseId != null },
    ) {
        when (val state = load) {
            Load.Loading -> items(3) { ShelfPlaceholder(horizontalPadding = 0.dp) }
            Load.Failed -> item {
                ErrorState(stringResource(R.string.browse_load_failed), stringResource(R.string.browse_try_again), viewModel::load)
            }
            is Load.Ready -> {
                shelfItems(state.value.without(hidden).items, QueueSource(title, QueueSource.Kind.Mood, null), columns)
                if (related.isNotEmpty()) {
                    item(key = "related-header") { SectionHeader(title = relatedTitle, modifier = Modifier.padding(top = 16.dp)) }
                    val source = QueueSource(relatedTitle, QueueSource.Kind.Mood, null)
                    itemsIndexed(related, key = { i, song -> "related-$i-${song.id}" }) { i, song ->
                        val actions = LocalMusicActions.current
                        SongListRow(
                            song = song,
                            onClick = { actions.play(related, i, source) },
                            onMore = { actions.showSongOptions(song) },
                        )
                    }
                }
            }
        }
    }
}

/** Songs as a list; albums, playlists and artists as a grid of [columns]. */
private fun LazyListScope.shelfItems(all: List<BrowseItem>, source: QueueSource, columns: Int) {
    val songs = all.filterIsInstance<SongItem>()
    if (songs.size == all.size) {
        val list = songs.map { it.song }
        itemsIndexed(list, key = { i, song -> "song-$i-${song.id}" }) { i, song ->
            val actions = LocalMusicActions.current
            SongListRow(
                song = song,
                onClick = { actions.play(list, i, source) },
                onMore = { actions.showSongOptions(song) },
                modifier = Modifier.bounceIn(i),
            )
        }
        return
    }
    val rows = all.chunked(columns)
    itemsIndexed(rows, key = { i, row -> "row-$i-${row.first().id}" }) { i, row ->
        val actions = LocalMusicActions.current
        BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            val gap = 12.dp
            val width = (maxWidth - gap * (columns - 1)) / columns
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEachIndexed { column, item ->
                    ItemTile(
                        item = item,
                        onClick = { actions.open(item, all, source) },
                        onLongClick = { actions.longPress(item) },
                        width = width,
                        modifier = Modifier.bounceIn(i * columns + column),
                    )
                }
            }
        }
    }
}
