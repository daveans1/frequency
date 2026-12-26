package com.daveans.frequency

import com.daveans.frequency.feature.settings.ReleaseNote
import com.daveans.frequency.feature.settings.ReleaseNoteKind
import com.daveans.frequency.feature.settings.UpdateError
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.file.Files

class UpdateClientTest {
    private lateinit var server: MockWebServer
    private lateinit var dir: File

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        dir = Files.createTempDirectory("updates").toFile()
    }

    @After
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun client(pauses: MutableList<Long> = mutableListOf()) = UpdateClient(
        OkHttpClient(),
        apiUrl = server.url("/api/latest").toString(),
        webUrl = server.url("/releases/latest").toString(),
        downloadBase = server.url("/releases/download").toString().trimEnd('/'),
        rawBase = server.url("/raw").toString(),
        pause = { pauses += it },
    )

    private fun serve(handler: (RecordedRequest) -> MockResponse) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = handler(request)
        }
    }

    private val release = """
        {"tag_name":"v0.1.36","body":"- Improved: Faster updates\n- Fixed: Covers","html_url":"https://example.com/tag",
         "assets":[{"name":"frequency-v0.1.36.apk","size":1234,"browser_download_url":"https://example.com/a.apk"}]}
    """.trimIndent()

    private val changelog = """
        ## 0.1.37
        - New: Not out yet

        ## 0.1.36
        - Improved: Faster updates

        ## 0.1.35
        - New: Colour styles

        ## 0.1.34
        - New: Already installed
    """.trimIndent()

    @Test
    fun `notes cover every version since the installed one`() = runBlocking {
        serve { request ->
            when (request.path) {
                "/api/latest" -> MockResponse().setBody(release)
                "/raw/v0.1.36/CHANGELOG.md" -> MockResponse().setBody(changelog)
                else -> MockResponse().setResponseCode(500)
            }
        }
        val update = client().latest("0.1.34-preview")!!
        assertEquals(
            listOf(
                ReleaseNote(ReleaseNoteKind.Improved, "Faster updates"),
                ReleaseNote(ReleaseNoteKind.New, "Colour styles"),
            ),
            update.notes,
        )
        assertEquals("0.1.34", update.notesSince)
    }

    @Test
    fun `without the changelog the release's own notes are used`() = runBlocking {
        serve { if (it.path == "/api/latest") MockResponse().setBody(release) else MockResponse().setResponseCode(404) }
        val update = client().latest("0.1.35")!!
        assertEquals("0.1.36", update.versionName)
        assertEquals(
            listOf(ReleaseNote(ReleaseNoteKind.Improved, "Faster updates"), ReleaseNote(ReleaseNoteKind.Fixed, "Covers")),
            update.notes,
        )
        assertNull(update.notesSince)
        assertEquals(1234L, update.sizeBytes)
        assertEquals("https://example.com/a.apk", update.apkUrl)
    }

    @Test
    fun `nothing newer is no update`() = runBlocking {
        serve { MockResponse().setBody(release) }
        assertNull(client().latest("0.1.36"))
    }

    @Test
    fun `a rate-limited API falls back to the release page redirect`() = runBlocking {
        serve { request ->
            when (request.path) {
                "/api/latest" -> MockResponse().setResponseCode(403).setBody("""{"message":"API rate limit exceeded"}""")
                "/releases/latest" -> MockResponse().setResponseCode(302)
                    .setHeader("Location", "https://github.com/daveans1/frequency/releases/tag/v0.1.36")
                "/raw/v0.1.36/CHANGELOG.md" -> MockResponse().setBody(changelog)
                else -> MockResponse().setResponseCode(500)
            }
        }
        val update = client().latest("0.1.35")!!
        assertEquals("0.1.36", update.versionName)
        assertEquals(listOf(ReleaseNote(ReleaseNoteKind.Improved, "Faster updates")), update.notes)
        assertEquals(server.url("/releases/download/v0.1.36/frequency-v0.1.36.apk").toString(), update.apkUrl)
        assertEquals("https://github.com/daveans1/frequency/releases/tag/v0.1.36", update.pageUrl)
    }

    @Test
    fun `a failed round is tried again after a pause`() = runBlocking {
        var calls = 0
        serve {
            calls++
            if (calls <= 2) MockResponse().setResponseCode(502) else MockResponse().setBody(release)
        }
        val pauses = mutableListOf<Long>()
        val update = client(pauses).latest("0.1.35")
        assertEquals("0.1.36", update?.versionName)
        assertEquals(listOf(2_000L), pauses)
    }

    @Test
    fun `when every try fails the last error comes out`() {
        serve { MockResponse().setResponseCode(503) }
        val pauses = mutableListOf<Long>()
        try {
            runBlocking { client(pauses).latest("0.1.35") }
            fail("expected an error")
        } catch (e: UpdateClient.HttpError) {
            assertEquals(503, e.code)
        }
        // Three rounds of both sources, with a pause between rounds.
        assertEquals(6, server.requestCount)
        assertEquals(listOf(2_000L, 5_000L), pauses)
    }

    private val apk = ByteArray(200_000) { (it % 251).toByte() }

    /** Serves [apk] with range support, like GitHub's download host. */
    private fun rangeResponse(request: RecordedRequest): MockResponse {
        val range = request.getHeader("Range") ?: return MockResponse().setBody(Buffer().write(apk))
        val start = range.removePrefix("bytes=").substringBefore('-').toInt()
        if (start >= apk.size) {
            return MockResponse().setResponseCode(416).setHeader("Content-Range", "bytes */${apk.size}")
        }
        return MockResponse().setResponseCode(206)
            .setHeader("Content-Range", "bytes $start-${apk.size - 1}/${apk.size}")
            .setBody(Buffer().write(apk, start, apk.size - start))
    }

    @Test
    fun `a download carries on from what came down before`() = runBlocking {
        val partial = File(dir, "a.apk.part").apply { writeBytes(apk.copyOfRange(0, 50_000)) }
        serve(::rangeResponse)
        var lastTotal: Long? = null
        client().download(server.url("/a.apk").toString(), partial) { _, total -> lastTotal = total }
        assertEquals("bytes=50000-", server.takeRequest().getHeader("Range"))
        assertArrayEquals(apk, partial.readBytes())
        assertEquals(apk.size.toLong(), lastTotal)
    }

    @Test
    fun `a dropped connection keeps what came down, and the next try finishes it`() = runBlocking {
        val partial = File(dir, "a.apk.part")
        var first = true
        serve { request ->
            if (first) {
                first = false
                // Cut off part way through the body.
                MockResponse().setBody(Buffer().write(apk)).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
            } else {
                rangeResponse(request)
            }
        }
        val url = server.url("/a.apk").toString()
        try {
            client().download(url, partial) { _, _ -> }
            fail("expected the first try to fail")
        } catch (_: IOException) {
        }
        val kept = partial.length()
        assertTrue("kept $kept bytes", kept in 1 until apk.size)

        client().download(url, partial) { _, _ -> }
        server.takeRequest()
        assertEquals("bytes=$kept-", server.takeRequest().getHeader("Range"))
        assertArrayEquals(apk, partial.readBytes())
    }

    @Test
    fun `a server without range support starts over`() = runBlocking {
        val partial = File(dir, "a.apk.part").apply { writeBytes(ByteArray(10_000) { 7 }) }
        serve { MockResponse().setBody(Buffer().write(apk)) }
        client().download(server.url("/a.apk").toString(), partial) { _, _ -> }
        assertArrayEquals(apk, partial.readBytes())
    }

    @Test
    fun `a file that is already whole is done`() = runBlocking {
        val partial = File(dir, "a.apk.part").apply { writeBytes(apk) }
        serve(::rangeResponse)
        var done = 0L
        client().download(server.url("/a.apk").toString(), partial) { d, _ -> done = d }
        assertEquals(apk.size.toLong(), done)
        assertArrayEquals(apk, partial.readBytes())
    }

    @Test
    fun `release page locations give the tag`() {
        assertEquals("v0.1.36", UpdateClient.tagFromLocation("https://github.com/daveans1/frequency/releases/tag/v0.1.36"))
        assertEquals("v0.1.36", UpdateClient.tagFromLocation("/daveans1/frequency/releases/tag/v0.1.36?x=1"))
        assertNull(UpdateClient.tagFromLocation("https://github.com/daveans1/frequency/releases"))
    }

    @Test
    fun `content ranges are read`() {
        assertEquals(100L to 200L, UpdateClient.parseContentRange("bytes 100-199/200"))
        assertEquals(-1L to 200L, UpdateClient.parseContentRange("bytes */200"))
        assertEquals(0L to null, UpdateClient.parseContentRange("bytes 0-9/*"))
        assertNull(UpdateClient.parseContentRange(null))
    }

    @Test
    fun `errors say offline only when the phone is offline`() {
        assertEquals(UpdateError.Offline, UpdateClient.classify(IOException(), online = false))
        assertEquals(UpdateError.Slow, UpdateClient.classify(SocketTimeoutException(), online = true))
        assertEquals(UpdateError.Slow, UpdateClient.classify(IOException(SocketTimeoutException()), online = true))
        assertEquals(UpdateError.Unreachable, UpdateClient.classify(UpdateClient.HttpError(403), online = true))
    }

    @Test
    fun `versions compare by number`() {
        assertTrue(UpdateClient.isNewer("v0.1.36", "0.1.35"))
        assertTrue(UpdateClient.isNewer("v0.2.0", "0.1.35-preview"))
        assertTrue(!UpdateClient.isNewer("v0.1.35", "0.1.35"))
    }
}
