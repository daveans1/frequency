package com.daveans.frequency

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackTrailTest {
    private val trail = BackTrail()

    @Test
    fun `each tab is gone back to once, so Back always leaves the app in the end`() {
        trail.switchedTab(TopLevel.Home, TopLevel.Search)
        trail.switchedTab(TopLevel.Search, TopLevel.Library)
        trail.switchedTab(TopLevel.Library, TopLevel.Search)
        trail.switchedTab(TopLevel.Search, TopLevel.Search)
        assertEquals(TopLevel.Library, trail.previousTab())
        assertEquals(TopLevel.Home, trail.previousTab())
        assertNull(trail.previousTab())
    }

    @Test
    fun `it survives the app being closed in the background`() {
        trail.switchedTab(TopLevel.Home, TopLevel.Library)
        trail.switchedTab(TopLevel.Library, TopLevel.Search)
        val saved = with(BackTrail.Saver) { SaverScope { true }.save(trail) }!!
        val restored = BackTrail.Saver.restore(saved)!!
        assertEquals(TopLevel.Library, restored.previousTab())
        assertEquals(TopLevel.Home, restored.previousTab())
    }
}
