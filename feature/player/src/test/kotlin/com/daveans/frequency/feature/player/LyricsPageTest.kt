package com.daveans.frequency.feature.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.innertube.LyricWord
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Lyrics pass faintly behind the header and the controls, and the current line stays between them. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h806dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricsPageTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var view: View
    private var sought: Long? = null
    private val lines = List(40) { i -> LyricLine(i * 4_000L, "Line number $i of a song that goes on") }

    @Test
    fun `the current line sits between the bars`() {
        show(current = 20)
        val line = rule.onNodeWithText("Line number 20", substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("The line is at $line", line.top > 150.dp && line.bottom < 450.dp)
        rule.onNodeWithText("Line number 21", substring = true).performClick()
        assertEquals(21 * 4_000L, sought)
    }

    @Test
    @Config(qualifiers = "w806dp-h360dp-land-xhdpi")
    fun `held sideways, the lines are beside the controls`() {
        val sideways = mutableStateOf(true)
        show(current = 20, sideways = sideways)
        val header = rule.onNodeWithText("Texas Is Blue").assertIsDisplayed().getUnclippedBoundsInRoot()
        val controls = rule.onNodeWithTag("controls").getUnclippedBoundsInRoot()
        val line = rule.onNodeWithText("Line number 20", substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("The line is at $line, the controls at $controls", line.left > controls.right && line.left > header.right)
        assertEquals("The controls are at the bottom", 360f, controls.bottom.value, 1f)
        assertTrue("The line is at $line", line.top > 80.dp && line.bottom < 260.dp)
        // Turned back, the same line is still in view.
        sideways.value = false
        rule.waitForIdle()
        rule.onNodeWithText("Line number 20", substring = true).assertExists()
    }

    @Test
    fun `lines show faintly behind the controls`() {
        show(current = 20)
        val drawn = picture()
        val between = brightest(drawn, 300, 1100)
        // The controls stand-in draws nothing, so what's there comes from the lines behind it.
        val behind = brightest(drawn, 1420, 1600)
        assertTrue("Lines between the bars are $between", between > 200)
        assertTrue("Lines behind the controls are $behind", behind in 35..110)
    }

    @Test
    fun `only the words sung so far are lit`() {
        val text = "Light then dark"
        val timed = LyricLine(0, text, listOf(LyricWord(0, 500, 0, 5), LyricWord(500, 1_000, 6, 10), LyricWord(5_000, 6_000, 11, 15)))
        var now by mutableLongStateOf(3_000L)
        show(current = 0, lines = listOf(timed), position = { now })
        val box = rule.onNodeWithText(text).getUnclippedBoundsInRoot()
        fun Bitmap.lit(from: Int, to: Int) = brightest(this, (box.top.value * 2).toInt(), (box.bottom.value * 2).toInt(), from..to)
        val half = picture()
        val sung = half.lit(40, 100)
        val coming = half.lit(330, 420)
        assertTrue("Sung is $sung, still to come $coming", sung > 225 && coming in 120..175)
        now = 9_000
        assertTrue(picture().lit(330, 420) > 225)
    }

    /** The very frame after a turn is drawn before anything else can catch up with the new rows. */
    @Test
    fun `a line that wraps anew is drawn right in the same frame`() {
        val text = "Every window hums a different song tonight"
        var at = 0
        val words = text.split(' ').mapIndexed { i, word ->
            val start = text.indexOf(word, at).also { at = it + word.length }
            LyricWord(i * 400L, i * 400L + 400, start, at)
        }
        var width by mutableStateOf(200.dp)
        var fontScale by mutableFloatStateOf(1f)
        rule.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale)) {
                FrequencyTheme(darkTheme = true) {
                    Box(Modifier.fillMaxHeight().width(width).background(Color(0xFF182030))) {
                        SyncedLines(listOf(LyricLine(0, text, words)), 0, "LRCLIB", PaddingValues(0.dp), onSeek = {}, position = { 60_000 })
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        fun turn(to: Dp = width, letters: Float = fontScale) {
            val before = picture()
            width = to
            fontScale = letters
            val frames = List(6) {
                rule.mainClock.advanceTimeByFrame()
                picture()
            }
            assertFalse("Nothing changed at $to, $letters", frames.last().sameAs(before))
            // Either not turned yet or right: never the new rows with letters in their old places.
            val wrong = frames.filterNot { it.sameAs(before) || it.sameAs(frames.last()) }
            assertEquals("Frames drawn wrong at $to, $letters", 0, wrong.size)
        }
        turn(to = 340.dp)
        turn(to = 150.dp)
        turn(letters = 0.6f)
        turn(letters = 1.3f)
    }

    /** The brightest red in a band of rows. The page behind is a dark 24. */
    private fun brightest(bitmap: Bitmap, from: Int, to: Int, across: IntRange = 0 until bitmap.width): Int =
        (from until to).maxOf { y -> across.maxOf { x -> android.graphics.Color.red(bitmap.getPixel(x, y)) } }

    private fun show(current: Int, lines: List<LyricLine> = this.lines, position: () -> Long = { lines[current].timeMs }, sideways: State<Boolean> = mutableStateOf(false)) {
        rule.setContent {
            view = LocalView.current
            FrequencyTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize().background(Color(0xFF182030))) {
                    LyricsPage(
                        header = {
                            LyricsHeader(
                                Song("s", "Texas Is Blue", listOf(ArtistRef(null, "Ella"))),
                                full = true,
                                isPlaying = true,
                                onTogglePlay = {},
                                onToggleFull = {},
                                onClose = {},
                                sideways = sideways.value,
                            )
                        },
                        controls = { Box(Modifier.testTag("controls").fillMaxWidth().height(150.dp)) },
                        sideways = sideways.value,
                    ) { bars -> SyncedLines(lines, current, "LRCLIB", bars, onSeek = { sought = it }, position = position) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun picture(): Bitmap {
        lateinit var bitmap: Bitmap
        rule.runOnIdle {
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
        }
        return bitmap
    }
}
