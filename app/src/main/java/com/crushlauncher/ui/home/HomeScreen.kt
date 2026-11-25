package com.crushlauncher.ui.home

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.AppMenu
import com.crushlauncher.apps.AppTile
import com.crushlauncher.apps.MenuButton
import com.crushlauncher.apps.MenuDialog
import com.crushlauncher.data.AppRow
import com.crushlauncher.content.ContentItem
import com.crushlauncher.content.ContentRow
import com.crushlauncher.content.feed.FeedSection
import com.crushlauncher.data.Prefs
import com.crushlauncher.media.MusicBackdrop
import com.crushlauncher.ui.settings.WallpaperBackground
import com.crushlauncher.ui.theme.CrushCard
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushIconButton
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.LocalSizes
import com.crushlauncher.ui.theme.heroFractions
import androidx.compose.ui.platform.LocalDensity
import com.crushlauncher.ui.theme.glass
import com.crushlauncher.ui.theme.grain
import com.crushlauncher.ui.widgets.StripDivider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import coil.imageLoader
import coil.request.ImageRequest
import com.crushlauncher.content.tvprovider.appLabels
import com.crushlauncher.content.tvprovider.pickHighlights
import com.crushlauncher.content.tvprovider.rememberHeroPrefs
import androidx.compose.ui.unit.sp
import com.crushlauncher.ui.widgets.LiveStrip
import com.crushlauncher.update.UpdateBadge
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch


/** Home scrolls whole rows itself (the focused row snaps to the top), so focus must not scroll the column too. */
@OptIn(ExperimentalFoundationApi::class)
private object NoFocusScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

private val wallpaperScrim = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.3f), 0.35f to Color.Black.copy(alpha = 0.62f), 1f to Color.Black.copy(alpha = 0.8f))

private class AppSection(val id: String, val title: String, val apps: List<AppEntry>)

