package com.daveans.frequency

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performTouchInput
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pulling the mini player up turns it into the full player, and lets go of it either way. */
class OpenPlayerTest : RealAppTest() {
    private val miniPlayer = SemanticsMatcher("the mini player") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open player" }

    private fun playerShows() = rule.onAllNodes(hasContentDescription("Close player")).fetchSemanticsNodes().isNotEmpty()

    private fun startPlaying() {
        runBlocking { app.container.settingsRepository.setHasFinishedWelcome(true) }
        start()
        app.container.playerConnection.play(listOf(Song("a", "Golden Hour", listOf(ArtistRef("UCartist", "The Artist")))), 0)
        settle(2_000)
    }

    /** Moves a finger up by [share] of the way in small steps, holds still, and lets go. */
    private fun pullUp(share: Float) {
        val top = rule.onNode(miniPlayer).fetchSemanticsNode().positionInRoot.y
        rule.onNode(miniPlayer).performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(0f, -top * share / 20), 16) }
        }
        settle(100)
        assertTrue("the player shows while it is pulled", playerShows())
        rule.onNode(miniPlayer).performTouchInput {
            advanceEventTime(300)
            move()
            up()
        }
        settle(1_000)
    }

    @Test
    fun `a short pull goes back to the mini player, a long one opens the player`() {
        startPlaying()
        assertFalse("ready behind the scenes, but not there for screen readers", playerShows())
        val before = rule.onNode(miniPlayer).fetchSemanticsNode().boundsInRoot
        pullUp(0.3f)
        assertFalse(playerShows())
        assertEquals(before, rule.onNode(miniPlayer).fetchSemanticsNode().boundsInRoot)
        pullUp(0.8f)
        assertTrue(playerShows())
        back()
        assertFalse(playerShows())
    }
}
