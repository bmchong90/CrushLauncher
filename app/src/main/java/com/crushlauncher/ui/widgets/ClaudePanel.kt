package com.crushlauncher.ui.widgets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.media.liquidGlass
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushFont
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.NoTextScale
import kotlinx.coroutines.delay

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
    /** Demo clock: ClaudePanel bumps it every 4 s while it shows these sessions, so states cycle (b: Working<->Done, a: NeedsInput x2 then Working x2). */
    val phase = mutableIntStateOf(0)
    fun isDemo(sessions: List<ClaudeSession>) = sessions.firstOrNull()?.id?.startsWith("demo-") == true

    private val plan = listOf("Read the hub protocol", "Sketch the panel layout", "Restyle ClaudePanel.kt", "Add dot-matrix spinner", "Verify on the emulator and report back with screenshots")
    val sessions: List<ClaudeSession>
        get() {
            val p = phase.intValue
            val bDone = p % 2 == 1
            val aNeeds = (p / 2) % 2 == 0
            return listOf(
                if (aNeeds) ClaudeSession("demo-a", "CrushLauncher", ClaudeState.NeedsInput, "Waiting for approval: run tests", emptyList())
                else ClaudeSession("demo-a", "CrushLauncher", ClaudeState.Working, "Running tests", emptyList()),
                ClaudeSession("demo-b", "claude-hub", if (bDone) ClaudeState.Done else ClaudeState.Working, if (bDone) "Finished just now" else "Editing ClaudePanel.kt",
                    listOf(ClaudeAgent("Explore", !bDone), ClaudeAgent("general-purpose", !bDone), ClaudeAgent("code-reviewer", false), ClaudeAgent("test-runner", false)),
                    plan.mapIndexed { i, t -> ClaudeTask(t, if (bDone || i < 2) ClaudeTaskStatus.Done else if (i == 2) ClaudeTaskStatus.Active else ClaudeTaskStatus.Pending) }),
                ClaudeSession("demo-c", "Docs", ClaudeState.Done, "Finished 2 minutes ago", emptyList()),
                ClaudeSession("demo-d", "scratch-experiments-with-a-very-long-folder-name", ClaudeState.Idle, "Idle for 12 minutes", emptyList()),
                ClaudeSession("demo-e", "notes", ClaudeState.Done, "Finished 1 hour ago", emptyList()),
                ClaudeSession("demo-f", "infra", ClaudeState.Idle, "Idle for 2 hours", emptyList()),
            )
        }
}

/** True while the Claude panel is visible beside the bar: the stocks widget then shows its stacked view (the saved pref is untouched). */
val LocalForceStack = compositionLocalOf { false }

val ClaudePanelWidth = 290.dp // ~464 px at 1080p
private val PanelGap = 12.dp
private const val MaxCards = 4
private const val MaxAgents = 3
private const val MaxTasks = 5

// Fixed sizes (the panel ignores the text-size setting); 1 sp = 1.6 px at 1080p.
private val TitleSp = 11.6.sp // ~18.5 px
private val BodySp = 9.8.sp // ~15.7 px
private val SmallSp = 8.6.sp // ~13.8 px
private val Mono = FontFamily.Monospace
private val CardShape = RoundedCornerShape(14.dp)
private val Sky = Color(0xFF6EA8FF) // working: clearly blue on the dark glass
private val Amber = Color(0xFFF5A524) // needs you: warm, far from the blue
private val Neutral = Color(0xFFB5B5B5) // done checks and dimmed rows: no green anywhere

/** Narrows the bar by the panel's width and gap while the panel is out ([collapse] 1 = away: full width again). */
fun Modifier.yieldTo(panel: Boolean, collapse: State<Float>) = if (!panel) this else layout { m, c ->
    val p = m.measure(c.copy(maxWidth = (c.maxWidth - ((ClaudePanelWidth + PanelGap) * (1f - collapse.value)).roundToPx()).coerceAtLeast(0)))
    layout(p.width, p.height) { p.place(0, 0) }
}

/**
 * Claude Code sessions as a small glass island to the right of the bar, cards inside. It does not dock: when the bar docks or hides
 * ([collapseProgress] 0..1) it slides up and fades, except that a breathing chip stays top-right while a session needs input.
 * [expandProgress] is reserved. Nothing here takes focus. Text ignores the user's text scale (fixed sizes keep the rows on one line).
 */
