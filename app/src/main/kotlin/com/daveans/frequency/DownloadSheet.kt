package com.daveans.frequency

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daveans.frequency.core.design.component.BounceInColumn
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.DetailsText
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.SegmentedChoice
import com.daveans.frequency.core.design.component.SwitchRow
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.music.DownloadsView
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.DownloadSizes
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.VIDEO_QUALITIES
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * What to save, before it downloads. For one song: the song (a few MB) or its music video at a
 * chosen quality (tens of MB). For an album or playlist: the songs, with their music videos as an
 * extra that is off by default, since they are ten or more times bigger.
 *
 * Both show the cost before it happens: the size, the storage it leaves against the limit, and
 * whether it will use mobile data or wait for Wi-Fi, each with a way to the setting behind it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSheet(
    songs: List<Song>,
    container: AppContainer,
    actions: AppMusicActions,
    downloads: DownloadsView,
    onDismiss: () -> Unit,
) {
    val colors = FrequencyTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = FrequencyShapes.Sheet,
        containerColor = colors.sheet,
    ) {
        BounceInColumn(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            if (songs.size == 1) {
                OneSong(songs.single(), container, actions, downloads, onDismiss)
            } else {
                ManySongs(songs, container, actions, downloads, onDismiss)
            }
        }
    }
}

/** A song's music video, once asked: null while looking, else the id or none. */
private sealed interface VideoLookup {
    data object Looking : VideoLookup
    data object None : VideoLookup
    data class Found(val videoId: String) : VideoLookup
}

private suspend fun videoIdOf(container: AppContainer, song: Song): String? = when {
    song.isVideo -> song.id
    song.musicVideoId != null -> song.musicVideoId
    else -> withContext(Dispatchers.IO) { container.youTubeMusic.musicVideoOf(song.id) }
}

