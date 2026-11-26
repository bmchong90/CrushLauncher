package com.crushlauncher.ui.home

import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.height
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.content.feed.DEFAULT_SOURCES_JSON
import com.crushlauncher.content.feed.FeedData
import com.crushlauncher.content.feed.FeedItem
import com.crushlauncher.content.feed.FeedSource
import com.crushlauncher.content.feed.Reader
import com.crushlauncher.content.feed.age
import com.crushlauncher.content.feed.parseSources
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.startFade
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.LocalSizes
import com.crushlauncher.ui.widgets.refreshWhileStarted
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ARTICLE_MS = 30_000L
private const val FADE_MS = 800
private const val MIN_IMAGE_PX = 600 // a smaller thumbnail would be blown up into mush
// The expanded live bar's bottom edge (LiveBar's BarTop + ExpandedH, both private there): the picture starts below it.
private val BarBottom = 118.dp

/** The last 30% of a mask going from opaque to nothing along a smoothstep: a long, soft end instead of a visible edge. Follow it with `1f to Transparent`. */
internal val SoftFade: Array<Pair<Float, Color>> = Array(5) { i ->
    val x = i / 5f
    (0.7f + 0.3f * x) to Color.Black.copy(alpha = 1f - x * x * (3f - 2f * x))
}

/**
 * Up to [count] articles mixed across the sources: only "rss" ones (social posts are not articles) unless there are
 * none; items with a summary first, then newest; each source's best taken in turn so no one source fills the pool.
 */
fun pickArticles(sources: List<FeedSource>, byId: Map<String, List<FeedItem>>, count: Int = 30): List<FeedItem> {
    fun lists(types: Set<String>) = sources.filter { it.type in types }.mapNotNull { byId[it.id] }.filter { it.isNotEmpty() }
    val chosen = lists(setOf("rss")).ifEmpty { lists(sources.map { it.type }.toSet()) }
    val ranked = chosen.map { l -> l.sortedWith(compareBy({ it.summary.isBlank() }, { -it.publishedAt })) }.sortedByDescending { it.first().publishedAt }
    return (0 until (ranked.maxOfOrNull { it.size } ?: 0)).flatMap { n -> ranked.mapNotNull { it.getOrNull(n) } }.distinctBy { it.url }
        .sortedBy { (if (it.summary.isBlank()) 2 else 0) + (if (it.imageUrl == null) 1 else 0) }.take(count) // stable: complete articles first, still mixed
}

/** BBC thumbnails come as .../standard/240/...; the same file exists at 800. */
fun hiResImage(url: String) =
    if (url.startsWith("https://ichef.bbci.co.uk/")) url.replace(Regex("/standard/\\d+/"), "/standard/800/") else url

/** The carousel's state, shared by the background image and the text. [at] follows the article's id, so a refresh that reorders the pool does not swap it. */
class Articles(val pool: List<FeedItem>, val at: Int, val focused: State<Boolean>, val reading: State<FeedItem?>, private val select: (String) -> Unit) {
    val item get() = pool.getOrNull(at)
    fun step(d: Int) = select(pool[(at + d + pool.size) % pool.size].id)
}

/** Null while the setting is Empty (which also fetches nothing) or there is nothing to show. [visible] is false while the area is collapsed. */
@Composable
fun rememberArticles(focused: State<Boolean>, reading: State<FeedItem?>, visible: () -> Boolean): Articles? {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val on = remember { prefs.string("home.openArea", "headlines") }.collectAsState("headlines").value != "empty"
    val raw = remember { prefs.string("feed.sources", DEFAULT_SOURCES_JSON) }.collectAsState(null).value
    val sources = remember(raw, on) { if (on && raw != null) parseSources(raw) else emptyList() }
    refreshWhileStarted(sources, 60_000L) { if (visible()) FeedData.refresh(sources) }
    val all by FeedData.items.collectAsState()
    var currentId by remember { mutableStateOf<String?>(null) }
    val pool = remember(sources, all) { pickArticles(sources, all) }
    val at = pool.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, pool.getOrNull(at)?.id) { // paused while Home is stopped, the area is collapsed or focused, or an article is open
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (pool.size > 1) {
                delay(ARTICLE_MS)
                if (visible() && !focused.value && reading.value == null) currentId = pool[(at + 1) % pool.size].id
            }
        }
    }
    return if (pool.isEmpty()) null else Articles(pool, at, focused, reading) { currentId = it }
}

/**
 * The article's picture, in the background layer: right side, desaturated and faint, its left, top and bottom edges
 * dissolved so it has no edge at all. Only drawn when the loaded bitmap is wide enough; otherwise the text stands alone.
 */
