package com.daveans.frequency.feature.settings

import kotlinx.coroutines.flow.StateFlow

/** Facts about the installed app, passed in from the app module. */
data class AppInfo(
    val versionName: String,
    val versionCode: Int,
    val sourceCodeUrl: String = "https://github.com/daveans1/frequency",
)

/** A credit on the licences page. */
internal data class Credit(val name: String, val licence: String, val url: String)

internal val Credits = listOf(
    Credit("Inter Tight", "SIL Open Font License 1.1", "https://github.com/rsms/inter-tight"),
    Credit("Jetpack Compose and Material 3", "Apache License 2.0", "https://developer.android.com/jetpack/androidx"),
    Credit("AndroidX Core, Activity, Lifecycle, Navigation", "Apache License 2.0", "https://developer.android.com/jetpack/androidx"),
    Credit("NewPipe Extractor", "GNU General Public License 3.0", "https://github.com/TeamNewPipe/NewPipeExtractor"),
    Credit("Media3 (ExoPlayer)", "Apache License 2.0", "https://github.com/androidx/media"),
    Credit("LRCLIB (lyrics)", "Open lyrics database, free to use", "https://lrclib.net"),
    Credit("OkHttp", "Apache License 2.0", "https://github.com/square/okhttp"),
    Credit("Coil", "Apache License 2.0", "https://github.com/coil-kt/coil"),
    Credit("Room", "Apache License 2.0", "https://developer.android.com/jetpack/androidx/releases/room"),
    Credit("DataStore", "Apache License 2.0", "https://developer.android.com/jetpack/androidx/releases/datastore"),
    Credit("Material Symbols and Icons", "Apache License 2.0", "https://github.com/google/material-design-icons"),
    Credit("Kotlin, kotlinx.coroutines, kotlinx.serialization", "Apache License 2.0", "https://github.com/JetBrains/kotlin"),
)

/** A newer Frequency on GitHub Releases. */
data class AppUpdate(val versionName: String, val notes: String?, val apkUrl: String, val pageUrl: String, val sizeBytes: Long?)

/** Where the update check stands. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val update: AppUpdate) : UpdateState
    data class Downloading(val update: AppUpdate, val progress: Float?) : UpdateState

    /** Downloaded; Android's installer is (or can be) open to confirm. */
    data class Ready(val update: AppUpdate) : UpdateState
    data object Failed : UpdateState
}

/** App updates from GitHub Releases, implemented by the app. */
interface UpdateActions {
    val state: StateFlow<UpdateState>

    /** Check automatically once a day. */
    val autoCheck: StateFlow<Boolean>
    fun setAutoCheck(enabled: Boolean)
    fun check()

    /** Downloads the update, then opens Android's installer, which always asks to confirm. */
    fun download()

    /** Stops a download in progress and throws away what came down; the update stays on offer. */
    fun cancelDownload()
}
