package com.daveans.frequency.feature.player

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.Placeholder
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.player.PlaybackState
import kotlin.math.PI
import kotlin.math.sin

/**
 * Behind the lyrics: the cover, heavily blurred and faint, over the player's tint, so the page
 * takes on the song's colours the way the big streaming apps do. A second wash of the tint keeps
 * text contrast where the tint alone guarantees it. Blur needs Android 12; older phones keep the
 * plain tint.
 */
@Composable
internal fun LyricsBackdrop(coverUrl: String?, tint: Color) {
    if (coverUrl == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    Box(Modifier.fillMaxSize()) {
        Cover(
            resizeThumbnail(coverUrl, 240),
            Modifier.fillMaxSize().blur(80.dp, BlurredEdgeTreatment.Rectangle).graphicsLayer { alpha = 0.55f },
            size = null,
            shape = RectangleShape,
        )
        Box(Modifier.fillMaxSize().background(tint.copy(alpha = 0.72f)))
    }
}

/**
 * Lyrics on the player's tint, over half of it or the full screen: a small song header, synced lines in big type with
 * the current line larger and full contrast (it glides to the middle, and its words light up as
 * they are sung when their times are known), tap a line to jump there,
 * and in full a compact seek bar and controls at the bottom (beside the lines on a phone held
 * [sideways]). Half open those are below the screen, and Play or Pause is in the header instead.
 * Plain lyrics simply scroll. See [LyricsSheetState].
 */
@Composable
internal fun LyricsContent(
    lyrics: LyricsViewModel,
    player: PlayerViewModel,
    state: PlaybackState,
    song: Song,
    sideways: Boolean,
    sheet: LyricsSheetState,
) {
    LaunchedEffect(song.id) { lyrics.load(song) }
    val lyricsState by lyrics.state.collectAsStateWithLifecycle()

    LyricsPage(
        sideways = sideways,
        below = { sheet.below },
        belowAtRest = with(LocalDensity.current) { sheet.belowAtRest.toDp() },
        header = {
            LyricsHeader(
                song,
                full = sheet.isFull,
                isPlaying = state.isPlaying,
                onTogglePlay = player.connection::togglePlay,
                onToggleFull = if (sheet.hasHalf) sheet::toggleFull else null,
                onClose = sheet::close,
                sideways = sideways,
            )
        },
        controls = {
            SeekBar(player, state, moments = emptyList())
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FrequencyIconButton(Icons.Rounded.SkipPrevious, stringResource(R.string.player_previous), player.connection::previous, iconSize = 44.dp, buttonSize = 64.dp)
                PlayPauseButton(isPlaying = state.isPlaying, onClick = player.connection::togglePlay)
                FrequencyIconButton(Icons.Rounded.SkipNext, stringResource(R.string.player_next), player.connection::next, enabled = state.hasNext, iconSize = 44.dp, buttonSize = 64.dp)
            }
        },
    ) { bars ->
        when (val s = lyricsState) {
            LyricsState.Loading -> Column(Modifier.padding(bars).padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                repeat(6) { i -> Placeholder(Modifier.fillMaxWidth(if (i % 2 == 0) 0.85f else 0.6f).height(28.dp)) }
            }
            LyricsState.None -> Message(stringResource(R.string.lyrics_none), bars, null)
            LyricsState.Offline -> Message(stringResource(R.string.lyrics_offline), bars) {
                QuietButton(stringResource(R.string.lyrics_try_again), { lyrics.load(song, force = true) })
            }
            is LyricsState.Ready -> {
                val lines = s.lyrics.synced
                if (lines != null) {
                    val position = rememberSungPosition(player.connection, state.isPlaying, everyFrame = s.lyrics.hasWords)
                    val current by remember(lines, position) { derivedStateOf { leadingIndex(lines, position.longValue) } }
                    SyncedLines(lines, current, s.lyrics.source, bars, onSeek = { player.connection.seekTo(it) }, position = position::longValue)
                } else {
                    PlainLyrics(s.lyrics.plain.orEmpty(), s.lyrics.source, bars)
                }
            }
        }
    }
}

