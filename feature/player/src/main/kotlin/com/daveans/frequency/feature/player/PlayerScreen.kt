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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.daveans.frequency.core.design.component.FilledRoundButton
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.SecondaryButton
import com.daveans.frequency.core.design.component.miniPlayerCard
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.SongOptionExtra
import com.daveans.frequency.core.design.music.nowPlayingGlow
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.isSideways
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.player.PlaybackError
import com.daveans.frequency.core.player.PlaybackState
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The full player. The mini player turns into it: its card grows to the whole screen, and its
 * cover, title, artist, buttons and progress line move to their places in it (see
 * [PlayerMorph]). It follows the finger, plays the same way on a tap, and goes back the same way on
 * a downward drag or Back.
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
    /** A sheet (Up next, Comments, a song's options) is open over the player. */
    covered: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val song = state.current
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val sideways = isSideways()
    BackHandler(enabled = sheet.isExpanded && !showLyrics) { sheet.collapse() }
    // Back on the lyrics returns to the song front, not out of the player.
    BackHandler(enabled = sheet.isExpanded && showLyrics) { showLyrics = false }
    if (!sheet.isVisible && showLyrics && !sheet.isExpanded) showLyrics = false
    // Fullscreen ends with the video: the switch went back to Song, or the next song has none.
    if (fullscreen && (song == null || !state.video.wanted || !state.video.available || !sheet.isExpanded)) fullscreen = false
    // Built a moment after the mini player shows, out of sight. Building it takes longer than a
    // frame, so doing it as the player starts to open held up the first part of the movement.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(song != null) {
        if (song != null) {
            delay(BUILD_AHEAD_MS)
            ready = true
        }
    }
    val visible = sheet.isVisible
    // Turning the phone sideways with a video on the player shows it over the whole screen. Only the
    // turn does: after Back the video stays small. A video that was opened on a phone held sideways
    // closes again when the phone is turned back; one opened upright turned the screen itself.
    var closesUpright by rememberSaveable { mutableStateOf(false) }
    fun openFullscreen() {
        closesUpright = sideways
        fullscreen = true
    }
    val videoInView = sheet.isExpanded && !showLyrics && !covered && state.video.playing
    var wasSideways by remember { mutableStateOf(sideways) }
    LaunchedEffect(sideways) {
        if (sideways == wasSideways) return@LaunchedEffect
        wasSideways = sideways
        if (sideways && videoInView && !fullscreen) openFullscreen()
        if (!sideways && closesUpright) fullscreen = false
    }
    if (song == null || (!ready && !visible)) return
    // Fully open since it last was closed. What takes work to show waits for this.
    var landed by remember { mutableStateOf(false) }
    LaunchedEffect(sheet) {
        snapshotFlow { sheet.fraction }.collect { if (it >= 1f) landed = true else if (it <= 0f) landed = false }
    }
    // While a video plays, its lyrics come with it, for captions and for the lyrics screen.
    val lyricsSong = lyricsSongFor(song, state)
    LaunchedEffect(lyricsSong.id, state.video.playing, visible) { if (state.video.playing && visible) lyrics.load(lyricsSong) }

    // Leaving the app while a video is on screen and playing keeps it going in a small window.
    PictureInPictureOnLeave(
        enabled = visible && videoOptions.pictureInPicture && state.video.playing && state.isPlaying,
        aspect = state.videoAspect(),
        connection = viewModel.connection,
        lyrics = lyrics,
        captions = videoOptions.captions,
    )
    if (visible && rememberIsInPictureInPicture()) {
        // The small window shows only the video and its captions. Its ✕ stops the activity, which drops the
        // picture, and the song plays on.
        PictureInPictureVideo(viewModel, lyrics, state, captions = videoOptions.captions)
        return
    }

    val tint by rememberPlayerTint(song.thumbnailUrl, tintFromCover)
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    val morph = sheet.morph
    val colors = FrequencyTheme.colors
    // Held sideways everything has to fit in very little height, so very large text grows less there.
    val phone = LocalDensity.current
    val density = if (sideways) Density(phone.density, phone.fontScale.coerceAtMost(SIDEWAYS_FONT_SCALE)) else phone
    val title = textSizes(phone, FrequencyTheme.type.bodyStrong, density, FrequencyTheme.type.title)
    val artist = textSizes(phone, FrequencyTheme.type.caption, density, FrequencyTheme.type.body)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { morph.setOverlay(it.positionInRoot(), it.size) }
            // The page steps back as the player comes over it.
            .drawBehind { if (visible) drawRect(Color.Black, alpha = 0.3f * sheet.fraction) },
    ) {
        val height = constraints.maxHeight.toFloat().coerceAtLeast(1f)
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
                // Until it opens, screen readers have only the mini player.
                .then(if (visible) Modifier else Modifier.clearAndSetSemantics { })
                .graphicsLayer { clipCard(morph) }
                .morphContent(morph)
                .drawBehind { drawCard(morph, colors.miniPlayerCard, colors.dockEdge, tint) }
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta -> sheet.dragBy(delta) },
                    onDragStopped = { velocity -> sheet.settle(velocity) },
                ),
        ) {
            CompositionLocalProvider(LocalDensity provides density) {
                PlayerContent(
                    viewModel = viewModel,
                    sheet = sheet,
                    sideways = sideways,
                    titleSizes = title,
                    artistSizes = artist,
                    landed = landed,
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
                    onFullscreen = ::openFullscreen,
                    lyrics = lyrics,
                    videoOptions = videoOptions,
                )
            }
            MiniPictures(morph, title, artist)
            if (lyricsOffset < height) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationY = lyricsOffset
                            // Closing the player from here: the lyrics clear first, then the rest moves.
                            alpha = smooth(sheet.fraction, 0.6f, 1f)
                        }
                        .background(tint)
                        .nestedScroll(lyricsScroll)
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta -> dragLyrics(delta) },
                            onDragStopped = { velocity -> releaseLyrics(velocity) },
                        ),
                ) {
                    LyricsBackdrop(song.thumbnailUrl, tint)
                    CompositionLocalProvider(LocalDensity provides density) {
                        LyricsContent(lyrics = lyrics, player = viewModel, state = state, song = lyricsSong, sideways = sideways, onClose = { showLyrics = false })
                    }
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
                turnScreen = !closesUpright,
                onExit = { fullscreen = false },
            )
        }
    }
}