@Composable
fun ArticleImage(articles: Articles?, open: State<Float>, modifier: Modifier) {
    val level by animateFloatAsState(if (articles?.focused?.value == true) 0.45f else 0.3f, tween(400), label = "article-image-level")
    val gray = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.5f) }) }
    Crossfade(articles?.item, modifier.fillMaxWidth(0.55f).fillMaxHeight(0.56f).offset(y = BarBottom), animationSpec = startFade(FADE_MS, CrushMotion.Ease), label = "article-image") { item ->
        val url = item?.imageUrl?.let(::hiResImage)
        if (url != null) {
            var wide by remember(url) { mutableStateOf(false) }
            val loaded by animateFloatAsState(if (wide) 1f else 0f, startFade(FADE_MS), label = "article-image-loaded")
            AsyncImage(
                url, null,
                Modifier.fillMaxSize()
                    .graphicsLayer { alpha = level * loaded * open.value; compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithCache {
                        val across = Brush.horizontalGradient(0f to Color.Transparent, 0.55f to Color.Black, startX = 0f, endX = size.width)
                        val down = Brush.verticalGradient(0f to Color.Transparent, 0.3f to Color.Black, *SoftFade, 1f to Color.Transparent)
                        onDrawWithContent { drawContent(); drawRect(across, blendMode = BlendMode.DstIn); drawRect(down, blendMode = BlendMode.DstIn) }
                    },
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0f, -0.35f), // keeps faces in view
                colorFilter = gray,
                onSuccess = { wide = it.result.drawable.intrinsicWidth >= MIN_IMAGE_PX },
            )
        }
    }
}

/**
 * One article, bottom left, quiet: source and age, headline, a few lines of it, dots for the carousel. The whole area
 * is one focus stop when [focusable]: LEFT/RIGHT step (wrapping), OK opens the reader. Focus brightens it and lifts the text.
 */
@Composable
fun OpenArea(articles: Articles?, focused: (Boolean) -> Unit, reading: (FeedItem?) -> Unit, focusable: Boolean, onLost: () -> Unit) {
    val item = articles?.item ?: return
    val scope = rememberCoroutineScope()
    val self = remember { FocusRequester() }
    val has = remember { BooleanArray(1) }
    val isFocused = articles.focused.value
    val textAlpha by animateFloatAsState(if (isFocused) 1f else 0.8f, tween(400), label = "article-text")
    val pill by animateFloatAsState(if (isFocused) 1f else 0f, CrushMotion.snap(), label = "article-pill")
    val lift by animateFloatAsState(if (isFocused) 1f else 0f, CrushMotion.snap(), label = "article-lift")
    DisposableEffect(Unit) { onDispose { focused(false); if (has[0]) onLost() } }
    var keys: Modifier = Modifier
    if (focusable) keys = keys.focusRequester(self)
        .onPreviewKeyEvent { e ->
            val d = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
            val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
            if (d != 0 && e.type == KeyEventType.KeyDown) articles.step(d)
            if (ok && e.type == KeyEventType.KeyUp) reading(item) // on key up, so the dialog does not see the press that opened it
            d != 0 || ok
        }
        .onFocusChanged { has[0] = it.isFocused; focused(it.isFocused) }
        .focusable()
    Box(Modifier.fillMaxSize().then(keys)) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.4f).padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.M + RowsLap) // above where the first row starts
            .graphicsLayer { translationY = -12.dp.toPx() * lift }, verticalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
            // Lines are reserved, not sized to the text, and the hint is always laid out: otherwise focus or a shorter/longer
            // headline or excerpt would change the block's height and move the text and dots.
            Crossfade(item, Modifier.fillMaxWidth().graphicsLayer { alpha = textAlpha }, animationSpec = tween(FADE_MS, easing = CrushMotion.Ease), label = "article-text") { a ->
                // Room for two headline and three excerpt lines; a shorter headline pulls the excerpt up instead of leaving a hole.
                val room = with(LocalDensity.current) { ((CrushType.Caption.value + LocalSizes.current.title.value * 0.9f * 2 + CrushType.Label.value * 3) * 1.25f).sp.toDp() } + CrushSpace.Xs * 2
                Column(Modifier.height(room), verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
                    Text(age(a), style = CrushType.Source, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(a.title, fontSize = LocalSizes.current.title * 0.9f, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(a.summary, fontSize = CrushType.Label, color = CrushColors.TextDim.copy(alpha = 0.75f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(CrushSpace.Xs + 2.dp), verticalAlignment = Alignment.CenterVertically) {
                // Up to 30 articles: a counter, not a dot each.
                if (articles.pool.size > 1) Text("${articles.at + 1} / ${articles.pool.size}", fontSize = CrushType.Caption, color = CrushColors.TextDim.copy(alpha = if (isFocused) 0.9f else 0.55f), maxLines = 1)
                Text("Read", fontSize = CrushType.Caption, fontWeight = FontWeight.Medium, color = CrushColors.Text,
                    modifier = Modifier.padding(start = CrushSpace.S)
                        .graphicsLayer { alpha = pill; scaleX = 0.9f + 0.1f * pill; scaleY = scaleX }
                        .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 3.dp))
            }
        }
    }
    articles.reading.value?.let { r -> Reader(r) { reading(null); scope.launch { delay(300); runCatching { self.requestFocus() } } } }
}
