package com.crushlauncher.ui.widgets

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.crushlauncher.R
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushFont
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.NoTextScale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Local preview fixtures, separate from the live hub. */
const val PREF_CLAUDE_DEMO = "claude.demo"

enum class ClaudeState { NeedsInput, Working, Done, Idle }
data class ClaudeAgent(val type: String, val running: Boolean)
enum class ClaudeTaskStatus { Pending, Active, Done }
data class ClaudeTask(val text: String, val status: ClaudeTaskStatus)
/** The session's pull request, or commits with no PR; icon colours follow Claude's session list. */
enum class ClaudeGit { Merged, Open, Draft, Closed, Committed }
data class ClaudeSession(val id: String, val title: String, val state: ClaudeState, val activity: String?, val agents: List<ClaudeAgent>, val tasks: List<ClaudeTask> = emptyList(), val startedAt: Long? = null, val git: ClaudeGit? = null, val source: ActivitySource = ActivitySource.Claude, val decision: ActivityDecision? = null)

/** Optional local samples, selectable in Settings > Home > Activity. */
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
                ClaudeSession("demo-c", "Docs", ClaudeState.Done, "Finished 2 minutes ago", emptyList(), git = ClaudeGit.Merged, source = ActivitySource.Codex),
                ClaudeSession("demo-d", "scratch-experiments-with-a-very-long-folder-name", ClaudeState.Idle, "Idle for 12 minutes", emptyList(), git = ClaudeGit.Committed),
                ClaudeSession("demo-e", "Level editor", ClaudeState.Working, "Rendering preview", emptyList(), source = ActivitySource.T3),
                ClaudeSession("demo-f", "Launcher", ClaudeState.Working, "Testing navigation", emptyList(), source = ActivitySource.Codex),
                ClaudeSession("demo-g", "Particle effects", ClaudeState.Working, "Profiling the scene", emptyList(),
                    listOf(ClaudeTask("Capture baseline", ClaudeTaskStatus.Done), ClaudeTask("Compare frame times", ClaudeTaskStatus.Active), ClaudeTask("Export results", ClaudeTaskStatus.Pending)), source = ActivitySource.T3),
            )
        }
}

/** True while the Claude panel is visible beside the bar: the stocks widget then shows its stacked view (the saved pref is untouched). */
val LocalForceStack = compositionLocalOf { false }

private val ClaudePanelWidth = 330.dp
private val PanelGap = 12.dp

// Fixed sizes (the panel ignores the text-size setting); 1 sp = 1.6 px at 1080p.
private val TitleSp = 11.6.sp
private val StatusSp = 9.6.sp
private val AgentSp = 9.7.sp // 15.5 px mono
private val BadgeSp = 9.4.sp // 15 px: header and status
private val EyebrowSp = 8.4.sp // 13.5 px
private val Mono = FontFamily.Monospace
private val IconCol = 16.dp // aligned icon column for state, tasks and agents
private val Ivory = Color(0xFFF5F6FA)
private val Muted = Color(0xFFA8B0BC)
private val Project = Color(0xFFE2E5EB)
private val Faint = Color(0xFF939CA9)
internal val NeedsInputColor = Color(0xFFFFCA82)
internal val AlertGold = Color(0xFFFFD06B)
private val WorkingBlue = Color(0xFF65AAFF)
private val WorkingLabel = Color(0xFF79B7FF)
private val WorkingHighlight = Color(0xFF99C8FF)

/** Narrows the bar by the panel's width and gap; [amount] 0..1 is read in the layout block, so animating it never recomposes. */
fun Modifier.yieldTo(amount: State<Float>) = layout { m, c ->
    val width = (c.maxWidth - ((ClaudePanelWidth + PanelGap) * amount.value.coerceIn(0f, 1f)).roundToPx()).coerceAtLeast(0)
    val p = m.measure(c.copy(minWidth = minOf(c.minWidth, width), maxWidth = width))
    layout(p.width, p.height) { p.place(0, 0) }
}

/** One travel value keeps the Home viewport, fade and sidebar edge together, even on reversal. */
class ClaudeShow(val sessions: List<ClaudeSession>, val progress: State<Float>, val mounted: State<Boolean>)

