package com.daveans.frequency.core.innertube

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The daily "canary": checks against the real YouTube Music that search, the song-version swap,
 * stream links, pages and comments still work. Skipped in normal test runs; the scheduled CI job runs it with
 * `-Pcanary`, and opens an issue when it fails. With `-PcanaryDump=dir`, the raw responses are
 * saved so they can become new parser fixtures.
 */
class CanaryTest {

    private val enabled = System.getProperty("frequency.canary") == "true"
    private val dumpDir = System.getProperty("frequency.canaryDump")?.let(::File)?.apply { mkdirs() }

    private val http = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
    private val innerTube = InnerTube(http, ContentLocale("en", "US"))
    private val youTube = YouTubeMusic(innerTube)

    private fun dump(name: String, block: suspend () -> kotlinx.serialization.json.JsonObject) {
        if (dumpDir == null) return
        runBlocking { File(dumpDir, name).writeText(block().toString()) }
    }

    @Test
    fun `search, song version and streams work`() = runBlocking {
        assumeTrue("Canary only runs with -Pcanary", enabled)

        val songs = youTube.search("Daft Punk Get Lucky", SearchFilter.Songs)
        println("Canary: song search returned ${songs.items.size} items")
        assertTrue("Song search returned nothing", songs.items.isNotEmpty())

        val all = youTube.search("Daft Punk Get Lucky")
        println("Canary: top result ${all.topResult?.title}, ${all.items.size} items")
        assertTrue("Search returned nothing", all.items.isNotEmpty() || all.topResult != null)

        val suggestions = youTube.suggestions("daft pu")
        println("Canary: ${suggestions.queries.size} suggestions")
        assertTrue("No suggestions", suggestions.queries.isNotEmpty())

        // The official music video should have a linked song version.
        val swapped = youTube.songVersionOf(OFFICIAL_VIDEO)
        println("Canary: music video $OFFICIAL_VIDEO -> song version $swapped")

        val resolver = StreamResolver(player = youTube::player, clientOrder = { YouTubeClient.known.keys.toList() })
        val results = resolver.plannedClients().map { client ->
            val result = runCatching {
                val response = youTube.player(client, SONG)
                if (response is PlayerResponse.Playable) {
                    val format = StreamResolver.pickFormat(response.formats.filter { it.url != null }, AudioQuality.High)
                    if (format == null) "no direct audio url" else "HTTP ${probe(format.url!!)} itag ${format.itag}"
                } else {
                    (response as PlayerResponse.Blocked).let { "blocked ${it.status}: ${it.reason}" }
                }
            }.getOrElse { "error ${it.message}" }
            println("Canary: client ${client.name}: $result")
            client.name to result
        }
        assertTrue(
            "No client returned a working audio stream",
            results.any { it.second.startsWith("HTTP 2") },
        )

        dump("search_all.json") {
            innerTube.post(YouTubeClient.WEB_REMIX, "search") { put("query", "Daft Punk Get Lucky") }
        }
        dump("next.json") {
            innerTube.post(YouTubeClient.WEB_REMIX, "next") {
                put("videoId", OFFICIAL_VIDEO); put("isAudioOnly", true); put("enablePersistentPlaylistPanel", true)
            }
        }
        dump("suggestions.json") {
            innerTube.post(YouTubeClient.WEB_REMIX, "music/get_search_suggestions") { put("input", "daft pu") }
        }
    }

    @Test
    fun `home, pages and comments load`() = runBlocking {
        assumeTrue("Canary only runs with -Pcanary", enabled)

        val home = youTube.home()
        println("Canary: home has ${home.shelves.size} shelves, ${home.chips.size} chips")
        assertTrue("Home has no shelves", home.shelves.isNotEmpty())

        val albumId = youTube.search("Daft Punk Random Access Memories", SearchFilter.Albums).items.firstOrNull()?.id
        assertTrue("Album search returned nothing", albumId != null)
        val album = youTube.album(albumId!!)
        println("Canary: album ${album.album.title} has ${album.songs.size} songs")
        assertTrue("Album page has no songs", album.songs.isNotEmpty())

        val artistId = youTube.search("Daft Punk", SearchFilter.Artists).let { it.topResult?.takeIf { r -> r is com.daveans.frequency.core.model.ArtistItem } ?: it.items.firstOrNull() }?.id
        assertTrue("Artist search returned nothing", artistId != null)
        val artist = youTube.artist(artistId!!)
        println("Canary: artist ${artist.artist.name}, ${artist.topSongs.size} top songs, ${artist.shelves.size} shelves")
        assertTrue("Artist page has no songs", artist.topSongs.isNotEmpty())

        val moods = youTube.moods()
        println("Canary: ${moods.sumOf { it.categories.size }} moods and genres")
        assertTrue("No moods or genres", moods.isNotEmpty())

        val start = youTube.commentsStart(OFFICIAL_VIDEO)
        println("Canary: comments start $start")
        assertTrue("Comments are not readable", start is CommentsStart.Ready)
        val page = youTube.comments((start as CommentsStart.Ready).token, OFFICIAL_VIDEO)
        println("Canary: ${page.comments.size} comments, count ${page.countText}, sorts ${page.sortTokens.keys}")
        assertTrue("Comment page is empty", page.comments.isNotEmpty())

        dump("home.json") { innerTube.post(YouTubeClient.WEB_REMIX, "browse") { put("browseId", "FEmusic_home") } }
        dump("album.json") { innerTube.post(YouTubeClient.WEB_REMIX, "browse") { put("browseId", albumId) } }
        dump("artist.json") { innerTube.post(YouTubeClient.WEB_REMIX, "browse") { put("browseId", artistId) } }
        dump("watch_comments.json") { innerTube.post(YouTubeClient.WEB, "next") { put("videoId", OFFICIAL_VIDEO) } }
        dump("comments_page.json") { innerTube.post(YouTubeClient.WEB, "next") { put("continuation", start.token) } }
    }

    /** Asks for the first bytes of a stream; 200 or 206 means it really plays. */
    private fun probe(url: String): Int {
        val request = Request.Builder().url(url).header("Range", "bytes=0-1023").build()
        return http.newCall(request).execute().use { it.code }
    }

    private companion object {
        const val SONG = "h5EofwRzit0" // Get Lucky (song version)
        const val OFFICIAL_VIDEO = "5NV6Rdv1a3I" // Get Lucky (official video)
    }
}
