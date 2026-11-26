package com.crushlauncher.media

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.data.Prefs
import com.crushlauncher.media.viz.DEFAULT_ISSUE
import com.crushlauncher.media.viz.isIssueUrl
import com.crushlauncher.ui.settings.ActionRow
import com.crushlauncher.ui.settings.rememberPrefs
import com.crushlauncher.ui.settings.ChoiceRow
import com.crushlauncher.ui.settings.Link as LinkRow
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.ui.settings.PrefChoice
import com.crushlauncher.ui.settings.Screen
import com.crushlauncher.ui.settings.SubHost
import com.crushlauncher.ui.settings.SubNav
import com.crushlauncher.ui.settings.SwitchRow
import com.crushlauncher.ui.settings.ToggleRow
import com.crushlauncher.ui.settings.rememberSubNav
import com.crushlauncher.ui.theme.CrushField
import kotlinx.coroutines.launch

private val SOURCES = listOf(MusicSource.Off to "None", MusicSource.Spotify to "Spotify", MusicSource.Device to "Any app on this TV")

/** Settings section; the settings pane scrolls, so this does not. The strip pill switch lives under Home. */
@Composable
fun MusicSettings() {
    MusicActive()
    val nav = rememberSubNav()
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val link by Spotify.link.collectAsState()
    val account by Spotify.account.collectAsState()
    val np by Spotify.nowPlaying.collectAsState()
    val source by Music.source.collectAsState()
    val ready by Music.ready.collectAsState()
    var noScreen by remember { mutableStateOf(false) }
    val fallback by Audio.usingFallback.collectAsState()
    val reactive = prefs.string("music.reactive", "false").collectAsState("false").value == "true"
    val issue by prefs.string("music.magazine.issue", DEFAULT_ISSUE).collectAsState(DEFAULT_ISSUE)
    var confirmUnlink by remember { mutableStateOf(false) }
    val sourceRow = remember { FocusRequester() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch { prefs.setString("music.reactive", "true") }
    }

    SubHost(nav, { MagazineScreen(nav, issue) }) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val at = SOURCES.indexOfFirst { it.first == source }.coerceAtLeast(0)
            ChoiceRow("Source", SOURCES[at].second, { Music.setSource(SOURCES[(at + 1) % SOURCES.size].first) }, Modifier.focusRequester(sourceRow),
                description = when (source) {
                    MusicSource.Off -> "No music card or glow."
                    MusicSource.Spotify -> "Needs a Spotify Premium account linked from your PC."
                    MusicSource.Device -> "YouTube, the Spotify app, Stremio and others. No account needed."
                })
            when (source) {
                MusicSource.Device -> ActionRow(
                    "Notification access", {
                        try {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: ActivityNotFoundException) { // some TV builds ship without this screen
                            noScreen = true
                        }
                    },
                    value = if (ready) "Allowed" else "Not allowed",
                    description = if (noScreen) "This TV has no screen for it; see the setup guide." else "Only what is playing and the play, pause, next and previous keys. Notifications are not read.",
                )
                MusicSource.Spotify -> when (val l = link) {
                    Link.NotLinked -> ActionRow("Spotify", {}, value = "Not linked", chevron = false, description = "Link it from your PC; the steps are in the setup guide.")
                    else -> ActionRow(
                        "Spotify", { confirmUnlink = true },
                        value = if (l is Link.Error) "Linked, but: ${l.message}" else "Linked" + (account?.let { " as $it" } ?: ""),
                        description = np?.deviceName?.let { "Last device: $it. OK to unlink." } ?: "OK to unlink.", chevron = false,
                    )
                }
                MusicSource.Off -> {}
            }
            ToggleRow("Sound-reactive visuals", reactive, {
                val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                when {
                    reactive -> scope.launch { prefs.setString("music.reactive", "false") }
                    granted -> scope.launch { prefs.setString("music.reactive", "true") }
                    else -> permission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }, description = "Uses the sound this device is playing. The microphone is never used.")
            if (reactive && fallback) Note("Sound data unavailable on this device, using tempo instead")
            SwitchRow("music.tintBackdrop", "Glow at the bottom of Home", "A faint glow in the album colours that reacts to the sound.")
            PrefChoice("Glow sensitivity", "music.glowSensitivity", GLOW_SENSITIVITY, indexOf = { s -> GLOW_SENSITIVITY.indexOfFirst { it.second == s }.takeIf { it >= 0 } ?: 1 })
            SwitchRow("music.channel", "Music channel on Home", "Show the visualizer instead of the news while music plays.")
            nav.LinkRow("magazine", "Drift Mag Archive source", if (issue == DEFAULT_ISSUE) "Default" else "Custom", "The issue the Drift Mag Archive wallpaper shows.")
        }
    }

    if (confirmUnlink) {
        ConfirmDialog(
            "Unlink Spotify from this device?",
            onYes = { scope.launch { Spotify.unlink() }; runCatching { sourceRow.requestFocus() } }, // the Unlink row changes
            onDismiss = { confirmUnlink = false },
        )
    }
}

@Composable
private fun MagazineScreen(nav: SubNav, saved: String) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(saved) }
    var status by remember { mutableStateOf("") }
    nav.Screen("Drift Mag Archive source") {
        Note("A page of the Drift magazine archive (driftmagarchive.com).")
        CrushField(url, { url = it; status = "" }, DEFAULT_ISSUE, Modifier.fillMaxWidth())
        ActionRow("Use", {
            if (isIssueUrl(url)) { scope.launch { prefs.setString("music.magazine.issue", url.trim()) }; status = "Saved" } else status = "Not an archive address"
        }, chevron = false)
        ActionRow("Reset to default", { url = DEFAULT_ISSUE; scope.launch { prefs.setString("music.magazine.issue", DEFAULT_ISSUE) }; status = "Saved" }, chevron = false)
        if (status.isNotEmpty()) Note(status)
    }
}
