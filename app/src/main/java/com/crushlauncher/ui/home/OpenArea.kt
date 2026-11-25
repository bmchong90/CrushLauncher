package com.crushlauncher.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import com.crushlauncher.content.feed.DEFAULT_SOURCES_JSON
import com.crushlauncher.content.feed.FeedData
import com.crushlauncher.content.feed.FeedItem
import com.crushlauncher.content.feed.age
import com.crushlauncher.content.feed.parseSources
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.LocalSizes
import com.crushlauncher.ui.widgets.refreshWhileStarted
import kotlinx.coroutines.delay

private const val PAGE_MS = 20_000L

/**
 * Page [page] of [count] headlines, mixed across the sources: each source's newest first, taken in turn so no one
 * source fills a page, wrapping around at the end. Each page reads newest first.
 */
fun pickHeadlines(lists: List<List<FeedItem>>, page: Int, count: Int = 3): List<FeedItem> {
    val byNewest = lists.filter { it.isNotEmpty() }.map { l -> l.sortedByDescending { it.publishedAt } }.sortedByDescending { it.first().publishedAt }
    val pool = (0 until (byNewest.maxOfOrNull { it.size } ?: 0)).flatMap { n -> byNewest.mapNotNull { it.getOrNull(n) } }.distinctBy { it.url }
    if (pool.isEmpty()) return emptyList()
    return List(minOf(count, pool.size)) { pool[(page * count + it) % pool.size] }.sortedByDescending { it.publishedAt }
}

/** Text only, bottom left of the open area: no images, nothing at all while there is no data or the setting is Empty (which fetches nothing). */
@Composable
fun OpenArea(visible: () -> Boolean) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val on = prefs.string("home.openArea", "headlines").collectAsState("headlines").value != "empty"
    if (!on) return
    val raw = prefs.string("feed.sources", DEFAULT_SOURCES_JSON).collectAsState(null).value ?: return
    val sources = remember(raw) { parseSources(raw) }
    refreshWhileStarted(sources, 60_000L) { if (visible()) FeedData.refresh(sources) }
    val all by FeedData.items.collectAsState()
    var page by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { // paused while Home is stopped or the area is collapsed
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { delay(PAGE_MS); if (visible()) page++ }
        }
    }
    val shown = pickHeadlines(sources.mapNotNull { all[it.id] }, page)
    Box(Modifier.fillMaxSize()) {
        Crossfade(shown, Modifier.align(Alignment.BottomStart).fillMaxWidth(0.55f), animationSpec = tween(400, easing = CrushMotion.Ease), label = "headlines") { items ->
            Column(Modifier.padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.M), verticalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
                items.forEachIndexed { i, item ->
                    Column {
                        Text(item.title, fontSize = if (i == 0) LocalSizes.current.title else CrushType.Body, fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(age(item), fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
