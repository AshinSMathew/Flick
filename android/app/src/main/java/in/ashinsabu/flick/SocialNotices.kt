package `in`.ashinsabu.flick

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CancellationException
import java.time.ZonedDateTime

internal data class CircleChange(val key: String, val priority: Int, val copy: Copy)

internal fun circleChange(key: String, oldSize: Int, size: Int, previous: Long, rank: Long,
                          result: Boolean): CircleChange? = when {
    oldSize > 0 && size > oldSize -> CircleChange(key, 3,
        Copy("Your circle is growing", "Your circle now has $size members. See who's joined."))
    meaningfulRank(previous, rank, circle = true) -> CircleChange(key, 2,
        Copy("Your circle's rankings changed", "You're now #$rank of $size in your circle this week."))
    result && size > 1 -> CircleChange(key, 1,
        Copy("Your circle's weekly result", "Last week's winner has been decided in your circle."))
    else -> null
}

private suspend fun <T> available(read: suspend () -> T): T? = try {
    read()
} catch (cancel: CancellationException) {
    throw cancel
} catch (_: Exception) {
    // A stale snapshot is never a substitute for today's board.
    null
}

internal suspend fun FlickApp.socialUpdate(now: ZonedDateTime) {
    val network = getSystemService(ConnectivityManager::class.java)
    if (network.getNetworkCapabilities(network.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) != true) return
    val day = now.toLocalDate()
    val canCheckCircles = circle.configured && notices.eligible(Notice.Circle, now)
    val profile = global.profile.value
    val canCheckGlobal = profile != null && notices.eligible(Notice.Global, now)
    if (!canCheckCircles && !canCheckGlobal) return
    synchronized(notices) {
        if (notices.history.getString("checked", null) == day.toString()) return
        notices.history.edit().putString("checked", day.toString()).apply()
    }
    fun visible(key: String) = blocked.value.none { it == "title:$key" || it.startsWith("$key:") } &&
        circle.joined.value.any { it.key == key }
    val change = if (canCheckCircles) circle.joined.value.mapNotNull { item ->
        if (visible(item.key)) available { circle.account(item.key).change(day) } else null
    }.maxByOrNull { it.priority } else null
    val rank = if (canCheckGlobal) available { global.changedRank() } else null
    if (!Slot.Social.current(ZonedDateTime.now(), day.toString())) return
    if (change != null && visible(change.key) && (rank == null || change.priority == 3)) {
        notices.post(Notice.Circle, change.copy, change.key)
    } else if (rank != null && global.profile.value == profile && !global.removing.value) {
        notices.post(Notice.Global, Copy("Your global rank changed", "You're now #$rank worldwide this week."))
    }
}
