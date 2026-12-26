package com.daveans.frequency.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.daveans.frequency.core.innertube.Lrc
import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.innertube.LyricWord
import com.daveans.frequency.core.player.PlayerConnection
import java.text.BreakIterator
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.tanh

/**
 * The position for lyrics: on every frame when [everyFrame] and music plays, so words fill
 * smoothly, else often enough for whole lines. Read it while drawing, not while composing.
 */
@Composable
internal fun rememberSungPosition(connection: PlayerConnection, isPlaying: Boolean, everyFrame: Boolean): LongState {
    val position = remember(connection) { mutableLongStateOf(connection.positionNow()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(connection, isPlaying, everyFrame, lifecycle) {
        // Not in the background, where nobody sees the lyrics and the battery would pay for them.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (isPlaying && everyFrame) {
                var shown = connection.positionNow().toFloat()
                var last = withFrameNanos { it }
                while (true) withFrameNanos { now ->
                    shown = steadied(shown, connection.positionNow(), (now - last) / 1_000_000f, connection.speedNow())
                    last = now
                    position.longValue = shown.toLong()
                }
            } else {
                connection.positionEvery(LINE_TICK_MS).collect { position.longValue = it }
            }
        }
    }
    return position
}

/**
 * The next position to draw, [elapsedMs] after [shown]. The player corrects its own position by a
 * few milliseconds now and then, which would show as a twitch in the zoom, so small differences
 * are made up bit by bit. A jump is followed at once.
 */
internal fun steadied(shown: Float, measured: Long, elapsedMs: Float, speed: Float): Float {
    val expected = shown + elapsedMs * speed
    val off = measured - expected
    return if (abs(off) > JUMP_MS) measured.toFloat() else expected + off * CATCH_UP
}

/**
 * The line to show at [positionMs]: the one being sung, or the next one a moment early, so it has
 * arrived when its first word is sung. Never while the line before still has a word to finish.
 */
internal fun leadingIndex(lines: List<LyricLine>, positionMs: Long): Int {
    val sung = Lrc.currentIndex(lines, positionMs)
    val next = lines.getOrNull(sung + 1) ?: return sung
    val lastWordEnds = lines.getOrNull(sung)?.words?.lastOrNull()?.endMs ?: 0
    return if (positionMs >= maxOf(next.timeMs - LINE_LEAD_MS, lastWordEnds)) sung + 1 else sung
}

/** How many letters of the line have been started at [positionMs], up to the end of a word. */
internal fun LyricLine.lettersSung(positionMs: Long): Int =
    if (words.isEmpty()) text.length else words.lastOrNull { it.timeMs <= positionMs }?.end ?: 0

/** A letter on the page, or a whole word in scripts whose letters join: what zooms as one piece. */
internal class Piece(
    val left: Float,
    val right: Float,
    val row: Int,
    /** Where the voice comes into it and goes out of it, on its way through the line. */
    val start: Float,
    val end: Float,
    val rightToLeft: Boolean,
    val joined: Boolean,
    /**
     * The letter laid out alone. Cut out of the line instead, it would take a corner of its
     * neighbour along: letters such as "W" and "a" reach into each other.
     */
    val alone: TextLayoutResult? = null,
)

/**
 * The way the voice takes through a laid out line, as one length from its first letter to its last,
 * over all its rows. The highlight and the zoom both sit where the voice is, so they move as one.
 */
internal class SungPath(val pieces: List<Piece>, private val times: FloatArray, private val places: FloatArray) {
    private val slopes = slopes(times, places)

    /** From just before the first letter is touched until the last one has settled. */
    val span: LongRange = times.first().toLong()..times.last().toLong()

    /** Where the voice is at [positionMs]. Smooth through every word, never backwards. */
    fun placeAt(positionMs: Long): Float {
        val t = positionMs.toFloat()
        if (t <= times.first()) return places.first()
        if (t >= times.last()) return places.last()
        var i = times.binarySearch(t)
        if (i >= 0) return places[i]
        i = -i - 2
        val step = times[i + 1] - times[i]
        val x = (t - times[i]) / step
        val y = 1 - x
        return places[i] * (1 + 2 * x) * y * y + slopes[i] * step * x * y * y +
            places[i + 1] * x * x * (3 - 2 * x) - slopes[i + 1] * step * x * x * y
    }

