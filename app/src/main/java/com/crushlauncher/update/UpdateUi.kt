package com.crushlauncher.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import com.crushlauncher.BuildConfig
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.settings.ActionRow
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.ui.settings.ToggleRow
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushType
import kotlinx.coroutines.launch

@Composable
fun UpdateSettings() {
    val context = LocalContext.current
    val state by Updater.state.collectAsState()

    // Re-read the install permission when coming back from system settings.
    var canInstall by remember { mutableStateOf(Updater.canInstall(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) canInstall = Updater.canInstall(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val auto = prefs.string(Updater.PREF_AUTO, "false").collectAsState("false").value == "true"
    val busy = state is UpdateState.Checking || state is UpdateState.Downloading || state is UpdateState.Installing
    val s = state

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Note("Installed version ${BuildConfig.VERSION_NAME}")
        Note(describe(s))
        // One primary row: the next step that is needed.
        when {
            (s is UpdateState.Available || s is UpdateState.Ready) && !canInstall ->
                ActionRow("Allow installs", { Updater.openInstallSettings(context) }, description = "Android asks once to let this app install updates.")
            s is UpdateState.Available -> ActionRow("Update to ${s.version}", { Updater.downloadAndInstall(context) }, enabled = !busy, chevron = false)
            s is UpdateState.Ready -> ActionRow("Install", { Updater.downloadAndInstall(context) }, enabled = !busy, chevron = false)
        }
        (s as? UpdateState.Available)?.notes?.let(::plainNotes)?.takeIf { it.isNotBlank() }?.let {
            Text(it, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 8, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
        ActionRow("Check for updates", { Updater.check(force = true) }, enabled = !busy, chevron = false)
        ToggleRow("Automatic updates", auto, { scope.launch { prefs.setString(Updater.PREF_AUTO, it.toString()) } },
            description = "Downloads by itself; Android asks you to confirm the install.")
    }
}

/** Release notes arrive as markdown: keep the words, drop the markup and the links. */
internal fun plainNotes(md: String): String = md.lines()
    .map { l ->
        val line = l.trim()
            .replace(Regex("^#+\\s*"), "")
            .replace(Regex("^[-*]\\s+"), "• ")
            .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1")
        val bare = line.replace(Regex("https?://\\S+"), "").replace(Regex("\\*{1,3}|`|__"), "").trim()
        if (bare != line.replace(Regex("\\*{1,3}|`|__"), "").trim() && bare.endsWith(":")) "" else bare // "Full Changelog: <url>" says nothing without the url
    }
    .filter { it.isNotEmpty() && it != "•" }
    .joinToString("\n")

private fun describe(s: UpdateState): String = when (s) {
    UpdateState.Idle -> "Not checked yet"
    UpdateState.Checking -> "Checking..."
    UpdateState.UpToDate -> "You are up to date"
    is UpdateState.Available -> "Version ${s.version} is available" +
        if (s.sizeBytes > 0) " (${s.sizeBytes / 1_048_576} MB)" else ""
    is UpdateState.Downloading -> "Downloading ${(s.progress * 100).toInt()}%"
    is UpdateState.Ready -> "Version ${s.version} is ready to install"
    UpdateState.Installing -> "Installing... confirm on screen if asked"
    is UpdateState.Failed -> s.message
}
