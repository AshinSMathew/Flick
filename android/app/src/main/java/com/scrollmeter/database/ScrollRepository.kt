package com.scrollmeter.database

import android.content.Context
import java.text.SimpleDateFormat
import java.util.*

class ScrollRepository(context: Context) {

    private val db = ScrollDatabase.getInstance(context)
    private val dailyStatsDao = db.dailyStatsDao()
    private val sessionDao = db.sessionDao()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    private fun today(): String = dateFormat.format(Date())

    // ── Daily Stats ─────────────────────────────────────────────────────────

    suspend fun getTodayStats(): DailyStats {
        return dailyStatsDao.getByDate(today()) ?: DailyStats(date = today())
    }

    suspend fun addScrollEvent(
        distanceMeters: Double,
        pkg: String,
        durationMs: Long = 0L
    ) {
        val current = getTodayStats()
        val updated = when (pkg) {
            "com.instagram.android" -> current.copy(
                distanceMeters = current.distanceMeters + distanceMeters,
                scrollCount = current.scrollCount + 1,
                sessionDuration = current.sessionDuration + durationMs,
                instagramDistance = current.instagramDistance + distanceMeters,
                instagramScrolls = current.instagramScrolls + 1
            )
            "com.google.android.youtube" -> current.copy(
                distanceMeters = current.distanceMeters + distanceMeters,
                scrollCount = current.scrollCount + 1,
                sessionDuration = current.sessionDuration + durationMs,
                youtubeDistance = current.youtubeDistance + distanceMeters,
                youtubeScrolls = current.youtubeScrolls + 1
            )
            "com.zhiliaoapp.musically" -> current.copy(
                distanceMeters = current.distanceMeters + distanceMeters,
                scrollCount = current.scrollCount + 1,
                sessionDuration = current.sessionDuration + durationMs,
                tiktokDistance = current.tiktokDistance + distanceMeters,
                tiktokScrolls = current.tiktokScrolls + 1
            )
            else -> current.copy(
                distanceMeters = current.distanceMeters + distanceMeters,
                scrollCount = current.scrollCount + 1,
                sessionDuration = current.sessionDuration + durationMs
            )
        }
        dailyStatsDao.upsert(updated)
    }

    suspend fun addSessionDuration(durationMs: Long) {
        if (durationMs <= 0L) return
        val current = getTodayStats()
        dailyStatsDao.upsert(current.copy(sessionDuration = current.sessionDuration + durationMs))
    }

    suspend fun addVideoView(pkg: String) {
        val current = getTodayStats()
        dailyStatsDao.upsert(current.copy(videosViewed = current.videosViewed + 1))
    }

    suspend fun getLast7Days(): List<DailyStats> = dailyStatsDao.getLast7Days()
    suspend fun getLast30Days(): List<DailyStats> = dailyStatsDao.getLast30Days()

    suspend fun getTotalDistanceMeters(): Double = dailyStatsDao.getTotalDistance() ?: 0.0
    suspend fun getTotalScrolls(): Long = dailyStatsDao.getTotalScrolls() ?: 0L
    suspend fun getTotalDuration(): Long = dailyStatsDao.getTotalDuration() ?: 0L
    suspend fun getTotalVideos(): Long = dailyStatsDao.getTotalVideos() ?: 0L

    // ── Sessions ─────────────────────────────────────────────────────────────

    suspend fun startSession(pkg: String): Long {
        val session = Session(startTime = System.currentTimeMillis(), application = pkg)
        return sessionDao.insert(session)
    }

    suspend fun endSession(id: Long, distanceMeters: Double, scrollCount: Int) {
        val session = sessionDao.getById(id) ?: return
        sessionDao.update(
            session.copy(
                endTime = System.currentTimeMillis(),
                distanceMeters = distanceMeters,
                scrollCount = scrollCount
            )
        )
    }

    suspend fun getRecentSessions(): List<Session> = sessionDao.getRecent()

    // ── Reset ─────────────────────────────────────────────────────────────────

    suspend fun resetAll() {
        dailyStatsDao.deleteAll()
        sessionDao.deleteAll()
    }
}
