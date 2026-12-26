package com.daveans.frequency.core.player

import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.innertube.AudioQuality
import com.daveans.frequency.core.innertube.InnerTube
import com.daveans.frequency.core.innertube.StreamResolver
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.UserSettings
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What the player reads, through the real cache and network code, from a stand-in YouTube. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class StreamDataSourceTest {

    /** Opus from the first method, AAC from the second: two files of different sizes. */
    private val opus = ByteArray(300_000) { (it % 251).toByte() }
    private val aac = ByteArray(200_000) { (it % 13).toByte() }

    private val refused = mutableSetOf<String>()
    private val mediaRequests = CopyOnWriteArrayList<String>()

    private val http = OkHttpClient.Builder().addInterceptor { chain -> answer(chain.request()) }.build()

    private fun answer(request: Request): Response {
        val host = request.url.host
        val body = when {
            host == "opus.example" || host == "aac.example" -> {
                mediaRequests += host
                if (host in refused) return response(request, 403, ByteArray(0))
                val file = if (host == "opus.example") opus else aac
                val (from, to) = Regex("bytes=(\\d+)-(\\d*)").find(request.header("Range").orEmpty())
                    ?.destructured?.let { (a, b) -> a.toInt() to (b.toIntOrNull() ?: file.lastIndex) } ?: (0 to file.lastIndex)
                return response(request, 206, file.copyOfRange(from, to + 1))
                    .newBuilder().header("Content-Range", "bytes $from-$to/${file.size}").build()
            }
            request.url.encodedPath.endsWith("/visitor_id") -> """{"responseContext":{"visitorData":"V"}}"""
            request.url.encodedPath.endsWith("/player") -> when (request.header("X-YouTube-Client-Name")) {
                "101" -> playable(251, "https://opus.example/a", "audio/webm; codecs=\\\"opus\\\"", opus.size)
                else -> playable(140, "https://aac.example/a", "audio/mp4; codecs=\\\"mp4a.40.2\\\"", aac.size)
            }
            else -> "{}"
        }
        return response(request, 200, body.toByteArray())
    }

    private fun playable(itag: Int, url: String, mime: String, size: Int) =
        """{"playabilityStatus":{"status":"OK"},"streamingData":{"expiresInSeconds":"21540","adaptiveFormats":[
           {"itag":$itag,"url":"$url","mimeType":"$mime","bitrate":130000,"contentLength":"$size"}]}}"""

    private fun response(request: Request, code: Int, body: ByteArray) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("x")
        .body(body.toResponseBody("application/octet-stream".toMediaType())).build()

    private val music = YouTubeMusic(InnerTube(http))

    private val deps = object : PlaybackDependencies {
        override val okHttpClient = http
        override val youTubeMusic = music
        override val streamResolver = StreamResolver(player = music::player, clientOrder = { listOf("VISIONOS", "IOS_PRODUCER") })
        override val settings = MutableStateFlow(UserSettings())
        override fun currentQuality() = AudioQuality.High
        override val autoplayEnabled = false
        override fun onSongPlayed(song: Song) = Unit
        override fun onDownloadChanged(songId: String, song: Song?, state: DownloadState, bytes: Long) = Unit
        override fun onDownloadRemoved(songId: String) = Unit
    }

    private val streams = StreamDataSourceFactory(RuntimeEnvironment.getApplication(), deps)

    /** Reads [length] bytes of a song from [position], as the player does, or to its end. */
    private fun read(songId: String, position: Long = 0, length: Int = Int.MAX_VALUE): ByteArray {
        val source = streams.create().createDataSource()
        val out = java.io.ByteArrayOutputStream()
        try {
            source.open(DataSpec.Builder().setUri(songUri(songId)).setKey(songId).setPosition(position).build())
            val buffer = ByteArray(8_192)
            while (out.size() < length) {
                val n = source.read(buffer, 0, minOf(buffer.size, length - out.size()))
                if (n < 0) break
                out.write(buffer, 0, n)
            }
        } finally {
            source.close()
        }
        return out.toByteArray()
    }

    @Test
    fun `a song whose first link is refused plays from the next method`() {
        refused += "opus.example"
        assertArrayEquals(aac, read("refused-at-start"))
        assertEquals(listOf("opus.example", "aac.example"), mediaRequests.toList())
    }

    @Test
    fun `a song refused partway never mixes two formats`() {
        val id = "refused-partway"
        assertArrayEquals(opus.copyOf(100_000), read(id, length = 100_000))

        refused += "opus.example"
        assertThrows(FormatChangedException::class.java) { read(id) }

        // The service then drops what was kept, and the song loads whole in the other format.
        streams.forgetCached(id)
        assertArrayEquals(aac, read(id))

        // From the cache alone the next time.
        mediaRequests.clear()
        assertArrayEquals(aac, read(id))
        assertEquals(emptyList<String>(), mediaRequests.toList())
    }

    @Test
    fun `a song goes on from the cache in its own format`() {
        val id = "carried-on"
        read(id, length = 100_000)
        assertArrayEquals(opus, read(id))
    }
}