@Composable
private fun OneSong(
    song: Song,
    container: AppContainer,
    actions: AppMusicActions,
    downloads: DownloadsView,
    onDismiss: () -> Unit,
) {
    val colors = FrequencyTheme.colors
    val settings by container.settings.collectAsStateWithLifecycle()
    var lookup by remember(song.id) { mutableStateOf<VideoLookup>(VideoLookup.Looking) }
    LaunchedEffect(song.id) {
        val saved = downloads.videoFor(song.id)
        lookup = when {
            saved != null -> VideoLookup.Found(saved.videoId)
            else -> runCatching { videoIdOf(container, song) }.getOrNull()
                ?.let { VideoLookup.Found(it) } ?: VideoLookup.None
        }
    }
    fun pick(action: () -> Unit) {
        onDismiss()
        action()
    }

    Text(stringResource(R.string.download_sheet_title), style = FrequencyTheme.type.title, color = colors.text)
    Row(
        Modifier.padding(top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Cover(resizeThumbnail(song.thumbnailUrl, 160), size = 48.dp)
        Column(Modifier.weight(1f)) {
            Text(song.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artistsText, style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    HorizontalDivider(color = colors.divider)

    // The song itself.
    val context = LocalContext.current
    val songState = downloads.states[song.id]
    val songSize = Formatter.formatShortFileSize(context, DownloadSizes.song(song.durationMs))
    when (songState) {
        DownloadState.Done -> ChoiceRow(
            Icons.Rounded.DownloadDone,
            stringResource(R.string.download_choice_song),
            stringResource(R.string.download_choice_saved_remove),
        ) { pick { actions.removeDownload(song) } }
        DownloadState.Queued, DownloadState.Downloading -> ChoiceRow(
            Icons.Rounded.MusicNote,
            stringResource(R.string.download_choice_song),
            stringResource(R.string.download_choice_saving),
            enabled = false,
        ) {}
        else -> ChoiceRow(
            Icons.Rounded.MusicNote,
            stringResource(R.string.download_choice_song),
            stringResource(R.string.download_choice_about, songSize),
        ) { pick { actions.download(listOf(song)) } }
    }

    // Its music video.
    when (val found = lookup) {
        VideoLookup.Looking -> Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CircularProgressIndicator(Modifier.size(22.dp), color = colors.textSecondary, strokeWidth = 2.dp)
            Text(stringResource(R.string.download_video_looking), style = FrequencyTheme.type.body, color = colors.textSecondary)
        }
        VideoLookup.None -> Text(
            stringResource(R.string.download_video_none),
            style = FrequencyTheme.type.caption,
            color = colors.textSecondary,
            modifier = Modifier.padding(vertical = 12.dp),
        )
        // Bounces in by itself: the video is often found after the sheet has opened.
        is VideoLookup.Found -> BounceInColumn(lead = false) {
            val saved = downloads.videos[found.videoId]
            when (saved?.state) {
                DownloadState.Done -> ChoiceRow(
                    Icons.Rounded.DownloadDone,
                    stringResource(R.string.download_choice_video, saved.height),
                    stringResource(R.string.download_choice_video_saved_remove),
                ) { pick { actions.removeVideoDownload(saved) } }
                DownloadState.Queued, DownloadState.Downloading -> ChoiceRow(
                    Icons.Rounded.OndemandVideo,
                    stringResource(R.string.download_choice_video, saved.height),
                    stringResource(R.string.download_choice_saving_percent, (saved.progress * 100).toInt()),
                    enabled = false,
                ) {}
                DownloadState.Failed -> ChoiceRow(
                    Icons.Rounded.ErrorOutline,
                    stringResource(R.string.download_choice_video, saved.height),
                    stringResource(R.string.download_choice_failed),
                ) { pick { actions.retryVideoDownload(saved) } }
                null -> {
                    val usual = settings.videoDownloadQuality
                    val heights = (listOf(usual) + SHEET_HEIGHTS).distinct().sorted()
                    heights.forEach { height ->
                        val size = Formatter.formatShortFileSize(context, DownloadSizes.video(song.durationMs, height))
                        ChoiceRow(
                            Icons.Rounded.OndemandVideo,
                            stringResource(R.string.download_choice_video, height),
                            if (height == usual) {
                                stringResource(R.string.download_choice_about_usual, size)
                            } else {
                                stringResource(R.string.download_choice_about, size)
                            },
                        ) { pick { actions.downloadVideos(listOf(song to found.videoId), height) } }
                    }
                }
            }
        }
    }

    HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 8.dp))
    val biggest = (lookup as? VideoLookup.Found)?.let { DownloadSizes.video(song.durationMs, settings.videoDownloadQuality) }
        ?: DownloadSizes.song(song.durationMs)
    CostNotes(container, addedBytes = biggest, bulk = false, onOpenSettings = { pick(actions::openDownloadSettings) })
}

@Composable
private fun ManySongs(
    songs: List<Song>,
    container: AppContainer,
    actions: AppMusicActions,
    downloads: DownloadsView,
    onDismiss: () -> Unit,
) {
    val colors = FrequencyTheme.colors
    val context = LocalContext.current
    val settings by container.settings.collectAsStateWithLifecycle()
    val toSave = remember(songs, downloads.states) {
        songs.filter { downloads.states[it.id] == null || downloads.states[it.id] == DownloadState.Failed }
    }
    val songBytes = toSave.sumOf { DownloadSizes.song(it.durationMs) }
    var withVideos by remember { mutableStateOf(false) }
    var height by remember { mutableIntStateOf(settings.videoDownloadQuality) }
    var checked by remember { mutableIntStateOf(0) }
    var videoIds by remember { mutableStateOf<Map<Song, String>?>(null) }

    // Asked only once videos are wanted: one question to YouTube Music per song, a few at a time.
    LaunchedEffect(withVideos) {
        if (!withVideos || videoIds != null) return@LaunchedEffect
        val gate = Semaphore(LOOKUPS_AT_ONCE)
        val candidates = songs.take(MAX_VIDEO_LOOKUPS)
        val found = coroutineScope {
            candidates.map { song ->
                async {
                    gate.withPermit {
                        val id = runCatching { videoIdOf(container, song) }.getOrNull()
                        checked++
                        id?.let { song to it }
                    }
                }
            }.awaitAll()
        }
        videoIds = found.filterNotNull().toMap()
    }
    val videosToSave = videoIds.orEmpty().filter { (_, videoId) ->
        downloads.videos[videoId]?.state.let { it == null || it == DownloadState.Failed }
    }
    val videoBytes = videosToSave.keys.sumOf { DownloadSizes.video(it.durationMs, height) }
    val looking = withVideos && videoIds == null

    Text(
        pluralStringResource(R.plurals.download_sheet_title_many, songs.size, songs.size),
        style = FrequencyTheme.type.title,
        color = colors.text,
    )
    Spacer(Modifier.size(8.dp))
    ChoiceRow(
        if (toSave.isEmpty()) Icons.Rounded.DownloadDone else Icons.Rounded.MusicNote,
        stringResource(R.string.download_bulk_songs),
        if (toSave.isEmpty()) {
            stringResource(R.string.download_bulk_songs_all_saved)
        } else {
            pluralStringResource(R.plurals.download_bulk_songs_summary, toSave.size, toSave.size, Formatter.formatShortFileSize(context, songBytes))
        },
        enabled = false,
        quiet = false,
    ) {}
    SwitchRow(
        title = stringResource(R.string.download_bulk_videos),
        summary = stringResource(R.string.download_bulk_videos_summary),
        checked = withVideos,
        onCheckedChange = { withVideos = it },
    )
    if (withVideos) {
        if (looking) {
            val total = minOf(songs.size, MAX_VIDEO_LOOKUPS)
            Text(
                stringResource(R.string.download_bulk_checking, checked, total),
                style = FrequencyTheme.type.caption,
                color = colors.textSecondary,
            )
            LinearProgressIndicator(
                progress = { checked.toFloat() / total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                color = colors.accentStrong,
                trackColor = colors.surface,
            )
        } else {
            val found = videoIds.orEmpty().size
            DetailsText(
                if (found == 0) {
                    stringResource(R.string.download_bulk_no_videos)
                } else {
                    stringResource(
                        R.string.download_bulk_videos_found,
                        found,
                        songs.size,
                        Formatter.formatShortFileSize(context, videoBytes),
                    )
                },
                style = FrequencyTheme.type.body,
                color = colors.text,
                maxLines = Int.MAX_VALUE,
            )
            if (found > 0) {
                Text(
                    stringResource(R.string.download_bulk_quality),
                    style = FrequencyTheme.type.caption,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
                )
                SegmentedChoice(
                    options = VIDEO_QUALITIES.map { it to stringResource(R.string.download_quality_lines, it) },
                    selected = height,
                    onSelect = { height = it },
                )
            }
        }
    }

    HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))
    val added = songBytes + if (withVideos) videoBytes else 0L
    CostNotes(container, addedBytes = added, bulk = true, onOpenSettings = {
        onDismiss()
        actions.openDownloadSettings()
    })
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuietButton(stringResource(R.string.download_cancel), onDismiss)
        Spacer(Modifier.width(8.dp))
        val nothing = toSave.isEmpty() && (!withVideos || videosToSave.isEmpty())
        PrimaryButton(
            text = stringResource(R.string.download_confirm),
            enabled = !looking && !nothing,
            onClick = {
                onDismiss()
                actions.downloadSongsAndVideos(
                    songs = toSave,
                    videos = if (withVideos) videosToSave.toList() else emptyList(),
                    height = height,
                )
            },
        )
    }
}

