package com.crushlauncher.ui.widgets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.crushlauncher.media.liquidGlass
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType

/** Placeholder phase: the panel shows [ClaudeFake] sessions while pref `claude.demo` is "1". */
const val PREF_CLAUDE_DEMO = "claude.demo"

enum class ClaudeState { NeedsInput, Working, Done, Idle }
data class ClaudeAgent(val type: String, val running: Boolean)
data class ClaudeSession(val id: String, val title: String, val state: ClaudeState, val activity: String?, val agents: List<ClaudeAgent>)

/**
 * Demo data. Turn it on (debuggable build, app stopped) by appending the DataStore entry `claude.demo` = "1":
 * `adb shell "run-as com.crushlauncher sh -c \"printf '\\x0a\\x12\\x0a\\x0bclaude.demo\\x12\\x03\\x2a\\x01\\x31' >> files/datastore/crush_prefs.preferences_pb\""`
 * (a repeated map entry; remove it by clearing app data). Phase 3 replaces this with the real feed.
 */
object ClaudeFake {
    val sessions = listOf(
        ClaudeSession("a", "CrushLauncher", ClaudeState.NeedsInput, "Waiting for approval: run tests", emptyList()),
        ClaudeSession("b", "claude-hub", ClaudeState.Working, "Editing ClaudePanel.kt", listOf(ClaudeAgent("Explore", true), ClaudeAgent("general-purpose", true), ClaudeAgent("code-reviewer", false))),
        ClaudeSession("c", "Docs", ClaudeState.Done, "Finished 2 minutes ago", emptyList()),
        ClaudeSession("d", "scratch", ClaudeState.Idle, "Idle for 12 minutes", emptyList()),
    )
}

/** True while the Claude panel is visible beside the bar: the stocks widget then shows its stacked view (the saved pref is untouched). */
val LocalForceStack = compositionLocalOf { false }

val ClaudePanelWidth = 260.dp
private val PanelGap = 12.dp
private const val MaxCards = 4
private const val MaxAgents = 3

/** Narrows the bar by the panel's width and gap while the panel is out ([collapse] 1 = away: full width again). */
fun Modifier.yieldTo(panel: Boolean, collapse: State<Float>) = if (!panel) this else layout { m, c ->
    val p = m.measure(c.copy(maxWidth = (c.maxWidth - ((ClaudePanelWidth + PanelGap) * (1f - collapse.value)).roundToPx()).coerceAtLeast(0)))
    layout(p.width, p.height) { p.place(0, 0) }
}

/**
 * Claude Code sessions as a small glass island to the right of the bar. It does not dock: when the bar docks or hides
 * ([collapseProgress] 0..1) it slides up and fades, except that a pulsing chip stays top-right while a session needs input.
 * [expandProgress] is reserved. Nothing here takes focus.
 */
@Composable
fun ClaudePanel(sessions: List<ClaudeSession>, expandProgress: State<Float>, collapseProgress: State<Float>, modifier: Modifier = Modifier) {
    val still = remember { mutableFloatStateOf(0f) }
    val needs = sessions.count { it.state == ClaudeState.NeedsInput }
    val working = sessions.count { it.state == ClaudeState.Working }
    val active by remember(needs) { derivedStateOf { collapseProgress.value < 1f || needs > 0 } }
    val motion = rememberClaudeMotion(active && sessions.isNotEmpty())
    val maxHeight = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height.toDp() - 140.dp).coerceAtLeast(120.dp) }
    val header = listOfNotNull(needs.takeIf { it > 0 }?.let { "$it needs you" }, working.takeIf { it > 0 }?.let { "$it working" }).joinToString(" · ")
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
            if (header.isNotEmpty()) item(key = "header") {
                Text(header, fontSize = CrushType.Caption, color = CrushColors.TextSecondary, maxLines = 1, modifier = Modifier.animateItem().padding(horizontal = 4.dp))
            }
            items(shown, key = { it.id }) { SessionCard(it, motion, Modifier.animateItem()) }
            if (sessions.size > shown.size) item(key = "more") {
                Text("+${sessions.size - shown.size} more", fontSize = CrushType.Caption, color = CrushColors.TextSecondary, modifier = Modifier.animateItem().padding(horizontal = 4.dp))
            }
        }
        if (needs > 0) AttentionChip(needs, motion, collapseProgress, Modifier.align(Alignment.TopEnd).padding(top = CrushSpace.M, end = CrushDims.ScreenPadding))
    }
}