/** How far lines take to go from full strength to faint, just before a bar. */
private val LyricsFade = 28.dp

private enum class LyricsPart { Header, Controls, Lines }

/** On a phone held sideways: the width of the header and the controls beside the lines. */
private val LyricsSide = 324.dp

/**
 * The lyrics fill the screen and pass behind the header and the controls, as the comments do
 * behind their bars. There is no single colour to fade into over the blurred cover, so here the
 * lines themselves go faint behind the bars and the cover shows through untouched.
 *
 * Held [sideways], the header and the controls stand at the start and the lines have the rest of
 * the width over the whole height. The parts are the same in both, so the lines stay where they
 * are in the song when the phone is turned.
 *
 * [below] is how many pixels of the page hang below the screen while the sheet is half open: the
 * lines then go faint at the edge of the screen instead. [belowAtRest] is where that ends up, and
 * the lines are placed for it.
 */
@Composable
internal fun LyricsPage(
    header: @Composable () -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
    sideways: Boolean = false,
    below: () -> Float = { 0f },
    belowAtRest: Dp = 0.dp,
    lyrics: @Composable (bars: PaddingValues) -> Unit,
) {
    val statusBar = WindowInsets.statusBars
    val navigationBar = WindowInsets.navigationBars
    CompositionLocalProvider(LocalContentColor provides FrequencyTheme.colors.text) {
        SubcomposeLayout(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) { constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val side = if (sideways) LyricsSide.roundToPx().coerceAtMost(width / 2) else width
            val barRoom = Constraints(minWidth = side, maxWidth = side, maxHeight = height)
            val edge = PaddingValues(start = 20.dp, end = if (sideways) 0.dp else 20.dp)
            // An empty pointer input keeps a tap between the controls from reaching the line behind.
            val headerPlaced = subcompose(LyricsPart.Header) {
                Box(Modifier.pointerInput(Unit) {}.statusBarsPadding().padding(edge)) { header() }
            }.single().measure(barRoom)
            val controlsPlaced = subcompose(LyricsPart.Controls) {
                Column(Modifier.pointerInput(Unit) {}.navigationBarsPadding().padding(edge), content = controls)
            }.single().measure(barRoom)
            val navigation = navigationBar.getBottom(this).toDp()
            val bars = if (sideways) {
                PaddingValues(top = statusBar.getTop(this).toDp(), bottom = navigation)
            } else {
                PaddingValues(top = headerPlaced.height.toDp(), bottom = controlsPlaced.height.toDp())
            }
            // What the lines keep clear of. Half open that is the edge of the screen, not the controls below it.
            val clear = PaddingValues(
                top = bars.calculateTopPadding(),
                bottom = maxOf(bars.calculateBottomPadding(), belowAtRest + navigation),
            )
            val start = if (sideways) side else 0
            val lines = subcompose(LyricsPart.Lines) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .faintBehind(bars, navigation, below)
                        .padding(start = if (sideways) 32.dp else 20.dp, end = 20.dp),
                ) { lyrics(clear) }
            }.single().measure(Constraints.fixed(width - start, height))
            layout(width, height) {
                lines.placeRelative(start, 0)
                headerPlaced.placeRelative(0, 0)
                controlsPlaced.placeRelative(0, height - controlsPlaced.height)
            }
        }
    }
}

private fun Modifier.faintBehind(bars: PaddingValues, navigationBar: Dp, below: () -> Float): Modifier = this
    // The fade cuts into the lines only, not the backdrop, so they're drawn on their own first.
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val top = bars.calculateTopPadding().toPx() / size.height
        val bottom = 1f - maxOf(bars.calculateBottomPadding().toPx(), below() + navigationBar.toPx()) / size.height
        val fade = LyricsFade.toPx() / size.height
        if (top + fade < bottom - fade) {
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.03f),
                    top to Color.Black.copy(alpha = 0.16f),
                    top + fade to Color.Black,
                    bottom - fade to Color.Black,
                    bottom to Color.Black.copy(alpha = 0.16f),
                    1f to Color.Black.copy(alpha = 0.05f),
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/**
 * Closes the lyrics, says which song this is, and switches between half and the full screen
 * ([onToggleFull] is null when there is only the full screen). Half open, the player's own cover is
 * in view but its buttons aren't, so Play or Pause takes the small cover's place.
 */
