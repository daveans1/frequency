package com.daveans.frequency.core.design.component

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The Undo messages, laid out the way the app uses them: one inside a bottom sheet (Up next's
 * Clear) and one on the main screen after a swipe (the mini player swiped away).
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MessagesTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `clear in a sheet shows Undo, and Undo runs`() {
        var undone = false
        var clicked = false
        var host: FrequencyMessages? = null
        rule.setContent {
            FrequencyTheme(darkTheme = false) {
                val messages = rememberFrequencyMessages()
                host = messages
                ModalBottomSheet(
                    onDismissRequest = {},
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                ) {
                    Box(Modifier.fillMaxHeight(0.85f).dismissMessageOnTapElsewhere(messages.hostState, messages.area)) {
                        Column(Modifier.padding(16.dp)) {
                            QuietButton("Clear", onClick = { clicked = true; messages.show("Cleared the queue", "Undo") { undone = true } })
                        }
                        FrequencySnackbarHost(messages.hostState, Modifier.align(Alignment.BottomCenter).padding(16.dp), area = messages.area)
                    }
                }
            }
        }
        rule.waitForIdle()
        // Time moves only when the test says so, so the 5-second Undo window can't run out unseen.
        rule.mainClock.autoAdvance = false
        // Robolectric doesn't route injected touches into dialog windows, so press through semantics.
        rule.onNodeWithText("Clear", useUnmergedTree = false).performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(1_000)
        println("clicked=$clicked current=${host?.hostState?.currentSnackbarData?.visuals?.message}")
        dumpTrees("after Clear")
        rule.onNodeWithText("Cleared the queue").assertIsDisplayed()
        rule.onNodeWithText("Undo").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(500)
        assertTrue(undone)
    }

    /** Prints every window's semantics tree with bounds, to see where a message ended up. */
    private fun dumpTrees(label: String) {
        val roots = rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
        println("== $label: ${roots.size} roots")
        for (i in roots.indices) {
            println(rule.onAllNodes(isRoot(), useUnmergedTree = true)[i].printToString(maxDepth = Int.MAX_VALUE))
        }
    }

    @Test
    fun `a swipe that clears shows Undo on the main screen`() {
        var undone = false
        rule.setContent {
            FrequencyTheme(darkTheme = false) {
                val messages = rememberFrequencyMessages()
                Box(Modifier.fillMaxSize().dismissMessageOnTapElsewhere(messages.hostState, messages.area)) {
                    Box(
                        Modifier
                            .testTag("mini")
                            .fillMaxWidth()
                            .height(64.dp)
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState {},
                                onDragStopped = {
                                    messages.show("Stopped and cleared the queue", "Undo") { undone = true }
                                },
                            ),
                    ) { Text("Mini player") }
                    FrequencySnackbarHost(messages.hostState, Modifier.align(Alignment.BottomCenter).padding(16.dp), area = messages.area)
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("mini").performTouchInput { swipeDown() }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Stopped and cleared the queue").assertIsDisplayed()
        rule.onNodeWithText("Undo").assertIsDisplayed().performClick()
        rule.mainClock.advanceTimeBy(500)
        assertTrue(undone)
    }
}
