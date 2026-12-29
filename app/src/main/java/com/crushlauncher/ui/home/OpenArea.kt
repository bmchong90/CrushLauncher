package com.crushlauncher.ui.home

import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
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
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import androidx.tv.material3.Icon
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import com.crushlauncher.content.feed.FRESH_MS
import com.crushlauncher.content.feed.MIN_FRESH
import com.crushlauncher.ui.theme.CrushIcons
import kotlinx.coroutines.flow.drop
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import coil.compose.AsyncImage
import com.crushlauncher.content.feed.DEFAULT_SOURCES_JSON
import com.crushlauncher.content.feed.FeedData
import com.crushlauncher.content.feed.FeedItem
import com.crushlauncher.content.feed.FeedSource
import com.crushlauncher.content.feed.Reader
import com.crushlauncher.content.feed.relativeAge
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
private const val DRIFT_MS = 40_000 // one way of the background's drift
private const val FADE_MS = 800
private const val MIN_IMAGE_PX = 600 // a smaller thumbnail would be blown up into mush

/** The last 30% of a mask going from opaque to nothing along a smoothstep: a long, soft end instead of a visible edge. Follow it with `1f to Transparent`. */
internal val SoftFade: Array<Pair<Float, Color>> = Array(5) { i ->
    val x = i / 5f
    (0.7f + 0.3f * x) to Color.Black.copy(alpha = 1f - x * x * (3f - 2f * x))
}

/**
 * Up to [count] articles mixed across the sources: only "rss" ones (social posts are not articles) unless there are
 * none; the ticker's 36-hour freshness rule (topped up with the newest older ones when fewer than 10 are fresh); items with a
 * summary first, then newest; each source's best taken in turn so no one source fills the pool.
 */
fun pickArticles(sources: List<FeedSource>, byId: Map<String, List<FeedItem>>, count: Int = 50, now: Long = System.currentTimeMillis()): List<FeedItem> {
    fun lists(types: Set<String>) = sources.filter { it.type in types }.mapNotNull { byId[it.id] }.filter { it.isNotEmpty() }
    val chosen = lists(setOf("rss")).ifEmpty { lists(sources.map { it.type }.toSet()) }
    // An undated item (0) cannot be judged, so it counts as fresh, as in mergeItems.
    val (fresh, old) = chosen.flatten().partition { it.publishedAt == 0L || now - it.publishedAt <= FRESH_MS }
    val keep = (fresh + old.sortedByDescending { it.publishedAt }.take((MIN_FRESH - fresh.size).coerceAtLeast(0))).map { it.id }.toSet()
    val ranked = chosen.map { l -> l.filter { it.id in keep }.sortedWith(compareBy({ it.summary.isBlank() }, { -it.publishedAt })) }
        .filter { it.isNotEmpty() }.sortedByDescending { it.first().publishedAt }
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
    LaunchedEffect(Unit) { FeedData.reloads.drop(1).collect { currentId = null } } // a manual reload starts over at the newest
    val at = pool.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val live = androidx.compose.runtime.rememberUpdatedState(pool)
    // Keyed on pool.size too: a 1-article pool never loops, so the effect must restart when more arrive. Paused while Home is stopped, the area is collapsed or focused, or an article is open.
    LaunchedEffect(lifecycle, pool.getOrNull(at)?.id, pool.size) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (live.value.size > 1) {
                delay(ARTICLE_MS)
                val p = live.value
                if (visible() && !focused.value && reading.value == null && p.isNotEmpty()) {
                    currentId = p[(p.indexOfFirst { it.id == currentId }.coerceAtLeast(0) + 1) % p.size].id
                }
            }
        }
    }
    // The shown article and the next get their picture looked up now if the feed gave none (the background pass is slower).
    val shown = pool.getOrNull(at)
    LaunchedEffect(shown?.id) { shown?.let { FeedData.ensureImage(it) }; pool.getOrNull((at + 1) % pool.size.coerceAtLeast(1))?.let { FeedData.ensureImage(it) } }
    return if (pool.isEmpty()) null else Articles(pool, at, focused, reading) { currentId = it }
}

/**
 * The article's picture, in the background layer: the right three quarters at full screen height, desaturated and faint,
 * fading towards the left (still faintly there under the text) and a little towards the bottom. Only drawn when the
 * loaded bitmap is wide enough; otherwise the text stands alone.
 */
