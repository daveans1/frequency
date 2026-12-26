package com.daveans.frequency.feature.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daveans.frequency.core.database.DownloadRepository
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.DetailsText
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.pageHasOpened
import com.daveans.frequency.core.design.component.HeaderStat
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.SecondaryButton
import com.daveans.frequency.core.design.component.bounceIn
import com.daveans.frequency.core.design.component.rememberPageListState
import com.daveans.frequency.core.design.component.videoThumbnail
import com.daveans.frequency.core.design.music.CollectionHeader
import com.daveans.frequency.core.design.music.CoverStyle
import com.daveans.frequency.core.design.music.LocalDownloads
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.SongListRow
import com.daveans.frequency.core.design.music.SongRowsPlaceholder
import com.daveans.frequency.core.design.music.SongOptionExtra
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.DownloadedSong
import com.daveans.frequency.core.model.DownloadedVideo
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable

@Serializable
data object DownloadsRoute

/** Download every song of a list; a tick when they all are, a spinner while they save. */
@Composable
internal fun DownloadAllButton(songs: List<Song>) {
    if (songs.isEmpty()) return
    val actions = LocalMusicActions.current
    val downloads = LocalDownloads.current
    val all = songs.all { downloads.isDownloaded(it.id) }
    val pending = songs.any { downloads.isPending(it.id) }
    when {
        // A ring that fills as the songs finish (an indeterminate spinner looked like a stray dot
        // in a still frame). Tapping it opens Downloads to see each song's progress.
        pending -> {
            val done = songs.count { downloads.isDownloaded(it.id) }
            val label = stringResource(R.string.downloads_all_progress, done, songs.size)
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = label) { actions.openDownloads() }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    progress = { (done.toFloat() / songs.size).coerceAtLeast(0.04f) },
                    modifier = Modifier.size(24.dp),
                    color = FrequencyTheme.colors.accentStrong,
                    trackColor = FrequencyTheme.colors.textSecondary.copy(alpha = 0.35f),
                    strokeWidth = 3.dp,
                )
            }
        }
        // Still opens the sheet, where their music videos can be added.
        all -> FrequencyIconButton(Icons.Rounded.DownloadDone, stringResource(R.string.downloads_done_all), { actions.chooseDownload(songs) })
        // Opens the download sheet: the songs, with their music videos as an option.
        else -> FrequencyIconButton(Icons.Rounded.Download, stringResource(R.string.downloads_download_all), {
            actions.chooseDownload(songs)
        })
    }
}

internal class DownloadsViewModel(downloads: DownloadRepository) : ViewModel() {
    /** Null until read. Kept while another page is on top, so Back finds the list as it was. */
    val list: StateFlow<List<DownloadedSong>?> = downloads.all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val bytes: StateFlow<Long> = downloads.bytesUsed().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)
}

