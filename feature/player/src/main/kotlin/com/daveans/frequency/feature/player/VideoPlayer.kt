package com.daveans.frequency.feature.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import com.daveans.frequency.core.design.component.BounceInColumn
import com.daveans.frequency.core.design.component.FrequencyMenu
import com.daveans.frequency.core.design.component.MenuRise
import kotlin.math.roundToInt
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.daveans.frequency.core.model.VIDEO_HOLD_SPEEDS
import com.daveans.frequency.core.model.VIDEO_QUALITIES
import com.daveans.frequency.core.player.PlaybackError
import com.daveans.frequency.core.player.PlaybackState
import com.daveans.frequency.core.player.PlayerConnection
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
    /** Double-tap seeking and hold-to-speed-up are off, so a stray touch can't change anything. */
    val gesturesLocked: Boolean = false,
    val onGesturesLockedChange: (Boolean) -> Unit = {},
    /** The speed while the video is held down. */
    val holdSpeed: Float = 2f,
    val onHoldSpeedChange: (Float) -> Unit = {},
    /** Leaving the app while a video plays shows it in a small floating window. */
    val pictureInPicture: Boolean = true,
)

// ---- picture-in-picture ----

private fun Context.supportsPictureInPicture(): Boolean =
    packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

/**
 * While [enabled], going home (or to another app) puts the activity in picture-in-picture: by
 * itself on Android 12 and later, and from the "user is leaving" hint on every version. Some
 * phones' home screens never start the automatic switch, so the hint asks for it too; when the
 * system has already moved the app into the small window, that second ask changes nothing.
 */
@Composable
internal fun PictureInPictureOnLeave(enabled: Boolean, aspect: Float, connection: PlayerConnection, lyrics: LyricsViewModel, captions: Boolean) {
    val context = LocalContext.current
    val activity = context.findActivity() as? ComponentActivity ?: return
    if (!context.supportsPictureInPicture()) {
        FloatingVideoOnLeave(activity, enabled, aspect, connection, lyrics, captions)
        return
    }
    DisposableEffect(activity, enabled, aspect) {
        val ratio = aspect.coerceIn(PIP_MIN_ASPECT, PIP_MAX_ASPECT)
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).roundToInt(), 1000))
            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAutoEnterEnabled(enabled) }
            .build()
        runCatching { activity.setPictureInPictureParams(params) }
        val onLeave = Runnable {
            if (enabled && !activity.isInPictureInPictureMode) runCatching { activity.enterPictureInPictureMode(params) }
        }
        activity.addOnUserLeaveHintListener(onLeave)
        onDispose {
            activity.removeOnUserLeaveHintListener(onLeave)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { activity.setPictureInPictureParams(PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()) }
            }
        }
    }
}

/**
 * On phones without picture-in-picture: while [enabled], going home (or to another app) opens
 * Frequency's own floating window instead, if "Display over other apps" is allowed.
 */
@Composable
private fun FloatingVideoOnLeave(
    activity: ComponentActivity,
    enabled: Boolean,
    aspect: Float,
    connection: PlayerConnection,
    lyrics: LyricsViewModel,
    captions: Boolean,
) {
    DisposableEffect(activity, enabled, aspect, lyrics, captions) {
        val onLeave = Runnable { if (enabled) FloatingVideo.show(activity, connection, aspect, lyrics.takeIf { captions }) }
        activity.addOnUserLeaveHintListener(onLeave)
        onDispose { activity.removeOnUserLeaveHintListener(onLeave) }
    }
}

/** Whether the app is showing in a picture-in-picture window right now. */
@Composable
internal fun rememberIsInPictureInPicture(): Boolean {
    val activity = LocalContext.current.findActivity() as? ComponentActivity ?: return false
    var inPip by remember { mutableStateOf(activity.isInPictureInPictureMode) }
    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { info -> inPip = info.isInPictureInPictureMode }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return inPip
}

