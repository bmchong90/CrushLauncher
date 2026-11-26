package com.crushlauncher.ui.home

import android.os.SystemClock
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
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.crushlauncher.media.viz.MagazineCaption
import com.crushlauncher.media.viz.Visualizers
import com.crushlauncher.media.viz.isIssueUrl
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
private const val LOOK_ALPHA = 0.85f // sits behind the UI in the channel; full screen shows it at full strength
private val Fullscreen = icon("fullscreen", "M4,9V4h5 M20,9V4h-5 M4,15v5h5 M20,15v5h-5")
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
    Text(line, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/** The caption: the magazine's name, edition and date (and its source, tiny) while the Magazine shows; the song otherwise. */
@Composable
private fun Caption(vizId: String, modifier: Modifier = Modifier) {
    val info by MagazineCaption.info.collectAsState()
    val i = info
    if (vizId == "magazine" && i != null) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(i.title, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            i.published?.let { Text(it, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1) }
            Text("driftmagarchive.com", fontSize = CrushType.Caption * 0.85f, color = CrushColors.TextDim.copy(alpha = 0.45f), maxLines = 1)
        }
    } else SongLine(modifier)
}

@Composable
private fun VizStage(id: String, modifier: Modifier = Modifier) {
    val palette by Music.palette.collectAsState()
    val levels = rememberAudioLevels()
    Crossfade(id, modifier, animationSpec = tween(SWITCH_MS), label = "viz") { v -> Visualizers.byId(v).content(levels, palette, Modifier.fillMaxSize()) }
}

/**
 * The preview area while music plays: the current visualizer, dissolving into the page at the top and bottom. One focus stop
 * (UP from the apps row): with focus a control line fades in at the bottom left. LEFT/RIGHT switch visualizers, OK opens full screen,
 * DOWN steps onto the two small buttons (settings, full screen), UP from them back.
 */
