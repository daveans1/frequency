package com.daveans.frequency.feature.home

import com.daveans.frequency.core.model.Playlist
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturedMixTest {
    private fun playlist(title: String) = PlaylistItem(Playlist(id = title, title = title))
    private fun shelf(vararg titles: String) = Shelf("Shelf", titles.map(::playlist))

    private val mixes = listOf(shelf("Archive Mix", "My Supermix", "Rap songs"), shelf("Discover Mix", "Archive Mix"))

    @Test
    fun `every mix can be picked, not just the first`() {
        val picked = (0 until 100).map { FeaturedMix(Random(it)).of(null, mixes, settled = true)?.title }.toSet()
        assertEquals(setOf<String?>("Archive Mix", "My Supermix", "Discover Mix"), picked)
    }

    @Test
    fun `other playlists join in when there are few mixes`() {
        val few = listOf(shelf("Archive Mix", "Rap songs", "Afrobeats"))
        val picked = (0 until 100).map { FeaturedMix(Random(it)).of(null, few, settled = true)?.title }.toSet()
        assertEquals(setOf<String?>("Archive Mix", "Rap songs", "Afrobeats"), picked)
    }

    @Test
    fun `the pick stays as more shelves load and categories change`() {
        repeat(50) {
            val featured = FeaturedMix(Random(it))
            val first = featured.of(null, mixes, settled = true)
            featured.of("relax", listOf(shelf("Calm Mix")), settled = true)
            assertEquals(first, featured.of(null, mixes + shelf("New Release Mix", "My Mix 1"), settled = true))
        }
    }

    @Test
    fun `with too few mixes it waits for the rest of the shelves`() {
        val featured = FeaturedMix()
        val few = listOf(shelf("Archive Mix", "Rap songs"))
        assertNull(featured.of(null, few, settled = false))
        assertTrue(featured.of(null, few + mixes, settled = false)!!.title.contains("Mix"))
    }

    @Test
    fun `renewing picks a different mix each time`() {
        val featured = FeaturedMix(Random(1))
        var last = featured.of(null, mixes, settled = true)
        repeat(50) {
            featured.renewAll()
            val next = featured.of(null, mixes, settled = true)
            assertNotEquals(last, next)
            last = next
        }
    }

    @Test
    fun `the only playlist is picked again`() {
        val featured = FeaturedMix()
        val only = listOf(shelf("Archive Mix"))
        assertEquals("Archive Mix", featured.of(null, only, settled = true)?.title)
        featured.renew(null)
        assertEquals("Archive Mix", featured.of(null, only, settled = true)?.title)
    }

    @Test
    fun `no playlists yet means no pick until some load`() {
        val featured = FeaturedMix()
        assertNull(featured.of(null, listOf(Shelf("Songs", listOf(SongItem(Song(id = "a", title = "A", artists = emptyList()))))), settled = true))
        assertEquals("Archive Mix", featured.of(null, listOf(shelf("Archive Mix")), settled = true)?.title)
    }
}
