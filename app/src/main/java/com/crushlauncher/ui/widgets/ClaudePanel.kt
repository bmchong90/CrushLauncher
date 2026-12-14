package com.crushlauncher.ui.widgets

import android.os.SystemClock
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
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkHorizontally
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.VisibilityThreshold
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
/** The session's pull request, or commits with no PR; icon colours follow Claude's session list. */
enum class ClaudeGit { Merged, Open, Draft, Closed, Committed }
data class ClaudeSession(val id: String, val title: String, val state: ClaudeState, val activity: String?, val agents: List<ClaudeAgent>, val tasks: List<ClaudeTask> = emptyList(), val startedAt: Long? = null, val git: ClaudeGit? = null)

/**
 * Demo data. Turn it on (debuggable build, app stopped) by appending the DataStore entry `claude.demo` = "1":
 * `adb shell "run-as com.crushlauncher sh -c \"printf '\\x0a\\x12\\x0a\\x0bclaude.demo\\x12\\x03\\x2a\\x01\\x31' >> files/datastore/crush_prefs.preferences_pb\""`
 * (a repeated map entry; remove it by clearing app data). Phase 3 replaces this with the real feed.
 * `claude.demo` = "2" (last byte `\x32`) is the same data, but the list goes empty for 3 s after every 8 s, to watch the panel appear and disappear.
 */
object ClaudeFake {
    /** Demo clock: ClaudePanel bumps it every 4 s while it shows these sessions, so states cycle (b: Working<->Done, a: NeedsInput x2 then Working x2). */
    val phase = mutableIntStateOf(0)
    private val offAir = mutableStateOf(false)

    /** The demo list for pref value [mode] ("1" always, "2" cycling 8 s on / 3 s off), or null when the demo is off. */
    @Composable
    fun forMode(mode: String): List<ClaudeSession>? {
        LaunchedEffect(mode) { offAir.value = false; while (mode == "2") { delay(8000); offAir.value = true; delay(3000); offAir.value = false } }
        return when { mode == "1" || (mode == "2" && !offAir.value) -> sessions; mode == "2" -> emptyList(); else -> null }
    }
    fun isDemo(sessions: List<ClaudeSession>) = sessions.firstOrNull()?.id?.startsWith("demo-") == true

    private val plan = listOf("Read the hub protocol", "Sketch the panel layout", "Restyle ClaudePanel.kt", "Add dot-matrix spinner", "Verify on the emulator and report back with screenshots")
    val sessions: List<ClaudeSession>
        get() {
            val p = phase.intValue
            val bDone = p % 2 == 1
            val aNeeds = (p / 2) % 2 == 0
            return listOf(
                if (aNeeds) ClaudeSession("demo-a", "CrushLauncher", ClaudeState.NeedsInput, "Waiting for approval: run tests", emptyList(), git = ClaudeGit.Open)
                else ClaudeSession("demo-a", "CrushLauncher", ClaudeState.Working, "Reading file", emptyList(), git = ClaudeGit.Open),
                ClaudeSession("demo-b", "claude-hub", if (bDone) ClaudeState.Done else ClaudeState.Working, if (bDone) "Finished just now" else if ((p / 2) % 2 == 0) "Thinking…" else "Running command",
                    listOf(ClaudeAgent("Explore", !bDone), ClaudeAgent("general-purpose", !bDone), ClaudeAgent("code-reviewer", false), ClaudeAgent("test-runner", false)),
                    plan.mapIndexed { i, t -> ClaudeTask(t, if (bDone || i < 2) ClaudeTaskStatus.Done else if (i == 2) ClaudeTaskStatus.Active else ClaudeTaskStatus.Pending) }),
                ClaudeSession("demo-c", "Docs", ClaudeState.Done, "Finished 2 minutes ago", emptyList(), git = ClaudeGit.Merged),
                ClaudeSession("demo-d", "scratch-experiments-with-a-very-long-folder-name", ClaudeState.Idle, "Idle for 12 minutes", emptyList(), git = ClaudeGit.Committed),
                ClaudeSession("demo-e", "notes", ClaudeState.Done, "Finished 1 hour ago", emptyList()),
                ClaudeSession("demo-f", "infra", ClaudeState.Idle, "Idle for 2 hours", emptyList()),
            )
        }
}

