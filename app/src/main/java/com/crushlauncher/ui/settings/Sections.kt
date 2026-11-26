package com.crushlauncher.ui.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.apps.CustomRowsScreen
import com.crushlauncher.apps.HiddenAppsScreen
import com.crushlauncher.content.feed.FeedSourcesScreen
import com.crushlauncher.content.feed.parseSources
import com.crushlauncher.content.feed.DEFAULT_SOURCES_JSON
import com.crushlauncher.content.tvprovider.ContentRowsScreen
import com.crushlauncher.data.Prefs
import com.crushlauncher.dream.ScreensaverSettings
import com.crushlauncher.media.MusicSettings
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushField
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.overallIndex
import com.crushlauncher.ui.theme.sizeIndex
import com.crushlauncher.ui.widgets.CityScreen
import com.crushlauncher.ui.widgets.TickersScreen
import com.crushlauncher.ui.widgets.defaultUnit
import com.crushlauncher.ui.widgets.parseBarHome
import com.crushlauncher.ui.widgets.BarScroll
import com.crushlauncher.ui.widgets.parseBarScroll
import com.crushlauncher.ui.widgets.parseTickers
import com.crushlauncher.update.UpdateSettings
import kotlinx.coroutines.launch

fun defaultSections(allApps: List<AppEntry>) = listOf(
    SettingsSection("general", "General") { GeneralSettings() },
    SettingsSection("look", "Look") { LookSettings() },
    SettingsSection("home", "Home") { HomeSettings(allApps) },
    SettingsSection("music", "Music") { MusicSettings() },
    SettingsSection("screensaver", "Screensaver") { ScreensaverSettings() },
    SettingsSection("updates", "Updates") { UpdateSettings() },
    SettingsSection("system", "System") { SystemShortcuts() },
)

private val Spaced = Arrangement.spacedBy(2.dp)

/** A switch stored in a pref (true/false text). Used by the other settings files and the music channel's own settings. */
@Composable
internal fun SwitchRow(key: String, title: String, detail: String? = null, modifier: Modifier = Modifier, default: Boolean = true) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val on = prefs.string(key, default.toString()).collectAsState(default.toString()).value == "true"
    ToggleRow(title, on, { scope.launch { prefs.setString(key, it.toString()) } }, modifier, detail)
}

@Composable
fun GeneralSettings() {
    val nav = rememberSubNav()
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val city = prefs.string("weather.city", "").collectAsState("").value
    SubHost(nav, { CityScreen(nav) }) {
        Column(verticalArrangement = Spaced) {
            PrefChoice("Clock", "clock.24h", listOf("12 hour" to "false", "24 hour" to "true"))
            nav.Link("city", "City", city.ifBlank { "Not set" }, "For the weather on the live strip.")
            PrefChoice("Temperature unit", "weather.unit", listOf("°C" to "C", "°F" to "F"), indexOf = { if (it.isNullOrEmpty()) (if (defaultUnit() == "F") 1 else 0) else if (it == "F") 1 else 0 })
            SwitchRow("home.showRecents", "Recent apps", "A row of recently used apps on Home.")
            // MainActivity watches this pref and shows setup as soon as it is not "true".
            ActionRow("Run setup again", { scope.launch { prefs.setString("setup.done", "false") } }, description = "City, TV listings, music and look, step by step.")
        }
    }
}

private val SizeNames = listOf("Small" to "small", "Medium" to "medium", "Large" to "large")

@Composable
fun LookSettings() {
    val nav = rememberSubNav()
    val prefs = rememberPrefs()
    val current by prefs.string("wallpaper.value", DefaultWallpaper).collectAsState(DefaultWallpaper)
    val active = (parseWallpaper(current) as? Wallpaper.Preset)?.preset
    SubHost(nav, { WallpaperScreen(nav, current) }) {
        Column(verticalArrangement = Spaced) {
            PrefChoice("Overall size", "size.overall", listOf("70%" to "70", "80%" to "80", "90%" to "90", "100%" to "100"), indexOf = ::overallIndex)
            PrefChoice("Title size", "size.title", SizeNames, indexOf = ::sizeIndex)
            PrefChoice("Text size", "size.text", SizeNames, indexOf = ::sizeIndex)
            PrefChoice("Card size", "size.cards", SizeNames, indexOf = ::sizeIndex)
            PrefChoice("App row style", "apps.style", listOf("Cards" to "cards", "Icons" to "icons"), description = "Favorites, Recent and custom rows.")
            nav.Link("wallpaper", "Wallpaper", active?.name ?: "Custom image", "Behind Home when there is no artwork.")
        }
    }
}

