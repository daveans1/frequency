package com.daveans.frequency.core.player

import com.daveans.frequency.core.innertube.AudioQuality
import com.daveans.frequency.core.innertube.StreamResolver
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.Song
import okhttp3.OkHttpClient

/** What the playback service needs from the app. The Application implements [Provider]. */
interface PlaybackDependencies {
    val okHttpClient: OkHttpClient
    val youTubeMusic: YouTubeMusic
    val streamResolver: StreamResolver

    /** The quality to stream at right now (depends on Wi-Fi or mobile data). */
    fun currentQuality(): AudioQuality

    /** Add similar songs when the queue runs out. */
    val autoplayEnabled: Boolean

    /** A song started playing; the app records it in Listening history unless paused. */
    fun onSongPlayed(song: Song)

    interface Provider {
        val playbackDependencies: PlaybackDependencies
    }
}
