package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.Playlist
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.SongItem
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pages and comments, against hand-made responses in YouTube's shape (see ParsersTest). */
class BrowseAndCommentsTest {

    private fun load(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/responses/$name")!!.readText()).jsonObject

    @Test
    fun `home has chips, shelves and a continuation, and skips empty or unknown shelves`() {
        val home = BrowseParsers.home(load("home.json"))
        assertEquals(listOf("Relax", "Energize"), home.chips.map { it.title })
        assertEquals("relaxParams", home.chips[0].params)
        assertEquals(listOf("Quick picks", "New releases"), home.shelves.map { it.title })
        assertEquals("Start radio from a song", home.shelves[0].subtitle)
        val quick = home.shelves[0].items.map { (it as SongItem).song }
        assertEquals(listOf("vidEssence1", "vidCalmDown"), quick.map { it.id })
        val album = home.shelves[1].items[0] as AlbumItem
        assertEquals("MPREb_heis", album.album.id)
        assertEquals("Rema", album.album.artists.single().name)
        assertEquals(2024, album.album.year)
        assertEquals("https://lh3.example/MPREb_heis=w544-h544", album.thumbnailUrl)
        val playlist = home.shelves[1].items[1] as PlaylistItem
        assertEquals("PLafro", playlist.playlist.id)
        assertEquals("homeMoreToken", home.continuation)
    }

    @Test
    fun `home leaves out song mixes, and keeps shelves of mix playlists`() {
        val home = BrowseParsers.home(homePage(songShelf("Song mixes"), songShelf("Quick picks"), songShelf("Remixed")))
        assertEquals(listOf("Quick picks", "Remixed"), home.shelves.map { it.title })
        val playlists = listOf(PlaylistItem(Playlist("RDmix", "New Release Mix", null, null)))
        assertFalse(BrowseParsers.isSongMixes(Shelf("Mixed for you", playlists)))
        assertFalse(BrowseParsers.isSongMixes(Shelf("Your mixes", playlists)))
    }

    @Test
    fun `a page of home with only song mixes is passed over for the next one`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(morePage("page3", songShelf("Song mixes"))))
        server.enqueue(MockResponse().setBody(morePage("page4", songShelf("Long listens"))))
        server.start()
        try {
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
                chain.proceed(chain.request().newBuilder().url(url).build())
            }.build()
            val more = YouTubeMusic(InnerTube(http, ContentLocale("en", "US"))).homeMore("page2")
            assertEquals(listOf("Long listens"), more.shelves.map { it.title })
            assertEquals("page4", more.continuation)
            assertEquals("page2", server.takeRequest().requestUrl!!.queryParameter("continuation"))
            assertEquals("page3", server.takeRequest().requestUrl!!.queryParameter("continuation"))
        } finally {
            server.shutdown()
        }
    }

    private fun songShelf(title: String) = """{"musicCarouselShelfRenderer": {
        "header": {"musicCarouselShelfBasicHeaderRenderer": {"title": {"runs": [{"text": "$title"}]}}},
        "contents": [{"musicTwoRowItemRenderer": {
            "title": {"runs": [{"text": "A song"}]},
            "navigationEndpoint": {"watchEndpoint": {"videoId": "vidASong"}}
        }}]
    }}"""

    private fun homePage(vararg shelves: String): JsonObject =
        Json.parseToJsonElement("""{"contents": {"sectionListRenderer": {"contents": [${shelves.joinToString()}]}}}""").jsonObject

    private fun morePage(next: String, vararg shelves: String) = """{"continuationContents": {"sectionListContinuation": {
        "contents": [${shelves.joinToString()}],
        "continuations": [{"nextContinuationData": {"continuation": "$next"}}]
    }}}"""

    @Test
    fun `album page fills track artists, cover and album from the header`() {
        val page = BrowseParsers.album(load("album.json"), "MPREb_heis")
        assertEquals("Heis", page.album.title)
        assertEquals("UCrema", page.album.artists.single().id)
        assertEquals(2024, page.album.year)
        assertEquals("OLAK5uy_heisAlbum", page.playlistId)
        assertEquals("The second album.", page.description)
        assertEquals(2, page.songs.size)
        val first = page.songs[0]
        assertEquals("March Am", first.title)
        assertEquals(169_000L, first.durationMs)
        assertEquals("Rema", first.artistsText)
        assertEquals("MPREb_heis", first.album?.id)
        assertEquals("https://lh3.example/heis=w544-h544", first.thumbnailUrl)
        assertEquals(listOf("MPREb_heisDeluxe"), page.otherVersions.map { it.id })
    }

    @Test
    fun `artist page has top songs, shelves and radio`() {
        val page = BrowseParsers.artist(load("artist.json"), "UCrema")
        assertEquals("Rema", page.artist.name)
        assertEquals("4.1M", page.artist.subtitle)
        assertEquals("RDEMremaRadio", page.radioPlaylistId)
        assertEquals("RDAOremaShuffle", page.shufflePlaylistId)
        assertEquals(listOf("vidCalmDown", "vidCharm"), page.topSongs.map { it.id })
        assertEquals("Rave & Roses", page.topSongs[0].album?.title)
        assertEquals("VLOLAKremaAllSongs", page.topSongsMoreId)
        assertEquals(listOf("Albums", "Singles"), page.shelves.map { it.title })
        val single = (page.shelves[1].items.single() as SongItem).song
        assertEquals("Rema", single.artistsText) // "Song" type label skipped
    }

    @Test
    fun `playlist page reads header, rows and continuation`() {
        val page = BrowseParsers.playlist(load("playlist.json"), "PLafro")
        assertEquals("Afrobeats Hits", page.playlist.title)
        assertEquals("YouTube Music", page.author)
        assertEquals("150 songs • 8 hours", page.subtitle)
        assertEquals(listOf("vidEssence1", "vidLastLast"), page.songs.map { it.id })
        assertEquals(248_000L, page.songs[0].durationMs)
        assertEquals("playlistPage2", page.continuation)

        val (more, token) = BrowseParsers.playlistContinuation(load("playlist_continuation.json"))
        assertEquals(listOf("vidPeru"), more.map { it.id })
        assertNull(token)
    }

    @Test
    fun `moods grid and a mood page`() {
        val sections = BrowseParsers.moods(load("moods.json"))
        assertEquals(listOf("Moods & moments", "Genres"), sections.map { it.title })
        val chill = sections[0].categories[0]
        assertEquals("Chill", chill.title)
        assertEquals(4280193279L, chill.color)
        assertEquals("chillParams", chill.params)
        assertNull(sections[0].categories[1].color)

        val page = BrowseParsers.moodPage(load("mood_page.json"))
        assertEquals("Chill", page.title)
        assertEquals("PLchillafro", (page.shelves.single().items.single() as PlaylistItem).playlist.id)
    }

    @Test
    fun `comments start from the comment section, the panel, or are off`() {
        val ready = CommentParsers.start(load("watch_comments.json")) as CommentsStart.Ready
        assertEquals("commentsFirstToken", ready.token)
        assertEquals("1.2K", ready.countText)

        val panel = CommentParsers.start(load("watch_comments_panel.json")) as CommentsStart.Ready
        assertEquals("panelToken", panel.token)
        assertEquals("845", panel.countText)

        assertEquals(CommentsStart.TurnedOff, CommentParsers.start(load("watch_comments_off.json")))
    }

    @Test
    fun `newer comment format reads entities, moments, sorts and replies`() {
        val page = CommentParsers.page(load("comments_page.json"), videoId = "vidCalmDown")
        assertEquals("1,234", page.countText)
        assertEquals("sortTopToken", page.sortTokens[CommentSort.Top])
        assertEquals("sortNewestToken", page.sortTokens[CommentSort.Newest])
        assertEquals("commentsPage2", page.continuation)
        assertEquals(2, page.comments.size) // the one without an entity is skipped

        val first = page.comments[0]
        assertEquals("Ugx1", first.id)
        assertEquals("@ama", first.authorName)
        assertEquals("UCama", first.authorChannelId)
        assertEquals(141_000L, first.momentMs)
        assertEquals("1.2K", first.likeCountText)
        assertEquals(14, first.replyCount)
        assertEquals("repliesToken1", first.repliesToken)
        assertTrue(first.isPinned)

        val second = page.comments[1]
        assertNull(second.momentMs)
        assertNull(second.likeCountText)
        assertNull(second.repliesToken)
    }

    @Test
    fun `older comment format, and a link to another video is not a moment`() {
        val page = CommentParsers.page(load("comments_page_old.json"), videoId = "vidCalmDown")
        val c = page.comments.single()
        assertEquals("@esi", c.authorName)
        assertEquals("UCesi", c.authorChannelId)
        assertEquals(45_000L, c.momentMs)
        assertEquals("57", c.likeCountText)
        assertEquals(3, c.replyCount)
        assertEquals("repliesOld", c.repliesToken)
        assertEquals("commentsPage3", page.continuation)
    }

    @Test
    fun `replies page`() {
        val page = CommentParsers.page(load("comments_replies.json"), videoId = "vidCalmDown")
        assertEquals(listOf("Same here"), page.comments.map { it.text })
        assertEquals("moreReplies", page.continuation)
    }

    @Test
    fun `moments at the start of text, and counts`() {
        assertEquals(141_000L, CommentParsers.leadingMomentMs("2:21 the drop"))
        assertEquals(3_930_000L, CommentParsers.leadingMomentMs("1:05:30 wow"))
        assertNull(CommentParsers.leadingMomentMs("at 2:21 the drop"))
        assertNull(CommentParsers.leadingMomentMs("2:99 nope"))
        assertEquals(1200, CommentParsers.parseCount("1.2K"))
        assertEquals(14, CommentParsers.parseCount("14"))
        assertEquals(3_000_000, CommentParsers.parseCount("3M"))
    }

    @Test
    fun `charts page gives its chart playlists shelf by shelf, without artists`() {
        val shelves = BrowseParsers.chartShelves(load("charts.json"))
        assertEquals(2, shelves.size)
        assertEquals(
            listOf(
                "Top 100 Live Performances - United States",
                "Trending 20 United States",
                "Daily Top Music Videos - United States",
                "Top 100 Music Videos United States",
            ),
            shelves[0].map { it.title },
        )
        assertTrue(shelves[0][1].id.startsWith("OLAK5uy_"))
        assertEquals("Top 50 Rock Music Videos United States", shelves[1].single().title)
    }

    @Test
    fun `trending picks Trending 20 by its id, else the first video chart that isn't live`() {
        val shelves = BrowseParsers.chartShelves(load("charts.json"))
        assertEquals("Trending 20 United States", BrowseParsers.trendingChart(shelves)?.title)

        // Global and countries without Trending 20, with the titles in another language.
        val live = Playlist("PLlive", "Top 100 des prestations live - Monde")
        val daily = Playlist("PLdaily", "Top quotidien des clips musicaux - Monde")
        val top = Playlist("PLtop", "Top 100 des clips musicaux Monde")
        assertEquals("PLdaily", BrowseParsers.trendingChart(listOf(listOf(live, daily, top)))?.id)
        assertEquals("PLlive", BrowseParsers.trendingChart(listOf(listOf(live)))?.id)
        assertNull(BrowseParsers.trendingChart(emptyList()))
    }
}
