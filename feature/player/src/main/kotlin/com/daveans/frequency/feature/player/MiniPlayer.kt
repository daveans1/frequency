package com.daveans.frequency.feature.player

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import kotlinx.coroutines.launch

/**
 * The mini player, in its card above the tab bar. Tap or drag up to open the player; drag down past a short
 * distance and let go to stop playback and clear it. Sliding back up before letting go undoes
 * the pull, so letting go above the line cancels; only movement beyond that opens the player.
 * While pulled down the song slides and fades inside its own card (it used to slide over
 * the tabs), and stays faint once past the line so it's clear that letting go will clear it.
 *
 * As the player opens, each part marked with [miniPart] travels to its place there (see [PlayerMorph]).
 */
@Composable
fun MiniPlayer(
    viewModel: PlayerViewModel,
    sheet: PlayerSheetState,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val song = state.current ?: return
    val position by viewModel.positionMs.collectAsStateWithLifecycle(initialValue = 0L)
    val colors = FrequencyTheme.colors
    var downDrag by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val openLabel = stringResource(R.string.player_open)
    val actions = LocalMusicActions.current
    val stoppedLabel = stringResource(R.string.mini_player_stopped)
    val haptics = LocalHapticFeedback.current
    val swipeAwayPx = with(LocalDensity.current) { SWIPE_AWAY.toPx() }

    Column(
        modifier
            .fillMaxWidth()
            .clipToBounds()
            .graphicsLayer {
                val pulled = downDrag.coerceAtLeast(0f)
                val swipeFade = if (pulled > swipeAwayPx) 0.35f else 1f - 0.5f * (pulled / swipeAwayPx)
                alpha = swipeFade
                translationY = pulled * 0.5f
            }
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta ->
                    when {
                        // The player is partly open: the drag moves it, either way.
                        sheet.fraction > 0f -> sheet.dragBy(delta)
                        // Pulling down, or sliding back up after pulling down: undo the pull first.
                        delta > 0f || downDrag > 0f -> {
                            val next = downDrag + delta
                            // A tick on crossing the line, either way: letting go now clears, or no longer does.
                            if ((next > swipeAwayPx) != (downDrag > swipeAwayPx)) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            downDrag = next.coerceAtLeast(0f)
                            // Whatever goes past the starting point starts opening the player.
                            if (next < 0f) sheet.dragBy(next)
                        }
                        else -> sheet.dragBy(delta)
                    }
                },
                onDragStopped = { velocity ->
                    val pulled = downDrag
                    when {
                        pulled > swipeAwayPx -> {
                            val connection = viewModel.connection
                            val cleared = connection.stopAndClear()
                            downDrag = 0f
                            // Undo brings back the queue, the song and the spot in it.
                            actions.showMessage(stoppedLabel, cleared?.let { { connection.restore(it) } })
                        }
                        pulled > 0f -> scope.launch {
                            // Cancelled: ease back into place rather than jumping.
                            animate(pulled, 0f, animationSpec = spring(stiffness = 700f)) { value, _ -> downDrag = value }
                        }
                        else -> sheet.settle(velocity)
                    }
                },
            )
            .clickable { sheet.expand() }
            .semantics { onClick(label = openLabel) { sheet.expand(); true } },
    ) {
        Row(
            Modifier.padding(start = 9.dp, end = 4.dp, top = 7.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Cover(
                url = resizeThumbnail(song.thumbnailUrl, MINI_COVER_PX),
                size = 44.dp,
                shape = FrequencyShapes.Small,
                modifier = Modifier.miniPart(sheet.morph, MorphPart.Cover),
            )
            Column(Modifier.weight(1f)) {
                Text(song.title, style = FrequencyTheme.type.bodyStrong, color = colors.onDock, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.miniPart(sheet.morph, MorphPart.Title))
                Text(song.artistsText, style = FrequencyTheme.type.caption, color = colors.onDockSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.miniPart(sheet.morph, MorphPart.Artist))
            }
            FrequencyIconButton(
                icon = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
                onClick = viewModel.connection::togglePlay,
                modifier = Modifier.miniPart(sheet.morph, MorphPart.Play),
                tint = colors.onDock,
                iconSize = MINI_PLAY_ICON,
            )
            FrequencyIconButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.player_next),
                onClick = viewModel.connection::next,
                modifier = Modifier.miniPart(sheet.morph, MorphPart.Next),
                tint = colors.onDock,
                enabled = state.hasNext,
                iconSize = MINI_NEXT_ICON,
            )
        }
        // A thin progress line along the bottom of the mini player, clear of the card's corners.
        val fraction = if (state.durationMs > 0) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
        Box(
            Modifier
                .padding(start = 18.dp, end = 18.dp, bottom = 6.dp)
                .fillMaxWidth()
                .miniPart(sheet.morph, MorphPart.Progress)
                .height(2.dp)
                .clip(CircleShape)
                .background(colors.onDockSecondary.copy(alpha = 0.3f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(2.dp)
                    .background(colors.accentStrong),
            )
        }
    }
}

internal val MINI_PLAY_ICON = 32.dp
internal val MINI_NEXT_ICON = 30.dp

/** How far down the mini player is pulled before letting go clears it: about its own height. */
private val SWIPE_AWAY = 60.dp
