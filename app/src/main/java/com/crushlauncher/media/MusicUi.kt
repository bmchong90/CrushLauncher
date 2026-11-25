package com.crushlauncher.media

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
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

/** Keeps the chosen music source polling (and, with [audio], the audio levels) alive while composed and STARTED. */
@Composable
fun MusicActive(audio: Boolean = false) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, audio) {
        Music.init(context)
        var held = false
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START && !held) {
                held = true
                Music.lease.acquire()
                if (audio) Audio.lease.acquire()
            } else if (e == Lifecycle.Event.ON_STOP && held) {
                held = false
                if (audio) Audio.lease.release()
                Music.lease.release()
            }
        }
        lifecycle.addObserver(observer) // replays the current state, so an already started owner acquires at once
        onDispose {
            lifecycle.removeObserver(observer)
            if (held) { if (audio) Audio.lease.release(); Music.lease.release() }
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
internal fun rememberClock(active: Boolean = true): State<Float> {
    val t = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect // no frame requests at all while idle; the time just holds
        val base = t.floatValue
        val start = androidx.compose.runtime.withFrameNanos { it } // counted from here: seconds since boot lose precision after days
        while (true) {
            androidx.compose.runtime.withFrameNanos { t.floatValue = base + (it - start) / 1e9f }
            delay(33 - SystemClock.uptimeMillis() % 33) // wake on a shared 33 ms grid, so several clocks cost one frame, not several
        }
    }
    return t
}

private class Eased { var l = AudioLevels.Zero; var t = -1f }

/** [levels] eased by [follow] once per clock tick; call the result in a draw lambda only (a repeat draw at the same tick changes nothing). */
@Composable
internal fun rememberEased(levels: () -> AudioLevels, time: State<Float>): () -> AudioLevels {
    val e = remember { Eased() }
    return remember(levels) {
        {
            val t = time.value
            e.l = follow(e.l, levels(), if (e.t < 0f) 0f else t - e.t)
            e.t = t
            e.l
        }
    }
}

private const val ORB = 1000f
private const val RIBBONS = 4
private const val SHIMMERS = 3

/** A glow that is [c] at the centre and fully transparent at the edge, so a scaled copy has no visible outline. */
internal fun softBrush(c: Color) =
    Brush.radialGradient(0f to c, 0.45f to c.copy(alpha = c.alpha * 0.45f), 1f to Color.Transparent, center = Offset.Zero, radius = ORB)

/** Soft ribbons drifting around [yMid]; bass thickens them and beats lift them slightly. [l] must be eased. */
private fun DrawScope.ribbons(
    brushes: List<Brush>, l: AudioLevels, t: Float, alpha: Float, reach: Float, yMid: Float, ySwing: Float, blend: BlendMode = BlendMode.SrcOver,
) {
    val unit = max(size.width, size.height) * reach / ORB
    val a = alpha * ribbonBrightness(l)
    val thick = ribbonThickness(l)
    for (i in brushes.indices) {
        val p = i * 2.1f
        translate(size.width * (0.5f + 0.38f * sin(t * 0.10f + p)), size.height * (yMid + ySwing * cos(t * 0.08f + p * 0.8f))) {
            rotate(12f * sin(t * 0.07f + p), Offset.Zero) {
                scale(unit * (1.5f + 0.25f * sin(t * 0.17f + p)), unit * thick, Offset.Zero) {
                    drawCircle(brushes[i], ORB, Offset.Zero, alpha = a, blendMode = blend)
                }
            }
        }
    }
}

@Composable
private fun rememberRibbons(colors: List<Color>, darken: Float = 0f, vivid: Boolean = false): List<Brush> = remember(colors) {
    List(RIBBONS) {
        var c = colors.getOrElse(it % colors.size.coerceAtLeast(1)) { Color.Gray }
        if (vivid) { // album palettes are often muted; the glow needs real colour
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(c.toArgb(), hsv)
            c = Color.hsv(hsv[0], hsv[1].coerceIn(0.55f, 1f), 0.85f)
        }
        softBrush(lerp(c, Color.Black, darken))
    }
}

/**
 * Aurora: soft ribbons in the album colours that slowly swell with bass and the beat, with faint pale-tinted
 * ribbons that shimmer with treble. Brushes are built once; a frame draws a fixed handful of gradients.
 */
