package com.crushlauncher.apps

import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.CrushButton

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import com.crushlauncher.ui.theme.CrushSpace
import kotlinx.coroutines.delay
import kotlinx.coroutines.android.awaitFrame
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.data.AppRow
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
private fun SmallButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    CrushButton(onClick, modifier) { Text(text, fontSize = CrushType.Label) }
}

/** [allApps] must include hidden apps. Shown inside the settings pane, so no scaffold. */
@Composable
fun ManageAppsSettings(allApps: List<AppEntry>) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val hidden by prefs.hidden.collectAsState(emptySet())
    val rows by prefs.appRows.collectAsState(emptyList())
    val favorites by prefs.favorites.collectAsState(emptyList())
    var renaming by remember { mutableStateOf<AppRow?>(null) }
    var deleting by remember { mutableStateOf<AppRow?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var rescue by remember { mutableIntStateOf(0) } // index of the row whose slot a deleted row leaves
    val neighbour = remember { FocusRequester() }

    // Edits re-read stored rows so quick repeated presses never use a stale snapshot.
    fun editRows(f: (List<AppRow>) -> List<AppRow>) {
        scope.launch { prefs.setAppRows(f(prefs.appRows.first())) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Hidden apps", fontSize = CrushType.Body)
        val hiddenApps = allApps.filter { it.packageName in hidden }
        if (hiddenApps.isEmpty()) Text("No hidden apps", fontSize = CrushType.Label)
        hiddenApps.forEach { app ->
            Line(app.label) {
                SmallButton("Unhide") { scope.launch { prefs.setHidden(prefs.hidden.first() - app.packageName) } }
            }
        }

        Text("Custom rows", fontSize = CrushType.Body, modifier = Modifier.padding(top = CrushSpace.M))
        if (rows.isEmpty()) Text("No custom rows. Use \"Add to row\" in an app's menu.", fontSize = CrushType.Label)
        rows.forEachIndexed { i, row ->
            Line("${row.name} (${row.packages.size})") {
                SmallButton("Rename", if (i == rescue.coerceAtMost(rows.lastIndex)) Modifier.focusRequester(neighbour) else Modifier) { renaming = row }
                SmallButton("Delete") { deleting = row }
                SmallButton("Up") { editRows { moveRow(it, row.id, -1) } }
                SmallButton("Down") { editRows { moveRow(it, row.id, 1) } }
            }
        }

        Text("Favorites", fontSize = CrushType.Body, modifier = Modifier.padding(top = CrushSpace.M))
        Line("${favorites.size} favorites") {
            SmallButton("Clear favorites", if (rows.isEmpty()) Modifier.focusRequester(neighbour) else Modifier) { clearing = true }
        }
    }

    renaming?.let { row ->
        NameDialog("Rename row", row.name, { name -> editRows { renameRow(it, row.id, name) } }, { renaming = null })
    }
    deleting?.let { row ->
        ConfirmDialog("Delete row \"${row.name}\"?", {
            rescue = rows.indexOf(row)
            editRows { deleteRow(it, row.id) }
            scope.launch { // the dialog's window hands focus back late; then take the row that slid into this slot
                delay(350); awaitFrame()
                runCatching { neighbour.requestFocus() }
            }
        }, { deleting = null })
    }
    if (clearing) {
        ConfirmDialog("Clear all favorites?", { scope.launch { prefs.setFavorites(emptyList()) } }, { clearing = false })
    }
}

@Composable
private fun Line(label: String, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = CrushType.Body, modifier = Modifier.weight(1f), maxLines = 1)
        actions()
    }
}
