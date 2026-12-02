package com.crushlauncher.ui.home

import androidx.compose.ui.unit.sp
import com.crushlauncher.media.NowPlayingWidth
import com.crushlauncher.ui.widgets.barScale
import com.crushlauncher.ui.theme.LocalSizes
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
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
import com.crushlauncher.ui.widgets.StripGrid
import com.crushlauncher.media.PlayerNav
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.util.lerp
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import androidx.compose.ui.graphics.vector.ImageVector
import com.crushlauncher.ui.theme.CrushDialog
import com.crushlauncher.ui.theme.dialogEntry
import com.crushlauncher.data.Prefs
import com.crushlauncher.media.Music
import com.crushlauncher.media.MusicActive
import com.crushlauncher.media.MusicBackdrop
import com.crushlauncher.media.rememberAudioLevels
import com.crushlauncher.media.viz.MagazineCaption
import com.crushlauncher.media.viz.AllShuffle
import com.crushlauncher.media.viz.Visualizers
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.tv.material3.Icon
import androidx.compose.runtime.CompositionLocalProvider
import com.crushlauncher.media.LocalMusicGlow
import com.crushlauncher.media.NowPlayingWidget
import com.crushlauncher.media.rememberMusicGlow
import com.crushlauncher.ui.widgets.LocalStrip
import com.crushlauncher.ui.widgets.StripState
import com.crushlauncher.media.viz.dimAlpha
import com.crushlauncher.media.viz.dimLevel
import com.crushlauncher.ui.settings.GroupLabel
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.media.viz.DIM_CHOICES
import com.crushlauncher.media.viz.K_DIM
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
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
private const val SWITCH_MS = 600
private val ButtonH = 32.dp // the control row's chip and buttons
private val HintH = 26.dp // the name line under them
private val Star = icon("star", "M12,3.5l2.6,5.4l5.9,0.8l-4.3,4.1l1,5.9L12,16.9l-5.2,2.8l1,-5.9L3.5,9.7l5.9,-0.8z")
private val Cycle = icon("cycle", "M8,10l4,-4l4,4 M8,14l4,4l4,-4") // chevron up over chevron down: "switch"
// A low wave on a baseline: the bottom glow; struck through while it is off.
private val Glow = icon("glow", "M3,19h18", "M4,15c3,-5 5,-5 8,-2s5,3 8,-2")
private val GlowOff = icon("glow-off", "M3,19h18", "M4,15c3,-5 5,-5 8,-2s5,3 8,-2", "M5,5l14,14")
private val Sun = icon("sun", "M12,8.5a3.5,3.5 0 1,0 0.01,0z", "M12,2.5v2 M12,19.5v2 M2.5,12h2 M19.5,12h2 M5.3,5.3l1.4,1.4 M17.3,17.3l1.4,1.4 M5.3,18.7l1.4,-1.4 M17.3,6.7l1.4,-1.4")

/** Shows at once when music plays, hides only after it has been silent for [holdMs]: a track change never flaps it. */
internal class ChannelGate(private val holdMs: Long = HOLD_MS) {
    private var on = false
    private var pausedAt = -1L // the hold runs from the pause, not from when the music started
    fun update(playing: Boolean, now: Long): Boolean {
        if (playing) { on = true; pausedAt = -1 } else if (on) { if (pausedAt < 0) pausedAt = now else if (now - pausedAt > holdMs) on = false }
        return on
    }
    companion object { const val HOLD_MS = 20_000L }
}

/** Set by [MusicChannel] while full screen is open: the channel stays held (paused music must not eject the user). */
private object ChannelHold { val open = mutableStateOf(false) }

/** True while the channel replaces the article: music playing (or paused less than 20 s) and the setting on. Changes rarely, so Home may read it. */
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
    return remember { derivedStateOf { enabled.value == "true" && (held.value || ChannelHold.open.value) } }
}

