package com.daveans.frequency.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.database.LocalPlaylist
import com.daveans.frequency.core.database.SavedPlaylist
import com.daveans.frequency.core.design.component.AccountAvatarButton
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.FrequencyMenu
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.RefreshBox
import com.daveans.frequency.core.design.component.TabHeader
import com.daveans.frequency.core.design.component.pullLead
import com.daveans.frequency.core.design.component.rememberPageListState
import com.daveans.frequency.core.design.component.rememberPageSource
import com.daveans.frequency.core.design.music.BrowseItemRow
import com.daveans.frequency.core.design.music.LocalDownloads
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.NowPlayingGlow
import com.daveans.frequency.core.design.music.nowPlayingGlow
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.model.Album
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.Artist
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.Playlist
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.QueueSource
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object LibraryRoute

/** The id that opens Liked songs on the playlist page. */
const val LIKED_PLAYLIST_ID = "liked"

/** Two-way sync of the library with YouTube Music; pull to refresh runs it while signed in. */
interface LibrarySync {
    val signedIn: StateFlow<Boolean>
    val syncing: StateFlow<Boolean>
    fun syncNow()
}

fun NavGraphBuilder.libraryScreen(
    library: LibraryRepository,
    sync: LibrarySync,
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
    tabBack: @Composable () -> Unit = {},
) {
    composable<LibraryRoute> {
        tabBack()
        val viewModel = viewModel { LibraryViewModel(library) }
        LibraryScreen(viewModel = viewModel, library = library, sync = sync, onOpenAccount = onOpenAccount, onFindMusic = onFindMusic)
    }
}

