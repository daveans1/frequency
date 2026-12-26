package com.daveans.frequency.core.datastore

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The small remote config file served from GitHub Pages (see docs/ARCHITECTURE.md, 7b).
 * It can only change these known values and never runs code. Fetching and caching it arrive
 * in phase 1; this phase defines the format, the safe parser and the built-in defaults.
 */
@Serializable
data class RemoteConfig(
    val schemaVersion: Int = SCHEMA_VERSION,
    /** Versions below this see an "update Frequency" message. */
    val minAppVersionCode: Int = 1,
    /** Order in which YouTube clients are tried for stream links. */
    val streamClientOrder: List<String> = DEFAULT_CLIENT_ORDER,
    val features: Features = Features(),
    /** An optional banner, e.g. "Playback is down right now. A fix is coming." */
    val message: Message? = null,
) {
    @Serializable
    data class Features(
        val readComments: Boolean = true,
        val postComments: Boolean = true,
        val commentDots: Boolean = true,
    )

    @Serializable
    data class Message(
        val id: String,
        val text: String,
        val kind: Kind = Kind.Info,
    ) {
        @Serializable
        enum class Kind {
            @SerialName("info") Info,
            @SerialName("playback") Playback,
            @SerialName("update") Update,
        }
    }

    companion object {
        const val SCHEMA_VERSION = 1
        const val MAX_MESSAGE_LENGTH = 280
        const val MAX_CLIENTS = 20

        val DEFAULT_CLIENT_ORDER = listOf(
            "VISIONOS",
            "IOS_PRODUCER",
            "WEB_REMIX",
            "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            "TVHTML5",
            "ANDROID_CREATOR",
            "IPADOS",
            "IOS",
            "ANDROID",
            "WEB",
            "WEB_CREATOR",
            "ANDROID_VR",
        )

        val Default = RemoteConfig()
    }
}

/** Parses and checks the remote config. Anything it does not trust falls back to [fallback]. */
object RemoteConfigParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val clientName = Regex("^[A-Z0-9_]{2,40}$")

    fun parse(text: String, fallback: RemoteConfig = RemoteConfig.Default): RemoteConfig {
        val parsed = runCatching { json.decodeFromString(RemoteConfig.serializer(), text) }
            .getOrNull() ?: return fallback
        if (parsed.schemaVersion != RemoteConfig.SCHEMA_VERSION) return fallback
        val clients = parsed.streamClientOrder
            .filter { clientName.matches(it) }
            .distinct()
            .take(RemoteConfig.MAX_CLIENTS)
            .ifEmpty { fallback.streamClientOrder }
        val message = parsed.message?.takeIf {
            it.id.isNotBlank() && it.text.isNotBlank() && it.text.length <= RemoteConfig.MAX_MESSAGE_LENGTH
        }
        return parsed.copy(
            minAppVersionCode = parsed.minAppVersionCode.coerceAtLeast(1),
            streamClientOrder = clients,
            message = message,
        )
    }
}