@Composable
fun rememberClaudeShow(live: List<ClaudeSession>, reading: Boolean): ClaudeShow {
    val travel = remember { Animatable(0f) }
    var last by remember { mutableStateOf(emptyList<ClaudeSession>()) }
    val visible = live.isNotEmpty() || (reading && last.isNotEmpty())
    val reduce = animationsOff()
    SideEffect { if (live.isNotEmpty()) last = live }
    LaunchedEffect(visible, reduce) {
        val target = if (visible) 1f else 0f
        if (reduce) travel.snapTo(target)
        else travel.animateTo(target, tween(if (visible) 420 else 340, easing = FastOutSlowInEasing))
        if (!visible) last = emptyList()
    }
    val mounted = remember(visible) { derivedStateOf { visible || travel.value > 0f } }
    return ClaudeShow(live.ifEmpty { last }, travel.asState(), mounted)
}

internal fun sourceIcon(source: ActivitySource) = when (source) {
    ActivitySource.Codex -> R.drawable.activity_codex
    ActivitySource.Claude -> R.drawable.activity_claude
    ActivitySource.T3 -> R.drawable.activity_t3
    ActivitySource.ChatGPT -> R.drawable.activity_chatgpt
    ActivitySource.Other -> null
}

// The T3 icon supplies the first half of "T3 Code" in both views.
internal fun sourceWordmark(source: ActivitySource) = when (source) {
    ActivitySource.Codex -> R.drawable.wordmark_codex
    ActivitySource.Claude -> R.drawable.wordmark_claude
    ActivitySource.ChatGPT -> R.drawable.wordmark_chatgpt
    ActivitySource.T3 -> R.drawable.wordmark_t3_code
    ActivitySource.Other -> null
}

internal fun sourceTint(source: ActivitySource) = when (source) {
    ActivitySource.Codex -> Color(0xFF529DFF)
    ActivitySource.Claude -> Color(0xFFF0A17D)
    ActivitySource.T3 -> Color(0xFFDFB6E2)
    ActivitySource.ChatGPT -> Color(0xFF96D7CD)
    ActivitySource.Other -> Muted
}

