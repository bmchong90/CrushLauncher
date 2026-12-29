package com.crushlauncher.ui.widgets

import androidx.compose.ui.focus.FocusDirection
import com.crushlauncher.ui.theme.LocalSizes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import com.crushlauncher.ui.theme.CrushType
import kotlinx.coroutines.launch
import com.crushlauncher.media.LocalMusicGlow
import com.crushlauncher.media.Music
import com.crushlauncher.media.rememberMusicGlow
import com.crushlauncher.media.liquidGlass
import com.crushlauncher.media.musicHalo
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.update.UpdateState
import com.crushlauncher.update.Updater
import androidx.compose.runtime.collectAsState
import kotlin.math.roundToInt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.home.IDLE_FADE_MS
import com.crushlauncher.ui.home.wakeSwallows
import kotlinx.coroutines.delay

/** Padding of every stop above and below its lines; the bar adds [BarInset] outside it. */
private val StopPad = 6.dp
private val BarInset = 8.dp
private val CompactH = StripGrid.Compact + (StopPad + BarInset) * 2
private val ExpandedH = StripGrid.Full + (StopPad + BarInset) * 2
private val BarTop = CrushSpace.M

/** What the open area reserves at the top of Home so the compact, floating bar never covers its content. */
val BarReserve = BarTop + CompactH

/** How much the bar grows with the text size: half as much, so four tickers still fit beside the weather. */
fun barScale(textScale: Float) = (1f + textScale) / 2f

/** The compact bar's height: a docked bar covers this much of the top. */
val BarHeight = CompactH

/** One text line of the strip's shared grid: [baseline] is the distance from the line's top to its text baseline. */
class StripLine(val height: Dp, val baseline: Dp)

/**
 * The four text lines every group in the bar shares, so baselines match across time, music and tickers. Lines 1-2 are the
 * compact bar; lines 3-4 are only revealed while it is expanded (the bar then just grows downwards). Groups always lay
 * all four out, so their width and the position of lines 1-2 are the same in both states.
 */
object StripGrid {
    val Line1 = StripLine(24.dp, 19.dp)
    val Line2 = StripLine(18.dp, 13.dp)
    val Line3 = StripLine(26.dp, 19.dp)
    val Line4 = StripLine(18.dp, 13.dp)
    val Compact = Line1.height + Line2.height
    val Full = Compact + Line3.height + Line4.height
}

/** Puts a text's baseline on [line]'s baseline and gives it the line's height. */
fun Modifier.onLine(line: StripLine) = paddingFromBaseline(top = line.baseline, bottom = line.height - line.baseline)

/** For a non-text item (icon, button) sharing [line]: centred on the line's height. */
fun Modifier.onLineCentered(line: StripLine) = height(line.height).wrapContentHeight(Alignment.CenterVertically)

enum class BarState { Expanded, Compact, Docked, Hidden }
enum class BarHome { Expanded, Compact }
enum class BarScroll { DockThenHide, StayDocked, Hide, Pinned }

fun parseBarHome(raw: String?) = if (raw == "compact") BarHome.Compact else BarHome.Expanded
fun parseBarScroll(raw: String?) = when (raw) { "stay" -> BarScroll.StayDocked; "hide" -> BarScroll.Hide; "dock" -> BarScroll.DockThenHide; else -> BarScroll.Pinned }

/**
 * Where the bar is for the focused row ([focusedIndex] 0 is the first row, the article and the bar itself). At the top it is
 * in its home state (a compact home still expands while focus is [inBar]); on the second row it docks (or hides), below
 * that it hides unless it stays docked. [inBar] cannot be true below the first row: a docked bar takes no focus.
 */
