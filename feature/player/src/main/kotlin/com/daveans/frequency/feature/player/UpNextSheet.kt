package com.daveans.frequency.feature.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.daveans.frequency.core.design.component.BounceIn
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.FrequencySnackbarHost
import com.daveans.frequency.core.design.component.bounceIn
import com.daveans.frequency.core.design.component.dismissMessageOnTapElsewhere
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.SwipeToRemove
import com.daveans.frequency.core.design.component.SwitchRow
import com.daveans.frequency.core.design.component.rememberFrequencyMessages
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.music.nowPlayingGlow
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.isSideways
import com.daveans.frequency.core.model.Song
import kotlin.math.roundToInt

private val RowHeight = 64.dp

/**
 * Up next: the playing song, then the queue. Drag a song's handle to reorder (a haptic tick at
 * each new slot); swipe a song well to the side to remove it, with Undo for 5 seconds.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpNextSheet(
    viewModel: PlayerViewModel,
    autoplay: Boolean,
    onAutoplayChange: (Boolean) -> Unit,
    loadAutoplayPreview: suspend (lastSongId: String) -> List<Song>,
    onDismiss: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val connection = viewModel.connection
    val colors = FrequencyTheme.colors
    val messages = rememberFrequencyMessages()
    val haptics = LocalHapticFeedback.current
    val defaultRowPx = with(LocalDensity.current) { RowHeight.toPx() }
    // The real height of a row, measured when a drag starts, so the landing slot is exact.
    var rowPx by remember { mutableFloatStateOf(defaultRowPx) }
    val removedLabel = stringResource(R.string.up_next_removed, "%s")
    val undoLabel = stringResource(R.string.up_next_undo)
    val clearedLabel = stringResource(R.string.up_next_cleared)
    val nothingToClearLabel = stringResource(R.string.up_next_nothing_to_clear)

    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val listState = rememberLazyListState()
    val lastId = state.queue.lastOrNull()?.id
    var preview by remember { mutableStateOf<List<Song>>(emptyList()) }
    LaunchedEffect(lastId, autoplay, state.repeatMode) {
        preview = if (autoplay && lastId != null && state.repeatMode == Player.REPEAT_MODE_OFF) {
            val queued = state.queue.map { it.id }.toSet()
            runCatching { loadAutoplayPreview(lastId) }.getOrDefault(emptyList()).filter { it.id !in queued }.take(3)
        } else {
            emptyList()
        }
    }

    val sideways = isSideways()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = if (sideways) SideSheet else Modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = if (sideways) sideSheetWidth() else BottomSheetDefaults.SheetMaxWidth,
        shape = FrequencyShapes.Sheet,
        containerColor = colors.sheet,
        contentWindowInsets = { if (sideways) sideSheetInsets else BottomSheetDefaults.windowInsets },
    ) {
        BounceIn {
            Box(Modifier.fillMaxHeight(if (sideways) 1f else 0.85f).dismissMessageOnTapElsewhere(messages.hostState, messages.area)) {
                Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding()) {
                    // Sideways the height goes to the queue: the playing song's cover is beside the sheet.
                    state.current?.takeUnless { sideways }?.let { current ->
                        Text(stringResource(R.string.up_next_now_playing), style = FrequencyTheme.type.label, color = colors.textSecondary, modifier = Modifier.bounceIn(0, glide = true))
                        QueueRow(current, highlighted = true, onClick = {}, handle = null, modifier = Modifier.bounceIn(1))
                    }
                    SectionHeader(stringResource(R.string.up_next_next_in_queue), Modifier.bounceIn(2)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FrequencyIconButton(
                                Icons.Rounded.Shuffle,
                                stringResource(if (state.shuffle) R.string.player_shuffle_on else R.string.player_shuffle_off),
                                { connection.setShuffle(!state.shuffle) },
                                tint = if (state.shuffle) colors.accentStrong else colors.textSecondary,
                            )
                            FrequencyIconButton(
                                if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                stringResource(R.string.player_repeat_all),
                                connection::cycleRepeat,
                                tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) colors.accentStrong else colors.textSecondary,
                            )
                            QuietButton(stringResource(R.string.up_next_clear), onClick = {
                                // What the player itself holds, not what this screen last drew.
                                val removed = connection.clearUpcoming()
                                if (removed.isNotEmpty()) {
                                    // Undo puts the songs back after whatever is playing by then.
                                    messages.show(clearedLabel, undoLabel) {
                                        connection.insertAll(connection.state.value.currentIndex + 1, removed)
                                    }
                                } else {
                                    messages.show(nothingToClearLabel)
                                }
                            })
                        }
                    }
                    val upcoming = state.queue.withIndex().drop(state.currentIndex + 1).toList()
                    if (upcoming.isEmpty()) {
                        Text(
                            stringResource(R.string.up_next_empty),
                            style = FrequencyTheme.type.body,
                            color = colors.textSecondary,
                            modifier = Modifier.bounceIn(3).padding(vertical = 16.dp),
                        )
                    }
                    LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                        itemsIndexed(upcoming, key = { _, item -> "${item.index}-${item.value.id}" }) { position, (queueIndex, song) ->
                            val isDragging = draggingIndex == position
                            // While a song is dragged, the songs between its old and new slot slide
                            // over by one row, so the gap shows where it will land.
                            val from = draggingIndex
                            val target = from?.let { (it + (dragOffset / rowPx).roundToInt()).coerceIn(0, upcoming.lastIndex) }
                            val shift = when {
                                from == null || target == null || isDragging -> 0f
                                position in (from + 1)..target -> -rowPx
                                position in target until from -> rowPx
                                else -> 0f
                            }
                            val animatedShift by animateFloatAsState(
                                targetValue = shift,
                                animationSpec = if (from == null) snap() else spring(stiffness = Spring.StiffnessMediumLow),
                                label = "queueShift",
                            )
                            SwipeToRemove(
                                onRemove = {
                                    connection.remove(queueIndex)
                                    messages.show(removedLabel.replace("%s", song.title), undoLabel) {
                                        connection.insert(queueIndex, song)
                                    }
                                },
                                enabled = draggingIndex == null,
                                modifier = Modifier
                                    .zIndex(if (isDragging) 1f else 0f)
                                    .bounceIn(position + 3)
                                    .graphicsLayer {
                                        if (isDragging) {
                                            translationY = dragOffset
                                            scaleX = 1.02f
                                            scaleY = 1.02f
                                        } else {
                                            translationY = animatedShift
                                        }
                                    },
                            ) {
                                QueueRow(
                                    song = song,
                                    highlighted = isDragging,
                                    onClick = { connection.playAt(queueIndex) },
                                    handle = Modifier.pointerInput(upcoming.size) {
                                        detectDragGestures(
                                            onDragStart = {
                                                listState.layoutInfo.visibleItemsInfo
                                                    .firstOrNull { it.key == "${queueIndex}-${song.id}" }
                                                    ?.let { rowPx = (it.size + listState.layoutInfo.mainAxisItemSpacing).toFloat().coerceAtLeast(1f) }
                                                draggingIndex = position
                                                dragOffset = 0f
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            onDragEnd = {
                                                val from = draggingIndex
                                                if (from != null) {
                                                    val to = (from + (dragOffset / rowPx).roundToInt()).coerceIn(0, upcoming.lastIndex)
                                                    if (to != from) {
                                                        connection.move(upcoming[from].index, upcoming[to].index)
                                                    }
                                                }
                                                draggingIndex = null
                                                dragOffset = 0f
                                            },
                                            onDragCancel = { draggingIndex = null; dragOffset = 0f },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                val before = (dragOffset / rowPx).roundToInt()
                                                dragOffset += amount.y
                                                if ((dragOffset / rowPx).roundToInt() != before) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            },
                                        )
                                    },
                                )
                            }
                        }
                        item(key = "autoplay") {
                            SwitchRow(
                                title = stringResource(R.string.up_next_autoplay),
                                summary = stringResource(R.string.up_next_autoplay_summary),
                                checked = autoplay,
                                onCheckedChange = onAutoplayChange,
                                modifier = Modifier.bounceIn(upcoming.size + 3).padding(top = 8.dp),
                            )
                        }
                        items(preview.distinctBy { it.id }, key = { "preview-${it.id}" }) { song ->
                            Box(Modifier.alpha(0.45f)) { QueueRow(song, highlighted = false, onClick = {}, handle = null) }
                        }
                    }
                }
                FrequencySnackbarHost(
                    messages.hostState,
                    // Above the navigation bar, which the sheet's bottom edge runs under.
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
                    area = messages.area,
                )
            }
        }
    }
}

@Composable
private fun QueueRow(song: Song, highlighted: Boolean, onClick: () -> Unit, handle: Modifier?, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(RowHeight)
            .clip(FrequencyShapes.Small)
            .background(if (highlighted) colors.surface else colors.background)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(
            resizeThumbnail(song.thumbnailUrl, 120),
            Modifier.nowPlayingGlow(14.dp, small = true) { it.isSong(song.id) },
            size = 48.dp,
        )
        Column(Modifier.weight(1f)) {
            Text(song.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artistsText, style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (handle != null) {
            Box(handle.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.DragHandle, contentDescription = stringResource(R.string.up_next_reorder), tint = colors.textSecondary)
            }
        }
    }
}
