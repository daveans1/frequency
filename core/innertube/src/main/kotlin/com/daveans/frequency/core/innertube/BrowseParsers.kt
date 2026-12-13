package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.innertube.Parsers.musicVideoType
import com.daveans.frequency.core.innertube.Parsers.pageType
import com.daveans.frequency.core.model.Album
import com.daveans.frequency.core.model.AlbumRef
import com.daveans.frequency.core.model.Artist
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.Playlist
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Parsers for browse pages: Home, albums, artists, playlists and moods. YouTube Music has sent
 * two layouts for pages over the years (a "detail header" and the newer "responsive header"),
 * so headers are looked up by name anywhere in the page rather than by a fixed path.
 */
internal object BrowseParsers {

    // ---- shared pieces ----

    /** A tile in a carousel: an album, playlist, artist, song or video. */
    fun twoRowItem(r: JsonObject): BrowseItem? {
        val titleRun = r.at("title", "runs", 0)
        val title = titleRun.at("text").str?.trim().orEmpty()
        if (title.isEmpty()) return null
        val subtitleRuns = r.at("subtitle", "runs").objects
        val thumbnail = r.at("thumbnailRenderer", "musicThumbnailRenderer", "thumbnail", "thumbnails").bestThumbnail()
            ?: r.at("thumbnailRenderer", "croppedSquareThumbnailRenderer", "thumbnail", "thumbnails").bestThumbnail()

        val watch = r.at("navigationEndpoint", "watchEndpoint")
        if (watch != null) {
            val videoId = watch.at("videoId").str ?: return null
            return SongItem(Parsers.song(videoId, title, subtitleRuns, thumbnail, watch.musicVideoType()))
        }
        val browse = r.at("navigationEndpoint", "browseEndpoint") ?: titleRun.at("navigationEndpoint", "browseEndpoint") ?: return null
        val browseId = browse.at("browseId").str ?: return null
        val pageType = browse.pageType() ?: return null
        return Parsers.browseItem(pageType, browseId, title, subtitleRuns, thumbnail)
    }

    /** Any row or tile renderer that may appear inside a shelf. */
    private fun shelfEntry(entry: JsonObject): BrowseItem? = runCatching {
        entry["musicTwoRowItemRenderer"].obj?.let { return@runCatching twoRowItem(it) }
        entry["musicResponsiveListItemRenderer"].obj?.let { return@runCatching Parsers.responsiveItem(it) }
        null
    }.getOrNull()

    /**
     * Every item on a library page (liked albums, library playlists, subscriptions), from the
     * first page or a continuation, with the token for the next page.
     */
    fun libraryItems(root: JsonObject): Pair<List<BrowseItem>, String?> {
        val items = mutableListOf<BrowseItem>()
        var token: String? = null
        fun rows(list: JsonElement?) = list.objects.forEach { row ->
            row["continuationItemRenderer"]?.let { c ->
                token = token ?: c.at("continuationEndpoint", "continuationCommand", "token").str
                return@forEach
            }
            shelfEntry(row)?.let(items::add)
        }
        fun nextToken(container: JsonElement?) {
            token = token ?: container.at("continuations", 0, "nextContinuationData", "continuation").str
        }
        sectionList(root).at("contents").objects.forEach { section ->
            section["gridRenderer"]?.let { rows(it.at("items")); nextToken(it) }
            section["musicShelfRenderer"]?.let { rows(it.at("contents")); nextToken(it) }
            section.at("itemSectionRenderer", "contents").objects.forEach { inner ->
                inner["gridRenderer"]?.let { rows(it.at("items")); nextToken(it) }
                inner["musicShelfRenderer"]?.let { rows(it.at("contents")); nextToken(it) }
            }
        }
        root.at("continuationContents", "gridContinuation")?.let { rows(it.at("items")); nextToken(it) }
        root.at("continuationContents", "musicShelfContinuation")?.let { rows(it.at("contents")); nextToken(it) }
        root.at("onResponseReceivedActions", 0, "appendContinuationItemsAction", "continuationItems")?.let(::rows)
        return items to token
    }

    /** Turns one section of a page into a shelf, or null when it is not a shelf of items. */
    fun shelf(section: JsonObject): Shelf? = rawShelf(section)?.let(::asMixStarter)

    /**
     * YouTube Music's "Song mixes" is a shelf of songs, each meant as the seed of a mix. It is
     * shown as "Start a mix", and tapping a song starts its mix (David's ask, 12 December 2026).
     */
    internal fun asMixStarter(shelf: Shelf): Shelf {
        val allSongs = shelf.items.isNotEmpty() && shelf.items.all { it is SongItem }
        if (!allSongs || !MIX_TITLE.containsMatchIn(shelf.title)) return shelf
        return shelf.copy(title = START_A_MIX, startsMixes = true)
    }

