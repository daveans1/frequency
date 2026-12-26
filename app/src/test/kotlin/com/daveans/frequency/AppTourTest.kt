package com.daveans.frequency

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performSemanticsAction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** The first-time tour in the real app: who gets it, where it goes, and that it's remembered. */
class AppTourTest : RealAppTest() {
    /** What each stop says, and its main button. */
    private val cards = listOf(
        "Welcome to Frequency" to "Show me",
        "Mixes for you" to "Next",
        "Find songs, albums" to "Next",
        "Your liked songs" to "Next",
        "Sign in to YouTube Music to sync" to "Next",
        "The song you play sits just above the tabs" to "Start listening",
    )

    @Test
    fun `a new install gets the tour once, and screen readers read only its card`() {
        start()
        for ((card, button) in cards) {
            assertTrue("\"$card\" isn't on screen", isShown(card))
            assertFalse(isShown("For you") || isShown("Liked songs"))
            assertFalse(finished())
            press(button)
        }
        assertTrue(isShown("For you"))
        assertTrue(finishes())

        activity.close()
        start()
        assertFalse(isShown(cards.first().first))
        assertTrue(isShown("For you"))
    }

    @Test
    fun `each stop opens the tab it talks about`() {
        for ((stop, page) in listOf(1 to "For you", 2 to "Search", 3 to "Liked songs", 4 to "Liked songs", 5 to "For you")) {
            runBlocking { app.container.settingsRepository.setHasFinishedWelcome(false) }
            start()
            repeat(stop) { press(cards[it].second) }
            assertTrue(isShown(cards[stop].first))
            // Ending the tour uncovers the page it was on.
            press(if (stop == cards.lastIndex) cards[stop].second else "Skip")
            assertTrue("Stop ${stop + 1} isn't on the page with \"$page\"", isShown(page))
            activity.close()
        }
    }

    @Test
    fun `back goes to the stop before, and skip ends it for good`() {
        start()
        press("Show me")
        press("Next")
        back()
        assertTrue(isShown("Mixes for you"))
        press("Skip")
        assertFalse(isShown("Mixes for you"))
        assertTrue(isShown("For you"))
        assertTrue(finishes())
    }

    @Test
    fun `an update doesn't bring it up, but Settings can`() {
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).apply {
            firstInstallTime = 1_000
            lastUpdateTime = 2_000
        }
        start()
        assertFalse(isShown("Welcome to Frequency"))
        // From Settings opened on Library, the way it's usually reached.
        rule.onNode(hasContentDescription("Library")).performSemanticsAction(SemanticsActions.OnClick)
        settle(1_000)
        rule.onNode(hasContentDescription("Account menu")).performSemanticsAction(SemanticsActions.OnClick)
        settle(1_000)
        press("Settings")
        // Not performScrollToNode: it waits for the clock, which only this test moves.
        rule.onNode(hasScrollToNodeAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 10_000f) }
        settle(1_000)
        press("Take the tour")
        assertTrue(isShown("Welcome to Frequency"))
        press("Show me")
        press("Next")
        press("Next")
        press("Skip")
        // Library itself, not the Settings page that was open on it.
        assertTrue(isShown("Liked songs"))
        assertFalse(isShown("Take the tour"))
    }

    private fun finished() = runBlocking { app.container.settingsRepository.settings.first().hasFinishedWelcome }

    /**
     * Ending the tour is saved in the background, and only counts once the file is safely on disk.
     * While a build is writing to the same disk, that alone can take several seconds.
     */
    private fun finishes() = runBlocking {
        withTimeoutOrNull(60_000) { app.container.settingsRepository.settings.first { it.hasFinishedWelcome } } != null
    }
}
