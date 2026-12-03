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
    fun `a client that fails twice is skipped for a while`() = runTest {
        var time = 0L
        val resolver = StreamResolver(
            player = { client, id -> if (client.name == "VISIONOS") throw InnerTubeException("down", 403) else playable(id) },
            clientOrder = { order },
            now = { time },
        )
        resolver.reportPlaybackFailure("VISIONOS")
        resolver.reportPlaybackFailure("VISIONOS")
        assertEquals(listOf("ANDROID_VR", "IOS"), resolver.plannedClients().map { it.name })
        time += StreamResolver.UNHEALTHY_FOR_MS + 1
        assertTrue(resolver.plannedClients().any { it.name == "VISIONOS" })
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
    fun `a pinned client is the only one tried`() {
        val resolver = StreamResolver(player = { _, id -> playable(id) }, clientOrder = { order }, pinnedClient = { "ANDROID_VR" })
        assertEquals(listOf("ANDROID_VR"), resolver.plannedClients().map { it.name })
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
}