    const val START_A_MIX = "Start a mix"
    private val MIX_TITLE = Regex("""\bmix(es)?\b""", RegexOption.IGNORE_CASE)

    private fun rawShelf(section: JsonObject): Shelf? {
        section["musicCarouselShelfRenderer"].obj?.let { carousel ->
            val header = carousel.at("header", "musicCarouselShelfBasicHeaderRenderer")
            val title = header.at("title").text() ?: return null
            val items = carousel["contents"].objects.mapNotNull(::shelfEntry)
            if (items.isEmpty()) return null
            val more = header.at("moreContentButton", "buttonRenderer", "navigationEndpoint", "browseEndpoint")
                ?: header.at("title", "runs", 0, "navigationEndpoint", "browseEndpoint")
            return Shelf(
                title = title,
                items = items,
                subtitle = header.at("strapline").text(),
                moreBrowseId = more.at("browseId").str,
                moreParams = more.at("params").str,
            )
        }
        section["musicShelfRenderer"].obj?.let { shelf ->
            val title = shelf["title"].text() ?: return null
            val items = shelf["contents"].objects.mapNotNull(::shelfEntry)
            if (items.isEmpty()) return null
            val more = shelf.at("bottomEndpoint", "browseEndpoint")
                ?: shelf.at("title", "runs", 0, "navigationEndpoint", "browseEndpoint")
            return Shelf(title = title, items = items, moreBrowseId = more.at("browseId").str, moreParams = more.at("params").str)
        }
        section["gridRenderer"].obj?.let { grid ->
            val title = grid.at("header", "gridHeaderRenderer", "title").text() ?: return null
            val items = grid["items"].objects.mapNotNull(::shelfEntry)
            if (items.isEmpty()) return null
            return Shelf(title = title, items = items)
        }
        return null
    }

    private fun sectionList(root: JsonElement?): JsonElement? =
        root.at("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer")
            ?: root.at("contents", "twoColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer")
            ?: root.at("continuationContents", "sectionListContinuation")
            ?: root.findFirst("sectionListRenderer")

    private fun shelvesOf(sectionList: JsonElement?): List<Shelf> =
        sectionList.at("contents").objects.mapNotNull { runCatching { shelf(it) }.getOrNull() }

    // ---- home ----

    fun home(root: JsonObject): HomePage {
        val list = sectionList(root)
        val chips = list.at("header", "chipCloudRenderer", "chips").objects.mapNotNull { chip ->
            val c = chip["chipCloudChipRenderer"] ?: return@mapNotNull null
            val title = c.at("text").text() ?: return@mapNotNull null
            HomeChip(title = title, params = c.at("navigationEndpoint", "browseEndpoint", "params").str)
        }
        return HomePage(
            chips = chips,
            shelves = shelvesOf(list),
            continuation = list.at("continuations", 0, "nextContinuationData", "continuation").str,
        )
    }

    // ---- album ----

    fun album(root: JsonObject, browseId: String): AlbumPage {
        val header = root.findFirst("musicResponsiveHeaderRenderer") ?: root.findFirst("musicDetailHeaderRenderer")
        val title = header.at("title").text()?.trim() ?: throw InnerTubeException("Album page without a title")
        val straplineRuns = header.at("straplineTextOne", "runs").objects
        val subtitleRuns = header.at("subtitle", "runs").objects
        val artists = Parsers.artistsOf(straplineRuns).ifEmpty { Parsers.artistsOf(subtitleRuns) }
            .ifEmpty { header.at("straplineTextOne").text()?.let { listOf(com.daveans.frequency.core.model.ArtistRef(null, it)) }.orEmpty() }
        val year = subtitleRuns.firstNotNullOfOrNull { it["text"].str?.trim()?.takeIf(Parsers.YEAR::matches)?.toInt() }
        val thumbnail = header.at("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails").bestThumbnail()
            ?: header.at("thumbnail", "croppedSquareThumbnailRenderer", "thumbnail", "thumbnails").bestThumbnail()
        val album = Album(id = browseId, title = title, artists = artists, year = year, thumbnailUrl = thumbnail)
        val ref = AlbumRef(browseId, title)

        val shelf = root.at("contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer", "contents", 0, "musicShelfRenderer")
            ?: root.findFirst("musicShelfRenderer")
        val songs = shelf.at("contents").objects.mapNotNull { row ->
            val r = row["musicResponsiveListItemRenderer"].obj ?: return@mapNotNull null
            (runCatching { Parsers.responsiveItem(r) }.getOrNull() as? SongItem)?.song
        }.map { s ->
            s.copy(
                artists = s.artists.ifEmpty { artists },
                album = s.album ?: ref,
                thumbnailUrl = s.thumbnailUrl ?: thumbnail,
            )
        }

        val playlistId = root.findAll("playlistId").mapNotNull { it.str }.firstOrNull { it.startsWith("OLAK5uy_") }
            ?: root.at("microformat", "microformatDataRenderer", "urlCanonical").str?.substringAfter("list=", "")?.ifEmpty { null }
        val description = header.at("description", "musicDescriptionShelfRenderer", "description").text()
            ?: header.at("description").text()
        val otherVersions = root.at("contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer", "contents")
            .objects.drop(1).mapNotNull { runCatching { shelf(it) }.getOrNull() }.flatMap { it.items }

        return AlbumPage(
            album = album,
            songs = songs,
            playlistId = playlistId,
            subtitle = header.at("subtitle").text(),
            description = description,
            otherVersions = otherVersions,
        )
    }

