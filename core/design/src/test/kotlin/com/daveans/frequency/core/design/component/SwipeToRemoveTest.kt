package com.daveans.frequency.core.design.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Swiping a queue row away: a clear swipe removes it, a flick, a nudge or a slanted scroll doesn't. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SwipeToRemoveTest {
    @get:Rule
    val rule = createComposeRule()

    private var removed = 0
    private lateinit var list: LazyListState

    /** Moves by [by], a share of the row's width and height, over [ms]. */
    private fun swipe(by: Offset, ms: Long) = rule.onNodeWithTag("row-1").performTouchInput {
        travel(Offset(width * by.x, height * by.y), ms)
    }

    private fun TouchInjectionScope.travel(by: Offset, ms: Long) {
        val steps = (ms / 10).toInt().coerceAtLeast(1)
        down(center)
        repeat(steps) { moveBy(by / steps.toFloat(), 10) }
        up()
    }

    private fun setUp() {
        rule.setContent {
            list = rememberLazyListState()
            LazyColumn(Modifier.width(300.dp).height(300.dp), state = list) {
                items(20) { i ->
                    SwipeToRemove(onRemove = { removed++ }) {
                        Box(Modifier.fillMaxWidth().height(64.dp).testTag("row-$i"))
                    }
                }
            }
        }
    }

    @Test
    fun `a swipe across most of the row removes it once`() {
        setUp()
        swipe(Offset(-0.7f, 0f), 400)
        rule.waitForIdle()
        assertEquals(1, removed)
    }

    @Test
    fun `a slow drag a third of the way springs back`() {
        setUp()
        swipe(Offset(0.33f, 0f), 600)
        rule.waitForIdle()
        assertEquals(0, removed)
    }

    @Test
    fun `a short quick flick springs back`() {
        setUp()
        swipe(Offset(0.25f, 0f), 60)
        rule.waitForIdle()
        assertEquals(0, removed)
    }

    @Test
    fun `a slanted scroll scrolls and removes nothing`() {
        setUp()
        swipe(Offset(-0.5f, -2.5f), 200)
        rule.waitForIdle()
        assertEquals(0, removed)
        assertTrue(list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
    }

    @Test
    fun `sliding back before letting go cancels`() {
        setUp()
        rule.onNodeWithTag("row-1").performTouchInput {
            down(centerLeft)
            repeat(30) { moveBy(Offset(width * 0.7f / 30, 0f), 10) }
            repeat(30) { moveBy(Offset(-width * 0.5f / 30, 0f), 20) }
            up()
        }
        rule.waitForIdle()
        assertEquals(0, removed)
    }

    @Test
    fun `letting go decides by distance and speed`() {
        val width = 1000f
        val fling = 3000f
        assertTrue(swipeRemoves(460f, 0f, width, fling))
        assertTrue(swipeRemoves(-460f, 0f, width, fling))
        assertFalse(swipeRemoves(440f, 0f, width, fling))
        // Material's box would have removed the row at a tenth of this speed.
        assertFalse(swipeRemoves(240f, 9000f, width, fling))
        assertTrue(swipeRemoves(260f, 3000f, width, fling))
        // Flicked back the other way.
        assertFalse(swipeRemoves(600f, -3000f, width, fling))
        assertFalse(swipeRemoves(0f, 9000f, width, fling))
    }

    @Test
    fun `a swipe is claimed only when clearly sideways`() {
        assertNull(swipeClaim(Offset(20f, 5f), 24f))
        assertEquals(true, swipeClaim(Offset(24f, 10f), 24f))
        assertEquals(false, swipeClaim(Offset(24f, 20f), 24f))
        assertEquals(false, swipeClaim(Offset(5f, 30f), 24f))
    }
}
