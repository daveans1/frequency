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

internal fun songUri(videoId: String): Uri = "$SONG_SCHEME://song/$videoId".toUri()

internal fun Uri.songId(): String? = if (scheme == SONG_SCHEME) lastPathSegment else null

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