/** Focus is opt-in from the last stop on the top bar. Polls never move the remote into the list. */
@Composable
fun ClaudePanel(show: ClaudeShow, reading: Boolean, onExit: () -> Unit, modifier: Modifier, image: android.graphics.Bitmap?, prefs: Prefs, onHide: () -> Unit) = NoTextScale {
    val sessions = remember(show.sessions) { activityOrder(show.sessions) }
    if (sessions.isEmpty()) return@NoTextScale
    val demo = ClaudeFake.isDemo(sessions)
    LaunchedEffect(demo) { if (demo) while (true) { delay(4000); ClaudeFake.phase.intValue++ } }
    val motion = rememberClaudeMotion(sessions.any { session ->
        session.state == ClaudeState.Working || (!session.compact() &&
            (session.agents.any { it.running } || session.tasks.any { it.status == ClaudeTaskStatus.Active }))
    })
    val focus = remember { FocusRequester() }
    val list = rememberLazyListState()
    var selected by remember { mutableStateOf<Pair<ActivitySource, String>?>(null) }
    val current = sessions.indexOfFirst { (it.source to it.id) == selected }.coerceAtLeast(0)
    val urgent = sessions.indexOfFirst { it.state == ClaudeState.NeedsInput }
    val pending = sessions.filter { it.state == ClaudeState.NeedsInput }.map { it.source to it.id }.toSet()
    var requestTimes by remember { mutableStateOf(emptyMap<Pair<ActivitySource, String>, Long>()) }
    LaunchedEffect(pending) {
        requestTimes = requestStartTimes(pending, requestTimes, SystemClock.elapsedRealtime())
    }
    val counts = remember(sessions) { sessions.groupingBy { it.source }.eachCount() }
    val keys = sessions.map { it.source to it.id }
    LaunchedEffect(reading) {
        if (reading) {
            selected = sessions[urgent.coerceAtLeast(0)].let { it.source to it.id }
            focus.requestFocus()
        } else {
            selected = null
            list.scrollToItem(0)
        }
    }
    LaunchedEffect(reading, current, keys) {
        if (!reading) {
            if (list.firstVisibleItemIndex != 0) list.scrollToItem(0)
            return@LaunchedEffect
        }
        val info = list.layoutInfo
        val row = info.visibleItemsInfo.firstOrNull { it.index == current }
        if (row == null || row.offset < 0 || row.offset + row.size > info.viewportEndOffset) {
            if (motion.reduce) list.scrollToItem(current) else list.animateScrollToItem(current)
        }
    }
    val scope = rememberCoroutineScope()
    val stored by remember(prefs) { prefs.string(PREF_ACTIVITY_OVERLAY, OverlayMode.Smart.value) }
        .collectAsState(OverlayMode.Smart.value)
    val mode = OverlayMode.stored(stored)
    var menuButton by remember(reading) { mutableStateOf(false) }
    var choice by remember(reading) { mutableStateOf<OverlayMode?>(null) }
    fun back() {
        if (choice != null) choice = null else onExit()
    }
    BackHandler(reading) { back() }
    Column(
        modifier.width(ClaudePanelWidth).fillMaxHeight()
            .graphicsLayer { translationX = size.width * (1f - show.progress.value) }
            .activityGlass(image)
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                val down = event.type == KeyEventType.KeyDown
                when (event.key) {
                    Key.DirectionLeft -> { if (down && event.nativeKeyEvent.repeatCount == 0) back(); true }
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (down) {
                            val step = if (event.key == Key.DirectionUp) -1 else 1
                            val cursor = choice
                            when {
                                cursor != null -> choice = OverlayMode.entries[
                                    (cursor.ordinal + step).coerceIn(OverlayMode.entries.indices)]
                                menuButton -> if (step > 0) menuButton = false
                                current == 0 && step < 0 -> menuButton = true
                                else -> selected = sessions[(current + step).coerceIn(sessions.indices)].let { it.source to it.id }
                            }
                        }
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (event.type == KeyEventType.KeyUp) {
                            val cursor = choice
                            when {
                                cursor != null -> {
                                    scope.launch { prefs.setString(PREF_ACTIVITY_OVERLAY, cursor.value) }
                                    choice = null
                                    menuButton = false
                                }
                                menuButton -> choice = mode
                                else -> onHide()
                            }
                        }
                        true
                    }
                    Key.DirectionRight -> {
                        if (down && event.nativeKeyEvent.repeatCount == 0) menuButton = true
                        true
                    }
                    Key.Menu -> {
                        if (event.type == KeyEventType.KeyUp) {
                            menuButton = true
                            choice = if (choice == null) mode else null
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusable(enabled = reading)
            .padding(horizontal = 14.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Sans(if (demo) "Preview" else "Activity", Ivory, 16.sp, FontWeight.SemiBold)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (menuButton) Sans("Overlay · " + mode.label, Ivory, BadgeSp, FontWeight.Medium)
                else if (urgent < 0) Sans(claudeHeadline(sessions), Muted, BadgeSp, FontWeight.Medium)
                else {
                    val headline = claudeHeadline(sessions)
                    val requests = headline.substringBefore(" · ")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.size(13.dp).drawBehind {
                            val ink = NeedsInputColor
                            drawCircle(ink, 5.8.dp.toPx(), style = Stroke(1.25.dp.toPx()))
                            drawLine(ink, center - Offset(0f, 3.5.dp.toPx()), center + Offset(0f, 0.6.dp.toPx()),
                                1.6.dp.toPx(), StrokeCap.Round)
                            drawCircle(ink, 0.95.dp.toPx(), center + Offset(0f, 3.3.dp.toPx()))
                        })
                        Spacer(Modifier.width(5.dp))
                        Sans(requests, NeedsInputColor, BadgeSp, FontWeight.Medium)
                        Sans(headline.removePrefix(requests), Muted, BadgeSp, FontWeight.Medium, Modifier.weight(1f, fill = false))
                    }
                }
            }
            if (reading) {
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(27.dp).background(if (menuButton) Ivory else Color(0x22FFFFFF), RoundedCornerShape(50))
                    .semantics { contentDescription = "Overlay options" }.drawBehind {
                        for (i in -1..1) drawCircle(if (menuButton) Color.Black else Ivory, 1.45.dp.toPx(),
                            center + Offset(i * 5.dp.toPx(), 0f))
                    })
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxHeight().graphicsLayer { alpha = if (choice == null) 1f else 0.35f }, state = list, userScrollEnabled = false) {
                itemsIndexed(sessions, key = { _, s -> s.source.wire + "/" + s.id }) { index, s ->
                    // Join adjacent rows into one surface while keeping each project a scroll target.
                    val first = sessions.getOrNull(index - 1)?.source != s.source
                    val last = sessions.getOrNull(index + 1)?.source != s.source
                    val top = if (first) 12.dp else 0.dp
                    val bottom = if (last) 12.dp else 0.dp
                    val tint = sourceTint(s.source)
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(top = if (first && index > 0) 9.dp else 0.dp)
                            .background(tint.copy(alpha = 0.09f), RoundedCornerShape(top, top, bottom, bottom))
                            .padding(horizontal = 4.dp)
                            .padding(bottom = if (last) 4.dp else 0.dp),
                    ) {
                        if (first) {
                            Row(Modifier.padding(start = 9.dp, end = 9.dp, top = 11.dp, bottom = 3.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                val icon = sourceIcon(s.source)
                                if (icon == null) {
                                    Sans(s.source.label, tint, 12.sp, FontWeight.SemiBold)
                                } else {
                                    val t3 = s.source == ActivitySource.T3
                                    Icon(painterResource(icon), contentDescription = s.source.label,
                                        modifier = if (t3) Modifier.size(16.5.dp, 10.dp) else Modifier.size(11.dp), tint = tint)
                                    sourceWordmark(s.source)?.let { mark ->
                                        Spacer(Modifier.width(5.dp))
                                        val wordmark = painterResource(mark)
                                        val size = wordmark.intrinsicSize
                                        Icon(wordmark, contentDescription = null, tint = Ivory,
                                            modifier = Modifier.height(10.dp).aspectRatio(size.width / size.height))
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                val n = counts.getValue(s.source)
                                Sans(if (n == 1) "1 session" else "$n sessions", Muted, BadgeSp, FontWeight.Normal)
                            }
                        } else {
                            Spacer(Modifier.fillMaxWidth().padding(horizontal = 9.dp).height(1.dp)
                                .background(tint.copy(alpha = 0.14f)))
                        }
                        SessionCard(s, reading && !menuButton && current == index, motion, requestTimes[s.source to s.id])
                    }
                }
            }
            choice?.let { OverlayMenu(mode, it, Modifier.align(Alignment.TopEnd)) }
        }
        if (reading || list.canScrollForward) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (reading) {
                    val hint = when {
                        choice != null -> "↑ ↓ Choose   OK Apply   ← Cancel"
                        menuButton -> "OK Overlay options   ↓ Sessions"
                        else -> "↑ ↓ Browse   → Options   OK Hide"
                    }
                    Sans(hint, Muted, BadgeSp, FontWeight.Normal, Modifier.weight(1f))
                    if (!menuButton) Sans(sessions[current].source.label + "  ·  " + (current + 1) + " / " + sessions.size, Ivory, BadgeSp, FontWeight.Medium)
                } else {
                    Spacer(Modifier.weight(1f))
                    Sans("More ↓", Muted, BadgeSp, FontWeight.Medium)
                }
            }
        } else {
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun OverlayMenu(saved: OverlayMode, cursor: OverlayMode, modifier: Modifier) {
    val allowed by ActivityOverlayService.permission.collectAsState()
    val ink = Color(0xFF11151C)
    Column(
        modifier.width(226.dp).background(Color(0xFF20242D), RoundedCornerShape(15.dp)).padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Sans("Overlay", Ivory, 13.sp, FontWeight.SemiBold, Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
        OverlayMode.entries.forEach { option ->
            val active = option == cursor
            Row(
                Modifier.fillMaxWidth().background(if (active) Ivory else Color.Transparent, RoundedCornerShape(9.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Sans(option.label, if (active) ink else Ivory, 11.8.sp, FontWeight.Medium)
                    Sans(option.detail, if (active) Color(0xFF444B57) else Muted, StatusSp, FontWeight.Normal)
                }
                if (saved == option) {
                    Box(Modifier.size(15.dp).semantics { contentDescription = "Current mode" }.drawBehind {
                        val color = if (active) ink else WorkingLabel
                        val joint = Offset(size.width * 0.39f, size.height * 0.73f)
                        drawLine(color, Offset(size.width * 0.14f, size.height * 0.48f), joint, 1.7.dp.toPx(), StrokeCap.Round)
                        drawLine(color, joint, Offset(size.width * 0.86f, size.height * 0.26f), 1.7.dp.toPx(), StrokeCap.Round)
                    })
                }
            }
        }
        if (!allowed) {
            Sans("Allow overlays in Activity settings", NeedsInputColor, StatusSp, FontWeight.Normal, Modifier.padding(8.dp))
        }
    }
}

/** The header readout: what wants attention, most urgent first. */
internal fun claudeHeadline(sessions: List<ClaudeSession>): String {
    fun n(state: ClaudeState) = sessions.count { it.state == state }
    return listOfNotNull(
        n(ClaudeState.NeedsInput).takeIf { it > 0 }?.let { if (it == 1) "1 needs input" else "$it need input" },
        n(ClaudeState.Working).takeIf { it > 0 }?.let { "$it working" },
        n(ClaudeState.Done).takeIf { it > 0 }?.let { "$it done" },
    ).joinToString(" · ").ifEmpty { "All idle" }
}

@Composable
private fun Sans(text: String, color: Color, size: androidx.compose.ui.unit.TextUnit, weight: FontWeight, modifier: Modifier = Modifier, struck: Boolean = false) = Text(
    text, color = color, fontFamily = CrushFont, fontSize = size, fontWeight = weight, lineHeight = size * 1.3f, letterSpacing = 0.sp,
    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier, textDecoration = if (struck) TextDecoration.LineThrough else null,
)

@Composable
private fun Code(text: String, color: Color, modifier: Modifier = Modifier) = Text(
    text, color = color, fontFamily = Mono, fontSize = AgentSp, lineHeight = AgentSp * 1.3f, letterSpacing = 0.sp,
    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier,
)

private fun <T> spec(m: ClaudeMotion, ms: Int) = if (m.reduce) snap<T>() else tween<T>(ms, easing = CrushMotion.Ease)

private fun ClaudeSession.compact() = state == ClaudeState.Done || state == ClaudeState.Idle

/** A narrow rise in lightness within the same blue. SrcAtop preserves the glyph alpha. */
private fun Modifier.workingShimmer(motion: ClaudeMotion): Modifier {
    if (motion.reduce) return this
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val band = Size(size.width * 0.72f, size.height)
        val travel = size.width + band.width
        val blue = Brush.horizontalGradient(
            listOf(WorkingLabel, WorkingHighlight, WorkingLabel), endX = band.width,
        )
        onDrawWithContent {
            drawContent()
            translate(left = motion.sweep() * travel - band.width) {
                drawRect(blue, size = band, blendMode = BlendMode.SrcAtop)
            }
        }
    }
}

@Composable
private fun requestOutline(start: Long, reduce: Boolean): Modifier {
    val opacity = remember(start, reduce) { mutableFloatStateOf(if (reduce) 0.42f else 0f) }
    LaunchedEffect(start, reduce) {
        if (reduce) return@LaunchedEffect
        do {
            val elapsed = withFrameMillis { SystemClock.elapsedRealtime() - start }
            opacity.floatValue = requestOutlineAlpha(elapsed)
        } while (elapsed < 2 * REQUEST_PULSE_MS)
    }
    return Modifier.drawBehind {
        val alpha = opacity.floatValue
        if (alpha > 0f) {
            val stroke = 1.2.dp.toPx()
            val inset = stroke / 2
            drawRoundRect(AlertGold, topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius(9.dp.toPx() - inset), style = Stroke(stroke), alpha = alpha)
        }
    }
}

@Composable
private fun SessionCard(s: ClaudeSession, focused: Boolean, motion: ClaudeMotion, requestStart: Long?) {
    val needs = s.state == ClaudeState.NeedsInput
    val working = s.state == ClaudeState.Working
    val state = when (s.state) {
        ClaudeState.NeedsInput -> "Needs input"
        ClaudeState.Working -> "Working"
        ClaudeState.Done -> "Done"
        ClaudeState.Idle -> "Idle"
    }
    val shape = RoundedCornerShape(9.dp)
    val fill = when {
        needs -> Color(0x1AE4AC62)
        focused -> Color(0x22FFFFFF)
        else -> Color.Transparent
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 1.dp)
            .background(fill, shape)
            .then(when {
                focused -> Modifier.border(1.3.dp, Ivory, shape)
                needs && requestStart != null -> requestOutline(requestStart, motion.reduce)
                else -> Modifier
            })
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Sans(s.title, if (s.compact()) Muted else Project, TitleSp, FontWeight.Normal, Modifier.weight(1f))
            s.git?.let { GitIcon(it, 11.dp) }
            Sans(state, if (needs) NeedsInputColor else if (working) WorkingLabel else Faint, BadgeSp,
                if (working) FontWeight.Normal else FontWeight.Medium,
                when {
                    needs -> Modifier.background(NeedsInputColor.copy(alpha = 0.16f), RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                    working -> Modifier.workingShimmer(motion)
                    else -> Modifier
                })
        }
        val description = s.activity ?: if (needs) "Review on your PC" else ""
        if (description.isNotEmpty() || s.startedAt != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Sans(description, if (needs) NeedsInputColor else Muted, StatusSp, FontWeight.Normal, Modifier.weight(1f))
            if (s.startedAt != null && (working || needs)) Elapsed(s.startedAt)
        }
        val compact = s.compact()
        if (!compact && s.tasks.isNotEmpty()) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                s.tasks.forEach { TaskLine(it, motion) }
            }
        }
        val rows = if (compact) emptyList() else s.agents
        if (rows.isNotEmpty()) Column(Modifier.padding(top = 4.dp).animateContentSize(CrushMotion.snap()), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val running = s.agents.count { it.running }
            Sans(if (running > 0) "Agents · $running running" else "Agents", Faint, EyebrowSp, FontWeight.Medium, Modifier.padding(start = IconCol + 8.dp))
            rows.forEach { AgentRow(it, motion) }
        }
    }
}