@Composable
fun ClaudePanel(sessions: List<ClaudeSession>, expandProgress: State<Float>, collapseProgress: State<Float>, modifier: Modifier = Modifier) = NoTextScale {
    val still = remember { mutableFloatStateOf(0f) }
    val needs = sessions.count { it.state == ClaudeState.NeedsInput }
    val working = sessions.count { it.state == ClaudeState.Working }
    val active by remember(needs) { derivedStateOf { collapseProgress.value < 1f || needs > 0 } }
    val motion = rememberClaudeMotion(active && sessions.isNotEmpty())
    val maxHeight = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height.toDp() - 140.dp).coerceAtLeast(120.dp) }
    val demo = ClaudeFake.isDemo(sessions)
    LaunchedEffect(demo) { while (demo) { delay(4000); ClaudeFake.phase.intValue++ } }
    val shown = sessions.take(MaxCards)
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
                .liquidGlass(RoundedCornerShape(24.dp), still, null)
                .animateContentSize(CrushMotion.snap())
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            userScrollEnabled = false,
        ) {
            item(key = "header") {
                Row(Modifier.animateItem().fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Sans("Claude", CrushColors.TextDim, SmallSp, FontWeight.Medium)
                    Spacer(Modifier.weight(1f))
                    if (needs > 0) {
                        AttentionIcon(motion, 11.dp)
                        Sans("$needs", CrushColors.TextSecondary, SmallSp, FontWeight.Medium, Modifier.padding(start = 4.dp))
                    }
                    if (working > 0) {
                        DotLoader(motion, 10.dp, Sky, Modifier.padding(start = if (needs > 0) 10.dp else 0.dp), n = 5, pattern = DotPattern.Ripple)
                        Sans("$working", CrushColors.TextSecondary, SmallSp, FontWeight.Medium, Modifier.padding(start = 4.dp))
                    }
                }
            }
            items(shown, key = { it.id }) { SessionCard(it, motion, Modifier.animateItem()) }
            if (sessions.size > shown.size) item(key = "more") {
                Sans("+${sessions.size - shown.size} more", CrushColors.TextSecondary, SmallSp, FontWeight.Normal, Modifier.animateItem().padding(horizontal = 4.dp))
            }
        }
        if (needs > 0) AttentionChip(needs, motion, collapseProgress, Modifier.align(Alignment.TopEnd).padding(top = CrushSpace.M, end = CrushDims.ScreenPadding))
    }
}

@Composable
private fun Sans(text: String, color: Color, size: androidx.compose.ui.unit.TextUnit, weight: FontWeight, modifier: Modifier = Modifier, end: Boolean = false) = Text(
    text, color = color, fontFamily = CrushFont, fontSize = size, fontWeight = weight, lineHeight = size * 1.3f, letterSpacing = 0.sp,
    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier, textAlign = if (end) TextAlign.End else null,
)

@Composable
private fun Code(text: String, color: Color, modifier: Modifier = Modifier) = Text(
    text, color = color, fontFamily = Mono, fontSize = BodySp, lineHeight = BodySp * 1.3f, letterSpacing = 0.sp,
    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier,
)

/** A soft highlight band sweeping left to right across the text pixels only. The sweep is read in the draw block. */
private fun Modifier.shimmer(motion: ClaudeMotion, on: Boolean) = if (!on || motion.reduce) this else this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val x = motion.sweep() * size.width
        val half = size.width * 0.22f
        drawRect(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.6f), Color.Transparent), startX = x - half, endX = x + half),
            blendMode = BlendMode.SrcAtop,
        )
    }

private fun <T> spec(m: ClaudeMotion, ms: Int) = if (m.reduce) snap<T>() else tween<T>(ms, easing = CrushMotion.Ease)

