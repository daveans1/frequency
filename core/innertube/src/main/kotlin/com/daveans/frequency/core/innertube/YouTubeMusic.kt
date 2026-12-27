package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.Comment
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import java.io.IOException
import java.net.URLDecoder
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What Frequency asks of YouTube Music. Reading needs no account. */
class YouTubeMusic(val innerTube: InnerTube) {

    /** Music video id to its studio song version (or to itself when there is none). */
    private val songVersions = ConcurrentHashMap<String, String>()

    /** Song id to its linked music video, or "" when YouTube Music links none. */
    private val musicVideos = ConcurrentHashMap<String, String>()

    suspend fun search(query: String, filter: SearchFilter = SearchFilter.All): SearchPage {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "search") {
            put("query", query)
            filter.params?.let { put("params", URLDecoder.decode(it, "UTF-8")) }
        }
        return Parsers.searchPage(root)
    }

    suspend fun suggestions(input: String): SearchSuggestions {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "music/get_search_suggestions") {
            put("input", input)
        }
        return Parsers.suggestions(root)
    }

    /** The queue YouTube Music would play from this song, with each song's linked counterpart. */
    suspend fun next(videoId: String?, playlistId: String? = null): NextPage {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "next") {
            videoId?.let { put("videoId", it) }
            playlistId?.let { put("playlistId", it) }
            put("isAudioOnly", true)
            put("enablePersistentPlaylistPanel", true)
            put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
        }
        val page = Parsers.next(root)
        remember(page)
        return page
    }

    /**
     * The id to play for [videoId]: its studio song version when it is a music video that has
     * one, else itself. Uses the link YouTube Music returns with the track, and caches it.
     */
    suspend fun songVersionOf(videoId: String): String {
        songVersions[videoId]?.let { return it }
        val swapped = runCatching { next(videoId) }.getOrNull()
            ?.items?.firstOrNull { it.id == videoId }?.songVersionId
            ?: videoId
        songVersions[videoId] = swapped
        return swapped
    }

    /**
     * The music video to show for [videoId]: itself when it is a video, else the video YouTube
     * Music links to the song, or null when there is none. Cached for the session.
     */
    suspend fun musicVideoOf(videoId: String): String? {
        musicVideos[videoId]?.let { return it.ifEmpty { null } }
        val item = next(videoId).items.firstOrNull { it.id == videoId }
        val video = when {
            item == null -> null
            item.isVideo -> item.id
            else -> item.musicVideoId
        }
        musicVideos[videoId] = video.orEmpty()
        return video
    }

    private fun remember(page: NextPage) {
        page.items.forEach { song ->
            song.songVersionId?.let { songVersions[song.id] = it }
            song.musicVideoId?.let { musicVideos[song.id] = it }
        }
    }

    /** More of a radio or queue, from [NextPage.continuation]. */
    suspend fun nextContinuation(token: String): NextPage {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "next") {
            put("continuation", token)
            put("isAudioOnly", true)
            put("enablePersistentPlaylistPanel", true)
        }
        val page = Parsers.next(root)
        remember(page)
        return page
    }

    /** YouTube Music's own lyrics for [videoId] (plain text), or null when it has none. */
    suspend fun lyrics(videoId: String): Lyrics? {
        val browseId = next(videoId).lyricsBrowseId ?: return null
        return LyricsParsers.youTube(browse(browseId))
    }

    /** A radio of songs like [videoId], starting with it. Used for Start radio and autoplay. */
    suspend fun radio(videoId: String): NextPage = next(videoId, playlistId = "RDAMVM$videoId")

    // ---- browse pages ----

    private suspend fun browse(browseId: String?, params: String? = null, query: Map<String, String> = emptyMap()) =
        innerTube.post(YouTubeClient.WEB_REMIX, "browse", query) {
            browseId?.let { put("browseId", it) }
            params?.let { put("params", it) }
        }

    /** Home. [params] comes from a chip ("Relax", "Energize") to filter it. */
    suspend fun home(params: String? = null): HomePage = BrowseParsers.home(browse("FEmusic_home", params))

    /**
     * More shelves further down Home. A page can come out empty when all it held was the song mixes
     * Home leaves out, so that one is passed over for the page after it.
     */
    suspend fun homeMore(continuation: String): HomePage {
        val page = homePage(continuation)
        val next = page.continuation
        return if (page.shelves.isEmpty() && next != null) homePage(next) else page
    }

    private suspend fun homePage(continuation: String): HomePage =
        BrowseParsers.home(browse(null, query = mapOf("ctoken" to continuation, "continuation" to continuation, "type" to "next")))

    /** YouTube Music's New releases page: albums and singles, then music videos. */
    suspend fun newReleases(): HomePage = BrowseParsers.home(browse("FEmusic_new_releases")).copy(chips = emptyList())

    suspend fun album(browseId: String): AlbumPage = BrowseParsers.album(browse(browseId), browseId)

    suspend fun artist(browseId: String): ArtistPage = BrowseParsers.artist(browse(browseId), browseId)

    /** A playlist with up to [maxPages] pages of songs (about 100 songs a page). */
    suspend fun playlist(playlistId: String, maxPages: Int = 10): PlaylistPage {
        val id = playlistId.removePrefix("VL")
        var page = BrowseParsers.playlist(browse("VL$id"), id)
        var token = page.continuation
        var pages = 1
        val songs = page.songs.toMutableList()
        while (token != null && pages < maxPages) {
            val root = innerTube.post(YouTubeClient.WEB_REMIX, "browse") { put("continuation", token) }
            val (more, nextToken) = BrowseParsers.playlistContinuation(root)
            if (more.isEmpty()) break
            songs += more
            token = nextToken
            pages++
        }
        page = page.copy(songs = songs.distinctBy { it.id }, continuation = token)
        return page.copy(playlist = page.playlist.copy(songCount = page.songs.size))
    }

    /**
     * The full page behind a shelf's "More" (for example all of an artist's singles), following
     * its continuations for up to [maxPages] pages so long lists come in whole.
     */
    suspend fun shelfPage(browseId: String, params: String?, maxPages: Int = 5): Shelf {
        val root = browse(browseId, params)
        val first = BrowseParsers.shelfPage(root)
        var token = BrowseParsers.libraryItems(root).second
        val items = first.items.toMutableList()
        var pages = 1
        while (token != null && pages < maxPages) {
            val page = token
            val next = runCatching {
                BrowseParsers.libraryItems(browse(null, query = mapOf("ctoken" to page, "continuation" to page, "type" to "next")))
            }.getOrNull() ?: break
            if (next.first.isEmpty()) break
            items += next.first
            token = next.second
            pages++
        }
        return first.copy(items = items.distinctBy { it.id })
    }

    /**
     * What's trending in the content country: YouTube Music's "Trending 20" chart where the
     * country has one, otherwise its daily top music videos (Global for countries YouTube has no
     * charts for). Null when the Charts page has no chart at all.
     */
    suspend fun trending(): Chart? {
        val country = innerTube.locale.gl
        val root = runCatching {
            innerTube.post(YouTubeClient.WEB_REMIX, "browse") {
                put("browseId", "FEmusic_charts")
                putJsonObject("formData") { putJsonArray("selectedValues") { add(country) } }
            }
        }.getOrElse { browse("FEmusic_charts") }
        val chart = BrowseParsers.trendingChart(BrowseParsers.chartShelves(root)) ?: return null
        val page = playlist(chart.id, maxPages = 1)
        return Chart(playlistId = chart.id, title = chart.title, songs = page.songs)
    }

    suspend fun moods(): List<MoodSection> = BrowseParsers.moods(browse("FEmusic_moods_and_genres"))

    suspend fun moodPage(category: MoodCategory): MoodPage =
        BrowseParsers.moodPage(browse(category.browseId, category.params)).let { page ->
            if (page.title.isBlank()) page.copy(title = category.title) else page
        }

    // ---- comments (read-only, no account) ----

    /** Where [videoId]'s comments start, or that they are turned off. */
    suspend fun commentsStart(videoId: String): CommentsStart {
        val root = innerTube.post(YouTubeClient.WEB, "next") { put("videoId", videoId) }
        return CommentParsers.start(root) ?: throw InnerTubeException("No comment section found")
    }

    /** A page of comments or replies from a token ([CommentsStart.Ready.token], a sort token or a continuation). */
    suspend fun comments(token: String, videoId: String): CommentsPage {
        val root = innerTube.post(YouTubeClient.WEB, "next") { put("continuation", token) }
        return CommentParsers.page(root, videoId)
    }

    // ---- comments (signed in) ----

    /** Posts a comment; returns it as YouTube shows it, or null when YouTube held it for review. */
    suspend fun postComment(createParams: String, text: String, videoId: String): Comment? {
        val root = innerTube.post(YouTubeClient.WEB, "comment/create_comment") {
            put("createCommentParams", createParams)
            put("commentText", text)
        }
        return CommentParsers.created(root, videoId)
    }

    /** Replies to a comment; returns the reply, or null when YouTube held it for review. */
    suspend fun replyToComment(replyParams: String, text: String, videoId: String): Comment? {
        val root = innerTube.post(YouTubeClient.WEB, "comment/create_comment_reply") {
            put("createReplyParams", replyParams)
            put("commentText", text)
        }
        return CommentParsers.created(root, videoId)
    }

    /** Likes, unlikes or deletes a comment with one of its [com.daveans.frequency.core.model.CommentActions]. */
    suspend fun commentAction(action: String) {
        val root = innerTube.post(YouTubeClient.WEB, "comment/perform_comment_action") {
            putJsonArray("actions") { add(action) }
        }
        val status = root.at("actionResults", 0, "status").str
        if (status != null && status != "STATUS_SUCCEEDED") throw InnerTubeException("comment action: $status")
    }

    internal fun rememberSongVersion(videoId: String, songVersionId: String) {
        songVersions[videoId] = songVersionId
    }

    /**
     * Release date, play count and credits for the Details sheet. The iOS client gives the full
     * description (where YouTube writes a label's credits and "Released on") and the play count;
     * the web music client fills in the upload date and any count iOS left out. [creditsId] is
     * the song version of a music video, whose description carries the release date and credits
     * the video lacks; it is looked up when not given.
     */
    suspend fun songFacts(videoId: String, creditsId: String? = null): SongFacts {
        val ios = runCatching { playerRoot(YouTubeClient.IOS, videoId) }.getOrNull()
        var parsed = SongFactsParsers.fromDescription(ios?.let(SongFactsParsers::description))
        if (parsed.releaseDate == null) {
            val songId = creditsId ?: songVersionOf(videoId)
            if (songId != videoId) {
                val song = runCatching { playerRoot(YouTubeClient.IOS, songId) }.getOrNull()
                parsed = parsed.filledFrom(SongFactsParsers.fromDescription(song?.let(SongFactsParsers::description)))
            }
        }
        var plays = ios?.let(Parsers::viewCount)
        var published: LocalDate? = null
        if (plays == null || parsed.releaseDate == null) {
            val web = runCatching { playerRoot(YouTubeClient.WEB_REMIX, videoId) }.getOrNull()
            if (web != null) {
                plays = plays ?: Parsers.viewCount(web)
                published = SongFactsParsers.publishedDate(web)
            }
        }
        return SongFacts(parsed.releaseDate, parsed.releaseYear, published, plays, parsed.credits)
    }

    private suspend fun playerRoot(client: YouTubeClient, videoId: String, visitor: String? = innerTube.visitorData) =
        innerTube.post(client, "player", asAccount = false, visitor = visitor) {
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

    /** Visitor ids for the clients that use their own, by client name. */
    private val streamVisitors = ConcurrentHashMap<String, String>()

    /**
     * Asks [client] for a song's formats. When YouTube takes the visit for a bot, it is asked once
     * more as a new visitor, which is often all it takes.
     */
    suspend fun player(client: YouTubeClient, videoId: String): PlayerResponse {
        if (!client.ownVisitor) return Parsers.player(playerRoot(client, videoId), videoId)
        val known = streamVisitors[client.name]
        val visitor = known ?: newVisitor(client)
        val answer = Parsers.player(playerRoot(client, videoId, visitor), videoId)
        if (known == null || answer !is PlayerResponse.Blocked || !answer.isBotCheck) return answer
        val fresh = newVisitor(client) ?: return answer
        return Parsers.player(playerRoot(client, videoId, fresh), videoId)
    }

    /** A visitor id from YouTube for [client]; null when it gives none, and requests then go without. */
    private suspend fun newVisitor(client: YouTubeClient): String? {
        val root = try {
            innerTube.post(client, "visitor_id", asAccount = false, visitor = null) {}
        } catch (_: InnerTubeException) {
            return null
        }
        return Parsers.visitorData(root)?.also { streamVisitors[client.name] = it }
    }

    /** Who is signed in, or null when YouTube Music answers as signed out. */
    suspend fun accountInfo(): AccountInfo? {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "account/account_menu") {}
        return Parsers.accountInfo(root)
    }

    /**
     * The Google account's YouTube profiles: its own and each channel (brand account) it manages,
     * from YouTube Music's channel switcher. Asked without naming a channel, so all are listed.
     */
    suspend fun channels(): List<YouTubeChannel> {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "account/accounts_list", asAccount = false) {
            put("requestType", "ACCOUNTS_LIST_REQUEST_TYPE_CHANNEL_SWITCHER")
            put("callCircumstance", "SWITCHING_USERS_FULL")
        }
        return Parsers.channels(root)
    }

    /**
     * The songs at the top of the account's YouTube Music history (newest first), to check that a
     * reported play arrived. Null when the page can't be read.
     */
    suspend fun recentHistory(limit: Int = 30): List<String>? {
        val root = browse("FEmusic_history")
        if (Parsers.answeredSignedOut(root)) return null
        return Parsers.historyVideoIds(root, limit)
    }

    // ---- signed in: the library on YouTube Music ----

    /** Every item on a library page, following continuations up to [maxPages]. */
    suspend fun library(browseId: String, maxPages: Int = 20): LibraryList<BrowseItem> {
        var (items, token) = BrowseParsers.libraryItems(browse(browseId))
        val all = items.toMutableList()
        var pages = 1
        while (token != null && pages < maxPages) {
            val page = token
            val next = BrowseParsers.libraryItems(
                browse(null, query = mapOf("ctoken" to page, "continuation" to page, "type" to "next")),
            )
            if (next.first.isEmpty()) break
            all += next.first
            token = next.second
            pages++
        }
        return LibraryList(all.distinctBy { it.id }, complete = token == null)
    }

    /** Liked songs on YouTube Music, newest first. */
    suspend fun likedSongs(): LibraryList<Song> {
        val page = playlist("LM", maxPages = 50)
        return LibraryList(page.songs, complete = page.continuation == null)
    }

    suspend fun libraryPlaylists(): LibraryList<BrowseItem> = library(LIBRARY_PLAYLISTS)

    suspend fun libraryAlbums(): LibraryList<BrowseItem> = library(LIBRARY_ALBUMS)

    suspend fun libraryArtists(): LibraryList<BrowseItem> = library(LIBRARY_SUBSCRIPTIONS)

    suspend fun setLiked(videoId: String, liked: Boolean) {
        innerTube.post(YouTubeClient.WEB_REMIX, if (liked) "like/like" else "like/removelike") {
            putJsonObject("target") { put("videoId", videoId) }
        }
    }

    /** Saves a playlist or an album (by its OLAK5uy_ playlist id) to the library, or removes it. */
    suspend fun setPlaylistSaved(playlistId: String, saved: Boolean) {
        innerTube.post(YouTubeClient.WEB_REMIX, if (saved) "like/like" else "like/removelike") {
            putJsonObject("target") { put("playlistId", playlistId.removePrefix("VL")) }
        }
    }

    suspend fun setSubscribed(channelId: String, subscribed: Boolean) {
        innerTube.post(YouTubeClient.WEB_REMIX, if (subscribed) "subscription/subscribe" else "subscription/unsubscribe") {
            putJsonArray("channelIds") { add(channelId) }
        }
    }

    /**
     * Counts a listen in the account's YouTube Music history, the way the music web app does: a
     * player request for the song made as the signed-in account (its sync id, the brand-account
     * page if any, and the signed-in visitor id), then a GET of the playback stats URL it hands
     * back and a watch-time report for the [playedSeconds] heard so far. The reports go to the
     * host YouTube names, as the web app and other YouTube Music apps send them.
     *
     * [host] picks where the reports go: the host YouTube names (s.youtube.com), or the music web
     * app's own host, where some YouTube Music apps send them.
     *
     * Throws when a request fails; otherwise says whether YouTube took the listen, and why not.
     * YouTube answers a stats report the same way whether it files it or not, so only
     * [recentHistory] can confirm it arrived.
     */
    suspend fun reportPlay(
        videoId: String,
        playedSeconds: Int,
        lengthSeconds: Int?,
        host: StatsHost = StatsHost.AsGiven,
        prefer: String? = null,
        avoid: Set<String> = emptySet(),
    ): ListenReport {
        // Who the account is comes with any signed-in YouTube Music answer; ask once if not yet known.
        if (innerTube.identity?.dataSyncId == null) runCatching { accountInfo() }
        // The stats links can come from several player answers, since YouTube has answered
        // UNPLAYABLE, with no links, for some accounts, and has ignored reports made with some
        // links: the music web player as the account (the web app's way), with the cookie alone,
        // at the older web version, YouTube's own web player, then app clients (whose links are
        // sent signed in as the music web app). [prefer] goes first and [avoid] is skipped, so
        // the caller can steer away from a route whose plays never reached the history.
        val routes = REPORT_ROUTES.sortedBy { if (it.name == prefer) 0 else 1 }
            .filter { it.name !in avoid }
            .ifEmpty { REPORT_ROUTES }
        var firstAnswer: JsonObject? = null
        var firstError: Throwable? = null
        var tracking: JsonObject? = null
        var route = routes.first()
        val setup = webPlayerSetup()
        for (candidate in routes) {
            val answer = runCatching {
                if (candidate.app) {
                    playerRoot(candidate.client, videoId)
                } else {
                    musicPlayer(setup.client(candidate.client), videoId, candidate.asAccount, setup.signatureTimestamp)
                }
            }
            val root = answer.getOrNull()
            if (firstAnswer == null && firstError == null) {
                firstAnswer = root
                firstError = answer.exceptionOrNull()
            }
            if (root != null && candidate === REPORT_ROUTES.first() && Parsers.answeredSignedOut(root)) return ListenReport.SignedOut
            if (root != null && Parsers.playbackStatsUrl(root) != null) {
                tracking = root
                route = candidate
                break
            }
        }
        // What the first player asked said, when it gave no stats links: "UNPLAYABLE: Video unavailable".
        val refused = firstAnswer?.takeIf { Parsers.playbackStatsUrl(it) == null }?.let { root ->
            listOfNotNull(Parsers.playabilityStatus(root), Parsers.playabilityReason(root)).joinToString(": ").ifEmpty { "no links" }
        } ?: firstError?.let { it.javaClass.simpleName }
        if (tracking == null) {
            if (firstAnswer == null) firstError?.let { throw stepFailed("player", it) }
            return ListenReport.NotOffered(firstAnswer?.let(Parsers::playabilityStatus), firstAnswer?.let(Parsers::playabilityReason))
        }
        // App links go up as the signed-in music web app; the others as the client that gave them.
        val client = setup.client(if (route.app) REPORT_CLIENT else route.client)
        val asAccount = route.asAccount
        val via = route.name
        val playback = Parsers.playbackStatsUrl(tracking)!!
        val cpn = (1..16).map { CPN_ALPHABET.random() }.joinToString("")
        val common = mapOf("ver" to "2", "c" to client.clientName, "cver" to client.clientVersion, "cpn" to cpn)
        val len = lengthSeconds?.takeIf { it > 0 } ?: playedSeconds
        val played = playedSeconds.coerceIn(0, len.coerceAtLeast(0))
        val report = Parsers.statsUrlWith(host.apply(playback), common + ("cmt" to "$played"))
        try {
            innerTube.ping(report, client, asAccount)
        } catch (e: IOException) {
            throw stepFailed("report to ${report.toHttpUrlOrNull()?.host ?: "stats"}", e)
        }
        // The watch-time report is extra: history already counts from the playback report.
        Parsers.watchtimeStatsUrl(tracking)?.let { watchtime ->
            runCatching {
                innerTube.ping(
                    Parsers.statsUrlWith(
                        host.apply(watchtime),
                        common + mapOf(
                            "st" to "0", "et" to "$played", "cmt" to "$played", "rt" to "$played",
                            "len" to "$len", "state" to "playing",
                        ),
                    ),
                    client,
                    asAccount,
                )
            }
        }
        return ListenReport.Counted(via, refused)
    }

    /** One place a listen report's stats links can come from (see [reportPlay]). */
    private class ReportRoute(val name: String, val client: YouTubeClient, val asAccount: Boolean, val app: Boolean = false)

    /**
     * The music web player's answer for [videoId], asked the way the web app does, with the
     * signature timestamp of the current JavaScript player when it is known.
     */
    private suspend fun musicPlayer(
        client: YouTubeClient,
        videoId: String,
        asAccount: Boolean,
        signatureTimestamp: Int?,
    ): JsonObject =
        innerTube.post(client, "player", asAccount = asAccount) {
            put("videoId", videoId)
            putJsonObject("playbackContext") {
                putJsonObject("contentPlaybackContext") {
                    put("html5Preference", "HTML5_PREF_WANTS")
                    signatureTimestamp?.let { put("signatureTimestamp", it) }
                }
            }
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            put("videoCheckOk", true)
        }

    /**
     * What the web player sends that changes as YouTube updates it: the music web app's current
     * version and the signature timestamp of its JavaScript player. YouTube answers a web player
     * request without that timestamp UNPLAYABLE, "The page needs to be reloaded", with no stats
     * links. Read from the music web page and its player script, and kept for a few hours.
     */
    private class WebPlayerSetup(
        val clientVersion: String?,
        val playerId: String?,
        val signatureTimestamp: Int?,
        val atMs: Long,
    ) {
        /** [base] at the current version, for the music web client the recent one stands in for. */
        fun client(base: YouTubeClient): YouTubeClient =
            if (clientVersion != null && base === REPORT_CLIENT) base.copy(clientVersion = clientVersion) else base
    }

    @Volatile
    private var webPlayerSetup: WebPlayerSetup? = null

    private suspend fun webPlayerSetup(): WebPlayerSetup {
        val now = System.currentTimeMillis()
        val known = webPlayerSetup
        known?.takeIf { now - it.atMs < SETUP_MAX_AGE_MS && it.signatureTimestamp != null }?.let { return it }
        val page = runCatching { innerTube.fetchText(MUSIC_WEB_PAGE, REPORT_CLIENT) }.getOrNull()
        val playerId = page?.let(Parsers::playerJsId)
            ?: runCatching { Parsers.playerJsId(innerTube.fetchText(IFRAME_API, YouTubeClient.WEB)) }.getOrNull()
        // The player script is large, so it is read again only when YouTube moves to a new one.
        val sts = known?.signatureTimestamp?.takeIf { playerId != null && playerId == known.playerId }
            ?: playerId?.let { id ->
                runCatching { Parsers.signatureTimestamp(innerTube.fetchText(playerJsUrl(id), YouTubeClient.WEB)) }.getOrNull()
            }
        val setup = WebPlayerSetup(page?.let(Parsers::webClientVersion), playerId, sts, now)
        // A setup without a timestamp is looked up again on the next report.
        webPlayerSetup = setup
        return setup
    }

    /** Names the step that failed, keeping the HTTP code: "player: SocketTimeoutException". */
    private fun stepFailed(step: String, error: Throwable): InnerTubeException {
        val code = (error as? InnerTubeException)?.httpCode
        val what = code?.let { "HTTP $it" } ?: error.javaClass.simpleName
        return InnerTubeException("$step: $what", code, error)
    }

    private companion object {
        const val CPN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

        /**
         * The music web client at a recent version, for listen reports only. YouTube files a
         * report under the client and version it names, and the main profile's version is from
         * May 2025; the rest of the app keeps that one, whose pages the parsers are built for.
         */
        val REPORT_CLIENT = YouTubeClient.WEB_REMIX.copy(clientVersion = "1.20260707.12.00")

        const val MUSIC_WEB_PAGE = "https://music.youtube.com/"
        const val IFRAME_API = "https://www.youtube.com/iframe_api"
        const val SETUP_MAX_AGE_MS = 6 * 60 * 60 * 1000L

        fun playerJsUrl(id: String) = "https://www.youtube.com/s/player/$id/player_ias.vflset/en_US/base.js"

        /** Where a listen report's stats links can come from, in the order they are tried. */
        val REPORT_ROUTES = listOf(
            ReportRoute("music", REPORT_CLIENT, asAccount = true),
            ReportRoute("music, cookie only", REPORT_CLIENT, asAccount = false),
            ReportRoute("music, older version", YouTubeClient.WEB_REMIX, asAccount = true),
            // YouTube's own web player, signed in: YouTube Music's history also lists music played on YouTube.
            ReportRoute("youtube", YouTubeClient.WEB, asAccount = true),
            ReportRoute("ANDROID_VR links", YouTubeClient.ANDROID_VR, asAccount = true, app = true),
            ReportRoute("VISIONOS links", YouTubeClient.VISIONOS, asAccount = true, app = true),
            ReportRoute("IOS links", YouTubeClient.IOS, asAccount = true, app = true),
        )
        const val LIBRARY_PLAYLISTS = "FEmusic_liked_playlists"
        const val LIBRARY_ALBUMS = "FEmusic_liked_albums"
        const val LIBRARY_SUBSCRIPTIONS = "FEmusic_library_corpus_artists"
    }
}
