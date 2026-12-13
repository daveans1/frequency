package com.daveans.frequency.core.innertube

import java.security.MessageDigest

/**
 * The YouTube Music sign-in: the cookies music.youtube.com set in the sign-in page. Requests to
 * YouTube Music's web client send them with a SAPISIDHASH Authorization header, the way the web
 * page itself does. Only the music web client uses them; stream clients never see the cookie.
 */
class YouTubeCookie(val raw: String) {
    private val values: Map<String, String> = raw.split(';')
        .mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else part.substring(0, i).trim() to part.substring(i + 1).trim()
        }
        .toMap()

    /** The value the Authorization hash is built from; null when this isn't a signed-in cookie. */
    val sapisid: String? = values["SAPISID"] ?: values["__Secure-3PAPISID"]

    val isSignedIn: Boolean get() = sapisid != null

    /** "SAPISIDHASH <seconds>_<sha1(seconds SAPISID origin)>", as YouTube's web pages send it. */
    fun authorization(origin: String, nowSeconds: Long = System.currentTimeMillis() / 1000): String? {
        val id = sapisid ?: return null
        val digest = MessageDigest.getInstance("SHA-1").digest("$nowSeconds $id $origin".toByteArray())
        return "SAPISIDHASH ${nowSeconds}_${digest.joinToString("") { "%02x".format(it) }}"
    }
}

/** Who is signed in, from YouTube Music's account menu. */
data class AccountInfo(val name: String, val handle: String?, val photoUrl: String?)

/** What YouTube Music did with a listen report (see [YouTubeMusic.reportPlay]). */
sealed interface ListenReport {
    /** Sent and accepted: the song should show in the account's history. */
    data object Counted : ListenReport

    /** YouTube answered the report's player request as signed out, so it can't file the listen. */
    data object SignedOut : ListenReport

    /** YouTube gave no stats link for the song, with the player's verdict on it ([status]). */
    data class NotOffered(val status: String?) : ListenReport
}
