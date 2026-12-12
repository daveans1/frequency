package com.daveans.frequency.feature.player

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.daveans.frequency.core.innertube.Lrc
import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.player.PlaybackState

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
 * Lyrics, full screen on the player's tint: a small song header, synced lines in big type with
 * the current line larger and full contrast (it glides to the middle), tap a line to jump there,
 * and a compact seek bar and controls at the bottom. Plain lyrics simply scroll. It is a layer
 * over Now playing: swipe down or Back returns to the song front (see PlayerOverlay).
 */
@Composable
internal fun LyricsContent(
    lyrics: LyricsViewModel,
    player: PlayerViewModel,
    state: PlaybackState,
    song: Song,
    onClose: () -> Unit,
) {
    val colors = FrequencyTheme.colors
    LaunchedEffect(song.id) { lyrics.load(song) }
    val lyricsState by lyrics.state.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FrequencyIconButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.lyrics_close), onClose)
            Cover(resizeThumbnail(song.thumbnailUrl, 120), Modifier.padding(start = 4.dp), size = 40.dp, shape = FrequencyShapes.Small)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(song.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artistsText, style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val s = lyricsState) {
                LyricsState.Loading -> Column(Modifier.padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    repeat(6) { i -> Placeholder(Modifier.fillMaxWidth(if (i % 2 == 0) 0.85f else 0.6f).height(28.dp)) }
                }
                LyricsState.None -> Message(stringResource(R.string.lyrics_none), null)
                LyricsState.Offline -> Message(stringResource(R.string.lyrics_offline)) {
                    QuietButton(stringResource(R.string.lyrics_try_again), { lyrics.load(song, force = true) })
                }
                // The source sits below the lines, not over them.
                is LyricsState.Ready -> Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val lines = s.lyrics.synced
                        if (lines != null) {
                            SyncedLines(lines, player, onSeek = { player.connection.seekTo(it) })
                        } else {
                            PlainLyrics(s.lyrics.plain.orEmpty())
                        }
                    }
                    Text(
                        stringResource(R.string.lyrics_source, s.lyrics.source),
                        style = FrequencyTheme.type.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                    )
                }
            }
        }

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
    }
}

@Composable
private fun Message(text: String, action: (@Composable () -> Unit)?) {
    Column(
        Modifier.fillMaxSize(),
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

@Composable
private fun PlainLyrics(text: String) {
    Text(
        text,
        style = FrequencyTheme.type.title.copy(fontWeight = FontWeight.ExtraBold, lineHeight = 34.sp),
        color = FrequencyTheme.colors.text,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 16.dp, bottom = 40.dp),
    )
}

@Composable
private fun SyncedLines(lines: List<LyricLine>, player: PlayerViewModel, onSeek: (Long) -> Unit) {
    val position by player.positionMs.collectAsStateWithLifecycle(initialValue = 0L)
    val current = Lrc.currentIndex(lines, position)
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    // After the person scrolls, leave the view where they put it for a few seconds.
    var lastTouched by remember { mutableLongStateOf(0L) }
    if (dragged) lastTouched = System.currentTimeMillis()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val middle = constraints.maxHeight / 3
        LaunchedEffect(current) {
            if (current < 0 || System.currentTimeMillis() - lastTouched < FOLLOW_PAUSE_MS) return@LaunchedEffect
            // One eased glide to the new line, the same speed as the line's own fade and grow,
            // so the lines move together instead of snapping.
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == current }
            if (info != null) {
                listState.animateScrollBy((info.offset - middle).toFloat(), tween(LINE_MOVE_MS, easing = FastOutSlowInEasing))
            } else {
                listState.animateScrollToItem(current, -middle)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 24.dp, bottom = maxHeight / 2),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(lines, key = { i, line -> "$i-${line.timeMs}" }) { i, line ->
                LyricRow(line, isCurrent = i == current, isPast = i < current, onClick = { onSeek(line.timeMs) })
            }
        }
    }
}

@Composable
private fun LyricRow(line: LyricLine, isCurrent: Boolean, isPast: Boolean, onClick: () -> Unit) {
    val colors = FrequencyTheme.colors
    val motion = tween<Float>(LINE_MOVE_MS, easing = FastOutSlowInEasing)
    val scale by animateFloatAsState(if (isCurrent) 1f else 0.86f, motion, label = "lyricScale")
    val fade by animateFloatAsState(if (isPast) 0.7f else 1f, motion, label = "lyricFade")
    val color by animateColorAsState(
        if (isCurrent) colors.text else colors.textSecondary,
        tween(LINE_MOVE_MS, easing = FastOutSlowInEasing),
        label = "lyricColor",
    )
    Text(
        line.text.ifBlank { "♪" },
        style = FrequencyTheme.type.title.copy(fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, lineHeight = 32.sp),
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .graphicsLayer {
                alpha = fade
                scaleX = scale
                scaleY = scale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
            .padding(vertical = 4.dp),
    )
}

private const val FOLLOW_PAUSE_MS = 3_000L

/** How long a line takes to glide into place, brighten and grow. */
private const val LINE_MOVE_MS = 550
