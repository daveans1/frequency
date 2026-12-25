package com.daveans.frequency.feature.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.FilledRoundButton
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.SecondaryButton
import com.daveans.frequency.core.design.component.largeThumbnail
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.SongOptionExtra
import com.daveans.frequency.core.design.music.nowPlayingGlow
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.player.PlaybackError
import com.daveans.frequency.core.player.PlaybackState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The full player, drawn over everything while [PlayerSheetState.fraction] is above zero.
 * It slides up from the dock with the finger and back down on a downward drag or Back.
 */
@Composable
fun PlayerOverlay(
    viewModel: PlayerViewModel,
    sheet: PlayerSheetState,
    comments: CommentsViewModel,
    lyrics: LyricsViewModel,
    tintFromCover: Boolean,
    showCommentDots: Boolean,
    onOpenUpNext: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onTryAnotherMethod: () -> Unit,
    videoOptions: VideoOptions = VideoOptions(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val song = state.current
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = sheet.isExpanded && !showLyrics) { sheet.collapse() }
    // Back on the lyrics returns to the song front, not out of the player.
    BackHandler(enabled = sheet.isExpanded && showLyrics) { showLyrics = false }
    if (!sheet.isExpanded && showLyrics && sheet.fraction <= 0f) showLyrics = false
    // Fullscreen ends with the video: the switch went back to Song, or the next song has none.
    if (fullscreen && (song == null || !state.video.wanted || !state.video.available || !sheet.isExpanded)) fullscreen = false
    if (song == null || sheet.fraction <= 0f) return
    // While a video plays, its lyrics come with it, for captions and for the lyrics screen.
    val lyricsSong = lyricsSongFor(song, state)
    LaunchedEffect(lyricsSong.id, state.video.playing) { if (state.video.playing) lyrics.load(lyricsSong) }

    // Leaving the app while a video is on screen and playing keeps it going in a small window.
    PictureInPictureOnLeave(
        enabled = videoOptions.pictureInPicture && state.video.playing && state.isPlaying,
        aspect = state.videoAspect(),
        connection = viewModel.connection,
        lyrics = lyrics,
        captions = videoOptions.captions,
    )
    if (rememberIsInPictureInPicture()) {
        // The small window shows only the video and its captions. Its ✕ stops the activity, which drops the
        // picture, and the song plays on.
        PictureInPictureVideo(viewModel, lyrics, state, captions = videoOptions.captions)
        return
    }

    val tint by rememberPlayerTint(song.thumbnailUrl, tintFromCover)
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        sheet.heightPx = height
        // Lyrics are a layer over Now playing: 0 is fully open, [height] is closed. Swiping it
        // down (from anywhere, or past the top of the lines) or Back slides it off and shows
        // the song front again; only a swipe on the front collapses the player.
        var lyricsOffset by remember { mutableFloatStateOf(if (showLyrics) 0f else height) }
        var lyricsJob by remember { mutableStateOf<Job?>(null) }
        fun slideLyrics(open: Boolean, velocity: Float = 0f) {
            lyricsJob?.cancel()
            val target = if (open) 0f else height
            if (reduceMotion) {
                lyricsOffset = target
                return
            }
            lyricsJob = scope.launch {
                animate(lyricsOffset, target, velocity, spring(dampingRatio = 0.9f, stiffness = 450f)) { value, _ -> lyricsOffset = value }
            }
        }
        LaunchedEffect(showLyrics) { slideLyrics(showLyrics) }
        // A new height (rotation, split screen) keeps closed lyrics fully off screen.
        LaunchedEffect(height) { if (!showLyrics) lyricsOffset = height }
        fun dragLyrics(delta: Float): Float {
            lyricsJob?.cancel()
            val next = (lyricsOffset + delta).coerceIn(0f, height)
            val used = next - lyricsOffset
            lyricsOffset = next
            return used
        }
        fun releaseLyrics(velocity: Float) {
            val close = velocity > LYRICS_FLING || (velocity > -LYRICS_FLING && lyricsOffset > height * 0.25f)
            if (close && showLyrics) showLyrics = false else slideLyrics(open = !close, velocity = velocity)
        }
        val lyricsScroll = remember(height) {
            object : NestedScrollConnection {
                // Pulled down past the first line: the rest moves the layer.
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                    if (available.y > 0f && source == NestedScrollSource.UserInput) Offset(0f, dragLyrics(available.y)) else Offset.Zero

                // While the layer is pulled down, an upward drag lifts it back before scrolling.
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                    if (available.y < 0f && lyricsOffset > 0f) Offset(0f, dragLyrics(available.y)) else Offset.Zero

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (lyricsOffset <= 0f) return Velocity.Zero
                    releaseLyrics(available.y)
                    return available
                }
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = (1f - sheet.fraction) * size.height
                    alpha = (sheet.fraction * 1.5f).coerceAtMost(1f)
                }
                .background(tint)
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta -> sheet.dragBy(delta) },
                    onDragStopped = { velocity -> sheet.settle(velocity) },
                ),
        ) {
            PlayerContent(
                viewModel = viewModel,
                comments = comments,
                state = state,
                song = song,
                showCommentDots = showCommentDots,
                onCollapse = sheet::collapse,
                onOpenUpNext = onOpenUpNext,
                onOpenComments = onOpenComments,
                onOpenLyrics = { showLyrics = true },
                onOpenSleepTimer = onOpenSleepTimer,
                onOpenEqualizer = onOpenEqualizer,
                onTryAnotherMethod = onTryAnotherMethod,
                // The inline video gives way to fullscreen, and isn't loaded under open lyrics.
                showVideo = !fullscreen && lyricsOffset > 0f,
                onFullscreen = { fullscreen = true },
                lyrics = lyrics,
                videoOptions = videoOptions,
            )
            if (lyricsOffset < height) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationY = lyricsOffset }
                        .background(tint)
                        .nestedScroll(lyricsScroll)
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta -> dragLyrics(delta) },
                            onDragStopped = { velocity -> releaseLyrics(velocity) },
                        ),
                ) {
                    LyricsBackdrop(song.thumbnailUrl, tint)
                    LyricsContent(lyrics = lyrics, player = viewModel, state = state, song = lyricsSong, onClose = { showLyrics = false })
                }
            }
        }
        if (fullscreen) {
            FullscreenVideo(
                viewModel = viewModel,
                lyrics = lyrics,
                options = videoOptions,
                state = state,
                song = song,
                onExit = { fullscreen = false },
            )
        }
    }
}

