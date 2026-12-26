package com.daveans.frequency.core.design.component

import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Sheets and menus: their rows bounce up into place one after another, and end exactly there. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BounceInTest {
    @get:Rule
    val rule = createComposeRule()

    private fun setRows(count: Int = 6, onClick: (Int) -> Unit = {}) {
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                BounceInColumn {
                    repeat(count) { NavigationRow("Row $it", { onClick(it) }, Modifier.height(56.dp).testTag("row$it")) }
                }
            }
        }
    }

    /** How far below its place row [index] is drawn. */
    private fun below(index: Int): Float {
        val bounds = rule.onNodeWithTag("row$index").getBoundsInRoot()
        return ((bounds.top + bounds.bottom) / 2 - (56 * index + 28).dp).value
    }

    @Test
    fun `rows rise one after another, go a touch past their place and settle there`() {
        rule.mainClock.autoAdvance = false
        setRows()
        val paths = List(6) { mutableListOf<Float>() }
        repeat(75) {
            rule.mainClock.advanceTimeByFrame()
            paths.forEachIndexed { index, path -> path += below(index) }
        }
        val firstThere = paths.map { path -> path.indexOfFirst { it <= 0.5f } }
        assertEquals("rows arrive in order: $firstThere", firstThere.drop(1).sorted(), firstThere.drop(1))
        assertTrue("$firstThere", firstThere[1] < firstThere[5])
        assertTrue("the heading glides: ${paths[0].min()}", paths[0].min() > -0.5f)
        paths.drop(1).forEach { assertTrue("a soft bounce: ${it.min()}", it.min() in -6f..-2f) }
        paths.forEach { assertEquals(0f, it.last(), 0.1f) }
    }

    @Test
    fun `a row can be tapped while it is still moving`() {
        var tapped = -1
        rule.mainClock.autoAdvance = false
        setRows { tapped = it }
        repeat(14) { rule.mainClock.advanceTimeByFrame() }
        assertTrue("still moving: ${below(3)}", below(3) > 1f)
        rule.onNodeWithTag("row3").performClick()
        rule.mainClock.advanceTimeBy(100)
        assertEquals(3, tapped)
    }

    @Test
    fun `a page's list bounces in once it is loaded, and not again on Back`() {
        var ready by mutableStateOf(false)
        var onPage by mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val pages = rememberSaveableStateHolder()
            FrequencyTheme(darkTheme = true) {
                if (onPage) pages.SaveableStateProvider("list") {
                    BounceInPage(ready) {
                        LazyColumn {
                            if (ready) items(6) { Box(Modifier.bounceIn(it).fillMaxWidth().height(56.dp).testTag("row$it")) }
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(2_000)
        ready = true
        Snapshot.sendApplyNotifications()
        repeat(8) { rule.mainClock.advanceTimeByFrame() }
        assertTrue("bounces in: ${below(3)}", below(3) > 1f)
        rule.mainClock.advanceTimeBy(1_500)
        assertEquals(0f, below(3), 0.1f)

        onPage = false
        Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("row3").assertDoesNotExist()
        onPage = true
        Snapshot.sendApplyNotifications()
        repeat(8) {
            rule.mainClock.advanceTimeByFrame()
            if (rule.onAllNodesWithTag("row3").fetchSemanticsNodes().isNotEmpty()) assertEquals(0f, below(3), 0.1f)
        }
        rule.onNodeWithTag("row3").assertIsDisplayed()
    }

    @Test
    fun `with Remove animations on, every row is in its place at once`() {
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        rule.mainClock.autoAdvance = false
        setRows()
        repeat(6) { assertEquals(0f, below(it), 0.1f) }
    }

    @Test
    fun `a menu keeps its items as wide as the widest, and shows them all`() {
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                Box {
                    FrequencyMenu(expanded = true, onDismissRequest = {}) {
                        DropdownMenuItem(text = { Text("Cut") }, onClick = {}, modifier = Modifier.testTag("short"))
                        DropdownMenuItem(text = { Text("A much longer line in this menu") }, onClick = {}, modifier = Modifier.testTag("long"))
                    }
                }
            }
        }
        rule.waitForIdle()
        val short = rule.onNodeWithTag("short").getBoundsInRoot()
        val long = rule.onNodeWithTag("long").getBoundsInRoot()
        assertEquals(long.right - long.left, short.right - short.left)
        assertEquals(short.bottom.value, long.top.value, 0.5f)
        rule.onNodeWithText("A much longer line in this menu").assertIsDisplayed()
    }

    @Test
    fun `the last row of a long menu is ready about as fast as that of a short one`() {
        assertTrue(bounceDelay(30) - bounceDelay(8) < 0.12f)
        assertEquals(0f, bounceAway(WAVE_S - bounceDelay(100)), 0.001f)
    }
}