/** True while the Claude panel is visible beside the bar: the stocks widget then shows its stacked view (the saved pref is untouched). */
val LocalForceStack = compositionLocalOf { false }

val ClaudePanelWidth = 300.dp // 480 px at 1080p
private val PanelGap = 12.dp
private const val MaxCards = 4
private const val MaxAgents = 3
private const val MaxTasks = 5

// Fixed sizes (the panel ignores the text-size setting); 1 sp = 1.6 px at 1080p.
private val TitleSp = 13.1.sp // 21 px
private val StatusSp = 10.3.sp // 16.5 px (status line and task rows)
private val AgentSp = 9.7.sp // 15.5 px mono
private val BadgeSp = 8.4.sp // 13.5 px
private val DoneSp = 10.3.sp // 16.5 px, same as the status line
private val EyebrowSp = 7.5.sp // 12 px
private val Mono = FontFamily.Monospace
// One radius set. Core radius = tray radius - tray padding (concentric).
private val IslandShape = RoundedCornerShape(14.dp)
private val TrayRadius = 11.dp
private val TrayPad = 2.dp
private val CoreRadius = TrayRadius - TrayPad
private val BadgeShape = RoundedCornerShape(7.dp)
private val ChipRadius = 10.dp
private val IconCol = 16.dp // aligned icon column for state, tasks and agents
private val ClaudeOrange = Color(0xFFD97757)
private val Sky = Color(0xFF6EA8FF) // working: clearly blue on the dark glass
private val Amber = Color(0xFFF5A524) // needs you: warm, far from the blue
private val Neutral = Color(0xFFB5B5B5) // checklist/agent checks
private val Green = Color(0xFF4CC38A) // only the session's Done check and label

/** Narrows the bar by the panel's width and gap; [amount] 0..1 is read in the layout block, so animating it never recomposes. */
fun Modifier.yieldTo(amount: State<Float>) = layout { m, c ->
    val p = m.measure(c.copy(maxWidth = (c.maxWidth - ((ClaudePanelWidth + PanelGap) * amount.value.coerceIn(0f, 1f)).roundToPx()).coerceAtLeast(0)))
    layout(p.width, p.height) { p.place(0, 0) }
}

/** Soft spring in (~420 ms, hardly any overshoot); out is a calm ease that waits for the cards to fade first. */
private val IslandIn = spring<Float>(dampingRatio = 0.9f, stiffness = 230f)
private const val CardInMs = 420
private const val CardOutMs = 120
private const val CardInStepMs = 50
private const val CardOutStepMs = 30
private const val CardLeadMs = 100

/**
 * Presence of the panel. [island] is 0..1 (spring in, eased out) and drives the bar's yield too; [sessions] keeps the last non-empty list
 * so the cards can fade while the island is still leaving. [mounted] is true from the first session until the exit has finished.
 */
class ClaudeShow(val sessions: List<ClaudeSession>, val wanted: Boolean, val island: State<Float>, val mounted: State<Boolean>)

@Composable
fun rememberClaudeShow(live: List<ClaudeSession>): ClaudeShow {
    val wanted = live.isNotEmpty()
    val last = remember { arrayOfNulls<List<ClaudeSession>>(1) }
    if (wanted) last[0] = live
    val kept = last[0] ?: live
    val reduce = animationsOff()
    val exitDelay = CardOutMs + (minOf(kept.size, MaxCards) - 1).coerceAtLeast(0) * CardOutStepMs
    val island = animateFloatAsState(
        if (wanted) 1f else 0f,
        if (reduce) snap() else if (wanted) IslandIn else tween(260, delayMillis = exitDelay, easing = CrushMotion.Ease),
        label = "claude-island",
    )
    val mounted = remember(wanted) { derivedStateOf { wanted || island.value > 0f } }
    return ClaudeShow(kept, wanted, island, mounted)
}

