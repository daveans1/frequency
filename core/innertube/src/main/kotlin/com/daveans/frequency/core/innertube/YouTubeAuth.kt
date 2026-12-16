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

/** One YouTube profile the Google account can use: its own, or a channel (brand account) it manages. */
data class YouTubeChannel(
    val name: String,
    val handle: String?,
    val photoUrl: String?,
    /** The one YouTube Music has active for this sign-in. */
    val selected: Boolean,
    /** The channel's page id; null for the Google account's own profile. */
    val pageId: String?,
    /** Its data sync id ("<page>||<user>" for a channel, "<user>||" for the account's own profile). */
    val dataSyncId: String?,
) {
    /** A stable key for remembering the choice: the page id, or the data sync id for the own profile. */
    val key: String? get() = pageId?.takeIf { it.isNotBlank() } ?: dataSyncId?.takeIf { it.isNotBlank() }
}

/** Where listen reports are sent (see [YouTubeMusic.reportPlay]). */
enum class StatsHost {
    /** The host YouTube names in the player answer, usually s.youtube.com. */
    AsGiven,

    /** music.youtube.com, the music web app's own host. */
    Music,
    ;

    internal fun apply(url: String): String = when (this) {
        AsGiven -> url
        Music -> if (url.startsWith("https://s.youtube.com/")) "https://music.youtube.com/" + url.removePrefix("https://s.youtube.com/") else url
    }
}

/** What YouTube Music did with a listen report (see [YouTubeMusic.reportPlay]). */
sealed interface ListenReport {
    /**
     * Sent and accepted: the song should show in the account's history. [via] says where the
     * stats links came from ("music", "music, cookie only", "ANDROID_VR links"); [refused] is what
     * the music player said the first time when it gave none ("UNPLAYABLE: Video unavailable").
     */
    data class Counted(val via: String = "music", val refused: String? = null) : ListenReport

    /** YouTube answered the report's player request as signed out, so it can't file the listen. */
    data object SignedOut : ListenReport

    /** YouTube gave no stats link for the song, with the player's verdict on it ([status]) and why ([reason]). */
    data class NotOffered(val status: String?, val reason: String? = null) : ListenReport
}
