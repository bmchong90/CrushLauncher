package com.crushlauncher.ui.home

import com.crushlauncher.BuildConfig
import com.crushlauncher.apps.moveAmong
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.coroutineScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawBehind
import com.crushlauncher.media.Music
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.crushlauncher.ui.theme.StartReveal
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.animateTo
import androidx.compose.foundation.MutatePriority
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.AppMenu
import com.crushlauncher.apps.AllAppsTile
import com.crushlauncher.apps.AppIconTile
import com.crushlauncher.apps.AppTile
import com.crushlauncher.ui.theme.CrushDialog
import com.crushlauncher.ui.theme.DialogGap
import com.crushlauncher.ui.theme.DialogRow
import com.crushlauncher.apps.rememberAppIcon
import androidx.compose.ui.unit.Dp
import com.crushlauncher.content.ContentItem
import com.crushlauncher.content.ContentRow
import com.crushlauncher.content.DEFAULT_RATIO
import com.crushlauncher.ui.theme.CrushFocus
import com.crushlauncher.content.feed.FeedItem
import com.crushlauncher.content.feed.FeedSection
import com.crushlauncher.content.tvprovider.metaLine
import com.crushlauncher.data.AppRow
import com.crushlauncher.data.Prefs
import com.crushlauncher.media.MusicBackdrop
import com.crushlauncher.media.ScreenColors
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
import com.crushlauncher.ui.theme.glass
import com.crushlauncher.ui.theme.drawDitheredRect
import com.crushlauncher.ui.theme.ditheredBackground
import com.crushlauncher.ui.widgets.BarReserve
import com.crushlauncher.ui.widgets.CLAUDE_POLL_MS
import com.crushlauncher.ui.widgets.ClaudeData
import com.crushlauncher.ui.widgets.ClaudeFake
import com.crushlauncher.ui.widgets.PREF_CLAUDE_HOST
import com.crushlauncher.ui.widgets.PREF_CLAUDE_ON
import com.crushlauncher.ui.widgets.PREF_CLAUDE_TOKEN
import com.crushlauncher.ui.widgets.refreshWhileStarted
import com.crushlauncher.ui.widgets.ClaudePanel
import com.crushlauncher.ui.widgets.LocalForceStack
import com.crushlauncher.ui.widgets.PREF_CLAUDE_DEMO
import com.crushlauncher.ui.widgets.yieldTo
import com.crushlauncher.ui.widgets.rememberClaudeShow
import com.crushlauncher.ui.widgets.BarScroll
import com.crushlauncher.ui.widgets.barScale
import com.crushlauncher.ui.widgets.BarHeight
import com.crushlauncher.ui.widgets.BarState
import com.crushlauncher.ui.widgets.LiveBar
import com.crushlauncher.ui.widgets.barState
import com.crushlauncher.ui.widgets.parseBarHome
import com.crushlauncher.ui.widgets.parseBarScroll
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch


/** Home scrolls whole rows itself (the focused row goes to the keyline), so focus must not scroll the column too. */
@OptIn(ExperimentalFoundationApi::class)
private object NoFocusScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

private val wallpaperScrim = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.3f), 0.35f to Color.Black.copy(alpha = 0.62f), 1f to Color.Black.copy(alpha = 0.8f))

/** Where the focused row's title sits below the first row: low enough for the previous row to peek in above it. */
private const val CURTAIN_MAX_MS = 900L
private const val WARM_ICONS_MS = 600L // at most, so a slow icon never holds the curtain
private const val CURTAIN_FADE_MS = 450
private const val CHANNEL_FADE_MS = 1000 // the music wallpaper dissolving into the news after the pause hold
private const val REVEAL_MS = 1100
private const val WARM_DELAY_MS = 2_500L // after the start reveal
private const val WARM_ROWS = 6
/** Each part's share of the start reveal: it starts at its own point of [REVEAL_MS] and takes this much of it. */
private const val REVEAL_SPAN = 0.6f
private const val CHANNEL_IN_MS = 1400 // and coming in over the news when music starts: a little slower, with a settle
private const val WARM_MS = 700L // long enough for the content row's look to be fully drawn (details open after the move)
private const val WARM_NEXT_MS = 350L // per further row: composed, laid out, first images up
private const val WARM_BACK_MS = 400L // and for the way back to settle before the curtain lifts
private val Keyline = 132.dp
private val DockShift = 16.dp
private val BottomFade = 56.dp
private const val OpenAreaFraction = 0.56f // tall enough that the row under the apps only peeks in at the bottom
/** The first row starts this far up inside the open area's faded bottom, on top of it. The area keeps its own text above this. */
internal val RowsLap = 40.dp
/** Music mode, apps row focused: how far the wallpaper follows the rows up (0.5 = half their distance), and where the row's dark gradient starts above it. */
private const val ChannelParallax = 0.5f
private val AppsScrimRise = 150.dp
private const val GLIDE_K = 500f
private const val GLIDE_K_HELD = 1400f // stiffer while UP/DOWN is held: it catches up sooner, so the next step comes sooner
/** Holding UP/DOWN: the next row is taken once the list is within this much of the current one (Android TV's grid also never lets focus run ahead). */
private val HOLD_LAG = 90.dp

private class AppSection(val id: String, val title: String, val apps: List<AppEntry>)