/**
 * Claude Code sessions as a small glass island to the right of the bar, cards inside. It does not dock: when the bar docks or hides
 * ([collapseProgress] 0..1) it slides up and fades, except that a breathing chip stays top-right while a session needs input.
 * [expandProgress] is reserved. Nothing here takes focus. Text ignores the user's text scale (fixed sizes keep the rows on one line).
 */
@Composable
fun ClaudePanel(show: ClaudeShow, expandProgress: State<Float>, collapseProgress: State<Float>, modifier: Modifier = Modifier) = NoTextScale {
    val sessions = show.sessions
    val island = show.island
    val live = show.wanted
    val still = remember { mutableFloatStateOf(0f) }
    val needs = sessions.count { it.state == ClaudeState.NeedsInput }
    val active by remember(needs) { derivedStateOf { collapseProgress.value < 1f || needs > 0 } }
    val motion = rememberClaudeMotion(active && sessions.isNotEmpty())
    val maxHeight = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height.toDp() - 140.dp).coerceAtLeast(120.dp) }
    val demo = ClaudeFake.isDemo(sessions)
    LaunchedEffect(demo) { while (demo) { delay(4000); ClaudeFake.phase.intValue++ } }
    // needs-you first, then working, then done/idle (stable); whole cards only, as many as fit the cap, then "+N more"
    val ordered = sessions.sortedBy { when (it.state) { ClaudeState.NeedsInput -> 0; ClaudeState.Working -> 1; else -> 2 } }
    val shown = run {
        var left = maxHeight.value - 16f - 22f - 8f - 22f // island padding, header, gap, reserved "+N more" line
        ordered.takeWhile { s -> left -= estimateHeight(s) + 8f; left >= 0f }.take(MaxCards)
    }
    Box(modifier) {
        LazyColumn(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = CrushSpace.M, end = CrushDims.ScreenPadding)
                .graphicsLayer {
                    // pivot at the top-right anchor: in = scale .94 -> 1 + drop 8 dp + fade; out (and dock) = shrink .96 / .96 and drift up
                    val d = collapseProgress.value
                    val i = island.value
                    transformOrigin = TransformOrigin(1f, 0f)
                    val k = (1f - (if (live) 0.06f else 0.04f) * (1f - i.coerceAtMost(1f))) * (1f - 0.04f * d)
                    scaleX = k; scaleY = k
                    translationY = -(CrushSpace.M.toPx() + size.height) * d - 8.dp.toPx() * (1f - i)
                    alpha = i.coerceIn(0f, 1f) * (1f - d)
                }
                .width(ClaudePanelWidth)
                .heightIn(max = maxHeight)
                .liquidGlass(IslandShape, still, null)
                .animateContentSize(CrushMotion.snap())
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            userScrollEnabled = false,
        ) {
            item(key = "header") {
                // the spark leads: it is fully in before the cards start
                Row(
                    place(motion).fillMaxWidth().graphicsLayer { alpha = (island.value * 1.8f).coerceIn(0f, 1f) * leadFade(collapseProgress.value) }.padding(start = 6.dp, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { ClaudeSpark(14.dp) }
            }
            itemsIndexed(shown, key = { _, it -> it.id }) { i, it -> SessionCard(it, i, shown.size, live, collapseProgress, motion, place(motion)) }
            if (ordered.size > shown.size) item(key = "more") {
                // no placement animation: its spring lags a growing card and draws this over the card's rows
                Sans("+${ordered.size - shown.size} more", CrushColors.TextSecondary.copy(alpha = 0.6f), EyebrowSp * 1.15f, FontWeight.Normal, Modifier.graphicsLayer { alpha = leadFade(collapseProgress.value) }.padding(horizontal = 4.dp))
            }
        }
        if (needs > 0) AttentionChip(needs, motion, collapseProgress, island, Modifier.align(Alignment.TopEnd).padding(top = CrushSpace.M, end = CrushDims.ScreenPadding))
    }
}