/** The mini player's card as it turns into the player: see-through and edged at first, then the player's own colour. */
private fun DrawScope.drawCard(morph: PlayerMorph, mini: Color, edge: Color, player: Color) {
    val at = morph.fraction
    val solid = lerp(mini.copy(alpha = 1f), player, smooth(at, 0f, 0.7f))
    drawRect(solid.copy(alpha = lerp(mini.alpha, 1f, smooth(at, 0f, 0.3f))))
    val edgeShown = 1f - smooth(at, 0f, 0.6f)
    if (edgeShown > 0f) {
        val card = morph.card(at)
        val stroke = 1.dp.toPx()
        drawRoundRect(
            edge,
            topLeft = card.topLeft + Offset(stroke / 2, stroke / 2),
            size = Size(card.width - stroke, card.height - stroke),
            cornerRadius = CornerRadius(cardCorner(at) - stroke / 2),
            style = Stroke(stroke),
            alpha = edgeShown,
        )
    }
}

/** The mini player's own parts on their way, until their counterparts have taken over. */
@Composable
private fun MiniPictures(morph: PlayerMorph, title: TextSizes, artist: TextSizes) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    MiniPicture(morph, MorphPart.Progress) { moveSeekBarPicture(morph) }
    MiniPicture(morph, MorphPart.Next) { moveButtonPicture(morph, MorphPart.Next, NEXT_RATIO) }
    MiniPicture(morph, MorphPart.Play) { moveButtonPicture(morph, MorphPart.Play, PLAY_RATIO) }
    MiniPicture(morph, MorphPart.Cover) { moveCoverPicture(morph) }
    MiniPicture(morph, MorphPart.Title) { moveTextPicture(morph, MorphPart.Title, title, rtl) }
    MiniPicture(morph, MorphPart.Artist) { moveTextPicture(morph, MorphPart.Artist, artist, rtl) }
}

