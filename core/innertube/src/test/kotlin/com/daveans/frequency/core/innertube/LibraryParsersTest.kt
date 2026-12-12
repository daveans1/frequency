package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.PlaylistItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryParsersTest {
    private fun tile(title: String, browseId: String, pageType: String) = """
        {"musicTwoRowItemRenderer": {
          "title": {"runs": [{"text": "$title"}]},
          "subtitle": {"runs": [{"text": "Someone"}]},
          "navigationEndpoint": {"browseEndpoint": {"browseId": "$browseId",
            "browseEndpointContextSupportedConfigs": {"browseEndpointContextMusicConfig": {"pageType": "$pageType"}}}}
        }}"""

    @Test
    fun `a library grid and its continuation are read`() {
        val first = Json.parseToJsonElement(
            """{"contents": {"singleColumnBrowseResultsRenderer": {"tabs": [{"tabRenderer": {"content": {"sectionListRenderer": {"contents": [
              {"gridRenderer": {
                "items": [${tile("Mix", "VLPLmix", "MUSIC_PAGE_TYPE_PLAYLIST")}, ${tile("Road trip", "VLPLroad", "MUSIC_PAGE_TYPE_PLAYLIST")}],
                "continuations": [{"nextContinuationData": {"continuation": "NEXT"}}]
              }}
            ]}}}}]}}}""",
        ).jsonObject
        val (items, token) = BrowseParsers.libraryItems(first)
        assertEquals(listOf("PLmix", "PLroad"), items.map { (it as PlaylistItem).playlist.id })
        assertEquals("NEXT", token)

        val more = Json.parseToJsonElement(
            """{"continuationContents": {"gridContinuation": {"items": [${tile("Rave & Roses", "MPREb_rr", "MUSIC_PAGE_TYPE_ALBUM")}]}}}""",
        ).jsonObject
        val (albums, end) = BrowseParsers.libraryItems(more)
        assertEquals("MPREb_rr", (albums.single() as AlbumItem).album.id)
        assertNull(end)
    }

    @Test
    fun `the playback stats url is read from a player response`() {
        val root = Json.parseToJsonElement(
            """{"playbackTracking": {"videostatsPlaybackUrl": {"baseUrl": "https://s.youtube.com/api/stats/playback?docid=abc&ei=x"}}}""",
        ).jsonObject
        assertEquals("https://s.youtube.com/api/stats/playback?docid=abc&ei=x", Parsers.playbackStatsUrl(root))
        assertNull(Parsers.playbackStatsUrl(Json.parseToJsonElement("{}").jsonObject))
    }

    @Test
    fun `the view count is read from a player response`() {
        val root = Json.parseToJsonElement("""{"videoDetails": {"videoId": "abc", "viewCount": "1234567890"}}""").jsonObject
        assertEquals(1_234_567_890L, Parsers.viewCount(root))
        assertNull(Parsers.viewCount(Json.parseToJsonElement("""{"videoDetails": {}}""").jsonObject))
    }

    @Test
    fun `stats urls are sent to music youtube com`() {
        val root = Json.parseToJsonElement(
            """{"playbackTracking": {"videostatsWatchtimeUrl": {"baseUrl": "https://s.youtube.com/api/stats/watchtime?docid=abc"}}}""",
        ).jsonObject
        val watchtime = Parsers.watchtimeStatsUrl(root)!!
        assertEquals("https://music.youtube.com/api/stats/watchtime?docid=abc", Parsers.toMusicStatsUrl(watchtime))
        assertEquals("https://music.youtube.com/api/stats/playback?x=1", Parsers.toMusicStatsUrl("https://music.youtube.com/api/stats/playback?x=1"))
    }
}
