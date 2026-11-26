package com.crushlauncher.dream.savers

import com.crushlauncher.ui.theme.CrushType

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/** Normalised drift position and opacity; x and y are always within 0..1, alpha within 0.3..1. */
data class Drift(val x: Float, val y: Float, val alpha: Float)

// Different periods per axis so the path never repeats quickly and covers the whole screen.
fun driftAt(timeMs: Long): Drift {
    fun wave(periodSec: Double) = (0.5 + 0.5 * sin(2 * PI * timeMs / 1000.0 / periodSec)).toFloat().coerceIn(0f, 1f)
    return Drift(wave(97.0), wave(61.0), (0.3f + 0.7f * wave(43.0)).coerceIn(0.3f, 1f))
}

@Composable
fun DriftingClock() {
    val context = LocalContext.current
    val is24h by remember { Prefs(context).string("clock.24h", "false") }.collectAsState("false")
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    // One tick per second, animated linearly in between so the motion is smooth.
    val spec = tween<Float>(1000, easing = LinearEasing)
    val drift = driftAt(now)
    val x by animateFloatAsState(drift.x, spec, label = "x")
    val y by animateFloatAsState(drift.y, spec, label = "y")
    val a = animateFloatAsState(drift.alpha, spec, label = "alpha")

    val date = Date(now)
    val time = SimpleDateFormat(if (is24h == "true") "HH:mm" else "h:mm", Locale.getDefault()).format(date)
    val day = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(date)

    Layout(
        content = {
            Column(Modifier.graphicsLayer { alpha = a.value }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(time, fontSize = 120.sp, color = Color.White)
                Text(day, fontSize = CrushType.Title, color = Color.White)
            }
        },
        modifier = Modifier.fillMaxSize().background(Color.Black),
    ) { measurables, constraints ->
        val p = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            p.place(((constraints.maxWidth - p.width) * x).toInt(), ((constraints.maxHeight - p.height) * y).toInt())
        }
    }
}