/** Card content fades ahead of the glass container when the bar docks (gone by 62% of the way). */
private fun leadFade(d: Float) = (1f - 1.6f * d).coerceIn(0f, 1f)

/** Spring placement when cards are added, removed or reordered; everything snaps with animations off. */
private fun LazyItemScope.place(m: ClaudeMotion) =
    if (m.reduce) Modifier.animateItem(null, null, null)
    else Modifier.animateItem(fadeInSpec = null, placementSpec = spring(0.9f, Spring.StiffnessMediumLow, IntOffset.VisibilityThreshold), fadeOutSpec = tween(160, easing = CrushMotion.Ease))

@Composable
private fun Sans(text: String, color: Color, size: androidx.compose.ui.unit.TextUnit, weight: FontWeight, modifier: Modifier = Modifier, end: Boolean = false, tracking: androidx.compose.ui.unit.TextUnit = 0.sp) = Text(
    text, color = color, fontFamily = CrushFont, fontSize = size, fontWeight = weight, lineHeight = size * 1.3f, letterSpacing = tracking,
    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier, textAlign = if (end) TextAlign.End else null,
)

@Composable
private fun Code(text: String, color: Color, modifier: Modifier = Modifier) = Text(
    text, color = color, fontFamily = Mono, fontSize = AgentSp, lineHeight = AgentSp * 1.3f, letterSpacing = 0.sp,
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

private fun ClaudeSession.compact() = state == ClaudeState.Done || state == ClaudeState.Idle

/** Generous dp estimate of a card's height, so a card is only shown whole. */
private fun estimateHeight(s: ClaudeSession): Float {
    var h = 6f + 24f + 16f + 4f + 13f
    if (s.compact()) return h
    if (s.agents.any { it.running }) h += 32f
    if (s.tasks.isNotEmpty()) h += 14f + minOf(s.tasks.size, MaxTasks) * 19f + if (s.tasks.size > MaxTasks) 19f else 0f
    if (s.agents.isNotEmpty()) h += 14f + 14f + minOf(s.agents.size, MaxAgents) * 19f + if (s.agents.size > MaxAgents) 19f else 0f
    return h + 6f
}

@Composable
private fun SessionCard(s: ClaudeSession, index: Int, count: Int, live: Boolean, collapse: State<Float>, motion: ClaudeMotion, modifier: Modifier = Modifier) {
    val needs = s.state == ClaudeState.NeedsInput
    val working = s.state == ClaudeState.Working
    val done = s.state == ClaudeState.Done
    val slow = if (motion.reduce) snap<Float>() else tween(600, easing = CrushMotion.Ease)
    val dim by animateFloatAsState(if (done) 0.74f else 1f, slow, label = "dim")
    val needsW by animateFloatAsState(if (needs) 1f else 0f, if (motion.reduce) snap() else tween(450, easing = CrushMotion.Ease), label = "needs")
    // staggered: in after the island (50 ms per card, 10 dp rise), out first and quick (30 ms per card, last card first)
    val shown = remember { mutableStateOf(motion.reduce) }
    LaunchedEffect(Unit) { shown.value = true }
    val enterSpec = if (motion.reduce) snap() else if (live) tween<Float>(CardInMs, CardLeadMs + index * CardInStepMs, CrushMotion.Ease) else tween(CardOutMs, (count - 1 - index).coerceAtLeast(0) * CardOutStepMs, CrushMotion.Ease)
    val enter by animateFloatAsState(if (shown.value && live) 1f else 0f, enterSpec, label = "enter")
    Box(
        modifier
            .graphicsLayer { alpha = dim * enter * leadFade(collapse.value); translationY = (1f - enter) * 10.dp.toPx() }
            .drawBehind { // tray
                val r = CornerRadius(TrayRadius.toPx())
                drawRoundRect(Color.White.copy(alpha = 0.035f), cornerRadius = r)
                if (needsW > 0f) {
                    val b = motion.breath() * needsW
                    drawRoundRect(Amber.copy(alpha = 0.05f * b), cornerRadius = r)
                    for (i in 1..4) { // soft diffused glow outside the edge
                        val g = i * 2.5.dp.toPx()
                        drawRoundRect(Amber.copy(alpha = 0.06f * b / i), Offset(-g / 2, -g / 2), androidx.compose.ui.geometry.Size(size.width + g, size.height + g), CornerRadius(TrayRadius.toPx() + g / 2), Stroke(g))
                    }
                    drawRoundRect(Amber.copy(alpha = 0.32f * b), cornerRadius = r, style = Stroke(1.dp.toPx()))
                }
            }
            .padding(TrayPad),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind { // core
                    val r = CornerRadius(CoreRadius.toPx())
                    drawRoundRect(Color.White.copy(alpha = 0.055f), cornerRadius = r)
                    if (needsW > 0f) {
                        drawRoundRect(Amber.copy(alpha = 0.06f * needsW), cornerRadius = r)
                        drawRoundRect(Amber.copy(alpha = 0.55f * needsW * motion.breath()), cornerRadius = r, style = Stroke(1.dp.toPx()))
                    }
                    val x0 = CoreRadius.toPx()
                    drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.08f), Color.Transparent), startX = x0, endX = size.width - x0), Offset(x0, 0.5f), Offset(size.width - x0, 0.5f), 1f)
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.git?.let { GitIcon(it, 12.dp) }
                Sans(s.title, if (s.state == ClaudeState.Idle) CrushColors.TextDim else CrushColors.Text, TitleSp, FontWeight.Medium, Modifier.weight(1f))
                if (s.startedAt != null && (working || needs)) Elapsed(s.startedAt)
                StateIcon(s.state, motion)
            }
            Crossfade(s.activity, animationSpec = if (motion.reduce) snap() else CrushMotion.fade(200), label = "activity") { a ->
                if (a != null) StatusLine(a, working, needs, motion, Modifier.padding(top = 4.dp).shimmer(motion, working))
            }
            val compact = s.compact()
            val running = if (compact) 0 else s.agents.count { it.running }
            val lastRunning = remember { mutableIntStateOf(0) }
            if (running > 0) lastRunning.intValue = running
            AnimatedVisibility(
                running > 0,
                enter = if (motion.reduce) fadeIn(snap()) else fadeIn(CrushMotion.fade(180)) + expandVertically(CrushMotion.fade(180)),
                exit = if (motion.reduce) fadeOut(snap()) else fadeOut(CrushMotion.fade(180)) + shrinkVertically(CrushMotion.fade(180)),
            ) { SubagentBadge(lastRunning.intValue, motion, Modifier.padding(top = 8.dp)) }
            if (!compact && s.tasks.isNotEmpty()) {
                val at = s.tasks.indexOfFirst { it.status == ClaudeTaskStatus.Active }.takeIf { it >= 0 } ?: s.tasks.indexOfFirst { it.status == ClaudeTaskStatus.Pending }.coerceAtLeast(0)
                val from = (at - 2).coerceIn(0, (s.tasks.size - MaxTasks).coerceAtLeast(0))
                Column(Modifier.padding(top = 10.dp).animateContentSize(CrushMotion.snap()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    s.tasks.subList(from, minOf(from + MaxTasks, s.tasks.size)).forEach { t -> key(t.text) { Appear(motion) { TaskLine(t, motion) } } }
                    if (s.tasks.size > MaxTasks) More("+${s.tasks.size - MaxTasks} more")
                }
            }
            val rows = if (compact) emptyList() else s.agents.take(MaxAgents)
            if (rows.isNotEmpty()) Column(Modifier.padding(top = 10.dp).animateContentSize(CrushMotion.snap()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Label("Agents", Modifier.padding(bottom = 2.dp))
                rows.forEachIndexed { i, a -> key(i) { Appear(motion) { AgentRow(a, motion) } } }
                if (s.agents.size > rows.size) More("+${s.agents.size - rows.size} more")
            }
        }
    }
}

