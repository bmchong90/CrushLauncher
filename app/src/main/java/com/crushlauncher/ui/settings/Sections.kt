package com.crushlauncher.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.apps.HiddenAppsScreen
import com.crushlauncher.content.feed.FeedSourcesScreen
import com.crushlauncher.content.feed.FeedData
import com.crushlauncher.content.feed.parseSources
import com.crushlauncher.content.feed.DEFAULT_SOURCES_JSON
import com.crushlauncher.data.Prefs
import com.crushlauncher.dream.ScreensaverSettings
import com.crushlauncher.media.MusicSettings
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushField
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.overallIndex
import com.crushlauncher.ui.theme.sizeIndex
import com.crushlauncher.ui.widgets.CityScreen
import com.crushlauncher.ui.widgets.ActivityAlert
import com.crushlauncher.ui.widgets.ActivityIsland
import com.crushlauncher.ui.widgets.ActivityDecision
import com.crushlauncher.ui.widgets.PREF_DECISION_PREVIEW
import com.crushlauncher.ui.widgets.previewHoldMs
import com.crushlauncher.ui.widgets.COMPLETION_MS
import com.crushlauncher.ui.widgets.ISLAND_COMPACT_MS
import com.crushlauncher.ui.widgets.ISLAND_DETAIL_CLOSE_MS
import com.crushlauncher.ui.widgets.ISLAND_DETAIL_OPEN_MS
import com.crushlauncher.ui.widgets.ISLAND_EXIT_MS
import com.crushlauncher.ui.widgets.ISLAND_HEADER_PHASE
import com.crushlauncher.ui.widgets.ISLAND_HOLD_MS
import com.crushlauncher.ui.widgets.ISLAND_SCROLL_MS
import com.crushlauncher.ui.widgets.ActivityOverlayService
import com.crushlauncher.ui.widgets.ActivitySource
import com.crushlauncher.ui.widgets.ClaudeState
import com.crushlauncher.ui.widgets.PREF_ACTIVITY_OVERLAY
import com.crushlauncher.ui.widgets.OverlayMode
import com.crushlauncher.BuildConfig
import com.crushlauncher.ui.widgets.PREF_CLAUDE_DEMO
import com.crushlauncher.ui.home.SLEEP_PREF
import com.crushlauncher.ui.widgets.PREF_CLAUDE_HOST
import com.crushlauncher.ui.widgets.PREF_CLAUDE_ON
import com.crushlauncher.ui.widgets.PREF_CLAUDE_TOKEN
import com.crushlauncher.ui.widgets.validateClaudeHost
import com.crushlauncher.ui.widgets.validateClaudeToken
import com.crushlauncher.ui.widgets.TickersScreen
import com.crushlauncher.ui.widgets.defaultUnit
import com.crushlauncher.ui.widgets.parseTickers
import com.crushlauncher.update.UpdateSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun defaultSections(allApps: List<AppEntry>) = listOf(
    SettingsSection("home", "Home", CrushIcons.Home) { HomeSettings(allApps) },
    SettingsSection("music", "Music", CrushIcons.Note) { MusicSettings() },
    SettingsSection("look", "Look", CrushIcons.Look) { LookSettings() },
    SettingsSection("screensaver", "Screensaver", CrushIcons.Moon) { ScreensaverSettings() },
    SettingsSection("system", "System", CrushIcons.Settings) { SystemSettings() },
)

/** An on/off pref (true/false text), shown as Off | On. Used by the other settings files and the music channel's own settings. */
@Composable
internal fun SwitchRow(key: String, title: String, detail: String? = null, modifier: Modifier = Modifier, default: Boolean = true) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val on = prefs.string(key, default.toString()).collectAsState(default.toString()).value == "true"
    ToggleRow(title, on, { scope.launch { prefs.setString(key, it.toString()) } }, modifier, detail)
}

private val SizeNames = listOf("Small" to "small", "Medium" to "medium", "Large" to "large")