/**
 * Rows: Favorites, Recent, custom app rows, then content rows. Only Favorites counts as the "top" row (large hero,
 * top bar visible); every other row, app or content, shrinks the hero and hides the bar so two full rows fit.
 * [resetSignal] is an addition to the brief's signature (trailing, defaulted): bump it to scroll to top and
 * refocus the first favorite (used for the HOME button).
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    apps: List<AppEntry>,
    favorites: List<String>,
    recents: List<String>,
    appRows: List<AppRow>,
    rows: List<ContentRow>,
    wallpaper: String,
    showRecents: Boolean,
    showLiveStrip: Boolean,
    onLaunch: (AppEntry) -> Unit,
    onOpenAllApps: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdates: () -> Unit,
    onHideItem: (String) -> Unit,
    resetSignal: Int = 0,
) {
    val context = LocalContext.current
    val sections = remember(apps, favorites, recents, appRows, showRecents) {
        val byPkg = apps.associateBy { it.packageName }
        fun resolve(pkgs: List<String>) = pkgs.mapNotNull { byPkg[it] }
        buildList {
            val pinned = resolve(favorites) // nothing pinned yet: every app shows, under a plain "Apps" title
            add(AppSection("favorites", if (pinned.isEmpty()) "Apps" else "Favorites", pinned.ifEmpty { apps }))
            if (showRecents) resolve(recents).takeIf { it.isNotEmpty() }?.let { add(AppSection("recent", "Recent", it)) }
            appRows.forEach { r -> resolve(r.packages).takeIf { it.isNotEmpty() }?.let { add(AppSection(r.id, r.name, it)) } }
        }
    }
    val feedOn = remember { Prefs(context) }.string("feed.enabled", "false").collectAsState("false").value == "true"
    val rowKeys = sections.map { it.id } + (if (feedOn) listOf("feed") else emptyList()) + rows.map { it.id }
    var focusedRow by remember { mutableStateOf<String?>(null) }
    val focusedIndex = rowKeys.indexOf(focusedRow).coerceAtLeast(0)
    val inContent = focusedIndex > 0
    var hero by remember { mutableStateOf<HeroState?>(null) } // read only inside Hero: a focus move recomposes just the banner; null = the highlights
    val showingHighlights by remember { derivedStateOf { hero == null } }
    val heroPrefs = rememberHeroPrefs()
    val highlights = remember(rows, heroPrefs) { if (heroPrefs.on) pickHighlights(rows, heroPrefs.watchNext, heroPrefs.disabledApps) else emptyList() }
    var highlightId by remember { mutableStateOf<String?>(null) } // kept while the item still exists, across row refreshes
    var highlightFocused by remember { mutableStateOf(false) }
    val highlightAt = highlights.indexOfFirst { it.id == highlightId }.coerceAtLeast(0)
    val highlight = highlights.getOrNull(highlightAt)
    val labels = remember(highlights) { appLabels(context, highlights.mapNotNull { it.appPackage }.toSet()) }
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val rotating = showingHighlights && highlights.size > 1 && heroPrefs.seconds > 0 && !highlightFocused && resumed.isAtLeast(Lifecycle.State.RESUMED)
    // Restarts only when the item, the timing or the conditions change; moving between app tiles changes none of them.
    LaunchedEffect(rotating, heroPrefs.seconds, highlight?.id) {
        if (!rotating) return@LaunchedEffect
        delay(heroPrefs.seconds * 1000L)
        highlightId = highlights[(highlightAt + 1) % highlights.size].id
    }
    val next = highlights.getOrNull((highlightAt + 1) % highlights.size.coerceAtLeast(1))
    LaunchedEffect(next?.id) { // the next image is already loaded when its turn comes
        (next?.backdropUrl ?: next?.imageUrl)?.let { context.imageLoader.enqueue(ImageRequest.Builder(context).data(it).build()) }
    }
    val highlightHero = highlight?.let { HeroState(it.title, it.appPackage?.let(labels::get), it.description, it.backdropUrl ?: it.imageUrl) }
    var menuApp by remember { mutableStateOf<AppEntry?>(null) }
    var menuItem by remember { mutableStateOf<ContentItem?>(null) }
    // "row|item" of the tile that last had focus. Not state, so moving focus does not recompose Home.
    val lastTile = remember { arrayOfNulls<String>(1) }
    var rescueRow by remember { mutableStateOf<String?>(null) }
    var rescueIdx by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val firstFavorite = remember { FocusRequester() }
    val rescue = remember { FocusRequester() }
    val firstApps = sections.first().apps

    // The last two rows share one page, so the end of the list never shows a sliver of a third.
    val topIndex = focusedIndex.coerceAtMost((rowKeys.lastIndex - 1).coerceAtLeast(0))
    LaunchedEffect(topIndex) { listState.animateScrollToItem(topIndex) }
    // Initial focus, and again whenever HOME is pressed.
    LaunchedEffect(firstApps.isNotEmpty(), resetSignal) {
        if (firstApps.isEmpty()) return@LaunchedEffect
        if (resetSignal > 0) listState.scrollToItem(0)
        awaitFrame()
        runCatching { firstFavorite.requestFocus() }
    }
    // Where every tile is, to find the focused one's slot once it is gone (hidden, unfavourited, uninstalled).
    // Detected while composing: by the time effects run, Compose has already parked focus somewhere else.
    val layout = remember(sections, rows) {
        buildMap<String, Pair<String, Int>> {
            sections.forEach { s -> s.apps.forEachIndexed { i, a -> put("${s.id}|${a.packageName}", s.id to i) } }
            rows.forEach { r -> r.items.forEachIndexed { i, it -> put("${r.id}|${it.id}", r.id to i) } }
        }
    }
    val prevLayout = remember { arrayOf(layout) }
    val lostSlot = lastTile[0]?.takeIf { it !in layout }?.let { prevLayout[0][it] }
    SideEffect {
        prevLayout[0] = layout
        if (lostSlot != null) scope.launch {
            lastTile[0] = null
            snapshotFlow { menuApp != null || menuItem != null }.first { !it }
            delay(300) // the window regains focus after the menu closes, and Compose then picks its own fallback
            rescueRow = lostSlot.first
            rescueIdx = lostSlot.second
            awaitFrame() // let the lazy rows adopt the new data before the requester is attached
            awaitFrame()
            // The neighbour that slid into the slot, or the first favorite if the whole row is gone.
            if (runCatching { rescue.requestFocus() }.isFailure) runCatching { firstFavorite.requestFocus() }
            rescueRow = null
        }
    }

    val rowSpec = LocalBringIntoViewSpec.current // inside a row, focus still scrolls sideways as usual
    @Composable
    fun HomeRow(key: String, content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
            Column(Modifier.onFocusChanged { if (it.hasFocus) focusedRow = key }) { content() }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        WallpaperBackground(wallpaper, Modifier.fillMaxSize())
        // Keeps dim text readable over a bright photo (darker where the rows are); the light and the grain stop the dark page banding.
        Box(Modifier.fillMaxSize().softLight().background(wallpaperScrim).grain(0.045f))
        MusicBackdrop()
        val sizes = LocalSizes.current
        val screenHeight = constraints.maxHeight
        val (heroLarge, heroSmall) = heroFractions(sizes.card.value, sizes.textScale, screenHeight / LocalDensity.current.density)
        val heroFraction = animateFloatAsState(if (inContent) heroSmall else heroLarge, CrushMotion.snap(), label = "hero")
        Column(Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = !inContent,
                enter = fadeIn(CrushMotion.fade()) + expandVertically(CrushMotion.fade()),
                exit = fadeOut(CrushMotion.fade(140)) + shrinkVertically(CrushMotion.fade(140)),
            ) {
                // One quiet glass island, detached from the edges: time | music | weather | tickers | actions.
                Box(Modifier.fillMaxWidth().padding(start = CrushDims.ScreenPadding, end = CrushDims.ScreenPadding, top = CrushSpace.M, bottom = CrushSpace.S)) {
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(50), Color.Black.copy(alpha = 0.4f)).padding(horizontal = CrushSpace.M, vertical = CrushSpace.S),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showLiveStrip) {
                            LiveStrip(Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            StripDivider()
                            Spacer(Modifier.width(8.dp))
                        } else Spacer(Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(CrushSpace.S), verticalAlignment = Alignment.CenterVertically) {
                            UpdateBadge(onOpenUpdates)
                            CrushIconButton(CrushIcons.Apps, "All apps", onOpenAllApps)
                            CrushIconButton(CrushIcons.Settings, "Settings", onOpenSettings)
                        }
                    }
                }
            }
            // The animated height is read in layout, so the animation never recomposes Home.
            Hero({ hero ?: highlightHero }, Modifier.fillMaxWidth().layout { m, c ->
                val h = (screenHeight * heroFraction.value).roundToInt()
                val p = m.measure(Constraints.fixed(c.maxWidth, h))
                layout(p.width, h) { p.place(0, 0) }
            }, dots = if (showingHighlights && highlight != null) highlightAt to highlights.size else null,
            overlay = if (!inContent && highlight != null) ({
                HighlightTarget(
                    onOpen = { startIntent(context, highlight) },
                    onHide = { menuItem = highlight },
                    onStep = { d -> highlightId = highlights[(highlightAt + d + highlights.size) % highlights.size].id },
                    onFocus = { highlightFocused = it },
                    onLost = { scope.launch { awaitFrame(); runCatching { firstFavorite.requestFocus() } } },
                )
            }) else null)
            CompositionLocalProvider(LocalBringIntoViewSpec provides NoFocusScroll) { LazyColumn(
                state = listState,
                // The bottom inset hides the next row's title, which would otherwise show sliced by the screen edge under two full rows.
                modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = CrushSpace.M + CrushSpace.Xs),
                verticalArrangement = Arrangement.spacedBy(CrushDims.RowGap),
                contentPadding = PaddingValues(top = CrushSpace.S, bottom = 64.dp), // room to bring the last page to the top
            ) {
                items(sections, key = { it.id }) { section ->
                    val top = section === sections.first()
                    HomeRow(section.id) {
                        RowTitle(section.title)
                        LazyRow(
                            modifier = Modifier.focusRestorer(),
                            contentPadding = PaddingValues(horizontal = CrushDims.ScreenPadding, vertical = CrushSpace.S),
                            horizontalArrangement = Arrangement.spacedBy(CrushSpace.M),
                        ) {
                            itemsIndexed(section.apps, key = { _, a -> a.packageName }) { i, app ->
                                val id = "${section.id}|${app.packageName}"
                                var mod: Modifier = Modifier
                                if (top && i == 0) mod = mod.focusRequester(firstFavorite)
                                if (section.id == rescueRow && i == rescueIdx.coerceAtMost(section.apps.lastIndex)) {
                                    mod = mod.focusRequester(rescue)
                                }
                                AppTile(
                                    app = app,
                                    onClick = { onLaunch(app) },
                                    onLongClick = { menuApp = app },
                                    onFocused = {
                                        lastTile[0] = id
                                        hero = null
                                    },
                                    modifier = mod,
                                )
                            }
                        }
                    }
                }
                if (feedOn) item(key = "feed") {
                    HomeRow("feed") { FeedSection(onPreview = { hero = it }) }
                }
                items(rows, key = { it.id }) { row ->
                    HomeRow(row.id) {
                        RowTitle(row.title)
                        LazyRow(
                            modifier = Modifier.focusRestorer(),
                            contentPadding = PaddingValues(horizontal = CrushDims.ScreenPadding, vertical = CrushSpace.S),
                            horizontalArrangement = Arrangement.spacedBy(CrushSpace.M),
                        ) {
                            itemsIndexed(row.items, key = { _, it -> it.id }) { i, item ->
                                val id = "${row.id}|${item.id}"
                                val isRescue = row.id == rescueRow && i == rescueIdx.coerceAtMost(row.items.lastIndex)
                                ContentCard(
                                    item,
                                    if (isRescue) Modifier.focusRequester(rescue) else Modifier,
                                    onLongClick = { if (item.id.startsWith("tv:")) menuItem = item },
                                ) {
                                    lastTile[0] = id
                                    hero = HeroState(item.title, item.subtitle, item.description, item.backdropUrl ?: item.imageUrl)
                                }
                            }
                        }
                    }
                }
            } }
        }
    }

    menuApp?.let { AppMenu(it) { menuApp = null } }
    menuItem?.let { item ->
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
        MenuDialog(item.title, { menuItem = null }) {
            MenuButton("Hide", Modifier.focusRequester(first), primary = true) { onHideItem(item.id); menuItem = null }
        }
    }
}

@Composable
private fun RowTitle(text: String) {
    Text(text.uppercase(), style = CrushType.Eyebrow, color = CrushColors.TextDim, maxLines = 1, modifier = Modifier.padding(start = CrushDims.ScreenPadding))
}

/**
 * The highlights as one focus target in the large hero (between Favorites and the strip): CENTER opens the item,
 * LEFT and RIGHT step through them, a long press offers Hide. Its mark is a hairline and an "Open" pill, not a ring.
 */