/** Claude Code's working spinner: orange glyphs stepping forward then back, 120 ms a frame (still on ✻ with animations off). Recomposes per frame only. */
private val SpinFrames = listOf("·", "✢", "✳︎", "✶", "✻", "✽").let { it + it.reversed() }

@Composable
private fun ClaudeSpinner(motion: ClaudeMotion, size: Dp) {
    val frame by remember(motion) { derivedStateOf { if (motion.reduce) 4 else (motion.time.value / 0.12f).toInt() % SpinFrames.size } }
    val sp = with(LocalDensity.current) { size.toSp() }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        // the dingbats' ink sits ~17% below the line box centre (measured on the Shield); lift it onto the text's middle
        Text(SpinFrames[frame], color = ClaudeOrange, fontSize = sp, lineHeight = sp, maxLines = 1, softWrap = false,
            modifier = Modifier.graphicsLayer { translationY = -size.toPx() * 0.17f })
    }
}

/** Elapsed time of the current turn, like Claude Code's "1m 25s"; ticks once a second from [startedAt] (elapsedRealtime). */
@Composable
private fun Elapsed(startedAt: Long) {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(startedAt) { while (true) { now.longValue = SystemClock.elapsedRealtime(); delay(1000 - now.longValue % 1000) } }
    Sans(formatElapsed(now.longValue - startedAt), CrushColors.TextSecondary, StatusSp, FontWeight.Normal)
}

