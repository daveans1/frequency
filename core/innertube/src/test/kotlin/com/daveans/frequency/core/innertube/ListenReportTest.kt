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

    /** The signed-in music player answers UNPLAYABLE with no stats links; [appTracking] says whether app clients give them. */
    private var musicUnplayable = false
    private var appTracking = true
    private var musicPlayerDown = false
    private var statsDown = false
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
                    path.endsWith("/player") && musicPlayerDown && webClient(request) ->
                        MockResponse().setResponseCode(503)
                    path.startsWith("/api/stats/") && statsDown -> MockResponse().setResponseCode(500)
                    path.endsWith("/player") && musicPlayerDown && !webClient(request) ->
                        MockResponse().setBody(
                            """{"playabilityStatus": {"status": "OK"}, "playbackTracking": {
                              "videostatsPlaybackUrl": {"baseUrl": "https://s.youtube.com/api/stats/playback?docid=fromapp"}}}""",
                        )
                    path.endsWith("/player") && musicUnplayable && webClient(request) ->
                        MockResponse().setBody(
                            """{$context, "playabilityStatus": {"status": "UNPLAYABLE", "reason": "Video unavailable"}}""",
                        )
                    path.endsWith("/player") && musicUnplayable -> MockResponse().setBody(
                        if (appTracking) {
                            """{"playabilityStatus": {"status": "OK"}, "playbackTracking": {
                              "videostatsPlaybackUrl": {"baseUrl": "https://s.youtube.com/api/stats/playback?docid=fromapp"}}}"""
                        } else {
                            """{"playabilityStatus": {"status": "OK"}}"""
                        },
                    )
                    path.endsWith("/player") -> MockResponse().setBody(
                        """{$context, "playabilityStatus": {"status": "OK"},
                            "playbackTracking": {
                              "videostatsPlaybackUrl": {"baseUrl": "https://s.youtube.com/api/stats/playback?docid=abc&cpn=old"},
                              "videostatsWatchtimeUrl": {"baseUrl": "https://s.youtube.com/api/stats/watchtime?docid=abc"}}}""",
                    )
                    path.endsWith("/browse") -> MockResponse().setBody("{$context, $HISTORY_PAGE}")
                    path.endsWith("/account/accounts_list") -> MockResponse().setBody(ACCOUNTS_LIST)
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

    /** True for the web players (music or YouTube), which carry the sign-in; false for app clients. */
    private fun webClient(request: RecordedRequest): Boolean {
        val name = Regex("\"clientName\":\"([A-Z_0-9]+)\"").find(request.body.clone().readUtf8())?.groupValues?.get(1)
        return name == "WEB_REMIX" || name == "WEB"
    }

    private fun assertCounted(report: ListenReport) = assertTrue("$report", report is ListenReport.Counted)

    private fun recorded(pathPart: String) = synchronized(requests) { requests.filter { pathPart in it.requestUrl!!.encodedPath } }

    @Test
    fun `a listen is reported as the signed-in account`() = runTest {
        val result = music.reportPlay("abc", playedSeconds = 31, lengthSeconds = 200)
        assertTrue(result is ListenReport.Counted)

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
        assertCounted(music.reportPlay("abc", 40, null))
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

    @Test
    fun `a channel picked on the sign-in page is used for every signed-in request`() = runTest {
        // The cookie alone speaks for the account's own profile, and the answers say so.
        dataSyncId = "USER456||"
        music.innerTube.useIdentity(
            AccountIdentity("BRAND789||USER456", "PAGE_VISITOR", delegatedPageId = "BRAND789", authUser = "1", confirmed = true),
        )
        music.accountInfo()
        music.recentHistory()
        // An answer for the own profile doesn't replace the channel the page named.
        assertEquals("BRAND789", music.innerTube.identity?.pageId)
        for (request in recorded("/account/account_menu") + recorded("/browse")) {
            assertEquals("BRAND789", request.getHeader("X-Goog-PageId"))
            assertEquals("1", request.getHeader("X-Goog-AuthUser"))
            assertEquals("PAGE_VISITOR", request.getHeader("X-Goog-Visitor-Id"))
            val context = Json.parseToJsonElement(request.body.readUtf8()).jsonObject["context"]!!.jsonObject
            assertEquals("BRAND789", context["user"]!!.jsonObject["onBehalfOfUser"]!!.jsonPrimitive.content)
        }
        assertCounted(music.reportPlay("abc", 40, 100))
        assertEquals("BRAND789", recorded("/api/stats/playback").single().getHeader("X-Goog-PageId"))
        assertEquals("1", recorded("/api/stats/playback").single().getHeader("X-Goog-AuthUser"))
    }

    @Test
    fun `the account list is asked without naming a channel`() = runTest {
        music.innerTube.useIdentity(AccountIdentity("BRAND789||USER456", null, confirmed = true))
        val channels = music.channels()
        val request = recorded("/account/accounts_list").single()
        assertNull(request.getHeader("X-Goog-PageId"))
        val context = Json.parseToJsonElement(request.body.readUtf8()).jsonObject["context"]!!.jsonObject
        assertNull(context["user"])

        assertEquals(listOf("David", "Dave Beats"), channels.map { it.name })
        val own = channels[0]
        assertNull(own.pageId)
        assertEquals("USER456||", own.dataSyncId)
        assertEquals(false, own.selected)
        val brand = channels[1]
        assertEquals("BRAND789", brand.pageId)
        assertEquals("@davebeats", brand.handle)
        assertTrue(brand.selected)
        assertEquals("BRAND789", brand.key)
    }

    @Test
    fun `the history check reads the newest songs`() = runTest {
        assertEquals(listOf("abc", "def", "ghi"), music.recentHistory(3))
        assertEquals(listOf("abc"), music.recentHistory(1))
    }

    @Test
    fun `the music player asks the way the web app does`() = runTest {
        music.reportPlay("abc", 40, 100)
        val body = Json.parseToJsonElement(recorded("/player").single().body.readUtf8()).jsonObject
        assertEquals(
            "HTML5_PREF_WANTS",
            body["playbackContext"]!!.jsonObject["contentPlaybackContext"]!!.jsonObject["html5Preference"]!!.jsonPrimitive.content,
        )
        assertEquals("true", body["videoCheckOk"]!!.jsonPrimitive.content)
    }

    @Test
    fun `an unplayable music answer takes the stats links from an app client`() = runTest {
        musicUnplayable = true
        assertCounted(music.reportPlay("abc", 40, 100))
        val playback = recorded("/api/stats/playback").single()
        assertEquals("fromapp", playback.requestUrl!!.queryParameter("docid"))
        // Still sent as the signed-in music web app.
        assertEquals("WEB_REMIX", playback.requestUrl!!.queryParameter("c"))
        assertTrue(playback.getHeader("Cookie")!!.contains("SAPISID=abc/def"))
        // The app client's player request carries no sign-in.
        val appPlayer = recorded("/player").first { !webClient(it) }
        assertNull(appPlayer.getHeader("Cookie"))
    }

    @Test
    fun `with no stats links anywhere the reason is kept`() = runTest {
        musicUnplayable = true
        appTracking = false
        assertEquals(ListenReport.NotOffered("UNPLAYABLE", "Video unavailable"), music.reportPlay("abc", 40, 100))
        assertTrue(recorded("/api/stats/").isEmpty())
    }

    @Test
    fun `a music player that doesn't answer still gets the play reported`() = runTest {
        musicPlayerDown = true
        assertCounted(music.reportPlay("abc", 40, 100))
        assertEquals("fromapp", recorded("/api/stats/playback").single().requestUrl!!.queryParameter("docid"))
    }

    @Test
    fun `a failed report says which step failed`() = runTest {
        statsDown = true
        val error = runCatching { music.reportPlay("abc", 40, 100) }.exceptionOrNull() as InnerTubeException
        assertEquals("report to s.youtube.com: HTTP 500", error.message)
        assertEquals(500, error.httpCode)
    }

    @Test
    fun `the report says where its links came from and what the music player said`() = runTest {
        musicUnplayable = true
        assertEquals(
            ListenReport.Counted("ANDROID_VR links", "UNPLAYABLE: Video unavailable"),
            music.reportPlay("abc", 40, 100),
        )
    }

    @Test
    fun `a route whose plays never arrived is skipped`() = runTest {
        music.accountInfo()
        val report = music.reportPlay("abc", 40, 100, avoid = setOf("music"))
        assertEquals(ListenReport.Counted("music, cookie only"), report)
        val player = recorded("/player").single()
        val context = Json.parseToJsonElement(player.body.readUtf8()).jsonObject["context"]!!.jsonObject
        assertNull(context["user"])
        assertNull(recorded("/api/stats/playback").single().getHeader("X-Goog-PageId"))
    }

    @Test
    fun `reports can go to the music host`() = runTest {
        music.reportPlay("abc", 40, 100, StatsHost.Music)
        assertEquals("music.youtube.com", recorded("/api/stats/playback").single().getHeader("X-Original-Host"))
        assertEquals("music.youtube.com", recorded("/api/stats/watchtime").single().getHeader("X-Original-Host"))
    }

    private companion object {
        val HISTORY_PAGE = """"contents": {"singleColumnBrowseResultsRenderer": {"tabs": [{"tabRenderer": {"content":
            {"sectionListRenderer": {"contents": [
              {"musicShelfRenderer": {"title": {"runs": [{"text": "Today"}]}, "contents": [
                {"musicResponsiveListItemRenderer": {"playlistItemData": {"videoId": "abc"}}},
                {"musicResponsiveListItemRenderer": {"playlistItemData": {"videoId": "def"}}}]}},
              {"musicShelfRenderer": {"title": {"runs": [{"text": "Yesterday"}]}, "contents": [
                {"musicResponsiveListItemRenderer": {"overlay": {"musicItemThumbnailOverlayRenderer": {"content":
                  {"musicPlayButtonRenderer": {"playNavigationEndpoint": {"watchEndpoint": {"videoId": "ghi"}}}}}}}},
                {"musicResponsiveListItemRenderer": {"playlistItemData": {"videoId": "jkl"}}}]}}]}}}}]}}"""

        val ACCOUNTS_LIST = """{"actions": [{"getMultiPageMenuAction": {"menu": {"multiPageMenuRenderer": {"sections": [
            {"accountSectionListRenderer": {"contents": [{"accountItemSectionRenderer": {"contents": [
              {"accountItem": {"accountName": {"simpleText": "David"}, "isSelected": false,
                "accountPhoto": {"thumbnails": [{"url": "https://yt3.example/own", "width": 88}]},
                "serviceEndpoint": {"selectActiveIdentityEndpoint": {"supportedTokens": [
                  {"accountStateToken": {"hasChannel": true}},
                  {"datasyncIdToken": {"datasyncIdToken": "USER456||"}}]}}}},
              {"accountItem": {"accountName": {"simpleText": "Dave Beats"}, "isSelected": true,
                "channelHandle": {"simpleText": "@davebeats"},
                "serviceEndpoint": {"selectActiveIdentityEndpoint": {"supportedTokens": [
                  {"pageIdToken": {"pageId": "BRAND789"}},
                  {"datasyncIdToken": {"datasyncIdToken": "BRAND789||USER456"}}]}}}},
              {"compactLinkRenderer": {"title": {"simpleText": "All channels"}}}]}}]}}]}}}}]}"""
    }
}
