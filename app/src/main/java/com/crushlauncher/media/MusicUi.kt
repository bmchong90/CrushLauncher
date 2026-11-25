package com.crushlauncher.media

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The widget cannot take a callback through [com.crushlauncher.ui.widgets.LiveWidget], so it signals here. */
object PlayerNav {
    val openRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    fun open() { openRequests.tryEmit(Unit) }
}

/** Keeps Spotify polling (and, with [audio], the audio levels) alive while composed and STARTED. */
@Composable
fun MusicActive(audio: Boolean = false) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, audio) {
        Spotify.init(context)
        var held = false
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START && !held) {
                held = true
                Spotify.lease.acquire()
                if (audio) Audio.lease.acquire()
            } else if (e == Lifecycle.Event.ON_STOP && held) {
                held = false
                if (audio) Audio.lease.release()
                Spotify.lease.release()
            }
        }
        lifecycle.addObserver(observer) // replays the current state, so an already started owner acquires at once
        onDispose {
            lifecycle.removeObserver(observer)
            if (held) { if (audio) Audio.lease.release(); Spotify.lease.release() }
        }
    }
}

/** Levels as a lambda so only the draw phase reads them (no recomposition per frame). */
@Composable
fun rememberAudioLevels(): () -> AudioLevels {
    MusicActive(audio = true)
    val s = Audio.levels.collectAsState()
    return remember(s) { { s.value } }
}

@Composable
internal fun rememberPositionMs(s: NowPlayingState?): State<Long> =
    produceState(0L, s) {
        while (true) {
            value = s?.let { positionNow(it, System.currentTimeMillis()) } ?: 0L
            delay(500)
        }
    }

/** Seconds since start, ~30 updates a second; read it in a draw lambda. */
@Composable
private fun rememberClock(): State<Float> {
    val t = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            androidx.compose.runtime.withFrameNanos { t.floatValue = it / 1e9f }
            delay(30)
        }
    }
    return t
}

private const val LAYERS = 8
private const val DOTS = 28
private const val TAU = (2 * PI).toFloat()

/**
 * Soft concentric glow whose size follows bass and beat, with a ring of shimmering dots that follow treble.
 * Only filled circles with fixed colour lists are drawn, so a frame allocates nothing.
 */
@Composable
fun Visualizer(modifier: Modifier = Modifier, levels: () -> AudioLevels, colors: List<Color>) {
    val time = rememberClock()
    Canvas(modifier) {
        if (colors.isEmpty()) return@Canvas
        val l = levels()
        val t = time.value
        val c = Offset(size.width / 2, size.height / 2)
        val base = min(size.width, size.height) / 2
        val pulse = 1f + 0.10f * l.bass + 0.16f * l.beat
        for (i in LAYERS - 1 downTo 0) {
            val f = (i + 1) / LAYERS.toFloat()
            drawCircle(colors[i % colors.size], radius = base * 0.9f * f * pulse, center = c, alpha = 0.05f + 0.05f * (1f - f) + 0.08f * l.beat * (1f - f))
        }
        for (j in 0 until DOTS) {
            val a = t * 0.15f + j * TAU / DOTS
            val r = base * (0.8f + 0.06f * sin(t * 0.6f + j)) * pulse
            val flicker = 0.5f + 0.5f * sin(t * 3f + j * 1.7f)
            drawCircle(
                if (j % 2 == 0) Color.White else colors[j % colors.size],
                radius = 2f + 7f * l.treble * flicker,
                center = Offset(c.x + cos(a) * r, c.y + sin(a) * r),
                alpha = 0.15f + 0.6f * l.treble * flicker,
            )
        }
        drawCircle(colors[0], radius = base * 0.12f * (1f + l.beat), center = c, alpha = 0.45f)
    }
}

private const val BLOB_RADIUS = 1000f

/** Slow, soft colour field from the album art, breathing with the audio. Draws nothing unless music is playing. */
@Composable
fun MusicBackdrop(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val enabled by remember { Prefs(context).string("music.tintBackdrop", "true") }.collectAsState("true")
    if (enabled != "true") return
    val levels = rememberAudioLevels()
    val link by Spotify.link.collectAsState()
    val playing = Spotify.nowPlaying.collectAsState().value?.isPlaying == true
    val fade by animateFloatAsState(if (playing && link == Link.Linked) 1f else 0f, tween(1500), label = "backdrop")
    if (fade <= 0.01f) return
    val colors by Spotify.palette.collectAsState()
    val time = rememberClock()
    // One gradient per colour, built once; the draw phase only moves and scales it.
    val brushes = remember(colors) {
        colors.take(3).map { Brush.radialGradient(listOf(it, Color.Transparent), center = Offset.Zero, radius = BLOB_RADIUS) }
    }
    Canvas(modifier.fillMaxSize()) {
        val l = levels()
        val t = time.value
        val reach = max(size.width, size.height) * 0.55f * (1f + 0.25f * l.bass + 0.12f * l.beat) / BLOB_RADIUS
        for (i in brushes.indices) {
            val x = size.width * (0.5f + 0.35f * sin(t * 0.07f + i * 2.1f))
            val y = size.height * (0.5f + 0.30f * cos(t * 0.05f + i * 1.7f))
            translate(x, y) {
                scale(reach, Offset.Zero) {
                    drawCircle(brushes[i], radius = BLOB_RADIUS, center = Offset.Zero, alpha = fade * (0.28f + 0.22f * l.beat + 0.08f * l.mid))
                }
            }
        }
    }
}