@Composable
private fun BoxScope.HighlightTarget(onOpen: () -> Unit, onHide: () -> Unit, onStep: (Int) -> Unit, onFocus: (Boolean) -> Unit, onLost: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val had = remember { BooleanArray(1) }
    DisposableEffect(Unit) { onDispose { onFocus(false); if (had[0]) onLost() } }
    val shape = RoundedCornerShape(24.dp)
    Surface(
        onClick = onOpen,
        onLongClick = onHide,
        modifier = Modifier.matchParentSize().padding(horizontal = CrushSpace.L, vertical = CrushSpace.S)
            .onPreviewKeyEvent { e ->
                val d = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                if (d != 0 && e.type == KeyEventType.KeyDown) onStep(d)
                d != 0
            }
            .onFocusChanged { focused = it.isFocused; had[0] = it.isFocused; onFocus(it.isFocused) },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent, pressedContainerColor = Color.Transparent),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)), shape = shape)),
    ) {
        if (focused) Row(
            Modifier.align(Alignment.BottomEnd).padding(end = CrushSpace.L, bottom = CrushSpace.L + CrushSpace.S).glass(RoundedCornerShape(50)).padding(horizontal = CrushSpace.M, vertical = CrushSpace.Xs + 2.dp),
        ) { Text("Open", fontSize = CrushType.Label, fontWeight = FontWeight.Medium) }
    }
}

