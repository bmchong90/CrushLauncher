package com.crushlauncher.ui.home

import kotlin.math.roundToInt

import androidx.compose.animation.core.Animatable

import androidx.compose.ui.layout.layout

import androidx.compose.ui.layout.positionInParent

import androidx.compose.ui.layout.onPlaced

import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.crushlauncher.ui.theme.CrushMotion
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.crushlauncher.ui.theme.pingPongMarquee
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import androidx.compose.ui.graphics.vector.ImageVector
import com.crushlauncher.ui.theme.CrushDialog
import com.crushlauncher.ui.theme.DialogRow
import com.crushlauncher.ui.theme.dialogEntry
import com.crushlauncher.data.Prefs
import com.crushlauncher.media.Music
import com.crushlauncher.media.MusicActive
import com.crushlauncher.media.rememberAudioLevels
import com.crushlauncher.media.viz.DEFAULT_ISSUE
import com.crushlauncher.media.viz.DEFAULT_ISSUES
import com.crushlauncher.media.viz.MagazineCaption
import com.crushlauncher.media.viz.Visualizers
import com.crushlauncher.media.viz.isIssueUrl
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.tv.material3.Icon
import com.crushlauncher.media.viz.dimAlpha
import com.crushlauncher.media.viz.dimLevel
import com.crushlauncher.ui.settings.GroupLabel
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.ui.settings.PrefChoice
import com.crushlauncher.ui.settings.SwitchRow
import com.crushlauncher.media.viz.DIM_CHOICES
import com.crushlauncher.media.viz.K_DIM
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushField
import com.crushlauncher.ui.theme.CrushIconButton
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushListItem
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.ScaledDialog
import com.crushlauncher.ui.theme.icon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val K_ON = "music.channel"
private const val K_VIZ = "music.channel.viz"
private const val K_ISSUE = "music.magazine.issue"
private const val SWITCH_MS = 600
private val CaptionHeight = 58.dp // title, date and source lines of the archive: the tallest case
private const val LOOK_ALPHA = 0.85f // sits behind the UI in the channel; full screen shows it at full strength
private val Fullscreen = icon("fullscreen", "M4,9V4h5 M20,9V4h-5 M4,15v5h5 M20,15v5h-5")
private val NextIssue = icon("next-issue", "M6,6l6,6l-6,6 M13,6l6,6l-6,6")
private val ChevronUp = icon("chevron-up", "M6,15l6,-6l6,6")
private val Sun = icon("sun", "M12,8.5a3.5,3.5 0 1,0 0.01,0z", "M12,2.5v2 M12,19.5v2 M2.5,12h2 M19.5,12h2 M5.3,5.3l1.4,1.4 M17.3,17.3l1.4,1.4 M5.3,18.7l1.4,-1.4 M17.3,6.7l1.4,-1.4")

/** Shows at once when music plays, hides only after it has been silent for [holdMs]: a track change never flaps it. */
internal class ChannelGate(private val holdMs: Long = HOLD_MS) {
    private var on = false
    private var since = 0L
    fun update(playing: Boolean, now: Long): Boolean {
        if (playing) { on = true; since = now } else if (on && now - since > holdMs) on = false
        return on
    }
    companion object { const val HOLD_MS = 5_000L }
}

/** True while the channel replaces the article: music playing (or paused less than 5 s) and the setting on. Changes rarely, so Home may read it. */
@Composable
fun rememberMusicChannel(): State<Boolean> {
    MusicActive()
    val context = LocalContext.current
    val enabled = remember { Prefs(context).string(K_ON, "true") }.collectAsState("true")
    val playing by remember { Music.nowPlaying.map { it?.isPlaying == true }.distinctUntilChanged() }.collectAsState(false)
    val gate = remember { ChannelGate() }
    val held = remember { mutableStateOf(false) }
    LaunchedEffect(playing) {
        held.value = gate.update(playing, SystemClock.elapsedRealtime())
        if (!playing && held.value) { delay(ChannelGate.HOLD_MS + 50); held.value = gate.update(false, SystemClock.elapsedRealtime()) }
    }
    return remember { derivedStateOf { enabled.value == "true" && held.value } }
}

/** "Title · artist", read in its own composable so the position ticks of the player never recompose the caller. */
@Composable
private fun SongLine(modifier: Modifier = Modifier) {
    val line by remember { Music.nowPlaying.map { s -> s?.let { listOf(it.title, it.artists).filter(String::isNotBlank).joinToString(" · ") }.orEmpty() }.distinctUntilChanged() }.collectAsState("")
    Text(line, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.pingPongMarquee())
}