/**
 * What a download costs before it starts: the storage it leaves (a warning past 80% of the
 * limit, with Change limit) and the network (mobile data used, or a wait for Wi-Fi, with Settings).
 */
@Composable
private fun CostNotes(container: AppContainer, addedBytes: Long, bulk: Boolean, onOpenSettings: () -> Unit) {
    val colors = FrequencyTheme.colors
    val context = LocalContext.current
    val settings by container.settings.collectAsStateWithLifecycle()
    val used = remember { container.downloads.bytesUsed() }
    val free = remember { context.filesDir.usableSpace }
    val limit = settings.downloadLimitMb * 1024 * 1024
    val after = used + addedBytes
    val fmt = { bytes: Long -> Formatter.formatShortFileSize(context, bytes) }
    val network = remember { networkNow(context) }

    val nearLimit = after >= limit * 0.8
    val storage = when {
        after > limit -> stringResource(R.string.download_cost_over_limit, fmt(after), fmt(limit))
        nearLimit -> stringResource(R.string.download_cost_near_limit, fmt(after), fmt(limit))
        else -> stringResource(R.string.download_cost_storage, fmt(used), fmt(limit), fmt(free))
    }
    Note(storage, warning = nearLimit, actionLabel = stringResource(R.string.download_change_limit).takeIf { nearLimit }, onAction = onOpenSettings)

    val (text, warn) = when (network) {
        Network.Offline -> stringResource(R.string.download_cost_offline) to false
        Network.Unmetered -> null to false
        Network.Metered -> if (settings.downloadWifiOnly) {
            stringResource(R.string.download_cost_waits_wifi) to false
        } else {
            (if (bulk) stringResource(R.string.download_cost_uses_data, fmt(addedBytes)) else stringResource(R.string.download_cost_uses_data_one)) to bulk
        }
    }
    if (text != null) {
        Note(text, warning = warn, actionLabel = stringResource(R.string.download_settings), onAction = onOpenSettings)
    }
}

@Composable
private fun Note(text: String, warning: Boolean, actionLabel: String?, onAction: () -> Unit) {
    val colors = FrequencyTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = FrequencyTheme.type.caption,
            color = if (warning) colors.error else colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null) QuietButton(actionLabel, onAction)
    }
}

@Composable
private fun ChoiceRow(
    icon: ImageVector,
    title: String,
    summary: String,
    enabled: Boolean = true,
    quiet: Boolean = !enabled,
    onClick: () -> Unit,
) {
    val colors = FrequencyTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (quiet) colors.textSecondary else colors.text)
        Column(Modifier.weight(1f)) {
            DetailsText(title, style = FrequencyTheme.type.bodyStrong, color = if (quiet) colors.textSecondary else colors.text, maxLines = 2)
            DetailsText(summary, style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = Int.MAX_VALUE)
        }
        if (enabled) Icon(Icons.Rounded.Download, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
    }
}

private enum class Network { Offline, Metered, Unmetered }

private fun networkNow(context: Context): Network {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return Network.Offline
    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return Network.Offline
    return if (cm.isActiveNetworkMetered) Network.Metered else Network.Unmetered
}

/** Video heights always offered for one song, next to the person's usual one. */
private val SHEET_HEIGHTS = listOf(480, 720)

private const val LOOKUPS_AT_ONCE = 4

/** Albums and playlists past this many songs only check the first ones for videos. */
private const val MAX_VIDEO_LOOKUPS = 200
