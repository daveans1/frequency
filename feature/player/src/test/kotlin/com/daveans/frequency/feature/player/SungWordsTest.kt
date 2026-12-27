package com.daveans.frequency.feature.player

import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.innertube.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun `light and letters move gently, and never back while a line is sung`() {
        for (share in listOf(::lightAt, ::riseAt)) {
            val way = (-400..1_000).map { share(it.toFloat()) }
            val steps = way.zipWithNext { a, b -> b - a }
            assertEquals(0f, way.first(), 0f)
            assertEquals(1f, way.last(), 0f)
            assertTrue("backwards", steps.all { it > -0.00001f })
            assertTrue("It jerks", steps.zipWithNext { a, b -> abs(b - a) }.max() < 0.0001f)
        }
        assertTrue("A letter isn't lit well before it is sung", lightAt(-150f) == 0f)
        assertTrue("It is soon after", lightAt(300f) == 1f)
    }

    @Test
    fun `only a note that is held swells, slowly, and eases back`() {
        assertTrue(isHeld(1_300, letters = 6))
        assertFalse("sung at a usual pace", isHeld(500, letters = 4))
        assertFalse("a long word, not a long note", isHeld(1_000, letters = 15))
        val note = HeldNote(from = 1_000f, until = 2_600f, middle = 0f)
        assertEquals(listOf(0f, 0.5f, 1f, 1f, 0.5f, 0f), listOf(1_000f, 1_600f, 2_200f, 2_600f, 3_000f, 3_400f).map { note.swellAt(it) })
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
