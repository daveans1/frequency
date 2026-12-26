package com.daveans.frequency.feature.browse

import android.view.View
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** "Find in …" under a tall page header, on a phone whose keyboard covers where it starts. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h806dp-xhdpi")
class FindInListTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var view: View
    private var query by mutableStateOf("")
    private var finding by mutableStateOf(false)
    private val songs = List(60) { "Song number $it" }

    private fun show() {
        rule.setContent {
            view = LocalView.current
            FrequencyTheme(darkTheme = true) {
                val listState = rememberLazyListState()
                PageFrame(onBack = {}, ready = true, listState = listState) {
                    val shown = songs.filter { it.contains(query) }
                    // Without matches there is nothing to play, so the header loses its buttons.
                    item(key = "header") { Spacer(Modifier.fillMaxWidth().height(if (shown.isEmpty()) 400.dp else 460.dp)) }
                    item(key = FIND_KEY) {
                        FindInListRow(
                            listState = listState,
                            label = "Find in downloads",
                            query = query,
                            onQueryChange = { query = it },
                            finding = finding,
                            onFindingChange = { finding = it },
                        )
                    }
                    items(shown, key = { it }) { Text(it, Modifier.height(64.dp)) }
                    findSpace(finding, rows = shown.size)
                }
            }
        }
        rule.waitForIdle()
    }

    private fun keyboard(height: Dp) {
        rule.runOnUiThread {
            val px = with(rule.density) { height.roundToPx() }
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
                .setVisible(WindowInsetsCompat.Type.ime(), px > 0)
                .build()
            ViewCompat.dispatchApplyWindowInsets(view, insets)
        }
    }

    /** Taps "Find in downloads" and brings the keyboard up in [steps], once the field has asked for it. */
    private fun open(steps: Int) {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Find in downloads").performClick()
        // As on a phone, the keyboard only comes up because the field took focus.
        rule.mainClock.advanceTimeBy(32)
        field.assertIsFocused()
        for (step in 1..steps) {
            keyboard(KEYBOARD * (step / steps.toFloat()))
            rule.mainClock.advanceTimeByFrame()
        }
        rule.mainClock.autoAdvance = true
    }

    private val field get() = rule.onNode(hasSetTextAction())

    private fun assertFieldAtTop(whenever: String) {
        rule.waitForIdle()
        val bounds = field.getUnclippedBoundsInRoot()
        assertTrue("$whenever, the field is at ${bounds.top}", bounds.top >= 0.dp && bounds.top < 24.dp)
    }

    @Test
    fun `opening it moves the field to the top, clear of the keyboard`() {
        show()
        val start = rule.onNodeWithText("Find in downloads").getUnclippedBoundsInRoot()
        assertTrue("The keyboard wouldn't cover it at ${start.top}", start.bottom > SCREEN - KEYBOARD)
        open(steps = 1)
        assertFieldAtTop("With the keyboard open")
        field.assertIsFocused()
        rule.onNodeWithText(songs[0]).assertIsDisplayed()
    }

    @Test
    fun `a keyboard that slides up during the move doesn't stop it`() {
        show()
        open(steps = 5)
        assertFieldAtTop("After the keyboard came up")
    }

    @Test
    fun `it stays there while typing narrows the list, and with the keyboard put away`() {
        show()
        open(steps = 1)
        for (text in listOf("Song", "number 5", "number 59", "nothing like it", "")) {
            field.performTextReplacement(text)
            assertFieldAtTop("Finding \"$text\"")
        }
        field.performTextReplacement("number 59")
        keyboard(0.dp)
        assertFieldAtTop("With the keyboard away")
    }

    private companion object {
        val SCREEN = 806.dp
        val KEYBOARD = 295.dp
    }
}
