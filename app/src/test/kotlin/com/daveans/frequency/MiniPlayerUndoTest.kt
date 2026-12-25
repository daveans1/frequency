package com.daveans.frequency

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.media3.session.MediaLibraryService
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.player.PlaybackService
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real app screen, with the real playback service: pulling the mini player down shows Undo. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiniPlayerUndoTest {
    private val service = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<FrequencyApplication>()
            val playback = Robolectric.buildService(PlaybackService::class.java).create().get()
            val binder = playback.onBind(Intent(MediaLibraryService.SERVICE_INTERFACE))
            shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app, PlaybackService::class.java), binder)
        }
    }
    private val rule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(service).around(rule)

    private val songs = (1..5).map { Song("song$it", "Song $it", listOf(ArtistRef(null, "Artist $it")), durationMs = 200_000) }

    private fun settle(ms: Long) {
        // Real threads (the database, the settings file) and the app's clock both move on.
        repeat((ms / 50).toInt().coerceAtLeast(1)) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeBy(50)
        }
    }

    private fun shot(name: String) {
        runCatching {
            val image = rule.onAllNodesWithTagRoot().captureToImage().asAndroidBitmap()
            File("build/shots").apply { mkdirs() }.resolve("$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.onFailure { println("SHOT $name failed: $it") }
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTagRoot() = onRoot()

    @Before
    fun play() {
        rule.mainClock.autoAdvance = false
        settle(3_000)
        val app = ApplicationProvider.getApplicationContext<FrequencyApplication>()
        app.container.playerConnection.play(songs)
        settle(3_000)
        println("STATE after play: ${app.container.playerConnection.state.value}")
    }

    @Test
    fun `pulling the mini player down shows Undo, and Undo brings the queue back`() {
        val app = ApplicationProvider.getApplicationContext<FrequencyApplication>()
        val connection = app.container.playerConnection
        shot("1-before")
        println("TREE before:\n" + rule.onRoot().printToString())
        rule.onAllNodesWithText("Song 1").onFirst().performTouchInput {
            down(center)
            repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, 10f), 16) }
            up()
        }
        for (step in 1..6) {
            settle(if (step == 1) 100 else 300)
            shot("2-after-$step")
            println("MESSAGE step $step: " + rule.onAllNodesWithText("Undo").fetchSemanticsNodes().size)
        }
        println("STATE after swipe: ${connection.state.value.queue.size}")
        println("TREE after:\n" + rule.onRoot().printToString())
        assertTrue(connection.state.value.queue.isEmpty())
        rule.onNodeWithText("Undo").performClick()
        settle(1_000)
        shot("3-undone")
        assertEquals(songs.map { it.id }, connection.state.value.queue.map { it.id })
    }
}
