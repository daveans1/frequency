package com.daveans.frequency

import android.app.Application
import com.daveans.frequency.core.database.FrequencyDatabase
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.database.SearchHistoryRepository
import com.daveans.frequency.core.datastore.SettingsRepository

class FrequencyApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/**
 * The app's shared objects, created once and only when first used. Plain constructor
 * injection keeps start-up fast and memory low; a DI library can come later if it earns its place.
 */
class AppContainer(private val application: Application) {
    val settingsRepository: SettingsRepository by lazy { SettingsRepository.create(application) }

    private val database: FrequencyDatabase by lazy { FrequencyDatabase.create(application) }

    val searchHistoryRepository: SearchHistoryRepository by lazy {
        SearchHistoryRepository(database.searchHistoryDao())
    }

    val libraryRepository: LibraryRepository by lazy { LibraryRepository(database.songDao()) }
}