/** Every download: what is saved, what is still saving, and how much room it takes. */
@Composable
internal fun DownloadsScreen(deps: BrowseDependencies, onBack: () -> Unit, onFindMusic: () -> Unit) {
    val actions = LocalMusicActions.current
    val context = LocalContext.current
    val viewModel = viewModel { DownloadsViewModel(deps.downloads) }
    val list by viewModel.list.collectAsStateWithLifecycle()
    val bytes by viewModel.bytes.collectAsStateWithLifecycle()
    val limitMb by deps.downloadLimitMb.collectAsStateWithLifecycle()
    val progress = LocalDownloads.current.progress
    val savedVideos = LocalDownloads.current.videos
    val title = stringResource(R.string.downloads_title)
    val source = QueueSource(title, QueueSource.Kind.Downloads)
    val removeLabel = stringResource(R.string.downloads_remove)
    var query by rememberSaveable { mutableStateOf("") }
    var finding by rememberSaveable { mutableStateOf(false) }
    var showVideos by rememberSaveable { mutableStateOf(false) }

    val opened = pageHasOpened()
    val listState = rememberPageListState(ready = list != null)
    PageFrame(onBack = onBack, ready = list != null, listState = listState) {
        val all = list ?: return@PageFrame
        val allDone = all.filter { it.state == DownloadState.Done }
        val videos = savedVideos.values.sortedByDescending { it.addedAt }
        val onVideos = showVideos && videos.isNotEmpty()
        // While finding, the list, Play and Shuffle cover only the songs (or videos) that match.
        val items = all.filter { it.song.matches(query) }
        val done = items.filter { it.state == DownloadState.Done }.map { it.song }
        val shownVideos = videos.filter { it.song.matches(query) }
        val doneVideos = shownVideos.filter { it.state == DownloadState.Done }.map { it.song }
        val videoBytes = videos.sumOf { it.bytes }
        item(key = "header") {
            val used = android.text.format.Formatter.formatShortFileSize(context, bytes + videoBytes)
            val limit = android.text.format.Formatter.formatShortFileSize(context, limitMb * 1024 * 1024)
            CollectionHeader(
                title = title,
                source = source,
                details = null,
                stats = buildList {
                    add(HeaderStat(allDone.size.toString(), pluralStringResource(R.plurals.downloads_stat_songs, allDone.size)))
                    if (videos.isNotEmpty()) {
                        val saved = videos.count { it.state == DownloadState.Done }
                        add(HeaderStat(saved.toString(), pluralStringResource(R.plurals.downloads_stat_videos, saved)))
                    }
                    add(HeaderStat(used, stringResource(R.string.downloads_stat_limit, limit)))
                },
                coverUrls = allDone.take(4).map { it.song.thumbnailUrl },
                coverStyle = CoverStyle.Mosaic,
                onPlay = if (onVideos) {
                    { actions.playVideos(doneVideos, 0, source) }.takeIf { doneVideos.isNotEmpty() }
                } else {
                    { actions.play(done, 0, source) }.takeIf { done.isNotEmpty() }
                },
                onShuffle = if (onVideos) {
                    { actions.playVideos(doneVideos.shuffled(), 0, source) }.takeIf { doneVideos.size > 1 }
                } else {
                    { actions.play(done, 0, source, shuffle = true) }.takeIf { done.size > 1 }
                },
                modifier = Modifier.bounceIn(0, glide = true).padding(bottom = 8.dp),
                emptyIcon = Icons.Rounded.DownloadDone,
            )
        }
        if (!opened && all.isNotEmpty()) {
            item(key = "opening") { SongRowsPlaceholder() }
            return@PageFrame
        }
        // Songs and videos apart: a video is ten times the size and plays differently.
        if (videos.isNotEmpty()) {
            item(key = "kinds") {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrequencyChip(stringResource(R.string.downloads_tab_songs, all.size), selected = !onVideos, onClick = { showVideos = false })
                    FrequencyChip(stringResource(R.string.downloads_tab_videos, videos.size), selected = onVideos, onClick = { showVideos = true })
                }
            }
        }
        if (all.isNotEmpty() || videos.isNotEmpty()) {
            item(key = FIND_KEY) {
                FindInListRow(
                    listState = listState,
                    label = stringResource(R.string.downloads_find),
                    query = query,
                    onQueryChange = { query = it },
                    finding = finding,
                    onFindingChange = { finding = it },
                )
            }
        }
        if (onVideos) {
            videoItems(videos, shownVideos, doneVideos, source, query)
            findSpace(finding, rows = shownVideos.size)
            return@PageFrame
        }
        if (all.isNotEmpty() && items.isEmpty()) {
            item(key = "nomatch") {
                Text(
                    stringResource(R.string.browse_no_matches),
                    style = FrequencyTheme.type.body,
                    color = FrequencyTheme.colors.textSecondary,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                )
            }
        }
        if (all.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    message = stringResource(R.string.downloads_empty_title),
                    detail = stringResource(R.string.downloads_empty_body),
                    actionLabel = stringResource(R.string.browse_find_music),
                    onAction = onFindMusic,
                )
            }
        }
        itemsIndexed(items, key = { _, entry -> entry.song.id }) { index, entry ->
            val song = entry.song
            val status = when (entry.state) {
                DownloadState.Done -> null
                DownloadState.Queued -> stringResource(R.string.downloads_waiting)
                DownloadState.Downloading -> stringResource(R.string.downloads_progress, ((progress[song.id] ?: 0f) * 100).toInt())
                DownloadState.Failed -> stringResource(R.string.downloads_failed)
            }
            SongListRow(
                song = song,
                modifier = Modifier.bounceIn(index + 1),
                subtitle = status?.let { "$it • ${song.artistsText}" },
                onClick = {
                    when (entry.state) {
                        DownloadState.Done -> actions.play(done, done.indexOfFirst { it.id == song.id }.coerceAtLeast(0), source)
                        DownloadState.Failed -> actions.download(listOf(song))
                        else -> Unit
                    }
                },
                onMore = {
                    // A finished download is removed from the sheet's Download tile; one that is waiting
                    // or failed gets its own row so it can be cancelled.
                    val cancel = if (entry.state == DownloadState.Done) {
                        emptyList()
                    } else {
                        listOf(SongOptionExtra(removeLabel, Icons.Rounded.Delete) { actions.removeDownload(song) })
                    }
                    actions.showSongOptions(song, cancel)
                },
            )
        }
        item(key = "note") {
            DownloadsNote()
        }
        findSpace(finding, rows = items.size)
    }
}

