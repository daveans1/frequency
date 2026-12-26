package com.daveans.frequency.feature.player

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.player.PlaybackState
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What letting go of the cover does. */
internal enum class CoverSwipe { Previous, Stay, Next }

/**
 * Where the player's cover is while it is swiped sideways, and what letting go does. Every drag
 * ends in one of two places: back at the centre, or off the side with the song changed.
 */
@Stable
internal class CoverSwipeState(private val scope: CoroutineScope) {
    /** How far the cover is from its place, in px. Below zero is left, towards the next song. */
    var offset by mutableFloatStateOf(0f)
        private set

    internal var hasPrevious = false
    internal var hasNext = false
    internal var reduceMotion = false
    internal var onSkip: (CoverSwipe) -> Unit = {}

    private var motion: Job? = null

    /** The way the cover is leaving, until the new song's cover takes its place. */
    private var leaving = CoverSwipe.Stay
    private var skipped = false

    /** A finger took hold of the cover. A skip still on its way out happens now. */
    fun grab() {
        motion?.cancel()
        if (leaving == CoverSwipe.Stay) return
        val way = leaving
        val alreadySkipped = skipped
        arrive()
        if (!alreadySkipped) onSkip(way)
    }

    /** Follows the finger. With no song on that side the cover only gives a little. */
    fun dragBy(delta: Float) {
        val outward = offset == 0f || sign(delta) == sign(offset)
        val towards = if (offset != 0f) offset else delta
        val open = if (towards < 0f) hasNext else hasPrevious
        offset += if (outward && !open) delta * RESISTANCE else delta
    }

    fun release(velocity: Float, width: Float, flingPx: Float, minTravelPx: Float) {
        val way = coverSwipeOutcome(offset, velocity, width, flingPx, minTravelPx)
        val open = when (way) {
            CoverSwipe.Next -> hasNext
            CoverSwipe.Previous -> hasPrevious
            CoverSwipe.Stay -> false
        }
        if (open) leave(way, velocity, width) else settle(velocity)
    }

    /** Brings the cover back to its place. */
    fun settle(velocity: Float = 0f) {
        motion?.cancel()
        motion = scope.launch {
            animate(offset, 0f, velocity, spring(dampingRatio = 0.9f, stiffness = 500f, visibilityThreshold = 0.5f)) { value, _ -> offset = value }
        }
    }

    private fun leave(way: CoverSwipe, velocity: Float, width: Float) {
        motion?.cancel()
        leaving = way
        skipped = false
        motion = scope.launch {
            if (!reduceMotion) {
                val target = if (way == CoverSwipe.Next) -width * 1.2f else width * 1.2f
                // Goes on at about the finger's speed, within what still reads as one movement.
                val ms = (abs(target - offset) / abs(velocity).coerceAtLeast(1f) * 1000f).coerceIn(120f, 220f)
                animate(offset, target, animationSpec = tween(ms.toInt(), easing = LinearOutSlowInEasing)) { value, _ -> offset = value }
            }
            skipped = true
            onSkip(way)
            // The new song normally arrives first (see songShown). If it never does, come back.
            delay(SONG_WAIT_MS)
            arrive()
        }
    }

    /** The screen now shows another song: its cover belongs in the centre at once. */
    fun songShown() {
        if (leaving == CoverSwipe.Stay) return
        motion?.cancel()
        arrive()
    }

    private fun arrive() {
        leaving = CoverSwipe.Stay
        skipped = false
        offset = 0f
    }

    private companion object {
        const val RESISTANCE = 0.25f
        const val SONG_WAIT_MS = 800L
    }
}

/** [songKey] changes when another song is shown. */
@Composable
internal fun rememberCoverSwipeState(
    songKey: Any?,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onSkip: (CoverSwipe) -> Unit,
): CoverSwipeState {
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    val swipe = remember { CoverSwipeState(scope) }
    SideEffect {
        swipe.hasPrevious = hasPrevious
        swipe.hasNext = hasNext
        swipe.reduceMotion = reduceMotion
        swipe.onSkip = onSkip
    }
    // Runs before the new song is drawn, so its cover never shows off to the side for a frame.
    DisposableEffect(songKey) {
        swipe.songShown()
        onDispose { }
    }
    return swipe
}

