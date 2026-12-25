package com.daveans.frequency

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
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
import com.daveans.frequency.feature.settings.AppUpdate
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
import org.robolectric.annotation.SQLiteMode

/** The real app screen, with the real playback service: pulling the mini player down shows Undo. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class MiniPlayerUndoTest {
    private val service = object : ExternalResource() {
        private var controller: org.robolectric.android.controller.ServiceController<PlaybackService>? = null

        override fun after() {
            controller?.destroy()
        }

        override fun before() {
            val app = ApplicationProvider.getApplicationContext<FrequencyApplication>()
            val playback = Robolectric.buildService(PlaybackService::class.java).create().also { controller = it }.get()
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
        println("TREE before:\n" + rule.onRoot().printToString())
        rule.onAllNodesWithText("Song 1").onFirst().performTouchInput {
            down(center)
            repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, 10f), 16) }
            up()
        }
        for (step in 1..6) {
            settle(if (step == 1) 100 else 300)
            println("MESSAGE step $step: " + rule.onAllNodesWithText("Undo").fetchSemanticsNodes().size)
        }
        println("STATE after swipe: ${connection.state.value.queue.size}")
        println("TREE after:\n" + rule.onRoot().printToString())
        assertTrue(connection.state.value.queue.isEmpty())
        rule.onNodeWithText("Undo").performClick()
        settle(1_000)
        assertEquals(songs.map { it.id }, connection.state.value.queue.map { it.id })
    }

    private val container get() = ApplicationProvider.getApplicationContext<FrequencyApplication>().container

    private fun swipe(steps: Int = 20, dy: Float = 10f, cancelled: Boolean = false) =
        rule.onAllNodesWithText("Song 1").onFirst().performTouchInput {
            down(center)
            repeat(steps) { moveBy(androidx.compose.ui.geometry.Offset(0f, dy), 16) }
            if (cancelled) cancel() else up()
        }

    private fun report(name: String) {
        val seen = StringBuilder()
        repeat(16) {
            settle(300)
            seen.append(if (rule.onAllNodesWithText("Undo").fetchSemanticsNodes().isEmpty()) '-' else 'U')
        }
        println("SCENARIO $name: undo each 300ms=$seen queue=${container.playerConnection.state.value.queue.size}")
    }

    private fun banner(n: Int) {
        val flow = UpdateManager::class.java.getDeclaredField("_announcements").apply { isAccessible = true }.get(container.updateManager)
        @Suppress("UNCHECKED_CAST")
        (flow as kotlinx.coroutines.flow.MutableSharedFlow<AppUpdate>).tryEmit(AppUpdate("0.2.$n", null, "https://example.com/a.apk", "https://example.com", 1L))
        settle(300)
    }

    @Test fun plain() { swipe(); report("plain") }

    @Test fun flick() { swipe(3, 70f); report("flick") }

    @Test fun cancelled() { swipe(cancelled = true); report("touch cancelled by the system") }

    @Test fun oneBanner() { banner(1); swipe(); report("update banner showing") }

    @Test fun twoBanners() { banner(1); banner(2); swipe(); report("two banners waiting") }

    @Test fun library() {
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Library")).performClick()
        settle(1_000)
        swipe()
        report("library tab")
    }

    @Test fun touchSoonAfter() {
        swipe()
        settle(900)
        rule.onNodeWithText("For you").performTouchInput { down(center); up() }
        report("touch elsewhere 0.9s later")
    }

    @Test fun oneSong() {
        container.playerConnection.play(songs.take(1)); settle(1_000)
        swipe()
        report("one song")
    }
}