/** The sizes of a text in the mini player, drawn at [miniDensity], and in the full one, at [fullDensity]. */
@Composable
private fun textSizes(miniDensity: Density, mini: TextStyle, fullDensity: Density, full: TextStyle): TextSizes =
    remember(miniDensity, mini, fullDensity, full) {
        TextSizes(
            miniFont = with(miniDensity) { mini.fontSize.toPx() },
            miniLine = with(miniDensity) { mini.lineHeight.toPx() },
            fullFont = with(fullDensity) { full.fontSize.toPx() },
            fullLine = with(fullDensity) { full.lineHeight.toPx() },
        )
    }

/**
 * The full player's parts: the bar at the top, the cover, and under it the words, the seek bar, the
 * controls and the tools. Held [sideways], all but the cover stand beside it (see [PlayerLayout]).
 */
@Composable
private fun PlayerContent(
    viewModel: PlayerViewModel,
    sheet: PlayerSheetState,
    sideways: Boolean,
    titleSizes: TextSizes,
    artistSizes: TextSizes,
    landed: Boolean,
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
    val connection = viewModel.connection
    val commentState by comments.state.collectAsStateWithLifecycle()
    val morph = sheet.morph
    // The first page of comments loads while the player is open, for the count and the dots.
    LaunchedEffect(song.id, landed) { if (landed) comments.ensureFor(song) }
    val haptics = LocalHapticFeedback.current

    // On its way to and from the mini player nothing may be cut off, as a part that scrolls is.
    val open by remember(morph) { derivedStateOf { morph.fraction >= 1f } }
    PlayerLayout(
        sideways = sideways,
        scrolls = state.error != null && open,
        top = {
            TopBar(viewModel, state, sideways, onCollapse, Modifier.graphicsLayer { revealWithTop(morph) })
        },
        cover = {
            CoverStack(
                sheet = sheet,
                landed = landed,
                state = state,
                player = viewModel,
                lyrics = lyrics,
                videoOptions = videoOptions,
                // The cover makes the trip; the video starts once it is there.
                showVideo = state.video.playing && showVideo && landed,
                onFullscreen = onFullscreen,
                onSkipNext = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    connection.next()
                },
                onSkipPrevious = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    connection.previousSong()
                },
                modifier = Modifier.widthIn(max = 420.dp),
            )
        },
        bottom = {
            SongWords(viewModel, song, morph, titleSizes, artistSizes, sideways)
            Column {
                // The top of whichever of the two shows, down to twice the depth of the seek bar's track, so
                // its middle is the track. Measured outside the box that moves, which would count the move.
                val seekTop = if (sideways) 0.dp else SEEK_TOP
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .layout { measurable, constraints ->
                            val depth = ((seekTop + SEEK_TOUCH_HEIGHT / 2) * 2).roundToPx()
                            val placeable = measurable.measure(constraints.copy(minHeight = depth, maxHeight = depth))
                            layout(placeable.width, 0) { placeable.place(0, 0) }
                        }
                        .fullPart(morph, MorphPart.Progress),
                )
                val error = state.error
                if (error != null) {
                    Box(Modifier.graphicsLayer { revealBeside(morph, MorphPart.Progress) }) {
                        ErrorCard(error, onRetry = connection::retry, onTryAnother = onTryAnotherMethod, onSkip = connection::next)
                    }
                } else {
                    Box(Modifier.graphicsLayer { moveSeekBar(morph) }) {
                        SeekBar(
                            viewModel,
                            state,
                            moments = if (showCommentDots && commentState.songId == song.id) commentState.songMoments else emptyList(),
                            top = seekTop,
                            stretch = { morph.lineStretch() },
                        )
                    }
                }
            }
            Controls(viewModel, state, morph, sideways)
            Tools(song, state, commentState, sideways, onOpenLyrics, onOpenUpNext, onOpenComments, onOpenSleepTimer, onOpenEqualizer, Modifier.graphicsLayer { revealFromBottom(morph) })
        },
    )
}