/** Everything the Library page lists. */
internal data class LibraryContents(
    val likedCount: Int,
    val localPlaylists: List<LocalPlaylist>,
    val savedPlaylists: List<SavedPlaylist>,
    val albums: List<Album>,
    val artists: List<Artist>,
) {
    val isEmpty get() = likedCount == 0 && localPlaylists.isEmpty() && savedPlaylists.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

internal class LibraryViewModel(library: LibraryRepository) : ViewModel() {
    /** Null until all of it is read. Kept while another page is on top, so Back finds the list as it was. */
    val contents: StateFlow<LibraryContents?> = combine(
        library.likedCount(),
        library.playlists(),
        library.savedPlaylists(),
        library.savedAlbums(),
        library.savedArtists(),
        ::LibraryContents,
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private enum class LibraryFilter { All, Playlists, Albums, Artists }

/** One row of the library list, whatever its kind. */
private sealed interface Entry {
    val key: String
    data class Local(val playlist: LocalPlaylist) : Entry { override val key get() = "local-${playlist.id}" }
    data class SavedList(val saved: SavedPlaylist) : Entry { override val key get() = "pl-${saved.playlist.id}" }
    data class SavedAlbum(val album: Album) : Entry { override val key get() = "al-${album.id}" }
    data class SavedArtist(val artist: Artist) : Entry { override val key get() = "ar-${artist.id}" }
}

@Composable
internal fun LibraryScreen(
    viewModel: LibraryViewModel,
    library: LibraryRepository,
    sync: LibrarySync,
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contents by viewModel.contents.collectAsStateWithLifecycle()
    val likedCount = contents?.likedCount ?: 0
    val signedIn by sync.signedIn.collectAsStateWithLifecycle()
    val syncing by sync.syncing.collectAsStateWithLifecycle()
    val actions = LocalMusicActions.current
    val scope = rememberCoroutineScope()
    val pad = FrequencyDimens.ScreenPadding
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.All) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<LocalPlaylist?>(null) }
    var deleting by remember { mutableStateOf<LocalPlaylist?>(null) }
    val removedLabel = stringResource(R.string.library_removed)
    val downloadedCount = LocalDownloads.current.states.values.count { it == DownloadState.Done }
    val yourPlaylist = stringResource(R.string.library_your_playlist)

    val entries = buildList {
        val shown = contents ?: return@buildList
        if (filter == LibraryFilter.All || filter == LibraryFilter.Playlists) {
            shown.localPlaylists.forEach { add(Entry.Local(it)) }
            shown.savedPlaylists.forEach { add(Entry.SavedList(it)) }
        }
        if (filter == LibraryFilter.All || filter == LibraryFilter.Albums) shown.albums.forEach { add(Entry.SavedAlbum(it)) }
        if (filter == LibraryFilter.All || filter == LibraryFilter.Artists) shown.artists.forEach { add(Entry.SavedArtist(it)) }
    }
    val listState = rememberPageListState(ready = contents != null)

    // A pull syncs while signed in to YouTube Music; otherwise it only bounces.
    RefreshBox(refreshing = syncing, onRefresh = if (signedIn) sync::syncNow else null, modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
            contentPadding = PaddingValues(bottom = LocalDockClearance.current + 24.dp),
        ) {
            item(key = "header") {
                // The title flows while the library syncs with YouTube Music.
                TabHeader(
                    title = stringResource(R.string.library_title),
                    modifier = Modifier.padding(start = pad, end = 8.dp, top = 8.dp),
                    loading = syncing,
                ) {
                    FrequencyIconButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.library_new_playlist),
                        onClick = { creating = true },
                    )
                    AccountAvatarButton(stringResource(R.string.account_menu), onOpenAccount)
                }
            }
            item(key = "filters") {
                LazyRow(
                    modifier = pullLead(),
                    contentPadding = PaddingValues(horizontal = pad),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(LibraryFilter.entries) { option ->
                        FrequencyChip(
                            label = stringResource(
                                when (option) {
                                    LibraryFilter.All -> R.string.library_filter_all
                                    LibraryFilter.Playlists -> R.string.library_filter_playlists
                                    LibraryFilter.Albums -> R.string.library_filter_albums
                                    LibraryFilter.Artists -> R.string.library_filter_artists
                                },
                            ),
                            selected = filter == option,
                            onClick = { filter = if (filter == option && option != LibraryFilter.All) LibraryFilter.All else option },
                        )
                    }
                }
            }
            item(key = "tiles") {
                Row(
                    modifier = Modifier.padding(horizontal = pad, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CollectionTile(
                        title = stringResource(R.string.library_liked_songs),
                        subtitle = pluralStringResource(R.plurals.library_song_count, likedCount, likedCount),
                        icon = Icons.Rounded.Favorite,
                        playing = { it.isSource(QueueSource("", QueueSource.Kind.LikedSongs)) },
                        onClick = { actions.openPlaylist(LIKED_PLAYLIST_ID) },
                        modifier = Modifier.weight(1f),
                    )
                    CollectionTile(
                        title = stringResource(R.string.library_downloaded),
                        subtitle = pluralStringResource(R.plurals.library_song_count, downloadedCount, downloadedCount),
                        icon = Icons.Rounded.DownloadDone,
                        playing = { it.isSource(QueueSource("", QueueSource.Kind.Downloads)) },
                        onClick = { actions.openDownloads() },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (contents?.isEmpty == true) {
                item(key = "empty") {
                    EmptyState(
                        message = stringResource(R.string.library_empty_title),
                        actionLabel = stringResource(R.string.library_find_music),
                        onAction = onFindMusic,
                        modifier = Modifier.padding(horizontal = pad, vertical = 8.dp),
                    )
                }
            } else if (contents != null && entries.isEmpty()) {
                item(key = "nothing") {
                    Text(
                        stringResource(R.string.library_nothing_here),
                        style = FrequencyTheme.type.body,
                        color = FrequencyTheme.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = pad, vertical = 16.dp),
                    )
                }
            }
            items(entries, key = { it.key }) { entry ->
                val item: BrowseItem = when (entry) {
                    is Entry.Local -> PlaylistItem(
                        Playlist(entry.playlist.id, entry.playlist.title, entry.playlist.songCount, entry.playlist.thumbnailUrl, isLocal = true),
                        author = yourPlaylist,
                    )
                    is Entry.SavedList -> PlaylistItem(entry.saved.playlist, entry.saved.author)
                    is Entry.SavedAlbum -> AlbumItem(entry.album)
                    is Entry.SavedArtist -> ArtistItem(entry.artist)
                }
                var menu by remember { mutableStateOf(false) }
                Box(Modifier.padding(horizontal = pad)) {
                    BrowseItemRow(
                        item = item,
                        onClick = {
                            when (entry) {
                                is Entry.Local -> actions.openPlaylist(entry.playlist.id)
                                is Entry.SavedList -> actions.openPlaylist(entry.saved.playlist.id)
                                is Entry.SavedAlbum -> actions.openAlbum(entry.album.id)
                                is Entry.SavedArtist -> actions.openArtist(entry.artist.id)
                            }
                        },
                        onMore = { menu = true },
                        subtitle = if (entry is Entry.Local) {
                            "$yourPlaylist • " + pluralStringResource(R.plurals.library_song_count, entry.playlist.songCount, entry.playlist.songCount)
                        } else {
                            com.daveans.frequency.core.design.music.itemSubtitle(item)
                        },
                    )
                    Box(Modifier.align(Alignment.TopEnd)) {
                        FrequencyMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (entry is Entry.Local) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.library_rename)) }, onClick = { menu = false; renaming = entry.playlist })
                                DropdownMenuItem(text = { Text(stringResource(R.string.library_delete)) }, onClick = { menu = false; deleting = entry.playlist })
                            } else {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.library_remove)) },
                                    onClick = {
                                        menu = false
                                        scope.launch {
                                            when (entry) {
                                                is Entry.SavedList -> {
                                                    library.setPlaylistSaved(entry.saved.playlist, entry.saved.author, false)
                                                    actions.showMessage(removedLabel) {
                                                        scope.launch { library.setPlaylistSaved(entry.saved.playlist, entry.saved.author, true) }
                                                    }
                                                }
                                                is Entry.SavedAlbum -> {
                                                    library.setAlbumSaved(entry.album, false)
                                                    actions.showMessage(removedLabel) { scope.launch { library.setAlbumSaved(entry.album, true) } }
                                                }
                                                is Entry.SavedArtist -> {
                                                    library.setArtistSaved(entry.artist, false)
                                                    actions.showMessage(removedLabel) { scope.launch { library.setArtistSaved(entry.artist, true) } }
                                                }
                                                is Entry.Local -> Unit
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = stringResource(R.string.library_new_playlist),
            initial = "",
            confirmLabel = stringResource(R.string.library_create),
            onDismiss = { creating = false },
            onConfirm = { name ->
                creating = false
                scope.launch { actions.openPlaylist(library.createPlaylist(name)) }
            },
        )
    }
    renaming?.let { playlist ->
        NameDialog(
            title = stringResource(R.string.library_rename),
            initial = playlist.title,
            confirmLabel = stringResource(R.string.library_save),
            onDismiss = { renaming = null },
            onConfirm = { name ->
                renaming = null
                scope.launch { library.renamePlaylist(playlist.id, name) }
            },
        )
    }
    deleting?.let { playlist ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.library_delete_title, playlist.title)) },
            text = { Text(stringResource(R.string.library_delete_body)) },
            confirmButton = {
                PrimaryButton(stringResource(R.string.library_delete), {
                    deleting = null
                    scope.launch { library.deletePlaylist(playlist.id) }
                })
            },
            dismissButton = { QuietButton(stringResource(R.string.library_cancel), { deleting = null }) },
            containerColor = FrequencyTheme.colors.sheet,
        )
    }
}

/** Asks for a playlist name. Used for New playlist and Rename. */
@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.library_playlist_name)) },
            )
        },
        confirmButton = { PrimaryButton(confirmLabel, { onConfirm(name.trim()) }, enabled = name.isNotBlank()) },
        dismissButton = { QuietButton(stringResource(R.string.library_cancel), onDismiss) },
        containerColor = FrequencyTheme.colors.sheet,
    )
}

@Composable
private fun CollectionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    playing: (NowPlayingGlow) -> Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = rememberPageSource(20.dp)
    Column(
        modifier = modifier
            .then(source.modifier)
            .nowPlayingGlow(20.dp, matches = playing)
            .clip(FrequencyShapes.Card)
            .background(FrequencyTheme.colors.surface)
            .clickable(onClick = source.opening(onClick))
            .padding(16.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(FrequencyShapes.Small)
                .background(FrequencyTheme.colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = FrequencyTheme.colors.onAccentSoft, modifier = Modifier.size(22.dp))
        }
        Box(Modifier.height(14.dp))
        Text(title, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text)
        Text(subtitle, style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
        Box(Modifier.fillMaxWidth())
    }
}
