package com.daveans.frequency.core.design.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * A row that is swiped away sideways to remove it, only on purpose. Material's own swipe box
 * removes a row on almost any quick sideways flick, so scrolling a list with a slanted thumb
 * cleared songs. Here:
 *
 * - the row starts to move only once the finger has gone clearly sideways, so scrolling never
 *   catches it;
 * - letting go removes it past [REMOVE_FRACTION] of its width, or past [FLING_FRACTION] with a
 *   fast flick the same way. Anything less springs back;
 * - past the line the row fades and the phone ticks, and sliding back before letting go cancels.
 */
@Composable
fun SwipeToRemove(
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val remove by rememberUpdatedState(onRemove)
    val offset = remember { Animatable(0f) }
    Box(
        modifier
            // Outside the layer that moves, so the finger is measured against the still row.
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val claimPx = CLAIM_DISTANCE.toPx()
                val flingPx = FLING_SPEED.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val velocity = VelocityTracker().apply { addPointerInputChange(down) }
                    var moved = Offset.Zero
                    var swiping = false
                    var x = 0f
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (change == null || change.isConsumed) {
                            // Something else took the finger: the reorder handle, or a cancelled touch.
                            if (swiping) scope.launch { offset.animateTo(0f, spring()) }
                            return@awaitEachGesture
                        }
                        velocity.addPointerInputChange(change)
                        if (change.changedToUpIgnoreConsumed()) {
                            if (!swiping) return@awaitEachGesture
                            change.consume()
                            val speed = velocity.calculateVelocity().x
                            val width = size.width.toFloat()
                            scope.launch {
                                if (swipeRemoves(x, speed, width, flingPx)) {
                                    offset.animateTo(sign(x) * width, tween(160))
                                    remove()
                                    // Still here a moment later: nothing was removed, so come back.
                                    delay(400)
                                }
                                offset.animateTo(0f, spring())
                            }
                            return@awaitEachGesture
                        }
                        if (!swiping) {
                            moved += change.positionChange()
                            when (swipeClaim(moved, claimPx)) {
                                true -> {
                                    swiping = true
                                    // Start from where the row is, so it doesn't jump to the finger.
                                    x = moved.x - sign(moved.x) * claimPx
                                }
                                false -> return@awaitEachGesture
                                null -> {
                                    // The list decides after this row does; if it scrolls, leave it be.
                                    val after = awaitPointerEvent(PointerEventPass.Final)
                                    if (after.changes.any { it.id == down.id && it.isConsumed }) return@awaitEachGesture
                                    continue
                                }
                            }
                        } else {
                            val wasPast = isPastLine(x, size.width.toFloat())
                            x += change.positionChange().x
                            if (isPastLine(x, size.width.toFloat()) != wasPast) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        change.consume()
                        val at = x
                        scope.launch { offset.snapTo(at) }
                    }
                }
            }
            .graphicsLayer {
                translationX = offset.value
                alpha = if (isPastLine(offset.value, size.width)) 0.45f else 1f
            },
    ) { content() }
}

/** Whether a finger that has [moved] is swiping (true), is doing something else (false), or can't be told yet. */
internal fun swipeClaim(moved: Offset, claimPx: Float): Boolean? = when {
    abs(moved.x) >= claimPx -> abs(moved.x) >= abs(moved.y) * 2f
    abs(moved.y) >= claimPx -> false
    else -> null
}

/** Whether letting go of a row [offset] px from its place, at [velocity] px a second, removes it. */
internal fun swipeRemoves(offset: Float, velocity: Float, width: Float, flingPx: Float): Boolean {
    if (width <= 0f || offset == 0f) return false
    val fast = abs(velocity) >= flingPx
    val sameWay = sign(velocity) == sign(offset)
    return when {
        // Flicked back towards its place: a change of mind, however far it had gone.
        fast && !sameWay -> false
        isPastLine(offset, width) -> true
        else -> fast && abs(offset) >= width * FLING_FRACTION
    }
}

private fun isPastLine(offset: Float, width: Float) = width > 0f && abs(offset) >= width * REMOVE_FRACTION

/** How far the finger goes sideways before the row follows it: three times the usual touch slop. */
private val CLAIM_DISTANCE = 24.dp

/** Share of the row's width it must be pulled for letting go to remove it. */
internal const val REMOVE_FRACTION = 0.45f

/** Share of the row's width a fast flick must still cover. */
internal const val FLING_FRACTION = 0.25f

/** What counts as a fast flick, per second. Material's box removes at 125 dp. */
private val FLING_SPEED = 1_000.dp