/**
 * Where the player's parts go. Upright they are stacked: [top], the [cover] centred in whatever
 * height is left (so the controls hug the bottom instead of leaving an empty band under them on
 * tall phones), and [bottom]. Held [sideways], the cover has one side to itself, as high as the
 * screen, and the rest is stacked on the other.
 *
 * It is one layout for both, so turning the phone only moves the parts: nothing is built again, and
 * a playing video goes on. With [scrolls], what doesn't fit beside the cover can be scrolled to.
 */
@Composable
internal fun PlayerLayout(
    sideways: Boolean,
    scrolls: Boolean = false,
    top: @Composable () -> Unit,
    cover: @Composable () -> Unit,
    bottom: @Composable ColumnScope.() -> Unit,
) {
    Layout(
        contents = listOf(
            { Box { top() } },
            { Box { cover() } },
            {
                val scroll = rememberScrollState()
                Column(
                    // Only when there is something to scroll to: a drag down closes the player.
                    if (sideways && scrolls) Modifier.verticalScroll(scroll, enabled = scroll.maxValue in 1..<Int.MAX_VALUE) else Modifier,
                    verticalArrangement = if (sideways) Arrangement.SpaceBetween else Arrangement.Top,
                    content = bottom,
                )
            },
        ),
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = if (sideways) 8.dp else 0.dp),
    ) { (topPart, coverPart, bottomPart), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val coverGap = COVER_GAP.roundToPx()
        if (sideways) {
            val between = SIDES_GAP.roundToPx()
            val coverRoom = (width - between - CONTROLS_WIDTH.roundToPx()).coerceAtLeast(0)
            val coverPlaced = coverPart.single().measure(Constraints(maxWidth = coverRoom, maxHeight = height))
            val side = (width - between - coverPlaced.width).coerceAtLeast(0)
            val topPlaced = topPart.single().measure(Constraints(minWidth = side, maxWidth = side, maxHeight = height))
            val left = (height - topPlaced.height).coerceAtLeast(0)
            val bottomPlaced = bottomPart.single().measure(Constraints.fixed(side, left))
            layout(width, height) {
                coverPlaced.placeRelative(0, (height - coverPlaced.height) / 2)
                topPlaced.placeRelative(width - side, 0)
                bottomPlaced.placeRelative(width - side, topPlaced.height)
            }
        } else {
            val stacked = Constraints(minWidth = width, maxWidth = width, maxHeight = height)
            val topPlaced = topPart.single().measure(stacked)
            val bottomPlaced = bottomPart.single().measure(stacked)
            val left = (height - topPlaced.height - bottomPlaced.height).coerceAtLeast(0)
            val coverPlaced = coverPart.single().measure(Constraints(maxWidth = width, maxHeight = (left - coverGap * 2).coerceAtLeast(0)))
            layout(width, height) {
                topPlaced.placeRelative(0, 0)
                coverPlaced.placeRelative((width - coverPlaced.width) / 2, topPlaced.height + (left - coverPlaced.height) / 2)
                bottomPlaced.placeRelative(0, height - bottomPlaced.height)
            }
        }
    }
}

