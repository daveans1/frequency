package com.daveans.frequency.core.innertube

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class StreamResolverTest {

    private val opus = AudioFormat(251, "https://a/251", null, "audio/webm; codecs=\"opus\"", 160_000, null)
    private val aac = AudioFormat(140, "https://a/140", null, "audio/mp4; codecs=\"mp4a.40.2\"", 130_000, null)
    private fun playable(id: String) = PlayerResponse.Playable(id, listOf(aac, opus), -5.0, 3600, 200_000)

    private val order = listOf("VISIONOS", "ANDROID_VR", "IOS")

    @Test
    fun `falls through broken clients and remembers the one that worked`() = runTest {
        val calls = mutableListOf<String>()
        val resolver = StreamResolver(player = { client, id ->
            calls += client.name
            if (client.name == "IOS") playable(id) else throw InnerTubeException("down", 403)
        }, clientOrder = { order })

        val first = resolver.resolve("song", AudioQuality.High)
        assertEquals("IOS", first.source)
        assertEquals(251, first.format.itag)
        assertEquals(listOf("VISIONOS", "ANDROID_VR", "IOS"), calls)

        calls.clear()
        resolver.resolve("song2", AudioQuality.Normal).also { assertEquals(140, it.format.itag) }
        assertEquals(listOf("IOS"), calls) // last good client first
    }

    @Test
    fun `a client that fails twice goes last for a while`() = runTest {
        var time = 0L
        val resolver = StreamResolver(
            player = { client, id -> if (client.name == "VISIONOS") throw InnerTubeException("down", 403) else playable(id) },
            clientOrder = { order },
            now = { time },
        )
        resolver.reportPlaybackFailure("VISIONOS")
        resolver.reportPlaybackFailure("VISIONOS")
        assertEquals(listOf("ANDROID_VR", "IOS", "VISIONOS"), resolver.plannedClients().map { it.name })
        time += StreamResolver.UNHEALTHY_FOR_MS + 1
        assertEquals(order, resolver.plannedClients().map { it.name })
    }

    @Test
    fun `unknown and signature-only clients from the remote config are ignored`() {
        val resolver = StreamResolver(player = { _, id -> playable(id) }, clientOrder = { listOf("WEB_REMIX", "MADE_UP", "IOS") })
        assertEquals(listOf("IOS"), resolver.plannedClients().map { it.name })
    }

    @Test
    fun `removed songs stop the chain`() = runTest {
        val resolver = StreamResolver(player = { _, _ -> PlayerResponse.Blocked("ERROR", "Video unavailable") }, clientOrder = { order })
        try {
            resolver.resolve("gone", AudioQuality.High)
            fail()
        } catch (e: StreamUnavailableException) {
            assertEquals(StreamUnavailableException.Kind.Removed, e.kind)
        }
    }

    @Test
    fun `the fallback is used when every client fails`() = runTest {
        val resolver = StreamResolver(
            player = { _, _ -> throw InnerTubeException("blocked", 403) },
            clientOrder = { order },
            fallback = object : FallbackStreamSource {
                override suspend fun audioFormats(videoId: String) = listOf(opus)
            },
        )
        assertEquals(StreamResolver.FALLBACK_NAME, resolver.resolve("x", AudioQuality.High).source)
    }

    @Test
    fun `everything failing is reported as blocked`() = runTest {
        val resolver = StreamResolver(player = { _, _ -> throw InnerTubeException("blocked", 403) }, clientOrder = { order })
        try {
            resolver.resolve("x", AudioQuality.High)
            fail()
        } catch (e: StreamUnavailableException) {
            assertEquals(StreamUnavailableException.Kind.Blocked, e.kind)
        }
    }

    @Test
    fun `a picked client goes first and the others follow`() = runTest {
        val resolver = StreamResolver(
            player = { client, id -> if (client.name == "ANDROID_VR") throw InnerTubeException("refused", 403) else playable(id) },
            clientOrder = { order },
            pinnedClient = { "ANDROID_VR" },
        )
        assertEquals(listOf("ANDROID_VR", "VISIONOS", "IOS"), resolver.plannedClients().map { it.name })
        assertEquals("VISIONOS", resolver.resolve("song", AudioQuality.High).source)
    }

    @Test
    fun `clients that failed lately are still tried when nothing else works`() = runTest {
        val resolver = StreamResolver(player = { _, id -> playable(id) }, clientOrder = { order }, fallback = failingFallback)
        order.forEach { name -> repeat(2) { resolver.reportPlaybackFailure(name) } }
        assertEquals("VISIONOS", resolver.resolve("song", AudioQuality.High).source)
    }

    @Test
    fun `the backup library goes before clients that failed lately`() = runTest {
        val resolver = StreamResolver(
            player = { _, id -> playable(id) },
            clientOrder = { order },
            fallback = object : FallbackStreamSource {
                override suspend fun audioFormats(videoId: String) = listOf(opus)
            },
        )
        order.forEach { name -> repeat(2) { resolver.reportPlaybackFailure(name) } }
        assertEquals(StreamResolver.FALLBACK_NAME, resolver.resolve("song", AudioQuality.High).source)
    }

    @Test
    fun `a client whose links are refused goes last, though it keeps answering`() = runTest {
        val resolver = StreamResolver(player = { _, id -> playable(id) }, clientOrder = { order })
        repeat(2) {
            assertEquals("VISIONOS", resolver.resolve("song$it", AudioQuality.High).source)
            resolver.reportPlaybackFailure("VISIONOS")
        }
        assertEquals("ANDROID_VR", resolver.resolve("song3", AudioQuality.High).source)
        // A link that opens clears its name.
        resolver.reportPlaybackWorked("VISIONOS")
        assertTrue(resolver.plannedClients().take(2).any { it.name == "VISIONOS" })
    }

    @Test
    fun `a backup library this phone can't run doesn't stop the chain`() = runTest {
        val resolver = StreamResolver(
            player = { _, _ -> throw InnerTubeException("blocked", 403) },
            clientOrder = { order },
            fallback = object : FallbackStreamSource {
                override suspend fun audioFormats(videoId: String): List<AudioFormat> = throw NoSuchMethodError("too new")
            },
            piped = object : FallbackStreamSource {
                override suspend fun audioFormats(videoId: String) = listOf(aac)
            },
            pipedEnabled = { true },
        )
        assertEquals(StreamResolver.PIPED_NAME, resolver.resolve("x", AudioQuality.High).source)
    }

    @Test
    fun `a song one client doesn't have is asked from the next`() = runTest {
        val resolver = StreamResolver(
            player = { client, id -> if (client.name == "VISIONOS") PlayerResponse.Blocked("ERROR", "Video unavailable") else playable(id) },
            clientOrder = { order },
        )
        assertEquals("ANDROID_VR", resolver.resolve("kids", AudioQuality.High).source)
    }

    @Test
    fun `a song goes on in the format it started in`() = runTest {
        val resolver = StreamResolver(player = { _, id -> playable(id) }, clientOrder = { order })
        assertEquals(140, resolver.resolve("x", AudioQuality.High, preferItag = 140).format.itag)
        assertEquals(251, resolver.resolve("x", AudioQuality.High, preferItag = 999).format.itag)
    }

    private val failingFallback = object : FallbackStreamSource {
        override suspend fun audioFormats(videoId: String): List<AudioFormat> = throw IOException("down")
    }

    @Test
    fun `no connection is reported as a network problem, not a block`() = runTest {
        val calls = mutableListOf<String>()
        var fallbackCalled = false
        val resolver = StreamResolver(
            player = { client, _ -> calls += client.name; throw IOException("timeout") },
            clientOrder = { order },
            fallback = object : FallbackStreamSource {
                override suspend fun audioFormats(videoId: String): List<AudioFormat> {
                    fallbackCalled = true
                    return listOf(opus)
                }
            },
        )
        try {
            resolver.resolve("x", AudioQuality.High)
            fail()
        } catch (e: StreamUnavailableException) {
            assertEquals(StreamUnavailableException.Kind.Network, e.kind)
        }
        // It gives up quickly, and no client is held responsible for the bad connection.
        assertEquals(listOf("VISIONOS", "ANDROID_VR"), calls)
        assertTrue(!fallbackCalled)
        assertEquals(order, resolver.plannedClients().map { it.name })
    }

    @Test
    fun `a dropped connection after YouTube answered still tries the rest`() = runTest {
        val resolver = StreamResolver(
            player = { client, id ->
                when (client.name) {
                    "VISIONOS" -> throw InnerTubeException("refused", 403)
                    "ANDROID_VR" -> throw IOException("reset")
                    else -> playable(id)
                }
            },
            clientOrder = { order },
        )
        assertEquals("IOS", resolver.resolve("x", AudioQuality.High).source)
    }

    private fun video(itag: Int, mime: String, height: Int) =
        VideoFormat(itag, "https://v/$itag", mime, height * 16 / 9, height, height * 2_000, null)

    private val avc360 = video(134, "video/mp4; codecs=\"avc1.4d401e\"", 360)
    private val avc720 = video(136, "video/mp4; codecs=\"avc1.4d401f\"", 720)
    private val avc1080 = video(137, "video/mp4; codecs=\"avc1.640028\"", 1080)
    private val vp9720 = video(247, "video/webm; codecs=\"vp9\"", 720)
    private val av1720 = video(398, "video/mp4; codecs=\"av01.0.05M.08\"", 720)

    @Test
    fun `video picks the tallest H264 within the chosen quality`() {
        val all = listOf(avc360, avc720, avc1080, vp9720, av1720)
        assertEquals(136, StreamResolver.pickVideoFormat(all, 720)?.itag)
        assertEquals(137, StreamResolver.pickVideoFormat(all, 1080)?.itag)
        assertEquals(134, StreamResolver.pickVideoFormat(all, 480)?.itag)
    }

    @Test
    fun `video falls back to VP9, never AV1, and to the smallest when all are taller`() {
        assertEquals(247, StreamResolver.pickVideoFormat(listOf(vp9720, av1720), 720)?.itag)
        assertEquals(null, StreamResolver.pickVideoFormat(listOf(av1720), 720))
        assertEquals(136, StreamResolver.pickVideoFormat(listOf(avc720, avc1080), 360)?.itag)
    }

    @Test
    fun `video takes sound and picture from the same client, skipping clients without pictures`() = runTest {
        val resolver = StreamResolver(
            player = { client, id ->
                if (client.name == "VISIONOS") playable(id) else playable(id).copy(videoFormats = listOf(avc720, avc1080))
            },
            clientOrder = { order },
        )
        val links = resolver.resolveVideo("omv", AudioQuality.Normal, maxHeight = 720)
        assertEquals("ANDROID_VR", links.audio.source)
        assertEquals(140, links.audio.format.itag)
        assertEquals(136, links.video.itag)
        assertEquals("https://v/136", links.videoUrl)
    }

    @Test
    fun `video with no pictures anywhere is reported as blocked`() = runTest {
        val resolver = StreamResolver(player = { _, id -> playable(id) }, clientOrder = { order })
        try {
            resolver.resolveVideo("omv", AudioQuality.High, maxHeight = 720)
            fail()
        } catch (e: StreamUnavailableException) {
            assertEquals(StreamUnavailableException.Kind.Blocked, e.kind)
        }
    }
}
