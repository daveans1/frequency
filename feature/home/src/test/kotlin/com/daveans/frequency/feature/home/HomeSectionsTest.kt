package com.daveans.frequency.feature.home

import com.daveans.frequency.core.model.Album
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.Artist
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.HistoryEntry
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.Playlist
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSectionsTest {
    private fun song(id: String, video: Boolean = false, artist: String = "artist of $id") =
        Song(id, id, listOf(ArtistRef(artist, artist)), thumbnailUrl = "cover of $id", isVideo = video)

    private fun songs(title: String, vararg ids: String, video: Boolean = false) = Shelf(title, ids.map { SongItem(song(it, video)) })
    private fun lists(title: String, vararg ids: String) = Shelf(title, ids.map { PlaylistItem(Playlist(it, it)) })
    private fun albums(title: String, vararg ids: String) = Shelf(title, ids.map { AlbumItem(Album(it, it, emptyList())) })
    private fun artists(vararg ids: String) = ids.map { ArtistItem(Artist(it, it)) }

    private val titles = SectionTitles("Recommended", "Because you played", "Because you played X", "Your artists", "Rediscover", "Liked a while ago")
    private val picks = songs("Quick picks", "q1", "q2", "q3", "q4")
    private val mixes = lists("Mixed for you", "Archive Mix", "My Supermix", "Discover Mix")
    private val new = albums("New releases", "a1", "a2", "a3")
    private val community = lists("From the community", "c1", "c2", "c3")
    private val videos = songs("Music videos", "v1", "v2", "v3", video = true)
    private val personal = PersonalShelves(
        recommended = songs("", "r1", "r2", "r3", "r4"),
        becauseYouPlayed = songs("X", "b1", "b2", "b3", "b4"),
        latest = song("X"),
        artists = artists("p1", "p2", "p3"),
        rediscover = listOf("l1", "l2", "l3").map(::song),
    )

    private fun forYou(
        shelves: List<Shelf>,
        settled: Int? = shelves.size,
        personal: PersonalShelves? = this.personal,
        played: Set<String> = emptySet(),
    ) = forYouSections(shelves, settled, personal, played, titles)

    private fun List<HomeSection>.titles() = map { it.title }

    @Test
    fun `what's in a shelf decides how it looks`() {
        assertEquals(SectionLook.Songs, lookOf(picks))
        assertEquals(SectionLook.Covers, lookOf(songs("Three songs", "1", "2", "3")))
        assertEquals(SectionLook.Mixes, lookOf(mixes))
        assertEquals(SectionLook.Covers, lookOf(community))
        assertEquals(SectionLook.Covers, lookOf(new))
        assertEquals(SectionLook.Videos, lookOf(videos))
        assertEquals(SectionLook.Artists, lookOf(Shelf("Similar artists", artists("1", "2"))))
        // One song among the videos, as in many people's Quick picks, makes it a list of songs.
        assertEquals(SectionLook.Songs, lookOf(Shelf("Quick picks", videos.items + SongItem(song("s")))))
    }

    @Test
    fun `for you starts with songs, mixes and what the person listens to, whatever order they come in`() {
        val expected = listOf(
            "Quick picks", "Mixed for you", "X", "Your artists", "New releases", "Recommended",
            "From the community", "Music videos", "Rediscover",
        )
        assertEquals(expected, forYou(listOf(community, new, videos, mixes, picks)).titles())
    }

    @Test
    fun `without quick picks, recommended songs take their place`() {
        assertEquals(listOf("Recommended", "Mixed for you"), forYou(listOf(new, mixes)).titles().take(2))
    }

    @Test
    fun `two shelves of a kind are kept apart when there is another to put between`() {
        val more = lists("More playlists", "m1", "m2", "m3")
        val nobody = PersonalShelves()
        assertEquals(
            listOf("Quick picks", "From the community", "Music videos", "More playlists"),
            forYou(listOf(picks, community, more, videos), personal = nobody).titles(),
        )
    }

    @Test
    fun `until everything is in, only what won't move is shown`() {
        val first = listOf(community, picks)
        assertEquals(listOf("Quick picks"), forYou(first, settled = null).titles())
        assertEquals(listOf("Quick picks"), forYou(first, personal = null).titles())
        assertEquals(emptyList<String>(), forYou(listOf(community), settled = null).titles())
        assertEquals("Quick picks", forYou(first).titles().first())
    }

    @Test
    fun `shelves that load further down stay at the bottom`() {
        val before = forYou(listOf(picks, new))
        val after = forYou(listOf(picks, new, mixes, videos), settled = 2)
        assertEquals(before, after.take(before.size))
        assertEquals(listOf("Mixed for you", "Music videos"), after.drop(before.size).titles())
    }

    @Test
    fun `nothing shows twice`() {
        val again = Shelf("Listen again", songs("", "played", "q1").items + new.items.take(1))
        val trending = songs("Trending", "q2", "t1", "t2", "t3", "t4")
        val sections = forYou(listOf(picks, new, again, trending), personal = PersonalShelves(), played = setOf("played"))
        assertEquals(listOf("Quick picks", "New releases", "Trending"), sections.titles())
        assertEquals(listOf("t1", "t2", "t3", "t4"), sections.last().shelf.items.map { it.id })
    }

    @Test
    fun `sections with the same title have keys of their own`() {
        val keys = forYou(listOf(picks, community, community.copy(items = mixes.items.take(2)))).map { it.key }
        assertEquals(keys.distinct(), keys)
    }

    @Test
    fun `because you played names the song and opens under its full title`() {
        val because = forYou(listOf(picks)).first { it.overline == "Because you played" }
        assertEquals("X", because.title)
        assertEquals("Because you played X", because.shelf.title)
        assertEquals("X", because.about?.id)
    }

    @Test
    fun `not interested empties the phone's own sections too`() {
        val hidden = NotInterested() + SongItem(song("X")) + artists("p1").first() + SongItem(song("l1"))
        val sections = forYou(listOf(picks), personal = personal.without(hidden)).titles()
        assertEquals(listOf("Quick picks", "Recommended"), sections)
    }

    @Test
    fun `the new page shows its albums as a grid`() {
        val looks = categorySections(listOf(new, videos), grid = true).map { it.look }
        assertEquals(listOf(SectionLook.Grid, SectionLook.Videos), looks)
        assertEquals(SectionLook.Covers, categorySections(listOf(new), grid = false).single().look)
    }

    @Test
    fun `a new page without albums borrows them from for you`() {
        assertEquals(listOf(new, videos), withAlbums(listOf(videos), feed = listOf(picks, new, albums("More", "a9"))))
        assertEquals(listOf(new, videos), withAlbums(listOf(new, videos), feed = listOf(albums("More", "a9"))))
        assertEquals(listOf(videos), withAlbums(listOf(videos), feed = listOf(picks)))
    }

    @Test
    fun `your artists are the ones played most, with their own picture or a song's cover`() {
        val plays = listOf("one" to "A", "two" to "B", "three" to "B", "four" to "A", "five" to "B", "six" to "once")
            .mapIndexed { i, (id, artist) -> HistoryEntry(i.toLong(), song(id, artist = artist), playedAt = -i.toLong()) }
        val top = topArtists(plays, saved = listOf(Artist("A", "A", "A's picture")))
        assertEquals(listOf("B" to "cover of two", "A" to "A's picture"), top.map { it.title to it.thumbnailUrl })
    }
}