@Composable
fun ArticleImage(articles: Articles?, open: State<Float>, modifier: Modifier, onImage: (android.graphics.Bitmap?) -> Unit = {}) {
    val level by animateFloatAsState(if (articles?.focused?.value == true) 0.45f else 0.3f, tween(400), label = "article-image-level")
    val gray = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.5f) }) }
    // Keyed by article: an image found later for the same article fades in over its wash instead of crossfading the whole thing.
    Crossfade(articles?.item?.id, modifier.fillMaxWidth(0.75f).fillMaxHeight(), animationSpec = startFade(FADE_MS, CrushMotion.Ease), label = "article-image") { id ->
        val item = articles?.pool?.firstOrNull { it.id == id } ?: return@Crossfade
        val url = item.imageUrl?.let(::hiResImage)
        // null while the picture loads; true once one wide enough is in; false when there is none (no url, failed, too small).
        var wide by remember(url) { mutableStateOf(if (url == null) false else null) }
        val loaded by animateFloatAsState(if (wide == true) 1f else 0f, startFade(FADE_MS), label = "article-image-loaded")
        val plain by animateFloatAsState(if (wide == false) 1f else 0f, startFade(FADE_MS), label = "article-image-plain")
        // A slow drift (zoom and pan, eased, there and back) so the page is never quite still. Read in draw only.
        val drift = remember(id) { Animatable(0f) }
        LaunchedEffect(id) { while (true) { drift.animateTo(1f, tween(DRIFT_MS, easing = FastOutSlowInEasing)); drift.animateTo(0f, tween(DRIFT_MS, easing = FastOutSlowInEasing)) } }
        val way = if (id.hashCode() % 2 == 0) 1f else -1f
        // Drift outside the mask: the masked layer stays the same frame to frame, so it is drawn once and only moved (it was
        // redrawn every frame at full size before, most of Home's idle GPU time). The fade edges move with it, too little to see.
        Box(Modifier.fillMaxSize().drift(drift, way).articleMask { level * plain * open.value }.sourceWash(item.sourceName))
        if (url != null) AsyncImage(
            url, null,
            Modifier.fillMaxSize().drift(drift, way).articleMask { level * loaded * open.value },
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0.3f, -0.35f), // keeps faces in view; the crop favours the right, away from the text
            colorFilter = gray,
            onSuccess = {
                wide = it.result.drawable.intrinsicWidth >= MIN_IMAGE_PX
                if (articles?.item?.id == id && wide == true) onImage((it.result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap)
            },
            onError = { wide = false },
        )
    }
}

/** Outside the mask (see ArticleImage): up to 6% larger, panned 2% of the width ([way] picks the side) and 1% up. */
private fun Modifier.drift(t: Animatable<Float, *>, way: Float) = graphicsLayer {
    val v = t.value
    scaleX = 1.04f + 0.06f * v; scaleY = scaleX
    translationX = size.width * 0.02f * way * (2f * v - 1f)
    translationY = -size.height * 0.01f * v
}

/** Fades towards the left (still faintly there under the text) and a little towards the bottom, at [alpha]. */
private fun Modifier.articleMask(alpha: () -> Float) = graphicsLayer { this.alpha = alpha(); compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val across = Brush.horizontalGradient(0f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.35f), 0.7f to Color.Black, startX = 0f, endX = size.width)
        val down = Brush.verticalGradient(0f to Color.Black, 0.6f to Color.Black, 1f to Color.Black.copy(alpha = 0.3f))
        onDrawWithContent { drawContent(); drawRect(across, blendMode = BlendMode.DstIn); drawRect(down, blendMode = BlendMode.DstIn) }
    }

/** For an article with no usable picture: a soft wash in a colour of its own per source, brightest towards the top right. */
private fun Modifier.sourceWash(source: String) = drawWithCache {
    val hue = (source.hashCode() % 360 + 360) % 360f
    val wash = Brush.linearGradient(listOf(Color.hsv(hue, 0.45f, 0.6f), Color.hsv((hue + 35f) % 360f, 0.5f, 0.3f), Color.hsv((hue + 35f) % 360f, 0.5f, 0.12f)),
        start = Offset(size.width, 0f), end = Offset(0f, size.height))
    val glow = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), Offset(size.width * 0.72f, size.height * 0.28f), size.minDimension * 0.6f)
    onDrawBehind { drawRect(wash); drawRect(glow) }
}

/**
 * One article, bottom left, quiet: source and age, headline, a few lines of it, dots for the carousel. The whole area
 * is one focus stop when [focusable]: LEFT/RIGHT step (wrapping), OK opens the reader, UP/DOWN go to [up]/[down]. Focus
 * brightens it and opens the excerpt up to more lines; the counter and Read row pops in below the text, which stays put, and
 * [below] reports that row's height (px, animated) so the rows underneath step down by just as much.
 */
