package com.crushlauncher.content.tvprovider

import com.crushlauncher.ui.settings.ActionRow
import com.crushlauncher.ui.settings.GroupLabel
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.ui.settings.ReorderList
import com.crushlauncher.ui.settings.Screen
import com.crushlauncher.ui.settings.SubNav
import com.crushlauncher.ui.settings.SwitchRow
import com.crushlauncher.ui.settings.ToggleRow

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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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

/** Settings sub-screen: what feeds the content rows on Home (per-app switches) and the rows themselves (reorderable). */
@Composable
internal fun ContentRowsScreen(nav: SubNav) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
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
    val perApp = all.groupBy { it.pkg }
    nav.Screen("Content rows") {
        if (!granted) {
            Note("Allow access to show Continue watching and app recommendations.")
            ActionRow("Allow access", {
                clickedAt = System.currentTimeMillis()
                runCatching { launcher.launch(READ_TV_LISTINGS) }.onFailure { openDetails(context) }
            })
        } else {
            SwitchRow(KEY_WATCH_NEXT, "Continue watching", "One row with what you started in any app.")
            if (labels.isEmpty()) Note("No apps publish rows yet. They appear here once you use them.")
        }
        if (labels.isNotEmpty()) {
            GroupLabel("Sources")
            labels.entries.sortedBy { it.value.lowercase() }.forEach { (pkg, label) ->
                val on = pkg !in settings.disabledApps
                ToggleRow(label, on, { scope.launch { saveAppEnabled(prefs, pkg, it) } })
            }
        }
        if (shown.isNotEmpty()) {
            GroupLabel("Rows")
            // Rows of switched-off apps keep their place at the end, so every move is visible.
            ReorderList(
                shown, { it.id }, { "${labels[it.pkg] ?: it.pkg} · ${it.name}" },
                { moved -> scope.launch { saveOrder(prefs, moved.map { it.id } + (all - shown.toSet()).map { it.id }) } },
                detail = { if (isChannelEnabled(it, perApp[it.pkg]?.size ?: 1, settings)) null else "Off" },
                menu = { ch ->
                    val on = isChannelEnabled(ch, perApp[ch.pkg]?.size ?: 1, settings)
                    listOf((if (on) "Turn off" else "Turn on") to { scope.launch { saveChannelOverride(prefs, ch.id, !on) }; Unit })
                },
                fallback = nav.back,
            )
            Note("OK picks a row up to move it. Hold OK to turn it off or on.")
        }
        if (settings.hiddenItems.isNotEmpty()) {
            ActionRow("Show hidden items again", { runCatching { nav.back.requestFocus() }; scope.launch { prefs.setString(KEY_HIDDEN, "[]") } }, value = "${settings.hiddenItems.size}", chevron = false)
        }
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
