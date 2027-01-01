package com.ozzkkk.mp3topluindirici.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [QueueItemEntity::class], version = 1, exportSchema = false)
abstract class Mp3Database : RoomDatabase() {
    abstract fun queueItemDao(): QueueItemDao

    companion object {
        fun create(context: Context): Mp3Database = Room.databaseBuilder(
            context.applicationContext,
            Mp3Database::class.java,
            "mp3_toplu_indirici.db",
        ).build()
    }
}
