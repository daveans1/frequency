package com.daveans.frequency.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.player.PlaybackError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** With an error card showing, the cover makes room instead of lying over the switch and the title. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w480dp-h1000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the cover stays between the switch and the title in any room`() {
        var width by mutableStateOf(320.dp)
        var room by mutableStateOf(400.dp)
        var aspect by mutableStateOf(1f)
        rule.setContent {
            // The cover's slot in the player: centred in the height that's left.
            Column(Modifier.width(width)) {
                Box(Modifier.testTag("switch").fillMaxWidth().height(50.dp))
                Box(Modifier.fillMaxWidth().height(room).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.widthIn(max = 420.dp).fitAspect(aspect).testTag("cover"))
                }
                Box(Modifier.testTag("title").size(50.dp))
            }
        }
        for (w in listOf(280.dp, 320.dp, 371.dp, 460.dp)) {
            for (r in listOf(24.dp, 60.dp, 140.dp, 282.dp, 344.dp, 460.dp)) {
                for (a in listOf(1f, 16f / 9f, 0.5f)) {
                    width = w
                    room = r
                    aspect = a
                    rule.waitForIdle()
                    val case = "width $w, room $r, shape $a"
                    val cover = rule.onNodeWithTag("cover").getUnclippedBoundsInRoot()
                    val switch = rule.onNodeWithTag("switch").getUnclippedBoundsInRoot()
                    val title = rule.onNodeWithTag("title").getUnclippedBoundsInRoot()
                    assertTrue("$case: $cover is under $switch", cover.top >= switch.bottom + 11.dp)
                    assertTrue("$case: $cover is above $title", cover.bottom <= title.top - 11.dp)
                    val expected = minOf(w, 420.dp, (r - 24.dp) * a)
                    assertClose("$case: width", expected, cover.width)
                    assertClose("$case: height", expected / a, cover.height)
                }
            }
        }
    }

    @Test
    fun `the offline card is low and its button is beside the words`() {
        var retried = 0
        showOfflineCard(fontScale = 1f) { retried++ }

        val card = rule.onNodeWithTag("card").getUnclippedBoundsInRoot()
        val words = rule.onNodeWithText("Resumes when", substring = true).getUnclippedBoundsInRoot()
        val button = rule.onNodeWithText("Try again").getUnclippedBoundsInRoot()
        assertTrue("$button is right of $words", button.left >= words.right)
        // On a 360 x 806 dp phone the cover keeps its full size with a card up to this high.
        assertTrue("card is ${card.height} high", card.height <= 110.dp)

        rule.onNodeWithText("Try again").performClick()
        assertEquals(1, retried)
    }

    @Test
    fun `with very large text the button goes under the words`() {
        showOfflineCard(fontScale = 2f) {}

        val words = rule.onNodeWithText("Resumes when", substring = true).getUnclippedBoundsInRoot()
        val button = rule.onNodeWithText("Try again").getUnclippedBoundsInRoot()
        assertTrue("$button is under $words", button.top >= words.bottom)
    }

    private fun showOfflineCard(fontScale: Float, onRetry: () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FrequencyTheme(darkTheme = true) {
                    Box(Modifier.width(320.dp).testTag("card")) {
                        ErrorCard(PlaybackError.Offline, onRetry = onRetry, onTryAnother = {}, onSkip = {})
                    }
                }
            }
        }
    }

    private fun assertClose(message: String, expected: Dp, actual: Dp) =
        assertEquals(message, expected.value, actual.value, 1f)
}
