package com.daveans.frequency.feature.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.SegmentedChoice
import com.daveans.frequency.core.design.component.largeThumbnail
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.Lrc
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.VIDEO_QUALITIES
import com.daveans.frequency.core.player.PlaybackState
import com.daveans.frequency.core.player.PlayerConnection
import kotlinx.coroutines.delay

/** Music videos are mostly 16:9; this shape is used until the first frame says otherwise. */
internal const val DEFAULT_VIDEO_ASPECT = 16f / 9f

/**
 * The video player's own choices: captions on or off, and the picture quality. Both are kept in
 * Settings (Playback and audio › Music videos), so the app passes their values and how to change them.
 */
@Immutable
class VideoOptions(
    val captions: Boolean = true,
    val quality: Int = 720,
    val onCaptionsChange: (Boolean) -> Unit = {},
    val onQualityChange: (Int) -> Unit = {},
)

/**
 * The song to find lyrics for. A music video often has an intro, so its timing differs from the
 * studio song: while a video plays, lyrics are looked up for the video itself, matched by its own
 * length, so the captions (and the lyrics screen) line up with what is heard.
 */
internal fun lyricsSongFor(song: Song, state: PlaybackState): Song {
    val videoId = state.video.videoId
    if (!state.video.playing || videoId == null || !state.durationKnown) return song
    return song.copy(id = videoId, album = null, durationMs = state.durationMs)
}

/** The video's shape, kept within sensible bounds so an odd stream can't make a sliver. */
internal fun PlaybackState.videoAspect(): Float = (video.aspectRatio ?: DEFAULT_VIDEO_ASPECT).coerceIn(0.5f, 2.4f)

/**
 * The playing video's picture. While it is on screen (and the app is in front) the player loads
 * the picture; once every surface is gone it drops back to sound only, to save data and battery.
 */
@Composable
internal fun VideoSurface(connection: PlayerConnection, isPlaying: Boolean, modifier: Modifier = Modifier) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!lifecycle.isAtLeast(Lifecycle.State.STARTED)) {
        Box(modifier)
        return
    }
    AndroidView(
        factory = { context -> TextureView(context).also(connection::attachVideo) },
        update = { view -> view.keepScreenOn = isPlaying },
        onRelease = { view -> connection.detachVideo(view) },
        modifier = modifier,
    )
}

/**
 * The music video in the cover's place: the cover shows underneath until the first frame
 * arrives. A tap, or the corner button, opens it fullscreen.
 */
@Composable
internal fun InlineVideo(
    player: PlayerViewModel,
    lyrics: LyricsViewModel,
    options: VideoOptions,
    state: PlaybackState,
    song: Song?,
    onFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val connection = player.connection
    val label = stringResource(R.string.video_fullscreen)
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier
            .background(Color.Black)
            .clickable(onClickLabel = label, onClick = onFullscreen),
    ) {
        Cover(
            url = largeThumbnail(song?.thumbnailUrl),
            fallbackUrl = song?.thumbnailUrl,
            size = null,
            shape = RectangleShape,
            modifier = Modifier.fillMaxSize(),
        )
        VideoSurface(connection, state.isPlaying, Modifier.fillMaxSize())
        if (options.captions) {
            VideoCaptions(
                lyrics,
                player,
                large = false,
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 56.dp, end = 56.dp, bottom = 10.dp),
            )
        }
        // Captions and quality, behind one small button so the video stays clean.
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))) {
                FrequencyIconButton(Icons.Rounded.MoreVert, stringResource(R.string.video_options), { menuOpen = true }, tint = Color.White)
            }
            VideoOptionsMenu(expanded = menuOpen, onDismiss = { menuOpen = false }, options = options, lyrics = lyrics)
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f)),
        ) {
            FrequencyIconButton(Icons.Rounded.Fullscreen, label, onFullscreen, tint = Color.White)
        }
    }
}