@Composable
internal fun LyricsHeader(
    song: Song,
    full: Boolean,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onToggleFull: (() -> Unit)?,
    onClose: () -> Unit,
    sideways: Boolean = false,
) {
    val colors = FrequencyTheme.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (sideways) {
            Spacer(Modifier.height(8.dp))
        } else {
            Box(
                Modifier
                    .padding(top = 8.dp, bottom = 4.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .background(colors.textSecondary.copy(alpha = 0.6f), FrequencyShapes.Pill),
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = if (sideways) Alignment.Top else Alignment.CenterVertically) {
            FrequencyIconButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.lyrics_close), onClose)
            Crossfade(full, label = "lyricsHeader") { showCover ->
                if (showCover) {
                    // Beside the lines there is room for more of the song.
                    Cover(
                        resizeThumbnail(song.thumbnailUrl, if (sideways) 300 else 120),
                        Modifier.padding(4.dp),
                        size = if (sideways) 88.dp else 40.dp,
                        shape = FrequencyShapes.Small,
                    )
                } else {
                    FrequencyIconButton(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                        onTogglePlay,
                        iconSize = 32.dp,
                    )
                }
            }
            Column(Modifier.weight(1f).padding(start = 8.dp, top = if (sideways) 4.dp else 0.dp)) {
                Text(song.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = if (sideways) 3 else 1, overflow = TextOverflow.Ellipsis)
                Text(song.artistsText, style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (onToggleFull != null) {
                FrequencyIconButton(
                    if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    stringResource(if (full) R.string.lyrics_half else R.string.lyrics_full),
                    onToggleFull,
                )
            }
        }
    }
}

@Composable
private fun Message(text: String, bars: PaddingValues, action: (@Composable () -> Unit)?) {
    Column(
        Modifier.fillMaxSize().padding(bars),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = FrequencyTheme.type.body, color = FrequencyTheme.colors.textSecondary)
        action?.let {
            Spacer(Modifier.height(12.dp))
            it()
        }
    }
}

/** Where the lyrics come from, after the last line so it never sits over one. */
@Composable
private fun Source(name: String) {
    Text(
        stringResource(R.string.lyrics_source, name),
        style = FrequencyTheme.type.caption,
        color = FrequencyTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 16.dp),
    )
}

@Composable
private fun PlainLyrics(text: String, source: String, bars: PaddingValues) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bars)
            .padding(top = LyricsFade, bottom = 40.dp),
    ) {
        Text(
            text,
            style = FrequencyTheme.type.title.copy(fontWeight = FontWeight.ExtraBold, lineHeight = 34.sp),
            color = FrequencyTheme.colors.text,
        )
        Source(source)
    }
}

