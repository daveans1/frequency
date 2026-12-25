package com.daveans.frequency.core.design.component

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.music.CollectionHeader
import com.daveans.frequency.core.design.music.CoverStyle
import com.daveans.frequency.core.design.theme.FrequencyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The details lines ("Album • Adele • 2011"): thin lines in place of the dots, numbers that stand out. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetailsTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `dots become gaps, and text without them is left alone`() {
        val line = detailsLine("Album • Adele · 2011", strong = null)
        assertEquals("Album${DETAIL_GAP}Adele${DETAIL_GAP}2011", line.text.text)
        assertEquals(2, line.gaps.size)
        val plain = detailsLine("Tyler, The Creator", strong = null)
        assertEquals("Tyler, The Creator", plain.text.text)
        assertTrue(plain.gaps.isEmpty())
    }

    @Test
    fun `in a header the maker and the numbers stand out`() {
        fun strong(text: String) = detailsLine(text, Color.White).let { line ->
            line.text.spanStyles.filter { it.item.fontWeight == FontWeight.SemiBold }.map { line.text.text.substring(it.start, it.end) }
        }
        assertEquals(listOf("Adele", "11"), strong("Adele • 2011 • 11 songs"))
        assertEquals(listOf("150", "8"), strong("150 songs • 8 hours"))
        assertEquals(listOf("43.1M"), strong("43.1M monthly audience"))
        assertEquals(emptyList<String>(), strong("Your own playlist"))
    }

    @Test
    fun `a line is drawn between two details`() {
        lateinit var view: View
        val style = TextStyle(fontSize = 20.sp)
        rule.setContent {
            view = LocalView.current
            Column(Modifier.background(Color.White)) {
                DetailsText("ab • cd", style, Color.Black, Modifier.width(200.dp))
            }
        }
        rule.onNodeWithText("ab${DETAIL_GAP}cd").assertIsDisplayed()
        val with = picture(view)
        // A column of one flat grey, at least 10 px tall, is the thin line; letters are darker.
        val found = (0 until with.width).any { x -> (0 until with.height).count { y -> isLineGrey(with.getPixel(x, y)) } >= 10 }
        assertTrue("No line between the details", found)
    }

    @Test
    fun `the figures on Downloads read out with what they count`() {
        rule.setContent {
            FrequencyTheme(darkTheme = true) { HeaderStats(listOf(HeaderStat("334", "songs"), HeaderStat("1", "video"), HeaderStat("1.3 GB", "of 11 GB"))) }
        }
        rule.onNodeWithText("334").assertIsDisplayed()
        rule.onNodeWithText("video").assertIsDisplayed()
        rule.onNodeWithText("of 11 GB").assertIsDisplayed()
    }

    @Test
    fun `render headers for a look`() {
        lateinit var view: View
        rule.setContent {
            view = LocalView.current
            FrequencyTheme(darkTheme = true) {
                Column(Modifier.fillMaxWidth().background(FrequencyTheme.colors.background).padding(20.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
                    CollectionHeader(
                        "Downloads", null, listOf(null), CoverStyle.Mosaic, onPlay = {}, onShuffle = {},
                        stats = listOf(HeaderStat("334", "songs"), HeaderStat("1", "video"), HeaderStat("1.3 GB", "of 11 GB")),
                    )
                    CollectionHeader("21", "Adele • 2011 • 11 songs", listOf(null), CoverStyle.Square, onPlay = {}, onShuffle = {})
                    Box(Modifier.fillMaxWidth()) { SongRow("21", "Album • Adele • 2011", "", {}, {}) }
                    SongRow("Top Songs 2027", "Playlist • A very long channel name that has to be cut off • 2027", "", {}, {})
                }
            }
        }
        rule.waitForIdle()
        java.io.File("build/renders").apply { mkdirs() }.resolve("headers.png").outputStream().use {
            picture(view).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun picture(view: View): Bitmap {
        lateinit var bitmap: Bitmap
        rule.runOnIdle {
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
        }
        return bitmap
    }

    /** Black at the line's strength (45%) over white, give or take rounding. */
    private fun isLineGrey(pixel: Int): Boolean {
        val r = android.graphics.Color.red(pixel)
        return r == android.graphics.Color.blue(pixel) && r in 130..150
    }
}
