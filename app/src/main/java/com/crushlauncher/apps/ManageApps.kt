package com.crushlauncher.apps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.crushlauncher.data.AppRow
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.settings.ActionRow
import com.crushlauncher.ui.settings.rememberPrefs
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.ui.settings.ReorderList
import com.crushlauncher.ui.settings.Screen
import com.crushlauncher.ui.settings.SubNav
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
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

/** Settings sub-screen: custom app rows, reorderable; hold OK to rename or delete one. */
@Composable
internal fun CustomRowsScreen(nav: SubNav) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val rows by prefs.appRows.collectAsState(emptyList())
    var renaming by remember { mutableStateOf<AppRow?>(null) }
    var deleting by remember { mutableStateOf<AppRow?>(null) }

    nav.Screen("Custom rows") {
        if (rows.isEmpty()) Note("No custom rows. Use \"Add to row\" in an app's menu.")
        ReorderList(
            rows, { it.id }, { it.name }, { scope.launch { prefs.setAppRows(it) } },
            detail = { "${it.packages.size}" },
            menu = { row -> listOf("Rename" to { renaming = row }, "Delete" to { deleting = row }) },
            fallback = nav.back,
        )
        if (rows.isNotEmpty()) Note("OK picks a row up to move it. Hold OK to rename or delete it.")
    }

    // Edits re-read the stored rows so quick repeated edits never use a stale snapshot.
    renaming?.let { row ->
        NameDialog("Rename row", row.name, { name -> scope.launch { prefs.setAppRows(renameRow(prefs.appRows.first(), row.id, name)) } }, { renaming = null })
    }
    deleting?.let { row ->
        ConfirmDialog("Delete row \"${row.name}\"?", {
            scope.launch {
                prefs.setAppRows(deleteRow(prefs.appRows.first(), row.id))
                delay(350); awaitFrame() // the dialog's window hands focus back late
                runCatching { nav.back.requestFocus() }
            }
        }, { deleting = null })
    }
}
