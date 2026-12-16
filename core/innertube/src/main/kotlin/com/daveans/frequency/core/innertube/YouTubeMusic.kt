package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.Comment
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import java.io.IOException
import java.net.URLDecoder
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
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

    /** More shelves further down Home. */
    suspend fun homeMore(continuation: String): HomePage =
        BrowseParsers.home(browse(null, query = mapOf("ctoken" to continuation, "continuation" to continuation, "type" to "next")))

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
     * the song version of a music video, whose description carries the credits the video lacks.
     */
    suspend fun songFacts(videoId: String, creditsId: String? = null): SongFacts {
        val ios = runCatching { playerRoot(YouTubeClient.IOS, videoId) }.getOrNull()
        var parsed = SongFactsParsers.fromDescription(ios?.let(SongFactsParsers::description))
        if (parsed.credits.isEmpty && parsed.releaseDate == null && creditsId != null && creditsId != videoId) {
            val song = runCatching { playerRoot(YouTubeClient.IOS, creditsId) }.getOrNull()
            parsed = SongFactsParsers.fromDescription(song?.let(SongFactsParsers::description))
        }
        var plays = ios?.let(Parsers::viewCount)
        var published: LocalDate? = null
        if (plays == null || (parsed.releaseDate == null && parsed.releaseYear == null)) {
            val web = runCatching { playerRoot(YouTubeClient.WEB_REMIX, videoId) }.getOrNull()
            if (web != null) {
                plays = plays ?: Parsers.viewCount(web)
                published = SongFactsParsers.publishedDate(web)
            }
        }
        return SongFacts(parsed.releaseDate, parsed.releaseYear, published, plays, parsed.credits)
    }

    private suspend fun playerRoot(client: YouTubeClient, videoId: String) =
        innerTube.post(client, "player", asAccount = false) {
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

    suspend fun player(client: YouTubeClient, videoId: String): PlayerResponse =
        Parsers.player(playerRoot(client, videoId), videoId)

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
    ): ListenReport {
        // Who the account is comes with any signed-in YouTube Music answer; ask once if not yet known.
        if (innerTube.identity?.dataSyncId == null) runCatching { accountInfo() }
        val client = REPORT_CLIENT
        // A slow or dropped answer here still leaves the app clients below to ask.
        val music = runCatching {
            innerTube.post(client, "player", asAccount = true) {
                put("videoId", videoId)
                // As the music web app asks; without it YouTube can answer UNPLAYABLE and give no stats links.
                putJsonObject("playbackContext") {
                    putJsonObject("contentPlaybackContext") { put("html5Preference", "HTML5_PREF_WANTS") }
                }
                put("contentCheckOk", true)
                put("racyCheckOk", true)
                put("videoCheckOk", true)
            }
        }
        val root = music.getOrNull()
        if (root != null && Parsers.answeredSignedOut(root)) return ListenReport.SignedOut
        // When the signed-in music player won't hand out stats links (UNPLAYABLE for this song,
        // region or session, or no answer in time), take them from an app client's answer for the
        // same song: the links name the song and the play, and the signed-in report says whose
        // play it was.
        val tracking = root?.takeIf { Parsers.playbackStatsUrl(it) != null }
            ?: TRACKING_FALLBACKS.firstNotNullOfOrNull { fallback ->
                runCatching { playerRoot(fallback, videoId) }.getOrNull()?.takeIf { Parsers.playbackStatsUrl(it) != null }
            }
        if (tracking == null) {
            music.exceptionOrNull()?.let { throw stepFailed("player", it) }
            return ListenReport.NotOffered(root?.let(Parsers::playabilityStatus), root?.let(Parsers::playabilityReason))
        }
        val playback = Parsers.playbackStatsUrl(tracking)!!
        val cpn = (1..16).map { CPN_ALPHABET.random() }.joinToString("")
        val common = mapOf("ver" to "2", "c" to client.clientName, "cver" to client.clientVersion, "cpn" to cpn)
        val len = lengthSeconds?.takeIf { it > 0 } ?: playedSeconds
        val played = playedSeconds.coerceIn(0, len.coerceAtLeast(0))
        val report = Parsers.statsUrlWith(host.apply(playback), common + ("cmt" to "$played"))
        try {
            innerTube.ping(report, client)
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
                )
            }
        }
        return ListenReport.Counted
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

        /** App clients whose player answers carry stats links when the music web player gives none. */
        val TRACKING_FALLBACKS = listOf(YouTubeClient.ANDROID_VR, YouTubeClient.VISIONOS, YouTubeClient.IOS)
        const val LIBRARY_PLAYLISTS = "FEmusic_liked_playlists"
        const val LIBRARY_ALBUMS = "FEmusic_liked_albums"
        const val LIBRARY_SUBSCRIPTIONS = "FEmusic_library_corpus_artists"
    }
}
