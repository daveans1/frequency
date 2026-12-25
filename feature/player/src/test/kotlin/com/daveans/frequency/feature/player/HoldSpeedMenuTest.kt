package com.daveans.frequency.feature.player

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The speeds open right below "Speed while held", between it and the next line of the menu. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HoldSpeedMenuTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `speeds open right below their line`() {
        var picked = 0f
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                Column {
                    HoldSpeedItem(VideoOptions(holdSpeed = 2f, onHoldSpeedChange = { picked = it }), onDismiss = {})
                    Text("Next line")
                }
            }
        }
        rule.onAllNodesWithText("1.5×").assertCountEquals(0)

        rule.onNodeWithText("Speed while held", substring = true).performClick()

        val line = rule.onNodeWithText("Speed while held", substring = true).getUnclippedBoundsInRoot()
        val first = rule.onNodeWithText("1.5×").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithText("3×").getUnclippedBoundsInRoot()
        val next = rule.onNodeWithText("Next line").getUnclippedBoundsInRoot()
        assertTrue("$first starts at $line's bottom", first.top >= line.bottom - 1.dp && first.top <= line.bottom + 1.dp)
        assertTrue("$last is above $next", last.bottom <= next.top + 1.dp)

        rule.onNodeWithText("3×").performClick()
        assertEquals(3f, picked)
    }
}
