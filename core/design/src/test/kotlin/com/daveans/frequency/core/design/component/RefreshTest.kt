package com.daveans.frequency.core.design.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Pull to refresh on a list with a tab header (the logo lifts out under it, as on Home, Search
 * and Library) and on one without (the page moves, as on album, artist and playlist pages).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RefreshTest {
    @get:Rule
    val rule = createComposeRule()

    private fun setList(header: Boolean = false, onRefresh: () -> Unit) {
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                RefreshBox(refreshing = false, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                        item { if (header) TabHeader("Library") else BrandMark() }
                        items(40) { Text("Row $it", Modifier.height(48.dp)) }
                    }
                }
            }
        }
    }

    @Test
    fun `a long pull refreshes`() {
        var refreshes = 0
        setList { refreshes++ }
        rule.onNodeWithTag("list").performTouchInput { swipeDown(startY = top + 10f, endY = bottom - 10f) }
        rule.waitForIdle()
        assertEquals(1, refreshes)
    }

    @Test
    fun `a long pull under a tab header refreshes`() {
        var refreshes = 0
        setList(header = true) { refreshes++ }
        rule.onNodeWithTag("list").performTouchInput { swipeDown(startY = top + 10f, endY = bottom - 10f) }
        rule.waitForIdle()
        assertEquals(1, refreshes)
    }

    @Test
    fun `a short pull goes back without refreshing`() {
        var refreshes = 0
        setList { refreshes++ }
        rule.onNodeWithTag("list").performTouchInput { swipeDown(startY = top + 10f, endY = top + 60f) }
        rule.waitForIdle()
        assertEquals(0, refreshes)
    }
}
