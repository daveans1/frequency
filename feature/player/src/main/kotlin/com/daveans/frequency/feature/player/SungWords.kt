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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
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
import com.daveans.frequency.core.player.PlayerConnection
import java.text.BreakIterator
import kotlin.math.abs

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
 * few milliseconds now and then, which would show as a twitch in the movement, so small differences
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

/** A letter on the page, or a whole word in scripts whose letters join: what moves as one piece. */
internal class Piece(
    val left: Float,
    val right: Float,
    val baseline: Float,
    /** When the voice comes into it, and when it goes out of it. */
    val from: Float,
    val until: Float,
    val rightToLeft: Boolean,
    /** The long note it is part of, if any. */
    val note: HeldNote?,
    /**
     * The letter laid out alone. Cut out of the line instead, it would take a corner of its
     * neighbour along: letters such as "W" and "a" reach into each other.
     */
    val alone: TextLayoutResult,
)

/** A word, or the part of it on one row, that is held long enough to swell around its [middle]. */
internal class HeldNote(val from: Float, val until: Float, val middle: Float)

/**
 * The letters of [line] as it was laid out, each with the time it is sung, or null when its words
 * have no times. The voice goes through a word at an even pace. [measurer] remembers the letters it
 * has laid out, so a song's alphabet is laid out once.
 */
internal fun sungPieces(layout: TextLayoutResult, line: LyricLine, measurer: TextMeasurer): List<Piece>? {
    val text = layout.layoutInput.text.text
    val letters = BreakIterator.getCharacterInstance().apply { setText(text) }
    val pieces = mutableListOf<Piece>()
    for (word in line.words) {
        if (word.end <= word.start || word.end > text.length) continue
        val until = word.endMs.coerceAtLeast(word.timeMs + SHORTEST_WORD_MS)
        val joined = (word.start until word.end).any { text[it].joinsUp() }
        // The width of the word over all its rows, for the share of its time each letter gets.
        val boxes = (word.start until word.end).map(layout::getBoundingBox)
        val width = boxes.sumOf { it.width.toDouble() }.toFloat()
        if (width <= 0f) continue
        val held = isHeld(until - word.timeMs, letters = word.end - word.start)
        var passed = 0f
        for (row in layout.getLineForOffset(word.start)..layout.getLineForOffset(word.end - 1)) {
            val last = minOf(word.end, layout.getLineEnd(row))
            var at = maxOf(word.start, layout.getLineStart(row))
            val rightToLeft = layout.getBidiRunDirection(at) == ResolvedTextDirection.Rtl
            val onRow = boxes.subList(at - word.start, last - word.start).filter { it.width > 0f }
            if (onRow.isEmpty()) continue
            val note = if (held) {
                HeldNote(word.timeMs.toFloat(), until.toFloat(), (onRow.minOf { it.left } + onRow.maxOf { it.right }) / 2)
            } else {
                null
            }
            while (at < last) {
                val next = if (joined) last else letters.following(at).coerceIn(at + 1, last)
                val letter = text.substring(at, next)
                val own = boxes.subList(at - word.start, next - word.start).filter { it.width > 0f }
                at = next
                if (own.isEmpty()) continue
                fun timeAfter(part: Float) = word.timeMs + (until - word.timeMs) * part / width
                val before = passed
                passed += own.sumOf { it.width.toDouble() }.toFloat()
                val alone = measurer.measure(letter, layout.layoutInput.style, softWrap = false, maxLines = 1)
                pieces += Piece(
                    left = own.minOf { it.left },
                    right = own.maxOf { it.right },
                    baseline = layout.getLineBaseline(row),
                    from = timeAfter(before),
                    until = timeAfter(passed),
                    rightToLeft = rightToLeft,
                    note = note,
                    alone = alone,
                )
            }
        }
    }
    return pieces.ifEmpty { null }
}

/** Letters of these scripts are written joined, and cutting between them would show. */
private fun Char.joinsUp(): Boolean = when (Character.UnicodeScript.of(code)) {
    Character.UnicodeScript.ARABIC, Character.UnicodeScript.SYRIAC, Character.UnicodeScript.MONGOLIAN, Character.UnicodeScript.NKO,
    Character.UnicodeScript.DEVANAGARI, Character.UnicodeScript.BENGALI, Character.UnicodeScript.GURMUKHI,
    -> true
    else -> false
}

/** A long note, and not just a long word. */
internal fun isHeld(lastsMs: Long, letters: Int): Boolean = lastsMs >= HELD_MS && lastsMs >= HELD_LETTER_MS * letters

/** From 0 to 1 while [x] does, starting and ending without a jerk. */
internal fun gentle(x: Float): Float {
    val at = x.coerceIn(0f, 1f)
    return at * at * at * (at * (at * 6 - 15) + 10)
}