/**
 * Rows: Favorites, Recent, custom app rows, the feed, then content rows. Only Favorites counts as the "top" row
 * (live strip visible); focusing any other row hides the strip, and the focused row is held at the [Keyline] with the
 * rows below peeking under a fade. [resetSignal] is an addition to the brief's signature (trailing, defaulted): bump
 * it to scroll to top and refocus the first favorite (used for the HOME button).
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
    onLaunch: (AppEntry) -> Unit,
    onOpenAllApps: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenSection: (String) -> Unit = {},
    onHideItem: (String) -> Unit,
    resetSignal: Int = 0,
) {
    val context = LocalContext.current
    val sections = remember(apps, favorites, recents, appRows, showRecents) {
        val byPkg = apps.associateBy { it.packageName }
        fun resolve(pkgs: List<String>) = pkgs.mapNotNull { byPkg[it] }
        buildList {
            // Favorites only; the row ends in an "All apps" tile, the way to everything else.
            add(AppSection("favorites", "Apps", resolve(favorites)))
            if (showRecents) resolve(recents).takeIf { it.isNotEmpty() }?.let { add(AppSection("recent", "Recent", it)) }
            appRows.forEach { r -> resolve(r.packages).takeIf { it.isNotEmpty() }?.let { add(AppSection(r.id, r.name, it)) } }
        }
    }
    val prefs = remember { Prefs(context) }
    val feedOn = prefs.pref("feed.enabled", "false") == "true"
    val globalIcons = prefs.pref("apps.style", "icons") == "icons"
    val rowKeys = sections.map { it.id } + (if (feedOn) listOf("feed") else emptyList()) + rows.map { it.id } + "add-row" // the add tile is the list's last item
    // The rows get the State itself (never the value) and derive their own Boolean, so only the old and the new active row recompose.
    val focusedRowState = remember { mutableStateOf<String?>(null) }
    var focusedRow by focusedRowState
    val focusedIndex = rowKeys.indexOf(focusedRow).coerceAtLeast(0)
    val inContent = focusedIndex > 0
    val barScroll = parseBarScroll(prefs.pref("bar.scroll", "pinned"))
    var inBar by remember { mutableStateOf(false) }
    var barHeld by remember { mutableStateOf(false) } // inBar, but also while the bar sleeps: the wallpaper stays full screen
    val bar = barState(focusedIndex, inBar, parseBarHome(prefs.pref("bar.home", "expanded")), barScroll)
    val claudeOnPref = prefs.pref(PREF_CLAUDE_ON, "0") == "1"
    val claudeHost = prefs.pref(PREF_CLAUDE_HOST, "")
    val claudeToken = prefs.pref(PREF_CLAUDE_TOKEN, "")
    refreshWhileStarted(listOf(claudeOnPref, claudeHost, claudeToken), CLAUDE_POLL_MS) { ClaudeData.refresh(claudeOnPref, claudeHost, claudeToken) }
    val liveClaude by ClaudeData.sessions.collectAsState()
    val preview = if (BuildConfig.DEBUG || BuildConfig.ACTIVITY_PREVIEW) ClaudeFake.forMode(prefs.pref(PREF_CLAUDE_DEMO, "0")) else null
    val claudeSessions = preview ?: liveClaude
    var readingActivity by remember(resetSignal) { mutableStateOf(false) }
    // Hiding is temporary. Fresh requests for input always bring the sidebar back.
    val requests = claudeSessions.filter { it.state == com.crushlauncher.ui.widgets.ClaudeState.NeedsInput }.map { it.id to it.source }.toSet()
    var hiddenActivity by remember(claudeSessions.isEmpty(), requests) { mutableStateOf(false) }
    val claudeShow = rememberClaudeShow(if (hiddenActivity) emptyList() else claudeSessions, readingActivity)
    val claudeYield = claudeShow.progress
    val activityDim = animateFloatAsState(if (readingActivity) 0.32f else 0f, tween(180), label = "activity-dim")
    // Pinned: the compact island floats at the top while the rows scroll, so the keyline sits as if docked plus the island's top margin.
    val pinned = barScroll == BarScroll.Pinned && inContent
    val pinLift = if (pinned) (BarReserve - BarHeight) * barScale(LocalSizes.current.textScale) else 0.dp
    val docked = animateFloatAsState(if (bar == BarState.Docked || pinned) 1f else 0f, CrushMotion.snap(), label = "bar-docked") // read in draw only
    // Read in layout and draw only, so animating the area never recomposes Home.
    val open = animateFloatAsState(if (inContent) 0f else 1f, CrushMotion.snap(), label = "open-area")
    val channelSeen by remember { androidx.compose.runtime.derivedStateOf { open.value > 0.02f } } // the channel animates only while it shows
    val areaFocused = remember { mutableStateOf(false) }
    val reading = remember { mutableStateOf<FeedItem?>(null) }
    // Sleepy mode: set once nothing was pressed for a while at the top of Home; the apps and the news are faded out (see below).
    val asleep = remember { mutableStateOf(false) }
    val sleep = animateFloatAsState(if (asleep.value) 1f else 0f, tween(if (asleep.value) SLEEP_OUT_MS else SLEEP_IN_MS, easing = CrushMotion.Ease), label = "sleep") // read in draw only
    val articles = rememberArticles(areaFocused, reading) { open.value > 0.5f && !asleep.value }
    // The news focused: its counter and Read row pops in below the text, and the rows step down by its height. Read in layout only.
    val newsBelow = remember { mutableIntStateOf(0) }
    // While focus is on a content row, its card's colour is what the bar and the bottom glow follow; the wallpaper takes over again after.
    val screenOwner = remember { Any() }
    DisposableEffect(Unit) { onDispose { ScreenColors.clear(screenOwner) } }
    if (inContent && !inBar) LaunchedEffect(Ambient.color) { ScreenColors.publish(screenOwner, listOf(Ambient.color)) }
    else SideEffect { ScreenColors.clear(screenOwner) }
    val channelOn = rememberMusicChannel().value
    // Crossfades the wallpaper and the news both ways: in over the news when music starts, out over it once the pause hold is over.
    // Each side stays composed (the one leaving no longer focusable) until the other covers it. Flags derived: no recomposition per frame.
    val channelFade = animateFloatAsState(if (channelOn) 1f else 0f, tween(if (channelOn) CHANNEL_IN_MS else CHANNEL_FADE_MS, easing = CrushMotion.Ease), label = "channel-fade")
    val channelOnNow = rememberUpdatedState(channelOn)
    val channelStage by remember { derivedStateOf { channelOnNow.value || channelFade.value > 0.01f } }
    val channelCovers by remember { derivedStateOf { channelOnNow.value && channelFade.value > 0.99f } }
    val channelFocus = remember { mutableStateOf(false) }
    val channelReq = remember { FocusRequester() }
    val barReq = remember { FocusRequester() }
    val leaveActivity: () -> Unit = {
        readingActivity = false
        runCatching { barReq.requestFocus() }
    }
    val hubOnline by ClaudeData.online.collectAsState()
    LaunchedEffect(readingActivity, claudeSessions.isEmpty(), hubOnline) {
        if (readingActivity && claudeSessions.isEmpty() && !hubOnline) leaveActivity()
    }
    val newsReq = remember { FocusRequester() }
    val appsRow = remember { FocusRequester() } // the apps row as a whole: a request lands on the tile that had focus last
    // Full screen while the channel or the bar has focus, or Home sleeps; on the apps row the channel steps back so the row is in view.
    val grow = animateFloatAsState(if (channelOn && (channelFocus.value || inBar || barHeld || asleep.value)) 1f else 0f, CrushMotion.snap(), label = "channel-grow")
    var menuApp by remember { mutableStateOf<Pair<AppEntry, String>?>(null) } // the app and the row it was opened from
    var moving by remember { mutableStateOf<String?>(null) } // "row|package" of the tile in its moving state
    val moveLock = remember { Mutex() } // one move at a time, each on the stored list the last one wrote
    var menuItem by remember { mutableStateOf<ContentItem?>(null) }
    var menuRow by remember { mutableStateOf<RowInfo?>(null) }
    var barOpen by remember { mutableStateOf(false) } // the row menu bar is out (menuRow stays set a moment longer, while it slides away)
    val barShift = animateFloatAsState(if (barOpen) 1f else 0f, CrushMotion.snap(), label = "bar-shift")
    val barPx = with(LocalDensity.current) { BarWidth.toPx() }
    val barRow = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(resetSignal) { if (resetSignal > 0) { barOpen = false; menuRow = null; menuApp = null; menuItem = null; moving = null } } // HOME closes the bar and the menus
    val starts = remember { mutableMapOf<String, RowStart>() }
    fun startOf(id: String) = starts.getOrPut(id) { RowStart() }
    // "row|item" of the tile that last had focus. Not state, so moving focus does not recompose Home.
    val lastTile = remember { arrayOfNulls<String>(1) }
    var rescueRow by remember { mutableStateOf<String?>(null) }
    var rescueIdx by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    // Rows within two screens either side stay composed (and are composed ahead in idle frames): a row scrolled past is not torn
    // down and rebuilt with all its cards and images, which is what made holding UP/DOWN stutter. Home has a dozen rows or so.
    val listState = rememberLazyListState(cacheWindow = LazyLayoutCacheWindow(aheadFraction = 2f, behindFraction = 2f))
    val firstFavorite = remember { FocusRequester() }
    val rescue = remember { FocusRequester() }

    // Start curtain: opaque page colour over everything, lifted once (eased) when the first rows are composed and the music state is
    // known, or after CURTAIN_MAX_MS. Draw only, never takes input or focus; the fade-ins underneath jump to their end state meanwhile.
    var curtainOn by remember { mutableStateOf(!StartReveal.done) }
    val curtain = remember { Animatable(1f) }
    // 0..1 while the curtain lifts: the bar, the news and the rows rise into place one after another (see revealIn).
    val reveal = remember { Animatable(if (StartReveal.done) 1f else 0f) }
    val appsUp = rememberUpdatedState(apps.isNotEmpty()) // the app list has loaded (favorites may still be empty: the row then holds All apps)
    val musicSettled = Music.settled.collectAsState()
    // Read at the end of the curtain, not at its start: the rows and the music state arrive meanwhile.
    val rowsNow = rememberUpdatedState(rows)
    val firstRowApps = rememberUpdatedState(sections.firstOrNull()?.apps.orEmpty().take(14))
    if (curtainOn) LaunchedEffect(Unit) {
        withTimeoutOrNull(CURTAIN_MAX_MS) {
            snapshotFlow { appsUp.value && listState.layoutInfo.visibleItemsInfo.isNotEmpty() && musicSettled.value }.first { it }
        }
        // The first row's icons decoded before the lift: otherwise they pop in on a page that is already showing.
        withTimeoutOrNull(WARM_ICONS_MS) { com.crushlauncher.apps.warmAppTiles(context, firstRowApps.value) }
        // HWUI keeps compiled shaders on disk until the app is updated, so warm up once per version.
        val warmed = prefs.string("warm.version", "").first() == BuildConfig.VERSION_CODE.toString()
        // Shader warm-up, hidden by the curtain: one trip into the first content row and back. Otherwise the first DOWN after a
        // cold start froze ~200 ms while the GPU compiled the shaders of the focused card, its details and the rows' fade.
        if (!warmed) rowsNow.value.firstOrNull()?.let { r ->
            if (runCatching { startOf(r.id).requester.requestFocus() }.isSuccess) {
                delay(WARM_MS)
                // The next two rows as well (each composed and its images decoded once focus nears it): a cold start's first browse
                // otherwise pays for building and uploading them mid-move.
                for (next in rowsNow.value.drop(1).take(2)) {
                    if (runCatching { startOf(next.id).requester.requestFocus() }.isFailure) break
                    delay(WARM_NEXT_MS)
                }
                // Back to the top first: the apps row scrolled out of the list meanwhile, and a request to a row that is not there
                // does nothing (focus stayed on the content card, and OK then opened it).
                for (n in 0 until 60) { try { listState.scrollToItem(0); break } catch (e: CancellationException) { ensureActive(); awaitFrame() } }
                awaitFrame()
                runCatching { firstFavorite.requestFocus() }
                // The channel becomes a focus stop a few frames after the apps row has focus: ask until it has taken it.
                if (channelOnNow.value) for (n in 0 until 12) { awaitFrame(); if (channelFocus.value) break; runCatching { channelReq.requestFocus() } }
                delay(WARM_BACK_MS)
                prefs.setString("warm.version", BuildConfig.VERSION_CODE.toString())
            }
        }
        StartReveal.done = true
        coroutineScope {
            launch { reveal.animateTo(1f, tween(REVEAL_MS, easing = LinearEasing)) } // each part eases its own stretch of it
            curtain.animateTo(0f, tween(CURTAIN_FADE_MS, easing = CrushMotion.Ease))
        }
        curtainOn = false
        (context as? android.app.Activity)?.reportFullyDrawn()
    }
    // Once Home has settled: what the first content rows show on their first focus (the light's colour, the details' app icon),
    // worked out in the background now, so the first scroll down has nothing left to fetch.
    LaunchedEffect(rows.isNotEmpty()) {
        if (rows.isEmpty()) return@LaunchedEffect
        delay(WARM_DELAY_MS)
        for (r in rows.take(WARM_ROWS)) { val first = r.items.firstOrNull() ?: continue; warmGlow(context, first.imageUrl); com.crushlauncher.apps.warmAppIcon(context, first.appPackage) }
    }

    // A docked bar is in the way of the previous row's peek: the keyline drops below it.
    val rest = with(LocalDensity.current) { if (inContent) (Keyline - CrushSpace.L + (if (bar == BarState.Docked || pinned) DockShift + pinLift else 0.dp)).roundToPx() else 0 }
    // The list glides on one spring whose speed survives every retarget (as Android TV's grid does): holding UP/DOWN is one
    // continuous scroll instead of a stop and restart per row. Not state: a new target must not reset it.
    val glide = remember { FloatArray(1) } // px per second
    val holdLagPx = with(LocalDensity.current) { HOLD_LAG.toPx() }
    val held = remember { mutableStateOf(false) } // UP/DOWN held down: the rows skip their details until it is let go
    val lag = remember { FloatArray(1) } // px the focused row still has to travel to the keyline
    val gliding = remember { mutableStateOf(false) } // the list is moving: see quietSemantics
    // A screen reader (spoken or braille feedback) is on: then the rows' semantics always stay. Read once per Home.
    val reader = remember {
        context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
            ?.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_SPOKEN or android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_BRAILLE)
            ?.isNotEmpty() == true
    }
    // Not while a menu, an article or another window is open, a tile is being moved, or a screen reader is on. The key count is
    // collected, never read while composing: a key press must not recompose Home.
    val sleepAfter = sleepAfterMs(prefs.pref(SLEEP_PREF, "off"))
    val sleepKeys = remember { mutableIntStateOf(0) }
    val canSleep = sleepAfter != null && !readingActivity && !inContent && !reader && !curtainOn && moving == null && menuApp == null && menuItem == null && menuRow == null &&
        reading.value == null && androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(canSleep, sleepAfter, resetSignal) {
        asleep.value = false
        if (canSleep) snapshotFlow { sleepKeys.intValue }.collectLatest { delay(sleepAfter); asleep.value = true }
    }
    LaunchedEffect(focusedIndex, rest) {
        // Where the focused row is (px from the top); estimated from the rows in view when a fast hold has run ahead of them.
        fun at(): Int? {
            val info = listState.layoutInfo.visibleItemsInfo
            info.firstOrNull { it.index == focusedIndex }?.let { return it.offset }
            val first = info.firstOrNull() ?: return null
            val last = info.last()
            val pitch = info.sumOf { it.size } / info.size + listState.layoutInfo.mainAxisItemSpacing
            return if (focusedIndex > last.index) last.offset + (focusedIndex - last.index) * pitch else first.offset - (first.index - focusedIndex) * pitch
        }
        // This priority: the list's own focus handling must not cancel it. Steered every frame, not by a precomputed path: the row
        // above (closing its details) and the open area change height meanwhile. It lingers 30 frames at rest for late changes.
        listState.scroll(MutatePriority.PreventUserInput) {
            var last = withFrameNanos { it }
            var still = 0
            gliding.value = true
            while (still < 30) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1e9f).coerceIn(0f, 1f / 30f)
                last = now
                val e = ((at() ?: break) - rest).toFloat() // how far the row is from the keyline
                lag[0] = e
                val v = glide[0]
                if (abs(e) < 0.5f && abs(v) < 20f) { if (e != 0f) scrollBy(e); glide[0] = 0f; lag[0] = 0f; if (++still == 3) gliding.value = false; continue }
                if (still > 0) gliding.value = true
                still = 0
                // Critically damped (at rest as CrushMotion.snap(): stiffness 500).
                val k = if (held.value) GLIDE_K_HELD else GLIDE_K
                val nv = v + (-k * e - 2f * kotlin.math.sqrt(k) * v) * dt
                glide[0] = nv
                scrollBy(-nv * dt)
            }
        }
    }
    // BACK anywhere below the apps row, or in the bar, goes back to the top like HOME does (on the apps row it does nothing).
    var backTop by remember { mutableIntStateOf(0) }
    BackHandler(enabled = inContent || inBar) { backTop++ }
    // Initial focus, and again whenever HOME (or BACK, above) is pressed.
    LaunchedEffect(apps.isNotEmpty(), resetSignal, backTop) {
        if (apps.isEmpty()) return@LaunchedEffect
        if (resetSignal > 0 || backTop > 0) for (n in 0 until 60) { // refused while the row scroll above is running
            try { listState.scrollToItem(0); break } catch (e: CancellationException) { ensureActive(); awaitFrame() }
        }
        awaitFrame()
        // The apps row first: from a content row the channel is no focus stop yet (it only is on the apps row and above), and a
        // request to it would silently do nothing. Then the channel, once the apps row has focus and made it one.
        runCatching { firstFavorite.requestFocus() }
        if (channelOn) { awaitFrame(); awaitFrame(); runCatching { channelReq.requestFocus() } }
    }
    // Music starting while Home rests on the apps row: the channel takes the screen and the focus.
    // Gone, it reports no focus change: clear the flag, or music coming back would first fill the screen for a stale focus.
    // Paused: the wallpaper stays a while (the channel's hold), but the apps row comes up at once instead of waiting it out.
    val playingNow by remember { Music.nowPlaying.map { it?.isPlaying == true }.distinctUntilChanged() }.collectAsState(false)
    val pausedOut = remember { BooleanArray(1) } // the pause moved focus: play again (still there) gives the screen back to the wallpaper
    LaunchedEffect(playingNow) {
        if (!playingNow && channelFocus.value) { pausedOut[0] = true; runCatching { firstFavorite.requestFocus() } }
        else if (playingNow && pausedOut[0]) { pausedOut[0] = false; if (channelOn && focusedIndex == 0 && !inBar && !readingActivity) runCatching { channelReq.requestFocus() } }
    }
    LaunchedEffect(channelOn) { if (!channelOn) channelFocus.value = false; if (channelOn && focusedIndex == 0 && !inBar && !readingActivity) { awaitFrame(); runCatching { channelReq.requestFocus() } } }
    // Where every tile is, to find the focused one's slot once it is gone (hidden, unfavourited, uninstalled).
    // Detected while composing: by the time effects run, Compose has already parked focus somewhere else.
    val layout = remember(sections, rows, feedOn) {
        buildMap<String, Pair<String, Int>> {
            sections.forEach { s -> s.apps.forEachIndexed { i, a -> put("${s.id}|${a.packageName}", s.id to i) } }
            if (feedOn) put("feed|first", "feed" to 0)
            rows.forEach { r -> r.items.forEachIndexed { i, it -> put("${r.id}|${it.id}", r.id to i) } }
        }
    }
    LaunchedEffect(layout) { if (moving != null && moving !in layout) moving = null } // the tile was hidden or uninstalled
    val prevLayout = remember { arrayOf(layout) }
    val prevKeys = remember { arrayOf(rowKeys) }
    val lostSlot = lastTile[0]?.takeIf { it !in layout }?.let { prevLayout[0][it] }
    SideEffect {
        val oldKeys = prevKeys[0]
        prevLayout[0] = layout
        prevKeys[0] = rowKeys
        if (lostSlot != null) scope.launch {
            lastTile[0] = null
            // A whole row is gone: the row that slid into its place, else the one above. Focused row first, so the list scrolls there.
            val at = oldKeys.indexOf(lostSlot.first)
            val next = if (lostSlot.first in rowKeys) null
                else oldKeys.drop(at + 1).firstOrNull { it in rowKeys } ?: oldKeys.take(at).lastOrNull { it in rowKeys }
            if (next != null) focusedRow = next
            snapshotFlow { menuApp != null || menuItem != null || menuRow != null }.first { !it }
            delay(300) // the window regains focus after the menu closes, and Compose then picks its own fallback
            if (next != null) {
                awaitFrame(); awaitFrame()
                if (runCatching { startOf(next).requester.requestFocus() }.isFailure) runCatching { firstFavorite.requestFocus() }
                return@launch
            }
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
    fun HomeRow(info: RowInfo, content: @Composable (RowStart) -> Unit) {
        val key = info.id
        val start = startOf(key)
        val size = prefs.pref("row.size.$key", "")
        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec, LocalSizes provides rowSizes(size)) {
            // Only the active row (at the top, the apps row) is at full strength; the rest sit well back, so it stands out.
            val lit = remember(key, rowKeys) { derivedStateOf { focusedRowState.value == key || (rowKeys.indexOf(focusedRowState.value) <= 0 && key == rowKeys.firstOrNull()) } }
            val dim = animateFloatAsState(if (lit.value) 1f else 0.3f, CrushMotion.fade(), label = "row")
            val hasMenu = rowActions(info.kind).isNotEmpty()
            Box(
                (if (hasMenu) Modifier.rowMenuKey(start, { moving != null }) {
                    if (key == "feed") lastTile[0] = "feed|first"
                    barRow[0] = key
                    menuRow = info
                    barOpen = true
                } else Modifier).onFocusChanged { if (it.hasFocus) focusedRow = key }
                    .onGloballyPositioned { start.top.floatValue = it.positionInRoot().y }
                    .graphicsLayer { alpha = dim.value; compositingStrategy = CompositingStrategy.ModulateAlpha }, // dim each draw: no offscreen pass per row and frame
            ) {
                Column { content(start) }
                // In the margin, level with the middle of the first item.
                if (hasMenu) RowHint(start, Modifier.align(Alignment.TopStart).padding(start = CrushDims.ScreenPadding / 2 - 2.dp))
            }
        }
    }

    var wallImage by remember(wallpaper) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var newsImage by remember(articles?.item?.id, channelCovers) { mutableStateOf<android.graphics.Bitmap?>(null) }
    // Keep focus on the same tile. Animate only the drawing layers, never the list's scroll position.
    var appsFocused by remember { mutableStateOf(false) }
    val canRest = appsFocused && androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused &&
        !reader && !curtainOn && !channelStage && !barHeld && !readingActivity &&
        moving == null && menuRow == null && menuApp == null && menuItem == null
    val wakeKey = remember(canRest, resetSignal) { AppsWakeKey() }
    var inputTick by remember { mutableIntStateOf(0) }
    var appsAsleep by remember(canRest, resetSignal) { mutableStateOf(false) }
    LaunchedEffect(canRest, resetSignal, inputTick) {
        if (canRest) {
            delay(APPS_IDLE_MS)
            appsAsleep = true
        }
    }
    val idleProgress = animateFloatAsState(if (appsAsleep) 1f else 0f,
        tween(if (appsAsleep) 580 else 300, easing = CrushMotion.Ease), label = "apps-rest")
    BoxWithConstraints(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        val down = event.type == KeyEventType.KeyDown
        val wakeHome = asleep.value && !barHeld && !channelFocus.value
        val consume = wakeKey.consume(event.key, down, appsAsleep || wakeHome)
        if (down) {
            sleepKeys.intValue++
            asleep.value = false
        }
        if (canRest && down) {
            appsAsleep = false
            inputTick++
        }
        consume
    }) {
        WallpaperBackground(wallpaper, Modifier.fillMaxSize()) { wallImage = it }
        // Keeps dim text readable over a bright photo (darker where the rows are); both gradients are drawn dithered, so the dark page does not band.
        Box(Modifier.fillMaxSize().softLight().ditheredBackground(wallpaperScrim))
        RowsBackdrop(open)
        // Everything but the wallpaper slides right and steps back while the row menu bar is out; one layer, read at draw time.
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = barPx * barShift.value; alpha = 1f - 0.45f * barShift.value }) {
        ArticleImage(if (channelCovers) null else articles, open, Modifier.align(Alignment.TopEnd).graphicsLayer { alpha = 1f - sleep.value }.revealIn(reveal, 0.1f)) { newsImage = it }
        Column(Modifier.fillMaxSize()) {
            // The open area: one quiet article, below the space the compact live bar (drawn over this, last) reserves.
            // Its height is read in layout, so collapsing never recomposes Home.
            val screenHeight = this@BoxWithConstraints.constraints.maxHeight
            val barReserve = BarReserve * barScale(LocalSizes.current.textScale) // the bar grows with the text size
            val reserve = with(LocalDensity.current) { barReserve.roundToPx() }
            val normalArea = screenHeight * OpenAreaFraction + reserve
            Box(Modifier.fillMaxWidth().graphicsLayer { translationY = 62.dp.toPx() * idleProgress.value }
                .then(if (channelStage) Modifier else Modifier.clipToBounds()).drawWithContent {
                drawContent()
                // On the apps row the wallpaper runs on under the rows: a dark gradient behind the row keeps it readable.
                // Tied to the area's own fade: once the rows take over (open -> 0) it is gone, never a band with an edge.
                val a = if (channelStage) (1f - grow.value) * open.value * channelFade.value else 0f
                if (a > 0.01f) {
                    val top = size.height - AppsScrimRise.toPx()
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 1f to CrushColors.Background.copy(alpha = 0.9f), startY = top, endY = size.height + AppsScrimRise.toPx()),
                        topLeft = Offset(0f, top), size = Size(size.width, screenHeight + AppsScrimRise.toPx() * 2), alpha = a,
                    )
                }
            }.layout { m, c ->
                // With the music channel the area is the whole screen and the rows wait below the fold. On the apps row the slot
                // shrinks so the row comes into view, but the wallpaper keeps its full size and only drifts up at half the rows' pace.
                val normal = normalArea
                val slot = normal + (screenHeight - normal) * grow.value
                if (channelStage) {
                    val p = m.measure(Constraints.fixed(c.maxWidth, screenHeight))
                    layout(p.width, (slot * open.value).roundToInt()) { p.place(0, 0) } // the drift is the channel layer's own (below), never the news'
                } else {
                    val p = m.measure(Constraints.fixed(c.maxWidth, slot.roundToInt()))
                    layout(p.width, (slot * open.value).roundToInt()) { p.place(0, 0) }
                }
            }.graphicsLayer { alpha = open.value }) {
                Box {
                    val lost: () -> Unit = { scope.launch { awaitFrame(); runCatching { firstFavorite.requestFocus() } } }
                    // The news in its own slot-sized layer: in place from the first frame of the fade, whatever size the channel layer has.
                    if (!channelCovers) Box(Modifier.fillMaxWidth().graphicsLayer { alpha = 1f - sleep.value }.revealIn(reveal, 0.18f).clipToBounds().layout { m, c ->
                        val p = m.measure(Constraints.fixed(c.maxWidth, normalArea.roundToInt()))
                        layout(p.width, p.height) { p.place(0, 0) }
                    }.padding(top = barReserve)) {
                        OpenArea(articles, { areaFocused.value = it }, { reading.value = it }, focusable = !inContent && !channelOn, onLost = lost, self = newsReq, up = barReq, down = appsRow, below = newsBelow)
                    }
                    // The channel runs edge to edge, under the bar, and fades out on top of the news.
                    if (channelStage) Box(Modifier.fillMaxSize().revealIn(reveal, 0.1f, rise = false).graphicsLayer {
                        val f = channelFade.value
                        alpha = f
                        scaleX = 1f + 0.03f * (1f - f); scaleY = scaleX // settles in from a touch larger
                        // On the apps row the wallpaper drifts up at half the rows' pace (it keeps its full size).
                        translationY = -(screenHeight - normalArea) * (1f - grow.value) * ChannelParallax
                    }) {
                        CompositionLocalProvider(com.crushlauncher.media.LocalAnimate provides channelSeen) { MusicChannel(focusable = channelOn && !inContent, onLost = lost, requester = channelReq, onFocus = { channelFocus.value = it }, onDown = { runCatching { appsRow.requestFocus() } }, onUp = { runCatching { barReq.requestFocus() } }, feather = { 1f - grow.value }) }
                    }
                }
            }
            // The one bottom glow: a zero-height sibling between the open area and the rows that draws up over the whole screen, so it sits
            // above the channel's wallpaper and below the rows' content, and simply goes on when focus moves.
            Box(Modifier.layout { m, c ->
                val p = m.measure(Constraints.fixed(c.maxWidth, screenHeight))
                layout(0, 0) { p.place(0, -(((screenHeight * OpenAreaFraction + reserve) + (screenHeight - (screenHeight * OpenAreaFraction + reserve)) * grow.value) * open.value).roundToInt()) }
            }) { MusicBackdrop(Modifier.fillMaxSize(), strength = { 0.5f + 0.5f * open.value }) } // half as bright over the content rows
            CompositionLocalProvider(LocalBringIntoViewSpec provides NoFocusScroll) { LazyColumn(
                state = listState,
                modifier = Modifier.yieldTo(claudeYield).fillMaxWidth().weight(1f).graphicsLayer {
                    translationY = 96.dp.toPx() * idleProgress.value
                    alpha = (1f - idleProgress.value) * (1f - sleep.value)
                }.revealIn(reveal, 0.32f).onPreviewKeyEvent { e ->
                    if (e.key != Key.DirectionUp && e.key != Key.DirectionDown) return@onPreviewKeyEvent false
                    val n = e.nativeKeyEvent
                    when {
                        e.type == KeyEventType.KeyUp -> { held.value = false; false }
                        e.type != KeyEventType.KeyDown -> false
                        n.repeatCount == 0 -> false
                        // A hold stops at the apps row: the news and the bar above it take a fresh press.
                        e.key == Key.DirectionUp && focusedIndex == 0 -> true
                        // A repeat moves on only once the list has (nearly) caught up: focus never runs off screen ahead of
                        // the scroll, and the pace is whatever the TV can draw. The repeats in between are swallowed.
                        else -> { held.value = true; abs(lag[0]) > holdLagPx }
                    }
                }.layout { m, c ->
                    // Taller than the room left (the rows are composed and focusable even when the channel fills the screen),
                    // and lifted by the lap while the area shows, so the first row sits on the area's faded bottom.
                    val lap = RowsLap.roundToPx()
                    val h = maxOf(c.maxHeight, screenHeight / 2) + lap
                    val p = m.measure(c.copy(minHeight = h, maxHeight = h))
                    // No lap with the music channel: the first row's title stays fully below the screen.
                    layout(p.width, c.maxHeight) { p.place(0, (-lap * open.value * (1f - grow.value)).roundToInt() + newsBelow.intValue) }
                }.fadeEdges({ 1f - open.value }, { docked.value }, pinLift, claudeYield).quietSemantics(gliding, !reader),
                verticalArrangement = Arrangement.spacedBy(CrushDims.RowGap - 12.dp), // tighter than RowGap: the rows' own top padding grew by 8 dp (air under the title)
                // The bottom padding lets even the last row reach the keyline.
                contentPadding = PaddingValues(top = CrushSpace.L, bottom = this@BoxWithConstraints.maxHeight),
            ) {
                items(sections, key = { it.id }, contentType = { "apps" }) { section ->
                    val top = section === sections.first()
                    val kind = when (section.id) { "favorites" -> RowKind.Favorites; "recent" -> RowKind.Recent; else -> RowKind.Custom }
                    val active = rowActive(focusedRowState, section.id)
                    HomeRow(RowInfo(section.id, kind, section.title)) { start ->
                        val icons = when (prefs.pref("row.style.${section.id}", "")) { "icons" -> true; "cards" -> false; else -> globalIcons }
                        RowTitle(section.title, active.value && !inBar && !barHeld && !channelFocus.value && !areaFocused.value) // the row stays "active" while focus is above it
                        LazyRow(
                            state = rememberLazyListState(prefetchStrategy = remember { LazyListPrefetchStrategy(NestedCards) }),
                            modifier = Modifier.activeRow(active.value).then(if (top) Modifier.focusRequester(appsRow)
                                .onFocusChanged { appsFocused = it.hasFocus } else Modifier).focusRestorer(),
                            // top: air under the title for the enlarged card; icon tiles keep that room themselves. On the apps row it moves
                            // below instead, so the rows underneath stay where they were (off screen).
                            contentPadding = PaddingValues(start = CrushDims.ScreenPadding, end = CrushDims.ScreenPadding, top = if (icons) 0.dp else CrushSpace.S + 8.dp,
                                bottom = CrushSpace.S + if (top) AppsRowExtra + (if (icons) CrushSpace.S + 8.dp else 0.dp) else 0.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (icons) CrushSpace.S else CrushSpace.M),
                        ) {
                            itemsIndexed(section.apps, key = { _, a -> a.packageName }, contentType = { _, _ -> "app" }) { i, app ->
                                val id = "${section.id}|${app.packageName}"
                                val isMoving = moving == id
                                // Tiles grow to the right: each sits above its right neighbour. A moving one sits above both, arrows and all.
                                var mod: Modifier = Modifier.zIndex(if (isMoving) 1f else -i.toFloat())
                                if (isMoving) {
                                    val bring = remember { BringIntoViewRequester() }
                                    LaunchedEffect(i) { bring.bringIntoView() } // keep it in view as it travels
                                    // The menu has just closed: focus is not guaranteed on the tile, so ask for it. Losing it later ends the move.
                                    val req = remember { FocusRequester() }
                                    val had = remember { BooleanArray(1) }
                                    LaunchedEffect(Unit) { repeat(10) { awaitFrame(); if (!had[0]) runCatching { req.requestFocus() } } }
                                    val shown = section.apps.mapTo(HashSet()) { it.packageName }
                                    mod = mod.focusRequester(req).onFocusChanged { if (it.hasFocus) had[0] = true else if (had[0]) moving = null }
                                        .bringIntoViewRequester(bring).moving(i > 0, i < section.apps.lastIndex,
                                        if (icons) 0.2f else 0f, if (icons) 0.2f else CrushFocus.CardScale - 1f, { d -> // icons grow from their centre, cards from their left edge
                                        scope.launch {
                                            moveLock.withLock {
                                                val pkg = app.packageName
                                                if (section.id == "favorites") prefs.setFavorites(moveAmong(prefs.favorites.first(), shown, pkg, d))
                                                else prefs.setAppRows(prefs.appRows.first().map { if (it.id == section.id) it.copy(packages = moveAmong(it.packages, shown, pkg, d)) else it })
                                            }
                                        }
                                    }) { moving = null }
                                }
                                if (top && i == 0) mod = mod.focusRequester(firstFavorite)
                                if (i == 0) mod = mod.rowStart(start)
                                if (section.id == rescueRow && i == rescueIdx.coerceAtMost(section.apps.lastIndex)) {
                                    mod = mod.focusRequester(rescue)
                                }
                                if (icons) AppIconTile(app, { onLaunch(app) }, { menuApp = app to section.id }, { lastTile[0] = id }, mod, active.value)
                                else AppTile(app, { onLaunch(app) }, { menuApp = app to section.id }, { lastTile[0] = id }, mod, active.value)
                            }
                            if (top) item(key = "all-apps", contentType = "app") {
                                // With no favorites yet it is the row's only tile, so it takes the row's entry point.
                                val mod = if (section.apps.isEmpty()) Modifier.focusRequester(firstFavorite).rowStart(start) else Modifier
                                if (section.apps.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CrushSpace.M)) {
                                    AllAppsTile(icons, onOpenAllApps, mod, active.value)
                                    Text("Hold OK on any app in All apps to add it here", fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1)
                                } else AllAppsTile(icons, onOpenAllApps, mod, active.value)
                            }
                        }
                    }
                }
                if (feedOn) item(key = "feed", contentType = "feed") {
                    val active = rowActive(focusedRowState, "feed")
                    HomeRow(RowInfo("feed", RowKind.Feed, "News")) { start ->
                        val details = prefs.pref("row.details.feed", "true") == "true"
                        FeedSection(active = active.value, details = details, firstChip = Modifier.rowStart(start), firstCard = Modifier.rowStart(start, start.card))
                    }
                }
                items(rows, key = { it.id }, contentType = { "content" }) { row ->
                    val kind = if (row.id == "tv-watch-next") RowKind.WatchNext else RowKind.Channel
                    // Continue watching mixes apps, so it has no single icon.
                    val appPkg = row.items.firstOrNull()?.appPackage?.takeIf { kind == RowKind.Channel }
                    val active = rowActive(focusedRowState, row.id)
                    HomeRow(RowInfo(row.id, kind, row.title, appPkg)) { start ->
                        val on = active.value
                        val details = prefs.pref("row.details.${row.id}", "true") == "true"
                        var focused by remember { mutableStateOf<ContentItem?>(null) } // read only inside RowDetails
                        RowTitle(row.title, on)
                        val ratios = row.items.map { it.ratio }
                        val cardH = rowHeight(ratios, LocalSizes.current.card) // one height per row; each card's width follows its own shape
                        val focusScale = if (rowFactor(ratios) >= PORTRAIT_ROW) 1.15f else CrushFocus.CardScale
                        val images = rememberCardImages()
                        val keyline = remember { KeylineFocus() }
                        // While UP/DOWN is held the rows keep their size: only the row it stops on grows (no heights changing mid-scroll).
                        KeylineRow(cardH * (ratios.lastOrNull() ?: DEFAULT_RATIO), active = on && !held.value, focus = keyline) {
                            itemsIndexed(row.items, key = { _, it -> it.id }, contentType = { _, _ -> "card" }) { i, item ->
                                val id = "${row.id}|${item.id}"
                                val isRescue = row.id == rescueRow && i == rescueIdx.coerceAtMost(row.items.lastIndex)
                                ContentCard(
                                    item,
                                    cardH,
                                    focusScale,
                                    images,
                                    context,
                                    // Cards grow to the right: each sits above its right neighbour, so one shrinking back is never covered.
                                    (if (i == 0) Modifier.rowStart(start) else Modifier).then(keyline.item(i)).zIndex(-i.toFloat()).let { if (isRescue) it.focusRequester(rescue) else it },
                                    onLongClick = { if (item.id.startsWith("tv:")) menuItem = item },
                                ) {
                                    lastTile[0] = id
                                    focused = item
                                }
                            }
                        }
                        val shape = remember(row.items) { detailLines(row.items.map { Details(it.title, metaLine(it.subtitle, it.time, row.title), it.description, it.appPackage) }) }
                        RowDetails(on && details && !held.value, shape, detailsGap(cardH, focusScale)) { focused?.let { Details(it.title, metaLine(it.subtitle, it.time, row.title), it.description, it.appPackage) } }
                        Spacer(Modifier.height(6.dp)) // extra air to the next content row (the list spacing stays put for the apps row)
                    }
                }
                item(key = "add-row", contentType = "add") {
                    // A quiet tile after the last row; it is a row of its own for the keyline scroll (rowKeys ends with it).
                    CrushCard(
                        onClick = { onOpenSection("rows/add") },
                        modifier = Modifier.padding(start = CrushDims.ScreenPadding).width(150.dp).height(44.dp)
                            .onFocusChanged { if (it.hasFocus) { focusedRow = "add-row"; Ambient.color = CrushColors.Accent } },
                        glow = CrushColors.Accent,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("+ Add row", fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1)
                        }
                    }
                }
            } }
        }
        // One quiet glass island: time and weather | music | tickers | actions. Expanded at home, docked or hidden further down.
        CompositionLocalProvider(LocalForceStack provides claudeShow.mounted.value) {
        LiveBar(bar, barScroll, onOpenSettings, onOpenUpdates, onOpenSection, { inBar = it }, Modifier.align(Alignment.TopStart).revealIn(reveal, 0f).yieldTo(claudeYield), barReq, onFocusHeld = { barHeld = it },
            onActivity = if (claudeSessions.isNotEmpty()) ({ hiddenActivity = false; readingActivity = true }) else null) {
            when { // the news is the next stop down, as the channel is; below the apps row those are gone, and the row under the bar is next
                inContent -> FocusRequester.Default
                channelOn -> channelReq
                articles != null -> newsReq
                else -> appsRow
            }
        }
        }
        }
        if (claudeShow.mounted.value) {
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = activityDim.value) })
            val image = if (channelCovers) null else (if (inContent) null else newsImage) ?: wallImage
            ClaudePanel(claudeShow, readingActivity, leaveActivity, Modifier.align(Alignment.TopEnd).revealIn(reveal, 0f), image, prefs) {
                leaveActivity()
                hiddenActivity = true
            }
        }
        menuRow?.let { info ->
            RowMenu(
                info, barOpen, { barRow[0]?.let { startOf(it).mid.floatValue } ?: 0f }, constraints.maxHeight, appRows, rows.map { it.id }.filter { it.startsWith("tv-channel-") },
                Modifier.align(Alignment.TopStart),
            ) { removed ->
                barOpen = false
                scope.launch {
                    // A removed row is handled by the rescue above; otherwise focus goes back to the entry point the menu was opened from.
                    if (!removed) {
                        val s = startOf(info.id)
                        // Until the row really holds focus: a request can land before the row is attached again (a size or style change rebuilds it).
                        repeat(4) { if (!s.focused) { awaitFrame(); if (runCatching { s.last.requestFocus() }.isFailure) runCatching { s.requester.requestFocus() } } }
                    }
                    delay(250) // the bar slides away first
                    if (!barOpen) menuRow = null
                }
            }
        }
        if (curtainOn) StartSkeleton({ curtain.value }) // Home's shapes on the curtain, so the wait is not a blank page
    }

    menuApp?.let { (app, rowId) ->
        // Favorites and the user's own rows can be reordered (Recent keeps its own order).
        val movable = rowId != "recent" && (sections.firstOrNull { it.id == rowId }?.apps?.size ?: 0) > 1
        AppMenu(app, if (movable) ({ moving = "$rowId|${app.packageName}" }) else null, appRows.firstOrNull { it.id == rowId }) { menuApp = null }
    }
    menuItem?.let { item ->
        CrushDialog(item.title, { menuItem = null }) {
            DialogGap()
            DialogRow("Hide", destructive = true, icon = CrushIcons.Hide) { onHideItem(item.id); menuItem = null }
        }
    }
}

/** A stored string setting. The flow is remembered: a fresh one per recomposition would restart the collection every time. */
@Composable
private fun Prefs.pref(key: String, default: String): String = remember(key) { string(key, default) }.collectAsState(default).value