/** Git glyph before the title, on a 16-unit grid: merge, pull request (open, draft, closed) or commit. */
@Composable
private fun GitIcon(git: ClaudeGit, size: Dp) = Spacer(Modifier.size(size).drawBehind {
    val u = this.size.minDimension / 16f
    val color = when (git) {
        ClaudeGit.Merged -> Color(0xFFA371F7)
        ClaudeGit.Open -> Color(0xFF3FB950)
        ClaudeGit.Closed -> Color(0xFFF85149)
        ClaudeGit.Draft, ClaudeGit.Committed -> Color(0xFF9198A1)
    }
    val w = 1.6f * u
    fun dot(x: Float, y: Float) = drawCircle(color, 2f * u, Offset(x * u, y * u), style = Stroke(w))
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), w, StrokeCap.Round)
    if (git == ClaudeGit.Committed) {
        drawCircle(color, 3f * u, center, style = Stroke(w))
        line(1f, 8f, 5f, 8f); line(11f, 8f, 15f, 8f)
        return@drawBehind
    }
    dot(4f, 3.5f); dot(4f, 12.5f); line(4f, 5.5f, 4f, 10.5f)
    when (git) {
        ClaudeGit.Merged -> {
            dot(12f, 9f)
            drawPath(Path().apply { moveTo(4f * u, 5.5f * u); quadraticTo(5f * u, 9f * u, 10f * u, 9f * u) }, color, style = Stroke(w, cap = StrokeCap.Round))
        }
        ClaudeGit.Open -> {
            dot(12f, 12.5f); line(12f, 10.5f, 12f, 6f); line(12f, 6f, 9.5f, 3.5f)
            line(9.5f, 3.5f, 11.5f, 1.5f); line(9.5f, 3.5f, 11.5f, 5.5f)
        }
        ClaudeGit.Draft -> { dot(12f, 12.5f); line(12f, 3f, 12f, 3.5f); line(12f, 7f, 12f, 7.5f) }
        else -> { dot(12f, 12.5f); line(12f, 10.5f, 12f, 8f); line(10f, 2f, 14f, 6f); line(14f, 2f, 10f, 6f) }
    }
})