@Composable
private fun SessionCard(s: ClaudeSession, motion: ClaudeMotion, modifier: Modifier = Modifier) {
    val needs = s.state == ClaudeState.NeedsInput
    val working = s.state == ClaudeState.Working
    val done = s.state == ClaudeState.Done
    val slow = if (motion.reduce) snap<Float>() else tween(600, easing = CrushMotion.Ease)
    val dim by animateFloatAsState(if (done) 0.72f else 1f, slow, label = "dim")
    val needsW by animateFloatAsState(if (needs) 1f else 0f, if (motion.reduce) snap() else tween(450, easing = CrushMotion.Ease), label = "needs")
    Column(
        modifier
            .graphicsLayer { alpha = dim }
            .drawBehind {
                val r = CornerRadius(14.dp.toPx())
                drawRoundRect(CrushColors.Glass, cornerRadius = r)
                drawRoundRect(CrushColors.Hairline, cornerRadius = r, style = Stroke(1.dp.toPx()))
                if (needsW > 0f) {
                    val b = motion.breath() * needsW
                    drawRoundRect(Amber.copy(alpha = 0.07f * b), cornerRadius = r)
                    for (i in 1..3) { // soft glow outside the edge
                        val g = i * 2.dp.toPx()
                        drawRoundRect(Amber.copy(alpha = 0.07f * b / i), Offset(-g / 2, -g / 2), androidx.compose.ui.geometry.Size(size.width + g, size.height + g), CornerRadius(14.dp.toPx() + g / 2), Stroke(g))
                    }
                    drawRoundRect(Amber.copy(alpha = 0.7f * b), cornerRadius = r, style = Stroke(1.dp.toPx()))
                }
            }
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Sans(s.title, if (s.state == ClaudeState.Idle) CrushColors.TextDim else CrushColors.Text, TitleSp, FontWeight.Medium, Modifier.weight(1f))
            StateIcon(s.state, motion)
        }
        Crossfade(s.activity, animationSpec = if (motion.reduce) snap() else CrushMotion.fade(260), label = "activity") { a ->
            if (a != null) Code(a, CrushColors.TextSecondary, Modifier.padding(top = 3.dp).shimmer(motion, working))
        }
        if (s.tasks.isNotEmpty()) {
            val at = s.tasks.indexOfFirst { it.status == ClaudeTaskStatus.Active }.takeIf { it >= 0 } ?: s.tasks.indexOfFirst { it.status == ClaudeTaskStatus.Pending }.coerceAtLeast(0)
            val from = (at - 2).coerceIn(0, (s.tasks.size - MaxTasks).coerceAtLeast(0))
            val doneN = s.tasks.count { it.status == ClaudeTaskStatus.Done }
            Column(Modifier.padding(top = 9.dp).animateContentSize(CrushMotion.snap()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label("Tasks  $doneN/${s.tasks.size}")
                s.tasks.subList(from, minOf(from + MaxTasks, s.tasks.size)).forEach { t -> key(t.text) { Appear(motion) { TaskLine(t, motion) } } }
                if (s.tasks.size > MaxTasks) Label("+${s.tasks.size - MaxTasks} more", Modifier.padding(start = 20.dp))
            }
        }
        val rows = s.agents.take(MaxAgents)
        if (rows.isNotEmpty()) Column(Modifier.padding(top = 9.dp).animateContentSize(CrushMotion.snap()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label("Agents")
            rows.forEachIndexed { i, a -> key(i) { Appear(motion) { AgentRow(a, motion) } } }
            if (s.agents.size > rows.size) Label("+${s.agents.size - rows.size} more", Modifier.padding(start = 20.dp))
        }
    }
}

/** Quiet section label / overflow line. */
@Composable
private fun Label(text: String, modifier: Modifier = Modifier) = Sans(text, CrushColors.TextSecondary.copy(alpha = 0.6f), SmallSp, FontWeight.Medium, modifier)

/** Fades and grows in when first composed, shrinks out when removed. */
@Composable
private fun Appear(motion: ClaudeMotion, content: @Composable () -> Unit) {
    val enter = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        enter,
        enter = if (motion.reduce) fadeIn(snap()) else fadeIn(CrushMotion.fade(220)) + expandVertically(CrushMotion.fade(220)),
        exit = fadeOut(CrushMotion.fade(160)) + shrinkVertically(CrushMotion.fade(160)),
    ) { content() }
}

/** One fixed-size slot per session; every state's icon lives in it and cross-fades/scales as the state changes. */
@Composable
private fun StateIcon(state: ClaudeState, motion: ClaudeMotion, size: Dp = 14.dp) = Box(Modifier.size(size), contentAlignment = Alignment.Center) {
    Swap(state == ClaudeState.Working, motion, 180) { DotLoader(motion, 12.5.dp, Sky, n = 5, pattern = DotPattern.Ripple) }
    Swap(state == ClaudeState.NeedsInput, motion, 200) { AttentionIcon(motion, size) }
    val done = state == ClaudeState.Done
    val pop by animateFloatAsState(if (done) 1f else 0f, if (motion.reduce) snap() else spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "pop")
    val a by animateFloatAsState(if (done) 1f else 0f, spec(motion, 120), label = "doneA")
    // always composed so the check can draw on; a first-shown Done card starts fully drawn
    Box(Modifier.graphicsLayer { alpha = a; scaleX = pop.coerceAtLeast(0f); scaleY = pop.coerceAtLeast(0f) }) { StatusIcon(done, size, Neutral, motion, dashed = false) }
    Swap(state == ClaudeState.Idle, motion, 200) {
        Spacer(Modifier.size(size).drawBehind { drawCircle(CrushColors.TextDim, this.size.minDimension * 0.22f, style = Stroke(1.3.dp.toPx()), alpha = 0.55f) })
    }
}

/** Fades and scales [content] in/out as [on] flips; not composed while fully out. */
@Composable
private fun Swap(on: Boolean, motion: ClaudeMotion, outMs: Int, content: @Composable () -> Unit) {
    val t by animateFloatAsState(if (on) 1f else 0f, spec(motion, if (on) 220 else outMs), label = "swap")
    if (t > 0f) Box(Modifier.graphicsLayer { alpha = t; val k = 0.6f + 0.4f * t; scaleX = k; scaleY = k }) { content() }
}

