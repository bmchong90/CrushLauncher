package com.crushlauncher.ui.settings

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
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.ManageAppsSettings
import com.crushlauncher.content.feed.FeedSettings
import com.crushlauncher.content.tvprovider.ChannelSettings
import com.crushlauncher.data.Prefs
import com.crushlauncher.dream.ScreensaverSettings
import com.crushlauncher.media.MusicSettings
import com.crushlauncher.ui.widgets.LiveStripSettings
import com.crushlauncher.update.UpdateSettings
import com.crushlauncher.ui.dpadLeavesField
import com.crushlauncher.ui.theme.CrushColors
import kotlinx.coroutines.launch

fun defaultSections(allApps: List<AppEntry>) = listOf(
    SettingsSection("general", "General") { GeneralSettings() },
    SettingsSection("appearance", "Appearance") { AppearanceSettings() },
    SettingsSection("livestrip", "Live strip") { LiveStripSettings() },
    SettingsSection("spotify", "Spotify") { MusicSettings() },
    SettingsSection("feed", "Feed") { FeedSettings() },
    SettingsSection("channels", "Channels") { ChannelSettings() },
    SettingsSection("apps", "Apps") { ManageAppsSettings(allApps) },
    SettingsSection("screensaver", "Screensaver") { ScreensaverSettings() },
    SettingsSection("system", "System") { SystemShortcuts() },
    SettingsSection("updates", "Updates") { UpdateSettings() },
)

@Composable
private fun SwitchRow(key: String, title: String, detail: String) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val on = prefs.string(key, "true").collectAsState("true").value == "true"
    ListItem(
        selected = false,
        onClick = { scope.launch { prefs.setString(key, (!on).toString()) } },
        headlineContent = { Text(title, fontSize = 20.sp) },
        supportingContent = { Text(detail, fontSize = 14.sp) },
        trailingContent = { Switch(checked = on, onCheckedChange = null) },
    )
}

@Composable
fun GeneralSettings() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SwitchRow("home.showLiveStrip", "Live strip", "Show the clock and status strip at the top of Home.")
        SwitchRow("home.showRecents", "Recent apps", "Show a row of recently used apps on Home.")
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
    var focused by remember { mutableStateOf(false) }
    fun save(v: String) = scope.launch { prefs.setString("wallpaper.value", v) }
    fun apply() {
        val ok = validateWallpaperUrl(url)
        if (ok == null) error = "Enter a valid https:// image URL." else { error = null; save(ok) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Home wallpaper (shown when there is no artwork)", fontSize = 20.sp)
        val active = (parseWallpaper(current) as? Wallpaper.Preset)?.preset
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WallpaperPresets.forEach { p ->
                ListItem(
                    selected = p == active,
                    onClick = { error = null; save("preset:${p.id}") },
                    leadingContent = {
                        Box(Modifier.width(64.dp).height(36.dp).background(Brush.linearGradient(p.colors)))
                    },
                    headlineContent = { Text(p.name, fontSize = 18.sp) },
                    trailingContent = { if (p == active) Text("Selected", fontSize = 14.sp) },
                )
            }
        }
        Text("Or a custom image URL (https only)", fontSize = 18.sp)
        BasicTextField(
            value = url,
            onValueChange = { url = it; error = null },
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { apply() }), // the TV keyboard's check key applies it
            modifier = Modifier.fillMaxWidth().dpadLeavesField().onFocusChanged { focused = it.isFocused }
                .background(CrushColors.Surface)
                .border(BorderStroke(if (focused) 3.dp else 1.dp, if (focused) Color.White else Color.Gray))
                .padding(16.dp),
        )
        error?.let { Text(it, fontSize = 14.sp, color = Color(0xFFFF6B6B)) }
        Button(onClick = ::apply) { Text("Use this URL") }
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
            Button(onClick = {
                runCatching { context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text(label, fontSize = 18.sp) }
        }
    }
}

private fun resolves(context: android.content.Context, intent: Intent) =
    runCatching { context.packageManager.resolveActivity(intent, 0) != null }.getOrDefault(false)
