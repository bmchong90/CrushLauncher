package com.crushlauncher.ui.widgets

import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The panel's one clock: [time] in seconds, advanced once per frame while the panel is visible. Read it in draw/graphicsLayer
 * lambdas only, so nothing recomposes per frame. [reduce]: system animations are off, the clock rests on a pleasant still frame.
 */
class ClaudeMotion(val time: State<Float>, val reduce: Boolean) {
    /** Soft breathing 0.35..1 over 1.8 s (full glow while still). */
    fun breath() = if (reduce) 1f else 0.675f + 0.325f * sin(2 * PI.toFloat() * time.value / 1.8f)

    /** Centre of a highlight band sweeping left to right across text, -0.6..1.6 every 2.6 s. */
    fun sweep() = ((time.value / 2.6f) % 1f) * 2.2f - 0.6f
}

/** True when the system animator scale is 0: every Claude transition then snaps. */
@Composable
fun animationsOff(): Boolean {
    val context = LocalContext.current
    return remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/** The clock runs only while [active]; with animations removed it never starts. */
@Composable
fun rememberClaudeMotion(active: Boolean): ClaudeMotion {
    val reduce = animationsOff()
    val t = remember { mutableFloatStateOf(0.45f) }
    LaunchedEffect(active, reduce) {
        if (reduce || !active) return@LaunchedEffect
        var t0 = -1L
        while (true) androidx.compose.runtime.withFrameNanos { n -> if (t0 < 0) t0 = n; t.floatValue = (n - t0) / 1e9f }
    }
    return remember(reduce) { ClaudeMotion(t, reduce) }
}
