package com.scrollmeter.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface DailyStatsDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stats: DailyStats)

    @Query("SELECT * FROM daily_stats WHERE date = :date LIMIT 1")
    suspend fun getByDate(date: String): DailyStats?

    @Query("SELECT * FROM daily_stats ORDER BY date DESC LIMIT 1")
    suspend fun getToday(): DailyStats?

    @Query("SELECT * FROM daily_stats ORDER BY date DESC LIMIT 7")
    suspend fun getLast7Days(): List<DailyStats>

    @Query("SELECT * FROM daily_stats ORDER BY date DESC LIMIT 30")
    suspend fun getLast30Days(): List<DailyStats>

    @Query("SELECT * FROM daily_stats ORDER BY date DESC")
    fun getAllFlow(): Flow<List<DailyStats>>

    @Query("SELECT SUM(distanceMeters) FROM daily_stats")
    suspend fun getTotalDistance(): Double?

    @Query("SELECT SUM(scrollCount) FROM daily_stats")
    suspend fun getTotalScrolls(): Long?

    @Query("SELECT SUM(sessionDuration) FROM daily_stats")
    suspend fun getTotalDuration(): Long?

    @Query("SELECT SUM(videosViewed) FROM daily_stats")
    suspend fun getTotalVideos(): Long?

    @Query("DELETE FROM daily_stats")
    suspend fun deleteAll()
}