/** Elapsed time of the current turn, like Claude Code's "1m 25s"; ticks once a second from [startedAt] (elapsedRealtime). */
@Composable
private fun Elapsed(startedAt: Long) {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(startedAt) { while (true) { now.longValue = SystemClock.elapsedRealtime(); delay(1000 - now.longValue % 1000) } }
    Sans(formatElapsed(now.longValue - startedAt), Faint, StatusSp, FontWeight.Normal)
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

@Composable
private fun TaskLine(t: ClaudeTask, motion: ClaudeMotion) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(Modifier.size(IconCol, 12.dp), contentAlignment = Alignment.Center) {
        if (t.status == ClaudeTaskStatus.Active) DotLoader(motion, 9.4.dp, WorkingBlue, n = 3, pattern = DotPattern.Sweep)
        else StatusIcon(t.status == ClaudeTaskStatus.Done, 12.dp, motion)
    }
    val active = t.status == ClaudeTaskStatus.Active
    val done = t.status == ClaudeTaskStatus.Done
    val color = if (active) Color(0xFFC3CAD3) else if (done) Faint else Muted
    Sans(t.text, color, StatusSp, FontWeight.Normal, Modifier.weight(1f), struck = done)
}

/** An empty circle that draws its check on (~250 ms) when [done]. */
@Composable
private fun StatusIcon(done: Boolean, size: Dp, motion: ClaudeMotion) {
    val p by animateFloatAsState(if (done) 1f else 0f, spec(motion, 250), label = "check")
    Spacer(Modifier.size(size).drawWithCache {
        val w = 1.3.dp.toPx()
        val r = this.size.minDimension / 2f - w / 2f
        val check = Path().apply {
            moveTo(this@drawWithCache.size.width * 0.2f, this@drawWithCache.size.height * 0.52f)
            lineTo(this@drawWithCache.size.width * 0.42f, this@drawWithCache.size.height * 0.72f)
            lineTo(this@drawWithCache.size.width * 0.8f, this@drawWithCache.size.height * 0.3f)
        }
        val pm = PathMeasure().apply { setPath(check, false) }
        onDrawBehind {
            if (p < 1f) drawCircle(Faint, r, style = Stroke(w), alpha = 1f - p)
            if (p > 0f) {
                val out = Path()
                pm.getSegment(0f, pm.length * p, out, true)
                drawPath(out, Muted, style = Stroke(w * 1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    })
}

@Composable
private fun AgentRow(a: ClaudeAgent, motion: ClaudeMotion) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(Modifier.size(IconCol, 12.dp), contentAlignment = Alignment.Center) {
        if (a.running) DotLoader(motion, 9.4.dp, WorkingBlue, n = 3, pattern = DotPattern.Sweep)
        else StatusIcon(true, 12.dp, motion)
    }
    Code(a.type, if (a.running) Muted else Faint, Modifier.weight(1f))
}
