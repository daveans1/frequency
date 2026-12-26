package com.daveans.frequency.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The mini player's parts go from their places to the full player's, without running over each other. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-mdpi")
class PlayerMorphTest {
    @get:Rule
    val rule = createComposeRule()

    private val at = mutableFloatStateOf(0f)
    private val morph = PlayerMorph { at.floatValue }

    /** At one pixel a dp: the places the app has on a 400 x 860 dp phone. */
    private val card = Rect(10f, 721f, 390f, 787f)
    private val mini = mapOf(
        MorphPart.Cover to Rect(19f, 730f, 63f, 774f),
        MorphPart.Title to Rect(69f, 734f, 288f, 755f),
        MorphPart.Artist to Rect(69f, 755f, 288f, 771f),
        MorphPart.Play to Rect(284f, 728f, 332f, 776f),
        MorphPart.Next to Rect(338f, 728f, 386f, 776f),
        MorphPart.Progress to Rect(28f, 779f, 372f, 781f),
    )
    private val full = mapOf(
        MorphPart.Cover to Rect(20f, 128f, 380f, 488f),
        MorphPart.Title to Rect(20f, 570f, 332f, 598f),
        MorphPart.Artist to Rect(20f, 598f, 332f, 619f),
        MorphPart.Play to Rect(164f, 700f, 236f, 772f),
        MorphPart.Next to Rect(252f, 704f, 316f, 768f),
        MorphPart.Progress to Rect(20f, 617f, 380f, 689f),
    )
    private val title = TextSizes(miniFont = 15f, miniLine = 21f, fullFont = 24f, fullLine = 28f)
    private val artist = TextSizes(miniFont = 12f, miniLine = 16f, fullFont = 15f, fullLine = 21f)

    @Composable
    private fun Place(place: Rect, modifier: Modifier) =
        Box(Modifier.absoluteOffset(place.left.dp, place.top.dp).size(place.width.dp, place.height.dp).then(modifier))

    /** The same on a 806 x 360 dp phone held sideways, with its tabs and its camera at the left. */
    private val sideCard = Rect(120f, 287f, 747f, 351f)
    private val sideMini = mapOf(
        MorphPart.Cover to Rect(128f, 295f, 172f, 339f),
        MorphPart.Title to Rect(178f, 299f, 645f, 320f),
        MorphPart.Artist to Rect(178f, 320f, 645f, 336f),
        MorphPart.Play to Rect(643f, 293f, 691f, 341f),
        MorphPart.Next to Rect(695f, 293f, 743f, 341f),
        MorphPart.Progress to Rect(137f, 344f, 730f, 346f),
    )
    private val sideFull = mapOf(
        MorphPart.Cover to Rect(52f, 32f, 372f, 352f),
        MorphPart.Title to Rect(400f, 81f, 690f, 109f),
        MorphPart.Artist to Rect(400f, 109f, 690f, 130f),
        MorphPart.Play to Rect(537f, 223f, 601f, 287f),
        MorphPart.Next to Rect(613f, 223f, 677f, 287f),
        MorphPart.Progress to Rect(400f, 148f, 738f, 188f),
    )

