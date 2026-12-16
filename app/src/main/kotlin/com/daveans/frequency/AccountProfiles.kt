package com.daveans.frequency

import com.daveans.frequency.core.datastore.StoredAccount
import com.daveans.frequency.core.innertube.AccountIdentity
import com.daveans.frequency.core.innertube.InnerTube
import com.daveans.frequency.core.innertube.YouTubeChannel
import com.daveans.frequency.core.innertube.YouTubeCookie
import com.daveans.frequency.feature.settings.SignInPage

/*
 * Which YouTube profile a sign-in speaks for. A Google account has its own profile and may manage
 * channels (brand accounts); YouTube Music can be used as any of them. The cookie alone speaks for
 * the account's own profile, so plays, likes and the library only reach a channel when every
 * request names it. The profile comes from the sign-in page, or for older sign-ins from YouTube's
 * account list, and the account menu can switch it.
 */

/** Who this sign-in speaks for, as InnerTube sends it; null until the profile is known. */
internal fun StoredAccount.identity(): AccountIdentity? =
    if (!profileKnown) {
        null
    } else {
        AccountIdentity(
            dataSyncId = dataSyncId,
            visitorData = visitorData,
            delegatedPageId = pageId,
            authUser = authUser ?: "0",
            confirmed = true,
        )
    }

/** Points InnerTube at [account]: its cookie, and the profile it speaks for once known. */
internal fun InnerTube.follow(account: StoredAccount?) {
    cookie = account?.cookie?.let(::YouTubeCookie)
    val wanted = account?.identity() ?: return
    val now = identity
    val same = now != null && now.confirmed && now.pageId == wanted.pageId &&
        now.dataSyncId == wanted.dataSyncId && now.authUser == wanted.authUser
    if (!same) useIdentity(wanted.copy(visitorData = wanted.visitorData ?: now?.visitorData))
}

/** This sign-in as the signed-in page described it; unchanged when the page said nothing. */
internal fun StoredAccount.withPage(page: SignInPage?): StoredAccount {
    if (page == null) return this
    val pageId = page.delegatedSessionId ?: AccountIdentity(page.dataSyncId, null).pageId
    return copy(
        dataSyncId = page.dataSyncId,
        pageId = pageId,
        visitorData = page.visitorData,
        authUser = page.sessionIndex?.filter(Char::isDigit)?.ifEmpty { null },
        profileKnown = true,
    )
}

/** This sign-in speaking for [channel]. */
internal fun StoredAccount.withChannel(channel: YouTubeChannel): StoredAccount =
    copy(dataSyncId = channel.dataSyncId, pageId = channel.pageId, profileKnown = true)

/** True when [channel] is the profile this sign-in speaks for. */
internal fun StoredAccount.isUsing(channel: YouTubeChannel): Boolean = when {
    !profileKnown -> channel.selected
    pageId != null -> channel.pageId == pageId
    else -> channel.pageId == null
}
