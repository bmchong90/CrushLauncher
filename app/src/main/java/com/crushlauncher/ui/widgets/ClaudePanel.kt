package com.crushlauncher.ui.widgets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.NoTextScale

/** Placeholder phase: the panel shows [ClaudeFake] sessions while pref `claude.demo` is "1". */
const val PREF_CLAUDE_DEMO = "claude.demo"

enum class ClaudeState { NeedsInput, Working, Done, Idle }
data class ClaudeAgent(val type: String, val running: Boolean)
enum class ClaudeTaskStatus { Pending, Active, Done }
data class ClaudeTask(val text: String, val status: ClaudeTaskStatus)
data class ClaudeSession(val id: String, val title: String, val state: ClaudeState, val activity: String?, val agents: List<ClaudeAgent>, val tasks: List<ClaudeTask> = emptyList())

/**
 * Demo data. Turn it on (debuggable build, app stopped) by appending the DataStore entry `claude.demo` = "1":
 * `adb shell "run-as com.crushlauncher sh -c \"printf '\\x0a\\x12\\x0a\\x0bclaude.demo\\x12\\x03\\x2a\\x01\\x31' >> files/datastore/crush_prefs.preferences_pb\""`
 * (a repeated map entry; remove it by clearing app data). Phase 3 replaces this with the real feed.
 */
object ClaudeFake {
    val sessions = listOf(
        ClaudeSession("a", "CrushLauncher", ClaudeState.NeedsInput, "Waiting for approval: run tests", emptyList()),
        ClaudeSession("b", "claude-hub", ClaudeState.Working, "Editing ClaudePanel.kt", listOf(ClaudeAgent("Explore", true), ClaudeAgent("general-purpose", true), ClaudeAgent("code-reviewer", false), ClaudeAgent("test-runner", false)),
            listOf(
                ClaudeTask("Read the hub protocol", ClaudeTaskStatus.Done), ClaudeTask("Sketch the panel layout", ClaudeTaskStatus.Done),
                ClaudeTask("Restyle ClaudePanel.kt", ClaudeTaskStatus.Active), ClaudeTask("Add dot-matrix spinner", ClaudeTaskStatus.Pending),
                ClaudeTask("Verify on the emulator and report back with screenshots", ClaudeTaskStatus.Pending),
            )),
        ClaudeSession("c", "Docs", ClaudeState.Done, "Finished 2 minutes ago", emptyList()),
        ClaudeSession("d", "scratch-experiments-with-a-very-long-folder-name", ClaudeState.Idle, "Idle for 12 minutes", emptyList()),
        ClaudeSession("e", "notes", ClaudeState.Done, "Finished 1 hour ago", emptyList()),
        ClaudeSession("f", "infra", ClaudeState.Idle, "Idle for 2 hours", emptyList()),
    )
}

/** True while the Claude panel is visible beside the bar: the stocks widget then shows its stacked view (the saved pref is untouched). */
val LocalForceStack = compositionLocalOf { false }

val ClaudePanelWidth = 206.dp
private val PanelGap = 12.dp
private const val MaxCards = 4
private const val MaxAgents = 3

// Industrial-brutalist terminal palette: one accent (red, needs input), one green dot (live), nothing else coloured.
private val Substrate = Color(0xFF0A0A0A)
private val Phosphor = Color(0xFFEAEAEA)
private val DimText = Color(0xFF8A8A8A)
private val Hazard = Color(0xFFE61919)
private val LiveGreen = Color(0xFF4AF626)
private val Mono = FontFamily.Monospace
private val BigSp = 9.7.sp // ~15.5 px at 1080p (base density), cap height ~11 px
private val SmallSp = 8.1.sp // ~13 px
private const val MaxTasks = 5

/** Narrows the bar by the panel's width and gap while the panel is out ([collapse] 1 = away: full width again). */
fun Modifier.yieldTo(panel: Boolean, collapse: State<Float>) = if (!panel) this else layout { m, c ->
    val p = m.measure(c.copy(maxWidth = (c.maxWidth - ((ClaudePanelWidth + PanelGap) * (1f - collapse.value)).roundToPx()).coerceAtLeast(0)))
    layout(p.width, p.height) { p.place(0, 0) }
}

/**
 * Claude Code sessions as a square terminal block to the right of the bar. It does not dock: when the bar docks or hides
 * ([collapseProgress] 0..1) it slides up and fades, except that a blinking `[!] N INPUT` chip stays top-right while a session needs input.
 * [expandProgress] is reserved. Nothing here takes focus. Text ignores the user's text scale (fixed sizes keep the rows on one line).
 */
