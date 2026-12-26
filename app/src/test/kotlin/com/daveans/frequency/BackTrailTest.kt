package com.daveans.frequency

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackTrailTest {
    private val trail = BackTrail()

    @Test
    fun `each tab is gone back to once, so Back always leaves the app in the end`() {
        trail.switchedTab(TopLevel.Home, TopLevel.Search, Overlay.None)
        trail.switchedTab(TopLevel.Search, TopLevel.Library, Overlay.None)
        trail.switchedTab(TopLevel.Library, TopLevel.Search, Overlay.Player)
        trail.switchedTab(TopLevel.Search, TopLevel.Search, Overlay.None)
        assertEquals(TopLevel.Library to Overlay.Player, trail.previousTab())
        assertEquals(TopLevel.Home to Overlay.None, trail.previousTab())
        assertNull(trail.previousTab())
    }

    @Test
    fun `the player comes back only on the page it was over, and once`() {
        trail.openedPage("artist", fromId = "home", Overlay.Comments)
        trail.openedPage("album", fromId = "artist", Overlay.None)
        assertEquals(Overlay.None, trail.leftPage("album", "artist"))
        assertEquals("another tab, not Back", Overlay.None, trail.leftPage("artist", "library"))
        assertEquals(Overlay.Comments, trail.leftPage("artist", "home"))
        assertEquals(Overlay.None, trail.leftPage("artist", "home"))
    }

    @Test
    fun `it survives the app being closed in the background`() {
        trail.switchedTab(TopLevel.Home, TopLevel.Library, Overlay.Player)
        trail.openedPage("artist", fromId = "home", Overlay.Comments)
        val saved = with(BackTrail.Saver) { SaverScope { true }.save(trail) }!!
        val restored = BackTrail.Saver.restore(saved)!!
        assertEquals(TopLevel.Home to Overlay.Player, restored.previousTab())
        assertEquals(Overlay.Comments, restored.leftPage("artist", "home"))
    }
}
