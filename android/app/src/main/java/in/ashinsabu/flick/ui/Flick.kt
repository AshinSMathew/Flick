package `in`.ashinsabu.flick.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.ashinsabu.flick.*
import `in`.ashinsabu.flick.data.ThemeChoice
import kotlinx.coroutines.flow.StateFlow

internal const val LIME = 0xffc6f135.toInt()
internal const val NIGHT = 0xff080f11.toInt()

private val darkColors = darkColorScheme(
    primary = Color(0xFFC6F135), onPrimary = Color(0xFF10130C),
    primaryContainer = Color(0xFF303D17), onPrimaryContainer = Color(0xFFEFFAE0),
    secondary = Color(0xFF22E3DA), onSecondary = Color(0xFF070A06),
    tertiary = Color(0xFF96A877), onTertiary = Color(0xFF070A06),
    background = Color(0xFF070A06), onBackground = Color(0xFFEFFAE0),
    surface = Color(0xFF10130C), onSurface = Color(0xFFEFFAE0),
    surfaceContainer = Color(0xFF191E13), surfaceContainerLow = Color(0xFF10130C),
    surfaceContainerHigh = Color(0xFF191E13), surfaceContainerHighest = Color(0xFF262D20),
    surfaceVariant = Color(0xFF262D20), onSurfaceVariant = Color(0xFFC4CDB6),
    outline = Color(0xFF818B75), outlineVariant = Color(0xFF303629),
    secondaryContainer = Color(0xFF28321D), onSecondaryContainer = Color(0xFFEFFAE0),
)
private val lightColors = lightColorScheme(
    secondary = Color(0xFF006960), tertiary = Color(0xFF64734A), primary = Color(0xFF386419), onPrimary = Color.White,
    background = Color(0xFFF5F7F1), surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1A2219),
    onSurfaceVariant = Color(0xFF4A5649), outline = Color(0xFF657562),
    surfaceVariant = Color(0xFFE3EBDD), onBackground = Color(0xFF1A2219),
    secondaryContainer = Color(0xFFDDECD2), onSecondaryContainer = Color(0xFF233C18),
)

