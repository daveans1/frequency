package com.daveans.frequency.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.LocalNotInterested
import com.daveans.frequency.core.design.music.MusicActions
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.HomePage
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.Playlist
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h806dp-xhdpi")
class HomePageTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun song(id: String) = Song(id, id, listOf(ArtistRef(null, "Artist of $id")))
    private fun songs(vararg ids: String) = ids.map { SongItem(song(it)) }

    private val mix = PlaylistItem(Playlist("mix", "Archive Mix"), author = "Akon, Usher")
    private val relax = HomeCategory.Mood("Relax", "relax")
    private val page = HomePage(
        chips = emptyList(),
        shelves = listOf(
            Shelf("Quick picks", songs("Water", "Essence", "Soweto", "Ye", "Rush")),
            Shelf("Trending", songs("Zaza", "Goodsin", "Mood", "Dance")),
        ),
        continuation = null,
    )
    private var state by mutableStateOf(
        HomeUiState(feed = HomeFeed.Loaded(page, settled = 2), moods = listOf(relax), featured = mix, canSwapFeatured = true),
    )
    private var recent by mutableStateOf(listOf(song("Bulletproof")))
    private var personal by mutableStateOf<PersonalShelves?>(PersonalShelves())
    private var hidden by mutableStateOf(NotInterested())
    private val calls = mutableListOf<String>()

    private fun show() {
        val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(MusicActions::class.java)) { self, method, args ->
            when (method.name) {
                "equals" -> self === args[0]
                "hashCode" -> 0
                "play" -> { calls += "play ${(args[0] as List<*>).map { (it as Song).id }} from ${args[1]}"; null }
                "openPlaylist", "playPlaylist" -> { calls += "${method.name} ${args[0]}"; null }
                else -> null
            }
        } as MusicActions
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                CompositionLocalProvider(LocalMusicActions provides actions, LocalNotInterested provides hidden) {
                    HomePage(
                        state = state,
                        recent = recent,
                        personal = personal,
                        onSelect = { state = state.copy(category = it) },
                        onSwapFeatured = { calls += "another" },
                        onRefresh = {},
                        onRetry = { calls += "retry" },
                        onLoadMore = {},
                        onOpenAccount = {},
                        onFindMusic = {},
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun scrollTo(text: String) = rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))

    @Test
    fun `the card plays, opens and swaps its mix`() {
        show()
        rule.onNodeWithContentDescription("Play Archive Mix").performClick()
        rule.onNodeWithContentDescription("Pick another").performClick()
        rule.onNodeWithText("Archive Mix").performClick()
        assertEquals(listOf("playPlaylist mix", "another", "openPlaylist mix"), calls)
    }

    @Test
    fun `a card with nothing else to pick has no button for it`() {
        state = state.copy(canSwapFeatured = false)
        show()
        rule.onNodeWithContentDescription("Pick another").assertDoesNotExist()
    }

    @Test
    fun `a song plays with the rest of its section`() {
        show()
        rule.onNodeWithText("Essence").performClick()
        assertEquals(listOf("play [Water, Essence, Soweto, Ye, Rush] from 1"), calls)
    }

    @Test
    fun `a mood shows only its own music`() {
        show()
        rule.onNodeWithText("Jump back in").assertExists()
        rule.onNodeWithText("Relax").performClick()
        rule.onNodeWithText("Relax").assertIsSelected()
        rule.onNodeWithText("Jump back in").assertDoesNotExist()
        rule.onNodeWithText("Quick picks").assertExists()
    }

    @Test
    fun `songs marked not interested leave at once`() {
        show()
        rule.runOnUiThread { hidden = NotInterested() + SongItem(song("Essence")) + SongItem(song("Bulletproof")) }
        rule.onNodeWithText("Essence").assertDoesNotExist()
        rule.onNodeWithText("Jump back in").assertDoesNotExist()
        rule.onNodeWithText("Soweto").assertExists()
    }

    @Test
    fun `sections wait for the phone's own before they show`() {
        personal = null
        show()
        rule.onNodeWithText("Quick picks").assertExists()
        assertTrue(runCatching { scrollTo("Trending") }.isFailure)
        rule.runOnUiThread { personal = PersonalShelves() }
        scrollTo("Trending")
        rule.onNodeWithText("Trending").assertExists()
    }

    @Test
    fun `without a connection the last songs stay, with a way to try again`() {
        state = state.copy(feed = HomeFeed.Failed, featured = null)
        show()
        rule.onNodeWithText("Bulletproof").assertExists()
        rule.onNodeWithText("Try again").performClick()
        assertEquals(listOf("retry"), calls)
    }
}
