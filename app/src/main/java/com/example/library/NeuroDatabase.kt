package com.example.library

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [CreationEntity::class],
    version = 1,
    exportSchema = false
)
abstract class NeuroDatabase : RoomDatabase() {
    abstract fun creationDao(): CreationDao

    companion object {
        @Volatile
        private var INSTANCE: NeuroDatabase? = null

        fun getInstance(context: Context): NeuroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NeuroDatabase::class.java,
                    "neurosphere_creations.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
