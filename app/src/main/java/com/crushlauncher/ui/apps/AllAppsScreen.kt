package com.crushlauncher.ui.apps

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.AppMenu
import com.crushlauncher.apps.AppTile
import com.crushlauncher.ui.theme.CrushDims
import kotlinx.coroutines.android.awaitFrame

@Composable
fun AllAppsScreen(apps: List<AppEntry>, onLaunch: (AppEntry) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var menu by remember { mutableStateOf<AppEntry?>(null) }
    var hasFocus by remember { mutableStateOf(false) }
    var lastIdx by remember { mutableIntStateOf(0) }
    val rescue = remember { FocusRequester() }
    // Initial focus, and again when the focused app disappears (hidden, uninstalled): land on its neighbour.
    LaunchedEffect(apps.isNotEmpty(), hasFocus, menu) {
        if (apps.isEmpty() || hasFocus || menu != null) return@LaunchedEffect
        awaitFrame()
        awaitFrame()
        runCatching { rescue.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = CrushDims.ScreenPadding, vertical = 24.dp)
            .onFocusChanged { hasFocus = it.hasFocus },
    ) {
        Text("All apps", fontSize = 28.sp, modifier = Modifier.padding(bottom = 8.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(CrushDims.TileWidth + 16.dp),
            contentPadding = PaddingValues(vertical = 16.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(apps, key = { _, a -> a.packageName }) { i, app ->
                AppTile(
                    app = app,
                    onClick = { onLaunch(app) },
                    onLongClick = { menu = app },
                    onFocused = { lastIdx = i },
                    modifier = if (i == lastIdx.coerceAtMost(apps.lastIndex)) Modifier.focusRequester(rescue) else Modifier,
                )
            }
        }
    }
    menu?.let { AppMenu(it) { menu = null } }
}
