package com.daveans.frequency.core.innertube

/**
 * A YouTube app profile that InnerTube accepts. The list mirrors the kinds of clients the old
 * Frequency used (see docs/ARCHITECTURE.md › Playback). Which ones are tried, and in what order,
 * comes from the remote config, so a client that YouTube breaks can be moved down for everyone
 * without an app update.
 *
 * Versions change a few times a year; when one stops working, update it here or override the
 * order in site/remote-config/v1.json.
 */
data class YouTubeClient(
    val name: String,
    val clientName: String,
    val clientVersion: String,
    /** The numeric id sent as X-YouTube-Client-Name. */
    val clientId: Int,
    val userAgent: String,
    val host: String = "https://www.youtube.com",
    val osName: String? = null,
    val osVersion: String? = null,
    val deviceMake: String? = null,
    val deviceModel: String? = null,
    val androidSdkVersion: Int? = null,
    /** Stream links come back without a signature to decode. */
    val givesDirectUrls: Boolean = true,
    /** Can play age-restricted songs without a sign-in. */
    val playsAgeRestricted: Boolean = false,
    /**
     * Sends the YouTube Music sign-in, when there is one: YouTube Music's web app, and YouTube's
     * web app for comments (the same Google sign-in covers both).
     */
    val sendsCookie: Boolean = false,
) {
    companion object {
        private const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        /** YouTube Music's web app. Used for search, suggestions, pages and the `next` queue. */
        val WEB_REMIX = YouTubeClient(
            name = "WEB_REMIX",
            clientName = "WEB_REMIX",
            clientVersion = "1.20250514.03.00",
            clientId = 67,
            userAgent = WEB_UA,
            host = "https://music.youtube.com",
            givesDirectUrls = false,
            sendsCookie = true,
        )

        /** YouTube's own web app. Used only to read comments, which YouTube Music's web app doesn't serve. */
        val WEB = YouTubeClient(
            name = "WEB",
            clientName = "WEB",
            clientVersion = "2.20250514.01.00",
            clientId = 1,
            userAgent = WEB_UA,
            givesDirectUrls = false,
            sendsCookie = true,
        )

        val VISIONOS = YouTubeClient(
            name = "VISIONOS",
            clientName = "VISIONOS",
            clientVersion = "0.1",
            clientId = 101,
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
            osName = "visionOS",
            osVersion = "1.3.21O771",
            deviceMake = "Apple",
            deviceModel = "RealityDevice",
        )

        val ANDROID_VR = YouTubeClient(
            name = "ANDROID_VR",
            clientName = "ANDROID_VR",
            clientVersion = "1.62.27",
            clientId = 28,
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            osName = "Android",
            osVersion = "12L",
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            androidSdkVersion = 32,
        )

        val IOS = YouTubeClient(
            name = "IOS",
            clientName = "IOS",
            clientVersion = "20.10.4",
            clientId = 5,
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            osName = "iPhone",
            osVersion = "18.3.2.22D82",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
        )

        val IPADOS = IOS.copy(
            name = "IPADOS",
            userAgent = "com.google.ios.youtube/20.10.4 (iPad7,6; U; CPU iPadOS 17_7_10 like Mac OS X;)",
            osName = "iPadOS",
            osVersion = "17.7.10.21H450",
            deviceModel = "iPad7,6",
        )

        val TVHTML5_SIMPLY_EMBEDDED_PLAYER = YouTubeClient(
            name = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            clientVersion = "2.0",
            clientId = 85,
            userAgent = "Mozilla/5.0 (PlayStation; PlayStation 4/12.00) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.4 Safari/605.1.15",
            givesDirectUrls = false,
            playsAgeRestricted = true,
        )

        /** Clients this build knows how to call, by the names the remote config uses. */
        val known: Map<String, YouTubeClient> = listOf(
            WEB_REMIX, VISIONOS, ANDROID_VR, IOS, IPADOS, TVHTML5_SIMPLY_EMBEDDED_PLAYER,
        ).associateBy { it.name }
    }
}