/** Whether row [id] is the focused one; read it where it is needed, and only that scope recomposes when the answer flips. */
@Composable
private fun rowActive(focusedRow: State<String?>, id: String): State<Boolean> = remember(id) { derivedStateOf { focusedRow.value == id } }

/**
 * While [moving] (and [allowed]: no screen reader is on) the rows' semantics are left out. With any accessibility service
 * enabled (the Shield's button remapper is one) Compose walks the whole semantics tree about every 100 ms while things move,
 * ~12 ms on the Shield: a dropped frame each time. The tree is back as soon as the list settles. Toggled without recomposing.
 */
private fun Modifier.quietSemantics(moving: State<Boolean>, allowed: Boolean) = if (allowed) this then QuietSemanticsElement(moving) else this

private data class QuietSemanticsElement(val moving: State<Boolean>) : ModifierNodeElement<QuietSemanticsNode>() {
    override fun create() = QuietSemanticsNode(moving)
    override fun update(node: QuietSemanticsNode) { node.moving = moving; node.onObservedReadsChanged() }
}

private class QuietSemanticsNode(var moving: State<Boolean>) : Modifier.Node(), SemanticsModifierNode, ObserverModifierNode {
    private var quiet = false
    override val shouldClearDescendantSemantics get() = quiet
    override fun SemanticsPropertyReceiver.applySemantics() = Unit
    override fun onAttach() = onObservedReadsChanged()
    override fun onObservedReadsChanged() = observeReads { val q = moving.value; if (q != quiet) { quiet = q; invalidateSemantics() } }
}

