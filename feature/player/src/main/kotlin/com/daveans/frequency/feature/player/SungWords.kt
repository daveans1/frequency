package com.daveans.frequency.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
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
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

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
                while (true) withFrameMillis { position.longValue = connection.positionNow() }
            } else {
                connection.positionEvery(LINE_TICK_MS).collect { position.longValue = it }
            }
        }
    }
    return position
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

/** Where a word (or the part of it on one row) sits in the laid out line. */
internal class WordBox(
    val word: LyricWord,
    /** The letters, between which the fill runs. */
    val letters: Rect,
    /** What is drawn: the letters and a hair of the space around them, for letters that lean out. */
    val clip: Rect,
    /** How much of the word comes before this part and up to its end, 0 to 1. */
    val from: Float,
    val to: Float,
    val rightToLeft: Boolean,
)

/** Finds every word in a laid out line. A word broken over two rows gives two boxes. */
internal fun wordBoxes(layout: TextLayoutResult, line: LyricLine, lean: Float): List<WordBox> {
    val text = layout.layoutInput.text.text
    return line.words.flatMap { word ->
        if (word.end <= word.start || word.end > text.length) return@flatMap emptyList()
        val rows = layout.getLineForOffset(word.start)..layout.getLineForOffset(word.end - 1)
        rows.mapNotNull { row ->
            val first = maxOf(word.start, layout.getLineStart(row))
            val last = minOf(word.end, layout.getLineEnd(row))
            val letters = (first until last).map(layout::getBoundingBox).filter { it.width > 0f }
            if (letters.isEmpty()) return@mapNotNull null
            val box = Rect(letters.minOf { it.left }, layout.getLineTop(row), letters.maxOf { it.right }, layout.getLineBottom(row))
            // Only into a space: next to another word's letters it would draw a slice of them.
            val rightToLeft = layout.getBidiRunDirection(first) == ResolvedTextDirection.Rtl
            val before = if (text.getOrNull(first - 1)?.isWhitespace() != false) lean else 0f
            val after = if (text.getOrNull(last)?.isWhitespace() != false) lean else 0f
            val length = (word.end - word.start).toFloat()
            WordBox(
                word = word,
                letters = box,
                clip = Rect(box.left - if (rightToLeft) after else before, box.top, box.right + if (rightToLeft) before else after, box.bottom),
                from = (first - word.start) / length,
                to = (last - word.start) / length,
                rightToLeft = rightToLeft,
            )
        }
    }
}

/**
 * Draws the line being sung: each word fills with [sung] while it is heard, with a soft edge, and
 * gives a small pop as it starts. Everything follows from [positionMs], so a pause holds it still
 * and a jump lands right.
 */
internal fun DrawScope.drawSungWords(layout: TextLayoutResult, boxes: List<WordBox>, positionMs: Long, sung: Color, unsung: Color, still: Boolean) {
    val edge = FillEdge.toPx()
    val lift = PopLift.toPx()
    val growthMost = PopGrowthMost.toPx()
    for (box in boxes) {
        val since = positionMs - box.word.timeMs
        val pop = if (still) 0f else wordPop(since)
        // A long word would swell over its neighbours, so growth is capped in size, not only in share.
        val growth = 1f + pop * minOf(POP_GROWTH, growthMost / box.letters.width)
        withTransform({
            translate(top = -pop * lift)
            scale(growth, growth, pivot = Offset(box.letters.center.x, box.letters.bottom))
            clipRect(box.clip.left, box.clip.top, box.clip.right, box.clip.bottom)
        }) {
            val filled = ((wordFill(box.word, positionMs) - box.from) / (box.to - box.from)).coerceIn(0f, 1f)
            when (filled) {
                0f -> drawText(layout, color = unsung)
                1f -> drawText(layout, color = sung)
                else -> {
                    val travel = (box.letters.width + 2 * edge) * filled
                    val at = if (box.rightToLeft) box.letters.right + edge - travel else box.letters.left - edge + travel
                    val colors = if (box.rightToLeft) listOf(unsung, sung) else listOf(sung, unsung)
                    drawText(layout, brush = Brush.horizontalGradient(colors, startX = at - edge, endX = at + edge))
                }
            }
        }
    }
}

/** How much of a word is filled, 0 to 1. Very short ones take a moment, so they don't blink. */
internal fun wordFill(word: LyricWord, positionMs: Long): Float =
    ((positionMs - word.timeMs).toFloat() / (word.endMs - word.timeMs).coerceAtLeast(SHORTEST_FILL_MS)).coerceIn(0f, 1f)

/**
 * The pop of a word [sinceMs] after it started: up to 1 within a tenth of a second, a slight dip
 * under its place, then at rest. A swing that dies out, like a soft spring.
 */
internal fun wordPop(sinceMs: Long): Float {
    if (sinceMs !in 0..POP_MS) return 0f
    val t = sinceMs.toFloat()
    return POP_TO_ONE * exp(-t / POP_FADE_MS) * sin(2f * PI.toFloat() * t / POP_SWING_MS)
}

private const val LINE_TICK_MS = 50L
private const val LINE_LEAD_MS = 150L
private const val SHORTEST_FILL_MS = 120L

private const val POP_MS = 800L
private const val POP_SWING_MS = 440f
private const val POP_FADE_MS = 125f

/** Makes the top of the swing exactly 1. */
private const val POP_TO_ONE = 2.076f

/** A word grows by this much at the top of its pop, but never by more than [PopGrowthMost]. */
private const val POP_GROWTH = 0.05f
private val PopGrowthMost = 4.dp
private val PopLift = 1.5.dp

/** Half the width of the soft edge between the sung and the unsung part of a word. */
private val FillEdge = 7.dp
