package com.daveans.frequency

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The real CHANGELOG.md: it becomes What's new in the app and the text of each GitHub release. */
class ChangelogTest {
    private val changelog = File("../CHANGELOG.md").readText()
    private val versions = changelog.lines().filter { it.startsWith("## ") }.map { it.removePrefix("## ") }

    @Test
    fun `this version has notes, at the top`() {
        assertEquals("Add this version's notes to CHANGELOG.md", BuildConfig.VERSION_NAME.substringBefore('-'), versions.first())
    }

    @Test
    fun `versions run from newest to oldest`() {
        versions.zipWithNext { newer, older -> assertTrue("$newer is above $older", UpdateClient.isNewer(newer, older)) }
    }

    @Test
    fun `every line under a version is a short note the app can show`() {
        val lines = changelog.lines().dropWhile { !it.startsWith("## ") }.filter { it.isNotBlank() && !it.startsWith("## ") }
        lines.forEach { line ->
            val note = Changelog.notes(line).singleOrNull()
            assertTrue("Not a New, Improved or Fixed line: $line", note != null)
            assertTrue("Too long: $line", note!!.text.length <= 120)
            assertTrue("Has a link or markup: $line", listOf("http", "**", "`", "](", "@").none { it in note.text })
        }
        versions.zipWithNext { newer, older ->
            assertTrue("$newer has no notes", Changelog.between(changelog, older, newer).isNotEmpty())
        }
    }
}