/**
 * The caption: the archive's name, edition and date (and its source, tiny) while Drift Mag Archive shows; the song otherwise.
 * Always [CaptionHeight] tall (the tallest case) and crossfaded, so switching wallpapers moves nothing around it.
 */
@Composable
private fun Caption(vizId: String, modifier: Modifier = Modifier) {
    val info by MagazineCaption.info.collectAsState()
    Crossfade(vizId == "magazine" && info != null, modifier.height(CaptionHeight), animationSpec = tween(SWITCH_MS), label = "caption") { mag ->
        val i = info
        if (mag && i != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(i.title, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.pingPongMarquee())
                i.published?.let { Text(it, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1) }
                Text("driftmagarchive.com", fontSize = CrushType.Caption * 0.85f, color = CrushColors.TextDim.copy(alpha = 0.45f), maxLines = 1)
            }
        } else SongLine()
    }
}

/** The visualizer plus the "Dim wallpaper" overlay, the same for every wallpaper and for the channel and full screen alike. */
@Composable
private fun VizStage(id: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val palette by Music.palette.collectAsState()
    val levels = rememberAudioLevels()
    val dimPref by remember { Prefs(context).string(K_DIM, "low") }.collectAsState("low")
    val dim by animateFloatAsState(dimAlpha(dimPref), tween(300), label = "dim")
    Box(modifier) {
        Crossfade(id, Modifier.fillMaxSize(), animationSpec = tween(SWITCH_MS), label = "viz") { v -> Visualizers.byId(v).content(levels, palette, Modifier.fillMaxSize()) }
        Box(Modifier.fillMaxSize().drawBehind { if (dim > 0f) drawRect(CrushColors.Background, alpha = dim) })
    }
}

/**
 * The preview area while music plays: the current visualizer, dissolving into the page at the top and bottom. One row of controls
 * at the bottom left (wallpaper chip, settings, full screen, next issue, dim), all reached sideways: LEFT/RIGHT move along it,
 * OK acts, DOWN goes straight to the apps row and UP to the bar. The chip is the entry point and OK on it switches wallpaper.
 */
