package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.Album
import com.daveans.frequency.core.model.Artist
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.Comment
import com.daveans.frequency.core.model.Playlist
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song

enum class SearchFilter(internal val params: String?) {
    All(null),
    Songs("EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"),
    Videos("EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D"),
    Albums("EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D"),
    Artists("EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D"),
    Playlists("EgeKAQQoAEABagoQCRAKEAUQAxAE"),
}

data class SearchPage(
    val topResult: BrowseItem?,
    val items: List<BrowseItem>,
    val continuation: String? = null,
)

data class SearchSuggestions(
    val queries: List<String>,
    val items: List<BrowseItem>,
)

/** One audio format offered for a song. */
data class AudioFormat(
    val itag: Int,
    val url: String?,
    val signatureCipher: String?,
    val mimeType: String,
    val bitrate: Int,
    val contentLength: Long?,
) {
    val isOpus get() = mimeType.contains("opus")
    val isAac get() = mimeType.contains("mp4a")
}

/** One video-only format offered for a music video (its picture, without sound). */
data class VideoFormat(
    val itag: Int,
    val url: String?,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val bitrate: Int,
    val contentLength: Long?,
) {
    /** H.264, which every phone decodes in hardware. */
    val isAvc get() = mimeType.contains("avc1")
    val isVp9 get() = mimeType.contains("vp9") || mimeType.contains("vp09")
}

sealed interface PlayerResponse {
    data class Playable(
        val videoId: String,
        val formats: List<AudioFormat>,
        val loudnessDb: Double?,
        val expiresInSeconds: Long?,
        val durationMs: Long?,
        /** The picture-only formats, for playing a music video. Empty for songs. */
        val videoFormats: List<VideoFormat> = emptyList(),
    ) : PlayerResponse

    /** YouTube said no: [status] is its own code, e.g. LOGIN_REQUIRED or UNPLAYABLE. */
    data class Blocked(val status: String, val reason: String?) : PlayerResponse {
        val isAgeRestricted: Boolean
            get() = status == "LOGIN_REQUIRED" && reason.orEmpty().contains("age", ignoreCase = true) ||
                status == "AGE_CHECK_REQUIRED" || status == "AGE_VERIFICATION_REQUIRED"
        val isRemoved: Boolean get() = status == "ERROR"

        /** "Sign in to confirm you're not a bot": about this visit, not about the song. */
        val isBotCheck: Boolean
            get() = !isAgeRestricted &&
                // The reason comes in the person's language, so the code is what counts most.
                (status == "LOGIN_REQUIRED" || Regex("\\bbot\\b", RegexOption.IGNORE_CASE).containsMatchIn(reason.orEmpty()))
    }
}

/** The `next` answer: the queue YouTube Music would play, with song versions of music videos. */
data class NextPage(
    val items: List<Song>,
    /** Continue the radio from here when the queue runs out (phase 2 autoplay). */
    val continuation: String?,
    /** The Lyrics tab of the first song, when YouTube Music has lyrics for it. */
    val lyricsBrowseId: String? = null,
)

/** A chip at the top of Home ("Relax", "Energize"); [params] reloads Home filtered by it. */
data class HomeChip(val title: String, val params: String?)

data class HomePage(
    val chips: List<HomeChip>,
    val shelves: List<Shelf>,
    /** Loads more shelves further down Home. */
    val continuation: String?,
)

data class AlbumPage(
    val album: Album,
    val songs: List<Song>,
    /** The album's own playlist id (OLAK5uy_…), used for its share link. */
    val playlistId: String?,
    val subtitle: String?,
    val description: String?,
    val otherVersions: List<BrowseItem>,
)

data class ArtistPage(
    val artist: Artist,
    val description: String?,
    val topSongs: List<Song>,
    /** Where "See all" on Top songs leads: usually a playlist of all their songs. */
    val topSongsMoreId: String? = null,
    val topSongsMoreParams: String? = null,
    /** Albums, singles, videos, "Fans might also like"… */
    val shelves: List<Shelf>,
    /** Starts the artist's radio. */
    val radioPlaylistId: String?,
    /** Plays all their songs shuffled. */
    val shufflePlaylistId: String?,
)

data class PlaylistPage(
    val playlist: Playlist,
    val author: String?,
    val subtitle: String?,
    val songs: List<Song>,
    val continuation: String?,
)

/**
 * One of YouTube Music's charts with its songs, for Trending on Search. [title] is the chart's own
 * name from the Charts page ("Trending 20 Nigeria", "Daily Top Music Videos - Global").
 */
data class Chart(val playlistId: String, val title: String, val songs: List<Song>)

/** A tile in Search's Browse grid: a mood or a genre. */
data class MoodCategory(
    val title: String,
    /** The tile's stripe colour as ARGB, when YouTube gives one. */
    val color: Long?,
    val browseId: String,
    val params: String?,
)

data class MoodSection(val title: String, val categories: List<MoodCategory>)

data class MoodPage(val title: String, val shelves: List<Shelf>)

/** How YouTube sorts comments. "By time" is sorted on the phone over loaded comments. */
enum class CommentSort { Top, Newest }

data class CommentsPage(
    val comments: List<Comment>,
    /** Loads the next page, or null at the end. */
    val continuation: String?,
    /** "1.2K", as YouTube words the total, when known. */
    val countText: String?,
    /** Tokens that reload the list in each sort order. */
    val sortTokens: Map<CommentSort, String> = emptyMap(),
    /** Parameters for posting a new comment; only present when signed in and comments are open. */
    val createParams: String? = null,
)

/** Where a video's comments stand. */
sealed interface CommentsStart {
    /** The first page token. */
    data class Ready(val token: String, val countText: String?) : CommentsStart

    /** The uploader turned comments off, or the video is made for kids. */
    data object TurnedOff : CommentsStart
}

/** A list from the signed-in library; [complete] is false when it stopped before the end. */
data class LibraryList<T>(val items: List<T>, val complete: Boolean)
