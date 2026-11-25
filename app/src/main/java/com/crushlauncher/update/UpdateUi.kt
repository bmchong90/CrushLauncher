package com.crushlauncher.update

import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.CrushButton

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import com.crushlauncher.BuildConfig
import kotlinx.coroutines.launch

@Composable
fun UpdateSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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
        CrushButton(onClick = { scope.launch { Updater.check(context, force = true) } }, enabled = !busy) {
            Text("Check for updates", fontSize = CrushType.Body)
        }
        if (state is UpdateState.Available) {
            Spacer(Modifier.height(8.dp))
            CrushButton(onClick = { scope.launch { Updater.downloadAndInstall(context) } }, enabled = !busy && canInstall) {
                Text("Download and install", fontSize = CrushType.Body)
            }
        }
        if (!canInstall) {
            Spacer(Modifier.height(8.dp))
            if (state is UpdateState.Available) Text("Allow installs first, then download.", fontSize = CrushType.Label)
            CrushButton(onClick = { Updater.openInstallSettings(context) }) { Text("Allow installs", fontSize = CrushType.Body) }
        }
    }
}

/** Renders nothing unless an update is available. */
@Composable
fun UpdateBadge(onClick: () -> Unit) {
    val state by Updater.state.collectAsState()
    if (state !is UpdateState.Available) return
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
    UpdateState.Installing -> "Installing... confirm on screen if asked"
    is UpdateState.Failed -> s.message
}