@Composable
fun MusicChannel(focusable: Boolean, onLost: () -> Unit, requester: FocusRequester, onFocus: (Boolean) -> Unit, onDown: () -> Unit, onUp: () -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val vizId by remember { prefs.string(K_VIZ, "magazine") }.collectAsState("magazine")
    val viz = Visualizers.byId(vizId)
    val self = requester
    val gear = remember { FocusRequester() }
    val has = remember { BooleanArray(1) } // focus anywhere inside (read on dispose)
    var hasFocus by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) } // label of the focused control
    val tipCenters = remember { mutableMapOf<String, Float>() } // each control's centre x in the row
    val tipX = remember { Animatable(-1f) }
    var full by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var faded by remember { mutableStateOf(false) } // the overlay has gone quiet after IDLE_FADE_MS without a key
    var keys0 by remember { mutableIntStateOf(0) } // counts key presses: restarts the idle timer
    var swallowUp by remember { mutableStateOf(false) }
    LaunchedEffect(keys0, hasFocus) {
        faded = false
        if (hasFocus) { delay(IDLE_FADE_MS); faded = shouldFade(hasFocus, IDLE_FADE_MS) }
    }
    val overlay by animateFloatAsState(if (hasFocus && !faded) 1f else 0f, if (faded) CrushMotion.fade(1200) else tween(300), label = "channel-overlay")
    DisposableEffect(Unit) { onDispose { if (has[0]) onLost() } }
    fun switch(d: Int) { scope.launch { prefs.setString(K_VIZ, Visualizers.step(vizId, d).id) } }

    var keys: Modifier = Modifier.onPreviewKeyEvent { e ->
        if (!hasFocus) false else {
            keys0++
            when {
                wakeConsumesKey(faded) -> { faded = false; swallowUp = true; true } // only wakes
                e.type == KeyEventType.KeyUp && swallowUp -> { swallowUp = false; true }
                else -> false
            }
        }
    }
    keys = keys.onFocusChanged { has[0] = it.hasFocus; hasFocus = it.hasFocus; onFocus(it.hasFocus) }
    // While faded the controls are not stops (a focused one keeps focus); with focusable off none is.
    val hidden = !focusable || faded
    Box(Modifier.fillMaxSize().then(keys)) {
        if (!full) Box(Modifier.fillMaxSize().graphicsLayer { alpha = LOOK_ALPHA; compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = Brush.verticalGradient(0f to Color.Black, *SoftFade, 1f to Color.Transparent) // edge to edge at the top; the last 30% melts into the page
                onDrawWithContent { drawContent(); drawRect(fade, blendMode = BlendMode.DstIn) }
            }) { VizStage(vizId) }
        // Soft scrim, so the text never sits on bare art.
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight(0.55f).graphicsLayer { alpha = overlay }
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.6f to Color.Black.copy(alpha = 0.68f), 1f to Color.Transparent))) // no edge at the bottom
        Column(Modifier.align(Alignment.BottomStart).padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.M + RowsLap).fillMaxWidth(0.5f)
            .graphicsLayer { alpha = overlay; translationY = (1f - overlay) * 8.dp.toPx() },
            verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
            Caption(vizId, Modifier.padding(start = CrushSpace.M))
            Row(Modifier.onPreviewKeyEvent { e ->
                val first = hint == WALL; val last = hint == SUN
                when (e.key) { // DOWN straight to the apps row (below the fold until focus gets there), UP to the bar, the ends stay put
                    Key.DirectionUp -> { if (e.type == KeyEventType.KeyDown) onUp(); true }
                    Key.DirectionDown -> { if (e.type == KeyEventType.KeyDown) onDown(); true }
                    Key.DirectionLeft -> first
                    Key.DirectionRight -> last
                    else -> false
                }
            }, horizontalArrangement = Arrangement.spacedBy(CrushSpace.S), verticalAlignment = Alignment.CenterVertically) {
                val seen = { label: String, on: Boolean -> if (on) hint = label else if (hint == label) hint = null }
                fun at(key: String) = Modifier.onPlaced { tipCenters[key] = it.positionInParent().x + it.size.width / 2f }
                WallpaperChip(viz.name, { picking = true }, hidden, Modifier.focusRequester(self).then(at(WALL)), seen)
                LabeledIcon(CrushIcons.Settings, "Settings", { settings = true }, hidden, Modifier.focusRequester(gear).then(at("Settings")), seen)
                LabeledIcon(Fullscreen, "Full screen", { full = true }, hidden, at("Full screen"), seen)
                val issueCount by MagazineCaption.issues.collectAsState()
                if (vizId == "magazine" && issueCount > 1) LabeledIcon(NextIssue, "Next issue", { MagazineCaption.skip.value++ }, hidden, at("Next issue"), seen)
                // OK steps through the dim levels; the line under the buttons names the new one at once.
                val dimPref by remember { prefs.string(K_DIM, "low") }.collectAsState("low")
                val at = DIM_CHOICES.indexOfFirst { it.second == dimPref }.takeIf { it >= 0 } ?: 1
                LabeledIcon(Sun, "Dimmer", {
                    scope.launch { prefs.setString(K_DIM, DIM_CHOICES[(at + 1) % DIM_CHOICES.size].second) }
                }, hidden, at(SUN), { _, on -> if (on) hint = SUN else if (hint == SUN) hint = null })
            }
            // The focused control's name, centred under it and gliding along as focus moves; one fixed-height line, so nothing shifts.
            val sunPref by remember { prefs.string(K_DIM, "low") }.collectAsState("low")
            LaunchedEffect(hint) {
                val x = hint?.let { tipCenters[it] } ?: return@LaunchedEffect
                if (tipX.value < 0f) tipX.snapTo(x) else tipX.animateTo(x, tween(240, easing = CrushMotion.Ease))
            }
            Crossfade(hint, Modifier.fillMaxWidth().height(26.dp).layout { m, c ->
                val p = m.measure(c.copy(minWidth = 0))
                layout(c.maxWidth, p.height) { p.place((tipX.value - p.width / 2f).roundToInt().coerceIn(0, maxOf(0, c.maxWidth - p.width)), 0) }
            }, animationSpec = tween(150), label = "hint") { h ->
                if (h == SUN) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Dimmer", fontSize = CrushType.Caption, color = CrushColors.Text, maxLines = 1)
                    // Three dots, one lit per dim level (none when off); they step as OK cycles.
                    val lit = dimLevel(sunPref)
                    Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(3) { i -> Box(Modifier.size(4.dp).background(if (i < lit) CrushColors.Text else CrushColors.Text.copy(alpha = 0.25f), CircleShape)) }
                    }
                } else if (h != null) Text(h, fontSize = CrushType.Caption, color = CrushColors.Text, maxLines = 1)
            }
        }
    }
    if (picking) {
        // Just above the chip: the column's bottom padding, the hint line, the gap and the chip's own height.
        val close = { picking = false; runCatching { self.requestFocus() }; Unit }
        Box(Modifier.fillMaxSize()) {
            WallpaperPicker(vizId, Modifier.align(Alignment.BottomStart).padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.M + RowsLap + 18.dp + CrushSpace.Xs + 32.dp + 6.dp),
                { scope.launch { prefs.setString(K_VIZ, it) }; close() }, close)
        }
    }
    if (settings) ChannelSettings(vizId, { settings = false; scope.launch { delay(300); runCatching { gear.requestFocus() } } }) { scope.launch { prefs.setString(K_VIZ, it) } }
    if (full) ChannelFull(vizId, ::switch) { full = false; scope.launch { delay(300); runCatching { self.requestFocus() } } }
}

