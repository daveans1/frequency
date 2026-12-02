package com.daveans.frequency.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SongEntity::class,
        SearchHistoryEntity::class,
        HiddenCommentAuthorEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class FrequencyDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun hiddenCommentAuthorDao(): HiddenCommentAuthorDao

    companion object {
        fun create(context: Context): FrequencyDatabase =
            Room.databaseBuilder(context.applicationContext, FrequencyDatabase::class.java, "frequency.db")
                .build()
    }
}
