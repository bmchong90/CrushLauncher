package com.crushlauncher.ui.home


import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.AppTile
import com.crushlauncher.content.ContentItem
import com.crushlauncher.content.ContentRow
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.widgets.LiveStrip
import kotlinx.coroutines.android.awaitFrame

private const val HERO_LARGE = 0.55f
private const val HERO_SMALL = 0.30f

/**
 * [resetSignal] is an addition to the brief's signature (trailing, defaulted): bump it to scroll to top and
 * refocus the first favorite (used for the HOME button).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(
    apps: List<AppEntry>,
    favorites: List<String>,
    rows: List<ContentRow>,
    onLaunch: (AppEntry) -> Unit,
    onOpenAllApps: () -> Unit,
    onOpenSettings: () -> Unit,
    onAppLongClick: (AppEntry) -> Unit = {},
    resetSignal: Int = 0,
) {
    val context = LocalContext.current
    val favApps = remember(apps, favorites) {
        val byPkg = apps.associateBy { it.packageName }
        favorites.mapNotNull { byPkg[it] }.ifEmpty { apps }
    }
    var inContent by remember { mutableStateOf(false) }
    var hero by remember { mutableStateOf<HeroState?>(null) }
    val listState = rememberLazyListState()
    val firstFavorite = remember { FocusRequester() }

    // Initial focus, and again whenever HOME is pressed.
    LaunchedEffect(favApps.isNotEmpty(), resetSignal) {
        if (favApps.isEmpty()) return@LaunchedEffect
        if (resetSignal > 0) listState.scrollToItem(0)
        awaitFrame()
        runCatching { firstFavorite.requestFocus() }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heroHeight by animateDpAsState(
            maxHeight * if (inContent) HERO_SMALL else HERO_LARGE,
            spring(stiffness = 300f),
            label = "heroHeight",
        )
        Column(Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = !inContent,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = CrushDims.ScreenPadding, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LiveStrip(Modifier.weight(1f))
                    Button(onClick = onOpenAllApps) { Text("All apps", fontSize = 14.sp) }
                    Spacer(Modifier.width(12.dp))
                    Button(onClick = onOpenSettings) { Text("Settings", fontSize = 14.sp) }
                }
            }
            Hero(hero, Modifier.fillMaxWidth().height(heroHeight))
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(CrushDims.RowGap),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                item(key = "favorites") {
                    RowTitle("Favorites")
                    LazyRow(
                        modifier = Modifier.focusRestorer(),
                        contentPadding = PaddingValues(horizontal = CrushDims.ScreenPadding, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(favApps, key = { it.packageName }) { app ->
                            AppTile(
                                app = app,
                                onClick = { onLaunch(app) },
                                onLongClick = { onAppLongClick(app) },
                                onFocused = {
                                    inContent = false
                                    hero = HeroState(title = app.label, appPackage = app.packageName)
                                },
                                modifier = if (app === favApps.first()) Modifier.focusRequester(firstFavorite) else Modifier,
                            )
                        }
                    }
                }
                items(rows, key = { it.id }) { row ->
                    RowTitle(row.title)
                    LazyRow(
                        modifier = Modifier.focusRestorer(),
                        contentPadding = PaddingValues(horizontal = CrushDims.ScreenPadding, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(row.items, key = { it.id }) { item ->
                            ContentCard(item) {
                                inContent = true
                                hero = HeroState(item.title, item.subtitle, item.description, item.backdropUrl ?: item.imageUrl)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowTitle(text: String) {
    Text(text, fontSize = 18.sp, modifier = Modifier.padding(start = CrushDims.ScreenPadding))
}

@Composable
private fun ContentCard(item: ContentItem, onFocused: () -> Unit) {
    val context = LocalContext.current
    // No art: a stable solid colour per item id.
    val placeholder = Color.hsv((item.id.hashCode().mod(360)).toFloat(), 0.45f, 0.4f)
    Card(
        onClick = { startIntent(context, item) },
        modifier = Modifier.width(CrushDims.TileWidth).aspectRatio(16f / 9f)
            .onFocusChanged { if (it.hasFocus) onFocused() },
        scale = CardDefaults.scale(focusedScale = 1.08f),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White))),
    ) {
        Box(Modifier.fillMaxSize().background(placeholder)) {
            item.imageUrl?.let {
                AsyncImage(it, item.title, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            }
            Text(
                item.title,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
            )
            item.progress?.let {
                Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth(it.coerceIn(0f, 1f)).height(4.dp)
                        .background(com.crushlauncher.ui.theme.CrushColors.Accent),
                )
            }
        }
    }
}

private fun startIntent(context: Context, item: ContentItem) {
    val intent = item.intent ?: return
    try {
        context.startActivity(intent)
    } catch (e: Exception) { // other apps' intents can be stale or non-exported
        android.util.Log.w("HomeScreen", "No activity for ${item.id}", e)
    }
}
