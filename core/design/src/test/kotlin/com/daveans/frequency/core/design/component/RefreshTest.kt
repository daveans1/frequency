package com.daveans.frequency.core.design.component

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Pull to refresh on a list with a tab header (the logo lifts out under it, as on Home, Search
 * and Library) and on one without (the page moves, as on album, artist and playlist pages).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RefreshTest {
    @get:Rule
    val rule = createComposeRule()

    private fun setList(header: Boolean = false, onRefresh: () -> Unit) {
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                RefreshBox(refreshing = false, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                        item { if (header) TabHeader("Library") else BrandMark() }
                        items(40) { Text("Row $it", Modifier.height(48.dp)) }
                    }
                }
            }
        }
    }

    @Test
    fun `a long pull refreshes`() {
        var refreshes = 0
        setList { refreshes++ }
        rule.onNodeWithTag("list").performTouchInput { swipeDown(startY = top + 10f, endY = bottom - 10f) }
        rule.waitForIdle()
        assertEquals(1, refreshes)
    }

    @Test
    fun `a long pull under a tab header refreshes`() {
        var refreshes = 0
        setList(header = true) { refreshes++ }
        rule.onNodeWithTag("list").performTouchInput { swipeDown(startY = top + 10f, endY = bottom - 10f) }
        rule.waitForIdle()
        assertEquals(1, refreshes)
    }

    @Test
    fun `a short pull goes back without refreshing`() {
        var refreshes = 0
        setList { refreshes++ }
        rule.onNodeWithTag("list").performTouchInput { swipeDown(startY = top + 10f, endY = top + 60f) }
        rule.waitForIdle()
        assertEquals(0, refreshes)
    }

    /** Where the lead and the rows are drawn, as how far down each has moved, from a picture of the page. */
    private class Bounce(val lead: Int, val rows: Int)

    private fun bouncingPage(onRefresh: (() -> Unit)?): () -> Bounce {
        lateinit var view: View
        rule.setContent {
            view = LocalView.current
            FrequencyTheme(darkTheme = true) {
                RefreshBox(refreshing = false, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                        item { Box(pullLead().fillMaxWidth().height(60.dp)) { Box(Modifier.size(20.dp).background(Color.Red)) } }
                        item { Box(Modifier.size(20.dp).background(Color.Green)) }
                        items(40) { Box(Modifier.height(48.dp)) }
                    }
                }
            }
        }
        rule.waitForIdle()
        fun tops(): Pair<Int, Int> {
            val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { view.draw(Canvas(picture)) }
            fun top(color: Color) = (0 until picture.height).first { picture.getPixel(4, it) == color.toArgb() }
            return top(Color.Red) to top(Color.Green)
        }
        val rest = tops()
        return { tops().let { Bounce(it.first - rest.first, it.second - rest.second) } }
    }

    private fun frames(count: Int) = repeat(count) { rule.mainClock.advanceTimeByFrame() }

    private fun pullDown(steps: Int) {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("list").performTouchInput { down(center) }
        repeat(steps) {
            rule.onNodeWithTag("list").performTouchInput { moveBy(Offset(0f, 16f)) }
            frames(1)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the page under the lead trails a pull, catches up, and swings back last`() {
        val bounce = bouncingPage(onRefresh = null)
        pullDown(steps = 10)
        val pulling = bounce()
        assertTrue("lead ${pulling.lead}, rows ${pulling.rows}", pulling.rows in 1 until pulling.lead)
        frames(40)
        val held = bounce()
        assertTrue(held.lead > 0)
        assertEquals(held.lead, held.rows)

        rule.onNodeWithTag("list").performTouchInput { up() }
        frames(12)
        val back = bounce()
        assertTrue("lead ${back.lead}, rows ${back.rows}", back.rows > back.lead)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val still = bounce()
        assertEquals(0, still.lead)
        assertEquals(0, still.rows)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a fast pull never covers the lead`() {
        val bounce = bouncingPage(onRefresh = null)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("list").performTouchInput { down(center) }
        repeat(4) {
            rule.onNodeWithTag("list").performTouchInput { moveBy(Offset(0f, 60f)) }
            frames(1)
            val now = bounce()
            val most = with(rule.density) { 15.dp.toPx() }
            assertTrue("lead ${now.lead}, rows ${now.rows}", now.lead - now.rows <= most)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a long pull with nothing to refresh goes all the way back`() {
        val bounce = bouncingPage(onRefresh = null)
        rule.onNodeWithTag("list").performTouchInput { swipeDown(startY = top + 10f, endY = bottom - 10f) }
        rule.waitForIdle()
        val still = bounce()
        assertEquals(0, still.lead)
        assertEquals(0, still.rows)
    }

    @Test
    fun `a row under the lead ripples with a pull, one after another, and settles`() {
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                RefreshBox(refreshing = false, onRefresh = null, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                        item { Box(pullLead().fillMaxWidth().height(60.dp)) }
                        item { Row { repeat(5) { Box(pullRipple(it).size(40.dp).testTag("chip$it")) } } }
                        items(40) { Box(Modifier.height(48.dp).testTag("row$it")) }
                    }
                }
            }
        }
        rule.waitForIdle()
        fun top(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y
        val rest = (0..4).map { top("chip$it") - top("row0") }
        // How far each is from its place in the row, whatever the page does.
        fun away() = rest.mapIndexed { i, still -> top("chip$i") - top("row0") - still }
        val most = with(rule.density) { 12.5.dp.toPx() }

        pullDown(steps = 10)
        val pulling = away()
        assertTrue("$pulling", pulling.zipWithNext().all { (a, b) -> b < a } && pulling.first() < 0f)
        frames(60)
        assertTrue("${away()}", away().all { abs(it) < 1f })

        rule.onNodeWithTag("list").performTouchInput { up() }
        val back = List(60) { frames(1); away() }
        assertTrue(back.flatten().all { abs(it) <= most })
        // Each swings a little past its place on the way back.
        assertTrue((0..4).all { chip -> back.minOf { it[chip] } < -1f })
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue("${away()}", away().all { abs(it) < 1f })
    }
}
