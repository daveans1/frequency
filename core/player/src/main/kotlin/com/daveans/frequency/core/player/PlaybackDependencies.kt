package com.daveans.frequency.core.player

import com.daveans.frequency.core.innertube.AudioQuality
import com.daveans.frequency.core.innertube.StreamResolver
import com.daveans.frequency.core.innertube.YouTubeMusic
import okhttp3.OkHttpClient

/** What the playback service needs from the app. The Application implements [Provider]. */
interface PlaybackDependencies {
    val okHttpClient: OkHttpClient
    val youTubeMusic: YouTubeMusic
    val streamResolver: StreamResolver

    /** The quality to stream at right now (depends on Wi-Fi or mobile data). */
    fun currentQuality(): AudioQuality

    interface Provider {
        val playbackDependencies: PlaybackDependencies
    }
}