@Composable
fun OpenArea(articles: Articles?, focused: (Boolean) -> Unit, reading: (FeedItem?) -> Unit, focusable: Boolean, onLost: () -> Unit,
             self: FocusRequester, up: FocusRequester, down: FocusRequester, below: MutableIntState) {
    val item = articles?.item ?: return
    val scope = rememberCoroutineScope()
    // The news usually arrives after Home is up: it rises and fades in, never pops in.
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(APPEAR_MS, easing = CrushMotion.Ease)) }
    val has = remember { BooleanArray(1) }
    val isFocused = articles.focused.value
    val textAlpha by animateFloatAsState(if (isFocused) 1f else 0.8f, tween(400), label = "article-text")
    val pill by animateFloatAsState(if (isFocused) 1f else 0f, CrushMotion.snap(), label = "article-pill")
    // The excerpt keeps its open lines until the block has closed round them (it is clipped meanwhile), then ellipsizes at 3:
    // dropping them at once made the text jump before the motion.
    var lines by remember { mutableIntStateOf(EXCERPT_LINES) }
    LaunchedEffect(isFocused) { if (isFocused) lines = EXCERPT_OPEN else { delay(EXCERPT_CLOSE_MS); lines = EXCERPT_LINES } }
    DisposableEffect(Unit) { onDispose { focused(false); if (has[0]) onLost() } }
    var pressed by remember { mutableIntStateOf(0) } // -1 left, 1 right: that chevron shows held down
    var keys: Modifier = Modifier
    if (focusable) keys = keys.focusRequester(self)
        .focusProperties { this.up = up; this.down = down } // the box is half the screen tall: a geometric search from it is a guess
        .onPreviewKeyEvent { e ->
            val d = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
            val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
            if (d != 0 && e.type == KeyEventType.KeyDown) { pressed = d; articles.step(d) }
            if (d != 0 && e.type == KeyEventType.KeyUp && pressed == d) pressed = 0
            if (ok && e.type == KeyEventType.KeyUp) reading(item) // on key up, so the dialog does not see the press that opened it
            d != 0 || ok
        }
        .onFocusChanged { has[0] = it.isFocused; focused(it.isFocused); if (!it.isFocused) pressed = 0 }
        .focusable()
    val density = LocalDensity.current
    val titleSize = LocalSizes.current.title * 1.1f
    val excerptLine = CrushType.Label * 1.35f
    val base = LocalTextStyle.current
    val titleStyle = base.merge(TextStyle(fontSize = titleSize, fontWeight = FontWeight.Medium, lineHeight = titleSize * 1.2f))
    val excerptStyle = base.merge(TextStyle(fontSize = CrushType.Label, lineHeight = excerptLine))
    // Measured, not estimated: a room even a few pixels short makes the excerpt ellipsize a line early.
    val measurer = rememberTextMeasurer()
    fun linesDp(excerpt: Int) = with(density) {
        SourceH + CrushSpace.Xs * 2 + TitleGap + measurer.measure("A\nA", titleStyle).size.height.toDp() +
            measurer.measure(List(excerpt) { "A" }.joinToString("\n"), excerptStyle).size.height.toDp()
    }
    // Room for two headline lines and three excerpt lines, reserved so the counter never moves. Focused, the block takes the
    // text's own height up to four excerpt lines (no higher: the bar is above), growing upwards since it sits on the rows.
    val closed = linesDp(EXCERPT_LINES)
    val open = linesDp(EXCERPT_OPEN)
    Box(Modifier.fillMaxSize().then(keys).graphicsLayer { alpha = appear.value; translationY = (1f - appear.value) * 14.dp.toPx() }) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.5f).padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.M + RowsLap) // above where the first row starts
            .graphicsLayer { translationY = below.intValue.toFloat() }) { // the row below grows downwards, not the text upwards
            // Lines are reserved, not sized to the text: otherwise a shorter/longer headline or excerpt would change the block's height.
            // The size animates on the crossfade itself: while two articles fade it is the taller one's, and dropping the old one
            // snapped it to the new; now any change of length (next article, focus opening the excerpt) glides, clipped meanwhile.
            Crossfade(item.id, Modifier.fillMaxWidth().animateContentSize(CrushMotion.snap()).graphicsLayer { alpha = textAlpha }, animationSpec = tween(FADE_MS, easing = CrushMotion.Ease), label = "article-text") { id ->
                val a = articles.pool.firstOrNull { it.id == id } ?: return@Crossfade
                // A shorter headline pulls the excerpt up instead of leaving a hole. Clipped: while the room grows, the extra lines are uncovered.
                Column(Modifier.then(if (isFocused) Modifier.heightIn(closed, open) else Modifier.height(closed)).clipToBounds(), verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
                    SourceLine(a)
                    Text(a.title, style = titleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(a.summary, Modifier.padding(top = TitleGap), style = excerptStyle, color = CrushColors.TextDim.copy(alpha = if (isFocused) 0.9f else 0.75f), maxLines = lines, overflow = TextOverflow.Ellipsis)
                }
            }
            // Counter and Read only while selected: unselected the row takes no room, so the text sits lower, nearer the middle.
            // Same spring as the rest of the block, and its gap above inside it: a column gap would vanish in one step when the row goes.
            AnimatedVisibility(isFocused, Modifier.onSizeChanged { below.intValue = it.height },
                enter = fadeIn(CrushMotion.snap()) + expandVertically(CrushMotion.snap(), expandFrom = Alignment.Top),
                exit = fadeOut(CrushMotion.snap()) + shrinkVertically(CrushMotion.snap(), shrinkTowards = Alignment.Top)) {
            DisposableEffect(Unit) { onDispose { below.intValue = 0 } } // gone: no size report for the last frame
            Row(Modifier.padding(top = CrushSpace.S), horizontalArrangement = Arrangement.spacedBy(CrushSpace.Xs + 2.dp), verticalAlignment = Alignment.CenterVertically) {
                // Up to 50 articles: a counter, not a dot each, between chevrons that press in with the d-pad.
                if (articles.pool.size > 1) {
                    Chevron(CrushIcons.ChevronLeft, pressed == -1)
                    Text("${articles.at + 1} / ${articles.pool.size}", fontSize = CrushType.Caption, color = CrushColors.TextDim.copy(alpha = 0.9f), maxLines = 1)
                    Chevron(CrushIcons.ChevronRight, pressed == 1)
                }
                Text("Read", fontSize = CrushType.Label, fontWeight = FontWeight.SemiBold, color = Color.Black,
                    modifier = Modifier.padding(start = CrushSpace.S)
                        .graphicsLayer { alpha = pill; scaleX = 0.9f + 0.1f * pill; scaleY = scaleX }
                        .background(Color.White, RoundedCornerShape(50))
                        .padding(horizontal = 18.dp, vertical = 6.dp))
            }
            }
        }
    }
    articles.reading.value?.let { r -> Reader(r) { reading(null); scope.launch { delay(300); runCatching { self.requestFocus() } } } }
}