@Composable
fun LookSettings() {
    val nav = rememberSubNav()
    val prefs = rememberPrefs()
    val current by prefs.string("wallpaper.value", DefaultWallpaper).collectAsState(DefaultWallpaper)
    val active = (parseWallpaper(current) as? Wallpaper.Preset)?.preset
    SubHost(nav, { WallpaperScreen(nav, current) }) {
        Column {
            SettingsGroup("Size") {
                PrefChoice("Overall", "size.overall", listOf("70%" to "70", "80%" to "80", "90%" to "90", "100%" to "100"), indexOf = ::overallIndex, description = "Scales everything on screen.")
                PrefChoice("Titles", "size.title", SizeNames, indexOf = ::sizeIndex)
                PrefChoice("Text", "size.text", SizeNames, indexOf = ::sizeIndex)
                PrefChoice("Cards", "size.cards", SizeNames, indexOf = ::sizeIndex)
            }
            SettingsGroup(null) {
                nav.Link("wallpaper", "Background", active?.name ?: "Custom image", "Behind Home when the Music wallpaper is not showing.")
            }
            SettingsGroup("Format") {
                PrefSegmented("Clock", "clock.24h", listOf("12 h" to "false", "24 h" to "true"), "false")
                PrefChoice("Temperature", "weather.unit", listOf("°C" to "C", "°F" to "F"), indexOf = { if (it.isNullOrEmpty()) (if (defaultUnit() == "F") 1 else 0) else if (it == "F") 1 else 0 })
            }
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
    nav.Screen("Background") {
        WallpaperPresets.forEach { p ->
            RowBase({ error = null; save("preset:${p.id}") }) {
                Box(Modifier.width(48.dp).height(27.dp).clip(RoundedCornerShape(4.dp)).background(Brush.linearGradient(p.colors)))
                Text(p.name, fontSize = CrushType.Label, modifier = Modifier.weight(1f))
                if (p == active) Text("✓", fontSize = CrushType.Label, color = CrushColors.TextDim)
            }
        }
        GroupLabel("Custom image (https)")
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
    val feedSources = parseSources(prefs.string("feed.sources", DEFAULT_SOURCES_JSON).collectAsState(DEFAULT_SOURCES_JSON).value)
    val feeds = feedSources.size
    var loading by remember { mutableStateOf(false) }
    val hidden by prefs.hidden.collectAsState(emptySet())
    val favorites by prefs.favorites.collectAsState(emptyList())
    val city = prefs.string("weather.city", "").collectAsState("").value
    val stocksOn = prefs.string("tickers.show", "true").collectAsState("true").value == "true"
    val claudeOn = prefs.string(PREF_CLAUDE_ON, "0").collectAsState("0").value == "1"
    val scroll = prefs.string("bar.scroll", "pinned").collectAsState("pinned").value
    var clearing by remember { mutableStateOf(false) }
    SubHost(nav, { id ->
        when (id) {
            "city" -> CityScreen(nav)
            "claude" -> ClaudeScreen(nav)
            "tickers" -> TickersScreen(nav)
            "rows", "rows/add" -> RowsSettings(nav, allApps, startAdding = id == "rows/add")
            "feed" -> FeedSourcesScreen(nav)
            else -> HiddenAppsScreen(nav, allApps)
        }
    }) {
        Column {
            SettingsGroup("Top bar") {
                PrefChoice("On Home", "bar.home", listOf("Expanded" to "expanded", "Compact" to "compact"), description = "How big the bar is while Home is at the top.")
                PrefChoice(
                    "While scrolling", "bar.scroll",
                    listOf("Pinned" to "pinned", "Dock, then hide" to "dock", "Stay docked" to "stay", "Hide" to "hide"),
                    description = when (scroll) {
                        "dock" -> "Shrinks to a dock, then hides further down."
                        "stay" -> "Shrinks to a dock and stays there."
                        "hide" -> "Goes away as soon as you scroll."
                        else -> "Stays as it is at the top."
                    },
                )
                GroupDivider()
                nav.Link("city", "City", city.ifBlank { "Not set" }, "Where the weather comes from.")
                GroupDivider()
                nav.Link("claude", "Activity", if (claudeOn) "On" else "Off", "Group sessions by source in the Home sidebar.")
                GroupDivider()
                SwitchRow("tickers.show", "Stocks", "Off: the bar shrinks to fit.")
                if (stocksOn) Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { // children of Stocks
                    PrefSegmented("View", "tickers.view", listOf("Scrolling" to "ticker", "Stacked" to "stack"), "ticker", description = "Scrolling: one line that moves. Stacked: a short list, a stock per row.")
                    nav.Link("tickers", "Tickers", "$tickers", "The symbols shown.")
                }
            }
            SettingsGroup("Rows") {
                nav.Link("rows", "Rows", description = "Which rows Home shows, and their order.")
                PrefSegmented("Top of Home", "home.openArea", listOf("News" to "headlines", "Nothing" to "empty"), "headlines", description = "What shows above the rows when no music plays.")
                PrefChoice("Sleepy mode", SLEEP_PREF, listOf("Off" to "off", "1 min" to "1", "5 min" to "5", "10 min" to "10"), description = "Left alone at the top of Home, the apps and news fade away and the wallpaper stays. Any button brings them back.")
                nav.Link("feed", "News sources", "$feeds", "Where the headlines come from.")
            }
            SettingsGroup("Apps row") {
                PrefSegmented("Style", "apps.style", listOf("Cards" to "cards", "Icons" to "icons"), "icons", description = "Apps, recent and custom rows.")
                if (hidden.isNotEmpty()) nav.Link("hidden", "Hidden apps", "${hidden.size}", "Bring hidden apps back.")
                if (favorites.isNotEmpty()) ActionRow("Clear Apps row", { clearing = true }, value = "${favorites.size}", chevron = false, description = "Remove every app from the row.")
            }
            SettingsGroup("News") {
                ActionRow("Load new articles", {
                    if (!loading) scope.launch { loading = true; try { FeedData.reload(feedSources) } finally { loading = false } }
                }, value = if (loading) "Loading…" else null, chevron = false, description = "Fetch every news source now and start Home's headlines from the newest.")
            }
        }
    }
    if (clearing) ConfirmDialog("Clear the Apps row?", { scope.launch { prefs.setFavorites(emptyList()) } }, { clearing = false })
}

/** Settings sub-screen: the PC hub's address and token. The token is never shown whole once saved. */
@Composable
private fun ClaudeScreen(nav: SubNav) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val on = prefs.string(PREF_CLAUDE_ON, "0").collectAsState("0").value == "1"
    val savedHost = prefs.string(PREF_CLAUDE_HOST, "").collectAsState("").value
    val savedToken = prefs.string(PREF_CLAUDE_TOKEN, "").collectAsState("").value
    var host by remember { mutableStateOf<String?>(null) } // null: show the saved one
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    nav.Screen("Activity") {
        ToggleRow("Show sessions", on, { scope.launch { prefs.setString(PREF_CLAUDE_ON, if (it) "1" else "0") } })
        Note("On Home, press Right from the Settings icon to browse sessions. Press Left or Back to return.")
        OverlayOptions(on, validateClaudeHost(savedHost) != null && validateClaudeToken(savedToken) != null)
        if (BuildConfig.DEBUG || BuildConfig.ACTIVITY_PREVIEW) {
            PrefSegmented("Preview", PREF_CLAUDE_DEMO, listOf("Off" to "0", "Sample" to "1", "Cycle" to "2"), "0",
                description = "Show sample sessions on Home. Cycle also previews the opening and closing transitions.")
        }
        GroupLabel("Hub address")
        CrushField(host ?: savedHost, { host = it; error = null }, "192.168.x.x:47821", Modifier.fillMaxWidth(), KeyboardType.Uri, onDone = {
            val v = validateClaudeHost(host ?: savedHost)
            if (v == null) error = "Enter an IP or name, with an optional :port." else { error = null; host = null; scope.launch { prefs.setString(PREF_CLAUDE_HOST, v) } }
        })
        GroupLabel("Token")
        CrushField(token, { token = it; error = null }, if (savedToken.isEmpty()) "Paste the hub's token" else "•".repeat(8) + savedToken.takeLast(4), Modifier.fillMaxWidth(), onDone = {
            val v = validateClaudeToken(token)
            if (v == null) error = "The token is 16 to 128 letters, digits, - or _." else { error = null; token = ""; scope.launch { prefs.setString(PREF_CLAUDE_TOKEN, v) } }
        })
        error?.let { Note(it) }
        Note("The hub sends activity over your local network without encryption. Hub privacy mode limits it to project names, source, status and timing.")
    }
}

@Composable
private fun OverlayOptions(on: Boolean, paired: Boolean) {
    val context = LocalContext.current
    val allowed by ActivityOverlayService.permission.collectAsState()
    val unavailable by ActivityOverlayService.unavailable.collectAsState()
    var failed by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    GroupLabel("Over other apps")
    val prefs = rememberPrefs()
    val previewMode by remember(prefs) { prefs.string(PREF_DECISION_PREVIEW, "choices") }.collectAsState("choices")
    val overlayMode by remember(prefs) { prefs.string(PREF_ACTIVITY_OVERLAY, "smart") }.collectAsState("smart")
    when {
        !allowed -> {
            ActionRow("Allow activity overlay", {
                val page = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                failed = runCatching { context.startActivity(page) }.recoverCatching {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                }.isFailure
            }, description = "Allow Crush Launcher to display a small alert in the top right. Smart mode is the default.")
            if (failed) Note("Open Android Settings → Apps → Special app access → Display over other apps.")
        }
        else -> {
            PrefSegmented("Overlay", PREF_ACTIVITY_OVERLAY,
                OverlayMode.entries.map { it.label to it.value }, OverlayMode.Smart.value,
                description = "Smart shows decisions and brief completions. Always on also groups working source icons after one pass.")
            if (!on || !paired) Note("Turn on Show sessions and pair the hub to see live alerts.")
            if (unavailable) Note("Overlay unavailable. Check Android's display permission and reopen Home.")
        }
    }
    PrefSegmented("Decision preview", PREF_DECISION_PREVIEW,
        listOf("With choices" to "choices", "Question" to "question", "Status only" to "status"), "choices",
        description = "Previews stay up for 6–15 seconds depending on text length. Anyone watching can see them. Answer on your computer.")
    ActionRow(if (preview) "Stop overlay preview" else "Preview overlay", { preview = !preview }, chevron = false)
    if (preview) {
        var sample by remember { mutableStateOf(emptyList<ActivityAlert>()) }
        AndroidView(factory = { ActivityIsland(it) }, modifier = Modifier.fillMaxWidth().height(118.dp),
            update = { it.display(sample) })
        LaunchedEffect(previewMode) {
            val decision = ActivityDecision("sample-$previewMode", "Which layout should I use for the news reader?",
                listOf("Compact list", "Large thumbnails")).forPreview(previewMode)
            val codex = ActivityAlert(ActivitySource.Codex, ClaudeState.NeedsInput, 1, decision)
            sample = listOf(codex, ActivityAlert(ActivitySource.T3, ClaudeState.NeedsInput, 1))
            val detailTime = decision?.question?.let {
                previewHoldMs(it, decision.options) + (ISLAND_DETAIL_OPEN_MS * (1f - ISLAND_HEADER_PHASE)).toLong() +
                    ISLAND_DETAIL_CLOSE_MS
            } ?: 0L
            delay(3 * ISLAND_HOLD_MS + ISLAND_SCROLL_MS + ISLAND_COMPACT_MS + detailTime)
            sample = listOf(codex.copy(state = ClaudeState.Done, preview = null))
            delay(COMPLETION_MS)
            if (overlayMode == OverlayMode.Always.value) {
                sample = listOf(ActivitySource.Codex, ActivitySource.Claude, ActivitySource.T3).map {
                    ActivityAlert(it, ClaudeState.Working, 1)
                }
                delay(4 * ISLAND_HOLD_MS + 3 * ISLAND_SCROLL_MS + ISLAND_COMPACT_MS)
            }
            sample = emptyList()
            delay(ISLAND_EXIT_MS + 150)
            preview = false
        }
    }
}

@Composable
fun SystemSettings() {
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
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    Column {
        UpdateSettings()
        SettingsGroup("Setup") {
            ActionRow("Run setup again", { confirming = true }, description = "Go through the first-run steps again.", chevron = false)
        }
        SettingsGroup("Android settings") {
            shortcuts.forEach { (label, intent) ->
                ActionRow(label, { runCatching { context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
            }
        }
    }
    // MainActivity watches this pref and shows setup as soon as it is not "true".
    if (confirming) ConfirmDialog("Run setup again? Your settings are kept.", { scope.launch { prefs.setString("setup.done", "false") } }, { confirming = false })
}

private fun resolves(context: Context, intent: Intent) =
    runCatching { context.packageManager.resolveActivity(intent, 0) != null }.getOrDefault(false)
