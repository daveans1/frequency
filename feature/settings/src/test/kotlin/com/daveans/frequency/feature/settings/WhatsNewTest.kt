package com.daveans.frequency.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class WhatsNewTest {
    private fun notes(vararg kinds: ReleaseNoteKind) = kinds.mapIndexed { i, kind -> ReleaseNote(kind, "$i") }

    @Test
    fun `notes from several versions are grouped by kind, newest first in each`() {
        val notes = notes(ReleaseNoteKind.Fixed, ReleaseNoteKind.New, ReleaseNoteKind.Improved, ReleaseNoteKind.New)
        assertEquals(
            listOf(
                ReleaseNoteKind.New to listOf(notes[1], notes[3]),
                ReleaseNoteKind.Improved to listOf(notes[2]),
                ReleaseNoteKind.Fixed to listOf(notes[0]),
            ),
            whatsNewGroups(notes, showAll = false),
        )
    }

    @Test
    fun `a long list starts with five, and never hides just one`() {
        fun shown(count: Int, showAll: Boolean) =
            whatsNewGroups(List(count) { ReleaseNote(ReleaseNoteKind.New, "$it") }, showAll).sumOf { it.second.size }
        assertEquals(6, shown(6, showAll = false))
        assertEquals(5, shown(7, showAll = false))
        assertEquals(7, shown(7, showAll = true))
    }
}
