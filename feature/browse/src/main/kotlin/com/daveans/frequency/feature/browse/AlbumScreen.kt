package com.daveans.frequency.feature.browse

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.music.CollectionHeader
import com.daveans.frequency.core.design.music.CollectionPlaceholder
import com.daveans.frequency.core.design.music.CoverStyle
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.ShareLinks
import com.daveans.frequency.core.design.music.ShelfRow
import com.daveans.frequency.core.design.music.SongListRow
import com.daveans.frequency.core.design.music.longPress
import com.daveans.frequency.core.design.music.open
import com.daveans.frequency.core.innertube.AlbumPage
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Shelf
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class AlbumViewModel(private val id: String, private val deps: BrowseDependencies) : ViewModel() {
    private val _offline = MutableStateFlow(false)

    /** The page was built from downloads because YouTube couldn't be reached. */
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    private val loader = PageLoader(viewModelScope) {
        try {
            deps.youTube.album(id).also { page ->
                _offline.value = false
                withContext(Dispatchers.IO) { deps.offlinePages.saveAlbum(page) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            offlinePage()?.also { _offline.value = true } ?: throw e
        }
    }
    val page: StateFlow<Load<AlbumPage>> = loader.page
    val refreshing: StateFlow<Boolean> = loader.refreshing
    val saved: StateFlow<Boolean> = deps.library.isAlbumSaved(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _released = MutableStateFlow<LocalDate?>(null)

    /** The day a single came out. The page itself only gives the year; the song knows the rest. */
    val released: StateFlow<LocalDate?> = _released.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            val single = page.filterIsInstance<Load.Ready<AlbumPage>>().first().value
            val song = single.songs.singleOrNull() ?: return@launch
            if (offline.value) return@launch
            _released.value = deps.youTube.songFacts(song.id, creditsId = song.songVersionId).releaseDate
                ?.takeIf { single.album.year == null || it.year == single.album.year }
        }
    }

    fun load() = loader.load()

    fun refresh() = loader.refresh()

    /** The album from its downloaded songs, for when YouTube can't be reached. */
    private suspend fun offlinePage(): AlbumPage? {
        val downloaded = deps.downloads.done().first()
        val saved = deps.library.savedAlbums().first().firstOrNull { it.id == id }
        return withContext(Dispatchers.IO) { deps.offlinePages.album(id, downloaded, saved) }
    }

    fun toggleSaved() {
        val album = (page.value as? Load.Ready)?.value?.album ?: return
        viewModelScope.launch { deps.library.setAlbumSaved(album, !saved.value) }
    }
}

@Composable
internal fun AlbumScreen(id: String, deps: BrowseDependencies, onBack: () -> Unit) {
    val viewModel = viewModel(key = "album-$id") { AlbumViewModel(id, deps) }
    val loaded by viewModel.page.collectAsStateWithLifecycle()
    val load = loaded.onceOpened()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val released by viewModel.released.collectAsStateWithLifecycle()
    val actions = LocalMusicActions.current

    val album = (load as? Load.Ready)?.value?.album

    PageFrame(
        onBack = onBack,
        ready = load is Load.Ready,
        refreshing = refreshing,
        onRefresh = viewModel::refresh,
        actions = {
            if (album != null) {
                FrequencyIconButton(Icons.Rounded.MoreVert, stringResource(R.string.browse_more), {
                    actions.showItemOptions(AlbumItem(album), fromPage = true)
                })
            }
        },
    ) {
        when (val state = load) {
            Load.Loading -> item { CollectionPlaceholder() }
            Load.Failed -> item {
                ErrorState(stringResource(R.string.browse_load_failed), stringResource(R.string.browse_try_again), viewModel::load)
            }
            is Load.Ready -> {
                val page = state.value
                val source = QueueSource(page.album.title, QueueSource.Kind.Album, page.album.id)
                item(key = "header") {
                    val details = listOfNotNull(
                        page.album.artists.joinToString(", ") { it.name }.ifEmpty { null },
                        released?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) ?: page.album.year?.toString(),
                        if (offline) {
                            pluralStringResource(R.plurals.browse_offline_song_count, page.songs.size, page.songs.size)
                        } else {
                            pluralStringResource(R.plurals.browse_song_count, page.songs.size, page.songs.size)
                        },
                    ).joinToString(" • ")
                    CollectionHeader(
                        title = page.album.title,
                        source = source,
                        details = details,
                        coverUrls = listOf(page.album.thumbnailUrl),
                        coverStyle = CoverStyle.Square,
                        onPlay = { actions.play(page.songs, 0, source) }.takeIf { page.songs.isNotEmpty() },
                        onShuffle = { actions.play(page.songs, 0, source, shuffle = true) }.takeIf { page.songs.size > 1 },
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        DownloadAllButton(page.songs)
                        FrequencyIconButton(
                            if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            stringResource(if (saved) R.string.browse_saved else R.string.browse_save),
                            viewModel::toggleSaved,
                        )
                        FrequencyIconButton(Icons.Rounded.Share, stringResource(R.string.browse_share), {
                            actions.share(page.album.title, page.playlistId?.let(ShareLinks::playlist) ?: ShareLinks.album(page.album.id))
                        })
                    }
                }
                itemsIndexed(page.songs, key = { i, s -> "song-$i-${s.id}" }) { index, song ->
                    SongListRow(
                        song = song,
                        onClick = { actions.play(page.songs, index, source) },
                        onMore = { actions.showSongOptions(song) },
                        showCover = false,
                        number = index + 1,
                    )
                }
                if (page.otherVersions.isNotEmpty()) {
                    item(key = "versions") {
                        ShelfRow(
                            shelf = Shelf(stringResource(R.string.browse_other_versions), page.otherVersions),
                            onItemClick = { actions.open(it, page.otherVersions) },
                            onItemLongClick = actions::longPress,
                            horizontalPadding = 0.dp,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                }
            }
        }
    }
}
