package com.daveans.frequency.core.design.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The tour's card and light, over a page with an account photo at the top and a tab at the bottom. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-xhdpi")
class TourTest {
    @get:Rule
    val rule = createComposeRule()

    private var step by mutableIntStateOf(0)
    private var showAccount by mutableStateOf(true)
    private var skipped = false
    private var pagePresses = 0

    private val stops = listOf(
        TourStop("Welcome", "A quick look around.", "Show me"),
        TourStop("Search", "Find songs.", "Next", TourAnchor.Search),
        TourStop("Your account", "Sign in here.", "Next", TourAnchor.Account),
        TourStop("Now playing", "Tap to open.", "Done", TourAnchor.MiniPlayer),
    )

    private fun show(fontScale: Float = 1f) {
        rule.setContent {
            val anchors = remember { TourAnchors() }
            CompositionLocalProvider(
                LocalTourAnchors provides anchors,
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
            ) {
                FrequencyTheme(darkTheme = false) {
                    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { pagePresses++ } }) {
                        if (showAccount) {
                            Box(Modifier.align(Alignment.TopEnd).padding(16.dp).testTag("account").then(tourAnchor(TourAnchor.Account)).size(34.dp))
                        }
                        Box(
                            Modifier.align(Alignment.BottomCenter).padding(30.dp).testTag("search").then(tourAnchor(TourAnchor.Search))
                                .size(26.dp).clickable { pagePresses++ },
                        )
                        Text("Page")
                    }
                    TourOverlay(stops, step, anchors, onNext = { step++ }, onSkip = { skipped = true })
                }
            }
        }
        rule.waitForIdle()
    }

    private fun go(to: Int) {
        step = to
        rule.waitForIdle()
    }

    @Test
    fun `without anything to point at, the card is in the middle`() {
        show()
        val title = rule.onNodeWithText("Welcome").getUnclippedBoundsInRoot()
        val button = rule.onNodeWithText("Show me").getUnclippedBoundsInRoot()
        assertTrue("Above the middle: $title", title.top < 360.dp)
        assertTrue("Below the middle: $button", button.bottom > 360.dp)
    }

    @Test
    fun `the card sits beside what it explains and never over it`() {
        show()
        go(1)
        val search = rule.onNodeWithTag("search").getUnclippedBoundsInRoot()
        val next = rule.onNodeWithText("Next").getUnclippedBoundsInRoot()
        assertTrue("Card ends at ${next.bottom}, the tab starts at ${search.top}", next.bottom < search.top)
        assertTrue("The card is far from the tab: ${next.bottom}", next.bottom > 500.dp)
        go(2)
        val account = rule.onNodeWithTag("account").getUnclippedBoundsInRoot()
        val title = rule.onNodeWithText("Your account").getUnclippedBoundsInRoot()
        assertTrue("Card starts at ${title.top}, the photo ends at ${account.bottom}", title.top > account.bottom)
        assertTrue("The card is far from the photo: ${title.top}", title.top < 200.dp)
    }

    @Test
    @Config(qualifiers = "w806dp-h360dp-land-xhdpi")
    fun `on a phone held sideways the card goes next to a small thing, level with it`() {
        show()
        go(1)
        val search = rule.onNodeWithTag("search").getUnclippedBoundsInRoot()
        val text = rule.onNodeWithText("Find songs.").getUnclippedBoundsInRoot()
        val next = rule.onNodeWithText("Next").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$text is over $search", text.left > search.right || next.right < search.left)
        assertTrue("The card ends at ${next.bottom}, off the screen", next.bottom <= 360.dp)
        go(2)
        val account = rule.onNodeWithTag("account").getUnclippedBoundsInRoot()
        val signIn = rule.onNodeWithText("Next").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$signIn is over $account", signIn.right < account.left)
    }

    @Test
    fun `a stop whose thing isn't on screen still shows its card`() {
        showAccount = false
        show()
        go(2)
        rule.onNodeWithText("Sign in here.").assertIsDisplayed()
        go(3)
        rule.onNodeWithText("Tap to open.").assertIsDisplayed()
    }

    @Test
    fun `the button and the lit thing move on, and the page underneath doesn't react`() {
        show()
        rule.onNodeWithText("Show me").performClick()
        rule.waitForIdle()
        assertEquals(1, step)
        // A press on the dimmed page does nothing.
        rule.onRoot().performTouchInput { click(Offset(width / 2f, height / 4f)) }
        rule.waitForIdle()
        assertEquals(1, step)
        // A press on the lit tab moves on, without pressing the tab itself.
        val lit = rule.onNodeWithTag("search").getUnclippedBoundsInRoot()
        rule.onRoot().performTouchInput { click(Offset(((lit.left + lit.right) / 2).toPx(), ((lit.top + lit.bottom) / 2).toPx())) }
        rule.waitForIdle()
        assertEquals(2, step)
        assertEquals(0, pagePresses)
    }

    @Test
    fun `skip is there until the last stop, and each stop says how far along it is`() {
        show()
        rule.onNodeWithContentDescription("Step 1 of 4").assertIsDisplayed()
        rule.onNodeWithText("Skip").performClick()
        assertTrue(skipped)
        go(3)
        rule.onNodeWithContentDescription("Step 4 of 4").assertIsDisplayed()
        rule.onAllNodesWithText("Skip").assertCountEquals(0)
    }

    @Test
    fun `with very large text every stop's button can be reached`() {
        show(fontScale = 2f)
        for (i in stops.indices) {
            go(i)
            rule.onNodeWithText(stops[i].next).performScrollTo().assertIsDisplayed()
        }
    }

    private fun TouchInjectionScope.click(at: Offset) {
        down(at)
        up()
    }
}