/**
 * The top bar's music card on its own, for the full-screen wallpaper: cover, title and artist while the page rests, the player
 * buttons and progress too while it is [open] (as the bar does when expanded). OK on the title opens the player, DOWN reaches the
 * buttons; RIGHT and DOWN leave towards the wallpaper controls, the other ways stay put.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun MusicCard(requester: FocusRequester, toChip: FocusRequester, open: Boolean, onOpenPlayer: () -> Unit, modifier: Modifier = Modifier) {
    val strip = remember { StripState() }
    strip.expanded = open
    val grow = animateFloatAsState(if (open) 1f else 0f, CrushMotion.snap(), label = "card-grow")
    strip.grow = grow
    strip.extra = animateFloatAsState(if (open) 1f else 0f, if (open) tween(260, delayMillis = 180, easing = CrushMotion.Ease) else tween(90), label = "card-extra")
    // Sized as in the bar (the bar scales with the text size, half as much, instead of letting the text outgrow its lines).
    val base = LocalDensity.current
    val text = LocalSizes.current.textScale
    val scaled = Density(base.density * barScale(text), base.fontScale / text)
    CompositionLocalProvider(LocalStrip provides strip, LocalMusicGlow provides rememberMusicGlow(), LocalDensity provides scaled) {
        // The widget always lays out all four lines; at rest only the first two (and the glass under them) show.
        Box(modifier.clipToBounds().layout { m, c ->
            val p = m.measure(c)
            val h = lerp((StripGrid.Compact + 12.dp).toPx(), p.height.toFloat(), grow.value).roundToInt().coerceAtMost(p.height)
            layout(p.width, h) { p.place(0, 0) } // top-aligned: the lower lines are what gets clipped
        }.focusProperties {
            enter = { strip.stops["music"] ?: FocusRequester.Default }
            exit = { dir -> if (dir == FocusDirection.Right || dir == FocusDirection.Down) toChip else FocusRequester.Cancel }
        }.focusRequester(requester).focusGroup()) { NowPlayingWidget(onOpenPlayer, NowPlayingWidth * 1.3f, 13.sp, ignoreShowPref = true) } // wider than in the bar: the screen has the room
    }
}

/**
 * What the wallpaper shows, quiet and right-aligned, centred in the height it is given: Drift Mag Archive's issue and date over
 * its source, or the YouTube wallpaper video's title over its channel. Nothing for the other wallpapers.
 */
