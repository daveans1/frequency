package com.daveans.frequency.feature.browse

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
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
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Shelf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal class AlbumViewModel(private val id: String, private val deps: BrowseDependencies) : ViewModel() {
    private val loader = PageLoader(viewModelScope) { deps.youTube.album(id) }
    val page: StateFlow<Load<AlbumPage>> = loader.page
    val refreshing: StateFlow<Boolean> = loader.refreshing
    val saved: StateFlow<Boolean> = deps.library.isAlbumSaved(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init { load() }

    fun load() = loader.load()

    fun refresh() = loader.refresh()

    fun toggleSaved() {
        val album = (page.value as? Load.Ready)?.value?.album ?: return
        viewModelScope.launch { deps.library.setAlbumSaved(album, !saved.value) }
    }
}

@Composable
internal fun AlbumScreen(id: String, deps: BrowseDependencies, onBack: () -> Unit) {
    val viewModel = viewModel(key = "album-$id") { AlbumViewModel(id, deps) }
    val load by viewModel.page.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val actions = LocalMusicActions.current

    PageFrame(onBack = onBack, refreshing = refreshing, onRefresh = viewModel::refresh) {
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
                        page.album.year?.toString(),
                        pluralStringResource(R.plurals.browse_song_count, page.songs.size, page.songs.size),
                    ).joinToString(" • ")
                    CollectionHeader(
                        title = page.album.title,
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
