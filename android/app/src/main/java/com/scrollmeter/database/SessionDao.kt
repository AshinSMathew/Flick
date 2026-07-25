package com.scrollmeter.database

import androidx.room.*

@Dao
interface SessionDao {

    @Insert
    suspend fun insert(session: Session): Long

    @Update
    suspend fun update(session: Session)

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): Session?

    @Query("SELECT * FROM sessions ORDER BY startTime DESC LIMIT 50")
    suspend fun getRecent(): List<Session>

    @Query("SELECT * FROM sessions WHERE startTime >= :from AND startTime <= :to ORDER BY startTime DESC")
    suspend fun getRange(from: Long, to: Long): List<Session>

    @Query("SELECT SUM(distanceMeters) FROM sessions WHERE application = :pkg")
    suspend fun getTotalDistanceForApp(pkg: String): Double?

    @Query("SELECT COUNT(*) FROM sessions")
    suspend fun getSessionCount(): Int

    @Query("DELETE FROM sessions")
    suspend fun deleteAll()
}