@Composable
fun ClaudePanel(sessions: List<ClaudeSession>, expandProgress: State<Float>, collapseProgress: State<Float>, modifier: Modifier = Modifier) = NoTextScale {
    val needs = sessions.count { it.state == ClaudeState.NeedsInput }
    val working = sessions.count { it.state == ClaudeState.Working }
    val active by remember(needs) { derivedStateOf { collapseProgress.value < 1f || needs > 0 } }
    val motion = rememberClaudeMotion(active && sessions.isNotEmpty())
    val maxHeight = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height.toDp() - 140.dp).coerceAtLeast(120.dp) }
    val counts = listOfNotNull(needs.takeIf { it > 0 }?.let { "$it INPUT" }, working.takeIf { it > 0 }?.let { "$it RUN" }).joinToString(" / ")
    val shown = sessions.take(MaxCards)
    val fade = tween<Float>(150, easing = LinearEasing)
    Box(modifier) {
        LazyColumn(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = CrushSpace.M, end = CrushDims.ScreenPadding)
                .graphicsLayer {
                    val d = collapseProgress.value
                    translationY = -(CrushSpace.M.toPx() + size.height) * d
                    alpha = 1f - d
                }
                .width(ClaudePanelWidth)
                .heightIn(max = maxHeight)
                .background(Substrate)
                .animateContentSize(tween(150, easing = LinearEasing))
                .terminalFrame(),
            userScrollEnabled = false,
        ) {
            item(key = "header") {
                Row(Modifier.animateItem().padding(horizontal = 7.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Mono("[ CLAUDE ]", Phosphor, false)
                    Mono(counts, DimText, false, Modifier.weight(1f).padding(horizontal = 6.dp), end = true)
                    Spacer(Modifier.size(5.dp).background(LiveGreen, CircleShape))
                    Mono(" LIVE", Phosphor, false)
                }
            }
            itemsIndexed(shown, key = { _, s -> s.id }) { i, s -> SessionRow(i, s, motion, Modifier.animateItem(fade, tween(150), fade)) }
            if (sessions.size > shown.size) item(key = "more") {
                Mono("+${sessions.size - shown.size} MORE", DimText, false, Modifier.animateItem(fade, tween(150), fade).fillMaxWidth().rule().padding(horizontal = 7.dp, vertical = 3.dp))
            }
        }
        if (needs > 0) AttentionChip(needs, motion, collapseProgress, Modifier.align(Alignment.TopEnd).padding(top = CrushSpace.M, end = CrushDims.ScreenPadding))
    }
}

/** 1 px phosphor frame and tiny corner crosshairs (built once per size, no per-frame work). */
private fun Modifier.terminalFrame() = drawWithCache {
    val px = 1.dp.toPx()
    val arm = 3.dp.toPx()
    val corners = listOf(Offset.Zero, Offset(size.width, 0f), Offset(0f, size.height), Offset(size.width, size.height))
    onDrawWithContent {
        drawContent()
        drawRect(Phosphor.copy(alpha = 0.35f), Offset(px / 2, px / 2), Size(size.width - px, size.height - px), style = Stroke(px))
        corners.forEach { c ->
            drawLine(Phosphor, c.copy(x = c.x - arm), c.copy(x = c.x + arm), px)
            drawLine(Phosphor, c.copy(y = c.y - arm), c.copy(y = c.y + arm), px)
        }
    }
}

private fun Modifier.rule() = drawBehind { drawRect(Phosphor.copy(alpha = 0.18f), size = Size(size.width, 1.dp.toPx())) }

@Composable
private fun Mono(text: String, color: Color, big: Boolean, modifier: Modifier = Modifier, end: Boolean = false, strike: Boolean = false) = Text(
    text, color = color, fontFamily = Mono, fontSize = if (big) BigSp else SmallSp, lineHeight = if (big) 12.sp else 10.sp,
    letterSpacing = 0.05.em, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier,
    textDecoration = if (strike) TextDecoration.LineThrough else null,
    textAlign = if (end) androidx.compose.ui.text.style.TextAlign.End else null,
)

@Composable
private fun SessionRow(index: Int, s: ClaudeSession, motion: ClaudeMotion, modifier: Modifier = Modifier) {
    val needs = s.state == ClaudeState.NeedsInput
    val quiet = s.state == ClaudeState.Done || s.state == ClaudeState.Idle
    Column(
        modifier
            .fillMaxWidth()
            .rule()
            .drawBehind { if (needs) { val w = 2.dp.toPx(); drawRect(Hazard, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w)) } }
            .padding(horizontal = 7.dp, vertical = 5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Mono("%02d %s".format(index + 1, s.title.uppercase()), if (quiet) DimText else Phosphor, true, Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            Tag(s.state, motion)
        }
        s.activity?.let { a ->
            Row(Modifier.padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Mono("> $a", DimText, false, Modifier.weight(1f, fill = false))
                if (s.state == ClaudeState.Working) Cursor(motion)
            }
        }
        if (s.tasks.isNotEmpty()) {
            val at = s.tasks.indexOfFirst { it.status == ClaudeTaskStatus.Active }.takeIf { it >= 0 } ?: s.tasks.indexOfFirst { it.status == ClaudeTaskStatus.Pending }.coerceAtLeast(0)
            val from = (at - 2).coerceIn(0, (s.tasks.size - MaxTasks).coerceAtLeast(0))
            Column(Modifier.padding(top = 2.dp)) {
                s.tasks.subList(from, minOf(from + MaxTasks, s.tasks.size)).forEach { TaskLine(it, motion) }
                if (s.tasks.size > MaxTasks) Mono("+${s.tasks.size - MaxTasks} MORE", DimText, false)
            }
        }
        val rows = s.agents.take(MaxAgents)
        Column(Modifier.animateContentSize(tween(150, easing = LinearEasing))) {
            rows.forEachIndexed { i, a -> key(i) { AgentRow(a, last = i == rows.lastIndex && s.agents.size == rows.size, motion) } }
            if (s.agents.size > rows.size) Mono("└─ +${s.agents.size - rows.size} MORE", DimText, false)
        }
    }
}

