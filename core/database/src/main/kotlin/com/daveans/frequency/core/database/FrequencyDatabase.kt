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
        DownloadEntity::class,
        LyricsEntity::class,
        SyncActionEntity::class,
    ],
    version = 4,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class FrequencyDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun hiddenCommentAuthorDao(): HiddenCommentAuthorDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun savedDao(): SavedDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun syncDao(): SyncDao

    companion object {
        const val FILE_NAME = "frequency.db"

        fun create(context: Context): FrequencyDatabase =
            Room.databaseBuilder(context.applicationContext, FrequencyDatabase::class.java, FILE_NAME)
                .build()
    }
}
