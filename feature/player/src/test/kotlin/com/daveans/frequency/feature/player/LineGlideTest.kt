package com.daveans.frequency.feature.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** The lines move on like a wave: the new one leads, the ones below follow, and nothing overshoots or jumps. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h700dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LineGlideTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var view: View
    private val canvas = Canvas(Bitmap.createBitmap(720, 1_400, Bitmap.Config.ARGB_8888))
    private var current by mutableIntStateOf(10)
    private val lines = List(40) { i -> LyricLine(i * 4_000L, "Line number $i goes on") }

    @Test
    fun `the lines below follow the new one, one after another`() {
        show()
        val before = (10..14).associateWith(::top)
        current = 11
        val way = film(frames = 100, rows = 10..14)
        val gone = before.mapValues { (line, top) -> top - way.last().getValue(line) }
        val distance = gone.getValue(11)
        assertTrue("They moved by $gone", distance > 40f && gone.values.all { abs(it - distance) < 1f })
        // Half way through, each one is a little behind the line above it.
        val half = way.first { before.getValue(11) - it.getValue(11) > distance / 2 }
        val done = (11..14).map { before.getValue(it) - half.getValue(it) }
        assertTrue("Half way they have moved $done", done.zipWithNext().all { (above, below) -> below < above - 1f })
        assertSmooth(way, 10..14)
    }

    @Test
    fun `a line that comes during the move joins it without a jerk`() {
        show()
        val place = top(10)
        current = 11
        val first = film(frames = 20, rows = 11..14)
        current = 12
        val way = first + film(frames = 110, rows = 11..14)
        assertSmooth(way, 11..14)
        assertEquals("The new line isn't where the one before was", place, way.last().getValue(12), 2f)
    }

    @Test
    fun `at the end of the song the lines stop together`() {
        show()
        current = 38
        film(frames = 200, rows = IntRange.EMPTY)
        current = 39
        val way = film(frames = 100, rows = 38..39)
        assertSmooth(way, 38..39)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(way.last().getValue(39), top(39), 1f)
    }

    @Test
    fun `scrolling during the move takes over, and the lines close up again`() {
        show()
        val apart = top(14) - top(11)
        current = 11
        film(frames = 12, rows = 11..14)
        rule.onRoot().performTouchInput {
            down(Offset(360f, 900f))
            repeat(10) { moveBy(Offset(0f, 21f + it)) }
        }
        film(frames = 60, rows = 11..14)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(apart, top(14) - top(11), 1.5f)
    }

    /** No row ever goes back up its way, and its speed changes a little at a time. In pixels. */
    private fun assertSmooth(way: List<Map<Int, Float>>, rows: IntRange) {
        for (row in rows) {
            val steps = way.map { it.getValue(row) }.zipWithNext { a, b -> a - b }
            assertTrue("Line $row goes back by ${steps.min()}", steps.min() > -0.6f)
            val jerk = steps.zipWithNext { a, b -> abs(b - a) }.max()
            assertTrue("Line $row jerks by $jerk", jerk < 3f)
        }
    }

    private fun film(frames: Int, rows: IntRange): List<Map<Int, Float>> {
        rule.mainClock.autoAdvance = false
        return List(frames) {
            rule.mainClock.advanceTimeByFrame()
            // A row's movement reaches its place on the page when it is drawn.
            rule.runOnUiThread { view.draw(canvas) }
            rows.associateWith(::top)
        }
    }

    /** The middle of the row on the page, which stays put while the row grows or shrinks. */
    private fun top(line: Int): Float = rule.onNodeWithText("Line number $line goes on").fetchSemanticsNode().boundsInRoot.let { (it.top + it.bottom) / 2 }

    private fun show() {
        rule.setContent {
            view = LocalView.current
            FrequencyTheme(darkTheme = true) {
                Box(Modifier.width(360.dp).height(700.dp)) {
                    SyncedLines(lines, current, "LRCLIB", PaddingValues(0.dp), onSeek = {}, position = { lines[current].timeMs })
                }
            }
        }
        rule.waitForIdle()
    }
}