/** Whether the playing video has timed lyrics to show as captions: null while still looking. */
@Composable
private fun captionsAvailable(lyrics: LyricsViewModel): Boolean? {
    val state by lyrics.state.collectAsStateWithLifecycle()
    return when (val s = state) {
        LyricsState.Loading -> null
        is LyricsState.Ready -> !s.lyrics.synced.isNullOrEmpty()
        LyricsState.None, LyricsState.Offline -> false
    }
}

/**
 * The line being sung, over the bottom of the video. Shown only when the lyrics are timed; plain
 * lyrics can't follow the video, so they stay on the lyrics screen.
 */
@Composable
internal fun VideoCaptions(lyrics: LyricsViewModel, player: PlayerViewModel, large: Boolean, modifier: Modifier = Modifier) {
    val state by lyrics.state.collectAsStateWithLifecycle()
    val lines = (state as? LyricsState.Ready)?.lyrics?.synced?.takeIf { it.isNotEmpty() } ?: return
    val position by player.positionMs.collectAsStateWithLifecycle(initialValue = 0L)
    val text = lines.getOrNull(Lrc.currentIndex(lines, position))?.text?.takeIf { it.isNotBlank() } ?: return
    Text(
        text,
        style = if (large) FrequencyTheme.type.title else FrequencyTheme.type.bodyStrong,
        color = Color.White,
        textAlign = TextAlign.Center,
        maxLines = if (large) 3 else 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Captions on or off, and the picture quality: the same menu on the small video and in fullscreen. */
@Composable
private fun VideoOptionsMenu(expanded: Boolean, onDismiss: () -> Unit, options: VideoOptions, lyrics: LyricsViewModel) {
    val colors = FrequencyTheme.colors
    val available = captionsAvailable(lyrics)
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = {
                Column {
                    Text(stringResource(R.string.video_captions))
                    if (available == false) {
                        Text(stringResource(R.string.video_captions_none), style = FrequencyTheme.type.caption, color = colors.textSecondary)
                    }
                }
            },
            leadingIcon = { Icon(Icons.Rounded.ClosedCaption, contentDescription = null) },
            trailingIcon = { Switch(checked = options.captions, onCheckedChange = null) },
            onClick = { options.onCaptionsChange(!options.captions) },
        )
        HorizontalDivider()
        Text(
            stringResource(R.string.video_quality_title),
            style = FrequencyTheme.type.caption,
            color = colors.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        VIDEO_QUALITIES.forEach { lines ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.video_quality_lines, lines)) },
                trailingIcon = { if (lines == options.quality) Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.video_quality_chosen)) },
                onClick = {
                    onDismiss()
                    if (lines != options.quality) options.onQualityChange(lines)
                },
            )
        }
    }
}

/**
 * The Song/Video switch, shown only when the song has a music video, with a line under it when
 * the video can't play right now.
 */
