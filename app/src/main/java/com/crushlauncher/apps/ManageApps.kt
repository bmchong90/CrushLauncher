package com.crushlauncher.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.crushlauncher.data.AppRow
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
private fun SmallButton(text: String, onClick: () -> Unit) {
    Button(onClick) { Text(text, fontSize = 14.sp) }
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

    // Edits re-read stored rows so quick repeated presses never use a stale snapshot.
    fun editRows(f: (List<AppRow>) -> List<AppRow>) {
        scope.launch { prefs.setAppRows(f(prefs.appRows.first())) }
    }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Hidden apps", fontSize = 20.sp)
        val hiddenApps = allApps.filter { it.packageName in hidden }
        if (hiddenApps.isEmpty()) Text("No hidden apps", fontSize = 14.sp)
        hiddenApps.forEach { app ->
            Line(app.label) {
                SmallButton("Unhide") { scope.launch { prefs.setHidden(prefs.hidden.first() - app.packageName) } }
            }
        }

        Text("Custom rows", fontSize = 20.sp, modifier = Modifier.padding(top = 16.dp))
        if (rows.isEmpty()) Text("No custom rows. Use \"Add to row\" in an app's menu.", fontSize = 14.sp)
        rows.forEach { row ->
            Line("${row.name} (${row.packages.size})") {
                SmallButton("Rename") { renaming = row }
                SmallButton("Delete") { deleting = row }
                SmallButton("Up") { editRows { moveRow(it, row.id, -1) } }
                SmallButton("Down") { editRows { moveRow(it, row.id, 1) } }
            }
        }

        Text("Favorites", fontSize = 20.sp, modifier = Modifier.padding(top = 16.dp))
        Line("${favorites.size} favorites") { SmallButton("Clear favorites") { clearing = true } }
    }

    renaming?.let { row ->
        NameDialog("Rename row", row.name, { name -> editRows { renameRow(it, row.id, name) } }, { renaming = null })
    }
    deleting?.let { row ->
        ConfirmDialog("Delete row \"${row.name}\"?", { editRows { deleteRow(it, row.id) } }, { deleting = null })
    }
    if (clearing) {
        ConfirmDialog("Clear all favorites?", { scope.launch { prefs.setFavorites(emptyList()) } }, { clearing = false })
    }
}

@Composable
private fun Line(label: String, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1)
        actions()
    }
}
