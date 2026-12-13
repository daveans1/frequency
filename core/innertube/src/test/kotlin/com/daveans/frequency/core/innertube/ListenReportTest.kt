package com.daveans.frequency.core.innertube

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A listen report end to end against a fake YouTube: every request, whatever its host, is sent
 * to a local server that answers like YouTube Music would.
 */
class ListenReportTest {
    private val server = MockWebServer()
    private val requests = mutableListOf<RecordedRequest>()
    private var dataSyncId = "PAGE123||USER456"
    private var loggedOut = false
    private lateinit var music: YouTubeMusic

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val path = request.requestUrl!!.encodedPath
                val context = """"responseContext": {"visitorData": "SIGNED_IN_VISITOR",
                    "mainAppWebResponseContext": {"loggedOut": $loggedOut, "datasyncId": "$dataSyncId"}}"""
                return when {
                    path.endsWith("/account/account_menu") -> MockResponse().setBody("{$context}")
                    path.endsWith("/player") -> MockResponse().setBody(
                        """{$context, "playabilityStatus": {"status": "OK"},
                            "playbackTracking": {
                              "videostatsPlaybackUrl": {"baseUrl": "https://s.youtube.com/api/stats/playback?docid=abc&cpn=old"},
                              "videostatsWatchtimeUrl": {"baseUrl": "https://s.youtube.com/api/stats/watchtime?docid=abc"}}}""",
                    )
                    path.startsWith("/api/stats/") -> MockResponse().setResponseCode(204)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        val http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val original = chain.request()
                val local = original.url.newBuilder()
                    .scheme("http")
                    .host(server.hostName)
                    .port(server.port)
                    .build()
                chain.proceed(original.newBuilder().url(local).header("X-Original-Host", original.url.host).build())
            }
            .build()
        val innerTube = InnerTube(http, ContentLocale("en", "US"))
        innerTube.visitorData = "ANONYMOUS_VISITOR"
        innerTube.cookie = YouTubeCookie("SAPISID=abc/def; SID=xyz")
        music = YouTubeMusic(innerTube)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun recorded(pathPart: String) = synchronized(requests) { requests.filter { pathPart in it.requestUrl!!.encodedPath } }

    @Test
    fun `a listen is reported as the signed-in account`() = runTest {
        val result = music.reportPlay("abc", playedSeconds = 31, lengthSeconds = 200)
        assertEquals(ListenReport.Counted, result)

        // The player request names the account: its sync id, brand page and signed-in visitor.
        val player = recorded("/player").single()
        val body = Json.parseToJsonElement(player.body.readUtf8()).jsonObject
        val context = body["context"]!!.jsonObject
        assertEquals("PAGE123", context["user"]!!.jsonObject["onBehalfOfUser"]!!.jsonPrimitive.content)
        assertEquals("SIGNED_IN_VISITOR", context["client"]!!.jsonObject["visitorData"]!!.jsonPrimitive.content)
        assertEquals("1.20260707.12.00", context["client"]!!.jsonObject["clientVersion"]!!.jsonPrimitive.content)
        assertEquals("PAGE123", player.getHeader("X-Goog-PageId"))
        assertEquals("SIGNED_IN_VISITOR", player.getHeader("X-Goog-Visitor-Id"))
        assertTrue(player.getHeader("Authorization")!!.startsWith("SAPISIDHASH "))

        // The playback report goes to the host YouTube named, signed in, with a fresh cpn.
        val playback = recorded("/api/stats/playback").single()
        assertEquals("s.youtube.com", playback.getHeader("X-Original-Host"))
        val url = playback.requestUrl!!
        assertEquals(1, url.queryParameterValues("cpn").size)
        assertTrue(url.queryParameter("cpn") != "old")
        assertEquals("2", url.queryParameter("ver"))
        assertEquals("WEB_REMIX", url.queryParameter("c"))
        assertEquals("31", url.queryParameter("cmt"))
        assertEquals("abc", url.queryParameter("docid"))
        assertTrue(playback.getHeader("Cookie")!!.contains("SAPISID=abc/def"))
        assertEquals("https://music.youtube.com", playback.getHeader("Origin"))
        assertEquals("PAGE123", playback.getHeader("X-Goog-PageId"))
        assertEquals("SIGNED_IN_VISITOR", playback.getHeader("X-Goog-Visitor-Id"))

        val watchtime = recorded("/api/stats/watchtime").single().requestUrl!!
        assertEquals("31", watchtime.queryParameter("et"))
        assertEquals("200", watchtime.queryParameter("len"))
        assertEquals(url.queryParameter("cpn"), watchtime.queryParameter("cpn"))
    }

    @Test
    fun `a personal account sends its own id and no brand page`() = runTest {
        dataSyncId = "USER456||"
        assertEquals(ListenReport.Counted, music.reportPlay("abc", 40, null))
        val player = recorded("/player").single()
        val context = Json.parseToJsonElement(player.body.readUtf8()).jsonObject["context"]!!.jsonObject
        assertEquals("USER456", context["user"]!!.jsonObject["onBehalfOfUser"]!!.jsonPrimitive.content)
        assertNull(player.getHeader("X-Goog-PageId"))
    }

    @Test
    fun `a signed-out answer is reported, not counted`() = runTest {
        loggedOut = true
        assertEquals(ListenReport.SignedOut, music.reportPlay("abc", 40, 100))
        assertTrue(recorded("/api/stats/").isEmpty())
    }

    @Test
    fun `other requests keep their usual identity`() = runTest {
        music.accountInfo()
        // Learned from the account menu, but only listen reports send it.
        assertEquals("PAGE123||USER456", music.innerTube.identity?.dataSyncId)
        runCatching { music.player(YouTubeClient.WEB_REMIX, "abc") }
        val player = recorded("/player").single()
        assertNull(player.getHeader("X-Goog-PageId"))
        assertEquals("ANONYMOUS_VISITOR", player.getHeader("X-Goog-Visitor-Id"))
    }

    @Test
    fun `signing in as someone else forgets the old account`() = runTest {
        music.accountInfo()
        music.innerTube.cookie = YouTubeCookie("SAPISID=other")
        assertNull(music.innerTube.identity)
    }
}
