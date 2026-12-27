package com.daveans.frequency.feature.player

import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Moves the lyrics on to the next line. The line that comes up leads, and the ones under it follow
 * one after another, each a moment behind the one above, so the page moves like a wave and not as a
 * block. It never overshoots. A line that comes while the last move is still under way adds its own
 * move to it, so the page never stops short or jerks.
 */
@Stable
internal class LineGlide(private val list: LazyListState) {
    private class Move(val line: Int, val distance: Float, val startMs: Long) {
        /** When the person took over: the list isn't moved further, and the rest catches up. */
        var stoppedMs = Long.MAX_VALUE

        fun at(ms: Long): Float = distance * glideShare(minOf(ms, stoppedMs) - startMs)
    }

    private var moves by mutableStateOf(emptyList<Move>())
    private var nowMs by mutableLongStateOf(0L)

    /** What the list has not been moved yet: it only stands on whole pixels, so the rows make up the rest. */
    private var owed = 0f

    val isMoving: Boolean get() = moves.isNotEmpty()

    /** Runs the moves, for as long as the lyrics are on the page. */
    suspend fun run() {
        snapshotFlow { isMoving }.collect { moving ->
            if (moving) while (isMoving) withFrameNanos { step(it / 1_000_000) }
        }
    }

    /** Brings [line], now [distance] pixels too low, to its place. */
    fun to(line: Int, distance: Float) {
        // Part of the way may already be under way.
        val left = owed + moves.filter { it.stoppedMs == Long.MAX_VALUE }.sumOf { (it.distance - it.at(nowMs)).toDouble() }.toFloat()
        val start = if (moves.isEmpty()) NOT_YET else nowMs
        moves = moves + Move(line, list.layoutInfo.withinReach(distance) - left, start)
    }

    private fun step(ms: Long) {
        if (moves.any { it.startMs == NOT_YET }) moves = moves.map { if (it.startMs == NOT_YET) Move(it.line, it.distance, ms) else it }
        val before = nowMs
        nowMs = ms
        if (list.isScrollInProgress) {
            // The person scrolls: the list is theirs.
            moves.forEach { if (it.stoppedMs == Long.MAX_VALUE) it.stoppedMs = before.coerceAtLeast(it.startMs) }
        } else {
            owed += moves.sumOf { (it.at(ms) - it.at(before)).toDouble() }.toFloat()
            val whole = owed.roundToInt().toFloat()
            // First what is owed: the rows are placed, and look at it, while the list is being moved.
            owed -= whole
            if (whole != 0f) list.dispatchRawDelta(whole)
        }
        moves = moves.filter { ms - it.startMs < GLIDE_MS + FOLLOWERS * FOLLOW_MS }
        if (moves.isEmpty()) owed = 0f
    }

    /** How much lower than its place in the list the row of [line] is drawn. */
    fun lag(line: Int): Float {
        val ms = nowMs
        if (moves.isEmpty()) return 0f
        return moves.sumOf { move ->
            // Backwards they move together: rows that followed would run into each other.
            val behind = if (move.distance > 0f) (line - move.line).coerceIn(0, FOLLOWERS) * FOLLOW_MS else 0L
            (move.at(ms) - move.at(ms - behind)).toDouble()
        }.toFloat() - owed
    }

    private companion object {
        const val NOT_YET = Long.MAX_VALUE / 2
    }
}

/** How much of a move is done after [ms]: a spring that starts softly and comes to rest without a bounce. */
internal fun glideShare(ms: Long): Float {
    if (ms <= 0) return 0f
    if (ms >= GLIDE_MS) return 1f
    val x = GLIDE_PACE * ms / 1000
    return 1 - (1 + x) * exp(-x)
}

/** As much of [distance] as there is list to scroll. Asking for more would leave the rows behind it. */
private fun LazyListLayoutInfo.withinReach(distance: Float): Float {
    val first = visibleItemsInfo.firstOrNull() ?: return 0f
    val last = visibleItemsInfo.last()
    val up = if (first.index == 0) first.offset.toFloat() else Float.NEGATIVE_INFINITY
    val down = if (last.index == totalItemsCount - 1) (last.offset + last.size + afterContentPadding - viewportEndOffset).toFloat() else Float.POSITIVE_INFINITY
    return distance.coerceIn(minOf(up, 0f), maxOf(down, 0f))
}

private const val GLIDE_PACE = 8.5f
private const val GLIDE_MS = 1_300L

/** How long each line waits for the one above it, and how many do. The rest go with the last. */
internal const val FOLLOW_MS = 50L
private const val FOLLOWERS = 6