@Composable
private fun Tag(state: ClaudeState, motion: ClaudeMotion) = when (state) {
    ClaudeState.NeedsInput -> {
        val on by motion.slow
        Mono("[ INPUT ]", if (on) Substrate else Hazard, true, Modifier.background(if (on) Hazard else Color.Transparent))
    }
    ClaudeState.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
        Mono("[ RUN ", Phosphor, true); DotSpinner(10.dp, motion); Mono(" ]", Phosphor, true)
    }
    ClaudeState.Done -> Mono("[ DONE ]", DimText, true)
    ClaudeState.Idle -> Mono("[ IDLE ]", DimText.copy(alpha = 0.6f), true)
}

@Composable
private fun TaskLine(t: ClaudeTask, motion: ClaudeMotion) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(21.dp)) {
        when (t.status) {
            ClaudeTaskStatus.Active -> DotSpinner(8.dp, motion)
            ClaudeTaskStatus.Done -> Mono("[x]", DimText, false)
            ClaudeTaskStatus.Pending -> Mono("[ ]", DimText, false)
        }
    }
    Mono(t.text, if (t.status == ClaudeTaskStatus.Active) Phosphor else DimText, false, Modifier.weight(1f), strike = t.status == ClaudeTaskStatus.Done)
}

/** 3x3 square dots; a 3-dot snake runs round the ring, hard steps. The frame is read in the draw block only. */
@Composable
private fun DotSpinner(size: androidx.compose.ui.unit.Dp, motion: ClaudeMotion) {
    Spacer(Modifier.size(size).drawBehind {
        val cell = this.size.width / 3f
        val dot = cell * 0.72f
        val head = motion.spin.value
        for (k in 0 until 8) {
            val (cx, cy) = Ring[k]
            val c = when ((head - k + 8) % 8) { 0 -> Phosphor; 1 -> Phosphor.copy(alpha = 0.6f); 2 -> Phosphor.copy(alpha = 0.3f); else -> DimText.copy(alpha = 0.22f) }
            drawRect(c, Offset(cx * cell + (cell - dot) / 2, cy * cell + (cell - dot) / 2), Size(dot, dot))
        }
    })
}

private val Ring = listOf(0 to 0, 1 to 0, 2 to 0, 2 to 1, 2 to 2, 1 to 2, 0 to 2, 0 to 1)

@Composable
private fun Cursor(motion: ClaudeMotion) {
    val on by motion.cursor
    Mono("\u2588", if (on) DimText else Color.Transparent, false)
}

@Composable
private fun AgentRow(a: ClaudeAgent, last: Boolean, motion: ClaudeMotion) {
    val enter = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        enter,
        enter = if (motion.reduce) fadeIn(snap()) else fadeIn(tween(150, easing = LinearEasing)) + expandVertically(tween(150, easing = LinearEasing)),
        exit = fadeOut(tween(150, easing = LinearEasing)) + shrinkVertically(tween(150, easing = LinearEasing)),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Mono((if (last) "\u2514\u2500 " else "\u251C\u2500 ") + a.type.uppercase(), if (a.running) Phosphor else DimText, false, Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            if (a.running) Row(verticalAlignment = Alignment.CenterVertically) { Mono("RUN ", Phosphor, false); DotSpinner(8.dp, motion) } else Mono("OK", DimText, false)
        }
    }
}

@Composable
private fun AttentionChip(n: Int, motion: ClaudeMotion, collapse: State<Float>, modifier: Modifier = Modifier) {
    val on by motion.slow
    Mono(
        "[!] $n INPUT", if (on) Substrate else Hazard, true,
        modifier
            .graphicsLayer { alpha = collapse.value; translationY = -8.dp.toPx() * (1f - collapse.value) }
            .background(if (on) Hazard else Substrate)
            .border(1.dp, Hazard)
            .padding(horizontal = 6.dp, vertical = 3.dp),
    )
}