private const val SUN = "\u0000sun" // marks the dim button, whose label follows the pref
private const val WALL = "Choose wallpaper" // the chip: first in the row
private const val PICKER_ROWS = 6 // taller lists scroll

/** The picker's selection after moving by [d] among [n] wallpapers: stops at the ends. */
internal fun pickerIndex(i: Int, d: Int, n: Int) = if (n <= 0) 0 else (i + d).coerceIn(0, n - 1)

/** A control that is no stop while [hidden], unless it holds focus already. */
private fun Modifier.stop(hidden: Boolean, focused: Boolean) = focusProperties { canFocus = !hidden || focused }

/** The wallpaper chip: the name (crossfaded, the width of the longest so nothing shifts) and a small chevron; OK opens the picker. */
@Composable
private fun WallpaperChip(name: String, onClick: () -> Unit, hidden: Boolean, modifier: Modifier, seen: (String, Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fill by animateFloatAsState(if (focused) 1f else 0f, tween(150), label = "chip-fill")
    val ink = androidx.compose.ui.graphics.lerp(CrushColors.Text, CrushColors.Background, fill)
    Row(modifier.stop(hidden, focused).onFocusChanged { focused = it.hasFocus; seen(WALL, it.hasFocus) }
        .height(32.dp)
        .drawBehind { drawRoundRect(Color.Black.copy(alpha = 0.35f), cornerRadius = CornerRadius(size.height / 2)); drawRoundRect(Color.White.copy(alpha = 0.92f * fill), cornerRadius = CornerRadius(size.height / 2)) }
        .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
        .padding(start = CrushSpace.M, end = CrushSpace.S), verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.CenterStart) {
            Visualizers.all.forEach { Text(it.name, fontSize = CrushType.Label, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.alpha(0f)) }
            Crossfade(name, animationSpec = tween(SWITCH_MS), label = "chip-name") { Text(it, fontSize = CrushType.Label, fontWeight = FontWeight.Medium, color = ink, maxLines = 1) }
        }
        Icon(ChevronUp, null, Modifier.padding(start = 4.dp).size(16.dp), tint = ink)
    }
}

/**
 * A compact list of all wallpapers on soft dark glass: the current one checked, the selection starts on it, UP/DOWN move (and stop
 * at the ends), OK applies and closes, BACK closes, LEFT/RIGHT do nothing. Shows [PICKER_ROWS] rows and scrolls past that.
 */
