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

internal const val REQUEST_PULSE_MS = 2450L

/** Keep the first observed time across polls and list reordering, even for offscreen rows. */
internal fun requestStartTimes(
    pending: Set<Pair<ActivitySource, String>>,
    previous: Map<Pair<ActivitySource, String>, Long>,
    now: Long,
) = pending.associateWith { previous[it] ?: now }

internal fun requestOutlineAlpha(elapsed: Long): Float {
    if (elapsed !in 0L until 2 * REQUEST_PULSE_MS) return 0f
    val phase = (elapsed % REQUEST_PULSE_MS).toFloat() / REQUEST_PULSE_MS
    val t = if (phase < 0.33f) phase / 0.33f else ((0.90f - phase) / 0.57f).coerceIn(0f, 1f)
    return 0.68f * t * t * (3f - 2f * t)
}

/**
 * The panel's one clock: [time] in seconds, advanced once per frame while the panel is visible. Read it in draw/graphicsLayer
 * lambdas only, so nothing recomposes per frame. [reduce]: system animations are off, the clock rests on a pleasant still frame.
 */
class ClaudeMotion(val time: State<Float>, val reduce: Boolean) {
    /** Soft breathing 0.35..1 over 1.8 s (full glow while still). */
    fun breath() = if (reduce) 1f else 0.675f + 0.325f * sin(2 * PI.toFloat() * time.value / 1.8f)

    /** Phase for a gentle left-to-right pass across the status text. */
    fun sweep() = (time.value / 1.6f) % 1f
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

enum class DotPattern { Ripple, Sweep }

/** Eased sine 0..1 of a phase in turns: smooth in and out, no steps. */
private fun pulse(phase: Float): Float {
    val f = phase - floor(phase)
    val s = 0.5f - 0.5f * cos(2 * PI.toFloat() * f)
    return s * s * (3 - 2 * s)
}

/**
 * Dot-matrix loader of round dots on an [n]x[n] grid; each dot's alpha and scale follow a travelling wave.
 * [DotPattern.Ripple] radiates from the centre (1.6 s loop), [DotPattern.Sweep] runs diagonally (1.3 s). The clock is read in the draw block only.
 */
@Composable
fun DotLoader(motion: ClaudeMotion, size: Dp, color: Color, modifier: Modifier = Modifier, n: Int = 5, pattern: DotPattern = DotPattern.Ripple) {
    Spacer(modifier.size(size).drawBehind {
        val cell = this.size.width / n
        val maxR = cell * 0.3f
        val mid = (n - 1) / 2f
        val t = motion.time.value
        for (r in 0 until n) for (c in 0 until n) {
            val w = when (pattern) {
                DotPattern.Ripple -> pulse(t / 1.6f - hypot(c - mid, r - mid) / (mid * 1.4142f) * 0.9f)
                DotPattern.Sweep -> pulse(t / 1.3f - (c + r) / (2f * (n - 1)) * 1.0f)
            }
            drawCircle(color, maxR * (0.6f + 0.4f * w), Offset((c + 0.5f) * cell, (r + 0.5f) * cell), alpha = 0.15f + 0.85f * w)
        }
    })
}
