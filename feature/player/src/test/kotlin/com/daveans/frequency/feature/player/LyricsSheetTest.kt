package com.daveans.frequency.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.LyricLine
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

/** Lyrics open over half the player, and go to the full screen and back by pull, button and Back. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w900dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricsSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var sheet: LyricsSheetState
    private var width by mutableStateOf(360.dp)
    private var height by mutableStateOf(800.dp)
    private var sideways by mutableStateOf(false)
    private var current by mutableIntStateOf(20)
    private val lines = List(40) { i -> LyricLine(i * 4_000L, "Line number $i goes on") }

    @Test
    fun `lyrics open over half the player`() {
        show()
        assertFalse(sheet.isShown)
        rule.runOnIdle { sheet.open() }
        assertAt(LyricsRest.Half, top = 400f)
        // The line being sung is in the half that shows, under the header.
        val line = rule.onNodeWithText("Line number 20", substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("The line is at $line", line.top > 470.dp && line.bottom < 660.dp)
        rule.onNodeWithContentDescription("Pause").assertIsDisplayed()
        assertTrue(rule.onNodeWithTag("controls").getUnclippedBoundsInRoot().top >= 800.dp)
    }

    @Test
    fun `the button goes to the full screen and back`() {
        show()
        rule.runOnIdle { sheet.open() }
        rule.onNodeWithContentDescription("Lyrics on the full screen").performClick()
        assertAt(LyricsRest.Full, top = 0f)
        rule.onNodeWithTag("controls").assertIsDisplayed()
        val line = rule.onNodeWithText("Line number 20", substring = true).getUnclippedBoundsInRoot()
        assertTrue("The line is at $line", line.top > 150.dp && line.bottom < 400.dp)
        rule.onNodeWithContentDescription("Lyrics on half the screen").performClick()
        assertAt(LyricsRest.Half, top = 400f)
    }

    @Test
    fun `scrolling the lines up goes to the full screen before they move`() {
        show()
        rule.runOnIdle { sheet.open() }
        drag(from = 700, to = 420)
        assertAt(LyricsRest.Full, top = 0f)
        // A short pull is not enough, and goes back.
        rule.runOnIdle { sheet.back() }
        assertAt(LyricsRest.Half, top = 400f)
        drag(from = 700, to = 620)
        assertAt(LyricsRest.Half, top = 400f)
    }

    @Test
    fun `pulling the header down goes one step at a time`() {
        show()
        rule.runOnIdle { sheet.open() }
        rule.runOnIdle { sheet.toggleFull() }
        rule.waitForIdle()
        drag(from = 30, to = 330)
        assertAt(LyricsRest.Half, top = 400f)
        drag(from = 430, to = 600)
        assertAt(LyricsRest.Closed, top = 800f)
        assertFalse(sheet.isShown)
    }

    @Test
    fun `scrolling back through the lines leaves the sheet where it is`() {
        show()
        rule.runOnIdle { sheet.open() }
        rule.waitForIdle()
        val before = rule.onNodeWithText("Line number 20", substring = true).getUnclippedBoundsInRoot().top
        drag(from = 500, to = 600)
        assertAt(LyricsRest.Half, top = 400f)
        val after = rule.onNodeWithText("Line number 20", substring = true).getUnclippedBoundsInRoot().top
        assertTrue("The line went from $before to $after", after > before + 60.dp)
    }

    @Test
    fun `back goes from full to half to the player`() {
        show()
        rule.runOnIdle { sheet.open() }
        rule.runOnIdle { sheet.toggleFull() }
        rule.runOnIdle { sheet.back() }
        assertAt(LyricsRest.Half, top = 400f)
        rule.runOnIdle { sheet.back() }
        assertAt(LyricsRest.Closed, top = 800f)
    }

    @Test
    fun `turned sideways the lyrics are full, and half again when turned back`() {
        show()
        rule.runOnIdle { sheet.open() }
        turn(sideways = true)
        assertAt(LyricsRest.Half, top = 0f)
        assertTrue(sheet.isFull)
        rule.onNodeWithText("Line number 20", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("controls").assertIsDisplayed()
        rule.onNodeWithContentDescription("Lyrics on half the screen").assertDoesNotExist()
        turn(sideways = false)
        assertAt(LyricsRest.Half, top = 400f)
        rule.onNodeWithText("Line number 20", substring = true).assertIsDisplayed()
        // Sideways there is no half to go back to.
        turn(sideways = true)
        rule.runOnIdle { sheet.back() }
        assertAt(LyricsRest.Closed, top = 360f)
        turn(sideways = false)
        assertFalse(sheet.isShown)
    }

    private fun turn(sideways: Boolean) {
        this.sideways = sideways
        width = if (sideways) 800.dp else 360.dp
        height = if (sideways) 360.dp else 800.dp
        rule.waitForIdle()
    }

    /**
     * A drag that slows to a stop, so that only the distance counts. In dp from the top. Each step
     * differs, as a real finger's do: Compose leaves out a move that ends on the same spot of what
     * moves along with it, and steady steps on whole pixels would lose every other one.
     */
    private fun drag(from: Int, to: Int) {
        rule.onRoot().performTouchInput {
            down(Offset(360f, from * 2f))
            repeat(DRAG_STEPS) { i ->
                val left = 1f - (i + 1f) / DRAG_STEPS
                moveTo(Offset(360f, (to + (from - to) * left * left) * 2f))
            }
            advanceEventTime(200)
            up()
        }
        rule.waitForIdle()
    }

    private fun assertAt(rest: LyricsRest, top: Float) {
        rule.waitForIdle()
        assertEquals(rest, sheet.rest)
        assertEquals(top * 2, sheet.offset, 0.5f)
    }

    private fun show() {
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                BoxWithConstraints(Modifier.width(width).height(height)) {
                    sheet = rememberLyricsSheetState()
                    sheet.Fit(constraints.maxHeight.toFloat(), sideways)
                    if (sheet.isShown) LyricsSheet(sheet, Color(0xFF182030), alpha = { 1f }) {
                        LyricsPage(
                            header = {
                                LyricsHeader(
                                    Song("s", "Texas Is Blue", listOf(ArtistRef(null, "Ella"))),
                                    full = sheet.isFull,
                                    isPlaying = true,
                                    onTogglePlay = {},
                                    onToggleFull = if (sheet.hasHalf) sheet::toggleFull else null,
                                    onClose = sheet::close,
                                    sideways = sideways,
                                )
                            },
                            controls = { Box(Modifier.testTag("controls").fillMaxWidth().height(150.dp)) },
                            sideways = sideways,
                            below = { sheet.below },
                            belowAtRest = with(LocalDensity.current) { sheet.belowAtRest.toDp() },
                        ) { bars -> SyncedLines(lines, current, "LRCLIB", bars, onSeek = {}, position = { lines[current].timeMs }) }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private companion object {
        const val DRAG_STEPS = 40
    }
}
