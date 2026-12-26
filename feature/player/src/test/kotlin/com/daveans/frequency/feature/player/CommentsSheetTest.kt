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
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.Comment
import com.daveans.frequency.core.model.CommentActions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
    fun `it opens at half the screen with the comment box in view`() {
        show()
        val screen = 806.dp
        val chip = rule.onNodeWithText("Top").getUnclippedBoundsInRoot()
        val field = rule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        assertTrue("The chips are at $chip", chip.top > screen * 0.48f && chip.top < screen * 0.56f)
        assertTrue("The composer is at $field", field.top > screen * 0.9f && field.bottom < screen)
    }

    @Test
    fun `scrolling up opens it fully before the comments move`() {
        show()
        scrollUp()
        val chip = rule.onNodeWithText("Top").getUnclippedBoundsInRoot()
        assertTrue("The chips are at $chip", chip.top < 60.dp)
        rule.onNode(hasSetTextAction()).assertIsDisplayed()
        assertEquals(0, list.firstVisibleItemIndex)
    }

    @Test
    fun `one slim line above the comments and one below`() {
        show()
        scrollUp()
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
        scrollUp()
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
    fun `an open thread is closed from its comment or its end`() {
        opened = RepliesState(replies, "more", loading = false)
        show()
        scrollUp()
        rule.onNodeWithText("Show more replies").assertExists()
        rule.onAllNodesWithText("Hide replies").assertCountEquals(2)[0].performClick()
        assertEquals("0", hidden)
    }

    @Test
    fun `the name a reply answers stands out`() {
        val text = replyText(" @asgoredreemur7935  what I mean", Color.Red)
        assertEquals("@asgoredreemur7935 what I mean", text.text)
        assertEquals("@asgoredreemur7935".length, text.spanStyles.single().end)
        assertEquals("Mail me @ home", replyText("Mail me @ home", Color.Red).text)
    }

    /** A slow drag up on the first comment, just long enough to open the sheet. */
    private fun scrollUp() {
        rule.onNodeWithText("Comment number 0", substring = true).performTouchInput {
            swipe(center, center.copy(y = center.y - 330.dp.toPx()), durationMillis = 600)
        }
        rule.waitForIdle()
    }

    private fun show() {
        rule.setContent { FrequencyTheme(darkTheme = true) { CommentsFrame(onDismiss = {}) { below -> Page(below) } } }
        rule.waitForIdle()
    }

    @Composable
    private fun Page(below: () -> Int) {
        view = LocalView.current
        var draft by remember { mutableStateOf("") }
        var on by remember { mutableStateOf(false) }
        val focus = remember { FocusRequester() }
        CommentsPage(
            listState = list,
            below = below,
            topBar = { CommentsTopBar(CommentsOrder.Top, "3,308") {} },
            bottomBar = {
                Composer(
                    draft, { draft = it }, replyingTo = null, onCancelReply = {}, momentOn = on, showMoment = true,
                    onMomentToggle = { on = !on }, momentLabel = "0:31", handle = "@amthe14u", available = true,
                    loaded = true, sending = false, focus = focus, onSend = {},
                )
            },
        ) {
            comments(CommentsUiState(comments = sample, replies = opened?.let { mapOf("0" to it) }.orEmpty()), canSeek = true, callbacks = callbacks)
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

    private val replies = listOf(
        "Can't mix be mixing with the wicked",
        "What you need is Jesus",
        " @listener1  what I mean is that some replies answer another reply, and go on for longer than the rest",
    ).mapIndexed { i, text ->
        Comment(
            id = "r$i", authorName = "@replier$i", authorChannelId = null, authorAvatarUrl = null, text = text,
            publishedText = "2 years ago", likeCountText = "73", replyCount = 0, actions = CommentActions(like = "l"),
        )
    }
    private var opened: RepliesState? = null
    private var hidden: String? = null

    private val callbacks = CommentCallbacks({}, {}, { hidden = it.id }, {}, {}, {}, {}, { _, _ -> }, {}, canAct = false)

    private fun picture(): Bitmap {
        lateinit var bitmap: Bitmap
        rule.runOnIdle {
            val root = view.rootView
            bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
        }
        return bitmap
    }

    @Test
    fun `render for a look`() {
        opened = RepliesState(replies, "more", loading = false)
        show()
        save("half")
        scrollUp()
        save("full")
    }

    private fun save(name: String) {
        rule.waitForIdle()
        java.io.File("build/renders").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            picture().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