@Composable
private fun WallDetails(vizId: String, modifier: Modifier = Modifier) {
    val mag by MagazineCaption.info.collectAsState()
    val tube by com.crushlauncher.media.viz.TubeCaption.info.collectAsState()
    val place by com.crushlauncher.media.viz.WallCaption.place.collectAsState()
    val id = memberOf(vizId)
    val from = if (vizId == "all") Visualizers.byId(id).name else "" // the channel "All Wallpapers" took it from
    val lines = when (id) {
        "magazine" -> mag?.let { listOfNotNull(it.title, it.published).joinToString(" · ") to "driftmagarchive.com" }
        "drive" -> place?.let { it to listOf("Mixkit", from).filter(String::isNotBlank).joinToString(" · ") }
        else -> if (Visualizers.byId(id).tube) tube?.let { (title, channel) -> title to listOf(channel, "YouTube", from).filter(String::isNotBlank).joinToString(" · ") } else null
    }
    Crossfade(lines, modifier, animationSpec = tween(SWITCH_MS), label = "details") { l ->
        if (l != null) Column(Modifier.fillMaxWidth().wrapContentHeight(unbounded = true), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) { // two lines need a bit more than the button height they centre on: let them, rather than clip the second
            Text(l.first, fontSize = CrushType.Caption, color = CrushColors.TextDim.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.pingPongMarquee(TextStyle(fontSize = CrushType.Caption), CrushColors.TextDim.copy(alpha = 0.6f)))
            Text(l.second, fontSize = CrushType.Caption * 0.85f, color = CrushColors.TextDim.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The wallpaper actually playing: [vizId], or the member "All Wallpapers" picked. */
@Composable
private fun memberOf(vizId: String): String = if (vizId == "all") AllShuffle.current.value ?: "" else vizId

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
 * at the bottom left (wallpaper chip, full screen, next issue, dim), all reached sideways: LEFT/RIGHT move along it,
 * OK acts, DOWN goes straight to the apps row and UP to the bar. The chip is the entry point and OK on it steps to the next wallpaper.
 */
@Composable
fun MusicChannel(focusable: Boolean, onLost: () -> Unit, requester: FocusRequester, onFocus: (Boolean) -> Unit, onDown: () -> Unit, onUp: () -> Unit = {}, feather: () -> Float = { 0f }) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val vizId by remember { prefs.string(K_VIZ, "magazine") }.collectAsState("magazine")
    val self = requester
    val fullBtn = remember { FocusRequester() }
    val has = remember { BooleanArray(1) } // focus anywhere inside (read on dispose)
    var hasFocus by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var faded by remember { mutableStateOf(false) } // the overlay has gone quiet after IDLE_FADE_MS without a key
    var keys0 by remember { mutableIntStateOf(0) } // counts key presses: restarts the idle timer
    var swallowUp by remember { mutableStateOf(false) }
    val open = full // full screen is open: the overlay stays awake behind it
    DisposableEffect(open) { ChannelHold.open.value = open; onDispose { ChannelHold.open.value = false } }
    LaunchedEffect(keys0, hasFocus, open) {
        faded = false
        if (hasFocus && !open) { delay(IDLE_FADE_MS); faded = shouldFade(hasFocus, IDLE_FADE_MS) }
    }
    val overlay by animateFloatAsState(if (hasFocus && !faded) 1f else 0f, if (faded) CrushMotion.fade(1200) else tween(300), label = "channel-overlay")
    DisposableEffect(Unit) { onDispose { if (has[0]) onLost() } }
    // Quick presses step from the last choice, not from the pref (which catches up a moment later), so none is lost.
    val chosen = remember { arrayOfNulls<String>(1) }
    if (chosen[0] == vizId) chosen[0] = null
    fun switch(d: Int) { val next = Visualizers.step(chosen[0] ?: vizId, d).id; chosen[0] = next; scope.launch { prefs.setString(K_VIZ, next) } }

    var keys: Modifier = Modifier.onPreviewKeyEvent { e ->
        if (!hasFocus) false else {
            keys0++
            when {
                faded -> { faded = false; (wakeSwallows(e.key) && e.key != Key.DirectionUp && e.key != Key.DirectionDown).also { swallowUp = it } } // UP/DOWN wake and still leave
                e.type == KeyEventType.KeyUp && swallowUp -> { swallowUp = false; true }
                else -> false
            }
        }
    }
    keys = keys.onFocusChanged { has[0] = it.hasFocus; hasFocus = it.hasFocus; onFocus(it.hasFocus) }
    // Faded controls stay stops: making the focused one non-focusable would clear its focus (the overlay alpha hides it, the first key wakes it).
    val hidden = !focusable
    Box(Modifier.fillMaxSize().then(keys)) {
        // The wallpaper as it is, edge to edge: no dimming (the Dimmer control does that, when asked). Only as it steps back for
        // the apps row ([feather] 0 -> 1) does its lower edge, now on screen, melt into the page instead of ending in a line.
        // An overlay in the page colour rather than a DstIn mask: a mask needs a screen-sized offscreen layer, made on the step down (a stutter).
        if (!full) VizStage(vizId, Modifier.fillMaxSize()
            .drawWithContent {
                drawContent()
                val f = feather().coerceIn(0f, 1f)
                if (f > 0.01f) drawRect(
                    Brush.verticalGradient(0f to Color.Transparent, *SoftFade.map { (x, c) -> x to CrushColors.Background.copy(alpha = 1f - c.alpha) }.toTypedArray(), 1f to CrushColors.Background),
                    alpha = f,
                )
            })
        // Soft scrim, so the text never sits on bare art.
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight(0.55f).graphicsLayer { alpha = overlay }
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Black.copy(alpha = 0.5f), 1f to Color.Black.copy(alpha = 0.7f)))) // to the bottom edge: a band that faded out again read as a dark spot
        Column(Modifier.align(Alignment.BottomStart).padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.M + RowsLap).fillMaxWidth(0.5f)
            .graphicsLayer { alpha = overlay; translationY = (1f - overlay) * 8.dp.toPx() },
            verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
            ControlRow(vizId, hidden, self, { switch(1) }, { full = true }, onUp, onDown, fullBtn = fullBtn)
        }
        // What the wallpaper shows: at the right edge, level with the buttons (above their name line).
        WallDetails(vizId, Modifier.align(Alignment.BottomEnd).padding(end = CrushDims.ScreenPadding, bottom = CrushSpace.M + RowsLap + HintH + CrushSpace.Xs)
            .fillMaxWidth(0.35f).height(ButtonH).graphicsLayer { alpha = overlay; translationY = (1f - overlay) * 8.dp.toPx() })
    }
    if (full) ChannelFull(vizId, ::switch) { full = false; scope.launch { delay(300); runCatching { fullBtn.requestFocus() } } }
}

