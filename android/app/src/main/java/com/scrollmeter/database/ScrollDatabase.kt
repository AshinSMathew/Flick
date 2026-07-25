package com.scrollmeter.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DailyStats::class, Session::class],
    version = 1,
    exportSchema = false
)
abstract class ScrollDatabase : RoomDatabase() {

    abstract fun dailyStatsDao(): DailyStatsDao
    abstract fun sessionDao(): SessionDao

    companion object {
        @Volatile
        private var INSTANCE: ScrollDatabase? = null

        fun getInstance(context: Context): ScrollDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ScrollDatabase::class.java,
                    "scroll_meter_database"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
