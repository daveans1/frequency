package com.daveans.frequency.core.model

/** The video picture heights offered in Settings. */
val VIDEO_QUALITIES = listOf(360, 480, 720, 1080)

/** The speeds offered for holding a video down. */
val VIDEO_HOLD_SPEEDS = listOf(1.5f, 2f, 3f)

/** How the app picks light or dark. */
enum class ThemeMode { System, Light, Dark }

/**
 * The app's colours. Tide (the default) uses the logo's cyan; Cover takes the accent from the
 * playing song's cover; SoftMono keeps the black-and-white look, softened.
 */
enum class ColorStyle { Tide, Cover, SoftMono }

/** Streaming quality for one kind of network. Auto picks High on unmetered networks. */
enum class StreamQuality { Auto, Normal, High }

/** The person's settings as the screens see them. Stored by core:datastore. */
data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val colorStyle: ColorStyle = ColorStyle.Tide,
    val tintPlayerFromCover: Boolean = true,
    /** The soft glow around the mini player (and the Now playing widget) while music plays. */
    val glowWhilePlaying: Boolean = true,
    val commentDotsOnSeekBar: Boolean = true,
    val hasFinishedWelcome: Boolean = false,
    /** A streaming client the person pinned, or null for Automatic. "PIPED" pins the proxy. */
    val pinnedStreamClient: String? = null,
    val hideVideoOnlyResults: Boolean = false,
    /** Add similar songs when the queue ends. */
    val autoplay: Boolean = true,
    /** Stop adding plays to Listening history. */
    val historyPaused: Boolean = false,
    val qualityWifi: StreamQuality = StreamQuality.High,
    val qualityMobile: StreamQuality = StreamQuality.Normal,
    /** Even out loudness between songs with the value YouTube sends. */
    val normalizeVolume: Boolean = true,
    val skipSilence: Boolean = false,
    /** Seconds of fade between songs; 0 is off. */
    val crossfadeSeconds: Int = 0,
    /** Music videos play as videos (on Now playing) rather than songs. Set by the Song/Video switch. */
    val playVideos: Boolean = false,
    /** The tallest video picture to stream, in lines: 360, 480, 720 or 1080. */
    val videoQuality: Int = 720,
    /** On mobile data, music videos play as songs. */
    val videoWifiOnly: Boolean = false,
    /** Timed lyrics shown as captions over a playing music video. */
    val videoCaptions: Boolean = true,
    /** Double-tap to seek and hold to speed up are switched off on the video. */
    val videoGesturesLocked: Boolean = false,
    /** How fast a music video plays while it is held down. */
    val videoHoldSpeed: Float = 2f,
    /** Leaving the app while a video plays keeps it going in a small floating window. */
    val videoPictureInPicture: Boolean = true,
    /** The picture height music videos are downloaded at, in lines (see [VIDEO_QUALITIES]). */
    val videoDownloadQuality: Int = 480,
    val downloadWifiOnly: Boolean = true,
    /** The most downloads (songs and videos together) may take, in megabytes. */
    val downloadLimitMb: Long = 10L * 1024,
    val autoDownloadLiked: Boolean = false,
    /** A language tag for YouTube content, or null to follow the phone. */
    val contentLanguage: String? = null,
    /** A two-letter country for YouTube content, or null to follow the phone. */
    val contentCountry: String? = null,
    /** The Piped instance's API address, or null when the proxy is off. */
    val pipedInstance: String? = null,
    /** The built-in equalizer. */
    val equalizerEnabled: Boolean = false,
    /** A preset of the phone's equalizer, or -1 for the band levels below. */
    val equalizerPreset: Int = -1,
    /** Band levels in millibels, lowest band first, for a custom setting. */
    val equalizerLevels: List<Int> = emptyList(),
    /** What was marked "Not interested", left out of everything the app suggests. */
    val notInterested: NotInterested = NotInterested.NONE,
)