@Composable
private fun SessionCard(s: ClaudeSession, motion: ClaudeMotion, modifier: Modifier = Modifier) {
    val needs = s.state == ClaudeState.NeedsInput
    val fill by animateColorAsState(if (s.state == ClaudeState.Done) CrushColors.Up.copy(alpha = 0.09f) else CrushColors.Glass, motionSpec(motion, 250))
    val dim by animateFloatAsState(if (s.state == ClaudeState.Done) 0.72f else 1f, motionSpec(motion, 250))
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .graphicsLayer { alpha = dim }
            .drawBehind {
                val r = CornerRadius(14.dp.toPx())
                drawRoundRect(fill, cornerRadius = r)
                if (needs) {
                    val b = motion.breath.value
                    drawRoundRect(CrushColors.Accent.copy(alpha = 0.07f * b), cornerRadius = r)
                    drawRoundRect(CrushColors.Accent.copy(alpha = 0.8f * b), cornerRadius = r, style = Stroke(1.dp.toPx()))
                } else drawRoundRect(CrushColors.Hairline, cornerRadius = r, style = Stroke(1.dp.toPx()))
            }
            .clip(shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.title, fontSize = CrushType.Label, color = CrushColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Glyph(
                when (s.state) { ClaudeState.Working -> Kind.Spark; ClaudeState.Done -> Kind.Check; else -> Kind.Dot },
                if (needs) CrushColors.Accent else if (s.state == ClaudeState.Idle) CrushColors.TextSecondary.copy(alpha = 0.4f) else CrushColors.Up,
                9.dp, motion, pulse = needs,
                tint = if (s.state == ClaudeState.Working) CrushColors.TextDim else null,
            )
        }
        Crossfade(s.activity, animationSpec = if (motion.reduce) snap() else CrushMotion.fade(160), label = "activity") { a ->
            if (a != null) Text(
                a, fontSize = CrushType.Caption, color = CrushColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = if (s.state == ClaudeState.Working && !motion.reduce) Modifier.shimmer(motion.sweep) else Modifier,
            )
        }
        val rows = s.agents.take(MaxAgents)
        Column(Modifier.animateContentSize(CrushMotion.snap()), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            rows.forEachIndexed { i, a -> androidx.compose.runtime.key(i) { AgentRow(a, motion) } }
            if (s.agents.size > rows.size) Text("+${s.agents.size - rows.size} more", fontSize = CrushType.Caption, color = CrushColors.TextSecondary)
        }
    }
}