@Composable
internal fun SongVideoSwitch(state: PlaybackState, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val video = state.video
    if (!video.available) return
    val colors = FrequencyTheme.colors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        SegmentedChoice(
            options = listOf(false to stringResource(R.string.video_switch_song), true to stringResource(R.string.video_switch_video)),
            selected = video.wanted,
            onSelect = onChange,
            modifier = Modifier.width(220.dp),
        )
        val note = when {
            !video.wanted || video.playing -> null
            video.waitingForWifi -> stringResource(R.string.video_waiting_for_wifi)
            video.failed -> stringResource(R.string.video_failed)
            else -> null
        }
        if (note != null) {
            Text(
                note,
                style = FrequencyTheme.type.caption,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * The video over the whole screen, turned sideways, with the system bars hidden. A tap shows or
 * hides the controls, which also fade by themselves while it plays. Back or the corner button
 * returns to Now playing.
 */
@Composable
internal fun FullscreenVideo(
    viewModel: PlayerViewModel,
    lyrics: LyricsViewModel,
    options: VideoOptions,
    state: PlaybackState,
    song: Song,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val connection = viewModel.connection
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val previousOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val bars = activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            bars?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = previousOrientation
        }
    }
    BackHandler(onBack = onExit)

    var controlsShown by rememberSaveable { mutableStateOf(true) }
    // Any touch on the controls restarts the countdown that hides them.
    var touches by remember { mutableIntStateOf(0) }
    LaunchedEffect(controlsShown, state.isPlaying, touches) {
        if (controlsShown && state.isPlaying) {
            delay(CONTROLS_HIDE_MS)
            controlsShown = false
        }
    }

    FrequencyTheme(darkTheme = true) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = stringResource(if (controlsShown) R.string.video_hide_controls else R.string.video_show_controls),
                ) {
                    controlsShown = !controlsShown
                    touches++
                },
            contentAlignment = Alignment.Center,
        ) {
            val aspect = state.videoAspect()
            val screenAspect = constraints.maxWidth.toFloat() / constraints.maxHeight.coerceAtLeast(1)
            val fit = if (screenAspect > aspect) {
                Modifier.fillMaxHeight().aspectRatio(aspect, matchHeightConstraintsFirst = true)
            } else {
                Modifier.fillMaxWidth().aspectRatio(aspect)
            }
            if (state.video.playing) {
                VideoSurface(connection, state.isPlaying, fit)
            } else {
                // Between videos, or while the next one is found: its cover.
                Cover(url = largeThumbnail(song.thumbnailUrl), fallbackUrl = song.thumbnailUrl, size = null, shape = RectangleShape, modifier = fit)
            }

            if (options.captions) {
                // Above the seek bar while the controls show.
                val bottom by animateDpAsState(if (controlsShown) 96.dp else 24.dp, label = "captions")
                VideoCaptions(
                    lyrics,
                    viewModel,
                    large = true,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = 48.dp, end = 48.dp, bottom = bottom),
                )
            }
            AnimatedVisibility(controlsShown, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                FullscreenControls(viewModel, lyrics, options, state, song, onExit = onExit, onTouch = { touches++ })
            }
        }
    }
}

@Composable
private fun FullscreenControls(
    viewModel: PlayerViewModel,
    lyrics: LyricsViewModel,
    options: VideoOptions,
    state: PlaybackState,
    song: Song,
    onExit: () -> Unit,
    onTouch: () -> Unit,
) {
    val colors = FrequencyTheme.colors
    val connection = viewModel.connection
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.6f),
                    0.3f to Color.Transparent,
                    0.65f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.7f),
                ),
            )
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth().align(Alignment.TopStart), verticalAlignment = Alignment.CenterVertically) {
            FrequencyIconButton(Icons.Rounded.FullscreenExit, stringResource(R.string.video_exit_fullscreen), onExit)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(song.title, style = FrequencyTheme.type.title, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artistsText, style = FrequencyTheme.type.body, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FrequencyIconButton(
                if (options.captions) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                stringResource(if (options.captions) R.string.video_captions_turn_off else R.string.video_captions_turn_on),
                {
                    onTouch()
                    options.onCaptionsChange(!options.captions)
                },
            )
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                FrequencyIconButton(Icons.Rounded.Tune, stringResource(R.string.video_options), {
                    onTouch()
                    menuOpen = true
                })
                VideoOptionsMenu(expanded = menuOpen, onDismiss = { menuOpen = false }, options = options, lyrics = lyrics)
            }
        }
        Row(
            Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FrequencyIconButton(
                Icons.Rounded.SkipPrevious,
                stringResource(R.string.player_previous),
                { onTouch(); connection.previous() },
                iconSize = 40.dp,
                buttonSize = 64.dp,
            )
            PlayPauseButton(isPlaying = state.isPlaying, onClick = { onTouch(); connection.togglePlay() })
            FrequencyIconButton(
                Icons.Rounded.SkipNext,
                stringResource(R.string.player_next),
                { onTouch(); connection.next() },
                enabled = state.hasNext,
                iconSize = 40.dp,
                buttonSize = 64.dp,
            )
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            SeekBar(viewModel, state, moments = emptyList())
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val CONTROLS_HIDE_MS = 3_000L
