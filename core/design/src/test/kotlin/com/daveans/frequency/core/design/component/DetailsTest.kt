package com.daveans.frequency.core.design.component

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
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
    fun `a line is drawn between details, but not past the end of a cut-off one`() {
        lateinit var view: View
        var text by mutableStateOf("... • ... • ...")
        rule.setContent {
            view = LocalView.current
            Box(Modifier.background(Color.White)) {
                DetailsText(text, TextStyle(fontSize = 20.sp), Color.Black, Modifier.width(200.dp))
            }
        }
        assertEquals(2, linesIn(picture(view)))
        text = "... • " + ".".repeat(200) + " • ..."
        assertEquals(1, linesIn(picture(view)))
    }

    @Test
    fun `a detail moves to the next row whole, and only one too long for a row breaks`() {
        val layouts = mutableListOf<TextLayoutResult>()
        fun rows(node: String): List<String> {
            layouts.clear()
            rule.onNodeWithText(node, substring = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val result = layouts.single()
            val text = result.layoutInput.text.text
            return (0 until result.lineCount).map { row ->
                text.substring(result.getLineStart(row), result.getLineEnd(row)).replace('\u00A0', ' ').trim(',', ' ', '\u2003')
            }
        }
        var text by mutableStateOf("EminemMusic • 1.3M views • 15 tracks • 1 hour, 13 minutes")
        rule.setContent {
            DetailsText(text, TextStyle(fontSize = 16.sp), Color.Black, Modifier.width(320.dp), maxLines = 3, textAlign = TextAlign.Center)
        }
        val playlist = rows("EminemMusic")
        assertTrue("Rows: $playlist", playlist.size > 1 && playlist.any { it.endsWith("1 hour, 13 minutes") })

        text = "Daft Punk, Pharrell Williams, Nile Rodgers, Giorgio Moroder and Julian Casablancas • 1 hour, 13 minutes"
        val long = rows("Daft")
        assertTrue("Rows: $long", long.first().startsWith("Daft Punk, Pharrell") && long.any { it.endsWith("1 hour, 13 minutes") })
        assertTrue("A word was cut: $long", long.joinToString(" ").contains("Giorgio Moroder and Julian Casablancas"))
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

    private fun picture(view: View): Bitmap {
        lateinit var bitmap: Bitmap
        rule.runOnIdle {
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
        }
        return bitmap
    }

    /**
     * Thin lines in a picture of black full stops on white: a line is the only thing taller than
     * 10 px, and black at its strength (45%) is a mid grey, give or take rounding.
     */
    private fun linesIn(picture: Bitmap): Int {
        val columns = (0 until picture.width).map { x ->
            (0 until picture.height).count { y -> android.graphics.Color.red(picture.getPixel(x, y)) in 130..150 } > 10
        }
        return columns.zip(listOf(false) + columns).count { (here, before) -> here && !before }
    }
}
