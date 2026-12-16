package com.daveans.frequency.core.player

import android.graphics.Bitmap
import com.daveans.frequency.core.innertube.AudioQuality
import com.daveans.frequency.core.innertube.StreamResolver
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

/** What the playback and download services need from the app. The Application implements [Provider]. */
interface PlaybackDependencies {
    val okHttpClient: OkHttpClient
    val youTubeMusic: YouTubeMusic
    val streamResolver: StreamResolver

    /** The person's settings, kept current (audio options, autoplay, download rules). */
    val settings: StateFlow<UserSettings>

    /** The quality to stream at right now (depends on Wi-Fi or mobile data). */
    fun currentQuality(): AudioQuality

    /** The Song/Video switch on Now playing was used; the app remembers the choice in Settings. */
    fun setPlayVideos(on: Boolean) {}

    /** Add similar songs when the queue runs out. */
    val autoplayEnabled: Boolean

    /** A song started playing; the app records it in Listening history unless paused. */
    fun onSongPlayed(song: Song)

    /** Ids of liked songs, kept current, for the heart on the playing notification. */
    val likedSongIds: StateFlow<Set<String>> get() = NO_LIKES

    /** Likes or unlikes a song from the notification. */
    fun setLiked(song: Song, liked: Boolean) {}

    /**
     * A song has played for a while ([playedMs] so far); when signed in, the app tells YouTube
     * about the listen.
     */
    fun onSongListened(song: Song, playedMs: Long) {}

    /** The song, play state or like changed; the app redraws its home screen widgets. */
    fun onNowPlayingChanged(nowPlaying: NowPlaying) {}

    /**
     * The cover at [url] as a software bitmap, small enough to hand to the notification and lock
     * screen; null when it can't be loaded. The app loads it the way its screens do, so cached
     * and offline covers show there too.
     */
    suspend fun loadArtwork(url: String): Bitmap? = null

    /** The songs a Quick play tile starts (liked songs, downloads, Daily Mix); empty when there are none. */
    suspend fun quickPlaySongs(kind: QuickPlay): List<Song> = emptyList()

    /** A download changed state; the app keeps its Downloads list. [song] is known when it was added. */
    fun onDownloadChanged(songId: String, song: Song?, state: DownloadState, bytes: Long)

    /** A download was removed. */
    fun onDownloadRemoved(songId: String)

    interface Provider {
        val playbackDependencies: PlaybackDependencies
    }
}

private val NO_LIKES: StateFlow<Set<String>> = MutableStateFlow(emptySet())
