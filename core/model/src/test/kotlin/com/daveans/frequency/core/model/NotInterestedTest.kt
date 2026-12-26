package com.daveans.frequency.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotInterestedTest {

    private val burna = ArtistRef("UCburna", "Burna Boy")
    private val wizkid = ArtistRef("UCwiz", "Wizkid")
    private val tems = ArtistRef("UCtems", "Tems")
    private val twice = AlbumRef("MPREbtwice", "Twice As Tall")
    private val lastLast = Song("last", "Last Last", listOf(burna), AlbumRef("MPREblove", "Love, Damini"))
    private val wayTooBig = Song("way", "Way Too Big", listOf(burna), twice)
    private val essence = Song("essence", "Essence", listOf(wizkid, tems))
    private val songs = listOf(lastLast, wayTooBig, essence)

    private fun album(ref: AlbumRef, vararg artists: ArtistRef) = AlbumItem(Album(ref.id, ref.title, artists.toList()))
    private fun artist(ref: ArtistRef) = ArtistItem(Artist(ref.id!!, ref.name))

    @Test fun `nothing is hidden until something is marked`() {
        assertEquals(songs, songs.without(NotInterested.NONE))
        assertFalse(NotInterested.NONE.hides(album(twice, burna)))
    }

    @Test fun `a marked song is hidden and can be brought back`() {
        val hidden = NotInterested() + SongItem(lastLast)
        assertEquals(listOf(wayTooBig, essence), songs.without(hidden))
        assertTrue(SongItem(lastLast) in hidden)
        assertEquals(NotInterested(), hidden - SongItem(lastLast))
    }

    @Test fun `a song's music video and other releases go with it`() {
        val hidden = NotInterested() + SongItem(lastLast.copy(musicVideoId = "video"))
        assertTrue(hidden.hides(Song("video", "Burna Boy - Last Last [Official Music Video]", listOf(burna), isVideo = true)))
        assertTrue(hidden.hides(Song("upload", "Last Last (Live)", emptyList(), songVersionId = "last")))
        assertTrue(hidden.hides(Song("single", "last last", listOf(burna), AlbumRef("MPREbsingle", "Last Last"))))
        // Another artist's song of the same name stays.
        assertFalse(hidden.hides(Song("other", "Last Last", listOf(wizkid))))
        // Bringing back any version brings back the song.
        assertTrue((hidden - SongItem(Song("single", "Last Last", listOf(burna)))).isEmpty)
    }

    @Test fun `a marked album hides its songs, but not the artist's others`() {
        val hidden = NotInterested() + album(twice, burna)
        assertEquals(listOf(lastLast, essence), songs.without(hidden))
        assertTrue(hidden.hides(album(twice, burna)))
        assertFalse(hidden.hides(artist(burna)))
        // Its songs aren't marked themselves, so their menu still offers "Not interested".
        assertFalse(SongItem(wayTooBig) in hidden)
    }

    @Test fun `a marked artist hides their songs, features and albums`() {
        val hidden = NotInterested() + artist(burna) + artist(tems)
        assertEquals(emptyList<Song>(), songs.without(hidden))
        assertTrue(hidden.hides(album(twice, burna)))
        assertTrue(hidden.hides(artist(tems)))
        assertFalse(hidden.hides(artist(wizkid)))
        // Some rows name the artist without a link.
        assertTrue(hidden.hides(Song("plain", "Free Mind", listOf(ArtistRef(null, "Tems")))))
    }

    @Test fun `a marked artist's own page still shows everything`() {
        val hidden = NotInterested() + artist(burna) + SongItem(essence)
        assertTrue(hidden.onArtist("UCburna").isEmpty)
        assertEquals(hidden, hidden.onArtist("UCwiz"))
        assertEquals(hidden, hidden.onArtist(null))
    }

    @Test fun `shelves lose what is hidden, and go when nothing is left`() {
        val hidden = NotInterested() + artist(burna)
        val shelves = listOf(
            Shelf("Quick picks", listOf(SongItem(lastLast), SongItem(essence))),
            Shelf("Albums", listOf(album(twice, burna))),
            Shelf("Mixes", listOf(PlaylistItem(Playlist("RD1", "My Mix")))),
        )
        assertEquals(listOf("Quick picks", "Mixes"), shelves.without(hidden).map { it.title })
        assertEquals(listOf("essence"), shelves.without(hidden).first().items.map { it.id })
    }

    @Test fun `marking again moves it to the newest, once`() {
        val hidden = NotInterested() + SongItem(lastLast) + SongItem(essence) + SongItem(lastLast)
        assertEquals(listOf("essence", "last"), hidden.songs.map { it.id })
    }

    @Test fun `an older song gets its title once it's looked up`() {
        val older = NotInterested(songs = listOf(Song("last", "", emptyList())))
        assertTrue(older.hides(lastLast))
        assertEquals("Last Last", older.describe(lastLast).songs.single().title)
        // Brought back while the lookup ran: it stays gone.
        assertTrue(NotInterested().describe(lastLast).isEmpty)
    }
}
