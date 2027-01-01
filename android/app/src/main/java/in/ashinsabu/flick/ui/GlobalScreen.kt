package `in`.ashinsabu.flick.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.pullToRefreshIndicator
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.ashinsabu.flick.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.*

internal fun globalDistance(um: Long) = if (um < 1_000_000_000L) "%.2f m".format(um / 1e6)
    else "%.2f km".format(um / 1e9)

@Composable
internal fun GlobalScreen(board: GlobalBoard, username: String, code: String, today: LocalDate,
                          result: String?, select: (String?) -> Unit) {
    val player by board.profile.collectAsStateWithLifecycle()
    val removing by board.removing.collectAsStateWithLifecycle()
    val revision by board.revision.collectAsStateWithLifecycle()
    var confirm by rememberSaveable(result) { mutableStateOf(false) }
    var joined by remember { mutableStateOf(false) }
    BackHandler(result != null) { select(null) }
    if (!board.configured || removing) {
        Column(Modifier.padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Section("Global Leaderboard")
            Body(if (removing) "Uploads stopped. Your public results will be removed when connected."
                else "Global Leaderboard needs a configured Supabase project.")
        }
        return
    }
    var hall by rememberSaveable { mutableStateOf(false) }
    if (hall) HallOfFame(board::winners) { hall = false }
    if (player == null) {
        GlobalForm(board, username, code, { hall = true }) { joined = true }
        return
    }
    var current by remember { mutableStateOf(utcWeek()) }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        current = utcWeek()
        onPauseOrDispose { }
    }
    LaunchedEffect(current, today) {
        delay(Duration.between(Instant.now(), current.plusWeeks(1).atStartOfDay(ZoneOffset.UTC)).toMillis().coerceAtLeast(1))
        current = utcWeek()
    }
    val week = resultWeek(result) ?: current
    var offset by rememberSaveable(week.toString()) { mutableIntStateOf(0) }
    var page by remember(week) { mutableStateOf(board.cached(week)) }
    var error by remember(week) { mutableStateOf<String?>(null) }
    var loading by remember(week) { mutableStateOf(true) }
    LaunchedEffect(week, offset, revision, refresh, today) {
        loading = true
        error = null
        try {
            val loaded = loadRanking { board.load(week, offset) }
            if (offset > 0 && loaded.rows.isEmpty()) offset = 0 else page = loaded
        } catch (e: Exception) { error = e.globalMessage() }
        finally { loading = false }
    }
    LaunchedEffect(page?.pending, week) {
        if (page?.pending == true) {
            delay(Duration.between(Instant.now(), week.cutoff()).toMillis().coerceAtLeast(60000))
            refresh++
        }
    }
    LaunchedEffect(joined) { if (joined) { delay(3500); joined = false } }
    val scope = rememberCoroutineScope()
    if (confirm) LeaveConfirmation({ confirm = false }) {
        confirm = false
        scope.launch {
            try {
                board.leave()
                select(null)
            } catch (e: Exception) { error = e.globalMessage() }
        }
    }
    GlobalContent(week, current, page, loading, error, joined, board.pending(today),
        { refresh++ }, { confirm = true }, { select(if (week == current) current.minusWeeks(1).toString() else null) },
        { offset = it; refresh++ }, { hall = true })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlobalContent(week: LocalDate, current: LocalDate, data: GlobalPage?, loading: Boolean,
    error: String?, joined: Boolean, syncPending: Boolean, refresh: () -> Unit,
    leave: () -> Unit, switchWeek: () -> Unit, paginate: (Int) -> Unit, hall: () -> Unit) {
    LoadingContent(loading && data == null && error == null) {
        RankingContent(week, current, data, loading, error, joined, syncPending, refresh, leave, switchWeek, paginate, hall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RankingContent(week: LocalDate, current: LocalDate, data: GlobalPage?, loading: Boolean,
    error: String?, joined: Boolean, syncPending: Boolean, refresh: () -> Unit,
    leave: () -> Unit, switchWeek: () -> Unit, paginate: (Int) -> Unit, hall: () -> Unit) {
    val active = week == current
    val number = weekNumber(week)
    val scroll = rememberLazyListState()
    LaunchedEffect(week, data?.offset) { scroll.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Global Leaderboard", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold)
            TextButton(leave) { Text("Leave", color = MaterialTheme.colorScheme.error) }
        }
        val pull = rememberPullToRefreshState()
        val refreshing = loading && data != null
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = refresh, state = pull,
            modifier = Modifier.weight(1f), indicator = {
                if (refreshing || pull.distanceFraction > 0f) {
                    FlickLoader(Modifier.align(Alignment.TopCenter).pullToRefreshIndicator(
                        pull, refreshing, containerColor = MaterialTheme.colorScheme.surface
                    ).padding(4.dp))
                }
            }) {
            LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(vertical = 10.dp)) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Section("Week $number" + if (data?.final == true) " - Final" else "")
                        }
                        TextButton(hall) { Text("Hall of Fame") }
                    }
                    if (data != null && data.checked > 0) {
                        val days = Duration.between(Instant.ofEpochMilli(data.checked), Instant.now()).toDays()
                        val time = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                            .format(java.util.Date(data.checked))
                        Body(if (days > 0) "Updated $days day" + (if (days == 1L) "" else "s") + " ago"
                            else "Updated at $time")
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        if (!active || number > 1) TextButton(switchWeek, contentPadding = PaddingValues(0.dp)) {
                            Text(if (active) "Last week’s results" else "This week")
                        }
                        TextButton(refresh, enabled = !loading, contentPadding = PaddingValues(0.dp)) { Text(if (error == null) "Refresh" else "Retry") }
                    }
                    if (joined) Body("You’ve joined the Global Leaderboard.")
                    if (syncPending) Body("Daily upload pending. Flick will retry automatically.")
                    if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                    when {
                        data?.pending == true -> Body("Last week’s global rankings are being finalized. Results arrive Tuesday at 00:00 UTC.")
                        data != null && data.count == 0L -> Body(if (active) "A new week has started. Waiting for daily totals." else "No ranked players this week.")
                        data != null -> {
                            Body("Tap a name to report or block.")
                            Podium(data.top)
                            Spacer(Modifier.height(16.dp))
                            RankingRow(null, false)
                        }
                    }
                }
                items(data?.rows.orEmpty(), key = { it.rank }) { row ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (row.rank == data?.mine?.rank) RankingRow(row, true)
                    else GlobalItem(row.reference, row.name) { RankingRow(row, false) }
                }
                if (data != null && (data.offset > 0 || data.count > PAGE_SIZE)) item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton({ paginate((data.offset-PAGE_SIZE).coerceAtLeast(0)) }, enabled = !loading && data.offset > 0) { Text("Previous") }
                        TextButton({ paginate(data.offset+PAGE_SIZE) }, enabled = !loading && data.offset+PAGE_SIZE < data.count) { Text("Next") }
                    }
                }
            }
        }
        if (data != null && !data.pending) {
            Surface(Modifier.fillMaxWidth().padding(vertical = 8.dp), color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.medium) {
                val me = data.mine
                if (me == null) Text(if (active) "Your ranking will appear after your first daily update."
                    else "You had no ranked total this week.", Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                else Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("#${me.rank}", fontWeight = FontWeight.Bold)
                    Text("You", Modifier.weight(1f))
                    Flag(me.country)
                    Text(globalDistance(me.distance), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun HallOfFame(load: suspend (Int) -> List<WeeklyWinner>, close: () -> Unit) {
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    var rows by remember(offset, retry) { mutableStateOf<List<WeeklyWinner>?>(null) }
    var error by remember(offset, retry) { mutableStateOf<String?>(null) }
    LaunchedEffect(offset, retry) {
        try { rows = loadRanking { load(offset) } }
        catch (e: Exception) { error = e.globalMessage() }
    }
    AlertDialog(onDismissRequest = close, title = { Text("Hall of Fame") },
        confirmButton = { TextButton(close) { Text("Close") } },
        text = {
            val winners = rows
            Column(Modifier.fillMaxWidth()) {
                when {
                    error != null -> {
                        Body(error.orEmpty())
                        TextButton({ retry++ }) { Text("Retry") }
                    }
                    winners == null -> FlickLoader(Modifier.fillMaxWidth().height(144.dp))
                    winners.isEmpty() -> Body("Weekly winners will appear here once results are final.")
                    else -> LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(winners.take(PAGE_SIZE), key = { it.week.toEpochDay() }) { winner ->
                            GlobalItem(winner.reference, winner.name.orEmpty(), winner.week) {
                                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Week " + weekNumber(winner.week), color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelLarge)
                                    Column(Modifier.weight(1f)) {
                                        Text(winner.name ?: "Former member", fontWeight = FontWeight.SemiBold)
                                        winner.country?.let { country(it) }?.let { place ->
                                            Body(place.flag + "  " + place.name)
                                        }
                                    }
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
                if (winners != null && (offset > 0 || winners.size > PAGE_SIZE)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton({ offset -= PAGE_SIZE }, enabled = offset > 0) { Text("Newer") }
                        TextButton({ offset += PAGE_SIZE }, enabled = winners.size > PAGE_SIZE) { Text("Older") }
                    }
                }
            }
        })
}

@Composable
private fun Flag(code: String) {
    val item = country(code)
    Text(item?.flag ?: code, Modifier.clearAndSetSemantics { contentDescription = item?.name ?: code },
        style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Podium(leaders: List<PublicRank>) {
    if (leaders.isEmpty()) return
    val colors = listOf(Color(0xFFE3B94A), Color(0xFFA5B3C7), Color(0xFFD68756))
    val density = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 310.dp * density) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                leaders.forEach { row ->
                    Surface(shape = MaterialTheme.shapes.small, color = colors[row.rank.toInt()-1].copy(alpha=.16f)) {
                        GlobalItem(row.reference, row.name) { RankingRow(row, false) }
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val podium = remember(leaders) {
                    leaders.sortedBy { if (leaders.size == 3 && it.rank == 2L) 0 else it.rank.toInt() }
                }
                podium.forEach { row ->
                    val medal = colors[row.rank.toInt()-1]
                    Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.medium, color = medal.copy(alpha=.15f)) {
                        GlobalItem(row.reference, row.name) {
                            Column(Modifier.padding(horizontal = 6.dp, vertical = if (row.rank == 1L) 18.dp else 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("#${row.rank}", fontWeight = FontWeight.Bold)
                                    Flag(row.country)
                                }
                                Text(row.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                                Text(globalDistance(row.distance), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RankingRow(row: PublicRank?, mine: Boolean) {
    val colors = MaterialTheme.colorScheme
    val style = if (row == null) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth().background(if (mine) colors.secondaryContainer else Color.Transparent,
        MaterialTheme.shapes.small).heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(row?.rank?.toString() ?: "Rank", Modifier.weight(.75f), style = style)
        Text(row?.name ?: "Username", Modifier.weight(1.7f), style = style,
            fontWeight = if (mine) FontWeight.Bold else FontWeight.Normal)
        Box(Modifier.weight(1.15f), contentAlignment = Alignment.Center) {
            if (row == null) Text("Country", style = style) else Flag(row.country)
        }
        Text(row?.let { globalDistance(it.distance) } ?: "Distance", Modifier.weight(1.5f),
            textAlign = TextAlign.End, style = style, fontWeight = FontWeight.Medium)
    }
}