/**
 * Start reveal: fades in and rises 14 dp into place over its stretch of [reveal] (from [start], [REVEAL_SPAN] long, eased),
 * so the parts come in one after another where the skeleton showed them. Identity once done. Read in draw only.
 */
private fun Modifier.revealIn(reveal: Animatable<Float, *>, start: Float, rise: Boolean = true) = graphicsLayer {
    val p = FastOutSlowInEasing.transform(((reveal.value - start) / REVEAL_SPAN).coerceIn(0f, 1f))
    alpha = p
    if (rise) translationY = (1f - p) * 14.dp.toPx()
}

/** The eyebrow title of a row; the active row's is full strength. */
@Composable
private fun RowTitle(text: String, active: Boolean) {
    Text(text, Modifier.padding(start = CrushDims.ScreenPadding, bottom = 2.dp), fontSize = CrushType.Label, fontWeight = FontWeight.Medium, color = if (active) CrushColors.Text else CrushColors.TextDim, maxLines = 1)
}

/**
 * Gap from the scaled focused card's bottom edge to the details title: [DETAILS_GAP] whatever the row's card height. The card
 * grows around its vertical centre, so it overflows by (scale-1)/2 of its height (both times the active row's own scale); the row's
 * bottom padding already covers part of that.
 */
private fun detailsGap(cardH: Dp, focusScale: Float): Dp =
    (DETAILS_GAP + cardH * ((focusScale - 1f) / 2f * ACTIVE_ROW) - ROW_BOTTOM_PAD.dp * ACTIVE_ROW).coerceAtLeast(0.dp)