/** Claude's 12-ray starburst, drawn as rounded strokes of uneven length from the centre. Static. */
@Composable
private fun ClaudeSpark(size: Dp) = Spacer(Modifier.size(size).drawBehind {
    val c = Offset(this.size.width / 2, this.size.height / 2)
    val lens = floatArrayOf(1f, 0.78f, 0.95f, 0.7f, 0.88f, 1f, 0.74f, 0.92f, 0.82f, 1f, 0.72f, 0.9f)
    val half = this.size.minDimension / 2f
    for (i in 0 until 12) {
        val a = (i * 30f - 90f) * (Math.PI / 180.0)
        val d = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat())
        drawLine(ClaudeOrange, c + d * (half * 0.2f), c + d * (half * lens[i]), this.size.minDimension * 0.12f, StrokeCap.Round)
    }
})

/** Status line (sans). Working/needs-you are brighter; "Thinking…" gets three dots that fade in sequence in fixed-width slots (no layout jump). */
@Composable
private fun StatusLine(text: String, working: Boolean, needs: Boolean, motion: ClaudeMotion, modifier: Modifier = Modifier) {
    val color = if (needs) Amber.copy(alpha = 0.92f) else if (working) CrushColors.TextDim else CrushColors.TextSecondary
    if (!(working && text.startsWith("Thinking"))) return Sans(text, color, StatusSp, FontWeight.Normal, modifier)
    Row(modifier) {
        Sans("Thinking", color, StatusSp, FontWeight.Normal)
        for (i in 0..2) Box(Modifier.graphicsLayer {
            alpha = if (motion.reduce) 1f else (0.2f + 0.8f * (0.5f + 0.5f * kotlin.math.sin(2 * Math.PI.toFloat() * (motion.time.value / 1.4f - i * 0.18f)))).coerceIn(0.2f, 1f)
        }) { Sans(".", color, StatusSp, FontWeight.Normal) }
    }
}

/** The one badge style: "N subagents working" on a soft blue tint with a tiny blue loader. */
@Composable
private fun SubagentBadge(n: Int, motion: ClaudeMotion, modifier: Modifier = Modifier) = Row(
    modifier.background(Sky.copy(alpha = 0.12f), BadgeShape).padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
) {
    DotLoader(motion, 9.dp, Sky, n = 3, pattern = DotPattern.Sweep)
    Sans(if (n == 1) "1 subagent working" else "$n subagents working", Sky, BadgeSp, FontWeight.Medium)
}

/** Quiet section label / overflow line. */
@Composable
private fun Label(text: String, modifier: Modifier = Modifier) = Sans(text.uppercase(), CrushColors.Text.copy(alpha = 0.55f), EyebrowSp, FontWeight.Medium, modifier, tracking = 1.1.sp)

/** Overflow line, the quietest text, under the icon column. */
@Composable
private fun More(text: String) = Sans(text, CrushColors.TextSecondary.copy(alpha = 0.6f), EyebrowSp * 1.15f, FontWeight.Normal, Modifier.padding(start = IconCol + 8.dp))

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

