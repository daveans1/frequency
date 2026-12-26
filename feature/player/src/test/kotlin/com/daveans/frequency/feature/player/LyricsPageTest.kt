package com.daveans.frequency.feature.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Lyrics pass faintly behind the header and the controls, and the current line stays between them. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h806dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricsPageTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var view: View
    private var sought: Long? = null
    private val lines = List(40) { i -> LyricLine(i * 4_000L, "Line number $i of a song that goes on") }

    @Test
    fun `the current line sits between the bars`() {
        show(current = 20)
        val line = rule.onNodeWithText("Line number 20", substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("The line is at $line", line.top > 150.dp && line.bottom < 450.dp)
        rule.onNodeWithText("Line number 21", substring = true).performClick()
        assertEquals(21 * 4_000L, sought)
    }

    @Test
    fun `lines show faintly behind the controls`() {
        show(current = 20)
        val drawn = picture()
        val between = brightest(drawn, 300, 1100)
        // The controls stand-in draws nothing, so what's there comes from the lines behind it.
        val behind = brightest(drawn, 1420, 1600)
        assertTrue("Lines between the bars are $between", between > 200)
        assertTrue("Lines behind the controls are $behind", behind in 35..110)
    }

    /** The brightest red in a band of rows. The page behind is a dark 24. */
    private fun brightest(bitmap: Bitmap, from: Int, to: Int): Int =
        (from until to).maxOf { y -> (0 until bitmap.width).maxOf { x -> android.graphics.Color.red(bitmap.getPixel(x, y)) } }

    private fun show(current: Int) {
        rule.setContent {
            view = LocalView.current
            FrequencyTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize().background(Color(0xFF182030))) {
                    LyricsPage(
                        header = { LyricsHeader(Song("s", "Texas Is Blue", listOf(ArtistRef(null, "Ella"))), onClose = {}) },
                        controls = { Box(Modifier.fillMaxWidth().height(150.dp)) },
                    ) { bars -> SyncedLines(lines, current, "LRCLIB", bars, onSeek = { sought = it }) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun picture(): Bitmap {
        lateinit var bitmap: Bitmap
        rule.runOnIdle {
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
        }
        return bitmap
    }

    @Test
    fun `render for a look`() {
        show(current = 20)
        save("lyrics")
    }

    private fun save(name: String) {
        rule.waitForIdle()
        java.io.File("build/renders").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            picture().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