private val DETAILS_GAP = 13.dp

/** Rows fade out at the top (the row above the keyline, which ends before it) and at the bottom (the rows peeking in) instead of being cut off. */
/** The apps row keeps its own, wider gap to the content rows below: on the apps row they stay further off screen. */
private val AppsRowExtra = 4.dp

private fun Modifier.fadeEdges(peek: () -> Float, dock: () -> Float, lift: Dp, sidebar: androidx.compose.runtime.State<Float>) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val d = dock().coerceIn(0f, 1f) // a docked bar covers the top: nothing shows under it, the fade ends below it
        val clear = (16.dp + (BarHeight + lift - 16.dp) * d).toPx() / size.height // nothing of a half-cut title shows
        val top = (24.dp + 88.dp * peek().coerceIn(0f, 1f) + (DockShift + lift) * d).toPx() / size.height
        val bottom = 1f - BottomFade.toPx() / size.height
        val mask = Brush.verticalGradient(0f to Color.Transparent, clear to Color.Transparent, top to Color.Black, bottom to Color.Black, 1f to Color.Transparent)
        val end = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = size.width - 36.dp.toPx(), endX = size.width)
        onDrawWithContent {
            drawContent()
            drawRect(mask, blendMode = BlendMode.DstIn)
            if (sidebar.value > 0f) drawRect(end, alpha = sidebar.value, blendMode = BlendMode.DstOut)
        }
    }

