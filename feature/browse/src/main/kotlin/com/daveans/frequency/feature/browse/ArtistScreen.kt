package com.daveans.frequency.feature.browse

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.music.CollectionHeader
import com.daveans.frequency.core.design.music.CollectionPlaceholder
import com.daveans.frequency.core.design.music.CoverStyle
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.LocalNotInterested
import com.daveans.frequency.core.design.music.SeeAllButton
import com.daveans.frequency.core.design.music.ShareLinks
import com.daveans.frequency.core.design.music.ShelfRow
import com.daveans.frequency.core.design.music.SongListRow
import com.daveans.frequency.core.design.music.longPress
import com.daveans.frequency.core.design.music.open
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.ArtistPage
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.SongItem
import com.daveans.frequency.core.model.without
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal class ArtistViewModel(private val id: String, private val deps: BrowseDependencies) : ViewModel() {
    private val loader = PageLoader(viewModelScope) { deps.youTube.artist(id) }
    val page: StateFlow<Load<ArtistPage>> = loader.page
    val refreshing: StateFlow<Boolean> = loader.refreshing
    val saved: StateFlow<Boolean> = deps.library.isArtistSaved(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init { load() }

    fun load() = loader.load()

    fun refresh() = loader.refresh()

    fun toggleSaved() {
        val artist = (page.value as? Load.Ready)?.value?.artist ?: return
        viewModelScope.launch { deps.library.setArtistSaved(artist, !saved.value) }
    }
}

@Composable
internal fun ArtistScreen(id: String, deps: BrowseDependencies, onBack: () -> Unit) {
    val viewModel = viewModel(key = "artist-$id") { ArtistViewModel(id, deps) }
    val loaded by viewModel.page.collectAsStateWithLifecycle()
    val load = loaded.onceOpened()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val actions = LocalMusicActions.current

    val hidden = LocalNotInterested.current.onArtist(id)
    val artist = (load as? Load.Ready)?.value?.artist

    PageFrame(
        onBack = onBack,
        ready = load is Load.Ready,
        refreshing = refreshing,
        onRefresh = viewModel::refresh,
        actions = {
            if (artist != null) {
                FrequencyIconButton(Icons.Rounded.MoreVert, stringResource(R.string.browse_more), {
                    actions.showItemOptions(ArtistItem(artist), fromPage = true)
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
                val source = QueueSource(page.artist.name, QueueSource.Kind.Artist, page.artist.id)
                val topSongs = page.topSongs.without(hidden)
                item(key = "header") {
                    CollectionHeader(
                        title = page.artist.name,
                        source = source,
                        details = page.artist.subtitle,
                        coverUrls = listOf(page.artist.thumbnailUrl),
                        coverStyle = CoverStyle.Round,
                        onPlay = { actions.play(topSongs, 0, source) }.takeIf { topSongs.isNotEmpty() },
                        onShuffle = {
                            val shuffleId = page.shufflePlaylistId
                            if (shuffleId != null) actions.playPlaylist(shuffleId, source, shuffle = true)
                            else actions.play(topSongs, 0, source, shuffle = true)
                        }.takeIf { topSongs.isNotEmpty() || page.shufflePlaylistId != null },
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        FrequencyIconButton(
                            if (saved) Icons.Rounded.PersonRemove else Icons.Rounded.PersonAdd,
                            stringResource(if (saved) R.string.browse_following else R.string.browse_follow),
                            viewModel::toggleSaved,
                        )
                        page.radioPlaylistId?.let { radioId ->
                            FrequencyIconButton(Icons.Rounded.Radio, stringResource(R.string.browse_start_radio), {
                                actions.playPlaylist(radioId, source.copy(kind = QueueSource.Kind.Radio))
                            })
                        }
                        FrequencyIconButton(Icons.Rounded.Share, stringResource(R.string.browse_share), {
                            actions.share(page.artist.name, ShareLinks.artist(page.artist.id))
                        })
                    }
                }
                if (topSongs.isNotEmpty()) {
                    item(key = "top-songs") {
                        val title = stringResource(R.string.browse_top_songs)
                        SectionHeader(
                            title,
                            action = page.topSongsMoreId?.let { moreId ->
                                {
                                    // All their songs, usually a playlist YouTube Music keeps for the artist.
                                    SeeAllButton(title) {
                                        actions.openShelf(
                                            Shelf(
                                                title = "$title · ${page.artist.name}",
                                                items = topSongs.map(::SongItem),
                                                moreBrowseId = moreId,
                                                moreParams = page.topSongsMoreParams,
                                            ),
                                        )
                                    }
                                }
                            },
                        )
                    }
                    itemsIndexed(topSongs, key = { i, s -> "song-$i-${s.id}" }) { index, song ->
                        SongListRow(
                            song = song,
                            onClick = { actions.play(topSongs, index, source) },
                            onMore = { actions.showSongOptions(song) },
                            subtitle = song.album?.title ?: song.artistsText,
                        )
                    }
                }
                page.shelves.without(hidden).forEachIndexed { i, shelf ->
                    item(key = "shelf-$i") {
                        ShelfRow(
                            shelf = shelf,
                            onItemClick = { actions.open(it, shelf.items, source) },
                            onItemLongClick = actions::longPress,
                            horizontalPadding = 0.dp,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                }
                page.description?.takeIf { it.isNotBlank() }?.let { about ->
                    item(key = "about") { AboutText(about, Modifier.padding(top = 20.dp)) }
                }
            }
        }
    }
}

/** The artist's About: six lines, then "Read more" opens the rest (tap again to fold it). */
@Composable
private fun AboutText(text: String, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // Kept, so the page is as long as it was when the person comes back to its end.
    var overflows by rememberSaveable { mutableStateOf(false) }
    val colors = FrequencyTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .clickable(enabled = overflows || expanded, role = Role.Button) { expanded = !expanded }
            .animateContentSize(),
    ) {
        Text(stringResource(R.string.artist_about), style = FrequencyTheme.type.title, color = colors.text)
        Text(
            text,
            style = FrequencyTheme.type.body,
            color = colors.textSecondary,
            maxLines = if (expanded) Int.MAX_VALUE else 6,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
            modifier = Modifier.padding(top = 8.dp),
        )
        if (overflows || expanded) {
            Text(
                stringResource(if (expanded) R.string.artist_about_less else R.string.artist_about_more),
                style = FrequencyTheme.type.label,
                color = colors.text,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}