/** One slot per session; every state's icon lives in it and cross-fades/scales as the state changes. Done = green check + "Done". */
@Composable
private fun StateIcon(state: ClaudeState, motion: ClaudeMotion, size: Dp = IconCol) = Row(verticalAlignment = Alignment.CenterVertically) {
    val done = state == ClaudeState.Done
    AnimatedVisibility(
        done,
        enter = if (motion.reduce) fadeIn(snap()) else fadeIn(CrushMotion.fade(300)) + expandHorizontally(CrushMotion.fade(300)),
        exit = fadeOut(spec(motion, 120)) + shrinkHorizontally(spec(motion, 160)),
    ) {
        // Same badge shape as SubagentBadge, in the Done green.
        var drawn by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { drawn = true } // check draws on as the badge appears
        Row(Modifier.padding(end = 6.dp).background(Green.copy(alpha = 0.14f), BadgeShape).padding(start = 7.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusIcon(drawn, 12.dp, Green, motion, dashed = false, ring = false)
            Spacer(Modifier.width(5.dp))
            Sans("Done", Green, DoneSp, FontWeight.Medium)
        }
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Swap(state == ClaudeState.Working, motion, 180) { ClaudeSpinner(motion, 13.dp) }
        Swap(state == ClaudeState.NeedsInput, motion, 200) { AttentionIcon(motion, 14.dp) }
        Swap(state == ClaudeState.Idle, motion, 200) {
            Spacer(Modifier.size(14.dp).drawBehind { drawCircle(CrushColors.TextDim, this.size.minDimension * 0.22f, style = Stroke(1.3.dp.toPx()), alpha = 0.55f) })
        }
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
    Box(Modifier.size(IconCol, 12.dp), contentAlignment = Alignment.Center) {
        if (t.status == ClaudeTaskStatus.Active) DotLoader(motion, 9.4.dp, Sky, n = 3, pattern = DotPattern.Sweep)
        else StatusIcon(t.status == ClaudeTaskStatus.Done, 12.dp, Neutral, motion)
    }
    val active = t.status == ClaudeTaskStatus.Active
    val color = when (t.status) { ClaudeTaskStatus.Active -> CrushColors.Text; ClaudeTaskStatus.Pending -> CrushColors.TextSecondary; ClaudeTaskStatus.Done -> CrushColors.TextSecondary.copy(alpha = 0.55f) }
    Sans(t.text, color, StatusSp, FontWeight.Normal, Modifier.weight(1f).shimmer(motion, active))
}

/** Round status icon: a dashed empty circle that fills with colour and draws its check on (~250 ms) when [done]. */
@Composable
private fun StatusIcon(done: Boolean, size: Dp, color: Color, motion: ClaudeMotion, dashed: Boolean = true, ring: Boolean = true) {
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
                if (ring) drawCircle(color, r, style = Stroke(w), alpha = p)
                val out = Path()
                pm.getSegment(0f, pm.length * p, out, true)
                drawPath(out, color, style = Stroke(w * (if (ring) 1.3f else 1.7f), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    })
}

@Composable
private fun AgentRow(a: ClaudeAgent, motion: ClaudeMotion) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(Modifier.size(IconCol, 12.dp), contentAlignment = Alignment.Center) {
        if (a.running) DotLoader(motion, 9.4.dp, Sky, n = 3, pattern = DotPattern.Sweep)
        else StatusIcon(true, 12.dp, Neutral, motion)
    }
    Code(a.type, if (a.running) CrushColors.TextDim else CrushColors.TextSecondary.copy(alpha = 0.55f), Modifier.weight(1f).shimmer(motion, a.running))
}

@Composable
private fun AttentionChip(n: Int, motion: ClaudeMotion, collapse: State<Float>, island: State<Float>, modifier: Modifier = Modifier) {
    // island -> chip handoff: once the island is mostly gone the chip springs in from .9 at the same top-right anchor
    val docked = remember { derivedStateOf { collapse.value > 0.55f } }
    val t by animateFloatAsState(if (docked.value) 1f else 0f, if (motion.reduce) snap() else spring(dampingRatio = 0.72f, stiffness = 420f), label = "chip")
    Row(
        modifier
            .graphicsLayer {
                transformOrigin = TransformOrigin(1f, 0f)
                val k = 0.9f + 0.1f * t
                scaleX = k; scaleY = k
                alpha = t.coerceIn(0f, 1f) * island.value.coerceIn(0f, 1f)
                translationY = -4.dp.toPx() * (1f - t)
            }
            .drawBehind {
                val r = CornerRadius(ChipRadius.toPx())
                drawRoundRect(CrushColors.Dialog.copy(alpha = 0.88f), cornerRadius = r)
                drawRoundRect(Amber.copy(alpha = 0.1f * motion.breath()), cornerRadius = r)
                drawRoundRect(Amber.copy(alpha = 0.7f * motion.breath()), cornerRadius = r, style = Stroke(1.dp.toPx()))
            }
            .padding(horizontal = 11.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        AttentionIcon(motion, 12.dp)
        Sans("$n needs you", CrushColors.Text, BadgeSp, FontWeight.Medium)
    }
}