    /** How strong the zoom is at [positionMs]: it grows as the voice comes in and is gone once it has left. */
    fun strengthAt(positionMs: Long): Float {
        val into = ((positionMs - times[0]) / (times[1] - times[0])).coerceIn(0f, 1f)
        val left = ((times.last() - positionMs) / (times.last() - times[times.size - 2])).coerceIn(0f, 1f)
        val share = minOf(into, left)
        return share * share * (3 - 2 * share)
    }

    private companion object {
        /** A pace at every point that joins the stretches without a jerk and without overshooting (Fritsch and Carlson). */
        fun slopes(times: FloatArray, places: FloatArray): FloatArray {
            val pace = FloatArray(times.size - 1) { (places[it + 1] - places[it]) / (times[it + 1] - times[it]) }
            return FloatArray(times.size) { i ->
                when {
                    i == 0 -> pace.first()
                    i == pace.size -> pace.last()
                    pace[i - 1] <= 0f || pace[i] <= 0f -> 0f
                    else -> 2 * pace[i - 1] * pace[i] / (pace[i - 1] + pace[i])
                }
            }
        }
    }
}

/**
 * Finds the way through [line] as it was laid out, or null when its words have no times. The voice
 * comes in from [reach] before the first letter and leaves as far behind the last. [measurer]
 * remembers the letters it has laid out, so a song's alphabet is laid out once.
 */
internal fun sungPath(layout: TextLayoutResult, line: LyricLine, reach: Float, measurer: TextMeasurer): SungPath? {
    val text = layout.layoutInput.text.text
    val letters = BreakIterator.getCharacterInstance().apply { setText(text) }
    val pieces = mutableListOf<Piece>()
    val times = mutableListOf<Float>()
    val places = mutableListOf<Float>()

    // Two words at the same time: the later one counts a moment later, so time always moves on.
    fun pass(time: Long, place: Float) {
        times += maxOf(time.toFloat(), (times.lastOrNull() ?: Float.NEGATIVE_INFINITY) + 1)
        places += place
    }

    var before: LyricWord? = null
    for (word in line.words) {
        if (word.end <= word.start || word.end > text.length) continue
        val leftOff = pieces.lastOrNull()?.end ?: 0f
        val from = pieces.size
        val joined = (word.start until word.end).any { text[it].joinsUp() }
        for (row in layout.getLineForOffset(word.start)..layout.getLineForOffset(word.end - 1)) {
            val last = minOf(word.end, layout.getLineEnd(row))
            var at = maxOf(word.start, layout.getLineStart(row))
            val rightToLeft = layout.getBidiRunDirection(at) == ResolvedTextDirection.Rtl
            while (at < last) {
                val next = if (joined) last else letters.following(at).coerceIn(at + 1, last)
                val letter = text.substring(at, next)
                val boxes = (at until next).map(layout::getBoundingBox).filter { it.width > 0f }
                at = next
                if (boxes.isEmpty()) continue
                val left = boxes.minOf { it.left }
                val right = boxes.maxOf { it.right }
                val start = pieces.lastOrNull()?.let {
                    // Over the space between two words, or on to the next row as if over a wide one.
                    it.end + if (it.row == row) maxOf(left - it.right, it.left - right, 0f) else reach / 2
                } ?: 0f
                val alone = measurer.measure(letter, layout.layoutInput.style, softWrap = false, maxLines = 1)
                pieces += Piece(left, right, row, start, start + right - left, rightToLeft, joined, alone)
            }
        }
        if (pieces.size == from) continue
        if (before == null) {
            pass(word.timeMs - ENTER_MS, -reach)
        } else if (word.timeMs - before.endMs > PAUSE_MS) {
            // The voice waits at the end of a word. Without a pause it runs straight on.
            pass(before.endMs, leftOff)
        }
        pass(word.timeMs, pieces[from].start)
        before = word
    }
    val last = before ?: return null
    pass(last.endMs.coerceAtLeast(last.timeMs + SHORTEST_WORD_MS), pieces.last().end)
    pass(times.last().toLong() + LEAVE_MS, pieces.last().end + reach)
    return SungPath(pieces, times.toFloatArray(), places.toFloatArray())
}

/** Letters of these scripts are written joined, and cutting between them would show. */
private fun Char.joinsUp(): Boolean = when (Character.UnicodeScript.of(code)) {
    Character.UnicodeScript.ARABIC, Character.UnicodeScript.SYRIAC, Character.UnicodeScript.MONGOLIAN, Character.UnicodeScript.NKO,
    Character.UnicodeScript.DEVANAGARI, Character.UnicodeScript.BENGALI, Character.UnicodeScript.GURMUKHI,
    -> true
    else -> false
}

