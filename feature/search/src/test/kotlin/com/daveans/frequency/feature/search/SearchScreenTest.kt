package com.daveans.frequency.feature.search

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.LocalNotInterested
import com.daveans.frequency.core.design.music.MusicActions
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.Chart
import com.daveans.frequency.core.innertube.MoodCategory
import com.daveans.frequency.core.innertube.MoodSection
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h806dp-xhdpi")
class SearchScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val genres = listOf(
        "African", "Arabic", "Blues", "Bollywood & Indian", "Brazilian", "Christian & Gospel", "Classical",
        "Country & Americana", "Dance & Electronic", "Decades", "Family", "Folk & Acoustic", "Hip-Hop",
        "Indie & Alternative", "J-Pop", "Jazz", "K-Pop", "Latin", "Metal", "Pop", "R&B & Soul", "Rock",
    )
    private var state by mutableStateOf(
        SearchUiState(
            recentSearches = listOf("burna boy", "last last"),
            moods = Moods.Loaded(listOf(section("Moods & moments", listOf("Chill", "Commute", "Sad")), section("Genres", genres))),
            trending = Trending.Unavailable,
        ),
    )

    private var hidden by mutableStateOf(NotInterested())

    private fun section(title: String, names: List<String>) =
        MoodSection(title, names.map { MoodCategory(it, color = null, browseId = "mood", params = it) })

    private fun show() {
        val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(MusicActions::class.java)) { self, method, args ->
            if (method.name == "equals") self === args[0] else null
        } as MusicActions
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                CompositionLocalProvider(LocalMusicActions provides actions, LocalNotInterested provides hidden) {
                    SearchScreen(
                        state = state,
                        onQueryChange = { state = state.copy(query = it, submittedQuery = null) },
                        onSubmit = { state = state.copy(query = it, submittedQuery = it) },
                        onFilter = {},
                        onRetry = {},
                        onRetryMoods = {},
                        onRemoveRecent = { gone -> state = state.copy(recentSearches = state.recentSearches - gone) },
                        onClearRecent = { state = state.copy(recentSearches = emptyList()) },
                        onOpenAccount = {},
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private val field get() = rule.onNode(hasSetTextAction())
    private fun scrollTo(text: String) = rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun `recent searches only show once the search bar is tapped`() {
        show()
        rule.onNodeWithText("burna boy").assertDoesNotExist()
        rule.onNodeWithText("Moods & moments").assertIsDisplayed()

        field.performClick()
        rule.onNodeWithText("burna boy").assertIsDisplayed()
        rule.onNodeWithText("Moods & moments").assertDoesNotExist()

        back()
        rule.onNodeWithText("burna boy").assertDoesNotExist()
        rule.onNodeWithText("Moods & moments").assertIsDisplayed()
        assertFalse(rule.activity.isFinishing)
    }

    @Test
    fun `a recent search runs, and clearing it goes back to browsing`() {
        show()
        field.performClick()
        rule.onNodeWithText("burna boy").performClick()
        assertEquals("burna boy", state.submittedQuery)
        field.assertIsNotFocused()

        rule.runOnUiThread { state = state.copy(query = "", submittedQuery = null) }
        rule.onNodeWithText("Moods & moments").assertIsDisplayed()
    }

    @Test
    fun `without recent searches, the page stays when the bar is tapped`() {
        state = state.copy(recentSearches = emptyList())
        show()
        field.performClick()
        rule.onNodeWithText("Moods & moments").assertIsDisplayed()
        rule.onNodeWithText("Recent searches").assertDoesNotExist()
    }

    @Test
    fun `trending leaves out songs marked not interested and keeps the others' places`() {
        val songs = listOf("Water", "Essence", "Calm Down").map { Song(it, it, listOf(ArtistRef(null, "Artist of $it"))) }
        state = state.copy(trending = Trending.Loaded(Chart("PL1", "Trending 20 Ghana", songs)))
        show()
        rule.onNodeWithText("Water").assertExists()

        rule.runOnUiThread { hidden = NotInterested() + SongItem(songs[0]) }
        rule.onNodeWithText("Water").assertDoesNotExist()
        rule.onNodeWithText("Essence").assert(hasStateDescription("Number 2"))

        rule.runOnUiThread { hidden = songs.fold(hidden) { marked, song -> marked + SongItem(song) } }
        rule.onNodeWithText("Trending 20 Ghana").assertDoesNotExist()
    }

    @Test
    fun `a long section shows a few until asked for all, and folds back to its title`() {
        show()
        scrollTo("Show all 22")
        rule.onNodeWithText("Pop").assertExists()
        rule.onNodeWithText("Jazz").assertDoesNotExist()

        rule.onNodeWithText("Show all 22").performClick()
        scrollTo("Show less")
        rule.onNodeWithText("Metal").assertExists()

        rule.onNodeWithText("Show less").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Genres").assertIsDisplayed()
        rule.onNodeWithText("Show all 22").assertExists()
        rule.onNodeWithText("Metal").assertDoesNotExist()
    }

    @Test
    fun `a short section has nothing to open`() {
        show()
        rule.onNodeWithText("Sad").assertIsDisplayed()
        rule.onNodeWithText("Show all 3").assertDoesNotExist()
        assertFalse(startsShort(8))
        assertTrue(startsShort(9))
    }

    @Test
    fun `popular genres lead, the rest keep their order`() {
        val order = popularFirst(genres) { it }
        assertEquals(listOf("Pop", "Hip-Hop", "African", "R&B & Soul", "Christian & Gospel", "Dance & Electronic", "Rock", "Arabic"), order.take(8))
        assertEquals(genres.toSet(), order.toSet())
        assertEquals(listOf("Relajación", "Fiesta"), popularFirst(listOf("Relajación", "Fiesta")) { it })
    }

    @Test
    fun `each genre keeps its own wave`() {
        assertEquals(waveFor("Pop"), waveFor("Pop"))
        assertEquals(genres.size, genres.map(::waveFor).toSet().size)
        assertTrue(waveFor("Sleep").cycles < waveFor("Party").cycles)
    }
}
