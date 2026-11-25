package com.crushlauncher.content.tvprovider

import com.crushlauncher.ui.settings.SwitchRow
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushListItem
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushSwitch

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.Text
import com.crushlauncher.apps.moveItem
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

@Composable
fun ContentRowSettings() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val settings by remember { settingsFlow(prefs) }.collectAsState(ChannelPrefs())
    var granted by remember { mutableStateOf(hasTvListings(context)) }
    var channels by remember { mutableStateOf(emptyList<TvChannel>()) }
    var clickedAt by remember { mutableStateOf(0L) }
    var labels by remember { mutableStateOf(emptyMap<String, String>()) } // one entry per publishing app
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        // The system skips the prompt silently once denied twice: fall back to app details.
        if (!it && System.currentTimeMillis() - clickedAt < 600) openDetails(context)
    }

    // Re-check on resume: the user may have granted it from the system settings page.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasTvListings(context) }
    LaunchedEffect(granted) {
        withContext(Dispatchers.IO) {
            channels = readChannels(context)
            labels = appLabels(context, readPublishers(context, channels))
        }
    }

    val all = sortChannels(channels, labels, settings.order)
    val shown = all.filter { it.pkg !in settings.disabledApps }
    fun move(id: Long, delta: Int) { // rows of switched-off apps keep their place at the end, so every press moves visibly
        scope.launch { saveOrder(prefs, moveItem(shown.map { it.id }, id, delta) + (all - shown.toSet()).map { it.id }) }
    }
    val perApp = all.groupBy { it.pkg }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
        Text("Content rows on Home", fontSize = CrushType.Heading)
        if (!granted) {
            Text("Allow access to show Continue watching and app recommendations.", fontSize = CrushType.Label)
            CrushButton(onClick = {
                clickedAt = System.currentTimeMillis()
                runCatching { launcher.launch(READ_TV_LISTINGS) }.onFailure { openDetails(context) }
            }) { Text("Grant access") }
        } else if (labels.isEmpty()) {
            Text("No apps publish rows yet. They appear here once you use them.", fontSize = CrushType.Label)
        }
        if (granted) {
            SwitchRow(KEY_WATCH_NEXT, "Continue watching", "One row with what you started in any app.")
        }
        if (labels.isNotEmpty()) {
            Text("Apps", fontSize = CrushType.Heading, modifier = Modifier.padding(top = CrushSpace.M))
            Text("Off hides everything from that app.", fontSize = CrushType.Label, color = CrushColors.TextDim)
        }
        labels.entries.sortedBy { it.value.lowercase() }.forEach { (pkg, label) ->
            val on = pkg !in settings.disabledApps
            CrushListItem(
                selected = false,
                onClick = { scope.launch { saveAppEnabled(prefs, pkg, !on) } },
                headlineContent = { Text(label, fontSize = CrushType.Body) },
                trailingContent = { CrushSwitch(checked = on, onCheckedChange = null) },
            )
        }
        if (shown.isNotEmpty()) {
            Text("Rows and order", fontSize = CrushType.Heading, modifier = Modifier.padding(top = CrushSpace.M))
        }
        if (settings.hiddenItems.isNotEmpty()) CrushButton(onClick = {
            focus.moveFocus(FocusDirection.Down) // this button is about to vanish
            scope.launch { prefs.setString(KEY_HIDDEN, "[]") }
        }) {
            Text("Show hidden items again (${settings.hiddenItems.size})", fontSize = CrushType.Label)
        }
        shown.forEach { ch -> key(ch.id) {
            val on = isChannelEnabled(ch, perApp[ch.pkg]?.size ?: 1, settings)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CrushSwitch(checked = on, onCheckedChange = { scope.launch { saveChannelOverride(prefs, ch.id, it) } })
                Text("${labels[ch.pkg] ?: ch.pkg} · ${ch.name}", fontSize = CrushType.Body, modifier = Modifier.weight(1f).padding(end = 8.dp))
                CrushButton(onClick = { move(ch.id, -1) }) { Text("Up", fontSize = CrushType.Label) }
                CrushButton(onClick = { move(ch.id, 1) }) { Text("Down", fontSize = CrushType.Label) }
            }
        } }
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
