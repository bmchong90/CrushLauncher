package com.crushlauncher.media

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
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
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.settings.ActionRow
import com.crushlauncher.ui.settings.ChoiceRow
import com.crushlauncher.ui.settings.GroupLabel
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.ui.settings.PrefChoice
import com.crushlauncher.ui.settings.SwitchRow
import com.crushlauncher.ui.settings.ToggleRow
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SOURCES = listOf(MusicSource.Device to "Any app on this TV", MusicSource.Off to "None", MusicSource.Spotify to "Advanced: Spotify account")

internal fun hasListenerAccess(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

/** Opens Android's notification access screen; false when this TV build has none. */
internal fun openNotificationAccess(context: Context): Boolean = try {
    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
}

/** Settings section; the settings pane scrolls, so this does not. The strip pill switch lives under Home. */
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
    var access by remember { mutableStateOf(hasListenerAccess(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = hasListenerAccess(context) } // back from the system screen
    var noScreen by remember { mutableStateOf(false) }
    val fallback by Audio.usingFallback.collectAsState()
    val reactive = prefs.string("music.reactive", "false").collectAsState("false").value == "true"
    val stripOn = prefs.string("home.showLiveStrip", "true").collectAsState("true").value == "true"
    val glow = remember { prefs.string("music.tintBackdrop", "true") }.collectAsState("true").value == "true"
    var confirmUnlink by remember { mutableStateOf(false) }
    val sourceRow = remember { FocusRequester() }
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) scope.launch { prefs.setString("music.reactive", "true") }
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val at = SOURCES.indexOfFirst { it.first == source }.coerceAtLeast(0)
        ChoiceRow("Source", SOURCES[at].second, { Music.setSource(SOURCES[(at + 1) % SOURCES.size].first) }, Modifier.focusRequester(sourceRow),
            description = when (source) {
                MusicSource.Off -> "No music card or glow."
                MusicSource.Spotify -> "Needs Spotify Premium, linked from a computer."
                MusicSource.Device -> "YouTube, the Spotify app, Stremio and others. No account needed."
            })
        when (source) {
            MusicSource.Device -> when {
                access -> Note("Can see what is playing. Notifications are not read.")
                noScreen -> Note("To show music from any app, this TV needs a one-time setting from a computer (see the setup guide in the README).")
                else -> ActionRow(
                    "Allow access to see what's playing", { noScreen = !openNotificationAccess(context) }, // some TV builds ship without this screen
                    description = "Only what is playing and the play, pause, next and previous keys.",
                )
            }
            MusicSource.Spotify -> {
                GroupLabel("Advanced")
                when (val l = link) {
                    Link.NotLinked -> Note("Spotify is not linked. Link it from a computer; the steps are in the setup guide in the README.")
                    else -> ActionRow(
                        "Spotify", { confirmUnlink = true },
                        value = if (l is Link.Error) "Linked, but: ${l.message}" else "Linked" + (account?.let { " as $it" } ?: ""),
                        description = np?.deviceName?.let { "Last device: $it. OK to unlink." } ?: "OK to unlink.", chevron = false,
                    )
                }
            }
            MusicSource.Off -> {}
        }
        if (source != MusicSource.Off) {
            ToggleRow("Sound-reactive visuals", reactive, {
                val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                when {
                    reactive -> scope.launch { prefs.setString("music.reactive", "false") }
                    granted -> scope.launch { prefs.setString("music.reactive", "true") }
                    else -> permission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }, description = "Android calls this the microphone permission. No audio is recorded.")
            if (denied && !reactive) Note("Permission denied")
            if (reactive && fallback) Note("Sound data unavailable on this device, using tempo instead")
            SwitchRow("music.tintBackdrop", "Album-colour glow", "A glow along the bottom of Home that moves with the music.")
            if (glow) PrefChoice("Glow sensitivity", "music.glowSensitivity", GLOW_SENSITIVITY, default = 1)
            SwitchRow("music.channel", "Music channel", "Show the wallpaper channel above the rows while music plays")
            if (stripOn) SwitchRow("music.showWidget", "Music card", "The now-playing card in the top bar.") // the card only exists inside the live strip
        }
    }

    if (confirmUnlink) {
        ConfirmDialog(
            "Unlink Spotify from this device?",
            onYes = { // the Unlink row changes, and the dialog hands focus back late
                scope.launch { Spotify.unlink(); delay(350); awaitFrame(); runCatching { sourceRow.requestFocus() } }
            },
            onDismiss = { confirmUnlink = false },
        )
    }
}
