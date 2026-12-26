package com.daveans.frequency.core.innertube

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LyricsTest {

    private fun load(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/responses/$name")!!.readText()).jsonObject

    @Test
    fun `lrc lines are read with times, repeats, offsets and word timings`() {
        val lines = Lrc.parse(
            """
            [ar:Someone]
            [offset:+500]
            [00:12.30]Hello
            [00:05.5][00:20.00]Chorus <00:05.60>line
            [01:02.345]Last
            no time here
            """.trimIndent(),
        )
        assertEquals(listOf(5_000L, 11_800L, 19_500L, 61_845L), lines.map { it.timeMs })
        assertEquals(listOf("Chorus line", "Hello", "Chorus line", "Last"), lines.map { it.text })
    }

    @Test
    fun `current line is the last one that started`() {
        val lines = listOf(LyricLine(1_000, "a"), LyricLine(5_000, "b"), LyricLine(9_000, "c"))
        assertEquals(-1, Lrc.currentIndex(lines, 500))
        assertEquals(0, Lrc.currentIndex(lines, 1_000))
        assertEquals(1, Lrc.currentIndex(lines, 8_999))
        assertEquals(2, Lrc.currentIndex(lines, 60_000))
    }

    @Test
    fun `youtube lyrics tab and text are read`() {
        assertEquals("MPLYt_abc", Parsers.next(load("next_with_lyrics.json")).lyricsBrowseId)
        val lyrics = LyricsParsers.youTube(load("lyrics_browse.json"))!!
        assertEquals("First line\nSecond line", lyrics.plain)
        assertEquals("LyricFind", lyrics.source)
        assertNull(lyrics.synced)
    }

    @Test
    fun `lrclib exact match is used, and search fills in when it has no synced lines`() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!
                return when (path.encodedPath) {
                    "/api/get" -> if (path.queryParameter("track_name") == "Synced") {
                        MockResponse().setBody("""{"plainLyrics":"x","syncedLyrics":"[00:01.00]One\n[00:02.00]Two","duration":200}""")
                    } else {
                        MockResponse().setBody("""{"plainLyrics":"Only plain","syncedLyrics":null,"duration":200}""")
                    }
                    "/api/search" -> MockResponse().setBody(
                        """[{"duration":120,"syncedLyrics":"[00:09.00]Wrong length"},
                           {"duration":201,"syncedLyrics":"[00:03.00]Found"}]""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        val lrclib = LrcLib(OkHttpClient(), server.url("/").toString().trimEnd('/'))
        val synced = lrclib.find("Synced", "A", "Album", 200_000)!!
        assertEquals(listOf("One", "Two"), synced.synced!!.map { it.text })
        val searched = lrclib.find("Plain", "A", null, 200_000)!!
        assertEquals(listOf("Found"), searched.synced!!.map { it.text })
        assertEquals(LrcLib.SOURCE, searched.source)
        assertTrue(server.requestCount >= 3)
        server.shutdown()
    }

    @Test
    fun `lyricsfile words are placed in their line, and long breaks are empty lines`() {
        val lines = Lyricsfile.parse(LYRICSFILE)!!
        assertEquals(listOf("You are here, moving", "", "igbo-oh"), lines.map { it.text })
        assertEquals(listOf(1_000L, 6_000L, 11_000L), lines.map { it.timeMs })
        val first = lines[0]
        assertEquals(listOf("You", "are", "here,", "moving"), first.words.map { first.text.substring(it.start, it.end) })
        // To the next word; a pause isn't part of a word; the last one goes to the end of the line.
        assertEquals(listOf(1_400L, 1_700L, 3_200L, 6_000L), first.words.map { it.endMs })
        assertEquals(listOf(0 to 5, 5 to 7), lines[2].words.map { it.start to it.end })
        assertEquals("a word's own end counts", 11_250L, lines[2].words[0].endMs)
    }

    @Test
    fun `a lyricsfile that can't be trusted is left alone`() {
        assertNull("a newer format", Lyricsfile.parse(LYRICSFILE.replace("'1.0'", "'2.0'")))
        assertNull(Lyricsfile.parse("lines: ["))
        assertNull(Lyricsfile.parse(""))
        val mixedUp = Lyricsfile.parse(LYRICSFILE.replace("text: moving", "text: something else"))!!
        assertTrue("the line stays, without words", mixedUp[0].text.startsWith("You") && mixedUp[0].words.isEmpty())
    }

    /** One server, answering `/api/get` and `/api/search` with what a test wants. */
    private fun withLrcLib(exact: () -> MockResponse, search: () -> MockResponse, test: suspend (LrcLib, MockWebServer) -> Unit) = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = if (request.requestUrl!!.encodedPath == "/api/get") exact() else search()
        }
        server.start()
        try {
            test(LrcLib(OkHttpClient(), server.url("/").toString().trimEnd('/')), server)
        } finally {
            server.shutdown()
        }
    }

    private fun row(title: String, artist: String, duration: Int, words: Boolean): String {
        val file = Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(LYRICSFILE))
        return """{"trackName":"$title","artistName":"$artist","duration":$duration,"hasWordSync":$words,
            "syncedLyrics":"[00:01.00]Line of $duration","lyricsfile":$file}"""
    }

    @Test
    fun `words come from another copy of the same song, never from another take`() {
        fun search(vararg rows: String) = { MockResponse().setBody(rows.joinToString(",", "[", "]")) }
        val exact = { MockResponse().setBody(row("Song", "Ama", 200, words = false)) }
        withLrcLib(exact, search(row("Song (Remix)", "Ama", 200, true), row("Song", "Ama", 230, true), row("Song", "Kofi", 200, true))) { lrclib, _ ->
            val lyrics = lrclib.find("Song", "Ama", null, 200_000)!!
            assertFalse(lyrics.hasWords)
            assertEquals("Line of 200", lyrics.synced!!.single().text)
        }
        withLrcLib(exact, search(row("SONG (feat. Kofi)", "Ama, Kofi", 201, true))) { lrclib, _ ->
            assertTrue(lrclib.find("Song", "Ama", null, 200_000)!!.hasWords)
        }
        withLrcLib({ MockResponse().setBody(row("Song", "Ama", 200, words = true)) }, search()) { lrclib, server ->
            assertTrue(lrclib.find("Song", "Ama", null, 200_000)!!.hasWords)
            assertEquals("no second request when the first has them", 1, server.requestCount)
        }
    }

    @Test
    fun `asked to slow down, lrclib is left alone and the lines in hand are kept`() {
        val slowDown = { MockResponse().setResponseCode(429).setHeader("Retry-After", "60") }
        withLrcLib({ MockResponse().setBody(row("Song", "Ama", 200, words = false)) }, slowDown) { lrclib, server ->
            val lyrics = lrclib.find("Song", "Ama", null, 200_000)!!
            assertTrue(lyrics.unfinished && lyrics.synced != null)
            assertThrows(IOException::class.java) { runBlocking { lrclib.find("Song", "Ama", null, 200_000) } }
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `piped audio streams become formats the picker understands`() {
        val root = Json.parseToJsonElement(
            """{"audioStreams":[
                {"url":"https://p/1","mimeType":"audio/webm","codec":"opus","bitrate":160000,"itag":251},
                {"url":"https://p/2","mimeType":"audio/mp4","codec":"mp4a.40.2","bitrate":128000,"itag":140,"contentLength":123}
            ]}""",
        ).jsonObject
        val formats = PipedSource.parse(root)
        assertEquals(251, StreamResolver.pickFormat(formats, AudioQuality.High)!!.itag)
        assertEquals(140, StreamResolver.pickFormat(formats, AudioQuality.Normal)!!.itag)
        assertEquals("https://pipedapi.example.org", PipedSource.normalize(" pipedapi.example.org/ "))
        assertNull(PipedSource.normalize("  "))
    }

    private companion object {
        val LYRICSFILE = """
            version: '1.0'
            metadata:
              title: Song
            lines:
            - text: You are here, moving
              start_ms: 1000
              end_ms: 6000
              words:
              - text: 'You '
                start_ms: 1100
              - text: 'are '
                start_ms: 1400
              - text: 'here, '
                start_ms: 1700
              - text: moving
                start_ms: 5000
            - text: igbo-oh
              start_ms: 11000
              end_ms: 12000
              words:
              - text: igbo-
                start_ms: 11000
                end_ms: 11250
              - text: oh
                start_ms: 11500
        """.trimIndent()
    }
}