/** Collapse, where it's playing from, and the audio output; and the Song/Video switch, when the song has a music video. */
@Composable
private fun TopBar(viewModel: PlayerViewModel, state: PlaybackState, sideways: Boolean, onCollapse: () -> Unit, modifier: Modifier) {
    val source by viewModel.source.collectAsStateWithLifecycle()
    val actions = LocalMusicActions.current
    val context = LocalContext.current
    val setPlayVideos = viewModel.connection::setPlayVideos
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FrequencyIconButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_collapse), onCollapse)
            if (sideways && state.video.available) {
                // No height to spare for a line of its own here.
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { SongVideoSwitch(state, onChange = setPlayVideos) }
            } else {
                val from = source
                Text(
                    if (from != null) stringResource(R.string.player_playing_from, from.title) else stringResource(R.string.player_now_playing),
                    style = FrequencyTheme.type.label,
                    color = FrequencyTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (from != null) Modifier.clickable { actions.openSource(from) } else Modifier)
                        .padding(vertical = 12.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FrequencyIconButton(Icons.Rounded.Speaker, stringResource(R.string.player_output), { openOutputSwitcher(context) })
        }
        if (!sideways) SongVideoSwitch(state, onChange = setPlayVideos, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Title, artist and like. */
@Composable
private fun SongWords(viewModel: PlayerViewModel, song: Song, morph: PlayerMorph, titleSizes: TextSizes, artistSizes: TextSizes, sideways: Boolean) {
    val colors = FrequencyTheme.colors
    val actions = LocalMusicActions.current
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val liked by viewModel.isLiked.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = FrequencyTheme.type.title,
                color = colors.text,
                maxLines = if (sideways) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fullPart(morph, MorphPart.Title) { moveText(morph, MorphPart.Title, titleSizes, rtl) },
            )
            Text(
                song.artistsText,
                style = FrequencyTheme.type.body,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fullPart(morph, MorphPart.Artist) { moveText(morph, MorphPart.Artist, artistSizes, rtl) }
                    .then(
                        if (song.artists.any { it.id != null }) {
                            Modifier.clickable(onClickLabel = stringResource(R.string.player_open_artist, song.artistsText)) { actions.chooseArtist(song.artists) }
                        } else {
                            Modifier
                        },
                    ),
            )
        }
        Box(Modifier.graphicsLayer { revealBeside(morph, MorphPart.Progress) }) {
            LikeButton(liked = liked) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.toggleLike(song)
            }
        }
    }
}

/** Shuffle, previous, play/pause, next, repeat. */
@Composable
private fun Controls(viewModel: PlayerViewModel, state: PlaybackState, morph: PlayerMorph, sideways: Boolean) {
    val colors = FrequencyTheme.colors
    val connection = viewModel.connection
    Row(
        Modifier.fillMaxWidth().padding(vertical = if (sideways) 0.dp else 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val beside = Modifier.graphicsLayer { revealBeside(morph, MorphPart.Play) }
        FrequencyIconButton(
            Icons.Rounded.Shuffle,
            stringResource(if (state.shuffle) R.string.player_shuffle_on else R.string.player_shuffle_off),
            { connection.setShuffle(!state.shuffle) },
            beside,
            tint = if (state.shuffle) colors.accentStrong else colors.textSecondary,
        )
        FrequencyIconButton(
            Icons.Rounded.SkipPrevious,
            stringResource(R.string.player_previous),
            connection::previous,
            beside,
            iconSize = PLAYER_SKIP_ICON,
            buttonSize = 64.dp,
        )
        PlayPauseButton(
            isPlaying = state.isPlaying,
            onClick = connection::togglePlay,
            modifier = Modifier.fullPart(morph, MorphPart.Play) { moveButton(morph, MorphPart.Play, PLAY_RATIO) },
            size = if (sideways) 64.dp else 72.dp,
        )
        FrequencyIconButton(
            Icons.Rounded.SkipNext,
            stringResource(R.string.player_next),
            connection::next,
            Modifier.fullPart(morph, MorphPart.Next) { moveButton(morph, MorphPart.Next, NEXT_RATIO) },
            enabled = state.hasNext,
            iconSize = PLAYER_SKIP_ICON,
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
            beside,
            tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) colors.accentStrong else colors.textSecondary,
        )
    }
}

