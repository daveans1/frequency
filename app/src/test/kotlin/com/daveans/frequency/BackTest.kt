package com.daveans.frequency

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Back in the real app: to the page the person was on, exactly where they had scrolled to. */
class BackTest : RealAppTest() {
    private val songs = (100..159).map { Song("song$it", "Song $it", listOf(ArtistRef("UCartist", "The Artist"))) }

    private fun startWithLibrary() {
        runBlocking {
            app.container.settingsRepository.setHasFinishedWelcome(true)
            for (i in 100..139) app.container.libraryRepository.createPlaylist("Playlist $i", songs)
            songs.forEach { app.container.downloadRepository.record(it, it.id, DownloadState.Done, 1_000) }
        }
        start()
    }

    /** Where the rows starting with [prefix] are on screen. */
    private fun rows(prefix: String): Map<String, Float> =
        rule.onAllNodes(SemanticsMatcher("a row") { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.matches(Regex("$prefix \\d+")) } == true })
            .fetchSemanticsNodes().associate { it.config[SemanticsProperties.Text].first { t -> t.text.startsWith(prefix) }.text to it.positionInRoot.y }

    /** Scrolls the page on screen down, and returns where its rows ended up. */
    private fun scrollDown(prefix: String, by: Float = 1_234f): Map<String, Float> {
        val before = rows(prefix)
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst()
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }
        settle(1_000)
        return rows(prefix).also {
            assertTrue("No rows on screen", it.isNotEmpty())
            assertNotEquals(before, it)
        }
    }

    /** Presses what screen readers say does [label]. */
    private fun pressAction(label: String) {
        rule.onNode(SemanticsMatcher(label) { it.config.getOrNull(SemanticsActions.OnClick)?.label == label })
            .performSemanticsAction(SemanticsActions.OnClick)
        settle(1_000)
    }

    private fun playerIsOpen() = rule.onAllNodes(hasContentDescription("Close player")).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `Library, a playlist and Downloads stay where they were`() {
        startWithLibrary()
        pressLabelled("Library")
        val library = scrollDown("Playlist")
        press(library.keys.elementAt(1))
        val playlist = scrollDown("Song")
        pressLabelled("Library")
        pressLabelled("Home")
        back()
        assertEquals("the playlist, after another tab", playlist, rows("Song"))
        back()
        assertEquals("Library", library, rows("Playlist"))

        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst()
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -100_000f) }
        settle(1_000)
        press("Downloaded")
        val downloads = scrollDown("Song")
        pressLabelled("Options for ${downloads.keys.elementAt(1)}")
        press("Go to artist")
        assertEquals(emptyMap<String, Float>(), rows("Song"))
        back()
        assertEquals("Downloads", downloads, rows("Song"))
    }

    @Test
    fun `back goes through the tabs, with the pages open on them`() {
        startWithLibrary()
        pressLabelled("Library")
        press(rows("Playlist").keys.first())
        pressLabelled("Search")
        back()
        assertTrue("the playlist open on Library", rows("Song").isNotEmpty())
        back()
        assertTrue("Library", isShown("Liked songs"))
        back()
        assertTrue("Home, where it started", isShown("For you"))
        back()
        activity.onActivity { }
        assertFalse("nothing is left to go back to", activity.state.isAtLeast(Lifecycle.State.STARTED) && isShown("Liked songs"))
    }

    @Test
    fun `it still does after leaving the app, and recent searches close first`() {
        // As with a finger: with a keyboard, focus that is cleared goes straight back to the field.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        startWithLibrary()
        runBlocking { app.container.searchHistoryRepository.add("rainy day") }
        pressLabelled("Library")
        pressLabelled("Search")
        rule.onAllNodes(hasSetTextAction()).onFirst().performSemanticsAction(SemanticsActions.RequestFocus)
        settle(500)
        assertTrue(isShown("rainy day"))
        activity.moveToState(Lifecycle.State.CREATED)
        activity.moveToState(Lifecycle.State.RESUMED)
        settle(1_000)
        assertTrue(isShown("rainy day"))
        back()
        assertFalse("still on Search", isShown("Liked songs"))
        assertFalse("recent searches close", isShown("rainy day"))
        back()
        assertTrue("Library", isShown("Liked songs"))
    }

    @Test
    fun `a page opened from the player goes back to the player`() {
        startWithLibrary()
        pressLabelled("Library")
        val library = scrollDown("Playlist")
        app.container.playerConnection.play(songs, 0)
        settle(2_000)
        assertFalse(playerIsOpen())
        pressAction("Open player")
        assertTrue(playerIsOpen())
        pressAction("Open The Artist")
        assertFalse(playerIsOpen())
        back()
        assertTrue("the player is open again", playerIsOpen())
        back()
        assertFalse("then it closes", playerIsOpen())
        assertEquals("over the page it was on", library, rows("Playlist"))
    }
}
