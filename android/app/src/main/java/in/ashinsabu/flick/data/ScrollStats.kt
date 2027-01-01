package `in`.ashinsabu.flick.data

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.room.PrimaryKey
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import `in`.ashinsabu.flick.weekStart
import java.time.LocalDate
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

@Entity
data class PreviousDistance(@PrimaryKey val id: Int = 1, val total: Long)

@Entity
data class LifetimeDistance(@PrimaryKey val id: Int = 1, val total: Long)

@Entity
data class ClosedDay(@PrimaryKey val date: String, val total: Long)

@Dao
interface ScrollStatsDao {
    @Query("SELECT total FROM LifetimeDistance WHERE id = 1")
    suspend fun lifetime(): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveLifetime(value: LifetimeDistance)

    @Query("SELECT total FROM ClosedDay WHERE date = :day")
    suspend fun archived(day: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun archive(day: ClosedDay)

    @Query("DELETE FROM ClosedDay WHERE date < :cutoff")
    suspend fun trimArchive(cutoff: String)

    @Query("SELECT * FROM ClosedDay")
    suspend fun legacyDays(): List<ClosedDay>

    @Query("SELECT SUM(total) FROM DailyScrollStats WHERE date = :date")
    suspend fun dayTotal(date: String): Long?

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

    @Query("SELECT total FROM PreviousDistance WHERE id = 1")
    suspend fun previous(): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePrevious(value: PreviousDistance)

    @Query("DELETE FROM DailyScrollStats WHERE date < :start")
    suspend fun prune(start: String)

}

@Database(entities = [DailyScrollStats::class, PreviousDistance::class, ClosedDay::class, LifetimeDistance::class], version = 4, exportSchema = false)
abstract class FlickDatabase : RoomDatabase() {
    companion object {
        val migration3To4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE LifetimeDistance (id INTEGER NOT NULL PRIMARY KEY, total INTEGER NOT NULL)")
                // ClosedDay is a retry cache of distances already rolled into PreviousDistance.
                db.execSQL("""
                    INSERT INTO LifetimeDistance (id, total)
                    SELECT 1, COALESCE((SELECT total FROM PreviousDistance WHERE id = 1), 0)
                        + COALESCE((SELECT SUM(total) FROM DailyScrollStats), 0)
                """)
            }
        }
        val migration2To3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE ClosedDay (date TEXT NOT NULL PRIMARY KEY, total INTEGER NOT NULL)")
            }
        }
        val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE PreviousDistance (id INTEGER NOT NULL PRIMARY KEY, total INTEGER NOT NULL)")
            }
        }
    }

    abstract fun stats(): ScrollStatsDao
}

fun DailyScrollStats.add(other: DailyScrollStats) = copy(
    total = total + other.total,
    pixelDistance = pixelDistance + other.pixelDistance,
    viewportDistance = viewportDistance + other.viewportDistance,
    updatedAt = maxOf(updatedAt, other.updatedAt),
)

/** Main-thread owner of pending and committed aggregates. Room transactions suspend off main. */
class ScrollStatsRepository(private val db: FlickDatabase, private val scope: CoroutineScope) {
    private val dao = db.stats()
    private val mutex = Mutex()
    private val committed = mutableMapOf<Pair<String, String>, DailyScrollStats>()
    private val pending = mutableMapOf<Pair<String, String>, DailyScrollStats>()
    private var loadedDay: LocalDate? = null
    val lifetime = MutableStateFlow<Long?>(null)
    internal val dayBaselines = MutableStateFlow<Map<LocalDate, Long>>(emptyMap())
    private var scheduled: Job? = null
    val rows = MutableStateFlow<List<DailyScrollStats>>(emptyList())
    val todayRows = MutableStateFlow<List<DailyScrollStats>>(emptyList())
    val error = MutableStateFlow(false)
    private var visibleDay = ""

    init { flushSoon() }

    fun selectDay(day: String) {
        visibleDay = day
        publishToday()
        flushSoon()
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

    internal suspend fun clearHistory() = mutex.withLock {
        scheduled?.cancel()
        scheduled = null
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { db.clearAllTables() }
        pending.clear()
        committed.clear()
        loadedDay = null
        lifetime.value = 0L
        dayBaselines.value = emptyMap()
        rows.value = emptyList()
        todayRows.value = emptyList()
    }

    internal suspend fun completedTotal(day: LocalDate): Long {
        require(day < LocalDate.now())
        flush()
        check(!error.value)
        return db.withTransaction {
            (dao.archived(day.toString()) ?: 0L) +
                (dao.dayTotal(day.toString()) ?: 0L)
        }
    }

    internal suspend fun flush() = mutex.withLock {
        try {
            val today = LocalDate.now()
            val from = today.weekStart().minusWeeks(2).toString()
            val batch = pending.toMap()
            val refresh = loadedDay != today || batch.values.any { it.date < from }
            if (refresh || batch.isNotEmpty()) {
                // Publish only committed batches. New events during the transaction stay pending.
                val (total, snapshot) = db.withTransaction {
                    val saved = dao.lifetime()
                    // Recover only disjoint records if a legacy installation lacks its singleton.
                    val old = saved ?: ((dao.previous() ?: 0L) + dao.all().sumOf { it.total })
                    val updated = batch.values.fold(old) { sum, row ->
                        sum + minOf(row.total, Long.MAX_VALUE - sum)
                    }
                    if (updated != saved) dao.saveLifetime(LifetimeDistance(total = updated))
                    for (row in batch.values) {
                        if (dao.insert(row) == -1L) {
                            dao.increment(row.date, row.packageId, row.total, row.pixelDistance,
                                row.viewportDistance, row.updatedAt)
                        }
                    }
                    // Roll expired rows into a single counter atomically, including late writes.
                    updated to if (refresh) {
                        // Preserve future-dated rows across time-zone changes. UI filters them.
                        val (retained, expired) = dao.all().partition { it.date >= from }
                        if (expired.isNotEmpty()) {
                            dao.savePrevious(PreviousDistance(total = (dao.previous() ?: 0L) + expired.sumOf { it.total }))
                            dao.prune(from)
                        }
                        // Old ClosedDay totals already belong to PreviousDistance.
                        // Mark observed days only. Never fill gaps between launches.
                        dao.trimArchive(from)
                        if (dao.archived(today.toString()) == null) dao.archive(ClosedDay(today.toString(), 0L))
                        retained to dao.legacyDays().associate { LocalDate.parse(it.date) to it.total }
                    } else null
                }
                lifetime.value = total
                if (snapshot != null) {
                    committed.clear()
                    snapshot.first.associateByTo(committed) { it.date to it.packageId }
                    dayBaselines.value = snapshot.second
                    loadedDay = today
                }
                for ((key, row) in batch) {
                    if (!refresh) committed[key] = committed[key]?.add(row) ?: row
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
            Log.e("Flick", "Unable to save scroll statistics")
            error.value = true
            if (pending.isNotEmpty()) schedule()
        }
    }


    private fun publishToday() {
        val today = mutableMapOf<String, DailyScrollStats>()
        for (row in committed.values) {
            if (row.date == visibleDay) today[row.packageId] = row
        }
        for (row in pending.values) {
            if (row.date == visibleDay) today[row.packageId] = today[row.packageId]?.add(row) ?: row
        }
        todayRows.value = today.values.toList()
    }
}
