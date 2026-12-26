package com.daveans.frequency

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import com.daveans.frequency.core.database.LyricsEntity
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The app on a small phone held sideways, and while it is turned. At two pixels a dp the screen is 1612 x 720. */
@Config(qualifiers = SIDEWAYS)
class SidewaysTest : RealAppTest() {
    private val miniPlayer = SemanticsMatcher("the mini player") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open player" }

    private fun startPlaying() {
        runBlocking {
            app.container.settingsRepository.setHasFinishedWelcome(true)
            val lines = (0..30).joinToString("\n") { "${it * 4_000}\tLine number $it of a song that goes on" }
            app.container.lyricsCache.put(LyricsEntity("a", synced = lines, source = "LRCLIB", fetchedAt = System.currentTimeMillis()))
        }
        start()
        app.container.playerConnection.play(listOf(Song("a", "Golden Hour", listOf(ArtistRef("UCartist", "The Artist")))), 0)
        settle(2_000)
    }

    private fun openPlayer() {
        rule.onNode(miniPlayer).performSemanticsAction(SemanticsActions.OnClick)
        settle(1_500)
    }

    private fun turn(to: String) {
        RuntimeEnvironment.setQualifiers(to)
        activity.onActivity {
            val screen = it.resources.displayMetrics
            it.window.setLayout(screen.widthPixels, screen.heightPixels)
        }
        settle(1_000)
    }

    private fun placeOf(matcher: SemanticsMatcher): Rect = rule.onAllNodes(matcher).onFirst().fetchSemanticsNode().boundsInRoot

    private fun placeOf(label: String): Rect = placeOf(hasContentDescription(label))

    @Test
    fun `the tabs stand at the side and the mini player is beside them`() {
        startPlaying()
        val tabs = listOf("Home", "Search", "Library").map { placeOf(it) }
        assertTrue("$tabs aren't under each other", tabs.zipWithNext().all { (one, next) -> next.top >= one.bottom && next.left == one.left })
        val mini = rule.onNode(miniPlayer).fetchSemanticsNode().boundsInRoot
        assertTrue("$mini is over the tabs", mini.left >= tabs.maxOf { it.right })
        assertTrue("$mini isn't at the bottom", mini.top > 500f && mini.bottom <= 720f)
        assertTrue("The page isn't beside the tabs", placeOf(hasText("For you")).left >= tabs.maxOf { it.right })
    }

    @Test
    fun `the whole player fits beside the cover`() {
        startPlaying()
        openPlayer()
        val parts = listOf("Close player", "Like", "Play", "Next", "Lyrics", "Up next", "More")
        val screen = Rect(0f, 0f, 1612f, 720f)
        for (part in parts) {
            val place = placeOf(part)
            assertEquals("$part is cut off", place, place.intersect(screen))
            assertTrue("$part isn't beside the cover: $place", place.left > 700f && place.height >= 88f)
        }
    }

    @Test
    fun `the last time of the sleep timer can be reached`() {
        startPlaying()
        openPlayer()
        pressLabelled("More")
        press("Sleep timer")
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))
            .onLast()
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 2_000f) }
        settle(1_000)
        val last = placeOf(hasText("End of this song"))
        assertTrue("The last row is at $last", last.height > 0f && last.bottom <= 720f)
    }

    /** 0.1.73 crashed here. */
    @Test
    fun `turning the phone keeps the player and the lyrics open`() {
        startPlaying()
        openPlayer()
        pressLabelled("Lyrics")
        repeat(2) {
            for (way in listOf(UPRIGHT, SIDEWAYS)) {
                turn(way)
                val line = placeOf(hasText("Line number 0", substring = true))
                val close = placeOf("Back to the player")
                if (way == SIDEWAYS) {
                    assertTrue("$line isn't beside the song and the controls", line.left > 700f && close.left < 100f)
                } else {
                    assertTrue("$line isn't under $close", line.top > close.bottom && line.right <= 720f)
                }
            }
        }
        back()
        assertFalse(isShown("Line number 0"))
        assertTrue(placeOf("Up next").left > 700f)
        turn(UPRIGHT)
        assertTrue("The tools aren't at the bottom", placeOf("Up next").top > 1_300f)
        back()
        assertTrue("The mini player is above the tabs", placeOf(miniPlayer).bottom <= placeOf("Home").top)
    }
}

private const val SIDEWAYS = "w806dp-h360dp-land-xhdpi"
private const val UPRIGHT = "w360dp-h806dp-port-xhdpi"
