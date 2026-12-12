package com.daveans.frequency.feature.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.music.CollectionHeader
import com.daveans.frequency.core.design.music.CoverStyle
import com.daveans.frequency.core.design.music.LocalDownloads
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.SongListRow
import com.daveans.frequency.core.design.music.SongOptionExtra
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Song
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
    val already = stringResource(R.string.downloads_already)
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
                    color = FrequencyTheme.colors.text,
                    trackColor = FrequencyTheme.colors.textSecondary.copy(alpha = 0.35f),
                    strokeWidth = 3.dp,
                )
            }
        }
        all -> FrequencyIconButton(Icons.Rounded.DownloadDone, stringResource(R.string.downloads_done_all), { actions.showMessage(already) })
        else -> FrequencyIconButton(Icons.Rounded.Download, stringResource(R.string.downloads_download_all), {
            actions.download(songs.filterNot { downloads.isDownloaded(it.id) })
        })
    }
}

/** Every download: what is saved, what is still saving, and how much room it takes. */
@Composable
internal fun DownloadsScreen(deps: BrowseDependencies, onBack: () -> Unit, onFindMusic: () -> Unit) {
    val actions = LocalMusicActions.current
    val context = LocalContext.current
    val list by deps.downloads.all().collectAsStateWithLifecycle(initialValue = null)
    val bytes by deps.downloads.bytesUsed().collectAsStateWithLifecycle(initialValue = 0L)
    val limitMb by deps.downloadLimitMb.collectAsStateWithLifecycle()
    val progress = LocalDownloads.current.progress
    val title = stringResource(R.string.downloads_title)
    val source = QueueSource(title, QueueSource.Kind.Downloads)
    val removeLabel = stringResource(R.string.downloads_remove)
    var query by rememberSaveable { mutableStateOf("") }
    var finding by rememberSaveable { mutableStateOf(false) }

    PageFrame(onBack = onBack) {
        val all = list ?: return@PageFrame
        val allDone = all.filter { it.state == DownloadState.Done }
        // While finding, the list, Play and Shuffle cover only the songs that match.
        val items = all.filter { it.song.matches(query) }
        val done = items.filter { it.state == DownloadState.Done }.map { it.song }
        item(key = "header") {
            CollectionHeader(
                title = title,
                source = source,
                details = stringResource(
                    R.string.downloads_details,
                    allDone.size,
                    android.text.format.Formatter.formatShortFileSize(context, bytes),
                    android.text.format.Formatter.formatShortFileSize(context, limitMb * 1024 * 1024),
                ),
                coverUrls = allDone.take(4).map { it.song.thumbnailUrl },
                coverStyle = CoverStyle.Mosaic,
                onPlay = { actions.play(done, 0, source) }.takeIf { done.isNotEmpty() },
                onShuffle = { actions.play(done, 0, source, shuffle = true) }.takeIf { done.size > 1 },
                modifier = Modifier.padding(bottom = 8.dp),
                emptyIcon = Icons.Rounded.DownloadDone,
            )
        }
        if (all.isNotEmpty()) {
            item(key = "find") {
                FindInListRow(
                    label = stringResource(R.string.downloads_find),
                    query = query,
                    onQueryChange = { query = it },
                    finding = finding,
                    onFindingChange = { finding = it },
                )
            }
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
        items(items, key = { it.song.id }) { entry ->
            val song = entry.song
            val status = when (entry.state) {
                DownloadState.Done -> null
                DownloadState.Queued -> stringResource(R.string.downloads_waiting)
                DownloadState.Downloading -> stringResource(R.string.downloads_progress, ((progress[song.id] ?: 0f) * 100).toInt())
                DownloadState.Failed -> stringResource(R.string.downloads_failed)
            }
            SongListRow(
                song = song,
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
            Text(
                stringResource(R.string.downloads_note),
                style = FrequencyTheme.type.caption,
                color = FrequencyTheme.colors.textSecondary,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
        }
    }
}