@Composable
private fun PlayerContent(
    viewModel: PlayerViewModel,
    comments: CommentsViewModel,
    state: PlaybackState,
    song: Song,
    showCommentDots: Boolean,
    onCollapse: () -> Unit,
    onOpenUpNext: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onTryAnotherMethod: () -> Unit,
    showVideo: Boolean,
    onFullscreen: () -> Unit,
    lyrics: LyricsViewModel,
    videoOptions: VideoOptions,
) {
    val colors = FrequencyTheme.colors
    val connection = viewModel.connection
    val actions = LocalMusicActions.current
    val source by viewModel.source.collectAsStateWithLifecycle()
    val commentState by comments.state.collectAsStateWithLifecycle()
    // The first page of comments loads while the player is open, for the count and the dots.
    LaunchedEffect(song.id) { comments.ensureFor(song) }
    val liked by viewModel.isLiked.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top bar: collapse, where it's playing from, audio output.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FrequencyIconButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_collapse), onCollapse)
            val from = source
            Text(
                if (from != null) stringResource(R.string.player_playing_from, from.title) else stringResource(R.string.player_now_playing),
                style = FrequencyTheme.type.label,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .then(if (from != null) Modifier.clickable { actions.openSource(from) } else Modifier)
                    .padding(vertical = 12.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            FrequencyIconButton(Icons.Rounded.Speaker, stringResource(R.string.player_output), { openOutputSwitcher(context) })
        }

        // Song or Video, when the song has a music video.
        SongVideoSwitch(state, onChange = connection::setPlayVideos, modifier = Modifier.padding(top = 4.dp))

        // The cover sits centred in whatever height is left, so the controls hug the bottom
        // instead of leaving an empty band under them on tall phones.
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            CoverStack(
                state = state,
                player = viewModel,
                lyrics = lyrics,
                videoOptions = videoOptions,
                showVideo = state.video.playing && showVideo,
                onFullscreen = onFullscreen,
                onSkipNext = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    connection.next()
                },
                onSkipPrevious = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    connection.previous()
                },
                modifier = Modifier.widthIn(max = 420.dp),
            )
        }

        // Title, artist and like.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(song.title, style = FrequencyTheme.type.title, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val artistId = song.artists.firstNotNullOfOrNull { it.id }
                Text(
                    song.artistsText,
                    style = FrequencyTheme.type.body,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (artistId != null) {
                        Modifier.clickable(onClickLabel = stringResource(R.string.player_open_artist, song.artistsText)) { actions.openArtist(artistId) }
                    } else {
                        Modifier
                    },
                )
            }
            LikeButton(liked = liked) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.toggleLike(song)
            }
        }

        val error = state.error
        if (error != null) {
            ErrorCard(error, onRetry = connection::retry, onTryAnother = onTryAnotherMethod, onSkip = connection::next)
        } else {
            SeekBar(
                viewModel,
                state,
                moments = if (showCommentDots && commentState.songId == song.id) commentState.songMoments else emptyList(),
            )
        }

        // Controls: shuffle, previous, play/pause, next, repeat.
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FrequencyIconButton(
                Icons.Rounded.Shuffle,
                stringResource(if (state.shuffle) R.string.player_shuffle_on else R.string.player_shuffle_off),
                { connection.setShuffle(!state.shuffle) },
                tint = if (state.shuffle) colors.accentStrong else colors.textSecondary,
            )
            FrequencyIconButton(
                Icons.Rounded.SkipPrevious,
                stringResource(R.string.player_previous),
                connection::previous,
                iconSize = 44.dp,
                buttonSize = 64.dp,
            )
            PlayPauseButton(isPlaying = state.isPlaying, onClick = connection::togglePlay)
            FrequencyIconButton(
                Icons.Rounded.SkipNext,
                stringResource(R.string.player_next),
                connection::next,
                enabled = state.hasNext,
                iconSize = 44.dp,
                buttonSize = 64.dp,
            )
            FrequencyIconButton(
                if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                stringResource(
                    when (state.repeatMode) {
                        Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
                        Player.REPEAT_MODE_ONE -> R.string.player_repeat_one
                        else -> R.string.player_repeat_off
                    },
                ),
                connection::cycleRepeat,
                tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) colors.accentStrong else colors.textSecondary,
            )
        }

        // Tool row: labelled tiles for lyrics, the queue, comments and more.
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ToolTile(Icons.Rounded.FormatQuote, stringResource(R.string.player_lyrics), onOpenLyrics, Modifier.weight(1f))
            ToolTile(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.player_up_next), onOpenUpNext, Modifier.weight(1f))
            CommentsButton(
                modifier = Modifier.weight(1f),
                countText = commentState.countText.takeIf { commentState.songId == song.id },
                off = commentState.status == CommentsStatus.TurnedOff && commentState.target == CommentsTarget.Song,
                onClick = onOpenComments,
            )
            val sleepLabel = stringResource(R.string.sleep_title)
            val sleepValue = sleepTimerValue(state)
            val equalizerLabel = stringResource(R.string.player_equalizer)
            ToolTile(Icons.Rounded.MoreHoriz, stringResource(R.string.player_more), modifier = Modifier.weight(1f), onClick = {
                actions.showSongOptions(
                    song,
                    listOf(
                        SongOptionExtra(sleepLabel, Icons.Rounded.Bedtime, sleepValue, onOpenSleepTimer),
                        SongOptionExtra(equalizerLabel, Icons.Rounded.Equalizer, onClick = onOpenEqualizer),
                    ),
                    fromPlayer = true,
                )
            })
        }
    }
}

