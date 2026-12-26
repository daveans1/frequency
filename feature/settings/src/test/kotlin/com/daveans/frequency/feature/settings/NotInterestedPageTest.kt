package com.daveans.frequency.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.MusicActions
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.Album
import com.daveans.frequency.core.model.Artist
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.Song
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.lang.reflect.Proxy

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h806dp-xhdpi")
class NotInterestedPageTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var marked by mutableStateOf(
        NotInterested(
            songs = listOf(Song("old", "", emptyList()), Song("last", "Last Last", listOf(ArtistRef("UCburna", "Burna Boy")))),
            albums = listOf(Album("MPREb", "Made in Lagos", listOf(ArtistRef("UCwiz", "Wizkid")))),
            artists = listOf(Artist("UCtems", "Tems")),
        ),
    )
    private var undo: (() -> Unit)? = null

    private fun show() {
        val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(MusicActions::class.java)) { self, method, args ->
            @Suppress("UNCHECKED_CAST")
            if (method.name == "showMessage") undo = args[1] as (() -> Unit)?
            if (method.name == "equals") self === args[0] else null
        } as MusicActions
        rule.setContent {
            FrequencyTheme(darkTheme = true) {
                CompositionLocalProvider(LocalMusicActions provides actions) {
                    NotInterestedPage(marked, onChange = { marked = it(marked) }, onBack = {})
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `songs, albums and artists are listed, the ones without a title too`() {
        show()
        listOf("Last Last", "Burna Boy", "A song you hid earlier", "Made in Lagos", "Tems").forEach {
            rule.onNodeWithText(it).assertIsDisplayed()
        }
    }

    @Test
    fun `bringing one back takes it off the list, and Undo returns it`() {
        show()
        rule.onNodeWithContentDescription("Bring back Tems").performClick()
        rule.onNodeWithText("Tems").assertDoesNotExist()
        rule.onNodeWithText("Artists").assertDoesNotExist()
        assertEquals(emptyList<Artist>(), marked.artists)

        rule.runOnUiThread { undo!!() }
        rule.onNodeWithText("Tems").assertIsDisplayed()
    }

    @Test
    fun `an empty list says how to use it`() {
        marked = NotInterested()
        show()
        rule.onNodeWithText("Nothing here.", substring = true).assertIsDisplayed()
    }
}