private const val EXCERPT_LINES = 3
private const val EXCERPT_OPEN = 4
private const val APPEAR_MS = 700
private const val EXCERPT_CLOSE_MS = 450L // about how long the snap spring takes to close the block
private val SourceH = 24.dp
private val TitleGap = 8.dp // extra air between the headline and the excerpt, on top of the column's spacing

/** The publisher's site icon, small, then the age; the source's name instead when the site has no icon. */
/** Dim at rest; held down it shrinks, turns white and gets a faint disc behind it. Quick in, softer out. */
@Composable
private fun Chevron(icon: ImageVector, down: Boolean) {
    val p by animateFloatAsState(if (down) 1f else 0f, tween(if (down) 60 else 220), label = "chevron")
    Box(Modifier.size(20.dp).graphicsLayer { scaleX = 1f - 0.18f * p; scaleY = scaleX }
        .background(Color.White.copy(alpha = 0.16f * p), CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(14.dp), tint = lerp(CrushColors.TextDim.copy(alpha = 0.9f), Color.White, p))
    }
}

@Composable
private fun SourceLine(a: FeedItem) {
    val host = remember(a.url) { runCatching { android.net.Uri.parse(a.url).host?.removePrefix("www.") }.getOrNull() }
    var failed by remember(host) { mutableStateOf(host == null) }
    val since = relativeAge(a.publishedAt, System.currentTimeMillis())
    Row(Modifier.height(SourceH), horizontalArrangement = Arrangement.spacedBy(CrushSpace.S - 2.dp), verticalAlignment = Alignment.CenterVertically) {
        // shortcut: Google's favicon service (only the publisher's domain is sent); a bundled logo per default source would look sharper.
        if (!failed) AsyncImage("https://www.google.com/s2/favicons?domain=$host&sz=64", a.sourceName,
            Modifier.size(SourceH).clip(RoundedCornerShape(5.dp)), onError = { failed = true })
        else Text(a.sourceName, style = CrushType.Source, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (since.isNotEmpty()) Text(since, style = CrushType.Source, color = CrushColors.TextDim, maxLines = 1)
    }
}
