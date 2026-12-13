package com.daveans.frequency

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.database.LocalPlaylist
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.NavigationRow
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.music.SongOptionExtra
import com.daveans.frequency.core.design.music.formatDuration
import com.daveans.frequency.core.design.music.itemSubtitle
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.feature.library.NameDialog
import com.daveans.frequency.feature.player.formatPlays

/** What each row of the options sheet does. The app fills these in. */
class SongOptionHandlers(
    val addToPlaylist: () -> Unit,
    val download: () -> Unit,
    val share: () -> Unit,
    val playNext: () -> Unit,
    val addToQueue: () -> Unit,
    val toggleLike: () -> Unit,
    val startRadio: () -> Unit,
    val goToAlbum: (() -> Unit)?,
    val goToArtist: (() -> Unit)?,
    val notInterested: () -> Unit,
    val details: () -> Unit,
)

/**
 * One options sheet for every song (the player's More and every three-dot menu): the song,
 * three quick actions, then the rest as a list. Each action closes the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongOptionsSheet(
    song: Song,
    liked: Boolean,
    downloadState: DownloadState?,
    extras: List<SongOptionExtra>,
    handlers: SongOptionHandlers,
    onDismiss: () -> Unit,
    fromPlayer: Boolean = false,
    /** Its music video is saved on the phone. */
    videoSaved: Boolean = false,
) {
    val colors = FrequencyTheme.colors
    fun run(action: () -> Unit): () -> Unit = { onDismiss(); action() }
    val saved = downloadState == DownloadState.Done || (videoSaved && downloadState == null)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = FrequencyShapes.Sheet,
        containerColor = colors.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Cover(resizeThumbnail(song.thumbnailUrl, 160), size = 56.dp)
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(song.artistsText.takeIf { it.isNotBlank() }, song.album?.title).joinToString(" · "),
                        style = FrequencyTheme.type.caption,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Same height for all three tiles, even when one label takes two lines.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.options_add_to_playlist), run(handlers.addToPlaylist), Modifier.weight(1f))
                QuickAction(
                    if (saved) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                    stringResource(
                        when {
                            saved -> R.string.options_downloaded
                            downloadState == DownloadState.Queued -> R.string.options_download_waiting
                            downloadState == DownloadState.Downloading -> R.string.options_downloading
                            else -> R.string.options_download
                        },
                    ),
                    run(handlers.download),
                    Modifier.weight(1f),
                )
                QuickAction(Icons.Rounded.Share, stringResource(R.string.options_share), run(handlers.share), Modifier.weight(1f))
            }
            HorizontalDivider(color = colors.divider)
            // The player already has Up next and a like button, so its More leaves these out.
            if (!fromPlayer) {
                NavigationRow(stringResource(R.string.options_play_next), run(handlers.playNext), icon = Icons.AutoMirrored.Rounded.PlaylistPlay, showChevron = false)
                NavigationRow(stringResource(R.string.options_add_to_queue), run(handlers.addToQueue), icon = Icons.AutoMirrored.Rounded.QueueMusic, showChevron = false)
                NavigationRow(
                    stringResource(if (liked) R.string.options_unlike else R.string.options_like),
                    run(handlers.toggleLike),
                    icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    showChevron = false,
                )
            }
            NavigationRow(stringResource(R.string.options_start_radio), run(handlers.startRadio), icon = Icons.Rounded.Radio, showChevron = false)
            handlers.goToAlbum?.let { NavigationRow(stringResource(R.string.options_go_to_album), run(it), icon = Icons.Rounded.Album, showChevron = false) }
            handlers.goToArtist?.let { NavigationRow(stringResource(R.string.options_go_to_artist), run(it), icon = Icons.Rounded.Person, showChevron = false) }
            extras.forEach { extra ->
                NavigationRow(extra.label, run(extra.onClick), icon = extra.icon, showChevron = false, value = extra.value)
            }
            NavigationRow(stringResource(R.string.options_details), run(handlers.details), icon = Icons.Rounded.Info, showChevron = false)
            NavigationRow(stringResource(R.string.options_not_interested), run(handlers.notInterested), icon = Icons.Rounded.Block, showChevron = false)
        }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxHeight()
            .clip(FrequencyShapes.Small)
            .background(FrequencyTheme.colors.surface)
            .clickable(onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = FrequencyTheme.colors.text)
        Text(
            label,
            style = FrequencyTheme.type.caption,
            color = FrequencyTheme.colors.text,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Pick a playlist made on this phone, or start a new one with these songs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    playlists: List<LocalPlaylist>,
    onPick: (LocalPlaylist) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var naming by remember { mutableStateOf(false) }
    val colors = FrequencyTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = FrequencyShapes.Sheet,
        containerColor = colors.background,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(stringResource(R.string.playlist_sheet_title), style = FrequencyTheme.type.title, color = colors.text)
            NavigationRow(
                stringResource(R.string.playlist_sheet_new),
                onClick = { naming = true },
                icon = Icons.Rounded.Add,
                showChevron = false,
                modifier = Modifier.padding(top = 8.dp),
            )
            LazyColumn {
                items(playlists, key = { it.id }) { playlist ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .clickable { onPick(playlist) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Cover(resizeThumbnail(playlist.thumbnailUrl, 120), size = 48.dp)
                        Column(Modifier.weight(1f)) {
                            Text(playlist.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(playlist.songCount.toString(), style = FrequencyTheme.type.caption, color = colors.textSecondary)
                        }
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
    if (naming) {
        NameDialog(
            title = stringResource(R.string.playlist_sheet_new),
            initial = "",
            confirmLabel = stringResource(R.string.playlist_create),
            onDismiss = { naming = false },
            onConfirm = { name ->
                naming = false
                onCreate(name)
            },
        )
    }
}

/** What each row of an album, playlist or artist's options does. Null rows are left out. */
class ItemOptionHandlers(
    val play: (() -> Unit)?,
    val shuffle: (() -> Unit)?,
    val startRadio: (() -> Unit)?,
    val playNext: (() -> Unit)?,
    val addToQueue: (() -> Unit)?,
    val addToPlaylist: (() -> Unit)?,
    val download: (() -> Unit)?,
    val share: (() -> Unit)?,
    /** Saves to or removes from the library; null where that doesn't apply (Liked songs, your own playlists). */
    val toggleSaved: (() -> Unit)?,
    val goToArtist: (() -> Unit)?,
    val open: () -> Unit,
)

/**
 * Options for an album, a playlist or an artist, from a long press anywhere: the same layout
 * as a song's sheet, with actions that work on all of its songs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemOptionsSheet(
    item: BrowseItem,
    saved: Boolean,
    handlers: ItemOptionHandlers,
    onDismiss: () -> Unit,
) {
    val colors = FrequencyTheme.colors
    fun run(action: () -> Unit): () -> Unit = { onDismiss(); action() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = FrequencyShapes.Sheet,
        containerColor = colors.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Cover(
                    resizeThumbnail(item.thumbnailUrl, 160),
                    size = 56.dp,
                    shape = if (item is ArtistItem) CircleShape else FrequencyShapes.Small,
                )
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(itemSubtitle(item), style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val quick = listOfNotNull(
                handlers.addToPlaylist?.let { Triple(Icons.AutoMirrored.Rounded.PlaylistAdd, R.string.options_add_to_playlist, it) },
                handlers.download?.let { Triple(Icons.Rounded.Download, R.string.options_download, it) },
                handlers.share?.let { Triple(Icons.Rounded.Share, R.string.options_share, it) },
            )
            if (quick.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    quick.forEach { (icon, label, action) -> QuickAction(icon, stringResource(label), run(action), Modifier.weight(1f)) }
                }
                HorizontalDivider(color = colors.divider)
            } else {
                Spacer(Modifier.height(12.dp))
            }
            handlers.play?.let { NavigationRow(stringResource(R.string.item_options_play), run(it), icon = Icons.Rounded.PlayArrow, showChevron = false) }
            handlers.shuffle?.let { NavigationRow(stringResource(R.string.item_options_shuffle), run(it), icon = Icons.Rounded.Shuffle, showChevron = false) }
            handlers.startRadio?.let { NavigationRow(stringResource(R.string.options_start_radio), run(it), icon = Icons.Rounded.Radio, showChevron = false) }
            handlers.playNext?.let { NavigationRow(stringResource(R.string.options_play_next), run(it), icon = Icons.AutoMirrored.Rounded.PlaylistPlay, showChevron = false) }
            handlers.addToQueue?.let { NavigationRow(stringResource(R.string.options_add_to_queue), run(it), icon = Icons.AutoMirrored.Rounded.QueueMusic, showChevron = false) }
            handlers.toggleSaved?.let {
                NavigationRow(
                    stringResource(if (saved) R.string.item_options_remove_from_library else R.string.item_options_save_to_library),
                    run(it),
                    icon = if (saved) Icons.Rounded.LibraryAddCheck else Icons.Rounded.LibraryAdd,
                    showChevron = false,
                )
            }
            handlers.goToArtist?.let { NavigationRow(stringResource(R.string.options_go_to_artist), run(it), icon = Icons.Rounded.Person, showChevron = false) }
            NavigationRow(
                stringResource(
                    when (item) {
                        is AlbumItem -> R.string.options_go_to_album
                        is ArtistItem -> R.string.options_go_to_artist
                        else -> R.string.item_options_open_playlist
                    },
                ),
                run(handlers.open),
                icon = when (item) {
                    is AlbumItem -> Icons.Rounded.Album
                    is ArtistItem -> Icons.Rounded.Person
                    else -> Icons.AutoMirrored.Rounded.QueueMusic
                },
                showChevron = false,
            )
        }
    }
}

/** A song's details from any options sheet: who, which album, how long, and whether it's on the phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongInfoSheet(song: Song, savedBytes: Long?, onDismiss: () -> Unit, playCount: suspend (String) -> Long? = { null }) {
    val colors = FrequencyTheme.colors
    val context = LocalContext.current
    val plays by produceState<Long?>(null, song.id) { value = runCatching { playCount(song.id) }.getOrNull() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = FrequencyShapes.Sheet,
        containerColor = colors.background,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Cover(resizeThumbnail(song.thumbnailUrl, 160), size = 56.dp)
                Text(song.title, style = FrequencyTheme.type.title, color = colors.text, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.song_info_artists), song.artistsText.ifBlank { "—" })
            song.album?.title?.let { InfoRow(stringResource(R.string.song_info_album), it) }
            song.durationMs?.takeIf { it > 0 }?.let { InfoRow(stringResource(R.string.song_info_length), formatDuration(it)) }
            InfoRow(
                stringResource(R.string.song_info_saved),
                if (savedBytes != null && savedBytes > 0) {
                    stringResource(R.string.song_info_saved_size, Formatter.formatShortFileSize(context, savedBytes))
                } else {
                    stringResource(R.string.song_info_not_saved)
                },
            )
            plays?.let { InfoRow(stringResource(R.string.song_info_plays), formatPlays(it)) }
            InfoRow(stringResource(R.string.song_info_id), song.id)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = FrequencyTheme.type.body, color = FrequencyTheme.colors.textSecondary, modifier = Modifier.padding(end = 16.dp))
        Text(
            value,
            style = FrequencyTheme.type.bodyStrong,
            color = FrequencyTheme.colors.text,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}