/**
 * The cover card stack. The cover follows a sideways drag; past a third of its width, or on a
 * fast fling, it skips and the next cover rises from 92% behind it. The drag locks to one
 * direction, so a downward drag closes the player instead.
 */
@Composable
private fun CoverStack(
    state: PlaybackState,
    player: PlayerViewModel,
    lyrics: LyricsViewModel,
    videoOptions: VideoOptions,
    /** Shows the playing music video in the cover's place. */
    showVideo: Boolean,
    onFullscreen: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val reduceMotion = rememberReduceMotion()
    val nextSong = state.queue.getOrNull(state.currentIndex + 1)

    // A playing video takes its own shape (usually 16:9) instead of the square cover.
    val aspect = if (showVideo) state.videoAspect() else 1f
    BoxWithConstraints(modifier.fitAspect(aspect)) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val dragFraction = (abs(offset.value) / widthPx).coerceIn(0f, 1f)
        if (nextSong != null && !reduceMotion) {
            Cover(
                url = largeThumbnail(nextSong.thumbnailUrl),
                fallbackUrl = nextSong.thumbnailUrl,
                size = null,
                shape = FrequencyShapes.Card,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val scale = 0.92f + 0.08f * dragFraction
                        scaleX = scale
                        scaleY = scale
                        alpha = dragFraction
                    },
            )
        }
        val front = Modifier
            .fillMaxSize()
            .offset { IntOffset(offset.value.roundToInt(), 0) }
            .graphicsLayer { rotationZ = if (reduceMotion) 0f else offset.value / widthPx * 6f }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta -> scope.launch { offset.snapTo(offset.value + delta) } },
                onDragStopped = { velocity ->
                    val passed = abs(offset.value) > widthPx / 3 || abs(velocity) > 1500f
                    if (passed) {
                        val toNext = (offset.value + velocity * 0.05f) < 0
                        if (!reduceMotion) offset.animateTo(if (toNext) -widthPx * 1.2f else widthPx * 1.2f)
                        if (toNext) onSkipNext() else onSkipPrevious()
                        offset.snapTo(0f)
                    } else {
                        offset.animateTo(0f, spring(dampingRatio = 0.8f))
                    }
                },
            )
        // The same glow the playing song's cover has elsewhere in the app (when on in Settings).
        val glowing = front.nowPlayingGlow(COVER_CORNER) { glow -> state.current?.let { glow.isSong(it.id) } == true }
        if (showVideo) {
            InlineVideo(player, lyrics, videoOptions, state, state.current, onFullscreen, glowing.clip(FrequencyShapes.Card))
        } else {
            Cover(
                url = largeThumbnail(state.current?.thumbnailUrl),
                fallbackUrl = state.current?.thumbnailUrl,
                size = null,
                shape = FrequencyShapes.Card,
                modifier = glowing,
            )
        }
    }
}

