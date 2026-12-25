@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.daveans.frequency.core.player

import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.daveans.frequency.core.model.AlbumRef
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.Song

/** Songs travel through Media3 as MediaItems. The audio link is found only when it is needed. */
internal const val SONG_SCHEME = "frequency"

private const val EXTRA_ARTIST_IDS = "artistIds"
private const val EXTRA_ARTIST_NAMES = "artistNames"
private const val EXTRA_ALBUM_ID = "albumId"
private const val EXTRA_IS_VIDEO = "isVideo"
private const val EXTRA_DURATION = "durationMs"
private const val EXTRA_VIDEO_ID = "musicVideoId"
private const val EXTRA_VIDEO_LOOKED_UP = "musicVideoLookedUp"

internal fun songUri(videoId: String): Uri = "$SONG_SCHEME://song/$videoId".toUri()

internal fun Uri.songId(): String? = if (scheme == SONG_SCHEME && host == HOST_SONG) lastPathSegment else null

// ---- music videos ----
// A queue item playing as a video has the link `frequency://video/{videoId}`. The player opens it
// as two parts read side by side: the video's sound and its picture (see VideoMediaSource).

private const val HOST_SONG = "song"
private const val HOST_VIDEO = "video"
private const val HOST_VIDEO_SOUND = "videosound"
private const val HOST_VIDEO_PICTURE = "videopicture"

// The picture height is part of each link, so choosing another quality makes a new link and the
// player loads the video again at the new size, from the same moment.
private const val QUERY_HEIGHT = "h"

internal fun videoUri(videoId: String, maxHeight: Int): Uri = "$SONG_SCHEME://$HOST_VIDEO/$videoId?$QUERY_HEIGHT=$maxHeight".toUri()

internal fun videoSoundUri(videoId: String, maxHeight: Int): Uri =
    "$SONG_SCHEME://$HOST_VIDEO_SOUND/$videoId?$QUERY_HEIGHT=$maxHeight".toUri()

internal fun videoPictureUri(videoId: String, maxHeight: Int): Uri =
    "$SONG_SCHEME://$HOST_VIDEO_PICTURE/$videoId?$QUERY_HEIGHT=$maxHeight".toUri()

/** The tallest picture a video link asks for. */
internal fun Uri.videoMaxHeight(): Int = getQueryParameter(QUERY_HEIGHT)?.toIntOrNull() ?: DEFAULT_VIDEO_HEIGHT

private const val DEFAULT_VIDEO_HEIGHT = 720

/** The music video a queue item's link plays, or null when it plays as a song. */
internal fun Uri.playingVideoId(): String? = if (scheme == SONG_SCHEME && host == HOST_VIDEO) lastPathSegment else null

/** One part of a playing music video. */
internal enum class VideoPart { Sound, Picture }

internal fun Uri.videoPart(): Pair<VideoPart, String>? {
    if (scheme != SONG_SCHEME) return null
    val id = lastPathSegment ?: return null
    return when (host) {
        HOST_VIDEO_SOUND -> VideoPart.Sound to id
        HOST_VIDEO_PICTURE -> VideoPart.Picture to id
        else -> null
    }
}

/** Whether this queue item is playing as a music video right now. */
internal val MediaItem.isPlayingVideo: Boolean get() = localConfiguration?.uri?.playingVideoId() != null

/** The music video this item can show: itself when it is a video, else its linked video, if known. */
internal fun MediaItem.musicVideoId(): String? {
    val extras = mediaMetadata.extras
    return if (extras?.getBoolean(EXTRA_IS_VIDEO) == true) mediaId else extras?.getString(EXTRA_VIDEO_ID)
}

/** Whether YouTube Music was already asked for this song's music video. */
internal val MediaItem.videoLookedUp: Boolean get() = mediaMetadata.extras?.getBoolean(EXTRA_VIDEO_LOOKED_UP) == true

/** The item with what YouTube Music said about its music video ([videoId], or none). */
internal fun MediaItem.withLookedUpVideo(videoId: String?): MediaItem {
    val extras = Bundle(mediaMetadata.extras ?: Bundle()).apply {
        putBoolean(EXTRA_VIDEO_LOOKED_UP, true)
        if (videoId != null && !getBoolean(EXTRA_IS_VIDEO)) putString(EXTRA_VIDEO_ID, videoId)
    }
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}

/** The item set to play as its music video ([videoId], at most [maxHeight] lines tall) or, with null, as a song. */
internal fun MediaItem.playingAs(videoId: String?, maxHeight: Int): MediaItem {
    val uri = if (videoId != null) videoUri(videoId, maxHeight) else songUri(mediaId)
    if (localConfiguration?.uri == uri) return this
    return buildUpon().setUri(uri).setCustomCacheKey(mediaId).build()
}

/**
 * What the item playing now ([playing]) becomes when the switch, the settings or the network want
 * it as [wanted]. From video to song it stays as it is, so its sound goes on without a gap; any
 * other change needs a new link.
 */
internal fun playingItemAfterSwitch(playing: MediaItem, wanted: MediaItem): MediaItem =
    if (playing.isPlayingVideo && !wanted.isPlayingVideo) playing else wanted

fun Song.toMediaItem(): MediaItem {
    val extras = Bundle().apply {
        putStringArray(EXTRA_ARTIST_IDS, artists.map { it.id.orEmpty() }.toTypedArray())
        putStringArray(EXTRA_ARTIST_NAMES, artists.map { it.name }.toTypedArray())
        album?.let { putString(EXTRA_ALBUM_ID, it.id) }
        putBoolean(EXTRA_IS_VIDEO, isVideo)
        durationMs?.let { putLong(EXTRA_DURATION, it) }
        musicVideoId?.let { putString(EXTRA_VIDEO_ID, it) }
    }
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(songUri(id))
        .setCustomCacheKey(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artistsText)
                .setAlbumTitle(album?.title)
                .setArtworkUri(thumbnailUrl?.toUri())
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(extras)
                .build(),
        )
        .build()
}

fun MediaItem.toSong(): Song {
    val meta = mediaMetadata
    val extras = meta.extras
    val ids = extras?.getStringArray(EXTRA_ARTIST_IDS)
    val names = extras?.getStringArray(EXTRA_ARTIST_NAMES)
    val artists = names?.mapIndexed { i, name -> ArtistRef(ids?.getOrNull(i)?.ifEmpty { null }, name) }
        ?: listOfNotNull(meta.artist?.toString()?.let { ArtistRef(null, it) })
    val albumId = extras?.getString(EXTRA_ALBUM_ID)
    return Song(
        id = mediaId,
        title = meta.title?.toString().orEmpty(),
        artists = artists,
        album = if (albumId != null && meta.albumTitle != null) AlbumRef(albumId, meta.albumTitle.toString()) else null,
        durationMs = extras?.getLong(EXTRA_DURATION)?.takeIf { it > 0 },
        thumbnailUrl = meta.artworkUri?.toString(),
        isVideo = extras?.getBoolean(EXTRA_IS_VIDEO) ?: false,
        musicVideoId = extras?.getString(EXTRA_VIDEO_ID),
    )
}