    private fun show(card: Rect = this.card, mini: Map<MorphPart, Rect> = this.mini, full: Map<MorphPart, Rect> = this.full) {
        rule.setContent {
            Box(Modifier.fillMaxSize().onGloballyPositioned { morph.setOverlay(it.positionInRoot(), it.size) }) {
                Place(card, Modifier.onGloballyPositioned { morph.setMiniCard(it) })
                mini.forEach { (part, place) -> Place(place, Modifier.miniPart(morph, part)) }
                Box(Modifier.fillMaxSize().morphContent(morph)) {
                    // Moving a part must not change where its place is thought to be.
                    full.forEach { (part, place) -> Place(place, Modifier.fullPart(morph, part) { translationY = at.floatValue * 100f }) }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `everything starts in the mini player and ends in the full one`() {
        show()
        assertEquals(card, morph.card(0f))
        assertEquals(Rect(0f, 0f, 400f, 860f), morph.card(1f))
        assertEquals(mini[MorphPart.Cover], morph.cover(0f))
        assertEquals(full[MorphPart.Cover], morph.cover(1f))
        for (part in listOf(MorphPart.Play, MorphPart.Next, MorphPart.Progress)) {
            assertEquals(mini[part]!!.center, morph.center(part, 0f))
            assertEquals(full[part]!!.center, morph.center(part, 1f))
        }
        for ((part, sizes) in listOf(MorphPart.Title to title, MorphPart.Artist to artist)) {
            val start = morph.textAnchor(part, sizes, rtl = false, at = 0f)!!
            assertEquals(mini[part]!!.left, start.x, 0.01f)
            assertEquals(mini[part]!!.top + sizes.miniLine / 2, start.y, 0.01f)
            val end = morph.textAnchor(part, sizes, rtl = false, at = 1f)!!
            assertEquals(full[part]!!.left, end.x, 0.01f)
            assertEquals(full[part]!!.top + sizes.fullLine / 2, end.y, 0.01f)
        }
    }

    @Test
    fun `the places stay the same while the parts move`() {
        show()
        at.floatValue = 0.6f
        rule.waitForIdle()
        full.forEach { (part, place) -> assertEquals(place, morph.full(part)) }
    }

    @Test
    fun `the top edge stays under the finger`() {
        show()
        for (step in 0..10) assertEquals(card.top * (1f - step / 10f), morph.card(step / 10f).top, 0.01f)
    }

    @Test
    fun `the words fit between the cover and the line on the way`() {
        show()
        for (step in 30..100) {
            val f = step / 100f
            val words = morph.textAnchor(MorphPart.Title, title, false, f)!!.y
            val names = morph.textAnchor(MorphPart.Artist, artist, false, f)!!.y
            val cover = morph.cover(f)!!.bottom
            val line = morph.center(MorphPart.Progress, f)!!.y
            assertTrue("at $f the title ($words) is over the cover ($cover)", words - title.fullFont * title.scale(f) / 2 > cover)
            assertTrue("at $f the artist ($names) is over the title ($words)", names - words >= 14f)
            assertTrue("at $f the line ($line) is over the artist ($names)", names + artist.fullFont * artist.scale(f) / 2 < line)
        }
    }

    @Test
    fun `nothing leaves the card on the way`() {
        show()
        for (step in 0..100) {
            val f = step / 100f
            val card = morph.card(f)
            val cover = morph.cover(f)!!
            assertTrue("at $f $cover is outside $card", cover.top >= card.top && cover.left >= card.left && cover.right <= card.right)
        }
    }

    @Test
    @Config(qualifiers = "w806dp-h360dp-land-mdpi")
    fun `held sideways, the words and the line stay beside the cover as it grows`() {
        show(sideCard, sideMini, sideFull)
        for (step in 0..100) {
            val f = step / 100f
            val cover = morph.cover(f)!!
            for ((part, sizes) in listOf(MorphPart.Title to title, MorphPart.Artist to artist)) {
                val words = morph.textAnchor(part, sizes, false, f)!!
                assertTrue("at $f the $part (${words.x}) is over the cover ($cover)", words.x > cover.right)
            }
            val line = morph.line(f)!!
            // In the mini player it runs under the cover, and it steps aside first.
            if (f >= 0.2f) assertTrue("at $f the line ($line) is over the cover ($cover)", line.left > cover.right)
            assertTrue("at $f the line ($line) has no length", line.width > 300f)
        }
        assertEquals(sideMini[MorphPart.Progress]!!.left, morph.line(0f)!!.left, 0.01f)
        assertEquals(sideMini[MorphPart.Progress]!!.width / 338f, morph.lineStretch(0f), 0.01f)
        assertEquals(400f, morph.line(1f)!!.left, 0.01f)
        assertEquals(1f, morph.lineStretch(1f), 0.01f)
    }
}