fun barState(focusedIndex: Int, inBar: Boolean, home: BarHome, scroll: BarScroll): BarState = when {
    focusedIndex <= 0 -> if (home == BarHome.Expanded || inBar) BarState.Expanded else BarState.Compact
    scroll == BarScroll.Pinned -> BarState.Compact // never docks or hides: the compact island stays put
    scroll == BarScroll.Hide -> BarState.Hidden
    focusedIndex == 1 || scroll == BarScroll.StayDocked -> BarState.Docked
    else -> BarState.Hidden
}

/** The strip's shared state: expanded or not, whether it takes focus, and the last stop that had focus. */
class StripState {
    var expanded by mutableStateOf(false)
    var focusable = true
    var extra: State<Float> = mutableStateOf(0f) // 0..1, rises a moment after expanding: the alpha of lines 3-4
    var grow: State<Float> = mutableStateOf(0f) // 0..1, the bar's own expansion
    var openSection: (String) -> Unit = {}
    var openWeather: () -> Unit = {}
    /** True while focus is on the music stop or its buttons: the buttons are only reachable from there, so DOWN from any other stop leaves the strip. */
    var inMusic = false
    /** No key for [IDLE_FADE_MS] with focus in the bar: the focused stop keeps focus but shows no highlight until the next key. */
    var asleep by mutableStateOf(false)
    /** Where DOWN out of the bar lands (the channel or the first row); set by LiveBar. */
    var down: () -> FocusRequester = { FocusRequester.Default }
    /** The tickers group is shown (pref `tickers.show`); off, only the music group and the buttons remain. */
    var tickers by mutableStateOf(true)
    internal var last: String? = null
    internal val stops = HashMap<String, FocusRequester>()
}

val LocalStrip = staticCompositionLocalOf { StripState() }

/** Lines 3-4 of a group: a plain fade, no movement (see [StripState.extra] for the timing). */
fun Modifier.stripExtra(strip: StripState) = graphicsLayer { alpha = strip.extra.value }

/**
 * One focus stop of the strip: a soft fill when focused, no stroke. [track] stops are what UP from the article lands on
 * (the last used one); the others (the player buttons) only take focus while the music stop has it. [grows] stops
 * fill only lines 1-2 while the bar is compact.
 */
@Composable
fun StripStop(
    id: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    track: Boolean = true,
    padding: Dp = 8.dp,
    grows: Boolean = true,
    expandedOnly: Boolean = false,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val strip = LocalStrip.current
    val source = remember { MutableInteractionSource() }
    val focused = source.collectIsFocusedAsState().value && !strip.asleep // asleep: shown as unfocused
    val fill by animateColorAsState(if (focused) Color.White.copy(alpha = 0.12f) else Color.Transparent, CrushMotion.fade(120), label = "stop")
    val requester = remember { FocusRequester() }
    if (track) DisposableEffect(id) {
        strip.stops[id] = requester
        onDispose { strip.stops.remove(id); if (strip.last == id) strip.last = null }
    }
    Box(
        modifier.focusProperties {
            canFocus = strip.focusable && (!expandedOnly || strip.expanded || strip.asleep) && (track || (strip.inMusic && (strip.expanded || strip.asleep))) // asleep: the bar shrinks, but its focused stop keeps focus
            if (!track) down = strip.down() // the music card's bottom row leaves the bar, not via the wallpaper button beside it
        }
            .drawBehind {
                val h = if (grows) lerp((StripGrid.Compact + StopPad * 2).toPx(), size.height, strip.grow.value) else size.height
                drawRoundRect(fill, size = Size(size.width, h), cornerRadius = CornerRadius(16.dp.toPx()))
            }
            .focusRequester(requester)
            .onFocusChanged { if (track && it.hasFocus) strip.last = id }
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = padding, vertical = if (padding == 0.dp) 0.dp else StopPad),
        content = { content(focused) },
    )
}

