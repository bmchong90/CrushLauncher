package com.crushlauncher.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Button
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
        Text("Updates", fontSize = 24.sp)
        Spacer(Modifier.height(8.dp))
        Text("Installed version ${BuildConfig.VERSION_NAME}", fontSize = 16.sp)
        Spacer(Modifier.height(4.dp))
        Text(describe(state), fontSize = 16.sp)
        (state as? UpdateState.Available)?.takeIf { it.notes.isNotBlank() }?.let {
            Spacer(Modifier.height(8.dp))
            Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                Text(it.notes, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = { scope.launch { Updater.check(context, force = true) } }, enabled = !busy) {
            Text("Check for updates", fontSize = 16.sp)
        }
        if (state is UpdateState.Available) {
            Spacer(Modifier.height(8.dp))
            Button(onClick = { scope.launch { Updater.downloadAndInstall(context) } }, enabled = !busy) {
                Text("Download and install", fontSize = 16.sp)
            }
        }
        if (!canInstall) {
            Spacer(Modifier.height(8.dp))
            Button(onClick = { Updater.openInstallSettings(context) }) { Text("Allow installs", fontSize = 16.sp) }
        }
    }
}

/** Renders nothing unless an update is available. */
@Composable
fun UpdateBadge(onClick: () -> Unit) {
    val state by Updater.state.collectAsState()
    if (state !is UpdateState.Available) return
    Button(onClick = onClick, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
        Text("Update available", fontSize = 14.sp)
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
