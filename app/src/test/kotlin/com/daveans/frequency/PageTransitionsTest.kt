package com.daveans.frequency

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.component.LocalPageOpenings
import com.daveans.frequency.core.design.component.OpeningPage
import com.daveans.frequency.core.design.component.PageOpenings
import com.daveans.frequency.core.design.component.pageHasOpened
import com.daveans.frequency.core.design.component.rememberPageSource
import com.daveans.frequency.core.design.theme.FrequencyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Pages growing out of what was tapped, in a real NavHost. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h800dp-xhdpi")
class PageTransitionsTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var nav: NavHostController

    private fun show() {
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                nav = rememberNavController()
                val openings = remember { PageOpenings() }
                val transitions = remember { PageTransitions(openings, SHIFT) }
                fun go(route: String) {
                    val from = nav.currentBackStackEntry?.id
                    nav.navigate(route)
                    openings.opened(nav.currentBackStackEntry!!.id, from)
                }
                CompositionLocalProvider(LocalPageOpenings provides openings) {
                    NavHost(
                        nav,
                        startDestination = "home",
                        enterTransition = { transitions.enter(this) },
                        exitTransition = { transitions.exit(this) },
                        popEnterTransition = { transitions.popEnter(this) },
                        popExitTransition = { transitions.popExit(this) },
                    ) {
                        for ((route, next) in listOf("home" to "album", "album" to "artist", "artist" to null)) {
                            composable(route) { entry ->
                                OpeningPage(entry.id) {
                                    Column(Modifier.fillMaxSize().testTag(route)) {
                                        Text("On $route")
                                        if (pageHasOpened()) Text("Songs of $route")
                                        if (next != null) {
                                            val source = rememberPageSource(20.dp)
                                            Box(Modifier.padding(start = 40.dp, top = 300.dp).size(100.dp).then(source.modifier).testTag("card to $next"))
                                            Text("Tap $next", Modifier.clickable(onClick = source.opening { go(next) }))
                                            Text("Menu $next", Modifier.clickable { go(next) })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    /** Where it's drawn, scaled as it is. */
    private fun bounds(tag: String): DpRect = with(rule.density) {
        val at = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        DpRect(at.left.toDp(), at.top.toDp(), at.right.toDp(), at.bottom.toDp())
    }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        frames(2)
    }

    private fun back() {
        rule.runOnUiThread { nav.popBackStack() }
        frames(2)
    }

    private fun frames(count: Int) = repeat(count) { rule.mainClock.advanceTimeByFrame() }

    private fun settle() = rule.mainClock.advanceTimeBy(1_000)

    private fun assertWholeScreen(tag: String) {
        val at = bounds(tag)
        assertEquals("$tag is at $at", 0f, at.left.value, 0.5f)
        assertEquals("$tag is at $at", 400f, at.width.value, 0.5f)
    }

    @Test
    fun `a tapped card grows into its page, and back shrinks the page into it`() {
        show()
        val card = bounds("card to album")
        tap("Tap album")
        val start = bounds("album")
        assertTrue("It starts at $start, not on $card", start.left > card.left - 12.dp && start.width < card.width + 40.dp)
        // The page underneath stays until the new one covers it.
        rule.onNodeWithTag("home").assertExists()
        settle()
        assertWholeScreen("album")
        rule.onNodeWithTag("home").assertDoesNotExist()

        back()
        rule.onNodeWithTag("home").assertExists()
        var narrowest = 400.dp
        while (rule.onAllNodesWithText("On album").fetchSemanticsNodes().isNotEmpty()) {
            narrowest = minOf(narrowest, bounds("album").width)
            frames(1)
        }
        assertTrue("It left $narrowest wide", narrowest < card.width + 10.dp)
        settle()
        assertWholeScreen("home")
        rule.onNodeWithText("On home").assertIsDisplayed()
    }

    @Test
    fun `what is slow to build waits until the page is open, and stays while it closes`() {
        show()
        tap("Tap album")
        repeat(15) {
            rule.onNodeWithText("Songs of album").assertDoesNotExist()
            frames(1)
        }
        settle()
        rule.onNodeWithText("Songs of album").assertIsDisplayed()
        tap("Tap artist")
        settle()
        back()
        rule.onNodeWithText("Songs of album").assertExists()
        settle()
        back()
        frames(4)
        rule.onNodeWithText("Songs of album").assertExists()
        // Nothing grows here, so there is nothing to wait for.
        settle()
        tap("Menu album")
        rule.onNodeWithText("Songs of album").assertExists()
    }

    @Test
    fun `a page opened from a menu slides instead`() {
        show()
        tap("Menu album")
        val start = bounds("album")
        assertEquals("$start", 400f, start.width.value, 0.5f)
        assertTrue("$start", start.left > 0.dp && start.left <= (SHIFT / 2).dp)
        settle()
        assertWholeScreen("album")
        back()
        frames(4)
        assertEquals(400f, bounds("album").width.value, 0.5f)
    }

    @Test
    fun `only the page on top grows or shrinks`() {
        show()
        tap("Tap album")
        settle()
        tap("Tap artist")
        frames(5)
        // Underneath, the album page only steps back a little.
        assertTrue("${bounds("album")}", bounds("album").width > 380.dp)
        settle()
        assertWholeScreen("artist")
        back()
        frames(5)
        assertTrue("${bounds("artist")}", bounds("artist").width < 400.dp)
        assertTrue("${bounds("album")}", bounds("album").width > 380.dp)
        settle()
        assertWholeScreen("album")
        // The album page still knows where it came from.
        back()
        frames(8)
        assertTrue("${bounds("album")}", bounds("album").width < 390.dp)
        settle()
        assertWholeScreen("home")
    }

    @Test
    fun `back in the middle of opening goes straight back`() {
        show()
        tap("Tap album")
        frames(4)
        back()
        settle()
        assertWholeScreen("home")
        rule.onNodeWithTag("album").assertDoesNotExist()
    }

    private companion object {
        const val SHIFT = 48
    }
}
