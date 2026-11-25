package com.crushlauncher.media

import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.settings.SwitchRow
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushSwitch
import com.crushlauncher.ui.theme.CrushListItem

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.launch

/** Settings section; the settings pane scrolls, so this does not. */
@Composable
fun MusicSettings() {
    MusicActive()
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
    var confirmUnlink by remember { mutableStateOf(false) }
    val firstSwitch = remember { FocusRequester() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch { prefs.setString("music.reactive", "true") }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Music source", fontSize = CrushType.Heading)
        listOf(
            Triple(MusicSource.Off, "None", "No music card or glow."),
            Triple(MusicSource.Spotify, "Spotify", "Needs a Spotify Premium account linked from your PC."),
            Triple(MusicSource.Device, "Any app on this TV", "YouTube, the Spotify app, Stremio and others. No account needed."),
        ).forEach { (s, name, hint) ->
            CrushListItem(
                selected = source == s,
                onClick = { Music.setSource(s) },
                headlineContent = { Text(name, fontSize = CrushType.Body) },
                supportingContent = { Text(hint, fontSize = CrushType.Label) },
                trailingContent = { if (source == s) Text("Selected", fontSize = CrushType.Label) },
            )
        }

        if (source == MusicSource.Spotify) {
            Text("Spotify", fontSize = CrushType.Heading)
            Text(
                when (val l = link) {
                    Link.NotLinked -> "Not linked"
                    Link.Linked -> "Linked" + (account?.let { " as $it" } ?: "")
                    is Link.Error -> "Linked, but: ${l.message}"
                },
                fontSize = CrushType.Body,
            )
            np?.deviceName?.let { Text("Last device: $it", fontSize = CrushType.Label) }
            if (link == Link.NotLinked) {
                Text("To link: on your PC run scripts\\spotify-login.ps1 with your Spotify client id and this device's address. The steps are in the Spotify section of the setup guide.", fontSize = CrushType.Label)
            } else {
                CrushButton(onClick = { confirmUnlink = true }) { Text("Unlink", fontSize = CrushType.Label) }
            }
        }
        if (source == MusicSource.Device) {
            Text("Any app on this TV", fontSize = CrushType.Heading)
            Text(if (ready) "Allowed" else "Not allowed yet", fontSize = CrushType.Body)
            Text("The launcher only sees what is playing and can press play, pause, next and previous. It does not read your notifications.", fontSize = CrushType.Label)
            CrushButton(onClick = {
                try {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: ActivityNotFoundException) { // some TV builds ship without this screen
                    noScreen = true
                }
            }) { Text("Open notification access", fontSize = CrushType.Label) }
            if (noScreen) Text("This TV has no screen for it. Use the command below instead.", fontSize = CrushType.Label)
            Text("Or from your PC: $MEDIA_ACCESS_ADB", fontSize = CrushType.Label)
        }

        SwitchRow("music.showWidget", "Show music in the live strip", "A small now-playing pill with play and pause.", Modifier.focusRequester(firstSwitch))
        SwitchRow("music.tintBackdrop", "Glow at the bottom of Home", "A faint glow in the album colours that reacts to the sound while music plays.")
        CrushListItem(
            selected = false,
            onClick = {
                val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                when {
                    reactive -> scope.launch { prefs.setString("music.reactive", "false") }
                    granted -> scope.launch { prefs.setString("music.reactive", "true") }
                    else -> permission.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            headlineContent = { Text("Sound-reactive visuals", fontSize = CrushType.Body) },
            supportingContent = { Text("Uses the sound this device is playing. The microphone is never used.", fontSize = CrushType.Label) },
            trailingContent = { CrushSwitch(checked = reactive, onCheckedChange = null) },
        )
        if (reactive && fallback) Text("Sound data unavailable on this device, using tempo instead", fontSize = CrushType.Label)
    }

    if (confirmUnlink) {
        ConfirmDialog(
            "Unlink Spotify from this device?",
            onYes = { scope.launch { Spotify.unlink() }; runCatching { firstSwitch.requestFocus() } }, // the Unlink button vanishes
            onDismiss = { confirmUnlink = false },
        )
    }
}