/** Amber filled circle with a "!", soft halo breathing over 1.8 s. */
@Composable
private fun AttentionIcon(motion: ClaudeMotion, size: Dp) = Spacer(Modifier.size(size).drawBehind {
    val b = motion.breath()
    val r = this.size.minDimension / 2f * 0.88f
    drawCircle(Amber, r * 1.45f, alpha = 0.10f * b)
    drawCircle(Amber, r * 1.2f, alpha = 0.16f * b)
    drawCircle(Amber, r)
    val w = this.size.width
    val h = this.size.height
    val sw = 1.5.dp.toPx()
    drawLine(CrushColors.OnAccent, Offset(w / 2, h * 0.28f), Offset(w / 2, h * 0.56f), sw, StrokeCap.Round)
    drawCircle(CrushColors.OnAccent, sw * 0.6f, Offset(w / 2, h * 0.73f))
})

@Composable
private fun TaskLine(t: ClaudeTask, motion: ClaudeMotion) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(Modifier.size(12.dp), contentAlignment = Alignment.Center) {
        if (t.status == ClaudeTaskStatus.Active) DotLoader(motion, 9.4.dp, Sky, n = 3, pattern = DotPattern.Sweep)
        else StatusIcon(t.status == ClaudeTaskStatus.Done, 12.dp, Neutral, motion)
    }
    val active = t.status == ClaudeTaskStatus.Active
    val color = when (t.status) { ClaudeTaskStatus.Active -> CrushColors.Text; ClaudeTaskStatus.Pending -> CrushColors.TextSecondary; ClaudeTaskStatus.Done -> CrushColors.TextSecondary.copy(alpha = 0.55f) }
    Sans(t.text, color, BodySp, if (active) FontWeight.Medium else FontWeight.Normal, Modifier.weight(1f).shimmer(motion, active))
}

/** Round status icon: a dashed empty circle that fills with colour and draws its check on (~250 ms) when [done]. */
@Composable
private fun StatusIcon(done: Boolean, size: Dp, color: Color, motion: ClaudeMotion, dashed: Boolean = true) {
    val p by animateFloatAsState(if (done) 1f else 0f, spec(motion, 250), label = "check")
    Spacer(Modifier.size(size).drawWithCache {
        val w = 1.3.dp.toPx()
        val r = this.size.minDimension / 2f - w / 2f
        val dash = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 1.6f, w * 1.6f)))
        val check = Path().apply {
            moveTo(this@drawWithCache.size.width * 0.28f, this@drawWithCache.size.height * 0.52f)
            lineTo(this@drawWithCache.size.width * 0.44f, this@drawWithCache.size.height * 0.68f)
            lineTo(this@drawWithCache.size.width * 0.74f, this@drawWithCache.size.height * 0.34f)
        }
        val pm = PathMeasure().apply { setPath(check, false) }
        onDrawBehind {
            if (dashed && p < 1f) drawCircle(CrushColors.TextSecondary, r, style = dash, alpha = 1f - p)
            if (p > 0f) {
                drawCircle(color, r, style = Stroke(w), alpha = p)
                val out = Path()
                pm.getSegment(0f, pm.length * p, out, true)
                drawPath(out, color, style = Stroke(w * 1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    })
}

@Composable
private fun AgentRow(a: ClaudeAgent, motion: ClaudeMotion) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(Modifier.size(12.dp), contentAlignment = Alignment.Center) {
        if (a.running) DotLoader(motion, 9.4.dp, Sky, n = 3, pattern = DotPattern.Sweep)
        else StatusIcon(true, 12.dp, Neutral, motion)
    }
    Code(a.type, if (a.running) CrushColors.TextDim else CrushColors.TextSecondary.copy(alpha = 0.55f), Modifier.weight(1f).shimmer(motion, a.running))
}

@Composable
private fun AttentionChip(n: Int, motion: ClaudeMotion, collapse: State<Float>, modifier: Modifier = Modifier) {
    Row(
        modifier
            .graphicsLayer { alpha = collapse.value; translationY = -8.dp.toPx() * (1f - collapse.value) }
            .drawBehind {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(CrushColors.Dialog.copy(alpha = 0.88f), cornerRadius = r)
                drawRoundRect(Amber.copy(alpha = 0.1f * motion.breath()), cornerRadius = r)
                drawRoundRect(Amber.copy(alpha = 0.7f * motion.breath()), cornerRadius = r, style = Stroke(1.dp.toPx()))
            }
            .padding(horizontal = 11.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        AttentionIcon(motion, 12.dp)
        Sans("$n needs you", CrushColors.Text, SmallSp, FontWeight.Medium)
    }
}