@Composable
private fun AgentRow(a: ClaudeAgent, motion: ClaudeMotion) {
    val enter = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        enter,
        enter = if (motion.reduce) fadeIn(snap()) else fadeIn(CrushMotion.fade(220)) + expandVertically(CrushMotion.fade(220)),
        exit = fadeOut(CrushMotion.fade(160)) + shrinkVertically(CrushMotion.fade(160)),
    ) {
        Row(Modifier.padding(top = 1.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(if (a.running) Kind.Spark else Kind.Check, if (a.running) CrushColors.TextDim else CrushColors.Up, 8.dp, motion)
            Text(a.type, fontSize = CrushType.Caption, color = if (a.running) CrushColors.TextDim else CrushColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AttentionChip(n: Int, motion: ClaudeMotion, collapse: State<Float>, modifier: Modifier = Modifier) {
    Row(
        modifier
            .graphicsLayer { alpha = collapse.value; translationY = -8.dp.toPx() * (1f - collapse.value) }
            .drawBehind {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(CrushColors.Dialog.copy(alpha = 0.85f), cornerRadius = r)
                drawRoundRect(CrushColors.Accent.copy(alpha = 0.7f * motion.breath.value), cornerRadius = r, style = Stroke(1.dp.toPx()))
            }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(Kind.Dot, CrushColors.Accent, 7.dp, motion, pulse = true)
        Text("$n needs you", fontSize = CrushType.Caption, color = CrushColors.Text, maxLines = 1)
    }
}

private enum class Kind { Dot, Spark, Check }

private fun <T> motionSpec(m: ClaudeMotion, ms: Int) = if (m.reduce) snap<T>() else tween<T>(ms, easing = CrushMotion.Ease)

/**
 * One small glyph that morphs between a dot, a rotating spark and a check that draws on (~250 ms). [pulse] breathes the dot;
 * [tint] overrides [color] while it is the spark. All animated values are read in the draw block.
 */
@Composable
private fun Glyph(kind: Kind, color: Color, size: Dp, motion: ClaudeMotion, pulse: Boolean = false, tint: Color? = null) {
    val dot by animateFloatAsState(if (kind == Kind.Dot) 1f else 0f, motionSpec(motion, 160))
    val spark by animateFloatAsState(if (kind == Kind.Spark) 1f else 0f, motionSpec(motion, 160))
    val check by animateFloatAsState(if (kind == Kind.Check) 1f else 0f, motionSpec(motion, 250))
    Spacer(Modifier.size(size).drawBehind {
        val c = center
        val w = 1.6.dp.toPx()
        if (dot > 0f) drawCircle(color, this.size.minDimensionPx() * 0.4f, c, alpha = dot * (if (pulse) motion.breath.value else 1f))
        if (spark > 0f) rotate(motion.spin.value, c) { drawSpark(tint ?: color, this.size.minDimensionPx() / 2f, w, spark) }
        if (check > 0f) drawCheck(color, w, check)
    })
}

private fun DrawScope.drawSpark(color: Color, r: Float, w: Float, alpha: Float) {
    val c = center
    val d = r * 0.62f
    drawLine(color, Offset(c.x, c.y - r), Offset(c.x, c.y + r), w, StrokeCap.Round, alpha = alpha)
    drawLine(color, Offset(c.x - r, c.y), Offset(c.x + r, c.y), w, StrokeCap.Round, alpha = alpha)
    drawLine(color, Offset(c.x - d, c.y - d), Offset(c.x + d, c.y + d), w * 0.8f, StrokeCap.Round, alpha = alpha * 0.7f)
    drawLine(color, Offset(c.x - d, c.y + d), Offset(c.x + d, c.y - d), w * 0.8f, StrokeCap.Round, alpha = alpha * 0.7f)
}

private fun DrawScope.drawCheck(color: Color, w: Float, progress: Float) {
    val path = Path().apply {
        moveTo(size.width * 0.18f, size.height * 0.54f)
        lineTo(size.width * 0.42f, size.height * 0.76f)
        lineTo(size.width * 0.84f, size.height * 0.28f)
    }
    val out = Path()
    val pm = PathMeasure().apply { setPath(path, false) }
    pm.getSegment(0f, pm.length * progress, out, true)
    drawPath(out, color, style = Stroke(w * 1.15f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

/** A soft highlight band sweeping left to right across the text pixels only ([sweep] is the band's centre, 0..1 across the width). */
private fun Modifier.shimmer(sweep: State<Float>) = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val x = sweep.value * size.width
        val half = size.width * 0.18f
        drawRect(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), startX = x - half, endX = x + half),
            blendMode = BlendMode.SrcAtop,
        )
    }
private fun Size.minDimensionPx() = minOf(width, height)