@Composable
internal fun SyncedLines(
    lines: List<LyricLine>,
    current: Int,
    source: String,
    bars: PaddingValues,
    onSeek: (Long) -> Unit,
    /** Read on every frame while the line that is sung is drawn. */
    position: () -> Long,
) {
    val listState = rememberLazyListState()
    val glide = remember(listState) { LineGlide(listState) }
    LaunchedEffect(glide) { glide.run() }
    val still = rememberReduceMotion()
    val letters = rememberTextMeasurer(cacheSize = 256)
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    // After the person scrolls, leave the view where they put it for a few seconds.
    var lastTouched by remember { mutableLongStateOf(0L) }
    if (dragged) lastTouched = System.currentTimeMillis()
    // The room the lines were last put in place for.
    var placedIn by remember { mutableStateOf<DpSize?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val top = bars.calculateTopPadding()
        val bottom = bars.calculateBottomPadding()
        // A third of the way down the part between the bars. Offsets count from below the top bar.
        val clear = (maxHeight - top - bottom).coerceAtLeast(0.dp)
        val middle = with(LocalDensity.current) { (clear / 3).roundToPx() }
        val room = DpSize(maxWidth, maxHeight)
        LaunchedEffect(current, middle, room) {
            // Opened, or the phone was turned: straight to the current line, wherever that is now.
            // Asked for, not done here: this can run while the page is being measured.
            if (placedIn != room) {
                placedIn = room
                if (current >= 0) listState.requestScrollToItem(current, -middle)
                return@LaunchedEffect
            }
            if (current < 0 || System.currentTimeMillis() - lastTouched < FOLLOW_PAUSE_MS) return@LaunchedEffect
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == current }
            if (info != null) {
                val distance = (info.offset - middle).toFloat()
                if (still) listState.scrollBy(distance) else glide.to(current, distance)
            } else {
                listState.animateScrollToItem(current, -middle)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = top + LyricsFade, bottom = bottom + clear / 2),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(lines, key = { i, line -> "$i-${line.timeMs}" }) { i, line ->
                LyricRow(
                    line,
                    isCurrent = i == current,
                    isPast = i < current,
                    onClick = { onSeek(line.timeMs) },
                    position = position,
                    letters = letters,
                    lag = { glide.lag(i) },
                    gliding = glide::isMoving,
                    still = still,
                )
            }
            item(key = "source") { Source(source) }
        }
    }
}

@Composable
private fun LyricRow(
    line: LyricLine,
    isCurrent: Boolean,
    isPast: Boolean,
    onClick: () -> Unit,
    position: () -> Long,
    letters: TextMeasurer,
    /** How much lower than its place the row is while the lines follow one another. */
    lag: () -> Float,
    gliding: () -> Boolean,
    still: Boolean,
) {
    val colors = FrequencyTheme.colors
    // All of it on the same soft spring as the page, which never goes past its end.
    val soft = spring<Float>(dampingRatio = 1f, stiffness = LINE_STIFFNESS)
    val scale by animateFloatAsState(if (isCurrent) 1f else 0.92f, soft, label = "lyricScale")
    val fade by animateFloatAsState(if (isPast) 0.7f else 1f, soft, label = "lyricFade")
    // The letters are up only as far as the voice took them. After the line they settle together.
    val raised by animateFloatAsState(if (isCurrent) 1f else 0f, if (isCurrent) snap() else soft, label = "lyricRaised")
    val color by animateColorAsState(
        if (isCurrent) colors.text else colors.textSecondary,
        // A line sung word by word is lit by the voice, not all at once.
        if (isCurrent && line.words.isNotEmpty()) snap() else tween(LINE_MOVE_MS, easing = FastOutSlowInEasing),
        label = "lyricColor",
    )
    var layout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
    // Worked out when it is drawn, from the rows as they are then. Turning the phone wraps the line
    // anew after this function has run, and letters from before would be in places that are gone.
    val pieces by remember(line, letters) { derivedStateOf { layout?.let { sungPieces(it, line, letters) } } }
    Text(
        line.text.ifBlank { "♪" },
        // Made for motion: letters are placed between pixels too, so they glide instead of stepping.
        style = FrequencyTheme.type.title.copy(
            fontWeight = FontWeight.ExtraBold,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            textMotion = TextMotion.Animated,
        ),
        color = color,
        onTextLayout = { layout = it },
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = lag()
                if (gliding()) {
                    rotationZ = OFF_GRID
                    // Turned around its start. This way the middle stays where it is.
                    translationY -= size.width / 2 * scale * sin(OFF_GRID * PI.toFloat() / 180)
                }
                alpha = fade
                scaleX = scale
                scaleY = scale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .drawWithContent {
                val sung = if (isCurrent || raised > 0f) pieces else null
                if (sung != null) {
                    drawSungLine(sung, position(), sung = color, unsung = colors.textSecondary, raised = if (still) 0f else raised)
                } else {
                    drawContent()
                }
            },
    )
}

private const val FOLLOW_PAUSE_MS = 3_000L

/** How long a line takes to brighten and to fade again. */
private const val LINE_MOVE_MS = 550

/** The spring a line grows and shrinks on, close to the pace of [LineGlide]. */
private const val LINE_STIFFNESS = 60f