@Composable
private fun DownloadsNote() {
    Text(
        stringResource(R.string.downloads_note),
        style = FrequencyTheme.type.caption,
        color = FrequencyTheme.colors.textSecondary,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    )
}

/**
 * The Videos list: the videos still saving as one group (with Pause and Cancel for all), then
 * each video with a wide picture, its quality and size. A video's More offers removing just the
 * video, keeping the song.
 */
private fun LazyListScope.videoItems(
    videos: List<DownloadedVideo>,
    shown: List<DownloadedVideo>,
    doneSongs: List<Song>,
    source: QueueSource,
    query: String,
) {
    val unfinished = videos.filter { it.state != DownloadState.Done }
    if (unfinished.isNotEmpty()) {
        item(key = "videos-saving") { SavingVideos(unfinished) }
    }
    if (shown.isEmpty() && query.isNotEmpty()) {
        item(key = "videos-nomatch") {
            Text(
                stringResource(R.string.browse_no_matches),
                style = FrequencyTheme.type.body,
                color = FrequencyTheme.colors.textSecondary,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            )
        }
    }
    itemsIndexed(shown, key = { _, video -> "video-${video.videoId}" }) { index, video ->
        val actions = LocalMusicActions.current
        val downloads = LocalDownloads.current
        val keepSong = stringResource(R.string.downloads_remove_video_keep_song)
        val removeVideo = stringResource(R.string.downloads_remove_video)
        VideoRow(
            video = video,
            modifier = Modifier.bounceIn(index + 1),
            onClick = {
                when (video.state) {
                    DownloadState.Done -> actions.playVideos(doneSongs, doneSongs.indexOf(video.song).coerceAtLeast(0), source)
                    DownloadState.Failed -> actions.retryVideoDownload(video)
                    else -> Unit
                }
            },
            onMore = {
                val label = if (downloads.isDownloaded(video.song.id)) keepSong else removeVideo
                actions.showSongOptions(video.song, listOf(SongOptionExtra(label, Icons.Rounded.Delete) { actions.removeVideoDownload(video) }))
            },
        )
    }
    item(key = "videos-note") { DownloadsNote() }
}

@Composable
private fun SavingVideos(unfinished: List<DownloadedVideo>) {
    val actions = LocalMusicActions.current
    val context = LocalContext.current
    val colors = FrequencyTheme.colors
    val paused = unfinished.all { it.paused }
    val bytes = unfinished.sumOf { it.bytes }
    val progress = unfinished.map { it.progress }.average().toFloat()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(FrequencyShapes.Small)
            .background(colors.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        DetailsText(
            pluralStringResource(
                if (paused) R.plurals.downloads_videos_paused else R.plurals.downloads_videos_saving,
                unfinished.size,
                unfinished.size,
                android.text.format.Formatter.formatShortFileSize(context, bytes),
            ),
            style = FrequencyTheme.type.bodyStrong,
            color = colors.text,
            maxLines = 2,
        )
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            color = colors.accentStrong,
            trackColor = colors.textSecondary.copy(alpha = 0.25f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(
                stringResource(if (paused) R.string.downloads_videos_resume else R.string.downloads_videos_pause),
                { actions.setVideoDownloadsPaused(!paused) },
            )
            QuietButton(stringResource(R.string.downloads_videos_cancel), { actions.cancelVideoDownloads() })
        }
    }
}

@Composable
private fun VideoRow(video: DownloadedVideo, onClick: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val context = LocalContext.current
    val size = android.text.format.Formatter.formatShortFileSize(context, if (video.state == DownloadState.Done) video.bytes else video.totalBytes)
    val status = when (video.state) {
        DownloadState.Done -> stringResource(R.string.downloads_video_saved, video.height, size)
        DownloadState.Downloading -> stringResource(R.string.downloads_progress, (video.progress * 100).toInt())
        DownloadState.Queued -> stringResource(if (video.paused) R.string.downloads_paused else R.string.downloads_waiting)
        DownloadState.Failed -> stringResource(R.string.downloads_failed)
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(
            videoThumbnail(video.videoId),
            modifier = Modifier.width(96.dp).height(54.dp),
            size = null,
            fallbackUrl = video.song.thumbnailUrl,
        )
        Column(Modifier.weight(1f)) {
            Text(video.song.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            DetailsText("$status • ${video.song.artistsText}", style = FrequencyTheme.type.caption, color = colors.textSecondary)
        }
        FrequencyIconButton(Icons.Rounded.MoreVert, stringResource(R.string.downloads_more), onMore)
    }
}
