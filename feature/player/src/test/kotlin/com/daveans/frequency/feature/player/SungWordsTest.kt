package com.daveans.frequency.feature.player

import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.innertube.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SungWordsTest {
    @Test
    fun `the next line comes a moment early, but not over a word being sung`() {
        val lines = listOf(
            LyricLine(1_000, "One", listOf(LyricWord(1_000, 4_950, 0, 3))),
            LyricLine(5_000, "Two"),
            LyricLine(8_000, "Three"),
        )
        assertEquals(-1, leadingIndex(lines, 800))
        assertEquals(0, leadingIndex(lines, 900))
        assertEquals("One is still sung", 0, leadingIndex(lines, 4_900))
        assertEquals(1, leadingIndex(lines, 4_950))
        assertEquals(2, leadingIndex(lines, 7_900))
        assertEquals(2, leadingIndex(lines, 60_000))
    }

    /** Two words of 30 and 50, with a pause of 400 ms and a space of 10 between them. */
    private val path = SungPath(
        pieces = emptyList(),
        times = floatArrayOf(800f, 1_000f, 1_300f, 1_700f, 2_200f, 2_400f),
        places = floatArrayOf(-24f, 0f, 30f, 40f, 90f, 114f),
    )

    @Test
    fun `the voice passes every word on time and never turns back or jerks`() {
        assertEquals(listOf(0f, 30f, 40f, 90f), listOf(1_000L, 1_300L, 1_700L, 2_200L).map(path::placeAt))
        val way = (700L..2_500L).map(path::placeAt)
        val steps = way.zipWithNext { a, b -> b - a }
        assertTrue("backwards", steps.all { it >= 0f })
        // Within the line its pace changes a little at a time: no more than a hundredth of a letter each ms.
        val jerk = steps.subList(105, 1_695).zipWithNext { a, b -> abs(b - a) }.max()
        assertTrue("The pace jumps by $jerk", jerk < 0.01f)
    }

    @Test
    fun `the zoom comes in and goes out gently`() {
        assertEquals(listOf(0f, 0.5f, 1f, 1f, 0.5f, 0f), listOf(800L, 900L, 1_000L, 2_200L, 2_300L, 2_400L).map(path::strengthAt))
    }

    @Test
    fun `the zoom is one smooth wave, and letters make room without crossing`() {
        assertEquals(1f, zoomShare(0f, 24f), 0f)
        assertTrue("A letter away it is still felt", zoomShare(14f, 24f) in 0.6f..0.8f)
        assertTrue("Four letters away it isn't", zoomShare(56f, 24f) < 0.01f)
        val row = (-400..400).map { it + roomFor(it.toFloat(), 24f, LETTER_ZOOM) }
        val widths = row.zipWithNext { a, b -> b - a }
        assertTrue("Widths go from ${widths.min()} to ${widths.max()}", widths.min() > 0.95f && widths.max() < 1.16f)
        assertEquals("far letters stay in place", 400f, row.last(), 0.01f)
    }

    @Test
    fun `small corrections of the player are made up bit by bit, jumps at once`() {
        assertEquals(1_016f, steadied(1_000f, 1_016, 16f, 1f), 0.01f)
        assertEquals("twice as fast", 1_032f, steadied(1_000f, 1_032, 16f, 2f), 0.01f)
        val corrected = steadied(1_000f, 996, 16f, 1f)
        assertTrue("It goes on to $corrected", corrected in 1_010f..1_016f)
        assertEquals(90_000f, steadied(1_000f, 90_000, 16f, 1f), 0f)
    }
}