@Composable
private fun WallpaperPicker(currentId: String, modifier: Modifier, onPick: (String) -> Unit, onClose: () -> Unit) {
    val all = Visualizers.all
    var sel by remember { mutableIntStateOf(all.indexOfFirst { it.id == currentId }.coerceAtLeast(0)) }
    val state = androidx.compose.foundation.lazy.rememberLazyListState(sel.coerceAtLeast(0))
    val focus = remember { FocusRequester() }
    androidx.activity.compose.BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(sel) { // keep the selection in view
        val first = state.firstVisibleItemIndex
        if (sel < first) state.animateScrollToItem(sel) else if (sel > first + PICKER_ROWS - 1) state.animateScrollToItem(sel - PICKER_ROWS + 1)
    }
    androidx.compose.foundation.lazy.LazyColumn(
        modifier.width(200.dp).height(RowH * minOf(all.size, PICKER_ROWS) + 12.dp)
            .background(Color.Black.copy(alpha = 0.6f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                val d = when (e.key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; else -> 0 }
                when {
                    e.key == Key.DirectionLeft || e.key == Key.DirectionRight -> true
                    d != 0 -> { if (e.type == KeyEventType.KeyDown) sel = pickerIndex(sel, d, all.size); true }
                    e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter -> { if (e.type == KeyEventType.KeyDown) onPick(all[sel].id); true }
                    else -> false
                }
            }.focusable(),
        state = state, contentPadding = androidx.compose.foundation.layout.PaddingValues(6.dp),
    ) {
        itemsIndexed(all, key = { _, v -> v.id }) { i, v ->
            Row(Modifier.fillMaxWidth().height(RowH).background(Color.White.copy(alpha = if (i == sel) 0.14f else 0f), androidx.compose.foundation.shape.RoundedCornerShape(9.dp)).padding(horizontal = CrushSpace.S),
                verticalAlignment = Alignment.CenterVertically) {
                Text(v.name, fontSize = CrushType.Label, color = if (i == sel) CrushColors.Text else CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (v.id == currentId) Icon(Check, "Current", Modifier.size(14.dp), tint = CrushColors.Text)
            }
        }
    }
}

private val RowH = 30.dp

/** A small icon button: a dark disc for readability, a filled white one with a dark icon while focused. Its label is reported through [seen] and shown on the channel's one fixed line. */
@Composable
private fun LabeledIcon(icon: ImageVector, label: String, onClick: () -> Unit, hidden: Boolean, modifier: Modifier, seen: (String, Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fill by animateFloatAsState(if (focused) 1f else 0f, tween(150), label = "button-fill")
    Box(modifier.stop(hidden, focused).onFocusChanged { focused = it.hasFocus; seen(label, it.hasFocus) }.size(32.dp)
        .drawBehind { drawCircle(Color.Black.copy(alpha = 0.35f)); drawCircle(Color.White, alpha = 0.92f * fill) }
        .clickable(remember { MutableInteractionSource() }, null, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(18.dp), tint = androidx.compose.ui.graphics.lerp(CrushColors.Text, CrushColors.Background, fill))
    }
}

/** The visualizer alone, with the song line; LEFT/RIGHT still switch, BACK returns. */
@Composable
private fun ChannelFull(vizId: String, switch: (Int) -> Unit, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    ScaledDialog(onBack, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(focus).onPreviewKeyEvent { e ->
            val d = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
            if (d != 0 && e.type == KeyEventType.KeyDown) switch(d)
            d != 0
        }.focusable()) {
            VizStage(vizId, Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight(0.3f).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
            Column(Modifier.align(Alignment.BottomStart).padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.L).fillMaxWidth(0.6f)) {
                Text(Visualizers.byId(vizId).name, style = CrushType.Source, color = CrushColors.TextDim)
                Caption(vizId)
            }
        }
    }
}

@Composable
private fun ChannelSettings(vizId: String, onDismiss: () -> Unit, pick: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val saved by remember { prefs.string(K_ISSUE, DEFAULT_ISSUE) }.collectAsState(DEFAULT_ISSUE)
    var issue by remember { mutableStateOf(saved) }
    var editing by remember { mutableStateOf(false) }
    val custom = saved != DEFAULT_ISSUE
    val customRow = remember { FocusRequester() }
    CrushDialog("Music channel", onDismiss, width = 380.dp) {
        GroupLabel("Wallpaper")
        Visualizers.all.forEach { v ->
            CrushListItem(v.id == vizId, { pick(v.id) }, { Text(v.name, fontSize = CrushType.Body) }, Modifier.then(if (v.id == vizId) Modifier.dialogEntry() else Modifier),
                trailingContent = { if (v.id == vizId) Icon(Check, "Current", Modifier.size(18.dp), tint = CrushColors.Accent) })
        }
        GroupLabel("Look")
        PrefChoice("Dim wallpaper", K_DIM, DIM_CHOICES, indexOf = { s -> DIM_CHOICES.indexOfFirst { it.second == s }.takeIf { it >= 0 } ?: 1 })
        GroupLabel("Drift Mag Archive")
        Note(if (custom) "Playing: custom issue" else "Playing: ${DEFAULT_ISSUES.size} issues, shuffled start (default)")
        DialogRow("Custom issue…", Modifier.focusRequester(customRow)) { editing = !editing }
        if (editing) {
            CrushField(issue, { issue = it }, DEFAULT_ISSUE, Modifier.fillMaxWidth().padding(horizontal = CrushSpace.S))
            DialogRow("Use this issue") { if (isIssueUrl(issue)) { scope.launch { prefs.setString(K_ISSUE, issue.trim()) }; editing = false } }
        }
        if (custom) DialogRow("Use default issues") {
            issue = DEFAULT_ISSUE; editing = false
            scope.launch { prefs.setString(K_ISSUE, DEFAULT_ISSUE); delay(100); runCatching { customRow.requestFocus() } } // this row goes away
        }
        GroupLabel("Music channel on Home")
        SwitchRow(K_ON, "Show wallpaper while music plays", "Instead of the news.")
    }
}

private val Check = icon("check", "M5,12.5l4.5,4.5l9.5,-10")
