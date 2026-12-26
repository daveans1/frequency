package com.daveans.frequency.feature.browse

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.FrequencyMenu
import com.daveans.frequency.core.design.component.pageHasOpened
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.bounceIn
import com.daveans.frequency.core.design.component.rememberPageListState
import com.daveans.frequency.core.design.music.CollectionHeader
import com.daveans.frequency.core.design.music.CollectionPlaceholder
import com.daveans.frequency.core.design.music.CoverStyle
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.LocalNotInterested
import com.daveans.frequency.core.design.music.ShareLinks
import com.daveans.frequency.core.design.music.SongListRow
import com.daveans.frequency.core.design.music.SongRowsPlaceholder
import com.daveans.frequency.core.design.music.SongOptionExtra
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.PlaylistPage
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.without
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class PlaylistKind { YouTube, Local, Liked }

internal enum class SongSort { Custom, Title, Artist }

internal data class PlaylistUi(
    val title: String,
    val author: String?,
    val subtitle: String?,
    val coverUrls: List<String?>,
    val songs: List<Song>,
    val page: PlaylistPage? = null,
)

internal class PlaylistViewModel(val id: String, private val deps: BrowseDependencies) : ViewModel() {
    val kind = when {
        id == PlaylistRoute.LIKED -> PlaylistKind.Liked
        LibraryRepository.isLocalPlaylist(id) -> PlaylistKind.Local
        else -> PlaylistKind.YouTube
    }
    private val remote = MutableStateFlow<Load<PlaylistPage>>(Load.Loading)
    private val _offline = MutableStateFlow(false)

    /** A YouTube playlist shown from its downloaded songs because YouTube couldn't be reached. */
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    val ui: StateFlow<Load<PlaylistUi>> = when (kind) {
        PlaylistKind.YouTube -> remote.map { load ->
            when (load) {
                is Load.Ready -> Load.Ready(
                    PlaylistUi(
                        title = load.value.playlist.title,
                        author = load.value.author,
                        subtitle = load.value.subtitle,
                        coverUrls = listOf(load.value.playlist.thumbnailUrl),
                        songs = load.value.songs,
                        page = load.value,
                    ),
                )
                Load.Loading -> Load.Loading
                Load.Failed -> Load.Failed
            }
        }
        PlaylistKind.Local -> combine(deps.library.playlistTitle(id), deps.library.playlistSongs(id)) { title, songs ->
            if (title == null) Load.Failed else Load.Ready(PlaylistUi(title, null, null, songs.map { it.thumbnailUrl }, songs))
        }
        PlaylistKind.Liked -> deps.library.likedSongs().map { songs ->
            Load.Ready(PlaylistUi("", null, null, songs.map { it.thumbnailUrl }, songs))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Load.Loading)

    val saved: StateFlow<Boolean> = (if (kind == PlaylistKind.YouTube) deps.library.isPlaylistSaved(id) else flowOf(false))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        if (kind == PlaylistKind.YouTube) load()
    }

    fun load() {
        remote.value = Load.Loading
        viewModelScope.launch {
            remote.value = runCatching { fetch() }.fold({ Load.Ready(it) }, { Load.Failed })
        }
    }

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Pull to refresh: YouTube playlists load again in place; local lists are always current. */
    fun refresh() {
        if (kind != PlaylistKind.YouTube || _refreshing.value) return
        if (remote.value !is Load.Ready) return load()
        _refreshing.value = true
        viewModelScope.launch {
            runCatching { fetch() }.onSuccess { remote.value = Load.Ready(it) }
            _refreshing.value = false
        }
    }

