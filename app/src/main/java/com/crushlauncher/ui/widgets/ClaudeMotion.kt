package com.crushlauncher.ui.widgets

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** The panel's three looping signals. Read the values in draw/graphicsLayer lambdas only. [reduce]: system animations are off. */
class ClaudeMotion(val spin: State<Float>, val breath: State<Float>, val sweep: State<Float>, val reduce: Boolean)

/** Loops run only while [active]; otherwise (or with animations removed) the values rest: no spin, full glow, no shimmer. */
@Composable
fun rememberClaudeMotion(active: Boolean): ClaudeMotion {
    val context = LocalContext.current
    val reduce = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    if (reduce || !active) return remember(reduce) { ClaudeMotion(mutableFloatStateOf(0f), mutableFloatStateOf(1f), mutableFloatStateOf(-1f), reduce) }
    val t = rememberInfiniteTransition(label = "claude")
    val spin = t.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "spin")
    val breath = t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(1800 / 2, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    val sweep = t.animateFloat(-0.6f, 1.6f, infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart), label = "sweep")
    return remember { ClaudeMotion(spin, breath, sweep, false) }
}
