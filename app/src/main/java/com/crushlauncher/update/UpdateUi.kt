package com.crushlauncher.update

import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.CrushButton

import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushSwitch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import com.crushlauncher.BuildConfig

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

    Column {
        Text("Updates", fontSize = CrushType.Heading)
        Spacer(Modifier.height(8.dp))
        Text("Installed version ${BuildConfig.VERSION_NAME}", fontSize = CrushType.Body)
        Spacer(Modifier.height(4.dp))
        Text(describe(state), fontSize = CrushType.Body)
        (state as? UpdateState.Available)?.takeIf { it.notes.isNotBlank() }?.let {
            Spacer(Modifier.height(8.dp))
            Text(it.notes, fontSize = CrushType.Label, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(12.dp))
        CrushButton(onClick = { Updater.check(force = true) }, enabled = !busy) {
            Text("Check for updates", fontSize = CrushType.Body)
        }
        val pending = state is UpdateState.Available || state is UpdateState.Ready
        if (pending) {
            Spacer(Modifier.height(8.dp))
            CrushButton(onClick = { Updater.downloadAndInstall(context) }, enabled = !busy && canInstall) {
                Text(if (state is UpdateState.Ready) "Install" else "Download and install", fontSize = CrushType.Body)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CrushSwitch(checked = auto, onCheckedChange = { v -> scope.launch { prefs.setString(Updater.PREF_AUTO, v.toString()) } })
            Column {
                Text("Automatic updates", fontSize = CrushType.Body)
                Text("Downloads by itself; Android asks you to confirm the install", fontSize = CrushType.Label, color = CrushColors.TextDim)
            }
        }
        if (!canInstall) {
            Spacer(Modifier.height(8.dp))
            if (pending) Text("Allow installs first, then download.", fontSize = CrushType.Label)
            CrushButton(onClick = { Updater.openInstallSettings(context) }) { Text("Allow installs", fontSize = CrushType.Body) }
        }
    }
}

/** Renders nothing unless an update is available. */
@Composable
fun UpdateBadge(onClick: () -> Unit) {
    val state by Updater.state.collectAsState()
    if (state !is UpdateState.Available && state !is UpdateState.Ready) return
    CrushButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
        Text("Update available", fontSize = CrushType.Label)
    }
}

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
