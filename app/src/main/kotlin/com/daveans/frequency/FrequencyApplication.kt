package com.daveans.frequency

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.daveans.frequency.core.database.FrequencyDatabase
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.database.SearchHistoryRepository
import com.daveans.frequency.core.datastore.RemoteConfigRepository
import com.daveans.frequency.core.datastore.SettingsRepository
import com.daveans.frequency.core.innertube.AudioQuality
import com.daveans.frequency.core.innertube.CommentSource
import com.daveans.frequency.core.innertube.YouTubeCommentSource
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.flow.map
import com.daveans.frequency.core.innertube.InnerTube
import com.daveans.frequency.core.innertube.NewPipeFallback
import com.daveans.frequency.core.innertube.StreamResolver
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.UserSettings
import com.daveans.frequency.core.player.PlaybackDependencies
import com.daveans.frequency.core.player.PlayerConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class FrequencyApplication : Application(), PlaybackDependencies.Provider, SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override val playbackDependencies: PlaybackDependencies get() = container

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch { container.remoteConfig.refreshIfStale() }
    }

    /** Covers decoded at display size, memory cache capped at about 15% of app memory. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.okHttpClient })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.15).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("images"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            .crossfade(120)
            .build()
}

/**
 * The app's shared objects, created once and only when first used. Plain constructor
 * injection keeps start-up fast and memory low; a DI library can come later if it earns its place.
 */
class AppContainer(private val application: Application) : PlaybackDependencies {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settingsRepository: SettingsRepository by lazy { SettingsRepository.create(application) }

    /** Settings as a value the player can read at any moment. */
    val settings: StateFlow<UserSettings> by lazy {
        settingsRepository.settings.stateIn(appScope, SharingStarted.Eagerly, UserSettings())
    }

    private val database: FrequencyDatabase by lazy { FrequencyDatabase.create(application) }

    val searchHistoryRepository: SearchHistoryRepository by lazy {
        SearchHistoryRepository(database.searchHistoryDao())
    }

    val libraryRepository: LibraryRepository by lazy { LibraryRepository(database) }

    override val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val remoteConfig: RemoteConfigRepository by lazy { RemoteConfigRepository(application, okHttpClient) }

    override val youTubeMusic: YouTubeMusic by lazy { YouTubeMusic(InnerTube(okHttpClient)) }

    override val streamResolver: StreamResolver by lazy {
        StreamResolver(
            player = youTubeMusic::player,
            clientOrder = { remoteConfig.config.value.streamClientOrder },
            pinnedClient = { settings.value.pinnedStreamClient },
            fallback = NewPipeFallback(okHttpClient),
        )
    }

    val playerConnection: PlayerConnection by lazy { PlayerConnection(application) }

    val commentSource: CommentSource by lazy { YouTubeCommentSource(youTubeMusic) }

    override val autoplayEnabled: Boolean get() = settings.value.autoplay

    override fun onSongPlayed(song: Song) {
        if (settings.value.historyPaused) return
        appScope.launch { libraryRepository.recordPlay(song) }
    }

    /** History pause as a flow for the history page. */
    val historyPaused: StateFlow<Boolean> by lazy {
        settings.map { it.historyPaused }.stateIn(appScope, SharingStarted.Eagerly, false)
    }

    /** High on Wi-Fi and other unmetered networks, Normal on mobile data (setting in phase 3). */
    override fun currentQuality(): AudioQuality {
        val cm = application.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return if (cm.isActiveNetworkMetered) AudioQuality.Normal else AudioQuality.High
    }
}
