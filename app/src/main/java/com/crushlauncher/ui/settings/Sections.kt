package com.crushlauncher.ui.settings

import com.crushlauncher.ui.theme.CrushField
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushSwitch
import com.crushlauncher.ui.theme.CrushListItem

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.ManageAppsSettings
import com.crushlauncher.content.feed.FeedSettings
import com.crushlauncher.content.tvprovider.ContentRowSettings
import com.crushlauncher.data.Prefs
import com.crushlauncher.dream.ScreensaverSettings
import com.crushlauncher.media.MusicSettings
import com.crushlauncher.ui.widgets.LiveStripSettings
import com.crushlauncher.update.UpdateSettings
import com.crushlauncher.ui.dpadLeavesField
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.overallIndex
import com.crushlauncher.ui.theme.sizeIndex
import kotlinx.coroutines.launch

fun defaultSections(allApps: List<AppEntry>) = listOf(
    SettingsSection("general", "General") { GeneralSettings() },
    SettingsSection("appearance", "Appearance") { AppearanceSettings() },
    SettingsSection("rows", "Content rows") { ContentRowSettings() },
    SettingsSection("livestrip", "Live strip") { LiveStripSettings() },
    SettingsSection("spotify", "Spotify") { MusicSettings() },
    SettingsSection("feed", "Feed") { FeedSettings() },
    SettingsSection("apps", "Apps") { ManageAppsSettings(allApps) },
    SettingsSection("screensaver", "Screensaver") { ScreensaverSettings() },
    SettingsSection("system", "System") { SystemShortcuts() },
    SettingsSection("updates", "Updates") { UpdateSettings() },
)

@Composable
internal fun SwitchRow(key: String, title: String, detail: String, modifier: Modifier = Modifier, default: Boolean = true) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val on = prefs.string(key, default.toString()).collectAsState(default.toString()).value == "true"
    CrushListItem(
        selected = false,
        onClick = { scope.launch { prefs.setString(key, (!on).toString()) } },
        headlineContent = { Text(title, fontSize = CrushType.Body) },
        supportingContent = { Text(detail, fontSize = CrushType.Label) },
        trailingContent = { CrushSwitch(checked = on, onCheckedChange = null) },
        modifier = modifier,
    )
}

@Composable
fun GeneralSettings() {
    Column(verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
        SwitchRow("home.showLiveStrip", "Live strip", "Show the clock and status strip at the top of Home.")
        SwitchRow("home.showRecents", "Recent apps", "Show a row of recently used apps on Home.")
        val context = LocalContext.current
        val prefs = remember { Prefs(context) }
        val scope = rememberCoroutineScope()
        // MainActivity watches this pref and shows setup as soon as it is not "true".
        CrushListItem(
            selected = false,
            onClick = { scope.launch { prefs.setString("setup.done", "false") } },
            headlineContent = { Text("Run setup again", fontSize = CrushType.Body) },
            supportingContent = { Text("City, TV listings, music and look, step by step.", fontSize = CrushType.Label) },
        )
    }
}

@Composable
fun AppearanceSettings() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val current by prefs.string("wallpaper.value", DefaultWallpaper).collectAsState(DefaultWallpaper)
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    fun save(v: String) = scope.launch { prefs.setString("wallpaper.value", v) }
    fun apply() {
        val ok = validateWallpaperUrl(url)
        if (ok == null) error = "Enter a valid https:// image URL." else { error = null; save(ok) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(CrushSpace.M - 4.dp)) {
        Text("Size", fontSize = CrushType.Heading)
        SizeChoice("Overall size", "size.overall", listOf("70%" to "70", "80%" to "80", "90%" to "90", "100%" to "100"), ::overallIndex)
        SizeChoice("Title size", "size.title")
        SizeChoice("Text size", "size.text")
        SizeChoice("Card size", "size.cards")
        SizeChoice("App rows (Favorites, Recent, custom rows)", "apps.style", listOf("Cards" to "cards", "Icons" to "icons"), { if (it == "icons") 1 else 0 })
        SizeChoice("Open area (above the rows)", "home.openArea", listOf("Article" to "headlines", "Empty" to "empty"), { if (it == "empty") 1 else 0 })
        Text("Home wallpaper (shown when there is no artwork)", fontSize = CrushType.Body)
        val active = (parseWallpaper(current) as? Wallpaper.Preset)?.preset
        Column(verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
            WallpaperPresets.forEach { p ->
                CrushListItem(
                    selected = p == active,
                    onClick = { error = null; save("preset:${p.id}") },
                    leadingContent = {
                        Box(Modifier.width(64.dp).height(36.dp).background(Brush.linearGradient(p.colors)))
                    },
                    headlineContent = { Text(p.name, fontSize = CrushType.Body) },
                    trailingContent = { if (p == active) Text("Selected", fontSize = CrushType.Label) },
                )
            }
        }
        Text("Or a custom image URL (https only)", fontSize = CrushType.Body)
        CrushField(url, { url = it; error = null }, "https://…", Modifier.fillMaxWidth(), KeyboardType.Uri, onDone = ::apply)
        error?.let { Text(it, fontSize = CrushType.Label, color = CrushColors.Down) }
        CrushButton(onClick = ::apply) { Text("Use this URL") }
    }
}

private val SizeNames = listOf("Small", "Medium", "Large").map { it to it.lowercase() }

/** Choices (label to stored value) as rows; applied live (the theme reads the pref). */
@Composable
private fun SizeChoice(title: String, key: String, choices: List<Pair<String, String>> = SizeNames, indexOf: (String?) -> Int = ::sizeIndex) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val current = indexOf(prefs.string(key, "").collectAsState("").value)
    Column(verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
        Text(title, fontSize = CrushType.Body, color = CrushColors.TextDim)
        choices.forEachIndexed { i, (label, value) ->
            CrushListItem(
                selected = i == current,
                onClick = { scope.launch { prefs.setString(key, value) } },
                headlineContent = { Text(label, fontSize = CrushType.Body) },
                trailingContent = { if (i == current) Text("Selected", fontSize = CrushType.Label) },
            )
        }
    }
}

@Composable
fun SystemShortcuts() {
    val context = LocalContext.current
    val shortcuts = remember {
        val assist = Intent(Intent.ACTION_ASSIST)
        listOf(
            "System settings" to Intent(Settings.ACTION_SETTINGS),
            "Network" to Intent(Settings.ACTION_WIFI_SETTINGS),
            "Display & sound" to Intent(Settings.ACTION_DISPLAY_SETTINGS),
            "Apps" to Intent(Settings.ACTION_APPLICATION_SETTINGS),
            "Storage" to Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            "Search" to (if (resolves(context, assist)) assist else Intent("android.search.action.GLOBAL_SEARCH")),
        ).filter { resolves(context, it.second) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        shortcuts.forEach { (label, intent) ->
            CrushButton(onClick = {
                runCatching { context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text(label, fontSize = CrushType.Body) }
        }
    }
}

private fun resolves(context: android.content.Context, intent: Intent) =
    runCatching { context.packageManager.resolveActivity(intent, 0) != null }.getOrDefault(false)