/** The video, with its captions when they are on, filling the picture-in-picture window. */
@Composable
internal fun PictureInPictureVideo(player: PlayerViewModel, lyrics: LyricsViewModel, state: PlaybackState, captions: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        VideoSurface(player.connection, state.isPlaying, Modifier.fillMaxSize().aspectRatio(state.videoAspect()))
        VideoLoading(state, size = LoadingSize.Tiny)
        if (captions) {
            val size = smallWindowCaptionSp(maxWidth.value)
            VideoCaptions(
                lyrics,
                player,
                style = FrequencyTheme.type.bodyStrong.copy(fontSize = size.sp, lineHeight = (size * 1.2f).sp),
                maxLines = smallWindowCaptionLines(state.videoAspect()),
                boxed = false,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/**
 * Caption size for a small floating window [widthDp] wide: it follows the window, and stays small
 * so the video is what you see.
 */
internal fun smallWindowCaptionSp(widthDp: Float): Float = (widthDp * 0.042f).coerceIn(8f, 12f)

/** One line in a small window; an upright video is too narrow for that, and tall enough for two. */
internal fun smallWindowCaptionLines(aspect: Float): Int = if (aspect < 1f) 2 else 1

/**
 * Hold anywhere on the video to play faster (at [VideoOptions.holdSpeed]) until the finger lifts.
 * The speed always goes back to normal on release, and if the view goes away mid-hold.
 */
@Composable
private fun rememberHoldToSpeedUp(connection: PlayerConnection, options: VideoOptions): HoldState {
    val hold = remember { HoldState() }
    DisposableEffect(Unit) {
        onDispose { if (hold.held) connection.setSpeed(1f) }
    }
    hold.start = {
        if (!options.gesturesLocked) {
            hold.held = true
            connection.setSpeed(options.holdSpeed)
        }
    }
    hold.stop = {
        if (hold.held) {
            hold.held = false
            connection.setSpeed(1f)
        }
    }
    return hold
}

@Stable
private class HoldState {
    var held by mutableStateOf(false)
    var start: () -> Unit = {}
    var stop: () -> Unit = {}
}

/** "2× ▸▸" at the top of the video while it is held. */
@Composable
private fun SpeedBadge(speed: Float, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(formatSpeed(speed), style = FrequencyTheme.type.bodyStrong, color = Color.White)
        Icon(Icons.Rounded.FastForward, contentDescription = null, tint = Color.White, modifier = Modifier.padding(start = 4.dp).size(18.dp))
    }
}

/** 2f is "2×", 1.5f is "1.5×". */
internal fun formatSpeed(speed: Float): String =
    (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()) + "×"

/**
 * The song to find lyrics for. A music video often has an intro, so its timing differs from the
 * studio song: while a video plays, lyrics are looked up for the video itself, matched by its own
 * length, so the captions (and the lyrics screen) line up with what is heard. That also holds
 * when the picture was switched off and the video's sound plays on.
 */
internal fun lyricsSongFor(song: Song, state: PlaybackState): Song {
    val videoId = state.video.videoId
    val videoHeard = state.video.playing || state.video.soundOnly
    if (!videoHeard || videoId == null || !state.durationKnown) return song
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
    val hold = rememberHoldToSpeedUp(connection, options)
    Box(
        modifier
            .background(Color.Black)
            .semantics { onClick(label) { onFullscreen(); true } }
            .pointerInput(options.gesturesLocked, options.holdSpeed) {
                detectTapGestures(
                    onTap = { onFullscreen() },
                    onLongPress = { hold.start() },
                    onPress = {
                        tryAwaitRelease()
                        hold.stop()
                    },
                )
            },
    ) {
        Cover(
            url = largeThumbnail(song?.thumbnailUrl),
            fallbackUrl = song?.thumbnailUrl,
            size = null,
            shape = RectangleShape,
            modifier = Modifier.fillMaxSize(),
        )
        VideoSurface(connection, state.isPlaying, Modifier.fillMaxSize())
        VideoLoading(state, size = LoadingSize.Small, modifier = Modifier.align(Alignment.Center))
        if (hold.held) SpeedBadge(options.holdSpeed, Modifier.align(Alignment.TopCenter).padding(top = 10.dp))
        if (options.captions) {
            VideoCaptions(
                lyrics,
                player,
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
 * lyrics can't follow the video, so they stay on the lyrics screen. [boxed] puts a dark box behind
 * the text; without it a shadow keeps the text readable and the video stays in view.
 */
@Composable
internal fun VideoCaptions(
    lyrics: LyricsViewModel,
    player: PlayerViewModel,
    modifier: Modifier = Modifier,
    style: TextStyle = FrequencyTheme.type.bodyStrong,
    maxLines: Int = 2,
    boxed: Boolean = true,
) {
    val state by lyrics.state.collectAsStateWithLifecycle()
    if ((state as? LyricsState.Ready)?.lyrics?.synced.isNullOrEmpty()) return
    val captions = remember(player, state) { player.connection.positionEvery(state.captionTickMs).map(state::captionAt).distinctUntilChanged() }
    val caption = captions.collectAsStateWithLifecycle(initialValue = null).value ?: return
    Text(
        buildAnnotatedString {
            append(caption.text)
            addStyle(SpanStyle(color = Color.White.copy(alpha = UNSUNG_ALPHA)), caption.sung, caption.text.length)
        },
        style = if (boxed) style else style.copy(shadow = Shadow(Color.Black, blurRadius = 6f)),
        color = Color.White,
        textAlign = TextAlign.Center,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = if (boxed) {
            modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        } else {
            modifier
        },
    )
}

/** A line over a video, of which the first [sung] letters have been sung. The rest is a little fainter. */
internal data class Caption(val text: String, val sung: Int = text.length)

/** The timed line being sung at [positionMs], or null when there is none (or the lyrics aren't timed). */
internal fun LyricsState.captionAt(positionMs: Long): Caption? {
    val lines = (this as? LyricsState.Ready)?.lyrics?.synced ?: return null
    val line = lines.getOrNull(Lrc.currentIndex(lines, positionMs))?.takeIf { it.text.isNotBlank() } ?: return null
    return Caption(line.text, line.lettersSung(positionMs))
}

/** Words follow each other faster than lines, so captions with them look at the time more often. */
internal val LyricsState.captionTickMs: Long
    get() = if ((this as? LyricsState.Ready)?.lyrics?.hasWords == true) 50 else 250

/** How strong the words of a caption are before they are sung: still easy to read over a video. */
internal const val UNSUNG_ALPHA = 0.62f

/** Captions on or off, and the picture quality: the same menu on the small video and in fullscreen. */
@Composable
private fun VideoOptionsMenu(expanded: Boolean, onDismiss: () -> Unit, options: VideoOptions, lyrics: LyricsViewModel) {
    val colors = FrequencyTheme.colors
    val available = captionsAvailable(lyrics)
    FrequencyMenu(expanded = expanded, onDismissRequest = onDismiss) {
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
        DropdownMenuItem(
            text = {
                Column {
                    Text(stringResource(R.string.video_lock))
                    Text(stringResource(R.string.video_lock_summary), style = FrequencyTheme.type.caption, color = colors.textSecondary)
                }
            },
            leadingIcon = { Icon(if (options.gesturesLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, contentDescription = null) },
            trailingIcon = { Switch(checked = options.gesturesLocked, onCheckedChange = null) },
            onClick = { options.onGesturesLockedChange(!options.gesturesLocked) },
        )
        HoldSpeedItem(options, onDismiss)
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
 * "Speed while held" on one line, with the chosen speed at its side. It is rarely changed, so the
 * speeds stay folded away until a tap on the line opens them right below it, in the same menu. (A
 * menu of their own would be placed by the window it opens from, far from the line.)
 */
@Composable
internal fun HoldSpeedItem(options: VideoOptions, onDismiss: () -> Unit) {
    val colors = FrequencyTheme.colors
    var picking by remember { mutableStateOf(false) }
    val open = picking && !options.gesturesLocked
    DropdownMenuItem(
        text = { Text(stringResource(R.string.video_hold_speed)) },
        leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatSpeed(options.holdSpeed), style = FrequencyTheme.type.bodyStrong)
                Icon(if (open) Icons.Rounded.ArrowDropUp else Icons.Rounded.ArrowDropDown, contentDescription = null, tint = colors.textSecondary)
            }
        },
        enabled = !options.gesturesLocked,
        onClick = { picking = !picking },
    )
    if (!open) return
    BounceInColumn(lead = false, rise = MenuRise) {
        VIDEO_HOLD_SPEEDS.forEach { speed ->
            DropdownMenuItem(
                // In line with the label above, past its icon.
                text = { Text(formatSpeed(speed), modifier = Modifier.padding(start = 36.dp)) },
                trailingIcon = { if (speed == options.holdSpeed) Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.video_quality_chosen)) },
                onClick = {
                    onDismiss()
                    if (speed != options.holdSpeed) options.onHoldSpeedChange(speed)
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
            video.offline -> stringResource(R.string.video_offline_song)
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
 * The video over the whole screen, turned sideways (by itself with [turnScreen], otherwise the
 * phone already is), with the system bars hidden. A tap shows or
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
    turnScreen: Boolean,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val connection = viewModel.connection
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val previousOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (turnScreen) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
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
    val toggleLabel = stringResource(if (controlsShown) R.string.video_hide_controls else R.string.video_show_controls)
    val hold = rememberHoldToSpeedUp(connection, options)
    var seekFlash by remember { mutableStateOf<SeekFlash?>(null) }
    // Pinch out to fill the screen (cropping the edges), pinch in to see the whole picture.
    var fill by rememberSaveable { mutableStateOf(false) }
    var seekFlashCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(seekFlashCount) {
        delay(SEEK_FLASH_MS)
        seekFlash = null
    }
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
                .semantics {
                    onClick(toggleLabel) {
                        controlsShown = !controlsShown
                        true
                    }
                }
                .clipToBounds()
                .pointerInput(options.gesturesLocked) {
                    if (!options.gesturesLocked) detectPinch { zoomedIn -> fill = zoomedIn }
                }
                .pointerInput(options.gesturesLocked, options.holdSpeed) {
                    detectTapGestures(
                        onTap = {
                            controlsShown = !controlsShown
                            touches++
                        },
                        // Double-tap the left half to go back 10 seconds, the right half to go forward.
                        onDoubleTap = if (options.gesturesLocked) {
                            null
                        } else {
                            { at ->
                                val forward = at.x > size.width / 2
                                connection.seekBy(if (forward) SEEK_STEP_MS else -SEEK_STEP_MS)
                                seekFlash = if (forward) SeekFlash.Forward else SeekFlash.Back
                                seekFlashCount++
                            }
                        },
                        onLongPress = { hold.start() },
                        onPress = {
                            tryAwaitRelease()
                            hold.stop()
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            val aspect = state.videoAspect()
            val screenAspect = constraints.maxWidth.toFloat() / constraints.maxHeight.coerceAtLeast(1)
            val fit = when {
                // Filling: the picture keeps its shape and runs past the screen on two sides.
                fill && screenAspect > aspect -> Modifier.requiredSize(maxWidth, maxWidth / aspect)
                fill -> Modifier.requiredSize(maxHeight * aspect, maxHeight)
                screenAspect > aspect -> Modifier.fillMaxHeight().aspectRatio(aspect, matchHeightConstraintsFirst = true)
                else -> Modifier.fillMaxWidth().aspectRatio(aspect)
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
                    style = FrequencyTheme.type.title,
                    maxLines = 3,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = 48.dp, end = 48.dp, bottom = bottom),
                )
            }
            seekFlash?.let { flash ->
                SeekFlashLabel(
                    forward = flash == SeekFlash.Forward,
                    modifier = Modifier
                        .align(if (flash == SeekFlash.Forward) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 64.dp),
                )
            }
            if (hold.held) SpeedBadge(options.holdSpeed, Modifier.align(Alignment.TopCenter).padding(top = 24.dp))
            // Under the controls, so the play button stays reachable while it loads.
            VideoLoading(
                state,
                size = if (controlsShown) LoadingSize.Small else LoadingSize.Large,
                modifier = Modifier.align(Alignment.Center).then(if (controlsShown) Modifier.padding(top = 150.dp) else Modifier),
            )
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

internal enum class LoadingSize { Tiny, Small, Large }

/**
 * Says why the picture isn't moving: a spinner while it loads, then, if loading drags on, that it
 * is waiting for the network; and plainly when there is no connection at all.
 */
@Composable
internal fun VideoLoading(state: PlaybackState, size: LoadingSize, modifier: Modifier = Modifier) {
    val offline = state.error == PlaybackError.Offline
    val buffering = state.isBuffering && state.error == null
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(buffering) {
        slow = false
        if (buffering) {
            delay(SLOW_LOADING_MS)
            slow = true
        }
    }
    if (!offline && !buffering) return
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (offline) {
            Icon(
                Icons.Rounded.WifiOff,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(10.dp)
                    .size(if (size == LoadingSize.Large) 32.dp else 22.dp),
            )
        } else {
            CircularProgressIndicator(
                color = Color.White,
                trackColor = Color.Black.copy(alpha = 0.35f),
                strokeWidth = if (size == LoadingSize.Large) 4.dp else 3.dp,
                modifier = Modifier.size(
                    when (size) {
                        LoadingSize.Tiny -> 24.dp
                        LoadingSize.Small -> 36.dp
                        LoadingSize.Large -> 48.dp
                    },
                ),
            )
        }
        val words = when {
            size == LoadingSize.Tiny -> null
            offline -> stringResource(R.string.video_no_connection)
            slow -> stringResource(R.string.video_slow_connection)
            else -> null
        }
        if (words != null) {
            Text(
                words,
                style = if (size == LoadingSize.Large) FrequencyTheme.type.bodyStrong else FrequencyTheme.type.caption,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(top = 8.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

private enum class SeekFlash { Back, Forward }

/**
 * Watches two-finger pinches without taking the touches from the other gestures. When the
 * fingers lift, a pinch that spread past 15% reports true (fill), one that closed past 15% false.
 */
private suspend fun PointerInputScope.detectPinch(onPinch: (zoomedIn: Boolean) -> Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var zoom = 1f
        var pinched = false
        do {
            val event = awaitPointerEvent()
            if (event.changes.count { it.pressed } >= 2) {
                zoom *= event.calculateZoom()
                pinched = true
            }
        } while (event.changes.any { it.pressed })
        if (pinched && zoom > 1.15f) onPinch(true)
        if (pinched && zoom < 0.87f) onPinch(false)
    }
}

/** "−10 s" or "+10 s" on the side that was double-tapped. */
@Composable
private fun SeekFlashLabel(forward: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (forward) Icons.Rounded.Forward10 else Icons.Rounded.Replay10,
            contentDescription = null,
            tint = Color.White,
        )
        Text(
            stringResource(if (forward) R.string.video_seek_forward else R.string.video_seek_back),
            style = FrequencyTheme.type.bodyStrong,
            color = Color.White,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val CONTROLS_HIDE_MS = 3_000L

/** Loading longer than this is worth explaining. */
private const val SLOW_LOADING_MS = 4_000L
private const val PIP_MIN_ASPECT = 0.42f
private const val PIP_MAX_ASPECT = 2.39f
private const val SEEK_STEP_MS = 10_000L
private const val SEEK_FLASH_MS = 700L
