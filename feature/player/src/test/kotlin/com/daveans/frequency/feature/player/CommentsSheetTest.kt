package com.daveans.frequency.feature.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.Comment
import com.daveans.frequency.core.model.CommentActions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The comments sheet leaves the screen to the comments, which scroll behind its two slim bars. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h806dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CommentsSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val list = LazyListState()
    private lateinit var view: View

    @Test
    fun `one slim line above the comments and one below`() {
        show()
        val screen = 806.dp
        val chip = rule.onNodeWithText("Top").getUnclippedBoundsInRoot()
        val field = rule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        val first = rule.onNodeWithText("Comment number 0", substring = true).getUnclippedBoundsInRoot()
        assertTrue("Comments start at ${first.top}", first.top < screen * 0.16f)
        assertTrue("The composer starts at ${field.top}", field.top > screen * 0.9f)
        assertTrue("The chips are at $chip", chip.bottom <= first.top)
        rule.onNodeWithContentDescription("Comments, 3,308").assertIsDisplayed()
    }

    @Test
    fun `comments show faintly behind the bars`() {
        show()
        rule.runOnIdle { runBlocking { list.scrollToItem(3, 60) } }
        rule.waitForIdle()
        val drawn = picture()
        // The gap between the last chip's row and the sheet's top edge, left of the first chip:
        // plain sheet colour if the bar were solid, a trace of the avatar when see-through.
        val column = (20 until 60).flatMap { x -> (30 until 150).map { y -> drawn.getPixel(x, y) } }.toSet()
        assertTrue("Nothing shows through the top bar", column.size > 3)
    }

    @Test
    fun `who it posts as shows once writing starts`() {
        show()
        rule.onAllNodesWithText("Posts publicly", substring = true).assertCountEquals(0)
        rule.onNode(hasSetTextAction()).performTextInput("So good")
        rule.onNodeWithText("Posts publicly on YouTube as @amthe14u").assertIsDisplayed()
    }

    @Test
    fun `the time toggle sits in the comment box`() {
        show()
        rule.onNode(isToggleable()).assertIsOff().performClick()
        rule.onNode(isToggleable()).assertIsOn()
    }

    @Test
    fun `render for a look`() {
        var dark by mutableStateOf(true)
        show { dark }
        save("dark-top")
        rule.runOnIdle { runBlocking { list.scrollToItem(3, 60) } }
        save("dark-scrolled")
        rule.onNode(isToggleable()).performClick()
        rule.onNode(hasSetTextAction()).performTextInput("This part gets me every single time")
        dark = false
        save("light-writing")
    }

    private fun show(dark: () -> Boolean = { true }) {
        rule.setContent { FrequencyTheme(darkTheme = dark()) { CommentsFrame(onDismiss = {}) { Page() } } }
        rule.waitForIdle()
    }

    @Composable
    private fun Page() {
        view = LocalView.current
        var draft by remember { mutableStateOf("") }
        var on by remember { mutableStateOf(false) }
        val focus = remember { FocusRequester() }
        CommentsPage(
            listState = list,
            topBar = { CommentsTopBar(CommentsOrder.Top, "3,308") {} },
            bottomBar = {
                Composer(
                    draft, { draft = it }, replyingTo = null, onCancelReply = {}, momentOn = on, showMoment = true,
                    onMomentToggle = { on = !on }, momentLabel = "0:31", handle = "@amthe14u", available = true,
                    loaded = true, sending = false, focus = focus, onSend = {},
                )
            },
        ) {
            comments(CommentsUiState(comments = sample), canSeek = true, callbacks = callbacks)
        }
    }

    private val sample = List(12) { i ->
        Comment(
            id = "$i", authorName = "@listener$i", authorChannelId = null, authorAvatarUrl = null,
            text = "Comment number $i, with a few more words so that some of them take up two whole lines".take(if (i % 2 == 0) 90 else 30),
            publishedText = "1 month ago", likeCountText = "822", replyCount = 61, repliesToken = "t",
            actions = CommentActions(like = "l"),
        )
    }

    private val callbacks = CommentCallbacks({}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, canAct = false)

    private fun picture(): Bitmap {
        lateinit var bitmap: Bitmap
        rule.runOnIdle {
            val root = view.rootView
            bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
        }
        return bitmap
    }

    private fun save(name: String) {
        rule.waitForIdle()
        java.io.File("build/renders").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            picture().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