@Composable
fun Visualizer(modifier: Modifier = Modifier, levels: () -> AudioLevels, colors: List<Color>) {
    val time = rememberClock()
    val eased = rememberEased(levels, time)
    val brushes = rememberRibbons(colors, vivid = true)
    val shimmer = remember(colors) { List(SHIMMERS) { softBrush(lerp(colors.getOrElse(it % colors.size.coerceAtLeast(1)) { Color.Gray }, Color.White, 0.5f)) } }
    Canvas(modifier) {
        if (colors.isEmpty()) return@Canvas
        val l = eased()
        val t = time.value
        ribbons(brushes, l, t, alpha = 0.4f, reach = 0.42f, yMid = 0.5f, ySwing = 0.3f, blend = BlendMode.Plus)
        val unit = max(size.width, size.height) / ORB
        for (j in 0 until SHIMMERS) {
            val flicker = 0.5f + 0.5f * sin(t * 0.5f + j * 2.1f)
            translate(size.width * (0.3f + 0.2f * j + 0.05f * sin(t * 0.3f + j)), size.height * (0.4f + 0.1f * j)) {
                rotate(-18f + 14f * j, Offset.Zero) {
                    scale(unit * 0.5f, unit * 0.03f, Offset.Zero) {
                        drawCircle(shimmer[j], ORB, Offset.Zero, alpha = 0.02f + 0.1f * l.treble * flicker, blendMode = BlendMode.Plus)
                    }
                }
            }
        }
    }
}

/**
 * A faint, dark glow along the bottom in the album colours. It is drawn only while music plays, and the
 * colours are darkened and kept low so text on Home never loses contrast.
 */
@Composable
fun MusicBackdrop(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val enabled by remember { Prefs(context).string("music.tintBackdrop", "true") }.collectAsState("true")
    if (enabled != "true") return
    MusicActive() // keeps the source polling so the glow can appear; audio levels are only tapped once it is visible
    val ready by Music.ready.collectAsState()
    val playing = Music.nowPlaying.collectAsState().value?.isPlaying == true
    val fade by animateFloatAsState(if (playing && ready) 1f else 0f, tween(1500), label = "backdrop")
    if (fade <= 0.01f) return // nothing composed below: no clock, no audio levels, no drawing
    val colors by Music.palette.collectAsState()
    val time = rememberClock(playing)
    val levels = rememberEased(rememberAudioLevels(), time)
    val n = colors.size.coerceAtLeast(1)
    // Unit space: bright at the base (y = 0), transparent at the tip (y = -1), scaled to size at draw time.
    val peaks = remember(colors) {
        List(3) { Brush.verticalGradient(0f to Color.Transparent, 1f to colors.getOrElse(it % n) { Color.Gray }, startY = -1f, endY = 0f) }
    }
    Canvas(modifier.fillMaxSize()) {
        val l = levels()
        val t = time.value
        val drive = (0.7f * l.bass + 0.2f * l.mid + 0.3f * l.beat).coerceIn(0f, 1f)
        val a = fade * (0.12f + 0.23f * drive) // calm range: about 0.12 at rest, 0.35 at the peak
        for (i in 0 until 3) { // three peaks, wide to narrow, each breathing at its own rate
            val wide = size.width * (0.88f - 0.22f * i) * (1f + 0.05f * l.mid + 0.02f * sin(t * (0.23f + 0.11f * i) + i))
            val tip = size.height * (0.10f + 0.20f * l.bass.coerceIn(0f, 1f) + 0.04f * l.beat) * (1f - 0.2f * i)
            translate(size.width / 2, size.height) {
                for (w in PEAK_WIDTHS) { // nested copies stand in for a feathered edge: no hard line anywhere
                    scale(wide * w, tip, Offset.Zero) { drawPath(PeakPath, peaks[i], alpha = a * (0.5f - 0.15f * i) / 1.6f) }
                }
            }
        }
    }
}

private val PEAK_WIDTHS = floatArrayOf(1f, 0.82f, 0.66f, 0.52f, 0.4f)

/** Unit mountain: base from x = -0.5 to 0.5 on y = 0, concave flanks, a rounded tip near y = -1. */
private val PeakPath = Path().apply {
    moveTo(-0.5f, 0f)
    cubicTo(-0.28f, 0f, -0.14f, -0.5f, -0.05f, -0.93f)
    quadraticBezierTo(0f, -1.04f, 0.05f, -0.93f)
    cubicTo(0.14f, -0.5f, 0.28f, 0f, 0.5f, 0f)
    close()
}

/** A deep wash of the cover's dominant colour over the whole of Home's background: fades in with playback, holds while paused, fades out when stopped. */
@Composable
fun MusicWash() {
    val context = LocalContext.current
    val enabled by remember { Prefs(context).string("music.tintBackdrop", "true") }.collectAsState("true")
    if (enabled != "true") return
    MusicActive()
    val on = Music.ready.collectAsState().value && Music.nowPlaying.collectAsState().value != null
    val fade = animateFloatAsState(if (on) 1f else 0f, tween(1500), label = "wash")
    val first = Music.palette.collectAsState().value.firstOrNull() ?: Color.Transparent
    val c = animateColorAsState(lerp(first, Color.Black, 0.2f), tween(1500), label = "wash-c")
    Spacer(Modifier.fillMaxSize().drawBehind { val f = fade.value; if (f > 0.001f) drawRect(c.value, alpha = 0.13f * f) })
}