/** A soft pool of accent light in the top right, drawn once per size: the page is never flat black. */
private fun Modifier.softLight() = drawWithCache {
    val b = Brush.radialGradient(listOf(CrushColors.Accent.copy(alpha = 0.07f), CrushColors.Accent.copy(alpha = 0f)), Offset(size.width * 0.8f, size.height * 0.1f), size.width * 0.55f)
    onDrawBehind { drawDitheredRect(b) }
}

private val tileFill =Brush.linearGradient(listOf(CrushColors.SurfaceHigh, CrushColors.Surface))

/**
 * Just the image: its title is in the details under the row (and the card's description, for accessibility). An art-less
 * item is one typographic tile instead: the app name as a small eyebrow, the title under it.
 */
@Composable
private fun ContentCard(item: ContentItem, height: Dp, focusScale: Float, images: CardImages, context: Context, modifier: Modifier, onLongClick: () -> Unit, onFocused: () -> Unit) {
    val width = height * item.ratio
    val small = width < 130.dp // the tile text has to fit a 120 dp card
    var focused by remember { mutableStateOf(false) }
    val glow = if (focused) rememberGlow(item.imageUrl) else CrushColors.Accent // the colour is only looked up for the focused card
    CrushCard(
        glow = glow,
        focusScale = focusScale,
        onClick = { startIntent(context, item) },
        onLongClick = onLongClick,
        modifier = modifier.height(height).width(width).semantics { contentDescription = item.title }
            .onFocusChanged { focused = it.hasFocus; if (it.hasFocus) onFocused() },
    ) {
        if (item.imageUrl != null) {
            AsyncImage(
                remember(item.imageUrl, images) { images.request(item.imageUrl) }, null, Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(Modifier.fillMaxSize().background(tileFill))
            // The card's description is the title: the tile text is not announced again.
            item.subtitle?.let {
                Text(it, style = CrushType.Source, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.TopStart).padding(CrushSpace.S + 2.dp).clearAndSetSemantics { })
            }
            Text(
                item.title, fontSize = if (small) CrushType.Caption else CrushType.Label, fontWeight = FontWeight.Medium, maxLines = if (small) 2 else 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(CrushSpace.S + 2.dp).clearAndSetSemantics { },
            )
        }
        item.progress?.let {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(it.coerceIn(0f, 1f)).background(CrushColors.Accent))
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
