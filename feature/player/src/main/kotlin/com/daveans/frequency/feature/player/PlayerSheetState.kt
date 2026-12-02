package com.daveans.frequency.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The mini player and the full player are one surface. [progress] goes from 0 (mini player in
 * the dock) to 1 (full player). Drags move it with the finger; releasing settles it to the
 * nearest end, carrying the finger's speed.
 */
@Stable
class PlayerSheetState internal constructor(
    private val scope: CoroutineScope,
    private val reduceMotion: () -> Boolean,
) {
    internal val progress = Animatable(0f)
    internal var heightPx = 1f

    val isExpanded: Boolean get() = progress.targetValue > 0.5f
    val fraction: Float get() = progress.value

    fun expand() = animateTo(1f)

    fun collapse() = animateTo(0f)

    internal fun dragBy(deltaPx: Float) {
        scope.launch { progress.snapTo((progress.value - deltaPx / heightPx).coerceIn(0f, 1f)) }
    }

    /** [velocityPxPerSec] is positive when moving down. */
    internal fun settle(velocityPxPerSec: Float) {
        val target = when {
            velocityPxPerSec < -FLING -> 1f
            velocityPxPerSec > FLING -> 0f
            else -> if (progress.value > 0.5f) 1f else 0f
        }
        animateTo(target, -velocityPxPerSec / heightPx)
    }

    private fun animateTo(target: Float, velocity: Float = 0f) {
        scope.launch {
            if (reduceMotion()) {
                progress.snapTo(target)
            } else {
                progress.animateTo(target, spring(dampingRatio = 0.9f, stiffness = 500f), velocity)
            }
        }
    }

    private companion object {
        const val FLING = 1200f
    }
}

@Composable
fun rememberPlayerSheetState(): PlayerSheetState {
    val scope = rememberCoroutineScope()
    val reduce = rememberReduceMotion()
    val reduceState = androidx.compose.runtime.rememberUpdatedState(reduce)
    return remember { PlayerSheetState(scope) { reduceState.value } }
}
