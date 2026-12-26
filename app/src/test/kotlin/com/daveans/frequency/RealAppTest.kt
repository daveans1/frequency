package com.daveans.frequency

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.media3.session.MediaLibraryService
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.player.PlaybackService
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

/** The whole app, offline, with a clock that only the test moves. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
abstract class RealAppTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    protected val app get() = ApplicationProvider.getApplicationContext<FrequencyApplication>()
    private lateinit var playback: ServiceController<PlaybackService>
    protected lateinit var activity: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        goOffline()
        rule.mainClock.autoAdvance = false
        playback = Robolectric.buildService(PlaybackService::class.java).create()
        val binder = playback.get().onBind(Intent(MediaLibraryService.SERVICE_INTERFACE))
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app, PlaybackService::class.java), binder)
    }

    @After
    fun tearDown() {
        if (::activity.isInitialized) activity.close()
        // The app's background work would carry on into the next test, without its database.
        app.container.appScope.cancel()
        playback.destroy()
        // Left open, it is closed whenever memory is next cleaned up, which may be in a test that
        // uses Robolectric's other SQLite. That one takes its statements for its own and crashes.
        app.container.database.close()
        goOnline()
    }

    protected fun start() {
        activity = ActivityScenario.launch(MainActivity::class.java)
        settle(3_000)
    }

    protected fun press(text: String) {
        // Through semantics: Robolectric doesn't send touches into sheets.
        rule.onAllNodesWithText(text).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle(1_000)
    }

    protected fun pressLabelled(description: String) {
        rule.onAllNodes(hasContentDescription(description)).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle(1_000)
    }

    protected fun back() {
        activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle(1_000)
    }

    protected fun isShown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    protected fun settle(ms: Long) {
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