/**
 * The largest box of this shape (width / height) that fits the room there is. Unlike `aspectRatio`
 * it never grows past the height, so with little room left the cover gets smaller instead of
 * lying over the Song/Video switch and the title.
 */
internal fun Modifier.fitAspect(aspect: Float): Modifier = layout { measurable, constraints ->
    val byHeight = if (constraints.hasBoundedHeight) constraints.maxHeight * aspect else Float.POSITIVE_INFINITY
    val width = minOf(constraints.maxWidth.toFloat(), byHeight)
    val placeable = measurable.measure(Constraints.fixed(width.roundToInt(), (width / aspect).roundToInt()))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** The corner of [FrequencyShapes.Card], for the glow to follow. */
private val COVER_CORNER = 20.dp

/** The comments icon with its count; dimmed with no number when comments are off. */
@Composable
private fun CommentsButton(countText: String?, off: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = when {
        off -> stringResource(R.string.player_comments_off)
        countText != null -> stringResource(R.string.player_comments_count, countText)
        else -> stringResource(R.string.player_comments)
    }
    // The tile shows the count when there is one; the screen reader hears the full sentence.
    ToolTile(
        Icons.Rounded.ChatBubbleOutline,
        if (!off && countText != null) countText else stringResource(R.string.player_comments),
        onClick,
        modifier,
        dimmed = off,
        description = description,
    )
}

/** A player tool: icon over a short label on a soft tile. */
@Composable
private fun ToolTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    description: String = label,
) {
    val colors = FrequencyTheme.colors
    val tint = if (dimmed) colors.textSecondary else colors.text
    Column(
        modifier
            .clip(FrequencyShapes.Small)
            .background(colors.text.copy(alpha = 0.08f))
            .clickable(onClick = onClick, role = Role.Button)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .heightIn(min = 60.dp)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            label,
            style = FrequencyTheme.type.caption,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

@Composable
internal fun SeekBar(viewModel: PlayerViewModel, state: PlaybackState, moments: List<Long>) {
    val colors = FrequencyTheme.colors
    val position by viewModel.positionMs.collectAsStateWithLifecycle(initialValue = 0L)
    // Until the song has loaded its length may be unknown: the bar stays empty and can't be moved.
    val known = state.durationMs > 0
    val duration = state.durationMs.coerceAtLeast(1L)
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = if (!known) 0f else dragging ?: (position.toFloat() / duration).coerceIn(0f, 1f)
    val thumb by animateFloatAsState(if (dragging != null) 16f else 10f, label = "thumb")
    val label = stringResource(R.string.player_seek)

    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    if (known) setProgress { target ->
                        viewModel.connection.seekTo((target * duration).toLong())
                        true
                    }
                }
                .pointerInput(duration) {
                    if (known) detectTapGestures { pos ->
                        viewModel.connection.seekTo((pos.x / size.width * duration).toLong())
                    }
                }
                .pointerInput(duration) {
                    if (known) detectHorizontalDragGestures(
                        onDragStart = { pos -> dragging = (pos.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragging?.let { viewModel.connection.seekTo((it * duration).toLong()) }
                            dragging = null
                        },
                        onDragCancel = { dragging = null },
                        onHorizontalDrag = { change, _ ->
                            dragging = (change.position.x / size.width).coerceIn(0f, 1f)
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Comment dots sit just above the track. They are for looking only: a tap here seeks
            // as usual, so a tiny dot can never be hit by mistake.
            if (moments.isNotEmpty()) {
                Canvas(Modifier.fillMaxWidth().height(4.dp).offset(y = (-9).dp)) {
                    val r = 2.dp.toPx()
                    moments.forEach { ms ->
                        val x = (ms.toFloat() / duration).coerceIn(0f, 1f) * size.width
                        drawCircle(colors.text.copy(alpha = 0.55f), radius = r, center = Offset(x, size.height / 2))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(colors.text.copy(alpha = 0.15f)))
            Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(CircleShape).background(colors.accentStrong))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val x = maxWidth * fraction - (thumb / 2).dp
                Box(Modifier.offset(x = x).size(thumb.dp).clip(CircleShape).background(colors.accentStrong))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            val shown = if (known) (fraction * duration).toLong() else position
            Text(formatTime(shown), style = FrequencyTheme.type.caption, color = colors.textSecondary, modifier = Modifier.weight(1f))
            Text(if (known) "-" + formatTime((duration - shown).coerceAtLeast(0)) else "-:--", style = FrequencyTheme.type.caption, color = colors.textSecondary)
        }
    }
}

@Composable
internal fun PlayPauseButton(isPlaying: Boolean, onClick: () -> Unit) {
    val colors = FrequencyTheme.colors
    FilledRoundButton(
        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
        contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
        onClick = onClick,
        size = 72.dp,
        iconSize = 36.dp,
        container = colors.accent,
        contentColor = colors.onAccent,
    )
}

@Composable
private fun LikeButton(liked: Boolean, onToggle: () -> Unit) {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }) {
        FrequencyIconButton(
            icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = stringResource(if (liked) R.string.player_unlike else R.string.player_like),
            onClick = {
                onToggle()
                if (!reduceMotion) scope.launch {
                    scale.animateTo(1.2f, spring(stiffness = 1500f))
                    scale.animateTo(1f, spring(dampingRatio = 0.5f))
                }
            },
        )
    }
}

/** Takes the seek bar's place when the song can't play. Kept low, so the cover keeps its size. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ErrorCard(error: PlaybackError, onRetry: () -> Unit, onTryAnother: () -> Unit, onSkip: () -> Unit) {
    val tryAgain = stringResource(R.string.player_try_again)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp)
            .clip(FrequencyShapes.Card)
            .background(FrequencyTheme.colors.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (error) {
            PlaybackError.Blocked -> {
                ErrorText(stringResource(R.string.player_blocked_title), stringResource(R.string.player_blocked_detail))
                // Buttons move to a second line on narrow screens instead of squeezing their text.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(stringResource(R.string.player_try_another), onTryAnother)
                    SecondaryButton(tryAgain, onRetry)
                }
            }
            PlaybackError.Unavailable ->
                ErrorWithButton(stringResource(R.string.player_unavailable), null, stringResource(R.string.player_next), onSkip)
            PlaybackError.Offline ->
                ErrorWithButton(stringResource(R.string.player_network_title), stringResource(R.string.player_network_detail), tryAgain, onRetry)
            is PlaybackError.Other ->
                ErrorWithButton(stringResource(R.string.player_error_other, error.detail), null, tryAgain, onRetry)
        }
    }
}

/** The words with their one button beside them, or under them when the phone's text is very large. */
@Composable
private fun ErrorWithButton(title: String, detail: String?, button: String, onClick: () -> Unit) {
    if (LocalDensity.current.fontScale > 1.3f) {
        ErrorText(title, detail)
        SecondaryButton(button, onClick)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ErrorText(title, detail, Modifier.weight(1f))
            SecondaryButton(button, onClick)
        }
    }
}

@Composable
private fun ErrorText(title: String, detail: String?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text)
        if (detail != null) Text(detail, style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
    }
}

internal fun formatTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun phoneEqualizerIntent(audioSessionId: Int, packageName: String) =
    Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
        .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
        .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
        .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)

/** True when the phone has its own equalizer app that can attach to the player's audio. */
fun hasPhoneEqualizer(context: Context): Boolean =
    phoneEqualizerIntent(0, context.packageName).resolveActivity(context.packageManager) != null

/** Opens the phone's own equalizer for the player's audio. False when the phone has none. */
fun openPhoneEqualizer(context: Context, audioSessionId: Int): Boolean = try {
    context.startActivity(phoneEqualizerIntent(audioSessionId, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
}

/** Opens Android's own output picker (phone, Bluetooth), or Bluetooth settings on older phones. */

private fun openOutputSwitcher(context: Context) {
    val panel = Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
        .putExtra("com.android.settings.panel.extra.PACKAGE_NAME", context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(panel)
    } catch (e: ActivityNotFoundException) {
        runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    } catch (e: SecurityException) {
        runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/** Faster than this (px/s, downward) and a release closes the lyrics whatever the distance. */
private const val LYRICS_FLING = 1_500f
