package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.BrowseItem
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

sealed interface PlayerResponse {
    data class Playable(
        val videoId: String,
        val formats: List<AudioFormat>,
        val loudnessDb: Double?,
        val expiresInSeconds: Long?,
        val durationMs: Long?,
    ) : PlayerResponse

    /** YouTube said no: [status] is its own code, e.g. LOGIN_REQUIRED or UNPLAYABLE. */
    data class Blocked(val status: String, val reason: String?) : PlayerResponse {
        val isAgeRestricted: Boolean
            get() = status == "LOGIN_REQUIRED" && reason.orEmpty().contains("age", ignoreCase = true) ||
                status == "AGE_CHECK_REQUIRED" || status == "AGE_VERIFICATION_REQUIRED"
        val isRemoved: Boolean get() = status == "ERROR"
    }
}

/** The `next` answer: the queue YouTube Music would play, with song versions of music videos. */
data class NextPage(
    val items: List<Song>,
    /** Continue the radio from here when the queue runs out (phase 2 autoplay). */
    val continuation: String?,
)
