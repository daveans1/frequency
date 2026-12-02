package com.daveans.frequency.core.innertube

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