/** A round icon stop. [quiet] (All apps, Settings): a small dim glyph that only lights up on focus. [badge]: a small accent dot. */
@Composable
fun StripIcon(id: String, icon: ImageVector, description: String, onClick: () -> Unit, track: Boolean = true, size: Dp = 40.dp, quiet: Boolean = false, badge: Boolean = false, expandedOnly: Boolean = false, modifier: Modifier = Modifier) {
    StripStop(id, onClick, modifier.size(size), track, padding = 0.dp, grows = false, expandedOnly = expandedOnly) { focused ->
        val tint by animateColorAsState(if (!quiet || focused) CrushColors.Text else CrushColors.Text.copy(alpha = 0.45f), CrushMotion.fade(120), label = "icon-tint") // quiet: quaternary until focused
        Icon(icon, description, Modifier.align(Alignment.Center).size(if (quiet) 17.dp else size * 0.55f), tint = tint)
        if (badge) Box(Modifier.align(Alignment.Center).offset(7.dp, (-7).dp).size(7.dp).background(CrushColors.Accent, CircleShape))
    }
}

const val PREF_UPDATE_DISMISSED = "update.dismissed"

/**
 * "Update to vX" pill plus a dismiss stop, shown while a newer version is found and not dismissed (dismissal is per version).
 * Docked it shrinks to the dot. Both are ordinary strip stops; dismissing moves focus to Settings first.
 */
@Composable
private fun UpdateReminder(docked: Boolean, onOpenUpdates: () -> Unit) {
    val context = LocalContext.current
    val strip = LocalStrip.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(context) }
    val dismissed by remember { prefs.string(PREF_UPDATE_DISMISSED, "") }.collectAsState("")
    val s = Updater.state.collectAsState().value
    var version by remember { mutableStateOf<String?>(null) } // kept through Downloading, which does not carry it
    when (s) {
        is UpdateState.Available -> version = s.version
        is UpdateState.Ready -> version = s.version
        UpdateState.UpToDate -> version = null
        else -> {}
    }
    val v = version ?: return
    if (v == dismissed || s is UpdateState.Failed) return
    val downloading = s as? UpdateState.Downloading
    val label = when {
        downloading != null -> "Updating ${(downloading.progress * 100).toInt()}%"
        s is UpdateState.Installing -> "Installing…"
        else -> "Update to v$v"
    }
    val idle = s is UpdateState.Available || s is UpdateState.Ready
    StripStop("update", {
        if (idle && Updater.canInstall(context)) Updater.downloadAndInstall(context) else onOpenUpdates() // no permission yet: the update screen explains it
    }, Modifier.height(30.dp), padding = if (docked) 8.dp else 10.dp, grows = false) { focused ->
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(CrushColors.Accent, CircleShape))
            if (!docked) Text(label, fontSize = CrushType.Label, color = if (focused) CrushColors.Text else CrushColors.Text.copy(alpha = 0.75f), maxLines = 1)
        }
    }
    if (!docked && idle) StripStop("update-x", {
        strip.stops["settings"]?.requestFocus()
        scope.launch { prefs.setString(PREF_UPDATE_DISMISSED, v) }
    }, Modifier.size(24.dp), padding = 0.dp, grows = false) { focused ->
        Text("×", Modifier.align(Alignment.Center), fontSize = CrushType.Label, color = if (focused) CrushColors.Text else CrushColors.Text.copy(alpha = 0.45f))
    }
}

/** Music wallpaper on/off (pref `music.channel`, same as Settings). Expanded bar only: faded in with the extra lines, not focusable while compact. */
@Composable
private fun WallpaperToggle() {
    val strip = LocalStrip.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val on = remember { prefs.string("music.channel", "true") }.collectAsState("true").value != "false"
    Box(Modifier.padding(top = 2.dp).stripExtra(strip)) {
        StripIcon("wallpaper", if (on) CrushIcons.Wallpaper else CrushIcons.WallpaperOff, if (on) "Music wallpaper" else "Music wallpaper off",
            { scope.launch { prefs.setString("music.channel", (!on).toString()) } }, size = 30.dp, quiet = true, expandedOnly = true)
    }
}

