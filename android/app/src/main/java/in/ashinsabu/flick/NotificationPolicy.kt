package `in`.ashinsabu.flick

import `in`.ashinsabu.flick.data.Settings
import `in`.ashinsabu.flick.journey.KM
import `in`.ashinsabu.flick.ui.DashboardData
import java.time.*
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class Notice(val id: Int, val channel: String, val label: String, val tab: Int) {
    Daily(801, "scroll_reports", "Scrolling reports", 0),
    Weekly(802, "scroll_reports", "Scrolling reports", 1),
    Global(803, "global-result", "Global rankings", 3),
    Circle(804, "circle_results", "Circle updates", 2),
    Journey(805, "journey_arrivals", "Scroll Journey", 0),
    Tracking(806, "tracking_status", "Tracking reminders", 4)
}

internal data class Copy(val title: String, val body: String, val variant: String = "")

internal fun report(data: DashboardData, weekly: Boolean, previous: String?, label: (String) -> String?): Copy? {
    val total = if (weekly) data.weeklyDistance else data.total
    if (total <= 0) return null
    val apps = (if (weekly) data.byApp.mapValues { it.value.values.sum() } else data.current)
        .filterValues { it > 0 }
    val distance = formatDistance(total)
    val breakdown = if (apps.size > 1) " across ${apps.size} apps" else ""
    val top = apps.maxByOrNull { it.value }
    val name = top?.let { label(it.key) }?.take(32)
    if (weekly) {
        val lead = if (name != null && apps.values.sum() == total) " $name led your week." else ""
        return Copy("Your week in scrolls", "You recorded $distance$breakdown last week.$lead")
    }
    val choices = mutableListOf(
        Copy("How far did you scroll today?", "Flick recorded $distance$breakdown today.", "distance"),
        Copy("Your daily scroll report", "$distance$breakdown so far. See today's breakdown.", "apps")
    )
    if (top != null && name != null && apps.size > 1 && apps.values.sum() == total) {
        val share = (100.0 * top.value / total).roundToInt()
        if (share in 1..99) choices.add(Copy("Today's most-scrolled app",
            "$name accounted for $share% of your recorded distance.", "share"))
    }
    val index = choices.indexOfFirst { it.variant == previous }
    return choices[(index + 1) % choices.size]
}

internal fun meaningfulRank(before: Long, after: Long, circle: Boolean = false): Boolean {
    if (before <= 0 || after <= 0) return false
    return abs(before - after) >= if (circle) 2L else maxOf(5L, (before + 9) / 10)
}

internal fun milestone(previous: Long, total: Long): Long? {
    if (previous < 0 || total <= previous) return null
    val round = total / (100 * KM) * (100 * KM)
    return listOf(KM, 5*KM, 10*KM, 21_097_500_000L, 42_195_000_000L, 50*KM, round)
        .lastOrNull { it > previous && it <= total }
}

internal enum class Availability { Off, Connected, Disabled, Disconnected }
internal fun Settings.availability(connected: Boolean, enabled: Boolean) = when {
    !onboarding || !tracking || paused || accessibilityConsent != true || apps.isEmpty() -> Availability.Off
    connected -> Availability.Connected
    enabled -> Availability.Disconnected
    else -> Availability.Disabled
}

internal const val GRACE = 30 * 60_000L
internal const val DAY = 24 * 60 * 60_000L
internal fun reminderDue(now: Long, since: Long, last: Long, dismissed: Boolean) =
    !dismissed && now - since >= GRACE && (last == 0L || now - last >= DAY)

internal enum class Slot(val time: LocalTime) {
    Daily(LocalTime.of(20,30)), Weekly(LocalTime.of(9,0)), Social(LocalTime.of(13,0));

    fun next(now: ZonedDateTime): ZonedDateTime {
        var date = now.toLocalDate()
        if (now.toLocalTime() >= time) date = date.plusDays(1)
        if (this == Weekly) date = date.with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        return date.atTime(time).atZone(now.zone)
    }

    fun current(now: ZonedDateTime, date: String?) = now.toLocalDate().toString() == date &&
        now.toLocalTime() >= time && now.hour < when (this) {
            Daily -> 22
            Weekly -> 12
            Social -> 19
        } && (this != Weekly || now.dayOfWeek == DayOfWeek.SUNDAY)
}