/** A soft pool of accent light in the top right, drawn once per size: the page is never flat black. */
private fun Modifier.softLight() = drawWithCache {
    val b = Brush.radialGradient(listOf(CrushColors.Accent.copy(alpha = 0.10f), Color.Transparent), Offset(size.width * 0.8f, size.height * 0.1f), size.width * 0.55f)
    onDrawBehind { drawRect(b) }
}

private val tileFill = Brush.linearGradient(listOf(CrushColors.SurfaceHigh, CrushColors.Surface))

/**
 * The image stays clean and its title sits below it. An art-less item is one typographic tile instead: the app name
 * as a small eyebrow, the title under it, and nothing repeated beneath. The title marquees only while focused.
 */
@Composable
private fun ContentCard(item: ContentItem, modifier: Modifier, onLongClick: () -> Unit, onFocused: () -> Unit) {
    val context = LocalContext.current
    val card = LocalSizes.current.card
    val small = card < 130.dp // the tile text has to fit a 120 dp card
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.width(card).onFocusChanged { focused = it.hasFocus; if (it.hasFocus) onFocused() },
        verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs),
    ) {
        CrushCard(
            onClick = { startIntent(context, item) },
            onLongClick = onLongClick,
            modifier = modifier.fillMaxWidth().aspectRatio(16f / 9f),
        ) {
            Box(Modifier.fillMaxSize()) {
                if (item.imageUrl != null) {
                    AsyncImage(item.imageUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Box(Modifier.fillMaxSize().background(tileFill))
                    item.subtitle?.let {
                        Text(it.uppercase(), style = CrushType.Eyebrow, fontSize = 10.sp, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.TopStart).padding(CrushSpace.S + 2.dp))
                    }
                    Text(
                        item.title, fontSize = if (small) CrushType.Caption else CrushType.Label, fontWeight = FontWeight.Medium, maxLines = if (small) 2 else 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(CrushSpace.S + 2.dp),
                    )
                }
                item.progress?.let {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(it.coerceIn(0f, 1f)).background(CrushColors.Accent))
                    }
                }
            }
        }
        if (item.imageUrl != null) Caption(item.title, focused)
    }
}

/** One line; while focused, and only if it does not fit, it waits 1.2 s at its start, then scrolls under a soft fade on the right. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Caption(text: String, focused: Boolean) {
    var over by remember(text) { mutableStateOf(false) }
    val scroll = if (focused && over) Modifier.fadeEnd().basicMarquee(initialDelayMillis = 1200, repeatDelayMillis = 1200) else Modifier
    Text(
        text, fontSize = CrushType.Caption, color = if (focused) CrushColors.Text else CrushColors.TextDim, maxLines = 1, softWrap = false,
        overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis, onTextLayout = { over = it.didOverflowWidth },
        modifier = Modifier.padding(horizontal = 2.dp).then(scroll),
    )
}

private val endMask = Brush.horizontalGradient(0.88f to Color.Black, 1f to Color.Transparent)
private fun Modifier.fadeEnd() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent { drawContent(); drawRect(endMask, blendMode = BlendMode.DstIn) }

private fun startIntent(context: Context, item: ContentItem) {
    val intent = item.intent ?: return
    try {
        context.startActivity(intent)
    } catch (e: Exception) { // other apps' intents can be stale or non-exported
        android.util.Log.w("HomeScreen", "No activity for ${item.id}", e)
    }
}