private fun barShape(e: State<Float>, d: State<Float>, scale: Float) = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val r = minOf(size.height / 2, lerp(32.dp.toPx(), 24.dp.toPx(), e.value))
        val inset = lerp(CrushDims.ScreenPadding.toPx() / scale, 0f, d.value) // docked: full width
        val top = CornerRadius(lerp(r, 0f, d.value))
        val bottom = CornerRadius(lerp(r, 14.dp.toPx(), d.value))
        Outline.Rounded(RoundRect(inset, 0f, size.width - inset, size.height, top, top, bottom, bottom))
    }
}

/**
 * The glass island at the top of Home, drawn over the open area. Expanded it shows four text lines per group, compact
 * only the first two (the same place, the bar just grows downwards). Docked it attaches to the top edge; hidden it slides
 * away. Each state animates one progress, read only in layout (the height) and draw.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LiveBar(
    state: BarState,
    scroll: BarScroll,
    onOpenSettings: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenSection: (String) -> Unit,
    onFocusInside: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    requester: FocusRequester? = null,
    onActivity: (() -> Unit)? = null,
    onFocusHeld: (Boolean) -> Unit = {}, // focus in the bar, asleep or not
    /** Where DOWN out of the bar lands (the channel or the first row), instead of whatever lies geometrically below the stop. */
    down: () -> FocusRequester = { FocusRequester.Default },
) {
    val strip = remember { StripState() }
    strip.openSection = onOpenSection
    strip.down = down
    var weather by remember { mutableStateOf(false) }
    strip.openWeather = { weather = true }
    if (weather) WeatherDetails({ weather = false }) { weather = false; onOpenSection("city") }
    val expanded = state == BarState.Expanded
    val docked = state == BarState.Docked || (state == BarState.Hidden && scroll == BarScroll.DockThenHide)
    strip.expanded = expanded
    val context = LocalContext.current
    strip.tickers = remember { Prefs(context).string("tickers.show", "true") }.collectAsState("true").value == "true"
    strip.focusable = state == BarState.Expanded || state == BarState.Compact
    val e = animateFloatAsState(if (expanded) 1f else 0f, CrushMotion.snap(), label = "bar-expand")
    val d = animateFloatAsState(if (docked) 1f else 0f, CrushMotion.snap(), label = "bar-dock")
    val hid = animateFloatAsState(if (state == BarState.Hidden) 1f else 0f, CrushMotion.snap(), label = "bar-hide")
    strip.grow = e
    // Opening: the extra lines fade in only once the bar has (nearly) finished growing. Closing: they are gone before it shrinks.
    strip.extra = animateFloatAsState(if (expanded) 1f else 0f, if (expanded) tween(260, delayMillis = 180, easing = CrushMotion.Ease) else tween(90), label = "bar-extra")
    val away by remember { derivedStateOf { hid.value >= 0.999f } }
    if (away && state == BarState.Hidden) return
    // The bar's lines are fixed heights tuned to its text, so with a larger text size the whole bar scales (and only once: the font scale is taken out).
    val base = LocalDensity.current
    val text = LocalSizes.current.textScale
    val ts = barScale(text)
    val shape = remember(ts) { barShape(e, d, ts) }
    val update = Updater.state.collectAsState().value.let { it is UpdateState.Available || it is UpdateState.Ready }
    val glow = rememberMusicGlow()
    val scaled = Density(base.density * ts, base.fontScale / text)
    // Sleep: 7 s without a key (and the window not under a dialog) hides the highlight; the next key only wakes it, so it neither moves nor acts.
    var inside by remember { mutableStateOf(false) }
    var keys by remember { mutableIntStateOf(0) }
    val swallowUp = remember { BooleanArray(1) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(keys, inside, windowFocused) {
        strip.asleep = false
        if (inside && windowFocused) { delay(IDLE_FADE_MS); strip.asleep = true }
    }
    // Asleep counts as outside, so a compact home bar shrinks back with the highlight; waking re-expands it.
    LaunchedEffect(inside, strip.asleep) { onFocusInside(inside && !strip.asleep) }
    LaunchedEffect(inside) { onFocusHeld(inside) }
    CompositionLocalProvider(LocalStrip provides strip, LocalMusicGlow provides glow, LocalDensity provides scaled) {
        Box(
            modifier
                // Halo in a layer of its own behind the bar's layer; it follows the bar's translation and is gone docked or hidden.
                .graphicsLayer {}
                .musicHalo(glow, shape, { (1f - d.value) * (1f - hid.value) }, { with(scaled) { val y = lerp(BarTop.toPx(), 0f, d.value); y - (y + CompactH.toPx()) * hid.value } })
                .layout { m, c ->
                    val h = lerp(CompactH.toPx(), ExpandedH.toPx(), e.value).roundToInt()
                    // Always as wide as the content (docked too), up to the screen width. Measured with plain constraints, not
                    // intrinsics: the bar's own layouts fix their width to the incoming maximum, unbounded in an intrinsic pass (crashed).
                    val p = m.measure(Constraints(0, c.maxWidth, h, h))
                    layout(p.width, p.height) {
                        p.placeWithLayer(0, 0) {
                            val y = lerp(BarTop.toPx(), 0f, d.value)
                            translationY = y - (y + CompactH.toPx()) * hid.value
                        }
                    }
                }
                .liquidGlass(shape, d, glow)
                .onFocusChanged { inside = it.hasFocus }
                .onPreviewKeyEvent { e ->
                    keys++
                    when {
                        strip.asleep && e.type == KeyEventType.KeyDown -> { strip.asleep = false; wakeSwallows(e.key).also { swallowUp[0] = it } }
                        swallowUp[0] && e.type == KeyEventType.KeyUp -> { swallowUp[0] = false; true }
                        onActivity != null && e.key == Key.DirectionRight && (strip.last == "settings" || strip.last == "wallpaper") -> {
                            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) onActivity()
                            true
                        }
                        else -> false
                    }
                }
                .focusProperties {
                    exit = { dir -> if (dir == FocusDirection.Down) down() else FocusRequester.Default }
                    enter = {
                        val id = strip.last?.takeIf { it != "wallpaper" || strip.expanded } ?: if (Music.nowPlaying.value?.isPlaying == true && Music.ready.value) "music" else "settings"
                        strip.stops[id] ?: FocusRequester.Default
                    }
                }
                .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                .focusGroup(),
        ) {
            // The text sits CrushDims.ScreenPadding + L inside the bar's box whatever the glass does (docked it reaches the edge).
            Row(Modifier.fillMaxHeight().clipToBounds().padding(horizontal = (CrushDims.ScreenPadding + CrushSpace.L) / ts, vertical = BarInset)) {
                // fill = false: the strip takes only its content, but is measured after the buttons so they never get squeezed out.
                LiveStrip(Modifier.weight(1f, fill = false).wrapContentHeight(Alignment.Top, unbounded = true)) // taller than the compact bar: the rest is clipped
                Spacer(Modifier.width(12.dp)) // no rule before settings: the gap is enough
                // The first slot keeps the gear where it was; the wallpaper toggle hangs below it, clipped away while compact.
                Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true), horizontalAlignment = Alignment.End) {
                    Row(Modifier.height(StripGrid.Compact + StopPad * 2), horizontalArrangement = Arrangement.spacedBy(CrushSpace.S), verticalAlignment = Alignment.CenterVertically) {
                        UpdateReminder(docked, onOpenUpdates)
                        StripIcon("settings", CrushIcons.Settings, "Settings", if (update) onOpenUpdates else onOpenSettings, size = 30.dp, quiet = true, badge = update)
                    }
                    WallpaperToggle()
                }
            }
        }
    }
}
