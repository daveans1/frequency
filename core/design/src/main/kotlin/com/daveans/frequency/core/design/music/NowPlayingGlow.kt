package com.daveans.frequency.core.design.music

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.AuraColors
import com.daveans.frequency.core.design.component.aura
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.SongItem

/**
 * What is playing, for the glow around the playing song's cover and around the album, playlist,
 * artist, Liked songs or Downloads it was started from. [colors] is null when the glow is
 * turned off in Settings, which hides every glow.
 */
@Immutable
data class NowPlayingGlow(
    val songId: String? = null,
    val source: QueueSource? = null,
    val playing: Boolean = false,
    val colors: AuraColors? = null,
) {
    fun isSong(id: String): Boolean = songId != null && songId == id

    /** Whether music was started from this collection (same kind, and the same id where it has one). */
    fun isSource(other: QueueSource?): Boolean {
        val current = source ?: return false
        if (other == null || current.kind != other.kind) return false
        return when (current.kind) {
            QueueSource.Kind.LikedSongs, QueueSource.Kind.Downloads -> true
            QueueSource.Kind.Album, QueueSource.Kind.Playlist, QueueSource.Kind.Artist ->
                current.id != null && sameId(current.id, other.id)
            else -> false
        }
    }

    /** A song is matched by id; an album, playlist or artist by being what the music was started from. */
    fun isItem(item: BrowseItem): Boolean = when (item) {
        is SongItem -> isSong(item.song.id)
        is AlbumItem -> isSource(QueueSource(item.title, QueueSource.Kind.Album, item.id))
        is ArtistItem -> isSource(QueueSource(item.title, QueueSource.Kind.Artist, item.id))
        is PlaylistItem -> if (item.id.removePrefix("VL") in LIKED_IDS) {
            isSource(QueueSource(item.title, QueueSource.Kind.LikedSongs))
        } else {
            isSource(QueueSource(item.title, QueueSource.Kind.Playlist, item.id))
        }
    }

    private fun sameId(a: String?, b: String?): Boolean =
        a != null && b != null && a.removePrefix("VL") == b.removePrefix("VL")

    private companion object {
        /** Liked songs as YouTube Music names it, and as the app's own pages do. */
        val LIKED_IDS = setOf("LM", "liked")
    }
}

/** Provided once at the top of the app; the default glows nothing. */
val LocalNowPlayingGlow = compositionLocalOf { NowPlayingGlow() }

/**
 * The aura (see [aura]) around a cover or tile when [matches] says it is what's playing. It
 * shows while music plays and fades on pause. Covers that don't match add nothing at all, so a
 * long list costs one check per row. [small] gives rows a tighter edge and halo than big covers.
 */
fun Modifier.nowPlayingGlow(
    cornerRadius: Dp,
    small: Boolean = false,
    matches: (NowPlayingGlow) -> Boolean,
): Modifier = composed {
    val glow = LocalNowPlayingGlow.current
    if (!matches(glow)) return@composed this
    aura(
        colors = glow.colors,
        active = glow.playing,
        cornerRadius = cornerRadius,
        strokeWidth = if (small) 2.dp else 2.5.dp,
        haloWidth = if (small) 5.dp else 12.dp,
        turnMillis = if (small) 9_000 else 14_000,
    )
}