/**
 * How much a letter is zoomed when its middle is [away] from the voice: 1 right under it, easing
 * out to nothing over the letters on both sides.
 */
internal fun zoomShare(away: Float, reach: Float): Float = exp(-(away / reach) * (away / reach))

/**
 * How far something [away] from the voice is moved aside, so zoomed letters get the room they
 * need. Further along it fades out again, a little out of every space, so the row keeps its place.
 */
internal fun roomFor(away: Float, reach: Float, zoom: Float): Float =
    zoom * reach * HALF_BELL * tanh(1.2f * away / reach) * exp(-(away / (ROOM_FADE * reach)) * (away / (ROOM_FADE * reach)))

/**
 * Draws a line with the voice at [positionMs]: a highlight with a soft edge runs through its
 * letters, and a slight [zoom] glides along with it like a lens, each letter swelling and easing
 * back as it passes. Everything follows from the position, so a pause holds it still and a jump
 * lands right.
 */
internal fun DrawScope.drawSungLine(layout: TextLayoutResult, path: SungPath, positionMs: Long, sung: Color, unsung: Color, zoom: Float) {
    val edge = FillEdge.toPx()
    val reach = ZoomReach.toPx()
    val voice = path.placeAt(positionMs)
    val swell = zoom * path.strengthAt(positionMs)
    for (piece in path.pieces) {
        val forward = if (piece.rightToLeft) -1f else 1f
        // Both sides are moved by where they are, so neighbours always meet and never overlap.
        val start = forward * roomFor(piece.start - voice, reach, swell)
        val end = forward * roomFor(piece.end - voice, reach, swell)
        val left = piece.left + if (piece.rightToLeft) end else start
        val right = piece.right + if (piece.rightToLeft) start else end
        val closest = if (piece.joined) voice.coerceIn(piece.start, piece.end) else (piece.start + piece.end) / 2
        val taller = 1f + swell * zoomShare(closest - voice, reach)
        val alone = piece.alone ?: continue
        val baseline = layout.getLineBaseline(piece.row)
        withTransform({
            translate(left, baseline - alone.firstBaseline)
            // From the baseline, so the row stands still under its letters.
            val wider = (right - left) / (piece.right - piece.left)
            // Every new size has to be drawn afresh by the phone, so nobody pays for one that can't be seen.
            if (abs(wider - 1f) > LEAST_ZOOM || taller - 1f > LEAST_ZOOM) scale(wider, taller, pivot = Offset(0f, alone.firstBaseline))
        }) {
            when {
                piece.end <= voice - edge -> drawText(alone, color = sung)
                piece.start >= voice + edge -> drawText(alone, color = unsung)
                else -> {
                    val x = if (piece.rightToLeft) piece.end - voice else voice - piece.start
                    val colors = if (piece.rightToLeft) listOf(unsung, sung) else listOf(sung, unsung)
                    drawText(alone, brush = Brush.horizontalGradient(colors, startX = x - edge, endX = x + edge))
                }
            }
        }
    }
}

/** How much a letter grows at the middle of the zoom. */
internal const val LETTER_ZOOM = 0.14f

/** Less than this is a fraction of a pixel. */
private const val LEAST_ZOOM = 0.01f

/** How far to both sides the zoom is felt: about a letter and a half. */
internal val ZoomReach = 24.dp

private const val LINE_TICK_MS = 50L
private const val LINE_LEAD_MS = 150L

/** The player's position is followed at once when it is off by more than this, else by this share per frame. */
private const val JUMP_MS = 150f
private const val CATCH_UP = 0.08f

/** How long the zoom takes to come in before the first word, and to go after the last. */
private const val ENTER_MS = 180L
private const val LEAVE_MS = 260L

/** Shorter gaps between words are no pause: the voice glides over them. */
private const val PAUSE_MS = 80L

/** A last word shorter than this would blink. */
private const val SHORTEST_WORD_MS = 120L

/** The area under one side of the bell in [zoomShare]: half the square root of pi. */
private const val HALF_BELL = 0.886f

/** Over how many times the zoom's reach the moved letters come back to their place. */
private const val ROOM_FADE = 4f

/** Half the width of the soft edge between the sung and the unsung part of a line. */
private val FillEdge = 7.dp
