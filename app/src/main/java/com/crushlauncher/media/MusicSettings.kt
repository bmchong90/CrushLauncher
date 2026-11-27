package com.crushlauncher.media

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.data.Prefs
import com.crushlauncher.media.viz.DIM_CHOICES
import com.crushlauncher.media.viz.K_DIM
import com.crushlauncher.media.viz.Visualizers
import com.crushlauncher.ui.settings.ActionRow
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.ui.settings.PrefChoice
import com.crushlauncher.ui.settings.PrefSegmented
import com.crushlauncher.ui.settings.SegmentedRow
import com.crushlauncher.ui.settings.SettingsGroup
import com.crushlauncher.ui.settings.SwitchRow
import com.crushlauncher.ui.settings.ToggleRow
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Same key as K_VIZ, which is private in ui/home/MusicChannel.kt: the chosen wallpaper id.
private const val K_VIZ = "music.channel.viz"

internal fun hasListenerAccess(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

/** Opens Android's notification access screen; false when this TV build has none. */
internal fun openNotificationAccess(context: Context): Boolean = try {
    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
}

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

    val music = remember { prefs.string("music.channel", "true") }.collectAsState("true").value == "true"
    val sources = listOf(MusicSource.Device, MusicSource.Spotify, MusicSource.Off) // Off last: LEFT/RIGHT between the others never lands on it
    val wallpapers = remember { Visualizers.all.map { it.name to it.id } }

    SettingsGroup(null) {
        SegmentedRow("Source", listOf("Any app", "Spotify", "Off"), sources.indexOf(source), { Music.setSource(sources[it]) }, Modifier.focusRequester(sourceRow),
            description = when (source) {
                MusicSource.Off -> "No music card or glow."
                MusicSource.Spotify -> "Needs Premium, linked from a computer."
                MusicSource.Device -> "YouTube, Spotify, Stremio and others. No account."
            })
        when (source) {
            MusicSource.Device -> when {
                access -> Note("Can see what's playing")
                noScreen -> Note("This TV needs a one-time setting from a computer. See the setup guide in the README.")
                else -> ActionRow(
                    "Allow access to see what's playing", { noScreen = !openNotificationAccess(context) }, // some TV builds ship without this screen
                    description = "Only what is playing and the play, pause, next and previous keys.",
                )
            }
            MusicSource.Spotify -> when (val l = link) {
                Link.NotLinked -> Note("Spotify is not linked. Link it from a computer; see the setup guide in the README.")
                else -> ActionRow(
                    "Spotify", { confirmUnlink = true },
                    value = if (l is Link.Error) "Linked, but: ${l.message}" else "Linked" + (account?.let { " as $it" } ?: ""),
                    description = np?.deviceName?.let { "Last device: $it. OK to unlink." } ?: "OK to unlink.", chevron = false,
                )
            }
            MusicSource.Off -> {}
        }
    }

    if (source != MusicSource.Off) {
        SettingsGroup("On Home") {
            SwitchRow("music.channel", "Music wallpaper", "A video or visual wallpaper above the rows while music plays.")
            if (music) {
                PrefChoice("Wallpaper", K_VIZ, wallpapers) // default 0 = first, same as the channel default "magazine"
                PrefSegmented("Dim", K_DIM, DIM_CHOICES.map { (if (it.first == "Medium") "Med" else it.first) to it.second }, "low")
            }
            SwitchRow("music.tintBackdrop", "Bottom glow", "A soft glow along the bottom of Home that moves with the music.")
            if (glow) PrefChoice("Glow strength", "music.glowSensitivity", GLOW_SENSITIVITY, default = 1)
            SwitchRow("music.showWidget", "Music card", "The now-playing card in the top bar.")
            if (!stripOn) Note("Turn on Widgets in Home \u203a Top bar to see it.")
        }
        SettingsGroup("Sound") {
            ToggleRow("Sound-reactive visuals", reactive, {
                val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                when {
                    reactive -> scope.launch { prefs.setString("music.reactive", "false") }
                    granted -> scope.launch { prefs.setString("music.reactive", "true") }
                    else -> permission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }, description = "Uses the microphone permission only to read the sound playing on the TV. Nothing is recorded.")
            if (denied && !reactive) Note("Permission denied")
            if (reactive && fallback) Note("Sound data unavailable on this device, using tempo instead")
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
