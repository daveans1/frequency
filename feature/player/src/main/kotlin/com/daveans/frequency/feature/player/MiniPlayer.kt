package com.daveans.frequency.feature.player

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme

/**
 * The mini player inside the dock. Tap or drag up to open the player; drag down past a short
 * distance to stop playback and clear it.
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
    val openLabel = stringResource(R.string.player_open)

    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = (1f - sheet.fraction * 2f).coerceIn(0f, 1f)
                translationY = downDrag.coerceAtLeast(0f)
            }
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta ->
                    if (delta < 0 || downDrag < 0) sheet.dragBy(delta) else downDrag += delta
                },
                onDragStopped = { velocity ->
                    if (downDrag > SWIPE_AWAY_PX) {
                        viewModel.connection.stopAndClear()
                    } else {
                        sheet.settle(velocity)
                    }
                    downDrag = 0f
                },
            )
            .clickable { sheet.expand() }
            .semantics { onClick(label = openLabel) { sheet.expand(); true } },
    ) {
        Row(
            Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Cover(url = resizeThumbnail(song.thumbnailUrl, 120), size = 44.dp, shape = FrequencyShapes.Small)
            Column(Modifier.weight(1f)) {
                Text(song.title, style = FrequencyTheme.type.bodyStrong, color = colors.onDock, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artistsText, style = FrequencyTheme.type.caption, color = colors.onDockSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FrequencyIconButton(
                icon = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
                onClick = viewModel.connection::togglePlay,
                tint = colors.onDock,
                iconSize = 32.dp,
            )
            FrequencyIconButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.player_next),
                onClick = viewModel.connection::next,
                tint = colors.onDock,
                enabled = state.hasNext,
                iconSize = 30.dp,
            )
        }
        // A thin progress line along the bottom of the mini player.
        val fraction = if (state.durationMs > 0) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
        Box(
            Modifier
                .padding(horizontal = 14.dp)
                .fillMaxWidth()
                .height(2.dp)
                .background(colors.onDockSecondary.copy(alpha = 0.3f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(2.dp)
                    .background(colors.onDock),
            )
        }
    }
}

private const val SWIPE_AWAY_PX = 120f
