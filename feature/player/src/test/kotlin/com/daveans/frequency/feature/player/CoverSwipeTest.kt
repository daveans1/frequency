package com.daveans.frequency.feature.player

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.player.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Swiping the player's cover: a clear swipe or a flick skips, and anything less goes back to the centre. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CoverSwipeTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var swipe: CoverSwipeState
    private val skips = mutableListOf<CoverSwipe>()
    private var song by mutableIntStateOf(1)
    private var pulledDown = 0f

    /** False when the player doesn't answer a skip with another song. */
    private var songChanges = true

    private fun setUp(hasPrevious: Boolean = true, hasNext: Boolean = true) {
        rule.setContent {
            swipe = rememberCoverSwipeState(song, hasPrevious, hasNext) { way ->
                skips += way
                if (songChanges) song += if (way == CoverSwipe.Next) 1 else -1
            }
            // The player around the cover, which a downward drag closes.
            Box(Modifier.draggable(rememberDraggableState { pulledDown += it }, Orientation.Vertical)) {
                Box(Modifier.size(300.dp).coverSwipe(swipe).testTag("cover"))
            }
        }
    }

    /** Moves by [by], a share of the cover's size, over [ms], then holds still for [rest] before letting go. */
    private fun swipe(by: Offset, ms: Long, rest: Long = 0) = rule.onNodeWithTag("cover").performTouchInput {
        travel(by, ms)
        if (rest > 0) {
            advanceEventTime(rest)
            move()
        }
        up()
    }

    private fun TouchInjectionScope.travel(by: Offset, ms: Long) {
        val steps = (ms / 10).toInt().coerceAtLeast(1)
        down(center)
        repeat(steps) { moveBy(Offset(width * by.x, height * by.y) / steps.toFloat(), 10) }
    }

    private fun assertSettled(vararg expected: CoverSwipe) {
        rule.waitForIdle()
        assertEquals(expected.toList(), skips)
        assertEquals(0f, swipe.offset, 0f)
    }

    @Test
    fun `a tiny drag goes back to the centre`() {
        setUp()
        for (share in listOf(-0.05f, -0.1f, 0.1f, -0.2f, 0.3f)) {
            swipe(Offset(share, 0f), 400, rest = 200)
            assertSettled()
        }
    }

    @Test
    fun `the cover follows the finger until it lets go`() {
        setUp()
        rule.onNodeWithTag("cover").performTouchInput { travel(Offset(-0.2f, 0f), 200) }
        rule.waitForIdle()
        assertTrue(swipe.offset < 0f)
        rule.onNodeWithTag("cover").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(0f, swipe.offset, 0f)
    }

    @Test
    fun `a cancelled touch goes back to the centre`() {
        setUp()
        rule.onNodeWithTag("cover").performTouchInput {
            travel(Offset(-0.6f, 0f), 300)
            cancel()
        }
        assertSettled()
    }

    @Test
    fun `a slow swipe past a third skips once each way`() {
        setUp()
        swipe(Offset(-0.45f, 0f), 600, rest = 200)
        assertSettled(CoverSwipe.Next)
        swipe(Offset(0.45f, 0f), 600, rest = 200)
        assertSettled(CoverSwipe.Next, CoverSwipe.Previous)
    }

    @Test
    fun `an ordinary flick skips`() {
        setUp()
        // 75 dp in 120 ms, about 625 dp a second: this used to spring back.
        swipe(Offset(-0.25f, 0f), 120)
        assertSettled(CoverSwipe.Next)
    }

    @Test
    fun `sliding back before letting go cancels`() {
        setUp()
        rule.onNodeWithTag("cover").performTouchInput {
            travel(Offset(-0.7f, 0f), 300)
            repeat(10) { moveBy(Offset(width * 0.02f, 0f), 10) }
            up()
        }
        assertSettled()
    }

    @Test
    fun `with no song on that side the cover only gives a little`() {
        setUp(hasNext = false)
        rule.onNodeWithTag("cover").performTouchInput { travel(Offset(-0.8f, 0f), 300) }
        rule.waitForIdle()
        assertTrue(swipe.offset < 0f)
        rule.onNodeWithTag("cover").performTouchInput {
            assertTrue(swipe.offset > -width * 0.25f)
            up()
        }
        assertSettled()
    }

    @Test
    fun `the cover comes back when the song doesn't change`() {
        songChanges = false
        setUp()
        swipe(Offset(-0.6f, 0f), 200)
        rule.mainClock.advanceTimeBy(1_500)
        assertSettled(CoverSwipe.Next)
    }

    @Test
    fun `a second swipe during the first skips twice`() {
        setUp()
        rule.mainClock.autoAdvance = false
        swipe(Offset(-0.6f, 0f), 100)
        rule.mainClock.advanceTimeBy(48)
        swipe(Offset(-0.6f, 0f), 100)
        rule.mainClock.autoAdvance = true
        assertSettled(CoverSwipe.Next, CoverSwipe.Next)
    }

    @Test
    fun `a downward drag closes the player and leaves the cover`() {
        setUp()
        rule.onNodeWithTag("cover").performTouchInput { travel(Offset(0.2f, 0.4f), 200) }
        rule.waitForIdle()
        assertNotEquals(0f, pulledDown)
        assertEquals(0f, swipe.offset, 0f)
        rule.onNodeWithTag("cover").performTouchInput { up() }
        assertSettled()
    }

    @Test
    fun `letting go decides by distance, speed and direction`() {
        fun outcome(offset: Float, velocity: Float) = coverSwipeOutcome(offset, velocity, width = 900f, flingPx = 800f, minTravelPx = 50f)
        assertEquals(CoverSwipe.Next, outcome(-310f, 0f))
        assertEquals(CoverSwipe.Previous, outcome(310f, 0f))
        assertEquals(CoverSwipe.Stay, outcome(-290f, 0f))
        assertEquals(CoverSwipe.Next, outcome(-60f, -900f))
        assertEquals(CoverSwipe.Stay, outcome(-40f, -5000f))
        assertEquals(CoverSwipe.Stay, outcome(-60f, -700f))
        // Flicked back towards the centre.
        assertEquals(CoverSwipe.Stay, outcome(-600f, 1000f))
        assertEquals(CoverSwipe.Stay, outcome(0f, -5000f))
    }

    @Test
    fun `a swipe is claimed only when mostly sideways`() {
        assertNull(coverSwipeClaim(Offset(10f, 5f), 12f))
        assertEquals(true, coverSwipeClaim(Offset(-12f, 6f), 12f))
        assertEquals(false, coverSwipeClaim(Offset(12f, 12f), 12f))
        assertEquals(false, coverSwipeClaim(Offset(3f, 14f), 12f))
    }

    @Test
    fun `the covers behind are the queue's neighbours`() {
        val songs = listOf("a", "b", "c").map { Song(id = it, title = it, artists = emptyList()) }
        val first = PlaybackState(current = songs[0], currentIndex = 0, queue = songs)
        assertNull(first.songBefore)
        assertEquals("b", first.songAfter?.id)
        val last = first.copy(current = songs[2], currentIndex = 2)
        assertEquals("b", last.songBefore?.id)
        assertNull(last.songAfter)
        assertEquals("a", last.copy(repeatMode = Player.REPEAT_MODE_ALL).songAfter?.id)
        assertEquals("c", first.copy(repeatMode = Player.REPEAT_MODE_ALL).songBefore?.id)
        assertNull(last.copy(repeatMode = Player.REPEAT_MODE_ONE).songAfter)
    }
}
