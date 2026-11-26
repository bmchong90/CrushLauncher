package com.crushlauncher.media

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.layout.fillMaxSize
import com.crushlauncher.ui.theme.rememberSnapFirstColor
import com.crushlauncher.ui.theme.startFade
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
import com.crushlauncher.ui.theme.drawDitheredCircle
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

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
    // A plain StateFlow read, not a snapshot read: no draw subscribes to the ~60 writes a second; each redraws on its own clock.
    return remember { { Audio.levels.value } }
}

@Composable
internal fun rememberPositionMs(s: NowPlayingState?): State<Long> =
    produceState(0L, s) {
        while (true) {
            value = s?.let { positionNow(it, System.currentTimeMillis()) } ?: 0L
            if (s?.isPlaying != true) break // paused or nothing: the position holds, no need to tick
            delay(500)
        }
    }

/** False where the content is out of sight (the music channel scrolled away): every [rememberClock] under it holds still. */
val LocalAnimate = androidx.compose.runtime.compositionLocalOf { true }

/** Seconds since start, ~30 updates a second ([everyFrame]: every display frame); read it in a draw lambda. */
@Composable
internal fun rememberClock(active: Boolean = true, everyFrame: Boolean = false): State<Float> {
    val on = active && LocalAnimate.current
    val t = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(on, everyFrame) {
        if (!on) return@LaunchedEffect // no frame requests at all while idle or out of sight; the time just holds
        val base = t.floatValue
        val start = androidx.compose.runtime.withFrameNanos { it } // counted from here: seconds since boot lose precision after days
        while (true) {
            androidx.compose.runtime.withFrameNanos { t.floatValue = base + (it - start) / 1e9f }
            if (!everyFrame) delay(33 - SystemClock.uptimeMillis() % 33) // wake on a shared 33 ms grid, so several clocks cost one frame, not several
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
                    drawDitheredCircle(brushes[i], ORB, Offset.Zero, alpha = a, blendMode = blend)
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
                        drawDitheredCircle(shimmer[j], ORB, Offset.Zero, alpha = 0.02f + 0.1f * l.treble * flicker, blendMode = BlendMode.Plus)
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
fun MusicBackdrop(modifier: Modifier = Modifier, strength: () -> Float = { 1f }) {
    val context = LocalContext.current
    val enabled by remember { Prefs(context).string("music.tintBackdrop", "true") }.collectAsState("true")
    if (enabled != "true") return
    MusicActive() // keeps the source polling so the glow can appear; audio levels are only tapped once it is visible
    val ready by Music.ready.collectAsState()
    val playing by remember { Music.nowPlaying.map { it?.isPlaying == true }.distinctUntilChanged() }.collectAsState(Music.nowPlaying.value?.isPlaying == true) // not every position update; the real start value, so no fade-in replay
    val fade by animateFloatAsState(if (playing && ready) 1f else 0f, startFade(1500), label = "backdrop")
    if (fade <= 0.01f) return // nothing composed below: no clock, no audio levels, no drawing
    val colors by Music.palette.collectAsState()
    val time = rememberClock(playing, everyFrame = true) // the glow is the visualiser: every display frame, so a hit lands on the frame it is heard
    val levels = rememberAudioLevels() // raw: the wave does its own quick attack and slow release
    val band = remember { WaveBand() }
    val sens by remember { Prefs(context).string("music.glowSensitivity", "normal") }.collectAsState("normal")
    band.gain = glowGain(sens)
    val screen by ScreenColors.colors.collectAsState()
    val src = screen ?: colors
    val s0 = src.firstOrNull() ?: Color.Gray
    val s1 = src.getOrElse(1) { s0 }
    val s2 = src.getOrElse(2) { s1 }
    // The wave only composes once playback is known, so its first colours are already real (Gray = no palette yet).
    val c0 = rememberSnapFirstColor(s0, startFade(1800), Color.Gray)
    val c1 = rememberSnapFirstColor(s1, startFade(1800), Color.Gray)
    val c2 = rememberSnapFirstColor(s2, startFade(1800), Color.Gray)
    Canvas(modifier.fillMaxSize()) { band.draw(this, levels(), time.value, fade * strength(), c0.value, c1.value, c2.value) }
}

/** RGB (no alpha) of [a] mixed towards [b] by [f] in plain sRGB: cheap enough per vertex (Compose's colour lerp goes through Oklab). */
internal fun rgbMix(a: Int, b: Int, f: Float): Int {
    val g = f.coerceIn(0f, 1f)
    val r = ((a shr 16) and 0xFF) + ((((b shr 16) and 0xFF) - ((a shr 16) and 0xFF)) * g).toInt()
    val gr = ((a shr 8) and 0xFF) + ((((b shr 8) and 0xFF) - ((a shr 8) and 0xFF)) * g).toInt()
    val bl = (a and 0xFF) + (((b and 0xFF) - (a and 0xFF)) * g).toInt()
    return (r shl 16) or (gr shl 8) or bl
}

/** [rgb] with alpha [a] (0..1) as an ARGB int. */
internal fun withAlpha(rgb: Int, a: Float): Int = ((a.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 24) or (rgb and 0xFFFFFF)

private const val COLS = 72
private const val LAYERS = 3
private const val WAVE_MAX = 0.35f // the crest never rises above this share of the screen height

/** Settings' "Glow sensitivity" (stored value) to the gain on the levels. */
internal val GLOW_SENSITIVITY = listOf("Low" to "low", "Normal" to "normal", "High" to "high", "Max" to "max")

internal fun glowGain(pref: String?) = when (pref) { "low" -> 0.75f; "high" -> 1.3f; "max" -> 1.7f; else -> 1f }

/** Crest height as a share of the screen height: at most [WAVE_MAX] (full loudness, layer 0, shape 1), low when quiet. */
internal fun waveCrest(level: Float, layer: Int, shape: Float) =
    (0.03f + (WAVE_MAX - 0.03f) * level.coerceIn(0f, 1f)) * (1f - 0.18f * layer) * shape.coerceIn(0f, 1f)

/** Linear up to 0.75, then eases into 1 without ever reaching a hard edge (no flat clipped plateau). */
internal fun softKnee(x: Float): Float = if (x <= 0.75f) max(0f, x) else 0.75f + 0.25f * (1f - exp(-(x - 0.75f) / 0.25f))

/** One control point's level: jumps up fast, falls back over [release] seconds. */
internal fun attackRelease(prev: Float, target: Float, dt: Float, release: Float = 0.45f, attack: Float = 0.035f): Float {
    val tau = if (target > prev) attack else release
    return prev + (target - prev) * (1f - exp(-dt.coerceIn(0f, 0.1f) / tau))
}

/** Level at [x] (0 .. n-1, fractional) of the first [n] values of [v], linearly interpolated. */
internal fun lerpAt(v: FloatArray, n: Int, x: Float): Float {
    val c = x.coerceIn(0f, n - 1f)
    val i = c.toInt().coerceAtMost(n - 2)
    return v[i] + (v[i + 1] - v[i]) * (c - i)
}

/**
 * The bottom glow, a centre-out spectrum analyser drawn as light: the bass sits in the middle and the frequencies climb to
 * the highs at both edges (the capture is mono, so the sides mirror). Three layers, each a triangle mesh with a colour per
 * vertex that fades to nothing at its own crest: a crisp one that follows the sound within a frame or two, an afterglow
 * that hangs off each peak and falls at a steady rate (an analyser's peak trail), and a broad slow body. The height is the
 * band against the slow auto-gain times the real loudness, so turning the volume down shrinks it; a kick drum flashes the
 * centre. All arrays and the paint are reused: a frame allocates nothing.
 */
private class WaveBand {
    private val target = FloatArray(COLS)
    private val fast = FloatArray(COLS)
    private val trail = FloatArray(COLS)
    private val body = FloatArray(COLS)
    private val spec = FloatArray(SPECTRUM_BANDS)
    private var last = -1f
    var gain = 1f
    private val verts = FloatArray(COLS * 3 * 2)
    private val cols = IntArray(COLS * 3)
    private val idx = ShortArray((COLS - 1) * 12)
    // Screen blend (1-(1-a)(1-b)): never darkens, so over the wallpaper and the dark page alike it reads as light passing across, not paint.
    private val paint = android.graphics.Paint().apply { isDither = true; xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN) }

    init {
        var n = 0
        for (k in 0 until COLS - 1) for (r in 0..1) {
            val a = 3 * k + r; val b = a + 1; val c = a + 3; val d = a + 4
            for (v in intArrayOf(a, b, c, b, d, c)) idx[n++] = v.toShort()
        }
    }

    private fun palette(u: Float, c0: Int, c1: Int, c2: Int) =
        if (u < 0.5f) rgbMix(c1, c0, u / 0.5f) else rgbMix(c0, c2, (u - 0.5f) / 0.5f)

    fun draw(scope: DrawScope, l: AudioLevels, t: Float, fade: Float, c0: Color, c1: Color, c2: Color) {
        if (fade <= 0.003f) return
        val w = scope.size.width
        val h = scope.size.height
        val canvas = scope.drawContext.canvas.nativeCanvas
        val twoPi = 2f * PI.toFloat()
        val i0 = c0.toArgb(); val i1 = c1.toArgb(); val i2 = c2.toArgb()
        val dt = (if (last < 0f) 0f else t - last).coerceIn(0f, 0.1f)
        last = t
        // The real spectrum, or the four coarse bands while the tempo fallback runs.
        val n = if (l.spectrum.size == SPECTRUM_BANDS) { for (i in 0 until SPECTRUM_BANDS) spec[i] = l.spectrum[i]; SPECTRUM_BANDS }
        else { spec[0] = l.bass; spec[1] = l.lowMid; spec[2] = l.highMid; spec[3] = l.treble; 4 }
        val loud = 0.25f + 0.75f * l.loudness
        for (k in 0 until COLS) {
            val d = abs(k / (COLS - 1f) - 0.5f) * 2f // 0 centre, 1 edge
            val v = lerpAt(spec, n, d * (n - 1))
            target[k] = v * sqrt(v) // a 1.5 power: quiet bands sink and a hit stands clear of the sustain
        }
        for (k in 0 until COLS) {
            // One [1 2 1] pass across the width, so the 16 bands read as one liquid line, not steps.
            val s = (target[max(0, k - 1)] + 2f * target[k] + target[min(COLS - 1, k + 1)]) / 4f * gain * loud
            fast[k] = attackRelease(fast[k], s, dt, release = 0.28f, attack = 0.02f)
            trail[k] = max(fast[k], trail[k] - dt * 0.55f) // falls at a steady rate: about 2 s from full to nothing
            body[k] = attackRelease(body[k], s, dt, release = 1.2f, attack = 0.25f)
        }
        val beat = l.beat * loud
        for (j in 0 until LAYERS) {
            val src = when (j) { 0 -> fast; 1 -> trail; else -> body }
            for (k in 0 until COLS) {
                val u = k / (COLS - 1f)
                val d = abs(u - 0.5f) * 2f
                // The kick lights the centre of the crisp layer.
                val kick = if (j == 0) 0.22f * beat * (1f - d) * (1f - d) else 0f
                val lvl = softKnee(src[k] + kick)
                // A gentle drift along the width keeps it liquid when the level holds; the sound does the real moving.
                val shape = 0.9f + 0.1f * sin(twoPi * 1.3f * u - t * (0.5f + 0.15f * j) + j * 2.1f)
                val crest = h * waveCrest(lvl, j, shape)
                val a = (fade * (0.045f + 0.085f * lvl) * LAYER_ALPHA[j] * (1f + 0.35f * beat)).coerceIn(0f, 1f)
                val c = palette((u + 0.07f * sin(t * 0.12f + j * 2f)).coerceIn(0f, 1f), i0, i1, i2)
                val x = u * w
                verts[6 * k] = x; verts[6 * k + 1] = h
                verts[6 * k + 2] = x; verts[6 * k + 3] = h - 0.45f * crest
                verts[6 * k + 4] = x; verts[6 * k + 5] = h - crest
                cols[3 * k] = withAlpha(c, a)
                cols[3 * k + 1] = withAlpha(c, a * 0.55f)
                cols[3 * k + 2] = c and 0xFFFFFF
            }
            canvas.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES, verts.size, verts, 0, null, 0, cols, 0, idx, 0, idx.size, paint)
        }
    }
}

private val LAYER_ALPHA = floatArrayOf(1f, 0.55f, 0.8f) // crisp, afterglow, body