/**
 * The channel's controls and the name line under them: wallpaper chip, full screen (only when [onFull] is given), next issue,
 * dimmer. LEFT/RIGHT move along the row and the ends stay put; UP and DOWN go to [onUp] and [onDown].
 */
@Composable
private fun ControlRow(
    vizId: String, hidden: Boolean, chip: FocusRequester,
    next: () -> Unit, onFull: (() -> Unit)?, onUp: () -> Unit, onDown: () -> Unit, modifier: Modifier = Modifier,
    leaveLeft: Boolean = false, // LEFT on the chip leaves the row (full screen: to the music card) instead of staying put
    fullBtn: FocusRequester = remember { FocusRequester() },
    glowBtn: Boolean = false, // full screen: a button that turns the bottom glow (Settings' album-colour glow) on and off
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    var hint by remember { mutableStateOf<String?>(null) } // label of the focused control
    val tipCenters = remember { mutableMapOf<String, Float>() } // each control's centre x in the row
    val tipX = remember { Animatable(-1f) }
    val sunPref by remember { prefs.string(K_DIM, "low") }.collectAsState("low")
    val glowOn = remember { prefs.string(K_GLOW, "true") }.collectAsState("true").value == "true"
    Column(modifier, verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
            Row(Modifier.onPreviewKeyEvent { e ->
                // Order: wallpaper, next, dimmer, then full screen (or, full screen itself, the glow); the ends stay put.
                val first = hint == WALL; val last = hint == (if (onFull != null) "Full screen" else if (glowBtn) GLOW else SUN)
                when (e.key) { // DOWN straight to the apps row (below the fold until focus gets there), UP to the bar, the ends stay put
                    Key.DirectionUp -> { if (e.type == KeyEventType.KeyDown) onUp(); true }
                    Key.DirectionDown -> { if (e.type == KeyEventType.KeyDown) onDown(); true }
                    Key.DirectionLeft -> first && !leaveLeft
                    Key.DirectionRight -> last
                    else -> false
                }
            }, horizontalArrangement = Arrangement.spacedBy(CrushSpace.S), verticalAlignment = Alignment.CenterVertically) {
                val seen = { label: String, on: Boolean -> if (on) hint = label else if (hint == label) hint = null }
                fun at(key: String) = Modifier.onPlaced { tipCenters[key] = it.positionInParent().x + it.size.width / 2f }
                val member = memberOf(vizId)
                WallpaperChip(Visualizers.byId(vizId).name, vizId == "all", next, hidden, Modifier.focusRequester(chip).then(at(WALL)), seen)
                val issueCount by MagazineCaption.issues.collectAsState()
                // All Wallpapers: one Next, which shuffles to another wallpaper (it also shuffles on its own).
                if (vizId == "all") LabeledIcon(CrushIcons.Next, "Next", { AllShuffle.pick() }, hidden, at("Next"), seen)
                else {
                    if (member == "magazine" && issueCount > 1) LabeledIcon(CrushIcons.Next, "Next issue", { MagazineCaption.skip.value++ }, hidden, at("Next issue"), seen)
                    if (Visualizers.byId(member).tube) LabeledIcon(CrushIcons.Next, "Next video", { com.crushlauncher.media.viz.TubeControl.skip.value++ }, hidden, at("Next video"), seen)
                }
                // OK steps through the dim levels; the line under the buttons names the new one at once.
                val at = DIM_CHOICES.indexOfFirst { it.second == sunPref }.takeIf { it >= 0 } ?: 1
                LabeledIcon(Sun, "Dimmer", {
                    scope.launch { prefs.setString(K_DIM, DIM_CHOICES[(at + 1) % DIM_CHOICES.size].second) }
                }, hidden, at(SUN), { _, on -> if (on) hint = SUN else if (hint == SUN) hint = null })
                if (onFull != null) LabeledIcon(CrushIcons.Fullscreen, "Full screen", onFull, hidden, Modifier.focusRequester(fullBtn).then(at("Full screen")), seen)
                if (glowBtn) LabeledIcon(if (glowOn) Glow else GlowOff, "Bottom glow", { scope.launch { prefs.setString(K_GLOW, (!glowOn).toString()) } },
                    hidden, at(GLOW), { _, on -> if (on) hint = GLOW else if (hint == GLOW) hint = null })
            }
            // The focused control's name, centred under it and gliding along as focus moves; one fixed-height line, so nothing shifts.
            LaunchedEffect(hint) {
                val x = hint?.let { tipCenters[it] } ?: return@LaunchedEffect
                if (tipX.value < 0f) tipX.snapTo(x) else tipX.animateTo(x, tween(240, easing = CrushMotion.Ease))
            }
            Crossfade(hint, Modifier.fillMaxWidth().height(HintH).layout { m, c ->
                val p = m.measure(c.copy(minWidth = 0))
                val w = if (c.hasBoundedWidth) c.maxWidth else p.width // unbounded while full screen measures the row's intrinsic width
                layout(w, p.height) { p.place((tipX.value - p.width / 2f).roundToInt().coerceIn(0, maxOf(0, w - p.width)), 0) }
            }, animationSpec = tween(150), label = "hint") { h ->
                if (h == SUN) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Dimmer", fontSize = CrushType.Caption, color = CrushColors.Text, maxLines = 1)
                    // Three dots, one lit per dim level (none when off); they step as OK cycles.
                    val lit = dimLevel(sunPref)
                    Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(3) { i -> Box(Modifier.size(4.dp).background(if (i < lit) CrushColors.Text else CrushColors.Text.copy(alpha = 0.25f), CircleShape)) }
                    }
                } else if (h == GLOW) Text(if (glowOn) "Bottom glow on" else "Bottom glow off", fontSize = CrushType.Caption, color = CrushColors.Text, maxLines = 1)
                else if (h != null) Text(h, fontSize = CrushType.Caption, color = CrushColors.Text, maxLines = 1)
            }
    }
}