@Composable
fun Flick(app: FlickApp, permission: StateFlow<Boolean>, globalWeek: String?,
          consumed: () -> Unit, destination: android.content.Intent? = null,
          handled: () -> Unit = {}, openAccessibility: () -> Unit) {
    val settings by app.preferences.state.collectAsStateWithLifecycle()
    val prefsError by app.preferences.error.collectAsStateWithLifecycle()
    val storageError by app.stats.error.collectAsStateWithLifecycle()
    val connected by app.status.collectAsStateWithLifecycle()
    val enabled by permission.collectAsStateWithLifecycle()
    val today by app.today.collectAsStateWithLifecycle()
    val rows by app.stats.rows.collectAsStateWithLifecycle()
    val live by app.stats.todayRows.collectAsStateWithLifecycle()
    var retry by remember { mutableIntStateOf(0) }
    var catalogError by remember(retry) { mutableStateOf(false) }
    val loaded = rememberCatalog(retry) { catalogError = true }
    val catalog = loaded.orEmpty()
    val installed = catalog.keys
    val config = settings?.let { it.copy(apps = it.apps.intersect(installed)) }
    val dark = when (config?.theme) {
        ThemeChoice.Dark -> true
        ThemeChoice.Light -> false
        else -> isSystemInDarkTheme()
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editingLimit by rememberSaveable { mutableStateOf(false) }
    var settingsDisclosure by rememberSaveable { mutableStateOf(false) }
    val adConsent = remember { AdConsent() }
    val showNavigation = config?.onboarding == true && config.username.isNotEmpty()
    val needsStats = showNavigation && tab in 0..1
    val lifetime = if (needsStats) app.stats.lifetime.collectAsStateWithLifecycle().value else null
    val focus by app.journeyFocus.collectAsStateWithLifecycle()
    LaunchedEffect(focus) { if (focus != null) tab = 0 }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    var circleKey by rememberSaveable { mutableStateOf("") }
    var previousWeek by rememberSaveable { mutableStateOf(false) }
    var navigation by rememberSaveable { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(tab) {
        app.notices.visibleTab = tab
        onPauseOrDispose { app.notices.visibleTab = null }
    }
    LaunchedEffect(destination) {
        val intent = destination ?: return@LaunchedEffect
        val page = intent.getIntExtra(DESTINATION, -1)
        if (page in 0..3) {
            circleKey = intent.getStringExtra(CIRCLE_KEY).orEmpty()
            previousWeek = intent.getStringExtra(REPORT_WEEK) == today.weekStart().minusWeeks(1).toString()
            if (page == 3) result = resultWeek(intent.getStringExtra(RESULT_WEEK))?.toString()
            tab = page
            navigation++
        }
        handled()
    }
    LaunchedEffect(globalWeek) {
        if (globalWeek != null) {
            result = globalWeek
            tab = 3
            consumed()
        }
    }
    val tabs = listOf("Home" to Mark.Home, "History" to Mark.Stats, "Circle" to Mark.Friends, "Global" to Mark.World, "Settings" to Mark.Settings)
    val view = androidx.compose.ui.platform.LocalView.current
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window
        if (window != null) androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = if (dark) darkColors else lightColors, typography = meterType,
        shapes = Shapes(extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp))) {
        CompositionLocalProvider(LocalCatalog provides catalog) {
            val disclosureRequired = config?.onboarding == true && config.accessibilityConsent == null
            val showDisclosure = disclosureRequired || (tab == 4 && settingsDisclosure)
            if (showDisclosure) {
                TrackingDisclosure({
                    val openSettings = settingsDisclosure || !enabled
                    settingsDisclosure = false
                    app.preferences.consentToTracking(true)
                    if (openSettings) openAccessibility()
                }, {
                    settingsDisclosure = false
                    if (disclosureRequired) app.preferences.consentToTracking(false)
                })
            }
            val waitingStats = needsStats && lifetime == null
            val loading = config == null || loaded == null || waitingStats
            val permissionSettled = notificationPermissionSettled(
                app, ready = !loading && !showDisclosure && !editingLimit
            )
            val showBanner = navigationBannerEligible(
                tab = tab,
                setupComplete = showNavigation && !config?.journeyRoute.isNullOrEmpty(),
                disclosureResolved = !showDisclosure && permissionSettled,
                dashboardReady = !loading && globalWeek == null,
                editingLimit = editingLimit,
            )
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    if (showNavigation) {
                        Surface(color = MaterialTheme.colorScheme.surface) {
                            Column(Modifier.windowInsetsPadding(NavigationBarDefaults.windowInsets)) {
                                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp,
                                    windowInsets = WindowInsets(0)) {
                                    tabs.forEachIndexed { index, (title, icon) ->
                                        NavigationBarItem(
                                            selected = index == tab, onClick = { result = null; previousWeek = false; circleKey = ""; tab = index },
                                            icon = { Glyph(icon, modifier = Modifier.size(24.dp)) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = Color.Transparent,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            ),
                                            label = { Text(title) },
                                        )
                                    }
                                }
                                if (showBanner) NavigationBanner(adConsent)
                            }
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                    StartupContent(
                        loading = loading,
                        failed = catalogError || (config == null && prefsError) || (waitingStats && storageError),
                        retry = {
                            retry++
                            if (waitingStats) app.stats.flushSoon()
                        },
                    ) {
                        if (config == null) return@StartupContent
                        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                            if (prefsError) Text("Couldn’t access local settings.", color = MaterialTheme.colorScheme.error)
                            if (storageError) Text("Couldn’t access saved statistics.", color = MaterialTheme.colorScheme.error)
                            when {
                                config.username.isEmpty() || config.journeyRoute.isEmpty() -> NameSetup(app.preferences, config, app.places)
                                !config.onboarding -> Onboarding(installed, enabled, connected.connected, openAccessibility, app.preferences)
                                tab == 3 -> key(navigation) { GlobalScreen(app.global, config.username, config.countryCode, today, result) { result = it } }
                                else -> key(tab, navigation) {
                                    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 20.dp, bottom = 24.dp),
                                        verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                        if (tab != 0) Text(if (tab == 2) "Friend Circle" else tabs[tab].first, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                                        when (tab) {
                                            0 -> Home(installed, today, rows, live, config, enabled, connected, app.preferences,
                                                editingLimit, { editingLimit = it }) { tab = 4 }
                                            1 -> {
                                                val baselines by app.stats.dayBaselines.collectAsStateWithLifecycle()
                                                lifetime?.let { History(today, rows, live, baselines, it, previousWeek) }
                                            }
                                            2 -> CirclePage(app.circle, today, config.username, circleKey)
                                            4 -> {
                                                SettingsScreen(config, enabled, connected, app.preferences, installed) {
                                                    settingsDisclosure = true
                                                }
                                                AdPrivacyOptions(adConsent)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun Section(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

@Composable
internal fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}
