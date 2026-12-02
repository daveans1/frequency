package com.daveans.frequency.core.database

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SongEntity::class,
        SearchHistoryEntity::class,
        HiddenCommentAuthorEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        SavedAlbumEntity::class,
        SavedArtistEntity::class,
        SavedPlaylistEntity::class,
        HistoryEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class FrequencyDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun hiddenCommentAuthorDao(): HiddenCommentAuthorDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun savedDao(): SavedDao
    abstract fun historyDao(): HistoryDao

    companion object {
        fun create(context: Context): FrequencyDatabase =
            Room.databaseBuilder(context.applicationContext, FrequencyDatabase::class.java, "frequency.db")
                .build()
    }
}
