package com.daveans.frequency.core.design.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a page is drawn while it grows out of the thing that was tapped. */
class PageOpeningTest {
    private val page = Size(1080f, 2400f)
    private val tile = Rect(Offset(60f, 900f), Size(420f, 420f))
    private val cover = Rect(Offset(222f, 260f), Size(636f, 636f))

    private fun Growth.onScreen(rect: Rect) = Rect(rect.topLeft * scale + offset, rect.size * scale)

    private fun assertSame(expected: Rect, actual: Rect) {
        assertEquals(expected.left, actual.left, 0.5f)
        assertEquals(expected.top, actual.top, 0.5f)
        assertEquals(expected.right, actual.right, 0.5f)
        assertEquals(expected.bottom, actual.bottom, 0.5f)
    }

    @Test
    fun `it starts with only its cover showing, exactly on the tapped one`() {
        val start = growth(page, tile, cover, 0f)
        assertSame(tile, start.onScreen(cover))
        assertSame(tile, start.onScreen(start.window))
    }

    @Test
    fun `it ends as the whole page in its place`() {
        val end = growth(page, tile, cover, 1f)
        assertEquals(1f, end.scale, 0f)
        assertSame(Rect(Offset.Zero, page), end.onScreen(Rect(Offset.Zero, page)))
        assertSame(Rect(Offset.Zero, page), end.window)
    }

    @Test
    fun `without a cover, the top of the page starts across the tapped card`() {
        val card = Rect(Offset(60f, 1500f), Size(470f, 250f))
        val start = growth(page, card, cover = null, progress = 0f)
        assertSame(card, start.onScreen(start.window))
        assertEquals(0f, start.window.top, 0.5f)
        assertEquals(page.width, start.window.width, 0.5f)
    }

    @Test
    fun `it never shows anything outside the page on the way`() {
        val sources = listOf(
            tile,
            // A tile half off the end edge, a small cover in a list, and one near the bottom.
            Rect(Offset(900f, 700f), Size(420f, 420f)),
            Rect(Offset(60f, 1900f), Size(156f, 156f)),
            Rect(Offset(600f, 2100f), Size(420f, 420f)),
        )
        for (source in sources) for (step in 0..20) {
            val window = growth(page, source, cover, step / 20f).window
            assertTrue("$source at $step shows $window", window.left >= -0.5f && window.top >= -0.5f)
            assertTrue("$source at $step shows $window", window.right <= page.width + 0.5f && window.bottom <= page.height + 0.5f)
        }
    }
}
