package com.anonymous.scrollmeter.ui

import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonymous.scrollmeter.ScrollMeterApp
import com.anonymous.scrollmeter.data.ThemeChoice
import com.anonymous.scrollmeter.formatDistance
import com.anonymous.scrollmeter.tracking.supportedApps
import kotlinx.coroutines.flow.StateFlow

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
fun ScrollMeter(app: ScrollMeterApp, permission: StateFlow<Boolean>, openAccessibility: () -> Unit) {
    val settings by app.preferences.state.collectAsStateWithLifecycle()
    val prefsError by app.preferences.error.collectAsStateWithLifecycle()
    val storageError by app.stats.error.collectAsStateWithLifecycle()
    val connected by app.status.collectAsStateWithLifecycle()
    val enabled by permission.collectAsStateWithLifecycle()
    val today by app.today.collectAsStateWithLifecycle()
    val rows by app.stats.rows.collectAsStateWithLifecycle()
    val live by app.stats.todayRows.collectAsStateWithLifecycle()
    fun installedPackages() = supportedApps.filter { it.installed(app.packageManager) }.map { it.packageId }.toSet()
    var installed by remember { mutableStateOf(installedPackages()) }
    androidx.lifecycle.compose.LifecycleResumeEffect(app) {
        installed = installedPackages()
        onPauseOrDispose { }
    }
    val config = settings?.let { it.copy(apps = it.apps.intersect(installed)) }
    val dark = when (config?.theme) {
        ThemeChoice.Dark -> true
        ThemeChoice.Light -> false
        else -> isSystemInDarkTheme()
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Home" to Mark.Home, "History" to Mark.Stats, "Settings" to Mark.Settings)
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
        UpdateDialog(app.updates)
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (config?.onboarding == true) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                        tabs.forEachIndexed { index, (title, icon) ->
                            NavigationBarItem(
                                selected = index == tab, onClick = { tab = index },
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
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
                if (prefsError) Text("Couldn’t access local settings.", color = MaterialTheme.colorScheme.error)
                if (storageError) Text("Couldn’t access saved statistics.", color = MaterialTheme.colorScheme.error)
                when {
                    config == null -> if (!prefsError) CircularProgressIndicator(Modifier.padding(24.dp))
                    !config.onboarding -> Onboarding(installed, enabled, connected.connected, openAccessibility, app.preferences)
                    else -> key(tab) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 20.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)) {
                            if (tab != 0) Text(tabs[tab].first, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                            when (tab) {
                                0 -> Home(installed, today, rows, live, config, enabled, connected, app.preferences) { tab = 2 }
                                1 -> {
                                    val previous by app.stats.previousDistance.collectAsStateWithLifecycle()
                                    History(dashboardData(today, rows, live, config.dailyLimitMetres), previous)
                                }
                                2 -> SettingsScreen(app.updates, config, enabled, connected, app.preferences, installed, openAccessibility) {
                                    app.clearStatistics()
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

@Composable
internal fun DistanceRow(label: String, value: Long, total: Long) {
    val pm = LocalContext.current.packageManager
    val icon = remember(pm, label) {
        val id = supportedApps.firstOrNull { it.name == label }?.packageId
        try {
            id?.let { pm.getApplicationIcon(it).toBitmap(96, 96).asImageBitmap() }
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            null
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
        }
        Detail(label, formatDistance(value))
    }
    LinearProgressIndicator(progress = { if (total == 0L) 0f else value.toFloat() / total },
        modifier = Modifier.fillMaxWidth().height(4.dp), trackColor = MaterialTheme.colorScheme.surfaceVariant)
}