private const val SUN = "\u0000sun" // marks the dim button, whose label follows the pref
private const val GLOW = "\u0000glow" // marks the glow button, whose label follows the pref
private const val K_GLOW = "music.tintBackdrop" // the same switch as Settings' "Album-colour glow"
private const val WALL = "Next wallpaper" // the chip: first in the row


/** A control that is no stop while [hidden], unless it holds focus already. */
private fun Modifier.stop(hidden: Boolean, focused: Boolean) = focusProperties { canFocus = !hidden || focused }

/** The wallpaper chip: the name (crossfaded, the width of the longest so nothing shifts) and a cycle mark; OK steps to the next wallpaper. */
@Composable
private fun WallpaperChip(name: String, star: Boolean, onClick: () -> Unit, hidden: Boolean, modifier: Modifier, seen: (String, Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fill by animateFloatAsState(if (focused) 1f else 0f, tween(150), label = "chip-fill")
    val ink = androidx.compose.ui.graphics.lerp(CrushColors.Text, CrushColors.Background, fill)
    Row(modifier.stop(hidden, focused).onFocusChanged { focused = it.hasFocus; seen(WALL, it.hasFocus) }
        .height(ButtonH)
        .drawBehind { drawRoundRect(Color.Black.copy(alpha = 0.35f), cornerRadius = CornerRadius(size.height / 2)); drawRoundRect(Color.White.copy(alpha = 0.92f * fill), cornerRadius = CornerRadius(size.height / 2)) }
        .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
        .padding(start = CrushSpace.M, end = CrushSpace.S), verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.CenterStart) {
            Visualizers.all.forEach { v -> Row(Modifier.alpha(0f), verticalAlignment = Alignment.CenterVertically) {
                if (v.id == "all") Icon(Star, null, Modifier.padding(end = 5.dp).size(14.dp))
                Text(v.name, fontSize = CrushType.Label, fontWeight = FontWeight.Medium, maxLines = 1)
            } }
            Crossfade(name to star, animationSpec = tween(SWITCH_MS), label = "chip-name") { (n, s) -> Row(verticalAlignment = Alignment.CenterVertically) {
                if (s) Icon(Star, null, Modifier.padding(end = 5.dp).size(14.dp), tint = ink)
                Text(n, fontSize = CrushType.Label, fontWeight = FontWeight.Medium, color = ink, maxLines = 1)
            } }
        }
        Icon(Cycle, null, Modifier.padding(start = 6.dp).size(15.dp), tint = ink)
    }
}

