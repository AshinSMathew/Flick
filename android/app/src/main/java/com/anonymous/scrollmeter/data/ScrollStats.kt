package com.anonymous.scrollmeter.data

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Entity(primaryKeys = ["date", "packageId"])
data class DailyScrollStats(
    val date: String,
    val packageId: String,
    val total: Long,
    val pixelDistance: Long,
    val viewportDistance: Long,
    val updatedAt: Long,
)

@Dao
interface ScrollStatsDao {
    @Query("SELECT * FROM DailyScrollStats")
    suspend fun all(): List<DailyScrollStats>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: DailyScrollStats): Long

    @Query("""
        UPDATE DailyScrollStats SET total = total + :total,
        pixelDistance = pixelDistance + :pixels, viewportDistance = viewportDistance + :pages,
        updatedAt = MAX(updatedAt, :timestamp) WHERE date = :day AND packageId = :id
    """)
    suspend fun increment(day: String, id: String, total: Long, pixels: Long, pages: Long, timestamp: Long)

    @Query("DELETE FROM DailyScrollStats")
    suspend fun clear()
}

@Database(entities = [DailyScrollStats::class], version = 1, exportSchema = false)
abstract class ScrollMeterDatabase : RoomDatabase() {
    abstract fun stats(): ScrollStatsDao
}

fun DailyScrollStats.add(other: DailyScrollStats) = copy(
    total = total + other.total,
    pixelDistance = pixelDistance + other.pixelDistance,
    viewportDistance = viewportDistance + other.viewportDistance,
    updatedAt = maxOf(updatedAt, other.updatedAt),
)

/** Main-thread owner of pending and committed aggregates. Room transactions suspend off main. */
class ScrollStatsRepository(private val db: ScrollMeterDatabase, private val scope: CoroutineScope) {
    private val dao = db.stats()
    private val mutex = Mutex()
    private val committed = mutableMapOf<Pair<String, String>, DailyScrollStats>()
    private val pending = mutableMapOf<Pair<String, String>, DailyScrollStats>()
    private var loaded = false
    private var scheduled: Job? = null
    val rows = MutableStateFlow<List<DailyScrollStats>>(emptyList())
    val todayRows = MutableStateFlow<List<DailyScrollStats>>(emptyList())
    val error = MutableStateFlow(false)
    private var visibleDay = ""

    init { flushSoon() }

    fun selectDay(day: String) {
        visibleDay = day
        publishToday()
        if (pending.isNotEmpty()) flushSoon()
    }

    fun record(day: String, id: String, distance: Long, isPage: Boolean, timestamp: Long) {
        if (distance <= 0L) return
        val row = DailyScrollStats(day, id, distance, if (isPage) 0 else distance,
            if (isPage) distance else 0, timestamp)
        val key = day to id
        pending[key] = pending[key]?.add(row) ?: row
        if (day == visibleDay) publishToday()
        schedule()
    }

    private fun schedule() {
        if (scheduled != null) return
        scheduled = scope.launch {
            delay(900)
            scheduled = null
            flush()
        }
    }

    fun flushSoon() { scope.launch { flush() } }

    internal suspend fun flush() = mutex.withLock {
        try {
            if (!loaded) {
                dao.all().associateByTo(committed) { it.date to it.packageId }
                loaded = true
            }
            val batch = pending.toMap()
            if (batch.isNotEmpty()) {
                db.withTransaction {
                    for (row in batch.values) {
                        if (dao.insert(row) == -1L) {
                            dao.increment(row.date, row.packageId, row.total, row.pixelDistance,
                                row.viewportDistance, row.updatedAt)
                        }
                    }
                }
                for ((key, row) in batch) {
                    committed[key] = committed[key]?.add(row) ?: row
                    val latest = pending.getValue(key)
                    if (latest.total == row.total) pending.remove(key)
                    else pending[key] = latest.copy(total = latest.total - row.total,
                        pixelDistance = latest.pixelDistance - row.pixelDistance,
                        viewportDistance = latest.viewportDistance - row.viewportDistance)
                }
            }
            rows.value = committed.values.toList()
            publishToday()
            error.value = false
        } catch (failure: SQLiteException) {
            Log.e("ScrollMeter", "Unable to save scroll statistics", failure)
            error.value = true
        }
    }

    fun clear() = scope.launch {
        mutex.withLock {
            val before = pending.toMap()
            pending.clear()
            try {
                dao.clear()
                committed.clear()
                loaded = true
                rows.value = emptyList()
                publishToday()
                error.value = false
            } catch (failure: SQLiteException) {
                for ((key, row) in before) pending[key] = pending[key]?.add(row) ?: row
                publishToday()
                Log.e("ScrollMeter", "Unable to delete scroll statistics", failure)
                error.value = true
            }
        }
    }

    private fun publishToday() {
        val today = committed.values.filter { it.date == visibleDay }.associateBy { it.packageId }.toMutableMap()
        for (row in pending.values) {
            if (row.date == visibleDay) today[row.packageId] = today[row.packageId]?.add(row) ?: row
        }
        todayRows.value = today.values.toList()
    }
}