    /** Loads the playlist, remembering its songs; offline, falls back to the ones downloaded. */
    private suspend fun fetch(): PlaylistPage = try {
        deps.youTube.playlist(id).also { page ->
            _offline.value = false
            withContext(Dispatchers.IO) { deps.offlinePages.savePlaylist(id, page) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val downloaded = deps.downloads.done().first()
        withContext(Dispatchers.IO) { deps.offlinePages.playlist(id, downloaded) }?.also { _offline.value = true } ?: throw e
    }

    fun toggleSaved() {
        val page = (remote.value as? Load.Ready)?.value ?: return
        viewModelScope.launch { deps.library.setPlaylistSaved(page.playlist, page.author, !saved.value) }
    }

    fun rename(title: String) = viewModelScope.launch { deps.library.renamePlaylist(id, title) }

    fun delete() = viewModelScope.launch { deps.library.deletePlaylist(id) }

    fun remove(song: Song) = viewModelScope.launch { deps.library.removeFromPlaylist(id, song.id) }

    fun restore(song: Song, index: Int) = viewModelScope.launch { deps.library.restoreToPlaylist(id, song, index) }

    fun reorder(songIds: List<String>) = viewModelScope.launch { deps.library.reorderPlaylist(id, songIds) }
}

@Composable
internal fun PlaylistScreen(id: String, deps: BrowseDependencies, onBack: () -> Unit, onFindMusic: () -> Unit) {
    val viewModel = viewModel(key = "playlist-$id") { PlaylistViewModel(id, deps) }
    val loaded by viewModel.ui.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val actions = LocalMusicActions.current
    val kind = viewModel.kind
    // Playlists on the phone are there at once, so their header opens with the page and only the songs wait.
    val opened = pageHasOpened()
    val load = if (kind == PlaylistKind.YouTube) loaded.onceOpened() else loaded
    var query by rememberSaveable { mutableStateOf("") }
    var finding by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(SongSort.Custom) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val likedTitle = stringResource(R.string.browse_liked_songs)
    val removeFromPlaylist = stringResource(R.string.browse_remove_from_playlist)
    val removedFrom = stringResource(R.string.browse_removed_from_playlist, "%s")
    val haptics = LocalHapticFeedback.current
    val rowPx = with(LocalDensity.current) { 64.dp.toPx() }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    // A mix is YouTube Music's own pick, so what was marked "Not interested" stays out of it. Offline
    // it shows the songs downloaded from it, which are the person's own.
    val hidden = if (id.startsWith("RD") && !offline) LocalNotInterested.current else NotInterested.NONE
    val ui = (load as? Load.Ready)?.value
    val title = if (kind == PlaylistKind.Liked) likedTitle else ui?.title.orEmpty()

    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val listState = rememberPageListState(ready = load is Load.Ready)
    PageFrame(
        onBack = onBack,
        ready = load is Load.Ready,
        listState = listState,
        refreshing = refreshing,
        onRefresh = viewModel::refresh.takeIf { kind == PlaylistKind.YouTube },
        actions = {
            if (kind == PlaylistKind.Local && ui != null) {
                Box {
                    FrequencyIconButton(Icons.Rounded.MoreVert, stringResource(R.string.browse_more), { showMenu = true })
                    FrequencyMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.browse_delete_playlist)) },
                            onClick = { showMenu = false; confirmDelete = true },
                        )
                    }
                }
            }
        },
    ) {
        when (val state = load) {
            Load.Loading -> item { CollectionPlaceholder() }
            Load.Failed -> item {
                ErrorState(stringResource(R.string.browse_load_failed), stringResource(R.string.browse_try_again), viewModel::load)
            }
            is Load.Ready -> {
                val page = state.value.let { it.copy(songs = it.songs.without(hidden)) }
                val source = QueueSource(
                    title,
                    if (kind == PlaylistKind.Liked) QueueSource.Kind.LikedSongs else QueueSource.Kind.Playlist,
                    id,
                )
                val shown = page.songs
                    .let { songs ->
                        when (sort) {
                            SongSort.Custom -> songs
                            SongSort.Title -> songs.sortedBy { it.title.lowercase() }
                            SongSort.Artist -> songs.sortedBy { it.artistsText.lowercase() }
                        }
                    }
                    .filter { it.matches(query) }
                val canReorder = kind == PlaylistKind.Local && sort == SongSort.Custom && query.isBlank()

                item(key = "header") {
                    val details = listOfNotNull(
                        page.author,
                        if (offline) {
                            pluralStringResource(R.plurals.browse_offline_song_count, page.songs.size, page.songs.size)
                        } else {
                            page.subtitle ?: pluralStringResource(R.plurals.browse_song_count, page.songs.size, page.songs.size)
                        },
                    ).joinToString(" • ")
                    CollectionHeader(
                        title = title,
                        source = source,
                        details = details,
                        coverUrls = page.coverUrls,
                        coverStyle = if (kind == PlaylistKind.YouTube) CoverStyle.Square else CoverStyle.Mosaic,
                        emptyIcon = if (kind == PlaylistKind.Liked) Icons.Rounded.Favorite else Icons.Rounded.MusicNote,
                        onPlay = { actions.play(shown, 0, source) }.takeIf { shown.isNotEmpty() },
                        onShuffle = { actions.play(shown, 0, source, shuffle = true) }.takeIf { shown.size > 1 },
                        modifier = Modifier.bounceIn(0, glide = true).padding(bottom = 4.dp),
                    ) {
                        DownloadAllButton(shown)
                        when (kind) {
                            PlaylistKind.YouTube -> {
                                FrequencyIconButton(
                                    if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    stringResource(if (saved) R.string.browse_saved else R.string.browse_save),
                                    viewModel::toggleSaved,
                                )
                                FrequencyIconButton(Icons.Rounded.Share, stringResource(R.string.browse_share), {
                                    actions.share(title, ShareLinks.playlist(id))
                                })
                            }
                            PlaylistKind.Local -> {
                                FrequencyIconButton(Icons.Rounded.Edit, stringResource(R.string.browse_edit), { renaming = true })
                                FrequencyIconButton(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.browse_add_songs), onFindMusic)
                            }
                            PlaylistKind.Liked -> Unit
                        }
                    }
                }
                if (!opened && page.songs.isNotEmpty()) {
                    item(key = "opening") { SongRowsPlaceholder() }
                    return@PageFrame
                }
                if (page.songs.isNotEmpty()) {
                    item(key = FIND_KEY) {
                        FindInListRow(
                            listState = listState,
                            label = stringResource(if (kind == PlaylistKind.Liked) R.string.browse_find_in_liked else R.string.browse_find_in_playlist),
                            query = query,
                            onQueryChange = { query = it },
                            finding = finding,
                            onFindingChange = { finding = it },
                        ) {
                            Box {
                                FrequencyIconButton(Icons.AutoMirrored.Rounded.Sort, stringResource(R.string.browse_sort), { showSortMenu = true })
                                FrequencyMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                    SongSort.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        when (option) {
                                                            SongSort.Custom -> R.string.browse_sort_custom
                                                            SongSort.Title -> R.string.browse_sort_title
                                                            SongSort.Artist -> R.string.browse_sort_artist
                                                        },
                                                    ),
                                                    color = if (option == sort) FrequencyTheme.colors.text else FrequencyTheme.colors.textSecondary,
                                                )
                                            },
                                            onClick = { sort = option; showSortMenu = false },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (page.songs.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            message = stringResource(if (kind == PlaylistKind.Liked) R.string.browse_empty_liked else R.string.browse_empty_playlist),
                            actionLabel = stringResource(R.string.browse_find_music),
                            onAction = onFindMusic,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                } else if (shown.isEmpty()) {
                    item(key = "nomatch") {
                        Text(
                            stringResource(R.string.browse_no_matches),
                            style = FrequencyTheme.type.body,
                            color = FrequencyTheme.colors.textSecondary,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                }
                itemsIndexed(shown, key = { i, s -> if (kind == PlaylistKind.YouTube) "song-$i-${s.id}" else "song-${s.id}" }) { index, song ->
                    val extras = when (kind) {
                        PlaylistKind.Local -> listOf(
                            SongOptionExtra(removeFromPlaylist, Icons.Rounded.RemoveCircleOutline) {
                                val at = page.songs.indexOfFirst { it.id == song.id }
                                viewModel.remove(song)
                                actions.showMessage(removedFrom.replace("%s", title)) { viewModel.restore(song, at) }
                            },
                        )
                        // The options sheet's own like row already removes a liked song (with Undo).
                        PlaylistKind.Liked, PlaylistKind.YouTube -> emptyList()
                    }
                    val isDragging = draggingIndex == index
                    Row(
                        Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .bounceIn(index + 1)
                            .graphicsLayer {
                                if (isDragging) {
                                    translationY = dragOffset
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SongListRow(
                            song = song,
                            onClick = { actions.play(shown, index, source) },
                            onMore = { actions.showSongOptions(song, extras) },
                            modifier = Modifier.weight(1f),
                        )
                        if (canReorder) {
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .pointerInput(shown.size) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingIndex = index
                                                dragOffset = 0f
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            onDragEnd = {
                                                val from = draggingIndex
                                                if (from != null) {
                                                    val to = (from + (dragOffset / rowPx).roundToInt()).coerceIn(0, shown.lastIndex)
                                                    if (to != from) {
                                                        val order = shown.map { it.id }.toMutableList()
                                                        order.add(to, order.removeAt(from))
                                                        viewModel.reorder(order)
                                                    }
                                                }
                                                draggingIndex = null
                                                dragOffset = 0f
                                            },
                                            onDragCancel = { draggingIndex = null; dragOffset = 0f },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                val before = (dragOffset / rowPx).roundToInt()
                                                dragOffset += amount.y
                                                if ((dragOffset / rowPx).roundToInt() != before) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.DragHandle,
                                    contentDescription = stringResource(R.string.browse_reorder),
                                    tint = FrequencyTheme.colors.textSecondary,
                                )
                            }
                        }
                    }
                }
                findSpace(finding, rows = shown.size)
            }
        }
    }

    if (renaming && ui != null) {
        RenameDialog(initial = ui.title, onDismiss = { renaming = false }, onSave = { viewModel.rename(it); renaming = false })
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.browse_delete_title, title)) },
            text = { Text(stringResource(R.string.browse_delete_body)) },
            confirmButton = {
                PrimaryButton(stringResource(R.string.browse_delete), {
                    confirmDelete = false
                    viewModel.delete()
                    onBack()
                })
            },
            dismissButton = { QuietButton(stringResource(R.string.browse_cancel), { confirmDelete = false }) },
            containerColor = FrequencyTheme.colors.sheet,
        )
    }
}

@Composable
internal fun RenameDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browse_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.browse_playlist_name)) },
            )
        },
        confirmButton = {
            PrimaryButton(stringResource(R.string.browse_rename_save), { onSave(name) }, enabled = name.isNotBlank())
        },
        dismissButton = { QuietButton(stringResource(R.string.browse_cancel), onDismiss) },
        containerColor = FrequencyTheme.colors.sheet,
    )
}