/**
 * Moves [swipe] with a sideways finger. Goes on the still box around the cover, not on the cover
 * itself, so the finger is measured against something that doesn't move, and swapping the cover
 * for its video can't cut a drag short.
 */
internal fun Modifier.coverSwipe(swipe: CoverSwipeState): Modifier = pointerInput(swipe) {
    val claimPx = CLAIM_DISTANCE.toPx()
    val flingPx = FLING_SPEED.toPx()
    val minTravelPx = FLING_TRAVEL.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val velocity = VelocityTracker().apply { addPointerInputChange(down) }
        var moved = Offset.Zero
        var holding = false
        try {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                // Something else took the finger, or the touch was cancelled.
                if (change == null || change.isConsumed) return@awaitEachGesture
                velocity.addPointerInputChange(change)
                if (change.changedToUpIgnoreConsumed()) {
                    if (holding) {
                        change.consume()
                        holding = false
                        swipe.release(velocity.calculateVelocity().x, size.width.toFloat(), flingPx, minTravelPx)
                    }
                    return@awaitEachGesture
                }
                if (holding) {
                    swipe.dragBy(change.positionChange().x)
                    change.consume()
                    continue
                }
                moved += change.positionChange()
                when (coverSwipeClaim(moved, claimPx)) {
                    true -> {
                        holding = true
                        swipe.grab()
                        // Start from where the cover is, so it doesn't jump to the finger.
                        swipe.dragBy(moved.x - sign(moved.x) * claimPx)
                        change.consume()
                    }
                    false -> return@awaitEachGesture
                    null -> {
                        // The player decides after the cover does; if it is being pulled down, leave it be.
                        val after = awaitPointerEvent(PointerEventPass.Final)
                        if (after.changes.any { it.id == down.id && it.isConsumed }) return@awaitEachGesture
                    }
                }
            }
        } finally {
            // However the drag was cut short, the cover never stays where it was left.
            if (holding) swipe.settle()
        }
    }
}

/** Whether a finger that has [moved] swipes the cover (true), does something else (false), or can't be told yet. */
internal fun coverSwipeClaim(moved: Offset, claimPx: Float): Boolean? = when {
    abs(moved.x) >= claimPx -> abs(moved.x) >= abs(moved.y) * 1.2f
    abs(moved.y) >= claimPx -> false
    else -> null
}

/** What letting go of the cover [offset] px from its place, at [velocity] px a second, does. */
internal fun coverSwipeOutcome(offset: Float, velocity: Float, width: Float, flingPx: Float, minTravelPx: Float): CoverSwipe {
    if (offset == 0f || width <= 0f) return CoverSwipe.Stay
    // Above zero when still moving away from the centre.
    val outward = velocity * sign(offset)
    val skips = when {
        // On its way back: a change of mind, however far it had gone.
        outward <= -flingPx * 0.4f -> false
        abs(offset) >= width * SKIP_FRACTION -> true
        else -> outward >= flingPx && abs(offset) >= minTravelPx
    }
    return when {
        !skips -> CoverSwipe.Stay
        offset < 0f -> CoverSwipe.Next
        else -> CoverSwipe.Previous
    }
}

/** The song a swipe left goes to: the next in the queue, or the first again when the queue repeats. */
internal val PlaybackState.songAfter: Song?
    get() = queue.getOrNull(currentIndex + 1) ?: queue.firstOrNull().takeIf { repeatsQueue }

/** The song a swipe right goes back to: the one before, or the last when the queue repeats. */
internal val PlaybackState.songBefore: Song?
    get() = queue.getOrNull(currentIndex - 1) ?: queue.lastOrNull().takeIf { repeatsQueue }

private val PlaybackState.repeatsQueue: Boolean
    get() = repeatMode == Player.REPEAT_MODE_ALL && queue.size > 1 && currentIndex in queue.indices

/** How far the finger goes sideways before the cover follows it, a little over the usual touch slop. */
private val CLAIM_DISTANCE = 12.dp

/** Share of the cover's width it must be pulled for a slow release to skip. */
internal const val SKIP_FRACTION = 1f / 3f

/** What counts as a flick, per second: the speed at which Android's own pages turn. */
private val FLING_SPEED = 400.dp

/** How far a flick must still carry the cover, so a twitch never skips. */
private val FLING_TRAVEL = 24.dp
