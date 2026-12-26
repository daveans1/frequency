package com.daveans.frequency.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The mini player and the full player are one surface. [progress] goes from 0 (mini player in
 * the dock) to 1 (full player), and [morph] turns it into where everything is on the way. Drags
 * move it with the finger; releasing settles it to the nearest end, carrying the finger's speed,
 * and a tap plays the same movement.
 */
@Stable
class PlayerSheetState internal constructor(
    private val scope: CoroutineScope,
    private val reduceMotion: () -> Boolean,
) {
    internal val progress = Animatable(0f, visibilityThreshold = SETTLED).apply { updateBounds(0f, 1f) }

    /** How far the finger moves to open the player all the way: from the mini player to the top of the screen. */
    internal val travelPx: Float get() = morph.miniCard.top.coerceAtLeast(1f)

    val fraction: Float get() = progress.value

    /** Where the mini player's parts go as the player opens. */
    internal val morph = PlayerMorph { progress.value }

    // Both change only when the answer does. Read straight from the progress, they had the whole
    // app composed again on every step of a drag.
    val isExpanded: Boolean by derivedStateOf { progress.targetValue > 0.5f }

    /** Any part of the full player shows. The mini player makes way for it. */
    val isVisible: Boolean by derivedStateOf { progress.value > 0f }

    /** For the mini player's card: tells the player where it grows from. */
    fun cardPlace(): Modifier = Modifier.onGloballyPositioned { coordinates ->
        morph.setMiniCard(coordinates)
    }

    fun expand() = animateTo(1f)

    fun collapse() = animateTo(0f)

    internal fun dragBy(deltaPx: Float) {
        scope.launch { progress.snapTo((progress.value - deltaPx / travelPx).coerceIn(0f, 1f)) }
    }

    /** [velocityPxPerSec] is positive when moving down. */
    internal fun settle(velocityPxPerSec: Float) {
        val target = when {
            velocityPxPerSec < -FLING -> 1f
            velocityPxPerSec > FLING -> 0f
            else -> if (progress.value > 0.5f) 1f else 0f
        }
        animateTo(target, -velocityPxPerSec / travelPx)
    }

    private fun animateTo(target: Float, velocity: Float = 0f) {
        scope.launch {
            if (reduceMotion()) {
                progress.snapTo(target)
            } else {
                progress.animateTo(target, spring(dampingRatio = 1f, stiffness = 380f, visibilityThreshold = SETTLED), velocity)
            }
        }
    }

    private companion object {
        const val FLING = 1200f

        /** Under a pixel on any phone, so the last step onto the place can't be seen. */
        const val SETTLED = 0.0004f
    }
}

@Composable
fun rememberPlayerSheetState(): PlayerSheetState {
    val scope = rememberCoroutineScope()
    val reduce = rememberReduceMotion()
    val reduceState = androidx.compose.runtime.rememberUpdatedState(reduce)
    return remember { PlayerSheetState(scope) { reduceState.value } }
}