    // ---- artist ----

    fun artist(root: JsonObject, browseId: String): ArtistPage {
        val header = root.at("header", "musicImmersiveHeaderRenderer")
            ?: root.at("header", "musicVisualHeaderRenderer")
            ?: root.findFirst("musicImmersiveHeaderRenderer")
            ?: root.findFirst("musicResponsiveHeaderRenderer")
        val name = header.at("title").text()?.trim() ?: throw InnerTubeException("Artist page without a name")
        val thumbnail = header.at("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails").bestThumbnail()
            ?: header.at("foregroundThumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails").bestThumbnail()
        val subscribers = header.at("subscriptionButton", "subscribeButtonRenderer", "subscriberCountText").text()
        val artist = Artist(id = browseId, name = name, thumbnailUrl = thumbnail, subtitle = subscribers)
        val radio = header.at("startRadioButton", "buttonRenderer", "navigationEndpoint", "watchPlaylistEndpoint", "playlistId").str
            ?: header.at("startRadioButton", "buttonRenderer", "navigationEndpoint", "watchEndpoint", "playlistId").str
        val shuffle = header.at("playButton", "buttonRenderer", "navigationEndpoint", "watchEndpoint", "playlistId").str
            ?: header.at("playButton", "buttonRenderer", "navigationEndpoint", "watchPlaylistEndpoint", "playlistId").str

        val list = sectionList(root)
        val sections = list.at("contents").objects
        var topSongs = emptyList<Song>()
        var topSongsMore: Shelf? = null
        val shelves = mutableListOf<Shelf>()
        for (section in sections) {
            val songShelf = section["musicShelfRenderer"]
            if (songShelf != null && topSongs.isEmpty()) {
                topSongs = songShelf.at("contents").objects.mapNotNull { row ->
                    val r = row["musicResponsiveListItemRenderer"].obj ?: return@mapNotNull null
                    (runCatching { Parsers.responsiveItem(r) }.getOrNull() as? SongItem)?.song
                }
                topSongsMore = runCatching { shelf(section) }.getOrNull()
                continue
            }
            runCatching { shelf(section) }.getOrNull()?.let(shelves::add)
        }
        return ArtistPage(
            artist = artist,
            description = header.at("description").text(),
            topSongs = topSongs,
            topSongsMoreId = topSongsMore?.moreBrowseId,
            topSongsMoreParams = topSongsMore?.moreParams,
            shelves = shelves,
            radioPlaylistId = radio,
            shufflePlaylistId = shuffle,
        )
    }

    // ---- playlist ----

    fun playlist(root: JsonObject, playlistId: String): PlaylistPage {
        val header = root.findFirst("musicResponsiveHeaderRenderer") ?: root.findFirst("musicDetailHeaderRenderer")
        val title = header.at("title").text()?.trim() ?: throw InnerTubeException("Playlist page without a title")
        val thumbnail = header.at("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails").bestThumbnail()
            ?: header.at("thumbnail", "croppedSquareThumbnailRenderer", "thumbnail", "thumbnails").bestThumbnail()
        val author = header.at("facepile", "avatarStackViewModel", "text", "content").str
            ?: header.at("straplineTextOne").text()
            ?: header.at("subtitle", "runs").objects.firstOrNull { it.at("navigationEndpoint") != null }?.get("text").str
        val shelf = root.findFirst("musicPlaylistShelfRenderer") ?: root.findFirst("musicShelfRenderer")
        val (songs, continuation) = playlistRows(shelf.at("contents"))
        return PlaylistPage(
            playlist = Playlist(id = playlistId, title = title, thumbnailUrl = thumbnail, songCount = null),
            author = author,
            subtitle = header.at("secondSubtitle").text() ?: header.at("subtitle").text(),
            songs = songs,
            continuation = continuation ?: shelf.at("continuations", 0, "nextContinuationData", "continuation").str,
        )
    }

