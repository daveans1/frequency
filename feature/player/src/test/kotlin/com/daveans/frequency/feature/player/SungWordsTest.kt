package com.daveans.frequency.feature.player

import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.innertube.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun `a word fills while it is sung, and a very short one doesn't blink`() {
        val word = LyricWord(1_000, 2_000, 0, 3)
        assertEquals(listOf(0f, 0f, 0.5f, 1f, 1f), listOf(0L, 1_000L, 1_500L, 2_000L, 9_000L).map { wordFill(word, it) })
        assertTrue(wordFill(LyricWord(1_000, 1_010, 0, 1), 1_020) < 0.5f)
    }

    @Test
    fun `a word pops once and comes to rest`() {
        val swing = (0L..1_000L).map(::wordPop)
        assertEquals(1f, swing.max(), 0.01f)
        assertTrue("The top is early", swing.indexOf(swing.max()) in 50..110)
        assertTrue("The dip is slight, but ${swing.min()}", swing.min() in -0.2f..-0.05f)
        assertEquals(0f, wordPop(-1), 0f)
        assertEquals(0f, swing[790], 0.01f)
        assertEquals(0f, swing.last(), 0f)
    }
}
