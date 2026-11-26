package com.crushlauncher.ui.apps

import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushColors
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.AppMenu
import com.crushlauncher.apps.AppTile
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.LocalSizes
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun AllAppsScreen(apps: List<AppEntry>, onLaunch: (AppEntry) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val favorites by remember { Prefs(context).favorites }.collectAsState(emptyList())
    var menu by remember { mutableStateOf<AppEntry?>(null) }
    var lastKey by remember { mutableStateOf<String?>(null) }
    var rescueIdx by remember { mutableIntStateOf(0) }
    var rescuing by remember { mutableStateOf(false) }
    val rescue = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    // Detected while composing: by the time effects run, Compose has already parked focus on another tile.
    val prevApps = remember { arrayOf(apps) }
    val lostAt = lastKey?.takeIf { k -> apps.none { it.packageName == k } }
        ?.let { k -> prevApps[0].indexOfFirst { it.packageName == k } }?.takeIf { it >= 0 }
    SideEffect {
        prevApps[0] = apps
        if (lostAt != null) scope.launch {
            lastKey = null
            snapshotFlow { menu != null }.first { !it }
            delay(300) // the window regains focus after the menu closes, and Compose then picks its own fallback
            rescueIdx = lostAt
            rescuing = true
            awaitFrame() // let the grid adopt the new data before the requester is attached
            awaitFrame()
            runCatching { rescue.requestFocus() } // the neighbour that slid into the slot
            rescuing = false
        }
    }
    LaunchedEffect(apps.isNotEmpty()) { // initial focus
        if (apps.isEmpty()) return@LaunchedEffect
        awaitFrame()
        runCatching { rescue.requestFocus() }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = CrushDims.ScreenPadding, vertical = 24.dp)) {
        Text("All apps", fontSize = CrushType.Title, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.padding(bottom = CrushSpace.Xs))
        Text("Hold OK on an app for options", fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, modifier = Modifier.padding(bottom = CrushSpace.S))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(LocalSizes.current.card + 16.dp),
            contentPadding = PaddingValues(vertical = 16.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(apps, key = { _, a -> a.packageName }) { i, app ->
                AppTile(
                    app = app,
                    onClick = { onLaunch(app) },
                    onLongClick = { menu = app },
                    onFocused = { lastKey = app.packageName },
                    favorite = app.packageName in favorites,
                    modifier = if (i == (if (rescuing) rescueIdx else 0).coerceAtMost(apps.lastIndex)) Modifier.focusRequester(rescue) else Modifier,
                )
            }
        }
    }
    menu?.let { AppMenu(it) { menu = null } }
}
