package com.scrollmeter.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "daily_stats")
data class DailyStats(
    @PrimaryKey
    val date: String, // ISO date string yyyy-MM-dd

    val distanceMeters: Double = 0.0,
    val scrollCount: Int = 0,
    val sessionDuration: Long = 0L, // milliseconds
    val videosViewed: Int = 0,

    // Per-app breakdown (meters)
    val instagramDistance: Double = 0.0,
    val youtubeDistance: Double = 0.0,
    val tiktokDistance: Double = 0.0,

    // Per-app scroll counts
    val instagramScrolls: Int = 0,
    val youtubeScrolls: Int = 0,
    val tiktokScrolls: Int = 0
)