/** A small icon button: a dark disc for readability, a filled white one with a dark icon while focused. Its label is reported through [seen] and shown on the channel's one fixed line. */
@Composable
private fun LabeledIcon(icon: ImageVector, label: String, onClick: () -> Unit, hidden: Boolean, modifier: Modifier, seen: (String, Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fill by animateFloatAsState(if (focused) 1f else 0f, tween(150), label = "button-fill")
    Box(modifier.stop(hidden, focused).onFocusChanged { focused = it.hasFocus; seen(label, it.hasFocus) }.size(ButtonH)
        .drawBehind { drawCircle(Color.Black.copy(alpha = 0.35f)); drawCircle(Color.White, alpha = 0.92f * fill) }
        .clickable(remember { MutableInteractionSource() }, null, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(18.dp), tint = androidx.compose.ui.graphics.lerp(CrushColors.Text, CrushColors.Background, fill))
    }
}

/**
 * The visualizer alone. At rest only the music card's cover and title show, bottom left. Any key wakes the page (that key does
 * nothing else): the card expands and takes focus, and the wallpaper's details and controls appear bottom right, a RIGHT away.
 * BACK or 7 s without a key puts it back to rest; BACK at rest returns.
 */
@Composable
private fun ChannelFull(vizId: String, switch: (Int) -> Unit, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    val card = remember { FocusRequester() }
    val chip = remember { FocusRequester() }
    var active by remember { mutableStateOf(false) }
    var keys by remember { mutableIntStateOf(0) } // restarts the idle timer
    val swallowUp = remember { BooleanArray(1) }
    val shown by animateFloatAsState(if (active) 1f else 0f, tween(300), label = "full-controls")
    fun rest() { active = false; runCatching { focus.requestFocus() } }
    ScaledDialog({ if (active) rest() else onBack() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        // Once awake (and the controls focusable), focus goes to the music card, or the controls when the card has nothing to focus.
        LaunchedEffect(active) { if (active && runCatching { card.requestFocus() }.isFailure) runCatching { chip.requestFocus() } }
        LaunchedEffect(keys, active) { if (active) { delay(IDLE_FADE_MS); rest() } }
        Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(focus).onPreviewKeyEvent { e ->
            keys++
            when {
                // Handled here: left to Compose, BACK first moves focus out ("Exit") and never reaches the dialog's dismiss.
                e.key == Key.Back -> { if (e.type == KeyEventType.KeyUp) { if (active) rest() else onBack() }; true }
                !active && e.type == KeyEventType.KeyDown && wakeSwallows(e.key) -> { active = true; swallowUp[0] = true; true } // only wakes
                swallowUp[0] && e.type == KeyEventType.KeyUp -> { swallowUp[0] = false; true }
                else -> false
            }
        }.focusable()) {
            VizStage(vizId, Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight(0.3f).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
            MusicBackdrop(Modifier.fillMaxSize()) // the bottom glow, as on Home; nothing while it is switched off
            // Left: the music card, growing upwards from the bottom edge.
            Box(Modifier.align(Alignment.BottomStart).padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.L)) {
                MusicCard(card, chip, active, { onBack(); PlayerNav.open() })
            }
            // Right: what the wallpaper shows, over its controls; only while awake.
            Column(Modifier.align(Alignment.BottomEnd).padding(end = CrushDims.ScreenPadding, bottom = CrushSpace.L)
                .graphicsLayer { alpha = shown; translationY = (1f - shown) * 8.dp.toPx() },
                horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
                WallDetails(vizId, Modifier.width(320.dp).height(ButtonH))
                ControlRow(vizId, !active, chip, { switch(1) }, null, { runCatching { card.requestFocus() } }, {}, Modifier.width(IntrinsicSize.Max), leaveLeft = true, glowBtn = true)
            }
        }
    }
}
