package com.scrollmeter.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class Session(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val startTime: Long, // epoch millis
    val endTime: Long = 0L,
    val application: String, // package name
    val distanceMeters: Double = 0.0,
    val scrollCount: Int = 0
)
