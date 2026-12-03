package com.daveans.frequency.core.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthTest {
    @Test
    fun `the authorization header is built the way YouTube's web pages build it`() {
        val cookie = YouTubeCookie("YSC=abc; SAPISID=xyz/123; HSID=h")
        assertTrue(cookie.isSignedIn)
        // sha1("1700000000 xyz/123 https://music.youtube.com")
        assertEquals(
            "SAPISIDHASH 1700000000_" + sha1("1700000000 xyz/123 https://music.youtube.com"),
            cookie.authorization("https://music.youtube.com", nowSeconds = 1_700_000_000),
        )
        assertFalse(YouTubeCookie("YSC=abc; VISITOR_INFO1_LIVE=v").isSignedIn)
        assertNull(YouTubeCookie("YSC=abc").authorization("https://music.youtube.com"))
    }

    @Test
    fun `account info is read from the account menu`() {
        val root = Json.parseToJsonElement(
            """{"actions": [{"openPopupAction": {"popup": {"multiPageMenuRenderer": {"header": {"activeAccountHeaderRenderer": {
                "accountName": {"runs": [{"text": "David"}]},
                "channelHandle": {"runs": [{"text": "@david"}]},
                "accountPhoto": {"thumbnails": [{"url": "https://yt3.example/p=s88", "width": 88, "height": 88}]}
            }}}}}}]}""",
        ).jsonObject
        val info = Parsers.accountInfo(root)!!
        assertEquals("David", info.name)
        assertEquals("@david", info.handle)
        assertEquals("https://yt3.example/p=s88", info.photoUrl)
        assertNull(Parsers.accountInfo(Json.parseToJsonElement("{}").jsonObject))
    }

    private fun sha1(s: String) =
        java.security.MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
