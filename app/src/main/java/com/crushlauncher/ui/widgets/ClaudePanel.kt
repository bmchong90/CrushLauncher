package com.crushlauncher.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.crushlauncher.media.liquidGlass
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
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
        ClaudeSession("b", "claude-hub", ClaudeState.Working, "Editing ClaudePanel.kt", listOf(ClaudeAgent("Explore", true), ClaudeAgent("general-purpose", true))),
        ClaudeSession("c", "Docs", ClaudeState.Done, "Finished 2 minutes ago", emptyList()),
    )
}

/** True while the Claude panel is visible beside the bar: the stocks widget then shows its stacked view (the saved pref is untouched). */
val LocalForceStack = compositionLocalOf { false }

val ClaudePanelWidth = 260.dp
private val PanelGap = 12.dp

/** Narrows the bar by the panel's width and gap while the panel is out ([collapse] 1 = away: full width again). */
fun Modifier.yieldTo(panel: Boolean, collapse: State<Float>) = if (!panel) this else layout { m, c ->
    val p = m.measure(c.copy(maxWidth = (c.maxWidth - ((ClaudePanelWidth + PanelGap) * (1f - collapse.value)).roundToPx()).coerceAtLeast(0)))
    layout(p.width, p.height) { p.place(0, 0) }
}

/**
 * Claude Code sessions as a small glass island to the right of the bar. It does not dock: when the bar docks or hides
 * ([collapseProgress] 0..1) it slides up and fades. Static for now; [expandProgress] is reserved for the Phase 3 animation.
 */
@Composable
fun ClaudePanel(sessions: List<ClaudeSession>, expandProgress: State<Float>, collapseProgress: State<Float>, modifier: Modifier = Modifier) {
    val still = remember { mutableFloatStateOf(0f) }
    Column(
        modifier
            .padding(top = CrushSpace.M, end = CrushDims.ScreenPadding)
            .graphicsLayer {
                val d = collapseProgress.value
                translationY = -(CrushSpace.M.toPx() + size.height) * d
                alpha = 1f - d
            }
            .width(ClaudePanelWidth)
            .liquidGlass(RoundedCornerShape(24.dp), still, null)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        sessions.forEach { s ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.padding(top = 5.dp)) { Dot(s.state) }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(s.title, fontSize = CrushType.Label, color = CrushColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    s.activity?.let { Text(it, fontSize = CrushType.Caption, color = CrushColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    s.agents.filter { it.running }.forEach {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Dot(ClaudeState.Working, 4)
                            Text(it.type, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Dot(state: ClaudeState, size: Int = 7) {
    val color = when (state) {
        ClaudeState.NeedsInput -> CrushColors.Accent
        ClaudeState.Working -> CrushColors.TextDim
        ClaudeState.Done -> CrushColors.Up
        ClaudeState.Idle -> CrushColors.TextSecondary.copy(alpha = 0.4f)
    }
    androidx.compose.foundation.layout.Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}
