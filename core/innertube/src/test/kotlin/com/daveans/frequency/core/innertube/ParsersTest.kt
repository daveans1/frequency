package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.SongItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parser tests against saved responses. The files in resources/responses follow YouTube Music's
 * response shapes; when the canary job records fresh real responses, add them here too.
 */
class ParsersTest {

    private fun load(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/responses/$name")!!.readText()).jsonObject

    @Test
    fun `search finds the top result, songs, videos and albums`() {
        val page = Parsers.searchPage(load("search_songs.json"))

        val top = page.topResult as SongItem
        assertEquals("h5EofwRzit0", top.song.id)
        assertEquals("Daft Punk", top.song.artistsText)
        assertEquals(370_000L, top.song.durationMs)
        assertEquals("https://lh3.example/big", top.song.thumbnailUrl)
        assertFalse(top.song.isVideo)

        assertEquals(3, page.items.size) // the empty row is skipped
        val video = (page.items[0] as SongItem).song
        assertTrue(video.isVideo)
        assertEquals(288_000L, video.durationMs)

        val song = (page.items[1] as SongItem).song
        assertEquals(listOf("Daft Punk", "Pharrell Williams"), song.artists.map { it.name })
        assertEquals("MPREb_ram", song.album?.id)
        assertEquals(353_000L, song.durationMs)

        val album = (page.items[2] as AlbumItem).album
        assertEquals(2013, album.year)
        assertEquals("Daft Punk", album.artists.single().name)

        assertEquals("CONT_TOKEN", page.continuation)
    }

    @Test
    fun `player picks audio formats only`() {
        val result = Parsers.player(load("player_ok.json"), "h5EofwRzit0") as PlayerResponse.Playable
        assertEquals(listOf(140, 249, 251), result.formats.map { it.itag })
        assertEquals(-6.5, result.loudnessDb!!, 0.001)
        assertEquals(21540L, result.expiresInSeconds)
        assertEquals(369_000L, result.durationMs)
    }

    @Test
    fun `player keeps video formats apart, for music videos`() {
        val result = Parsers.player(load("player_ok.json"), "h5EofwRzit0") as PlayerResponse.Playable
        assertEquals(listOf(137), result.videoFormats.map { it.itag })
        assertTrue(result.videoFormats.single().isAvc)
    }

    @Test
    fun `age restriction is recognised`() {
        val result = Parsers.player(load("player_login_required.json"), "x") as PlayerResponse.Blocked
        assertTrue(result.isAgeRestricted)
        assertFalse(result.isRemoved)
    }

    @Test
    fun `next links a music video to its song version`() {
        val page = Parsers.next(load("next.json"))
        assertEquals(2, page.items.size)
        val video = page.items[0]
        assertTrue(video.isVideo)
        assertEquals("h5EofwRzit0", video.songVersionId)
        assertNull(page.items[1].songVersionId)
        assertEquals("Daft Punk", page.items[1].artistsText)
        assertEquals("RADIO_CONT", page.continuation)
    }

    @Test
    fun `suggestions read both query forms`() {
        val s = Parsers.suggestions(load("suggestions.json"))
        assertEquals(listOf("daft punk", "daft punk get lucky"), s.queries)
    }

    @Test
    fun `durations parse`() {
        assertEquals(225_000L, parseDurationMs("3:45"))
        assertEquals(3_723_000L, parseDurationMs("1:02:03"))
        assertNull(parseDurationMs("1B views"))
    }

    @Test
    fun `columns stay apart and play counts are never the artist`() {
        fun row(vararg columns: String) = Json.parseToJsonElement(
            """{"flexColumns": [${
                columns.joinToString(",") { """{"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [$it]}}}""" }
            }], "playlistItemData": {"videoId": "v1"}}""",
        ).jsonObject

        val bare = (Parsers.responsiveItem(row("""{"text": "Title"}""", """{"text": "4:17"}""", """{"text": "4.4M plays"}""")) as SongItem).song
        assertEquals(257_000L, bare.durationMs)
        assertTrue(bare.artists.isEmpty())

        val plain = (Parsers.responsiveItem(row("""{"text": "Title"}""", """{"text": "50 Cent"}, {"text": " • "}, {"text": "3:45"}""", """{"text": "1.2B views"}""")) as SongItem).song
        assertEquals("50 Cent", plain.artistsText)
        assertEquals(225_000L, plain.durationMs)
    }

    @Test
    fun `the All tab reads one-row item sections`() {
        val root = Json.parseToJsonElement(
            """{"contents": {"tabbedSearchResultsRenderer": {"tabs": [{"tabRenderer": {"content": {"sectionListRenderer": {"contents": [
              {"itemSectionRenderer": {"contents": [{"musicResponsiveListItemRenderer": {
                "flexColumns": [
                  {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Godzilla"}]}}},
                  {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Song"}, {"text": " • "},
                    {"text": "Eminem", "navigationEndpoint": {"browseEndpoint": {"browseId": "UCa"}}}]}}},
                  {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "1.5B plays"}]}}}
                ],
                "playlistItemData": {"videoId": "v2"}}}]}},
              {"itemSectionRenderer": {"contents": [{"musicResponsiveListItemRenderer": {
                "flexColumns": [
                  {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "2Pac"}]}}},
                  {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Artist"}, {"text": " • "}, {"text": "51.4M monthly audience"}]}}}
                ],
                "navigationEndpoint": {"browseEndpoint": {"browseId": "UCb", "browseEndpointContextSupportedConfigs":
                  {"browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ARTIST"}}}}}}]}}
            ]}}}}]}}}""",
        ).jsonObject
        val page = Parsers.searchPage(root)
        assertEquals(2, page.items.size)
        assertEquals("Eminem", (page.items[0] as SongItem).song.artistsText)
        assertEquals("2Pac", page.items[1].title)
    }
}