/** Labelled tiles for lyrics, the queue, comments and more. */
@Composable
private fun Tools(
    song: Song,
    state: PlaybackState,
    comments: CommentsUiState,
    sideways: Boolean,
    onOpenLyrics: () -> Unit,
    onOpenUpNext: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    modifier: Modifier,
) {
    val actions = LocalMusicActions.current
    Row(
        modifier.fillMaxWidth().then(if (sideways) Modifier else Modifier.padding(top = 8.dp, bottom = 12.dp)),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ToolTile(Icons.Rounded.FormatQuote, stringResource(R.string.player_lyrics), onOpenLyrics, Modifier.weight(1f), low = sideways)
        ToolTile(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.player_up_next), onOpenUpNext, Modifier.weight(1f), low = sideways)
        CommentsButton(
            modifier = Modifier.weight(1f),
            countText = comments.countText.takeIf { comments.songId == song.id },
            off = comments.status == CommentsStatus.TurnedOff && comments.target == CommentsTarget.Song,
            onClick = onOpenComments,
            low = sideways,
        )
        val sleepLabel = stringResource(R.string.sleep_title)
        val sleepValue = sleepTimerValue(state)
        val equalizerLabel = stringResource(R.string.player_equalizer)
        ToolTile(Icons.Rounded.MoreHoriz, stringResource(R.string.player_more), modifier = Modifier.weight(1f), low = sideways, onClick = {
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

/**
 * The cover card stack. The cover follows a sideways drag; let go past a third of its width, or
 * with a flick, it skips to the song whose cover rises from 92% behind it, and otherwise it goes
 * back to its place. The drag locks to one direction, so a downward drag closes the player instead.
 */
@Composable
private fun CoverStack(
    sheet: PlayerSheetState,
    landed: Boolean,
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
    val reduceMotion = rememberReduceMotion()
    val before = state.songBefore
    val after = state.songAfter
    val swipe = rememberCoverSwipeState(
        songKey = state.currentIndex to state.current?.id,
        hasPrevious = before != null,
        hasNext = after != null,
        onSkip = { way -> if (way == CoverSwipe.Next) onSkipNext() else onSkipPrevious() },
    )

    val morph = sheet.morph
    val reconnects = rememberReconnects()
    // A playing video takes its own shape (usually 16:9) instead of the square cover, from the
    // start, so nothing changes size when the picture comes on.
    val aspect = if (state.video.playing) state.videoAspect() else 1f
    val miniCorner = with(LocalDensity.current) { MINI_COVER_CORNER.toPx() }
    val fullCorner = with(LocalDensity.current) { COVER_CORNER.toPx() }
    Box(
        modifier
            .fitAspect(aspect)
            .fullPart(morph, MorphPart.Cover) { moveCover(morph) }
            .coverSwipe(swipe),
    ) {
        // The neighbours show only in a swipe, so they needn't be ready while the player opens.
        if (!reduceMotion && landed) {
            CoverBehind(before, reconnects) { width -> swipe.offset / width }
            CoverBehind(after, reconnects) { width -> -swipe.offset / width }
        }
        val front = Modifier
            .fillMaxSize()
            .absoluteOffset { IntOffset(swipe.offset.roundToInt(), 0) }
            .graphicsLayer { rotationZ = if (reduceMotion || size.width <= 0f) 0f else swipe.offset / size.width * 6f }
        val picture = front.graphicsLayer { clipCover(morph, miniCorner, fullCorner) }
        if (showVideo) {
            InlineVideo(player, lyrics, videoOptions, state, state.current, onFullscreen, picture.clip(FrequencyShapes.Card))
        } else {
            PlayerCover(state.current?.thumbnailUrl, reconnects, picture)
        }
        // The same glow the playing song's cover has elsewhere in the app (when on in Settings),
        // once the cover is nearly in its place.
        if (sheet.isVisible) {
            Box(
                front
                    .graphicsLayer {
                        alpha = smooth(morph.fraction, 0.75f, 1f)
                        // The glow is drawn past the edges, which its own layer would cut off.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .nowPlayingGlow(COVER_CORNER) { glow -> state.current?.let { glow.isSong(it.id) } == true },
            )
        }
    }
}

/** A neighbouring song's cover behind the front one. It rises as [shown] goes from 0 (or below) to 1. */
@Composable
private fun CoverBehind(song: Song?, reconnects: Int, shown: (width: Float) -> Float) {
    if (song == null) return
    PlayerCover(
        song.thumbnailUrl,
        reconnects,
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val fraction = if (size.width > 0f) shown(size.width).coerceIn(0f, 1f) else 0f
                val scale = 0.92f + 0.08f * fraction
                scaleX = scale
                scaleY = scale
                alpha = fraction
            },
    )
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

/** The corner of [FrequencyShapes.Small], which the mini player's cover has. */
private val MINI_COVER_CORNER = 14.dp

/** Icon sizes in the mini player as a share of the same icon's size here. */
private val PLAYER_PLAY_ICON = 36.dp
private val PLAYER_SKIP_ICON = 44.dp
private val PLAY_RATIO = MINI_PLAY_ICON / PLAYER_PLAY_ICON
private val NEXT_RATIO = MINI_NEXT_ICON / PLAYER_SKIP_ICON

/** The seek bar's track runs through the middle of a strip this high, this far down. */
private val SEEK_TOP = 12.dp
private val SEEK_TOUCH_HEIGHT = 48.dp

/** Over and under the cover, upright. */
private val COVER_GAP = 12.dp

/** Between the cover and the rest on a phone held sideways, and the least width that rest needs. */
private val SIDES_GAP = 28.dp
private val CONTROLS_WIDTH = 304.dp

/** Large text grows this much at most on a phone held sideways. */
private const val SIDEWAYS_FONT_SCALE = 1.3f

/** With text larger than this, the low tiles of a phone held sideways show only their icons. */
private const val LOW_TILE_FONT_SCALE = 1.15f

/** After the mini player has come in, and before anyone is likely to open it. */
private const val BUILD_AHEAD_MS = 700L

/** The comments icon with its count; dimmed with no number when comments are off. */
@Composable
private fun CommentsButton(countText: String?, off: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, low: Boolean = false) {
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
        low = low,
        description = description,
    )
}

/** A player tool: icon over a short label on a soft tile. A [low] one takes as little height as a finger needs. */
@Composable
private fun ToolTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    low: Boolean = false,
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
            .heightIn(min = if (low) 48.dp else 60.dp)
            .padding(vertical = if (low) 5.dp else 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (low) 2.dp else 4.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        if (!low || LocalDensity.current.fontScale <= LOW_TILE_FONT_SCALE) {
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
}

/** The seek bar. While its owner [stretch]es it along the way, its handle and the times keep their shape. */
@Composable
internal fun SeekBar(
    viewModel: PlayerViewModel,
    state: PlaybackState,
    moments: List<Long>,
    top: Dp = SEEK_TOP,
    stretch: () -> Float = { 1f },
) {
    val colors = FrequencyTheme.colors
    val (atStart, atEnd) = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f to 0f else 0f to 1f
    fun Modifier.unstretched(from: Float) = graphicsLayer {
        transformOrigin = TransformOrigin(from, 0.5f)
        scaleX = 1f / stretch().coerceAtLeast(0.1f)
    }
    val position by viewModel.positionMs.collectAsStateWithLifecycle(initialValue = 0L)
    // Until the song has loaded its length may be unknown: the bar stays empty and can't be moved.
    val known = state.durationMs > 0
    val duration = state.durationMs.coerceAtLeast(1L)
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = if (!known) 0f else dragging ?: (position.toFloat() / duration).coerceIn(0f, 1f)
    val thumb by animateFloatAsState(if (dragging != null) 16f else 10f, label = "thumb")
    val label = stringResource(R.string.player_seek)

    Column(Modifier.fillMaxWidth().padding(top = top)) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = SEEK_TOUCH_HEIGHT)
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
                Box(Modifier.offset(x = x).size(thumb.dp).unstretched(0.5f).clip(CircleShape).background(colors.accentStrong))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            val shown = if (known) (fraction * duration).toLong() else position
            Text(formatTime(shown), style = FrequencyTheme.type.caption, color = colors.textSecondary, modifier = Modifier.weight(1f).unstretched(atStart))
            Text(
                if (known) "-" + formatTime((duration - shown).coerceAtLeast(0)) else "-:--",
                style = FrequencyTheme.type.caption,
                color = colors.textSecondary,
                modifier = Modifier.unstretched(atEnd),
            )
        }
    }
}

@Composable
internal fun PlayPauseButton(isPlaying: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 72.dp) {
    val colors = FrequencyTheme.colors
    FilledRoundButton(
        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
        contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
        onClick = onClick,
        modifier = modifier,
        size = size,
        iconSize = PLAYER_PLAY_ICON,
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
