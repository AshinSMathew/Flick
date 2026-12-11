package com.scrollmeter.app.data

import android.content.Context
import androidx.room.*
import com.scrollmeter.app.tracking.Measurement
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Entity(primaryKeys = ["date", "packageId"])
data class DailyScrollStats(
    val date: Long,
    val packageId: String,
    val total: Long,
    val pixels: Long,
    val viewport: Long,
    val updatedAt: Long
) {
    fun plus(row: DailyScrollStats) = copy(
        total = total + row.total, pixels = pixels + row.pixels,
        viewport = viewport + row.viewport, updatedAt = maxOf(updatedAt, row.updatedAt)
    )
}

internal fun localDay(timestamp: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate().toEpochDay()

@Dao
interface ScrollStatsDao {
    @Query("SELECT * FROM DailyScrollStats ORDER BY date DESC")
    suspend fun all(): List<DailyScrollStats>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: DailyScrollStats): Long

    @Query("""UPDATE DailyScrollStats SET total = total + :total, pixels = pixels + :pixels,
        viewport = viewport + :viewport, updatedAt = MAX(updatedAt, :updatedAt)
        WHERE date = :date AND packageId = :packageId""")
    suspend fun increment(date: Long, packageId: String, total: Long, pixels: Long, viewport: Long, updatedAt: Long)

    @Query("DELETE FROM DailyScrollStats")
    suspend fun clear()
}

@Database(entities = [DailyScrollStats::class], version = 1, exportSchema = false)
abstract class ScrollMeterDatabase : RoomDatabase() {
    abstract fun stats(): ScrollStatsDao
}

/** Called from the main thread. Room dispatches its transactions and queries off-thread. */
class ScrollStatsRepository(context: Context, private val scope: CoroutineScope) {
    private val db = Room.databaseBuilder(context, ScrollMeterDatabase::class.java, "scroll-meter.db").build()
    private val dao = db.stats()
    private val writes = Mutex()
    private var stored = emptyMap<Pair<Long, String>, DailyScrollStats>()
    private val pending = linkedMapOf<Pair<Long, String>, DailyScrollStats>()
    private var scheduled: Job? = null
    private var loaded = false
    private var deleting = false
    private val state = MutableStateFlow<List<DailyScrollStats>>(emptyList())
    val rows = state.asStateFlow()
    val day = MutableStateFlow(LocalDate.now().toEpochDay())
    val error = MutableStateFlow<String?>(null)

    init {
        scope.launch { flush() }
    }

    fun refreshDay(now: Long = System.currentTimeMillis()) { day.value = localDay(now) }

    fun accept(packageId: String, measurement: Measurement, timestamp: Long) {
        if (deleting || measurement.micrometres <= 0) return
        val date = localDay(timestamp)
        refreshDay()
        val key = date to packageId
        val value = measurement.micrometres
        val row = DailyScrollStats(date, packageId, value, if (measurement.delta != null) value else 0,
            if (measurement.transition != null) value else 0, timestamp)
        pending[key] = pending[key]?.plus(row) ?: row
        publish()
        if (scheduled?.isActive != true) {
            scheduled = scope.launch {
                delay(500)
                flush()
                scheduled = null
                if (pending.isNotEmpty()) requestFlush()
            }
        }
    }

    fun requestFlush() { scope.launch { flush() } }

    private fun publish() {
        val merged = stored.toMutableMap()
        pending.forEach { (key, row) -> merged[key] = merged[key]?.plus(row) ?: row }
        state.value = merged.values.toList()
    }

    private suspend fun flush() = writes.withLock {
        try {
            if (!loaded) {
                stored = dao.all().associateBy { it.date to it.packageId }
                loaded = true
            }
            while (pending.isNotEmpty() && !deleting) {
                val batch = pending.toMap()
                db.withTransaction {
                    batch.values.forEach { row ->
                        if (dao.insert(row) == -1L) {
                            dao.increment(row.date, row.packageId, row.total, row.pixels, row.viewport, row.updatedAt)
                        }
                    }
                }
                val next = stored.toMutableMap()
                batch.forEach { (key, row) ->
                    next[key] = next[key]?.plus(row) ?: row
                    val current = pending.getValue(key)
                    if (current.total == row.total) pending.remove(key)
                    else pending[key] = current.copy(total = current.total - row.total,
                        pixels = current.pixels - row.pixels, viewport = current.viewport - row.viewport)
                }
                stored = next
            }
            publish()
            error.value = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            publish()
            error.value = "Statistics could not be saved or loaded. Scroll Meter will retry on the next update."
        }
    }

    suspend fun clear(): Boolean {
        if (deleting) return false
        deleting = true
        return try {
            writes.withLock {
                db.withTransaction { dao.clear() }
                pending.clear()
                stored = emptyMap()
                loaded = true
                publish()
                error.value = null
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error.value = "Statistics could not be deleted. Try again."
            false
        } finally {
            deleting = false
        }
    }
}