    /** More songs of a long playlist. */
    fun playlistContinuation(root: JsonObject): Pair<List<Song>, String?> {
        val items = root.at("onResponseReceivedActions", 0, "appendContinuationItemsAction", "continuationItems")
            ?: root.at("continuationContents", "musicPlaylistShelfContinuation", "contents")
        val (songs, token) = playlistRows(items)
        return songs to (token ?: root.at("continuationContents", "musicPlaylistShelfContinuation", "continuations", 0, "nextContinuationData", "continuation").str)
    }

    private fun playlistRows(rows: JsonElement?): Pair<List<Song>, String?> {
        var token: String? = null
        val songs = rows.objects.mapNotNull { row ->
            row["continuationItemRenderer"]?.let { c ->
                token = c.at("continuationEndpoint", "continuationCommand", "token").str
                return@mapNotNull null
            }
            val r = row["musicResponsiveListItemRenderer"].obj ?: return@mapNotNull null
            (runCatching { Parsers.responsiveItem(r) }.getOrNull() as? SongItem)?.song
        }
        return songs to token
    }

    // ---- charts ----

    /**
     * The chart playlists on the Charts page, shelf by shelf: first "Video charts", then genre
     * charts where the country has them. Artists and podcasts are left out.
     */
    fun chartShelves(root: JsonObject): List<List<Playlist>> =
        shelvesOf(sectionList(root))
            .map { shelf -> shelf.items.filterIsInstance<PlaylistItem>().map { it.playlist } }
            .filter { it.isNotEmpty() }

    /**
     * The chart to show as Trending. Titles are in the person's language, so the pick goes by id
     * first: "Trending 20" is an auto-generated playlist (OLAK5uy_), the other charts are on the
     * YouTube Charts channel. Countries without Trending 20 (and Global) fall back to the first
     * video chart that isn't live performances, which is the daily top music videos.
     */
    fun trendingChart(shelves: List<List<Playlist>>): Playlist? {
        val all = shelves.flatten()
        return all.firstOrNull { it.id.startsWith(TRENDING_PREFIX) }
            ?: shelves.firstOrNull()?.firstOrNull { !LIVE.containsMatchIn(it.title) }
            ?: all.firstOrNull()
    }

    private const val TRENDING_PREFIX = "OLAK5uy_"
    private val LIVE = Regex("""\blive\b""", RegexOption.IGNORE_CASE)

    // ---- moods and genres ----

    fun moods(root: JsonObject): List<MoodSection> =
        sectionList(root).at("contents").objects.mapNotNull { section ->
            val grid = section["gridRenderer"] ?: return@mapNotNull null
            val title = grid.at("header", "gridHeaderRenderer", "title").text() ?: return@mapNotNull null
            val categories = grid.at("items").objects.mapNotNull { item ->
                val b = item["musicNavigationButtonRenderer"] ?: return@mapNotNull null
                val name = b.at("buttonText").text() ?: return@mapNotNull null
                val endpoint = b.at("clickCommand", "browseEndpoint") ?: return@mapNotNull null
                MoodCategory(
                    title = name,
                    color = b.at("solid", "leftStripeColor").long,
                    browseId = endpoint.at("browseId").str ?: return@mapNotNull null,
                    params = endpoint.at("params").str,
                )
            }
            if (categories.isEmpty()) null else MoodSection(title, categories)
        }

    /** A shelf's "More" page: every item on it, from all its sections. */
    fun shelfPage(root: JsonObject): Shelf {
        val title = root.at("header", "musicHeaderRenderer", "title").text()
            ?: root.findFirst("musicHeaderRenderer").at("title").text()
            ?: ""
        val items = shelvesOf(sectionList(root)).flatMap { it.items }.distinctBy { it.id }
        return Shelf(title = title, items = items)
    }

    fun moodPage(root: JsonObject): MoodPage {
        val title = root.at("header", "musicHeaderRenderer", "title").text()
            ?: root.findFirst("musicHeaderRenderer").at("title").text()
            ?: ""
        return MoodPage(title = title, shelves = shelvesOf(sectionList(root)))
    }
}