@Composable
private fun WallpaperScreen(nav: SubNav, current: String) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    fun save(v: String) = scope.launch { prefs.setString("wallpaper.value", v) }
    fun apply() {
        val ok = validateWallpaperUrl(url)
        if (ok == null) error = "Enter a valid https:// image URL." else { error = null; save(ok) }
    }
    val active = (parseWallpaper(current) as? Wallpaper.Preset)?.preset
    nav.Screen("Wallpaper") {
        WallpaperPresets.forEach { p ->
            RowBase({ error = null; save("preset:${p.id}") }, selected = p == active) {
                Box(Modifier.width(48.dp).height(27.dp).background(Brush.linearGradient(p.colors)))
                Text(p.name, fontSize = CrushType.Body)
            }
        }
        GroupLabel("Custom image, https only")
        CrushField(url, { url = it; error = null }, "https://…", Modifier.fillMaxWidth(), KeyboardType.Uri, onDone = ::apply)
        error?.let { Note(it) }
        ActionRow("Use this URL", ::apply, chevron = false)
    }
}

@Composable
fun HomeSettings(allApps: List<AppEntry>) {
    val nav = rememberSubNav()
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val tickers = parseTickers(prefs.string("tickers.symbols", "").collectAsState("").value).size
    val feeds = parseSources(prefs.string("feed.sources", DEFAULT_SOURCES_JSON).collectAsState(DEFAULT_SOURCES_JSON).value).size
    val hidden by prefs.hidden.collectAsState(emptySet())
    val rows by prefs.appRows.collectAsState(emptyList())
    val favorites by prefs.favorites.collectAsState(emptyList())
    var clearing by remember { mutableStateOf(false) }
    SubHost(nav, { id ->
        when (id) {
            "tickers" -> TickersScreen(nav)
            "rows" -> ContentRowsScreen(nav)
            "feed" -> FeedSourcesScreen(nav)
            "hidden" -> HiddenAppsScreen(nav, allApps)
            else -> CustomRowsScreen(nav)
        }
    }) {
        Column(verticalArrangement = Spaced) {
            GroupLabel("Top bar")
            PrefChoice("On Home", "bar.home", listOf("Expanded" to "expanded", "Compact" to "compact"), indexOf = { parseBarHome(it).ordinal })
            PrefChoice("While scrolling", "bar.scroll", listOf("Pinned" to "pinned", "Dock, then hide" to "dock", "Stay docked" to "stay", "Hide" to "hide"), indexOf = { when (parseBarScroll(it)) { BarScroll.Pinned -> 0; BarScroll.DockThenHide -> 1; BarScroll.StayDocked -> 2; BarScroll.Hide -> 3 } })
            GroupLabel("Live strip")
            SwitchRow("home.showLiveStrip", "Live strip", "Clock, weather and tickers.")
            SwitchRow("music.showWidget", "Music in the strip", "A small now-playing pill with play and pause.")
            nav.Link("tickers", "Tickers", "$tickers")
            GroupLabel("Content")
            nav.Link("rows", "Content rows", description = "Continue watching and the rows other apps publish.")
            SwitchRow("feed.enabled", "News feed", "A row of headlines on Home.", default = false)
            nav.Link("feed", "Feed sources", "$feeds")
            PrefChoice("Above the rows", "home.openArea", listOf("Article" to "headlines", "Empty" to "empty"), indexOf = { if (it == "empty") 1 else 0 })
            GroupLabel("Apps")
            ActionRow("Clear favorites", { clearing = true }, value = "${favorites.size}", chevron = false, enabled = favorites.isNotEmpty())
            nav.Link("hidden", "Hidden apps", "${hidden.size}")
            nav.Link("custom", "Custom rows", "${rows.size}")
        }
    }
    if (clearing) ConfirmDialog("Clear all favorites?", { scope.launch { prefs.setFavorites(emptyList()) } }, { clearing = false })
}

@Composable
fun SystemShortcuts() {
    val context = LocalContext.current
    val shortcuts = remember {
        val assist = Intent(Intent.ACTION_ASSIST)
        listOf(
            "Network" to Intent(Settings.ACTION_WIFI_SETTINGS),
            "Display & sound" to Intent(Settings.ACTION_DISPLAY_SETTINGS),
            "Storage" to Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            "Manage apps (Android)" to Intent(Settings.ACTION_APPLICATION_SETTINGS),
            "Search" to (if (resolves(context, assist)) assist else Intent("android.search.action.GLOBAL_SEARCH")),
            "All Android settings" to Intent(Settings.ACTION_SETTINGS),
        ).filter { resolves(context, it.second) }
    }
    Column(verticalArrangement = Spaced) {
        shortcuts.forEach { (label, intent) ->
            ActionRow(label, { runCatching { context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
        }
    }
}

private fun resolves(context: Context, intent: Intent) =
    runCatching { context.packageManager.resolveActivity(intent, 0) != null }.getOrDefault(false)