/** How lit the place is that the voice passes [sinceMs] ago: it brightens for a moment before and after. */
internal fun lightAt(sinceMs: Float): Float = gentle((sinceMs + LIGHT_EARLY_MS) / LIGHT_MS)

/** How far up a letter is that the voice came to [sinceMs] ago. It stays there. */
internal fun riseAt(sinceMs: Float): Float = gentle((sinceMs + RISE_EARLY_MS) / RISE_MS)

/** How far a long note has swollen: slowly while it is held, and gently back after it. */
internal fun HeldNote.swellAt(positionMs: Float): Float =
    gentle((positionMs - from) / (SWELL_SHARE * (until - from))) * (1 - gentle((positionMs - until) / SWELL_OUT_MS))

/**
 * Draws a line with the voice at [positionMs]. A wide, soft light runs through its letters, each
 * one floats up a little as it is sung and stays there, and a long note swells and glows. Nothing
 * comes back down while the line is sung; [raised] lets it all settle afterwards, and is 0 to keep
 * the letters still. Everything follows from the position, so a pause holds it and a jump lands right.
 */
internal fun DrawScope.drawSungLine(pieces: List<Piece>, positionMs: Long, sung: Color, unsung: Color, raised: Float) {
    val now = positionMs.toFloat()
    val rise = Rise.toPx() * raised
    for (piece in pieces) {
        val swell = (piece.note?.swellAt(now) ?: 0f) * raised
        // A long note goes up as one. Its letters are too far apart in time to make a smooth slope.
        val up = rise * riseAt(now - (piece.note?.from ?: piece.from))
        val size = 1f + SWELL * swell
        val left = piece.note?.let { it.middle + (piece.left - it.middle) * size } ?: piece.left
        val moving = up > 0f && up < rise
        val alone = piece.alone
        val lightFrom = lightAt(now - piece.from)
        val lightUntil = lightAt(now - piece.until)
        withTransform({
            translate(left, piece.baseline - alone.firstBaseline - up)
            val foot = Offset(0f, alone.firstBaseline)
            if (swell > 0f) scale(size, size, pivot = foot)
            if (moving) rotate(OFF_GRID, pivot = foot)
        }) {
            val glow = GLOW * swell * (lightFrom + lightUntil) / 2
            if (glow > LEAST_GLOW) {
                // Only its shadow is meant to be seen; the letter itself comes on top.
                drawText(alone, color = sung.copy(alpha = LEAST_GLOW), shadow = Shadow(sung.copy(alpha = glow), blurRadius = GlowReach.toPx()))
            }
            // Letters share their layouts, which remember the last brush, alpha and shadow: say all three.
            if (abs(lightFrom - lightUntil) < FLAT_LIGHT) {
                drawText(alone, color = lerp(unsung, sung, (lightFrom + lightUntil) / 2), shadow = Shadow.None)
            } else {
                val middle = lightAt(now - (piece.from + piece.until) / 2)
                val lights = if (piece.rightToLeft) listOf(lightUntil, middle, lightFrom) else listOf(lightFrom, middle, lightUntil)
                val brush = Brush.horizontalGradient(lights.map { lerp(unsung, sung, it) }, startX = 0f, endX = piece.right - piece.left)
                drawText(alone, brush = brush, alpha = 1f, shadow = Shadow.None)
            }
        }
    }
}

/** How far a letter floats up when it is sung. */
private val Rise = 2.5.dp

/** How much a long note grows, how strongly it glows and how far around it. */
private const val SWELL = 0.035f
private const val GLOW = 0.5f
private val GlowReach = 11.dp
private const val LEAST_GLOW = 0.01f

/**
 * A turn too small to see, in degrees. Upright text is drawn on whole pixels only, so a slow move up
 * or down would go in steps. Text that is turned a little is drawn on quarters of a pixel too. Turned
 * by less than 0.03 it still counts as upright.
 */
internal const val OFF_GRID = 0.035f

/** A letter with less difference between its two sides gets one colour, which is quicker to draw. */
private const val FLAT_LIGHT = 0.15f

/** How long a place takes to light up, and how much of that comes before the voice. */
private const val LIGHT_MS = 420f
private const val LIGHT_EARLY_MS = 140f

/** The same for a letter's way up. */
private const val RISE_MS = 900f
private const val RISE_EARLY_MS = 220f

/** From here on a word is a long note, if it also lasts this long for each of its letters. */
private const val HELD_MS = 850L
private const val HELD_LETTER_MS = 140L

/** A long note swells over this share of its length, and takes this long to ease back. */
private const val SWELL_SHARE = 0.75f
private const val SWELL_OUT_MS = 800f

private const val LINE_TICK_MS = 50L
private const val LINE_LEAD_MS = 150L

/** The player's position is followed at once when it is off by more than this, else by this share per frame. */
private const val JUMP_MS = 150f
private const val CATCH_UP = 0.08f

/** A word shorter than this would blink. */
private const val SHORTEST_WORD_MS = 120L