@Composable
fun MusicChannel(focusable: Boolean, onLost: () -> Unit, requester: FocusRequester, onFocus: (Boolean) -> Unit, onDown: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val vizId by remember { prefs.string(K_VIZ, "magazine") }.collectAsState("magazine")
    val viz = Visualizers.byId(vizId)
    val self = requester
    val gear = remember { FocusRequester() }
    val has = remember { BooleanArray(2) } // [0] focus anywhere inside, [1] on the area itself
    var hasFocus by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    val overlay by animateFloatAsState(if (hasFocus) 1f else 0f, tween(300), label = "channel-overlay")
    DisposableEffect(Unit) { onDispose { if (has[0]) onLost() } }
    fun switch(d: Int) { scope.launch { prefs.setString(K_VIZ, Visualizers.step(vizId, d).id) } }

    var keys: Modifier = Modifier
    if (focusable) keys = keys.focusRequester(self)
        .onFocusChanged { has[0] = it.hasFocus; has[1] = it.isFocused; hasFocus = it.hasFocus; onFocus(it.hasFocus) }
        .onKeyEvent { e -> // after the buttons have had their say, so only the area itself gets here with LEFT/RIGHT/OK
            val d = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
            val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
            val down = e.key == Key.DirectionDown
            when {
                !has[1] -> false
                d != 0 -> { if (e.type == KeyEventType.KeyDown) switch(d); true }
                ok -> { if (e.type == KeyEventType.KeyUp) full = true; true } // on key up, so the dialog does not see the press that opened it
                down && overlay > 0.5f -> { if (e.type == KeyEventType.KeyDown) runCatching { gear.requestFocus() }; true }
                else -> false
            }
        }
        .focusable()
    Box(Modifier.fillMaxSize().then(keys)) {
        if (!full) Box(Modifier.fillMaxSize().graphicsLayer { alpha = LOOK_ALPHA; compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = Brush.verticalGradient(0f to Color.Black, *SoftFade, 1f to Color.Transparent) // edge to edge at the top; the last 30% melts into the page
                onDrawWithContent { drawContent(); drawRect(fade, blendMode = BlendMode.DstIn) }
            }) { VizStage(vizId) }
        // Soft scrim, so the text never sits on bare art.
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight(0.5f).graphicsLayer { alpha = overlay }
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.6f to Color.Black.copy(alpha = 0.55f), 1f to Color.Transparent))) // no edge at the bottom
        Column(Modifier.align(Alignment.BottomStart).padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.M + RowsLap).fillMaxWidth(0.5f)
            .graphicsLayer { alpha = overlay; translationY = (1f - overlay) * 8.dp.toPx() },
            verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
            Text("‹  ${viz.name}  ›", fontSize = CrushType.Heading, fontWeight = FontWeight.Medium)
            Caption(vizId)
            Row(Modifier.padding(top = CrushSpace.S).onPreviewKeyEvent { e ->
                when (e.key) { // UP back to the area, DOWN on to the apps row (below the fold until focus gets there)
                    Key.DirectionUp -> { if (e.type == KeyEventType.KeyDown) runCatching { self.requestFocus() }; true }
                    Key.DirectionDown -> { if (e.type == KeyEventType.KeyDown) onDown(); true }
                    else -> false
                }
            }, horizontalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
                val reachable = Modifier.focusProperties { canFocus = overlay > 0.5f } // hidden buttons are not stops
                LabeledIcon(CrushIcons.Settings, "Settings", { settings = true }, reachable.focusRequester(gear))
                LabeledIcon(Fullscreen, "Full screen", { full = true }, reachable)
                // OK steps through the dim levels; the label beside the focused button names the new one at once.
                val dimPref by remember { prefs.string(K_DIM, "low") }.collectAsState("low")
                val at = DIM_CHOICES.indexOfFirst { it.second == dimPref }.takeIf { it >= 0 } ?: 1
                LabeledIcon(Sun, if (at == 0) "Pages not dimmed" else "Pages dimmed: ${DIM_CHOICES[at].first}", {
                    scope.launch { prefs.setString(K_DIM, DIM_CHOICES[(at + 1) % DIM_CHOICES.size].second) }
                }, reachable)
            }
        }
    }
    if (settings) ChannelSettings(vizId, { settings = false; scope.launch { delay(300); runCatching { gear.requestFocus() } } }) { scope.launch { prefs.setString(K_VIZ, it) } }
    if (full) ChannelFull(vizId, ::switch) { full = false; scope.launch { delay(300); runCatching { self.requestFocus() } } }
}

/** A small icon button whose short [label] shows beside it while it has focus. */
@Composable
private fun LabeledIcon(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    Row(Modifier.onFocusChanged { focused = it.hasFocus }, verticalAlignment = Alignment.CenterVertically) {
        CrushIconButton(icon, label, onClick, modifier, size = 32.dp)
        if (focused) Text(label, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, modifier = Modifier.padding(start = CrushSpace.Xs))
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
    CrushDialog("Music channel", onDismiss, width = 380.dp) {
        Text("Visualizer", fontSize = CrushType.Label, color = CrushColors.TextDim, modifier = Modifier.padding(start = CrushSpace.S, top = CrushSpace.S))
        Visualizers.all.forEach { v ->
            CrushListItem(v.id == vizId, { pick(v.id) }, { Text(v.name, fontSize = CrushType.Body) }, Modifier.then(if (v.id == vizId) Modifier.dialogEntry() else Modifier), trailingContent = { if (v.id == vizId) Text("Selected", fontSize = CrushType.Label) })
        }
        SwitchRow(K_ON, "Music channel on Home", "Show the visualizer instead of the news while music plays.")
        PrefChoice("Dim pages", K_DIM, DIM_CHOICES, indexOf = { s -> DIM_CHOICES.indexOfFirst { it.second == s }.takeIf { it >= 0 } ?: 1 })
        Text("Magazine issue page", fontSize = CrushType.Label, color = CrushColors.TextDim)
        CrushField(issue, { issue = it }, DEFAULT_ISSUE, Modifier.fillMaxWidth())
        DialogRow("Use") { if (isIssueUrl(issue)) scope.launch { prefs.setString(K_ISSUE, issue.trim()) } }
        Text("Pages from driftmagarchive.com", fontSize = CrushType.Label, color = CrushColors.TextDim)
    }
}
