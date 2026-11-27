package com.crushlauncher.content.tvprovider

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Asks for READ_TV_LISTINGS once, ever. Place once near the root. */
@Composable
fun TvListingsPermission(onGranted: () -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) onGranted() }
    LaunchedEffect(Unit) {
        if (hasTvListings(context) || prefs.string(KEY_ASKED, "").first().isNotEmpty()) return@LaunchedEffect
        prefs.setString(KEY_ASKED, "1")
        runCatching { launcher.launch(READ_TV_LISTINGS) }
    }
}

/** What the Rows settings need from the TV provider: access state, the channels, who publishes them and the switches. */
internal class TvInfo(
    val granted: Boolean,
    val settings: ChannelPrefs,
    val channels: List<TvChannel>, // every channel, in Home order
    val labels: Map<String, String>, // one entry per publishing app
    val request: () -> Unit,
)

@Composable
internal fun rememberTvInfo(): TvInfo {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val settings by remember { settingsFlow(prefs) }.collectAsState(ChannelPrefs())
    var granted by remember { mutableStateOf(hasTvListings(context)) }
    var channels by remember { mutableStateOf(emptyList<TvChannel>()) }
    var clickedAt by remember { mutableStateOf(0L) }
    var labels by remember { mutableStateOf(emptyMap<String, String>()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        // The system skips the prompt silently once denied twice: fall back to app details.
        if (!it && System.currentTimeMillis() - clickedAt < 600) openDetails(context)
    }
    // Re-check on resume: the user may have granted it from the system settings page.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasTvListings(context) }
    val order = settings.order
    LaunchedEffect(granted) {
        withContext(Dispatchers.IO) {
            val read = readChannels(context)
            labels = appLabels(context, readPublishers(context, read))
            channels = read
        }
    }
    return TvInfo(granted, settings, sortChannels(channels, labels, order), labels) {
        clickedAt = System.currentTimeMillis()
        runCatching { launcher.launch(READ_TV_LISTINGS) }.onFailure { openDetails(context) }
    }
}

private fun openDetails(context: android.content.Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
