package com.daveans.frequency

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.media3.session.MediaLibraryService
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.player.PlaybackService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

/** The first-time tour in the real app: who gets it, where it goes, and that it's remembered. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
open class AppTourTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    /** What each stop says, and its main button. */
    private val cards = listOf(
        "Welcome to Frequency" to "Show me",
        "Mixes for you" to "Next",
        "Find songs, albums" to "Next",
        "Your liked songs" to "Next",
        "Sign in to YouTube Music to sync" to "Next",
        "The song you play sits just above the tabs" to "Start listening",
    )

    private val app get() = ApplicationProvider.getApplicationContext<FrequencyApplication>()
    private lateinit var playback: ServiceController<PlaybackService>
    private lateinit var activity: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            println("UNCAUGHT ${System.nanoTime() / 1_000_000} on ${thread.name}: " + error.stackTraceToString())
            previous?.uncaughtException(thread, error)
        }
        goOffline()
        rule.mainClock.autoAdvance = false
        playback = Robolectric.buildService(PlaybackService::class.java).create()
        val binder = playback.get().onBind(Intent(MediaLibraryService.SERVICE_INTERFACE))
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app, PlaybackService::class.java), binder)
    }

    @After
    fun tearDown() {
        if (::activity.isInitialized) activity.close()
        playback.destroy()
        goOnline()
    }

    @Test
    fun `a new install gets the tour once, and screen readers read only its card`() {
        start()
        for ((card, button) in cards) {
            assertTrue("\"$card\" isn't on screen", isShown(card))
            assertFalse(isShown("For you") || isShown("Liked songs"))
            assertFalse(finished())
            press(button)
        }
        assertTrue(isShown("For you"))
        if (!finished()) {
            println("NOT FINISHED")
            Thread.getAllStackTraces().filterKeys { "Dispatcher" in it.name || "main" in it.name.lowercase() || "SDK" in it.name }
                .forEach { (t, st) -> println("${t.name} ${t.state}\n  " + st.take(25).joinToString("\n  ")) }
            Thread.sleep(2_000)
            println("LATER: ${finished()}")
        }
        assertTrue(finished())

        activity.close()
        start()
        assertFalse(isShown(cards.first().first))
        assertTrue(isShown("For you"))
    }

    @Test
    fun `each stop opens the tab it talks about`() {
        for ((stop, page) in listOf(1 to "For you", 2 to "Search", 3 to "Liked songs", 4 to "Liked songs", 5 to "For you")) {
            runBlocking { app.container.settingsRepository.setHasFinishedWelcome(false) }
            start()
            repeat(stop) { press(cards[it].second) }
            assertTrue(isShown(cards[stop].first))
            // Ending the tour uncovers the page it was on.
            press(if (stop == cards.lastIndex) cards[stop].second else "Skip")
            assertTrue("Stop ${stop + 1} isn't on the page with \"$page\"", isShown(page))
            activity.close()
        }
    }

    @Test
    fun `back goes to the stop before, and skip ends it for good`() {
        start()
        press("Show me")
        press("Next")
        back()
        assertTrue(isShown("Mixes for you"))
        press("Skip")
        assertFalse(isShown("Mixes for you"))
        assertTrue(isShown("For you"))
        assertTrue(finished())
    }

    @Test
    fun `an update doesn't bring it up, but Settings can`() {
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).apply {
            firstInstallTime = 1_000
            lastUpdateTime = 2_000
        }
        start()
        assertFalse(isShown("Welcome to Frequency"))
        // From Settings opened on Library, the way it's usually reached.
        rule.onNode(hasContentDescription("Library")).performSemanticsAction(SemanticsActions.OnClick)
        settle(1_000)
        rule.onNode(hasContentDescription("Account menu")).performSemanticsAction(SemanticsActions.OnClick)
        settle(1_000)
        press("Settings")
        // Not performScrollToNode: it waits for the clock, which only this test moves.
        rule.onNode(hasScrollToNodeAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 10_000f) }
        settle(1_000)
        press("Take the tour")
        assertTrue(isShown("Welcome to Frequency"))
        press("Show me")
        press("Next")
        press("Next")
        press("Skip")
        // Library itself, not the Settings page that was open on it.
        assertTrue(isShown("Liked songs"))
        assertFalse(isShown("Take the tour"))
    }

    private fun start() {
        activity = ActivityScenario.launch(MainActivity::class.java)
        settle(3_000)
    }

    private fun press(text: String) {
        // Through semantics: Robolectric doesn't send touches into sheets.
        rule.onAllNodesWithText(text).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle(1_000)
    }

    private fun back() {
        activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle(1_000)
    }

    private fun isShown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun finished() = runBlocking { app.container.settingsRepository.settings.first().hasFinishedWelcome }

    private fun settle(ms: Long) {
        // Real threads (the database, the settings file) and the app's clock both move on.
        repeat((ms / 50).toInt()) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeBy(50)
        }
    }

    /** Without a network, so the test doesn't depend on YouTube Music. */
    private val proxy = mapOf("https.proxyHost" to "127.0.0.1", "https.proxyPort" to "9")
    private val proxyBefore = proxy.keys.associateWith { System.getProperty(it) }

    private fun goOffline() = proxy.forEach { (key, value) -> System.setProperty(key, value) }

    private fun goOnline() = proxyBefore.forEach { (key, value) ->
        if (value == null) System.clearProperty(key) else System.setProperty(key, value)
    }
}

class AppTourAgain1Test : AppTourTest()

class AppTourAgain2Test : AppTourTest()
