package com.crushlauncher.apps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import com.crushlauncher.ui.settings.ActionRow
import com.crushlauncher.ui.settings.rememberPrefs
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.ui.settings.Screen
import com.crushlauncher.ui.settings.SubNav
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Settings sub-screen. [allApps] must include hidden apps. OK on an app shows it on Home again. */
@Composable
internal fun HiddenAppsScreen(nav: SubNav, allApps: List<AppEntry>) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val hidden by prefs.hidden.collectAsState(emptySet())
    val apps = allApps.filter { it.packageName in hidden }
    nav.Screen("Hidden apps") {
        if (apps.isEmpty()) Note("No hidden apps")
        apps.forEach { app ->
            ActionRow(app.label, {
                runCatching { nav.back.requestFocus() } // this row is about to vanish
                scope.launch { prefs.setHidden(prefs.hidden.first() - app.packageName) }
            }, value = "Show", chevron = false)
        }
    }
}
